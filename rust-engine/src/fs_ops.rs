use crate::index_bin::{write_binary_index, IndexEntry};
use crate::progress::GLOBAL_PROGRESS;
use std::fs::{self, File};
use std::io::{self, Read, Write};
use std::os::unix::fs::MetadataExt;
use std::path::Path;
use std::time::UNIX_EPOCH;

const ARCHIVE_EXTENSIONS: &[&str] = &[
    "zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "zst", "rar", "iso", "cab",
    "apk", "xapk", "apks", "apkm",
];

pub fn is_archive_name(name: &str) -> bool {
    let lower = name.to_ascii_lowercase();
    ARCHIVE_EXTENSIONS
        .iter()
        .any(|ext| lower.ends_with(&format!(".{}", ext)))
}

pub fn list_directory_to_bin(dir_path: &str, out_path: &str, show_hidden: bool) -> io::Result<()> {
    let mut entries = Vec::new();
    for item in fs::read_dir(dir_path)? {
        let entry = match item {
            Ok(e) => e,
            Err(_) => continue,
        };
        let name = entry.file_name().to_string_lossy().into_owned();
        if !show_hidden && name.starts_with('.') {
            continue;
        }
        let path_str = entry.path().to_string_lossy().into_owned();
        let meta = fs::symlink_metadata(entry.path()).ok();
        let is_dir = meta.as_ref().map(|m| m.is_dir()).unwrap_or(false);
        let size_bytes = meta.as_ref().map(|m| m.len()).unwrap_or(0);
        let modified_ms = meta
            .as_ref()
            .and_then(|m| m.modified().ok())
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_millis() as i64)
            .unwrap_or(0);
        let permissions_mask = meta.as_ref().map(|m| m.mode() & 0o777).unwrap_or(0);
        let child_count = if is_dir {
            fs::read_dir(entry.path()).map(|rd| rd.count() as u32).unwrap_or(0)
        } else {
            0
        };

        entries.push(IndexEntry {
            is_archive: !is_dir && is_archive_name(&name),
            name,
            path: path_str,
            is_dir,
            size_bytes,
            compressed_bytes: size_bytes,
            modified_ms,
            permissions_mask,
            child_count,
        });
    }
    write_binary_index(out_path, &entries)
}

/// Portable high-throughput chunked file copy compatible with all Android NDK API levels,
/// updating lock-free atomic progress and honoring mid-transfer cancellation.
pub fn kernel_copy_file(src: &Path, dst: &Path) -> io::Result<u64> {
    let mut src_file = File::open(src)?;
    let mut dst_file = File::create(dst)?;

    let mut copied: u64 = 0;
    let mut buf = vec![0u8; 256 * 1024];
    loop {
        if GLOBAL_PROGRESS.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
        }
        let n = src_file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        dst_file.write_all(&buf[..n])?;
        let chunk = n as u64;
        copied += chunk;
        GLOBAL_PROGRESS.add_bytes(chunk);
    }
    dst_file.flush()?;
    Ok(copied)
}

pub fn copy_or_move_recursive(sources: &[String], dest_dir: &str, is_move: bool) -> io::Result<()> {
    let dest_root = Path::new(dest_dir);
    fs::create_dir_all(dest_root)?;

    let mut total_bytes = 0u64;
    let mut total_files = 0u64;
    for s in sources {
        accumulate_stats(Path::new(s), &mut total_bytes, &mut total_files);
    }
    GLOBAL_PROGRESS.reset(total_bytes, total_files);

    for src_str in sources {
        if GLOBAL_PROGRESS.is_cancelled() {
            GLOBAL_PROGRESS.finish(false);
            return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
        }
        let src = Path::new(src_str);
        let name = src.file_name().unwrap_or_default();
        let target = dest_root.join(name);

        if is_move && fs::rename(src, &target).is_ok() {
            let mut moved_bytes = 0u64;
            let mut moved_files = 0u64;
            accumulate_stats(&target, &mut moved_bytes, &mut moved_files);
            GLOBAL_PROGRESS.add_bytes(moved_bytes);
            for _ in 0..moved_files {
                GLOBAL_PROGRESS.inc_file();
            }
            continue;
        }

        copy_tree(src, &target)?;
        if is_move {
            if src.is_dir() {
                fs::remove_dir_all(src)?;
            } else {
                fs::remove_file(src)?;
            }
        }
    }
    GLOBAL_PROGRESS.finish(true);
    Ok(())
}

fn copy_tree(src: &Path, dst: &Path) -> io::Result<()> {
    if GLOBAL_PROGRESS.is_cancelled() {
        return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
    }
    if src.is_dir() {
        fs::create_dir_all(dst)?;
        for entry in fs::read_dir(src)? {
            let entry = entry?;
            copy_tree(&entry.path(), &dst.join(entry.file_name()))?;
        }
    } else {
        if let Some(parent) = dst.parent() {
            fs::create_dir_all(parent)?;
        }
        kernel_copy_file(src, dst)?;
        GLOBAL_PROGRESS.inc_file();
    }
    Ok(())
}

fn accumulate_stats(path: &Path, bytes: &mut u64, files: &mut u64) {
    if let Ok(meta) = fs::symlink_metadata(path) {
        if meta.is_dir() {
            if let Ok(rd) = fs::read_dir(path) {
                for entry in rd.flatten() {
                    accumulate_stats(&entry.path(), bytes, files);
                }
            }
        } else {
            *bytes += meta.len();
            *files += 1;
        }
    }
}

/// Performs two-phase atomic batch rename so overlapping target names (e.g. a->b, b->c)
/// never clobber one another. Returns number of successfully renamed entries.
pub fn batch_rename(old_paths: &[String], new_paths: &[String]) -> usize {
    if old_paths.len() != new_paths.len() || old_paths.is_empty() {
        return 0;
    }

    let mut pairs: Vec<(&str, &str)> = Vec::with_capacity(old_paths.len());
    for (o, n) in old_paths.iter().zip(new_paths.iter()) {
        if o != n && Path::new(o).exists() {
            pairs.push((o.as_str(), n.as_str()));
        }
    }
    if pairs.is_empty() {
        return 0;
    }

    let nonce = std::time::SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);

    let mut staged: Vec<(String, &str)> = Vec::with_capacity(pairs.len());
    for (idx, (old_p, new_p)) in pairs.iter().enumerate() {
        let tmp_p = format!("{}.zrust_tmp_{}_{}", old_p, nonce, idx);
        if fs::rename(old_p, &tmp_p).is_ok() {
            staged.push((tmp_p, *new_p));
        }
    }

    let mut renamed_count = 0usize;
    for (tmp_p, final_p) in staged {
        if !Path::new(final_p).exists() && fs::rename(&tmp_p, final_p).is_ok() {
            renamed_count += 1;
        } else {
            // Best-effort restore original path if target conflicted
            if let Some(orig) = tmp_p.split(".zrust_tmp_").next() {
                let _ = fs::rename(&tmp_p, orig);
            }
        }
    }
    renamed_count
}
