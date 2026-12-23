use std::fs::File;
use std::io::{self, BufWriter, Write};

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
pub fn write_binary_index(out_path: &str, entries: &[IndexEntry]) -> io::Result<()> {
    let count = u32::try_from(entries.len())
        .map_err(|_| io::Error::new(io::ErrorKind::InvalidData, "Too many index entries"))?;

    let file = File::create(out_path)?;
    let mut writer = BufWriter::with_capacity(64 * 1024, file);

    writer.write_all(INDEX_MAGIC)?;
    writer.write_all(&INDEX_VERSION.to_le_bytes())?;
    writer.write_all(&count.to_le_bytes())?;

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

pub(crate) fn write_len_prefixed<W: Write>(w: &mut W, bytes: &[u8]) -> io::Result<()> {
    let len = u16::try_from(bytes.len()).map_err(|_| {
        io::Error::new(
            io::ErrorKind::InvalidData,
            "Entry name or path exceeds 65535-byte ZRID/ZRAN limit",
        )
    })?;
    w.write_all(&len.to_le_bytes())?;
    w.write_all(bytes)
}
