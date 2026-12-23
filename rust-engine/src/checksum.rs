use crate::progress::GLOBAL_PROGRESS;
use crc32fast::Hasher as Crc32Hasher;
use md5::{Digest, Md5};
use sha1::Sha1;
use sha2::Sha256;
use std::fmt::Write as _;
use std::fs::File;
use std::io::{self, Read};

/// Computes CRC32, MD5, SHA-1, and SHA-256 in a single sequential buffered pass
/// and returns them formatted as "crc32|md5|sha1|sha256" in lowercase hex.
/// Updates `GLOBAL_PROGRESS` and honors cancellation inside the read loop.
pub fn compute_checksums(path: &str) -> io::Result<String> {
    let mut file = File::open(path)?;
    let total_size = file.metadata().map(|m| m.len()).unwrap_or(0);
    GLOBAL_PROGRESS.reset(total_size, 1);

    let mut crc = Crc32Hasher::new();
    let mut md5_hasher = Md5::new();
    let mut sha1_hasher = Sha1::new();
    let mut sha256_hasher = Sha256::new();

    let mut buf = vec![0u8; 256 * 1024];
    loop {
        if GLOBAL_PROGRESS.is_cancelled() {
            GLOBAL_PROGRESS.finish(false);
            return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
        }
        let n = match file.read(&mut buf) {
            Ok(bytes) => bytes,
            Err(err) => {
                GLOBAL_PROGRESS.finish(false);
                return Err(err);
            }
        };
        if n == 0 {
            break;
        }
        let slice = &buf[..n];
        crc.update(slice);
        md5_hasher.update(slice);
        sha1_hasher.update(slice);
        sha256_hasher.update(slice);
        GLOBAL_PROGRESS.add_bytes(n as u64);
    }

    let crc_val = crc.finalize();
    let md5_res = md5_hasher.finalize();
    let sha1_res = sha1_hasher.finalize();
    let sha256_res = sha256_hasher.finalize();

    let mut out = String::with_capacity(8 + 1 + 32 + 1 + 40 + 1 + 64);
    let _ = write!(out, "{:08x}|", crc_val);
    for b in md5_res.iter() {
        let _ = write!(out, "{:02x}", b);
    }
    out.push('|');
    for b in sha1_res.iter() {
        let _ = write!(out, "{:02x}", b);
    }
    out.push('|');
    for b in sha256_res.iter() {
        let _ = write!(out, "{:02x}", b);
    }

    GLOBAL_PROGRESS.inc_file();
    GLOBAL_PROGRESS.finish(true);
    Ok(out)
}
