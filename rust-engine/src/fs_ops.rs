use crate::index_bin::{write_binary_index, IndexEntry};
use crate::progress::GLOBAL_PROGRESS;
use std::collections::HashSet;
use std::fs::{self, File};
use std::io::{self, Read, Seek, SeekFrom, Write};
use std::os::unix::fs::MetadataExt;
use std::path::Path;
use std::time::UNIX_EPOCH;

const ARCHIVE_EXTENSIONS: &[&str] = &[
    "zip", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "zst", "rar", "iso", "cab",
    "apk", "xapk", "apks", "apkm",
];

const ZERO_COPY_CHUNK_BYTES: usize = 8 * 1024 * 1024;
const FALLBACK_BUF_BYTES: usize = 256 * 1024;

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
            fs::read_dir(entry.path())
                .map(|rd| rd.count() as u32)
                .unwrap_or(0)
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

#[cfg(any(target_os = "android", target_os = "linux"))]
fn should_fallback_zero_copy(err: &io::Error) -> bool {
    matches!(
        err.raw_os_error(),
        Some(
            libc::ENOSYS
                | libc::EXDEV
                | libc::EINVAL
                | libc::EOPNOTSUPP
                | libc::ESPIPE
                | libc::EPERM
                | libc::EACCES
                | libc::EBADF
        )
    )
}

#[cfg(any(target_os = "android", target_os = "linux"))]
fn try_copy_file_range(
    src: &mut File,
    dst: &mut File,
    file_len: u64,
    copied: &mut u64,
) -> io::Result<bool> {
    use std::os::unix::io::AsRawFd;

    let in_fd = src.as_raw_fd();
    let out_fd = dst.as_raw_fd();
    while *copied < file_len {
        if GLOBAL_PROGRESS.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
        }
        let remaining = (file_len - *copied).min(ZERO_COPY_CHUNK_BYTES as u64) as libc::size_t;
        // Raw syscall avoids hard-linking against Bionic API 34+ copy_file_range symbol.
        let n = unsafe {
            libc::syscall(
                libc::SYS_copy_file_range,
                in_fd,
                std::ptr::null_mut::<libc::loff_t>(),
                out_fd,
                std::ptr::null_mut::<libc::loff_t>(),
                remaining,
                0usize,
            )
        };
        if n > 0 {
            let chunk = n as u64;
            *copied += chunk;
            GLOBAL_PROGRESS.add_bytes(chunk);
        } else if n == 0 {
            break;
        } else {
            let err = io::Error::last_os_error();
            if err.raw_os_error() == Some(libc::EINTR) {
                continue;
            }
            if should_fallback_zero_copy(&err) {
                return Ok(false);
            }
            return Err(err);
        }
    }
    Ok(true)
}

#[cfg(any(target_os = "android", target_os = "linux"))]
fn try_sendfile(
    src: &mut File,
    dst: &mut File,
    file_len: u64,
    copied: &mut u64,
) -> io::Result<bool> {
    use std::os::unix::io::AsRawFd;

    // On 32-bit targets (armeabi-v7a), libc::off_t is 32-bit signed; skip sendfile >= 2 GiB.
    if i64::try_from(file_len).is_err() {
        return Ok(false);
    }
    #[cfg(target_pointer_width = "32")]
    if file_len > i32::MAX as u64 {
        return Ok(false);
    }

    let in_fd = src.as_raw_fd();
    let out_fd = dst.as_raw_fd();
    let mut off = *copied as libc::off_t;
    while *copied < file_len {
        if GLOBAL_PROGRESS.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
        }
        let remaining = (file_len - *copied).min(ZERO_COPY_CHUNK_BYTES as u64) as libc::size_t;
        // Parameter order for sendfile(2): out_fd FIRST, in_fd SECOND.
        let n = unsafe { libc::sendfile(out_fd, in_fd, &mut off, remaining) };
        if n > 0 {
            let chunk = n as u64;
            *copied += chunk;
            GLOBAL_PROGRESS.add_bytes(chunk);
        } else if n == 0 {
            break;
        } else {
            let err = io::Error::last_os_error();
            if err.raw_os_error() == Some(libc::EINTR) {
                continue;
            }
            if should_fallback_zero_copy(&err) {
                return Ok(false);
            }
            return Err(err);
        }
    }
    Ok(true)
}

/// Tiered zero-copy file copy on Android/Linux:
/// 1. `SYS_copy_file_range` syscall in 8 MiB chunks (kernel-space, works on API 24+ kernels >= 4.5)
/// 2. `sendfile` in 8 MiB chunks (guarded against 32-bit `off_t` overflow on `armeabi-v7a`)
/// 3. 256 KiB userspace `read`/`write` fallback for FUSE / cross-FS / older kernels.
///
/// Updates lock-free progress and honors mid-transfer cancellation across all tiers.
pub fn kernel_copy_file(src: &Path, dst: &Path) -> io::Result<u64> {
    let mut src_file = File::open(src)?;
    let file_len = src_file.metadata()?.len();
    let mut dst_file = File::create(dst)?;

    if file_len == 0 {
        return Ok(0);
    }

    let mut copied: u64 = 0;
    let copy_res: io::Result<u64> = (|| {
        #[cfg(any(target_os = "android", target_os = "linux"))]
        {
            if try_copy_file_range(&mut src_file, &mut dst_file, file_len, &mut copied)? {
                dst_file.flush()?;
                return Ok(copied);
            }
            if copied > 0 {
                src_file.seek(SeekFrom::Start(copied))?;
                dst_file.seek(SeekFrom::Start(copied))?;
            }
            if try_sendfile(&mut src_file, &mut dst_file, file_len, &mut copied)? {
                dst_file.flush()?;
                return Ok(copied);
            }
            if copied > 0 {
                src_file.seek(SeekFrom::Start(copied))?;
                dst_file.seek(SeekFrom::Start(copied))?;
            }
        }

        let mut buf = vec![0u8; FALLBACK_BUF_BYTES];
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
    })();

    if copy_res.is_err() {
        drop(dst_file);
        let _ = fs::remove_file(dst);
    }
    copy_res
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

        if let Err(err) = copy_tree(src, &target) {
            GLOBAL_PROGRESS.finish(false);
            return Err(err);
        }
        if is_move {
            let rm_res = if src.is_dir() {
                fs::remove_dir_all(src)
            } else {
                fs::remove_file(src)
            };
            if let Err(err) = rm_res {
                GLOBAL_PROGRESS.finish(false);
                return Err(err);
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
/// never clobber one another, rolling back cleanly on partial failure.
/// Returns the number of successfully renamed entries.
pub fn batch_rename(old_paths: &[String], new_paths: &[String]) -> usize {
    if old_paths.len() != new_paths.len() || old_paths.is_empty() {
        return 0;
    }

    let mut pairs: Vec<(&str, &str)> = Vec::with_capacity(old_paths.len());
    let mut seen_targets: HashSet<&str> = HashSet::with_capacity(old_paths.len());
    let source_set: HashSet<&str> = old_paths.iter().map(|s| s.as_str()).collect();

    for (o, n) in old_paths.iter().zip(new_paths.iter()) {
        if o == n || !Path::new(o).exists() {
            continue;
        }
        // Reject duplicate destinations or targets occupied by non-participating files.
        if !seen_targets.insert(n.as_str()) {
            return 0;
        }
        if Path::new(n).exists() && !source_set.contains(n.as_str()) {
            return 0;
        }
        pairs.push((o.as_str(), n.as_str()));
    }
    if pairs.is_empty() {
        return 0;
    }

    let nonce = std::time::SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);

    // Phase 1: Stage every source under a unique temporary name.
    let mut staged: Vec<(&str, String, &str)> = Vec::with_capacity(pairs.len());
    for (idx, (old_p, new_p)) in pairs.iter().enumerate() {
        let tmp_p = format!("{}.zrust_tmp_{}_{}", old_p, nonce, idx);
        if fs::rename(old_p, &tmp_p).is_ok() {
            staged.push((*old_p, tmp_p, *new_p));
        } else {
            // Roll back already staged entries before returning.
            for (orig_p, prev_tmp, _) in staged.into_iter().rev() {
                let _ = fs::rename(&prev_tmp, orig_p);
            }
            return 0;
        }
    }

    // Phase 2: Move staged entries into final targets; roll back on any failure.
    let mut committed: Vec<(&str, &str)> = Vec::with_capacity(staged.len());
    let mut failure_at: Option<usize> = None;
    for (idx, (orig_p, tmp_p, final_p)) in staged.iter().enumerate() {
        if !Path::new(final_p).exists() && fs::rename(tmp_p, final_p).is_ok() {
            committed.push((*orig_p, *final_p));
        } else {
            failure_at = Some(idx);
            break;
        }
    }

    if let Some(fail_idx) = failure_at {
        // Restore committed entries via temp names so cycles roll back cleanly without clobbering.
        let mut rollback_tmps: Vec<(&str, String)> = Vec::with_capacity(committed.len());
        for (i, (orig_p, final_p)) in committed.iter().enumerate() {
            let rb_tmp = format!("{}.zrust_rb_{}_{}", orig_p, nonce, i);
            if fs::rename(final_p, &rb_tmp).is_ok() {
                rollback_tmps.push((*orig_p, rb_tmp));
            }
        }
        for (orig_p, rb_tmp) in rollback_tmps {
            let _ = fs::rename(&rb_tmp, orig_p);
        }
        for (orig_p, tmp_p, _) in &staged[fail_idx..] {
            let _ = fs::rename(tmp_p, orig_p);
        }
        return 0;
    }

    committed.len()
}
