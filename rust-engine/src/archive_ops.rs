use crate::index_bin::{write_binary_index, IndexEntry};
use crate::progress::GLOBAL_PROGRESS;
use bzip2::read::BzDecoder;
use bzip2::write::BzEncoder;
use flate2::read::GzDecoder;
use flate2::write::GzEncoder;
use lzma_rust2::{XzOptions, XzReader, XzWriter};
use memmap2::Mmap;
use rayon::prelude::*;
use std::fs::{self, File};
use std::io::{self, Cursor, Read, Write};
use std::path::{Component, Path, PathBuf};

fn sanitize_rel_path(dest_root: &Path, entry_name: &str) -> Option<PathBuf> {
    let mut out = dest_root.to_path_buf();
    for comp in Path::new(entry_name).components() {
        match comp {
            Component::Normal(p) => out.push(p),
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => return None,
        }
    }
    Some(out)
}

fn open_tar_decoder<'a>(data: &'a [u8], lower: &str) -> Box<dyn Read + 'a> {
    let cursor = Cursor::new(data);
    if lower.ends_with(".tar.gz") || lower.ends_with(".tgz") {
        Box::new(GzDecoder::new(cursor))
    } else if lower.ends_with(".tar.bz2") || lower.ends_with(".tbz2") {
        Box::new(BzDecoder::new(cursor))
    } else if lower.ends_with(".tar.xz") || lower.ends_with(".txz") {
        Box::new(XzReader::new(cursor))
    } else if lower.ends_with(".tar.zst") || lower.ends_with(".tzst") {
        match ruzstd::decoding::StreamingDecoder::new(cursor) {
            Ok(dec) => Box::new(dec),
            Err(_) => Box::new(Cursor::new(&[][..])),
        }
    } else {
        Box::new(cursor)
    }
}

pub fn list_archive_to_bin(archive_path: &str, sub_path: &str, out_path: &str) -> io::Result<()> {
    let file = File::open(archive_path)?;
    let mmap = unsafe { Mmap::map(&file)? };
    let lower = archive_path.to_ascii_lowercase();
    let prefix = sub_path.trim_matches('/');

    let mut entries = Vec::new();
    if is_zip_container(&lower) {
        let reader = Cursor::new(&mmap[..]);
        let mut zip = zip::ZipArchive::new(reader).map_err(to_io_err)?;
        for i in 0..zip.len() {
            let f = zip.by_index_raw(i).map_err(to_io_err)?;
            let name_clean = f.name().trim_matches('/');
            if let Some(child_name) = immediate_child(name_clean, prefix) {
                entries.push(IndexEntry {
                    name: child_name.to_string(),
                    path: if prefix.is_empty() {
                        child_name.to_string()
                    } else {
                        format!("{}/{}", prefix, child_name)
                    },
                    is_dir: f.is_dir() || (name_clean != child_name && !prefix.is_empty()),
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
        let reader = Cursor::new(&mmap[..]);
        let sz = sevenz_rust::SevenZReader::new(
            reader,
            mmap.len() as u64,
            sevenz_rust::Password::empty(),
        )
        .map_err(to_io_err)?;
        for e in &sz.archive().files {
            let name_clean = e.name().trim_matches('/');
            if let Some(child_name) = immediate_child(name_clean, prefix) {
                entries.push(IndexEntry {
                    name: child_name.to_string(),
                    path: name_clean.to_string(),
                    is_dir: e.is_directory(),
                    is_archive: false,
                    size_bytes: e.size(),
                    compressed_bytes: e.compressed_size,
                    modified_ms: 0,
                    permissions_mask: 0o644,
                    child_count: 0,
                });
            }
        }
    } else if lower.ends_with(".rar") {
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
    } else if lower.contains(".tar")
        || lower.ends_with(".tgz")
        || lower.ends_with(".tbz2")
        || lower.ends_with(".txz")
        || lower.ends_with(".tzst")
    {
        let dec = open_tar_decoder(&mmap[..], &lower);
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
            size_bytes: mmap.len() as u64,
            compressed_bytes: mmap.len() as u64,
            modified_ms: 0,
            permissions_mask: 0o644,
            child_count: 0,
        });
    }

    write_binary_index(out_path, &entries)
}

pub fn extract_archive(archive_path: &str, dest_dir: &str) -> io::Result<()> {
    let dest_root = Path::new(dest_dir);
    fs::create_dir_all(dest_root)?;
    let lower = archive_path.to_ascii_lowercase();

    if is_zip_container(&lower) {
        let file = File::open(archive_path)?;
        let mmap = unsafe { Mmap::map(&file)? };
        let mut zip = zip::ZipArchive::new(Cursor::new(&mmap[..])).map_err(to_io_err)?;
        let total_files = zip.len() as u64;
        let mut total_bytes = 0u64;
        for i in 0..zip.len() {
            if let Ok(entry) = zip.by_index_raw(i) {
                total_bytes += entry.size();
            }
        }
        GLOBAL_PROGRESS.reset(total_bytes, total_files);

        let indices: Vec<usize> = (0..zip.len()).collect();
        let mmap_ref: &[u8] = &mmap[..];
        let result: io::Result<()> = indices.into_par_iter().try_for_each(|idx| {
            if GLOBAL_PROGRESS.is_cancelled() {
                return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
            }
            let mut local_zip = zip::ZipArchive::new(Cursor::new(mmap_ref)).map_err(to_io_err)?;
            let mut entry = local_zip.by_index(idx).map_err(to_io_err)?;
            let Some(out_path) = sanitize_rel_path(dest_root, entry.name()) else {
                return Ok(());
            };
            if entry.is_dir() {
                fs::create_dir_all(&out_path)?;
            } else {
                if let Some(parent) = out_path.parent() {
                    fs::create_dir_all(parent)?;
                }
                let mut out_file = File::create(&out_path)?;
                let mut buf = [0u8; 64 * 1024];
                loop {
                    if GLOBAL_PROGRESS.is_cancelled() {
                        return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
                    }
                    let n = entry.read(&mut buf)?;
                    if n == 0 {
                        break;
                    }
                    out_file.write_all(&buf[..n])?;
                    GLOBAL_PROGRESS.add_bytes(n as u64);
                }
                GLOBAL_PROGRESS.inc_file();
            }
            Ok(())
        });
        GLOBAL_PROGRESS.finish(result.is_ok());
        result
    } else if lower.ends_with(".7z") {
        let meta = fs::metadata(archive_path)?;
        GLOBAL_PROGRESS.reset(meta.len(), 1);
        let res = sevenz_rust::decompress_file(archive_path, dest_dir).map_err(to_io_err);
        GLOBAL_PROGRESS.finish(res.is_ok());
        res
    } else if lower.ends_with(".rar") {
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
    } else if lower.contains(".tar")
        || lower.ends_with(".tgz")
        || lower.ends_with(".tbz2")
        || lower.ends_with(".txz")
        || lower.ends_with(".tzst")
    {
        let file = File::open(archive_path)?;
        let mmap = unsafe { Mmap::map(&file)? };
        GLOBAL_PROGRESS.reset(mmap.len() as u64, 1);
        let dec = open_tar_decoder(&mmap[..], &lower);
        let mut archive = tar::Archive::new(dec);
        let mut buf = [0u8; 64 * 1024];
        for item in archive.entries()? {
            if GLOBAL_PROGRESS.is_cancelled() {
                GLOBAL_PROGRESS.finish(false);
                return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
            }
            let mut entry = item?;
            let rel = entry.path()?.to_string_lossy().into_owned();
            let Some(target) = sanitize_rel_path(dest_root, &rel) else {
                continue;
            };
            if entry.header().entry_type().is_dir() {
                fs::create_dir_all(&target)?;
            } else {
                if let Some(parent) = target.parent() {
                    fs::create_dir_all(parent)?;
                }
                let mut out = File::create(&target)?;
                loop {
                    let n = entry.read(&mut buf)?;
                    if n == 0 {
                        break;
                    }
                    out.write_all(&buf[..n])?;
                    GLOBAL_PROGRESS.add_bytes(n as u64);
                }
                GLOBAL_PROGRESS.inc_file();
            }
        }
        GLOBAL_PROGRESS.finish(true);
        Ok(())
    } else {
        let file = File::open(archive_path)?;
        let mmap = unsafe { Mmap::map(&file)? };
        GLOBAL_PROGRESS.reset(mmap.len() as u64, 1);
        let out_name = Path::new(archive_path)
            .file_stem()
            .map(|s| s.to_string_lossy().into_owned())
            .unwrap_or_else(|| "extracted".to_string());
        let target = sanitize_rel_path(dest_root, &out_name)
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "Invalid output name"))?;
        let mut out = File::create(&target)?;
        let cursor = Cursor::new(&mmap[..]);
        if lower.ends_with(".gz") {
            let mut dec = GzDecoder::new(cursor);
            let n = io::copy(&mut dec, &mut out)?;
            GLOBAL_PROGRESS.add_bytes(n);
        } else if lower.ends_with(".bz2") {
            let mut dec = BzDecoder::new(cursor);
            let n = io::copy(&mut dec, &mut out)?;
            GLOBAL_PROGRESS.add_bytes(n);
        } else if lower.ends_with(".xz") {
            let mut dec = XzReader::new(cursor);
            let n = io::copy(&mut dec, &mut out)?;
            GLOBAL_PROGRESS.add_bytes(n);
        } else if lower.ends_with(".zst") {
            let mut dec = ruzstd::decoding::StreamingDecoder::new(cursor).map_err(to_io_err)?;
            let n = io::copy(&mut dec, &mut out)?;
            GLOBAL_PROGRESS.add_bytes(n);
        } else {
            GLOBAL_PROGRESS.finish(false);
            return Err(io::Error::new(io::ErrorKind::Unsupported, "Unsupported archive format"));
        }
        GLOBAL_PROGRESS.inc_file();
        GLOBAL_PROGRESS.finish(true);
        Ok(())
    }
}

pub fn create_archive(
    output_path: &str,
    sources: &[String],
    format: &str,
    level: i32,
) -> io::Result<()> {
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

    let fmt = format.to_ascii_lowercase();
    if fmt == "7z" {
        let mut sz = sevenz_rust::SevenZWriter::create(output_path).map_err(to_io_err)?;
        for (abs_path, rel_name) in &files_to_pack {
            if GLOBAL_PROGRESS.is_cancelled() {
                GLOBAL_PROGRESS.finish(false);
                return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
            }
            let meta = fs::metadata(abs_path)?;
            sz.push_archive_entry(
                sevenz_rust::SevenZArchiveEntry::from_path(abs_path, rel_name.clone()),
                Some(File::open(abs_path)?),
            )
            .map_err(to_io_err)?;
            GLOBAL_PROGRESS.add_bytes(meta.len());
            GLOBAL_PROGRESS.inc_file();
        }
        sz.finish().map_err(to_io_err)?;
    } else if fmt == "tar" || fmt == "tar.gz" || fmt == "tgz" || fmt == "tar.bz2" || fmt == "tar.xz" {
        let out_file = File::create(output_path)?;
        let lvl = level.clamp(0, 9) as u32;
        let writer: Box<dyn Write> = match fmt.as_str() {
            "tar.gz" | "tgz" => Box::new(GzEncoder::new(out_file, flate2::Compression::new(lvl))),
            "tar.bz2" => Box::new(BzEncoder::new(out_file, bzip2::Compression::new(lvl.max(1)))),
            "tar.xz" => Box::new(XzWriter::new(out_file, XzOptions::with_preset(lvl)).auto_finish()),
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

        let mut buf = vec![0u8; 256 * 1024];
        for (abs_path, rel_name) in &files_to_pack {
            if GLOBAL_PROGRESS.is_cancelled() {
                GLOBAL_PROGRESS.finish(false);
                return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
            }
            zip.start_file(rel_name, options).map_err(to_io_err)?;
            let mut f = File::open(abs_path)?;
            loop {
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
    let mmap = unsafe { Mmap::map(&file)? };
    let lower = archive_path.to_ascii_lowercase();
    if is_zip_container(&lower) {
        let mut zip = zip::ZipArchive::new(Cursor::new(&mmap[..])).map_err(to_io_err)?;
        GLOBAL_PROGRESS.reset(mmap.len() as u64, zip.len() as u64);
        let mut sink = io::sink();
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
    } else if lower.contains(".tar")
        || lower.ends_with(".tgz")
        || lower.ends_with(".tbz2")
        || lower.ends_with(".txz")
        || lower.ends_with(".tzst")
    {
        GLOBAL_PROGRESS.reset(mmap.len() as u64, 1);
        let dec = open_tar_decoder(&mmap[..], &lower);
        let mut archive = tar::Archive::new(dec);
        let mut sink = io::sink();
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
        GLOBAL_PROGRESS.reset(mmap.len() as u64, 1);
        let reader = Cursor::new(&mmap[..]);
        let sz = sevenz_rust::SevenZReader::new(
            reader,
            mmap.len() as u64,
            sevenz_rust::Password::empty(),
        )
        .map_err(to_io_err)?;
        let ok = !sz.archive().files.is_empty();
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
        *total_bytes += meta.len();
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

fn to_io_err<E: std::fmt::Display>(err: E) -> io::Error {
    io::Error::new(io::ErrorKind::Other, err.to_string())
}
