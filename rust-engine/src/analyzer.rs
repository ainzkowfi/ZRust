use crate::progress::GLOBAL_PROGRESS;
use rayon::prelude::*;
use std::fs::{self, File};
use std::io::{self, BufWriter, Write};
use std::path::Path;
use walkdir::WalkDir;

const MAGIC: &[u8; 4] = b"ZRAN";
const VERSION: u32 = 1;

pub struct StorageEntry {
    pub is_dir: bool,
    pub size_bytes: u64,
    pub file_count: u64,
    pub name: String,
    pub path: String,
}

fn scan_directory_totals(dir_path: &Path) -> (u64, u64) {
    let mut total_bytes: u64 = 0;
    let mut file_count: u64 = 0;

    for entry in WalkDir::new(dir_path).follow_links(false).into_iter().flatten() {
        if GLOBAL_PROGRESS.is_cancelled() {
            break;
        }
        if entry.file_type().is_file() {
            let len = entry.metadata().map(|m| m.len()).unwrap_or(0);
            total_bytes = total_bytes.saturating_add(len);
            file_count = file_count.saturating_add(1);
            GLOBAL_PROGRESS.add_bytes(len);
            GLOBAL_PROGRESS.inc_file();
        }
    }
    (total_bytes, file_count)
}

/// Parallel directory space analyzer using rayon + walkdir over raw filesystem paths
/// (e.g. /data/media/0 when FUSE bypass is active). Serializes sorted results to
/// binary file `out_path` using "ZRAN" v1 layout to avoid Binder transaction limits.
pub fn analyze_storage_to_bin(root_path: &str, out_path: &str) -> io::Result<()> {
    GLOBAL_PROGRESS.reset(0, 0);

    let root = Path::new(root_path);
    let read_dir = fs::read_dir(root)?;

    let mut subdirs = Vec::new();
    let mut loose_bytes: u64 = 0;
    let mut loose_count: u64 = 0;

    for item in read_dir.flatten() {
        let p = item.path();
        let meta = match fs::symlink_metadata(&p) {
            Ok(m) => m,
            Err(_) => continue,
        };
        if meta.is_dir() {
            let name = item.file_name().to_string_lossy().into_owned();
            subdirs.push((name, p));
        } else if meta.is_file() {
            loose_bytes = loose_bytes.saturating_add(meta.len());
            loose_count = loose_count.saturating_add(1);
        }
    }

    let mut entries: Vec<StorageEntry> = subdirs
        .into_par_iter()
        .map(|(name, path_buf)| {
            let (size_bytes, file_count) = scan_directory_totals(&path_buf);
            StorageEntry {
                is_dir: true,
                size_bytes,
                file_count,
                name,
                path: path_buf.to_string_lossy().into_owned(),
            }
        })
        .collect();

    if loose_count > 0 {
        entries.push(StorageEntry {
            is_dir: false,
            size_bytes: loose_bytes,
            file_count: loose_count,
            name: "(Loose Files)".to_string(),
            path: root_path.to_string(),
        });
    }

    entries.sort_by(|a, b| b.size_bytes.cmp(&a.size_bytes));
    write_analysis_bin(out_path, &entries)?;
    GLOBAL_PROGRESS.finish(!GLOBAL_PROGRESS.is_cancelled());
    Ok(())
}

fn write_analysis_bin(out_path: &str, entries: &[StorageEntry]) -> io::Result<()> {
    if let Some(parent) = Path::new(out_path).parent() {
        let _ = fs::create_dir_all(parent);
    }
    let file = File::create(out_path)?;
    let mut w = BufWriter::with_capacity(64 * 1024, file);

    w.write_all(MAGIC)?;
    w.write_all(&VERSION.to_le_bytes())?;
    w.write_all(&(entries.len() as u32).to_le_bytes())?;

    for e in entries {
        w.write_all(&[if e.is_dir { 1u8 } else { 0u8 }])?;
        w.write_all(&e.size_bytes.to_le_bytes())?;
        w.write_all(&e.file_count.to_le_bytes())?;

        let nb = e.name.as_bytes();
        let nlen = nb.len().min(u16::MAX as usize) as u16;
        w.write_all(&nlen.to_le_bytes())?;
        w.write_all(&nb[..nlen as usize])?;

        let pb = e.path.as_bytes();
        let plen = pb.len().min(u16::MAX as usize) as u16;
        w.write_all(&plen.to_le_bytes())?;
        w.write_all(&pb[..plen as usize])?;
    }

    w.flush()
}
