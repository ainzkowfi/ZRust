use std::fs::File;
use std::io::{BufWriter, Write};

pub const INDEX_MAGIC: &[u8; 4] = b"ZRID";
pub const INDEX_VERSION: u32 = 1;

pub struct IndexEntry {
    pub name: String,
    pub path: String,
    pub is_dir: bool,
    pub is_archive: bool,
    pub size_bytes: u64,
    pub compressed_bytes: u64,
    pub modified_ms: i64,
    pub permissions_mask: u32,
    pub child_count: u32,
}

/// Serializes directory or archive listings to a binary index file so AIDL
/// never transfers a List<FileNode> across Android's 1MB Binder buffer.
pub fn write_binary_index(out_path: &str, entries: &[IndexEntry]) -> std::io::Result<()> {
    let file = File::create(out_path)?;
    let mut writer = BufWriter::with_capacity(64 * 1024, file);

    writer.write_all(INDEX_MAGIC)?;
    writer.write_all(&INDEX_VERSION.to_le_bytes())?;
    writer.write_all(&(entries.len() as u32).to_le_bytes())?;

    for entry in entries {
        let mut flags: u8 = 0;
        if entry.is_dir {
            flags |= 0x01;
        }
        if entry.is_archive {
            flags |= 0x02;
        }
        writer.write_all(&[flags])?;
        writer.write_all(&entry.size_bytes.to_le_bytes())?;
        writer.write_all(&entry.compressed_bytes.to_le_bytes())?;
        writer.write_all(&entry.modified_ms.to_le_bytes())?;
        writer.write_all(&entry.permissions_mask.to_le_bytes())?;
        writer.write_all(&entry.child_count.to_le_bytes())?;

        write_len_prefixed(&mut writer, entry.name.as_bytes())?;
        write_len_prefixed(&mut writer, entry.path.as_bytes())?;
    }

    writer.flush()
}

fn write_len_prefixed<W: Write>(w: &mut W, bytes: &[u8]) -> std::io::Result<()> {
    let len = bytes.len().min(u16::MAX as usize) as u16;
    w.write_all(&len.to_le_bytes())?;
    w.write_all(&bytes[..len as usize])
}
