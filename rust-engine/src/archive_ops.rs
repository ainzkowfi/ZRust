use crate::index_bin::{write_binary_index, IndexEntry};
use crate::progress::GLOBAL_PROGRESS;
use bzip2::read::BzDecoder;
use bzip2::write::BzEncoder;
use crc32fast::Hasher as Crc32Hasher;
use flate2::read::{DeflateDecoder, GzDecoder};
use flate2::write::GzEncoder;
use lzma_rust2::{XzOptions, XzReader, XzWriter};
#[cfg(target_pointer_width = "64")]
use memmap2::Mmap;
use rayon::prelude::*;
use sevenz_rust2::{ArchiveEntry, ArchiveReader, ArchiveWriter, Password};
use std::fs::{self, File};
use std::io::{self, Read, Seek, SeekFrom, Write};
use std::os::unix::fs::FileExt;
use std::path::{Component, Path, PathBuf};

/// Cap mmap usage to avoid virtual address space exhaustion on mobile devices.
/// 32-bit targets (`armeabi-v7a`) always use positioned `FileExt::read_at` I/O.
#[cfg(target_pointer_width = "64")]
const MAX_MMAP_BYTES: u64 = 512 * 1024 * 1024;

const IO_BUF_BYTES: usize = 64 * 1024;
const PACK_BUF_BYTES: usize = 256 * 1024;

/// Thread-safe (`Sync`) random-access archive backing.
/// Uses zero-copy `Mmap` on 64-bit targets for files `<= 512 MiB`, and lock-free
/// `FileExt::read_at` on 32-bit targets or larger files.
enum ArchiveBytes {
    #[cfg(target_pointer_width = "64")]
    Mapped(Mmap),
    Positioned(File, u64),
}

impl ArchiveBytes {
    fn open(file: File) -> io::Result<Self> {
        let len = file.metadata()?.len();
        #[cfg(target_pointer_width = "64")]
        {
            if len > 0 && len <= MAX_MMAP_BYTES {
                // SAFETY: Archive file is opened read-only and never mutated by ZRust while mapped.
                if let Ok(mmap) = unsafe { Mmap::map(&file) } {
                    return Ok(Self::Mapped(mmap));
                }
            }
        }
        Ok(Self::Positioned(file, len))
    }

    fn len(&self) -> u64 {
        match self {
            #[cfg(target_pointer_width = "64")]
            Self::Mapped(mmap) => mmap.len() as u64,
            Self::Positioned(_, len) => *len,
        }
    }

    fn read_slice(&self, offset: u64, buf: &mut [u8]) -> io::Result<usize> {
        let total = self.len();
        if offset >= total || buf.is_empty() {
            return Ok(0);
        }
        match self {
            #[cfg(target_pointer_width = "64")]
            Self::Mapped(mmap) => {
                let start = offset as usize;
                let avail = mmap.len().saturating_sub(start);
                let n = avail.min(buf.len());
                buf[..n].copy_from_slice(&mmap[start..start + n]);
                Ok(n)
            }
            Self::Positioned(file, _) => file.read_at(buf, offset),
        }
    }

    fn reader_from_start(&self) -> RangeReader<'_> {
        RangeReader {
            backing: self,
            start: 0,
            end: self.len(),
            pos: 0,
        }
    }

    fn reader_range(&self, start: u64, size: u64) -> RangeReader<'_> {
        let total = self.len();
        let clamped_start = start.min(total);
        let clamped_end = clamped_start.saturating_add(size).min(total);
        RangeReader {
            backing: self,
            start: clamped_start,
            end: clamped_end,
            pos: 0,
        }
    }
}

struct RangeReader<'a> {
    backing: &'a ArchiveBytes,
    start: u64,
    end: u64,
    pos: u64,
}

impl<'a> Read for RangeReader<'a> {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        let abs_pos = self.start.saturating_add(self.pos);
        if abs_pos >= self.end || buf.is_empty() {
            return Ok(0);
        }
        let max_len = (self.end - abs_pos).min(buf.len() as u64) as usize;
        let n = self.backing.read_slice(abs_pos, &mut buf[..max_len])?;
        self.pos = self.pos.saturating_add(n as u64);
        Ok(n)
    }
}

impl<'a> Seek for RangeReader<'a> {
    fn seek(&mut self, style: SeekFrom) -> io::Result<u64> {
        let len = (self.end - self.start) as i128;
        let next = match style {
            SeekFrom::Start(offset) => offset as i128,
            SeekFrom::Current(delta) => self.pos as i128 + delta as i128,
            SeekFrom::End(delta) => len + delta as i128,
        };
        if next < 0 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "Invalid seek to a negative position",
            ));
        }
        self.pos = next as u64;
        Ok(self.pos)
    }
}

struct ZipEntryMeta {
    index: usize,
    out_path: PathBuf,
    is_dir: bool,
    data_start: u64,
    compressed_size: u64,
    crc32: u32,
    method: zip::CompressionMethod,
    needs_fallback: bool,
}

fn sanitize_rel_path(dest_root: &Path, entry_name: &str) -> Option<PathBuf> {
    let normalized = entry_name.replace('\\', "/");
    let mut out = dest_root.to_path_buf();
    let mut has_normal = false;
    for comp in Path::new(&normalized).components() {
        match comp {
            Component::Normal(p) => {
                out.push(p);
                has_normal = true;
            }
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => return None,
        }
    }
    if !has_normal {
        return None;
    }
    Some(out)
}

fn open_tar_decoder<'a>(backing: &'a ArchiveBytes, lower: &str) -> io::Result<Box<dyn Read + 'a>> {
    let reader = backing.reader_from_start();
    if lower.ends_with(".tar.gz") || lower.ends_with(".tgz") {
        Ok(Box::new(GzDecoder::new(reader)))
    } else if lower.ends_with(".tar.bz2") || lower.ends_with(".tbz2") {
        Ok(Box::new(BzDecoder::new(reader)))
    } else if lower.ends_with(".tar.xz") || lower.ends_with(".txz") {
        Ok(Box::new(XzReader::new(reader)))
    } else if lower.ends_with(".tar.zst") || lower.ends_with(".tzst") {
        let dec = ruzstd::decoding::StreamingDecoder::new(reader).map_err(to_io_err)?;
        Ok(Box::new(dec))
    } else {
        Ok(Box::new(reader))
    }
}

pub fn list_archive_to_bin(archive_path: &str, sub_path: &str, out_path: &str) -> io::Result<()> {
    let file = File::open(archive_path)?;
    let backing = ArchiveBytes::open(file)?;
    let lower = archive_path.to_ascii_lowercase();
    let prefix = sub_path.trim_matches('/');

    let mut entries = Vec::new();
    if is_zip_container(&lower) {
        let mut zip = zip::ZipArchive::new(backing.reader_from_start()).map_err(to_io_err)?;
        for i in 0..zip.len() {
            let f = zip.by_index_raw(i).map_err(to_io_err)?;
            let name_clean = f.name().replace('\\', "/");
            let trimmed = name_clean.trim_matches('/');
            if let Some(child_name) = immediate_child(trimmed, prefix) {
                entries.push(IndexEntry {
                    name: child_name.to_string(),
                    path: if prefix.is_empty() {
                        child_name.to_string()
                    } else {
                        format!("{}/{}", prefix, child_name)
                    },
                    is_dir: f.is_dir() || (trimmed != child_name && !prefix.is_empty()),
                    is_archive: false,
                    size_bytes: f.size(),
                    compressed_bytes: f.compressed_size(),
                    modified_ms: 0,
                    permissions_mask: f.unix_mode().unwrap_or(0o644) & 0o777,
                    child_count: 0,
                });
            }
        }
    } else if lower.ends_with(".7z") {
        let sz = ArchiveReader::new(backing.reader_from_start(), Password::empty())
            .map_err(to_io_err)?;
        for e in &sz.archive().files {
            let name_clean = e.name().replace('\\', "/");
            let trimmed = name_clean.trim_matches('/');
            if let Some(child_name) = immediate_child(trimmed, prefix) {
                entries.push(IndexEntry {
                    name: child_name.to_string(),
                    path: trimmed.to_string(),
                    is_dir: e.is_directory(),
                    is_archive: false,
                    size_bytes: e.size,
                    compressed_bytes: e.compressed_size,
                    modified_ms: 0,
                    permissions_mask: 0o644,
                    child_count: 0,
                });
            }
        }
    } else if lower.ends_with(".rar") {
        list_rar_entries(archive_path, prefix, &mut entries)?;
    } else if is_tar_container(&lower) {
        let dec = open_tar_decoder(&backing, &lower)?;
        let mut archive = tar::Archive::new(dec);
        for item in archive.entries()? {
            let e = item?;
            let path_cow = e.path()?;
            let clean = path_cow.to_string_lossy();
            let trimmed = clean.trim_matches('/');
            if let Some(child_name) = immediate_child(trimmed, prefix) {
                let is_dir = e.header().entry_type().is_dir();
                let size_bytes = e.header().size().unwrap_or(0);
                entries.push(IndexEntry {
                    name: child_name.to_string(),
                    path: trimmed.to_string(),
                    is_dir,
                    is_archive: false,
                    size_bytes,
                    compressed_bytes: size_bytes,
                    modified_ms: 0,
                    permissions_mask: e.header().mode().unwrap_or(0o644) & 0o777,
                    child_count: 0,
                });
            }
        }
    } else {
        let name = Path::new(archive_path)
            .file_stem()
            .map(|s| s.to_string_lossy().into_owned())
            .unwrap_or_else(|| "extracted".to_string());
        entries.push(IndexEntry {
            name: name.clone(),
            path: name,
            is_dir: false,
            is_archive: false,
            size_bytes: backing.len(),
            compressed_bytes: backing.len(),
            modified_ms: 0,
            permissions_mask: 0o644,
            child_count: 0,
        });
    }

    write_binary_index(out_path, &entries)
}

#[cfg(feature = "rar")]
fn list_rar_entries(
    archive_path: &str,
    prefix: &str,
    entries: &mut Vec<IndexEntry>,
) -> io::Result<()> {
    let rar_file = File::open(archive_path)?;
    let archive = unrar_rs::RarArchive::open(rar_file).map_err(to_io_err)?;
    for member in &archive.metadata().members {
        let name_clean = member.name.replace('\\', "/");
        let trimmed = name_clean.trim_matches('/');
        if let Some(child_name) = immediate_child(trimmed, prefix) {
            let size = member.unpacked_size.unwrap_or(0);
            entries.push(IndexEntry {
                name: child_name.to_string(),
                path: trimmed.to_string(),
                is_dir: member.is_directory || (trimmed != child_name && !prefix.is_empty()),
                is_archive: false,
                size_bytes: size,
                compressed_bytes: size,
                modified_ms: 0,
                permissions_mask: if member.is_directory { 0o755 } else { 0o644 },
                child_count: 0,
            });
        }
    }
    Ok(())
}

#[cfg(not(feature = "rar"))]
fn list_rar_entries(
    _archive_path: &str,
    _prefix: &str,
    _entries: &mut Vec<IndexEntry>,
) -> io::Result<()> {
    Err(io::Error::new(
        io::ErrorKind::Unsupported,
        "RAR support is disabled (built without feature 'rar')",
    ))
}

/// Extracts a single ZIP entry directly from the shared `ArchiveBytes` backing
/// for `Stored` and `Deflated` entries without instantiating `ZipArchive` per worker.
fn extract_zip_entry_direct(backing: &ArchiveBytes, meta: &ZipEntryMeta) -> io::Result<()> {
    if meta.is_dir {
        fs::create_dir_all(&meta.out_path)?;
        return Ok(());
    }
    if let Some(parent) = meta.out_path.parent() {
        fs::create_dir_all(parent)?;
    }

    let raw_reader = backing.reader_range(meta.data_start, meta.compressed_size);
    let mut decoder: Box<dyn Read> = match meta.method {
        zip::CompressionMethod::Stored => Box::new(raw_reader),
        zip::CompressionMethod::Deflated => Box::new(DeflateDecoder::new(raw_reader)),
        _ => {
            return Err(io::Error::new(
                io::ErrorKind::Unsupported,
                "Codec requires ZipArchive fallback",
            ))
        }
    };

    let mut out_file = File::create(&meta.out_path)?;
    let mut hasher = Crc32Hasher::new();
    let mut buf = [0u8; IO_BUF_BYTES];

    let write_res: io::Result<()> = (|| {
        loop {
            if GLOBAL_PROGRESS.is_cancelled() {
                return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
            }
            let n = decoder.read(&mut buf)?;
            if n == 0 {
                break;
            }
            hasher.update(&buf[..n]);
            out_file.write_all(&buf[..n])?;
            GLOBAL_PROGRESS.add_bytes(n as u64);
        }
        out_file.flush()?;
        let actual_crc = hasher.finalize();
        if actual_crc != meta.crc32 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "ZIP entry CRC32 mismatch",
            ));
        }
        Ok(())
    })();

    if write_res.is_err() {
        drop(out_file);
        let _ = fs::remove_file(&meta.out_path);
        return write_res;
    }

    GLOBAL_PROGRESS.inc_file();
    Ok(())
}

pub fn extract_archive(archive_path: &str, dest_dir: &str) -> io::Result<()> {
    let dest_root = Path::new(dest_dir);
    fs::create_dir_all(dest_root)?;
    let lower = archive_path.to_ascii_lowercase();

    if is_zip_container(&lower) {
        let file = File::open(archive_path)?;
        let backing = ArchiveBytes::open(file)?;

        // Parse the ZIP central directory ONCE into immutable lightweight metadata.
        let (metas, total_bytes, total_files) = {
            let mut zip = zip::ZipArchive::new(backing.reader_from_start()).map_err(to_io_err)?;
            let mut list = Vec::with_capacity(zip.len());
            let mut bytes = 0u64;
            let mut files = 0u64;
            for i in 0..zip.len() {
                let f = zip.by_index_raw(i).map_err(to_io_err)?;
                let Some(out_path) = sanitize_rel_path(dest_root, f.name()) else {
                    continue;
                };
                let is_dir = f.is_dir();
                let method = f.compression();
                let needs_fallback = f.encrypted()
                    || !matches!(
                        method,
                        zip::CompressionMethod::Stored | zip::CompressionMethod::Deflated
                    );
                if !is_dir {
                    bytes = bytes.saturating_add(f.size());
                    files = files.saturating_add(1);
                }
                list.push(ZipEntryMeta {
                    index: i,
                    out_path,
                    is_dir,
                    data_start: f.data_start(),
                    compressed_size: f.compressed_size(),
                    crc32: f.crc32(),
                    method,
                    needs_fallback,
                });
            }
            (list, bytes, files)
        };

        GLOBAL_PROGRESS.reset(total_bytes, total_files);

        let (fallback_metas, fast_metas): (Vec<&ZipEntryMeta>, Vec<&ZipEntryMeta>) =
            metas.iter().partition(|m| m.needs_fallback);

        let mut result: io::Result<()> = fast_metas
            .into_par_iter()
            .try_for_each(|meta| extract_zip_entry_direct(&backing, meta));

        if result.is_ok() && !fallback_metas.is_empty() {
            let mut zip = zip::ZipArchive::new(backing.reader_from_start()).map_err(to_io_err)?;
            let mut buf = [0u8; IO_BUF_BYTES];
            for meta in fallback_metas {
                if GLOBAL_PROGRESS.is_cancelled() {
                    result = Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
                    break;
                }
                let mut entry = zip.by_index(meta.index).map_err(to_io_err)?;
                if meta.is_dir {
                    fs::create_dir_all(&meta.out_path)?;
                } else {
                    if let Some(parent) = meta.out_path.parent() {
                        fs::create_dir_all(parent)?;
                    }
                    let mut out_file = File::create(&meta.out_path)?;
                    loop {
                        if GLOBAL_PROGRESS.is_cancelled() {
                            drop(out_file);
                            let _ = fs::remove_file(&meta.out_path);
                            result = Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
                            break;
                        }
                        let n = entry.read(&mut buf)?;
                        if n == 0 {
                            break;
                        }
                        out_file.write_all(&buf[..n])?;
                        GLOBAL_PROGRESS.add_bytes(n as u64);
                    }
                    if result.is_err() {
                        break;
                    }
                    out_file.flush()?;
                    GLOBAL_PROGRESS.inc_file();
                }
            }
        }

        GLOBAL_PROGRESS.finish(result.is_ok());
        result
    } else if lower.ends_with(".7z") {
        let file = File::open(archive_path)?;
        let backing = ArchiveBytes::open(file)?;
        let mut reader =
            ArchiveReader::new(backing.reader_from_start(), Password::empty()).map_err(to_io_err)?;
        let total_bytes: u64 = reader.archive().files.iter().map(|e| e.size).sum();
        let total_files: u64 = reader
            .archive()
            .files
            .iter()
            .filter(|e| !e.is_directory())
            .count() as u64;
        GLOBAL_PROGRESS.reset(total_bytes.max(backing.len()), total_files.max(1));

        let mut io_err: Option<io::Error> = None;
        let mut buf = [0u8; IO_BUF_BYTES];
        let res = reader.for_each_entries(|entry: &ArchiveEntry, entry_reader: &mut dyn Read| {
            if GLOBAL_PROGRESS.is_cancelled() {
                io_err = Some(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
                return Ok(false);
            }
            let Some(target) = sanitize_rel_path(dest_root, entry.name()) else {
                return Ok(true);
            };
            if entry.is_directory() {
                if let Err(e) = fs::create_dir_all(&target) {
                    io_err = Some(e);
                    return Ok(false);
                }
                return Ok(true);
            }
            if let Some(parent) = target.parent() {
                if let Err(e) = fs::create_dir_all(parent) {
                    io_err = Some(e);
                    return Ok(false);
                }
            }
            let mut out = match File::create(&target) {
                Ok(f) => f,
                Err(e) => {
                    io_err = Some(e);
                    return Ok(false);
                }
            };
            loop {
                if GLOBAL_PROGRESS.is_cancelled() {
                    drop(out);
                    let _ = fs::remove_file(&target);
                    io_err = Some(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
                    return Ok(false);
                }
                match entry_reader.read(&mut buf) {
                    Ok(0) => break,
                    Ok(n) => {
                        if let Err(e) = out.write_all(&buf[..n]) {
                            drop(out);
                            let _ = fs::remove_file(&target);
                            io_err = Some(e);
                            return Ok(false);
                        }
                        GLOBAL_PROGRESS.add_bytes(n as u64);
                    }
                    Err(e) => {
                        drop(out);
                        let _ = fs::remove_file(&target);
                        io_err = Some(e);
                        return Ok(false);
                    }
                }
            }
            if let Err(e) = out.flush() {
                io_err = Some(e);
                return Ok(false);
            }
            GLOBAL_PROGRESS.inc_file();
            Ok(true)
        });

        let final_res = if let Some(err) = io_err {
            Err(err)
        } else {
            res.map_err(to_io_err)
        };
        GLOBAL_PROGRESS.finish(final_res.is_ok());
        final_res
    } else if lower.ends_with(".rar") {
        extract_rar_archive(archive_path, dest_root)
    } else if is_tar_container(&lower) {
        let file = File::open(archive_path)?;
        let backing = ArchiveBytes::open(file)?;
        GLOBAL_PROGRESS.reset(backing.len(), 1);
        let dec = open_tar_decoder(&backing, &lower)?;
        let mut archive = tar::Archive::new(dec);
        let mut buf = [0u8; IO_BUF_BYTES];
        for item in archive.entries()? {
            if GLOBAL_PROGRESS.is_cancelled() {
                GLOBAL_PROGRESS.finish(false);
                return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
            }
            let mut entry = item?;
            let entry_type = entry.header().entry_type();
            // Security: strictly reject symlinks, hardlinks, FIFOs, and device nodes.
            if !entry_type.is_dir() && !entry_type.is_file() {
                continue;
            }
            let rel = entry.path()?.to_string_lossy().into_owned();
            let Some(target) = sanitize_rel_path(dest_root, &rel) else {
                continue;
            };
            if entry_type.is_dir() {
                fs::create_dir_all(&target)?;
            } else {
                if let Some(parent) = target.parent() {
                    fs::create_dir_all(parent)?;
                }
                let mut out = File::create(&target)?;
                loop {
                    if GLOBAL_PROGRESS.is_cancelled() {
                        drop(out);
                        let _ = fs::remove_file(&target);
                        GLOBAL_PROGRESS.finish(false);
                        return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
                    }
                    let n = entry.read(&mut buf)?;
                    if n == 0 {
                        break;
                    }
                    out.write_all(&buf[..n])?;
                    GLOBAL_PROGRESS.add_bytes(n as u64);
                }
                out.flush()?;
                GLOBAL_PROGRESS.inc_file();
            }
        }
        GLOBAL_PROGRESS.finish(true);
        Ok(())
    } else {
        let file = File::open(archive_path)?;
        let backing = ArchiveBytes::open(file)?;
        GLOBAL_PROGRESS.reset(backing.len(), 1);
        let out_name = Path::new(archive_path)
            .file_stem()
            .map(|s| s.to_string_lossy().into_owned())
            .unwrap_or_else(|| "extracted".to_string());
        let target = sanitize_rel_path(dest_root, &out_name)
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "Invalid output name"))?;
        let mut out = File::create(&target)?;
        let reader = backing.reader_from_start();
        let copy_res = if lower.ends_with(".gz") {
            let mut dec = GzDecoder::new(reader);
            copy_with_progress(&mut dec, &mut out)
        } else if lower.ends_with(".bz2") {
            let mut dec = BzDecoder::new(reader);
            copy_with_progress(&mut dec, &mut out)
        } else if lower.ends_with(".xz") {
            let mut dec = XzReader::new(reader);
            copy_with_progress(&mut dec, &mut out)
        } else if lower.ends_with(".zst") {
            let mut dec = ruzstd::decoding::StreamingDecoder::new(reader).map_err(to_io_err)?;
            copy_with_progress(&mut dec, &mut out)
        } else {
            Err(io::Error::new(
                io::ErrorKind::Unsupported,
                "Unsupported archive format",
            ))
        };
        if let Err(err) = copy_res {
            drop(out);
            let _ = fs::remove_file(&target);
            GLOBAL_PROGRESS.finish(false);
            return Err(err);
        }
        out.flush()?;
        GLOBAL_PROGRESS.inc_file();
        GLOBAL_PROGRESS.finish(true);
        Ok(())
    }
}

#[cfg(feature = "rar")]
fn extract_rar_archive(archive_path: &str, dest_root: &Path) -> io::Result<()> {
    // NOTICE: `unrar-rs` carries RARLAB's UnRAR license restrictions (extraction only).
    let meta = fs::metadata(archive_path)?;
    let rar_file = File::open(archive_path)?;
    let mut archive = unrar_rs::RarArchive::open(rar_file).map_err(to_io_err)?;
    let members: Vec<(usize, String, bool, u64)> = archive
        .metadata()
        .members
        .iter()
        .enumerate()
        .map(|(idx, m)| {
            (
                idx,
                m.name.replace('\\', "/"),
                m.is_directory,
                m.unpacked_size.unwrap_or(0),
            )
        })
        .collect();
    let total_bytes: u64 = members.iter().map(|(_, _, _, sz)| *sz).sum();
    let total_files: u64 = members.iter().filter(|(_, _, is_dir, _)| !*is_dir).count() as u64;
    GLOBAL_PROGRESS.reset(total_bytes.max(meta.len()), total_files.max(1));
    let options = unrar_rs::ExtractOptions {
        verify: true,
        password: None,
        restore_owners: false,
    };
    for (idx, rel_name, is_dir, size) in members {
        if GLOBAL_PROGRESS.is_cancelled() {
            GLOBAL_PROGRESS.finish(false);
            return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
        }
        let Some(target) = sanitize_rel_path(dest_root, &rel_name) else {
            continue;
        };
        if is_dir {
            fs::create_dir_all(&target)?;
        } else {
            if let Some(parent) = target.parent() {
                fs::create_dir_all(parent)?;
            }
            archive
                .extract_member_to_file(idx, &options, None, &target)
                .map_err(to_io_err)?;
            GLOBAL_PROGRESS.add_bytes(size);
            GLOBAL_PROGRESS.inc_file();
        }
    }
    GLOBAL_PROGRESS.finish(true);
    Ok(())
}

#[cfg(not(feature = "rar"))]
fn extract_rar_archive(_archive_path: &str, _dest_root: &Path) -> io::Result<()> {
    GLOBAL_PROGRESS.finish(false);
    Err(io::Error::new(
        io::ErrorKind::Unsupported,
        "RAR support is disabled (built without feature 'rar')",
    ))
}

fn copy_with_progress<R: Read, W: Write>(reader: &mut R, writer: &mut W) -> io::Result<u64> {
    let mut buf = [0u8; IO_BUF_BYTES];
    let mut total = 0u64;
    loop {
        if GLOBAL_PROGRESS.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
        }
        let n = reader.read(&mut buf)?;
        if n == 0 {
            break;
        }
        writer.write_all(&buf[..n])?;
        let chunk = n as u64;
        total = total.saturating_add(chunk);
        GLOBAL_PROGRESS.add_bytes(chunk);
    }
    Ok(total)
}

pub fn create_archive(
    output_path: &str,
    sources: &[String],
    format: &str,
    level: i32,
) -> io::Result<()> {
    let fmt = format.to_ascii_lowercase();
    if fmt == "zst" || fmt == "tar.zst" || fmt == "tzst" {
        GLOBAL_PROGRESS.finish(false);
        return Err(io::Error::new(
            io::ErrorKind::Unsupported,
            "Zstandard compression is unsupported (ruzstd is decoder-only)",
        ));
    }

    let mut files_to_pack: Vec<(PathBuf, String)> = Vec::new();
    let mut total_bytes = 0u64;
    for src_str in sources {
        let p = Path::new(src_str);
        let base_name = p
            .file_name()
            .map(|n| n.to_string_lossy().into_owned())
            .unwrap_or_else(|| "item".to_string());
        collect_pack_files(p, &base_name, &mut files_to_pack, &mut total_bytes)?;
    }
    GLOBAL_PROGRESS.reset(total_bytes, files_to_pack.len() as u64);

    if fmt == "7z" {
        let mut sz = ArchiveWriter::create(output_path).map_err(to_io_err)?;
        for (abs_path, rel_name) in &files_to_pack {
            if GLOBAL_PROGRESS.is_cancelled() {
                GLOBAL_PROGRESS.finish(false);
                return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
            }
            let meta = fs::metadata(abs_path)?;
            sz.push_archive_entry(
                ArchiveEntry::from_path(abs_path, rel_name.clone()),
                Some(File::open(abs_path)?),
            )
            .map_err(to_io_err)?;
            GLOBAL_PROGRESS.add_bytes(meta.len());
            GLOBAL_PROGRESS.inc_file();
        }
        sz.finish().map_err(to_io_err)?;
    } else if fmt == "tar"
        || fmt == "tar.gz"
        || fmt == "tgz"
        || fmt == "tar.bz2"
        || fmt == "tbz2"
        || fmt == "tar.xz"
        || fmt == "txz"
    {
        let out_file = File::create(output_path)?;
        let lvl = level.clamp(0, 9) as u32;
        let writer: Box<dyn Write> = match fmt.as_str() {
            "tar.gz" | "tgz" => Box::new(GzEncoder::new(out_file, flate2::Compression::new(lvl))),
            "tar.bz2" | "tbz2" => {
                Box::new(BzEncoder::new(out_file, bzip2::Compression::new(lvl.max(1))))
            }
            "tar.xz" | "txz" => {
                // lzma_rust2::XzWriter::new returns Result<XzWriter<W>>.
                Box::new(XzWriter::new(out_file, XzOptions::with_preset(lvl))?.auto_finish())
            }
            _ => Box::new(out_file),
        };
        let mut builder = tar::Builder::new(writer);
        for (abs_path, rel_name) in &files_to_pack {
            if GLOBAL_PROGRESS.is_cancelled() {
                GLOBAL_PROGRESS.finish(false);
                return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
            }
            let meta = fs::metadata(abs_path)?;
            builder.append_path_with_name(abs_path, rel_name)?;
            GLOBAL_PROGRESS.add_bytes(meta.len());
            GLOBAL_PROGRESS.inc_file();
        }
        let mut inner = builder.into_inner()?;
        inner.flush()?;
        drop(inner);
    } else {
        let out_file = File::create(output_path)?;
        let mut zip = zip::ZipWriter::new(out_file);
        let method = if level <= 0 {
            zip::CompressionMethod::Stored
        } else {
            zip::CompressionMethod::Deflated
        };
        let mut options = zip::write::SimpleFileOptions::default()
            .compression_method(method)
            .large_file(total_bytes > 3_500_000_000);
        if level > 0 {
            options = options.compression_level(Some(level.clamp(1, 9) as i64));
        }

        let mut buf = vec![0u8; PACK_BUF_BYTES];
        for (abs_path, rel_name) in &files_to_pack {
            if GLOBAL_PROGRESS.is_cancelled() {
                GLOBAL_PROGRESS.finish(false);
                return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
            }
            zip.start_file(rel_name, options).map_err(to_io_err)?;
            let mut f = File::open(abs_path)?;
            loop {
                if GLOBAL_PROGRESS.is_cancelled() {
                    GLOBAL_PROGRESS.finish(false);
                    return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
                }
                let n = f.read(&mut buf)?;
                if n == 0 {
                    break;
                }
                zip.write_all(&buf[..n])?;
                GLOBAL_PROGRESS.add_bytes(n as u64);
            }
            GLOBAL_PROGRESS.inc_file();
        }
        zip.finish().map_err(to_io_err)?;
    }

    GLOBAL_PROGRESS.finish(true);
    Ok(())
}

pub fn test_archive(archive_path: &str) -> io::Result<bool> {
    let file = File::open(archive_path)?;
    let backing = ArchiveBytes::open(file)?;
    let lower = archive_path.to_ascii_lowercase();
    let mut sink = io::sink();

    if is_zip_container(&lower) {
        let mut zip = zip::ZipArchive::new(backing.reader_from_start()).map_err(to_io_err)?;
        GLOBAL_PROGRESS.reset(backing.len(), zip.len() as u64);
        for i in 0..zip.len() {
            if GLOBAL_PROGRESS.is_cancelled() {
                GLOBAL_PROGRESS.finish(false);
                return Ok(false);
            }
            let mut f = zip.by_index(i).map_err(to_io_err)?;
            let n = io::copy(&mut f, &mut sink)?;
            GLOBAL_PROGRESS.add_bytes(n);
            GLOBAL_PROGRESS.inc_file();
        }
        GLOBAL_PROGRESS.finish(true);
        Ok(true)
    } else if is_tar_container(&lower) {
        GLOBAL_PROGRESS.reset(backing.len(), 1);
        let dec = open_tar_decoder(&backing, &lower)?;
        let mut archive = tar::Archive::new(dec);
        for item in archive.entries()? {
            if GLOBAL_PROGRESS.is_cancelled() {
                GLOBAL_PROGRESS.finish(false);
                return Ok(false);
            }
            let mut entry = item?;
            let n = io::copy(&mut entry, &mut sink)?;
            GLOBAL_PROGRESS.add_bytes(n);
            GLOBAL_PROGRESS.inc_file();
        }
        GLOBAL_PROGRESS.finish(true);
        Ok(true)
    } else if lower.ends_with(".7z") {
        let mut sz = ArchiveReader::new(backing.reader_from_start(), Password::empty())
            .map_err(to_io_err)?;
        let total_bytes: u64 = sz.archive().files.iter().map(|e| e.size).sum();
        let total_files = sz.archive().files.len() as u64;
        GLOBAL_PROGRESS.reset(total_bytes.max(backing.len()), total_files.max(1));

        let mut cancelled = false;
        let mut read_failed = false;
        let res = sz.for_each_entries(|entry: &ArchiveEntry, entry_reader: &mut dyn Read| {
            if GLOBAL_PROGRESS.is_cancelled() {
                cancelled = true;
                return Ok(false);
            }
            if entry.is_directory() {
                GLOBAL_PROGRESS.inc_file();
                return Ok(true);
            }
            match io::copy(entry_reader, &mut sink) {
                Ok(n) => {
                    GLOBAL_PROGRESS.add_bytes(n);
                    GLOBAL_PROGRESS.inc_file();
                    Ok(true)
                }
                Err(_) => {
                    read_failed = true;
                    Ok(false)
                }
            }
        });
        let ok = res.is_ok() && !cancelled && !read_failed;
        GLOBAL_PROGRESS.finish(ok);
        Ok(ok)
    } else {
        GLOBAL_PROGRESS.finish(false);
        Ok(false)
    }
}

fn collect_pack_files(
    path: &Path,
    rel_name: &str,
    out: &mut Vec<(PathBuf, String)>,
    total_bytes: &mut u64,
) -> io::Result<()> {
    let meta = fs::metadata(path)?;
    if meta.is_dir() {
        for entry in fs::read_dir(path)? {
            let entry = entry?;
            let child_rel = format!("{}/{}", rel_name, entry.file_name().to_string_lossy());
            collect_pack_files(&entry.path(), &child_rel, out, total_bytes)?;
        }
    } else {
        *total_bytes = total_bytes.saturating_add(meta.len());
        out.push((path.to_path_buf(), rel_name.to_string()));
    }
    Ok(())
}

fn immediate_child<'a>(full: &'a str, prefix: &str) -> Option<&'a str> {
    let rest = if prefix.is_empty() {
        full
    } else {
        full.strip_prefix(&format!("{}/", prefix))?
    };
    if rest.is_empty() {
        return None;
    }
    Some(rest.split('/').next().unwrap_or(rest))
}

fn is_zip_container(lower: &str) -> bool {
    lower.ends_with(".zip")
        || lower.ends_with(".apk")
        || lower.ends_with(".xapk")
        || lower.ends_with(".apks")
        || lower.ends_with(".apkm")
}

fn is_tar_container(lower: &str) -> bool {
    lower.contains(".tar")
        || lower.ends_with(".tgz")
        || lower.ends_with(".tbz2")
        || lower.ends_with(".txz")
        || lower.ends_with(".tzst")
}

fn to_io_err<E: std::fmt::Display>(err: E) -> io::Error {
    io::Error::new(io::ErrorKind::Other, err.to_string())
}
