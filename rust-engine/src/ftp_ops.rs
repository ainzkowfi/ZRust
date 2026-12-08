use crate::fs_ops::is_archive_name;
use crate::index_bin::{write_binary_index, IndexEntry};
use crate::progress::GLOBAL_PROGRESS;
use std::fs::{self, File};
use std::io::{self, BufReader, BufWriter, Read, Write};
use std::path::Path;
use std::time::Duration;
use suppaftp::types::{FileType, Mode};
use suppaftp::FtpStream;

struct ProgressReader<R: Read> {
    inner: R,
}

impl<R: Read> Read for ProgressReader<R> {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        if GLOBAL_PROGRESS.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "Cancelled"));
        }
        let n = self.inner.read(buf)?;
        if n > 0 {
            GLOBAL_PROGRESS.add_bytes(n as u64);
        }
        Ok(n)
    }
}

fn connect_and_login(
    host: &str,
    port: u16,
    user: &str,
    pass: &str,
    passive_mode: bool,
) -> Result<FtpStream, String> {
    let addr = format!("{}:{}", host.trim(), port);
    let mut ftp = FtpStream::connect_timeout(
        addr.parse()
            .or_else(|_| {
                use std::net::ToSocketAddrs;
                addr.to_socket_addrs()
                    .map_err(|e| format!("DNS resolution failed: {}", e))?
                    .next()
                    .ok_or_else(|| "No address found for host".to_string())
            })?,
        Duration::from_secs(12),
    )
    .map_err(|e| format!("Connect failed: {}", e))?;

    let _ = ftp.get_ref().set_read_timeout(Some(Duration::from_secs(30)));
    let _ = ftp.get_ref().set_write_timeout(Some(Duration::from_secs(30)));

    let login_user = if user.is_empty() { "anonymous" } else { user };
    ftp.login(login_user, pass)
        .map_err(|e| format!("Login failed: {}", e))?;

    ftp.set_mode(if passive_mode {
        Mode::Passive
    } else {
        Mode::Active
    });
    let _ = ftp.transfer_type(FileType::Binary);
    Ok(ftp)
}

fn join_remote(base: &str, name: &str) -> String {
    let b = base.trim_end_matches('/');
    if b.is_empty() {
        format!("/{}", name)
    } else {
        format!("{}/{}", b, name)
    }
}

/// Parses UNIX `ls -l` (and RouterOS FTP) or DOS-style `LIST` lines into `IndexEntry`.
fn parse_list_line(line: &str, parent_dir: &str) -> Option<IndexEntry> {
    let trimmed = line.trim();
    if trimmed.is_empty() || trimmed.starts_with("total ") {
        return None;
    }

    // UNIX style: drwxr-xr-x 1 user group 4096 Dec 07 12:00 name
    let first = trimmed.chars().next()?;
    if matches!(first, 'd' | '-' | 'l' | 'b' | 'c' | 'p' | 's') {
        let mut parts = Vec::with_capacity(9);
        let mut rest = trimmed;
        for _ in 0..8 {
            rest = rest.trim_start();
            if let Some(ws) = rest.find(char::is_whitespace) {
                parts.push(&rest[..ws]);
                rest = &rest[ws..];
            } else {
                return None;
            }
        }
        let name = rest.trim_start();
        if name.is_empty() || name == "." || name == ".." {
            return None;
        }
        let clean_name = if first == 'l' {
            name.split(" -> ").next().unwrap_or(name)
        } else {
            name
        };
        let is_dir = first == 'd';
        let size_bytes = if is_dir {
            0
        } else {
            parts.get(4).and_then(|s| s.parse::<u64>().ok()).unwrap_or(0)
        };
        return Some(IndexEntry {
            name: clean_name.to_string(),
            path: join_remote(parent_dir, clean_name),
            is_dir,
            is_archive: !is_dir && is_archive_name(clean_name),
            size_bytes,
            compressed_bytes: size_bytes,
            modified_ms: 0,
            permissions_mask: if is_dir { 0o755 } else { 0o644 },
            child_count: 0,
        });
    }

    // DOS / IIS style: MM-DD-YY HH:MMAM <DIR>|size name
    let tokens: Vec<&str> = trimmed.split_whitespace().collect();
    if tokens.len() >= 4 {
        let is_dir = tokens[2].eq_ignore_ascii_case("<DIR>");
        let size_bytes = if is_dir {
            0
        } else {
            tokens[2].parse::<u64>().unwrap_or(0)
        };
        if let Some(idx) = trimmed.find(tokens[2]) {
            let after_size = trimmed[idx + tokens[2].len()..].trim_start();
            if after_size != "." && after_size != ".." && !after_size.is_empty() {
                return Some(IndexEntry {
                    name: after_size.to_string(),
                    path: join_remote(parent_dir, after_size),
                    is_dir,
                    is_archive: !is_dir && is_archive_name(after_size),
                    size_bytes,
                    compressed_bytes: size_bytes,
                    modified_ms: 0,
                    permissions_mask: if is_dir { 0o755 } else { 0o644 },
                    child_count: 0,
                });
            }
        }
    }

    None
}

pub fn ftp_connect_and_list(
    host: &str,
    port: u16,
    user: &str,
    pass: &str,
    remote_path: &str,
    passive_mode: bool,
    index_out_path: &str,
) -> Result<String, String> {
    let mut ftp = connect_and_login(host, port, user, pass, passive_mode)?;
    let target = if remote_path.trim().is_empty() {
        "/"
    } else {
        remote_path.trim()
    };
    ftp.cwd(target)
        .map_err(|e| format!("Failed to open {}: {}", target, e))?;

    let lines = ftp
        .list(None)
        .map_err(|e| format!("LIST failed: {}", e))?;
    let _ = ftp.quit();

    let mut entries = Vec::with_capacity(lines.len());
    for line in &lines {
        if let Some(entry) = parse_list_line(line, target) {
            entries.push(entry);
        }
    }

    write_binary_index(index_out_path, &entries)
        .map_err(|e| format!("Index write failed: {}", e))?;
    Ok(index_out_path.to_string())
}

pub fn ftp_download(
    host: &str,
    port: u16,
    user: &str,
    pass: &str,
    remote_file_path: &str,
    local_dest_path: &str,
    passive_mode: bool,
) -> bool {
    let Ok(mut ftp) = connect_and_login(host, port, user, pass, passive_mode) else {
        GLOBAL_PROGRESS.finish(false);
        return false;
    };

    let total_size = ftp.size(remote_file_path).unwrap_or(0) as u64;
    GLOBAL_PROGRESS.reset(total_size, 1);

    let dest = Path::new(local_dest_path);
    if let Some(parent) = dest.parent() {
        let _ = fs::create_dir_all(parent);
    }

    let ok = ftp
        .retr(remote_file_path, |reader| {
            let file = File::create(dest).map_err(|e| suppaftp::FtpError::ConnectionError(e))?;
            let mut writer = BufWriter::with_capacity(128 * 1024, file);
            let mut buf = vec![0u8; 128 * 1024];
            loop {
                if GLOBAL_PROGRESS.is_cancelled() {
                    return Err(suppaftp::FtpError::ConnectionError(io::Error::new(
                        io::ErrorKind::Interrupted,
                        "Cancelled",
                    )));
                }
                let n = reader
                    .read(&mut buf)
                    .map_err(suppaftp::FtpError::ConnectionError)?;
                if n == 0 {
                    break;
                }
                writer
                    .write_all(&buf[..n])
                    .map_err(suppaftp::FtpError::ConnectionError)?;
                GLOBAL_PROGRESS.add_bytes(n as u64);
            }
            writer
                .flush()
                .map_err(suppaftp::FtpError::ConnectionError)?;
            Ok(())
        })
        .is_ok();

    if ok {
        GLOBAL_PROGRESS.inc_file();
    }
    GLOBAL_PROGRESS.finish(ok && !GLOBAL_PROGRESS.is_cancelled());
    let _ = ftp.quit();
    ok
}

pub fn ftp_upload(
    host: &str,
    port: u16,
    user: &str,
    pass: &str,
    local_file_path: &str,
    remote_dest_path: &str,
    passive_mode: bool,
) -> bool {
    let Ok(file) = File::open(local_file_path) else {
        GLOBAL_PROGRESS.finish(false);
        return false;
    };
    let total_size = file.metadata().map(|m| m.len()).unwrap_or(0);
    GLOBAL_PROGRESS.reset(total_size, 1);

    let Ok(mut ftp) = connect_and_login(host, port, user, pass, passive_mode) else {
        GLOBAL_PROGRESS.finish(false);
        return false;
    };

    if let Some(parent) = Path::new(remote_dest_path).parent() {
        let p = parent.to_string_lossy();
        if !p.is_empty() && p != "/" {
            let _ = ftp.mkdir(p.as_ref());
        }
    }

    let mut reader = ProgressReader {
        inner: BufReader::with_capacity(128 * 1024, file),
    };
    let ok = ftp.put_file(remote_dest_path, &mut reader).is_ok();
    if ok {
        GLOBAL_PROGRESS.inc_file();
    }
    GLOBAL_PROGRESS.finish(ok && !GLOBAL_PROGRESS.is_cancelled());
    let _ = ftp.quit();
    ok
}

pub fn ftp_delete(
    host: &str,
    port: u16,
    user: &str,
    pass: &str,
    remote_path: &str,
    is_directory: bool,
    passive_mode: bool,
) -> bool {
    let Ok(mut ftp) = connect_and_login(host, port, user, pass, passive_mode) else {
        return false;
    };
    let ok = if is_directory {
        ftp.rmdir(remote_path).is_ok() || ftp.rm(remote_path).is_ok()
    } else {
        ftp.rm(remote_path).is_ok() || ftp.rmdir(remote_path).is_ok()
    };
    let _ = ftp.quit();
    ok
}

pub fn ftp_rename(
    host: &str,
    port: u16,
    user: &str,
    pass: &str,
    old_remote_path: &str,
    new_remote_path: &str,
    passive_mode: bool,
) -> bool {
    let Ok(mut ftp) = connect_and_login(host, port, user, pass, passive_mode) else {
        return false;
    };
    let ok = ftp.rename(old_remote_path, new_remote_path).is_ok();
    let _ = ftp.quit();
    ok
}

pub fn ftp_mkdir(
    host: &str,
    port: u16,
    user: &str,
    pass: &str,
    remote_path: &str,
    passive_mode: bool,
) -> bool {
    let Ok(mut ftp) = connect_and_login(host, port, user, pass, passive_mode) else {
        return false;
    };
    let ok = ftp.mkdir(remote_path).is_ok();
    let _ = ftp.quit();
    ok
}
