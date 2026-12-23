use crate::fs_ops::is_archive_name;
use crate::index_bin::{write_binary_index, IndexEntry};
use crate::progress::GLOBAL_PROGRESS;
use std::collections::HashMap;
use std::fs::{self, File};
use std::io::{self, BufReader, BufWriter, Read, Write};
use std::net::ToSocketAddrs;
use std::path::Path;
use std::sync::{Mutex, OnceLock};
use std::time::Duration;
use suppaftp::types::{FileType, Mode};
use suppaftp::FtpStream;

// Optional FTPS note: when compiled with `--features ftps`, `suppaftp/rustls`
// is enabled so a future `RustlsFtpStream` + `RustlsConnector` path can upgrade
// cleartext control/data sockets without impacting default NDK builds.

const MAX_CACHED_SESSIONS: usize = 4;

#[derive(Clone, Hash, PartialEq, Eq)]
struct SessionKey {
    host: String,
    port: u16,
    user: String,
    pass: String,
    passive_mode: bool,
}

impl SessionKey {
    fn new(host: &str, port: u16, user: &str, pass: &str, passive_mode: bool) -> Self {
        Self {
            host: host.trim().to_string(),
            port,
            user: user.to_string(),
            pass: pass.to_string(),
            passive_mode,
        }
    }
}

static SESSION_CACHE: OnceLock<Mutex<HashMap<SessionKey, FtpStream>>> = OnceLock::new();
static SESSION_IDS: OnceLock<Mutex<HashMap<String, SessionKey>>> = OnceLock::new();

fn session_cache() -> &'static Mutex<HashMap<SessionKey, FtpStream>> {
    SESSION_CACHE.get_or_init(|| Mutex::new(HashMap::new()))
}

fn session_ids() -> &'static Mutex<HashMap<String, SessionKey>> {
    SESSION_IDS.get_or_init(|| Mutex::new(HashMap::new()))
}

fn take_cached_session(key: &SessionKey) -> Option<FtpStream> {
    let mut guard = session_cache().lock().unwrap_or_else(|e| e.into_inner());
    guard.remove(key)
}

fn store_cached_session(key: &SessionKey, stream: FtpStream) {
    let mut guard = session_cache().lock().unwrap_or_else(|e| e.into_inner());
    if guard.len() >= MAX_CACHED_SESSIONS && !guard.contains_key(key) {
        if let Some(evict_key) = guard.keys().next().cloned() {
            if let Some(mut stale) = guard.remove(&evict_key) {
                let _ = stale.quit();
            }
        }
    }
    guard.insert(key.clone(), stream);
}

fn connect_and_login(key: &SessionKey) -> Result<FtpStream, String> {
    let addr_str = format!("{}:{}", key.host, key.port);
    let sock_addr = addr_str
        .parse()
        .or_else(|_| {
            addr_str
                .to_socket_addrs()
                .map_err(|e| format!("DNS resolution failed: {}", e))?
                .next()
                .ok_or_else(|| "No address found for host".to_string())
        })?;

    let mut ftp = FtpStream::connect_timeout(sock_addr, Duration::from_secs(12))
        .map_err(|e| format!("Connect failed: {}", e))?;

    let _ = ftp.get_ref().set_read_timeout(Some(Duration::from_secs(30)));
    let _ = ftp.get_ref().set_write_timeout(Some(Duration::from_secs(30)));

    let login_user = if key.user.is_empty() {
        "anonymous"
    } else {
        key.user.as_str()
    };
    ftp.login(login_user, &key.pass)
        .map_err(|e| format!("Login failed: {}", e))?;

    ftp.set_mode(if key.passive_mode {
        Mode::Passive
    } else {
        Mode::Active
    });
    let _ = ftp.transfer_type(FileType::Binary);
    Ok(ftp)
}

pub fn ftp_connect(
    session_id: &str,
    host: &str,
    port: u16,
    user: &str,
    pass: &str,
    passive_mode: bool,
) -> Result<(), String> {
    let key = SessionKey::new(host, port, user, pass, passive_mode);
    if !session_id.is_empty() {
        let _ = ftp_disconnect(session_id);
    }
    let stream = connect_and_login(&key)?;
    store_cached_session(&key, stream);
    if !session_id.is_empty() {
        let mut ids = session_ids().lock().unwrap_or_else(|e| e.into_inner());
        ids.insert(session_id.to_string(), key);
    }
    Ok(())
}

pub fn ftp_disconnect(session_id: &str) -> bool {
    let key = {
        let mut ids = session_ids().lock().unwrap_or_else(|e| e.into_inner());
        ids.remove(session_id)
    };
    if let Some(k) = key {
        if let Some(mut stream) = take_cached_session(&k) {
            let _ = stream.quit();
            return true;
        }
    }
    false
}

pub fn ftp_keep_alive(session_id: &str) -> bool {
    let key = {
        let ids = session_ids().lock().unwrap_or_else(|e| e.into_inner());
        ids.get(session_id).cloned()
    };
    let Some(key) = key else {
        return false;
    };
    with_session(&key, |ftp| {
        ftp.noop().map_err(|e| format!("NOOP failed: {}", e))
    })
    .is_ok()
}

/// Runs `op` on a cached FTP session for `key`, reconnecting once automatically
/// if a reused socket fails (e.g., idle server timeout or broken pipe).
fn with_session<T, F>(key: &SessionKey, mut op: F) -> Result<T, String>
where
    F: FnMut(&mut FtpStream) -> Result<T, String>,
{
    let cached = take_cached_session(key);
    let had_cached = cached.is_some();
    let mut stream = match cached {
        Some(s) => s,
        None => connect_and_login(key)?,
    };

    match op(&mut stream) {
        Ok(val) => {
            if !GLOBAL_PROGRESS.is_cancelled() {
                store_cached_session(key, stream);
            } else {
                let _ = stream.quit();
            }
            Ok(val)
        }
        Err(first_err) => {
            let _ = stream.quit();
            if !had_cached || GLOBAL_PROGRESS.is_cancelled() {
                return Err(first_err);
            }
            let mut fresh = connect_and_login(key)?;
            match op(&mut fresh) {
                Ok(val) => {
                    if !GLOBAL_PROGRESS.is_cancelled() {
                        store_cached_session(key, fresh);
                    } else {
                        let _ = fresh.quit();
                    }
                    Ok(val)
                }
                Err(retry_err) => {
                    let _ = fresh.quit();
                    Err(retry_err)
                }
            }
        }
    }
}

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
    let key = SessionKey::new(host, port, user, pass, passive_mode);
    let target = if remote_path.trim().is_empty() {
        "/"
    } else {
        remote_path.trim()
    };

    let lines = with_session(&key, |ftp| {
        ftp.cwd(target)
            .map_err(|e| format!("Failed to open {}: {}", target, e))?;
        ftp.list(None).map_err(|e| format!("LIST failed: {}", e))
    })?;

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
    let key = SessionKey::new(host, port, user, pass, passive_mode);
    let dest = Path::new(local_dest_path);
    if let Some(parent) = dest.parent() {
        let _ = fs::create_dir_all(parent);
    }

    let ok = with_session(&key, |ftp| {
        let total_size = ftp.size(remote_file_path).unwrap_or(0) as u64;
        GLOBAL_PROGRESS.reset(total_size, 1);

        ftp.retr(remote_file_path, |reader| {
            let file = File::create(dest).map_err(suppaftp::FtpError::ConnectionError)?;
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
        .map_err(|e| format!("Download failed: {}", e))
    })
    .is_ok();

    if ok {
        GLOBAL_PROGRESS.inc_file();
    } else if GLOBAL_PROGRESS.is_cancelled() {
        let _ = fs::remove_file(dest);
    }
    GLOBAL_PROGRESS.finish(ok && !GLOBAL_PROGRESS.is_cancelled());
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
    let total_size = match fs::metadata(local_file_path) {
        Ok(m) => m.len(),
        Err(_) => {
            GLOBAL_PROGRESS.finish(false);
            return false;
        }
    };
    let key = SessionKey::new(host, port, user, pass, passive_mode);

    let ok = with_session(&key, |ftp| {
        let file =
            File::open(local_file_path).map_err(|e| format!("Cannot open local file: {}", e))?;
        GLOBAL_PROGRESS.reset(total_size, 1);

        if let Some(parent) = Path::new(remote_dest_path).parent() {
            let p = parent.to_string_lossy();
            if !p.is_empty() && p != "/" {
                let _ = ftp.mkdir(p.as_ref());
            }
        }

        let mut reader = ProgressReader {
            inner: BufReader::with_capacity(128 * 1024, file),
        };
        ftp.put_file(remote_dest_path, &mut reader)
            .map_err(|e| format!("Upload failed: {}", e))
    })
    .is_ok();

    if ok {
        GLOBAL_PROGRESS.inc_file();
    }
    GLOBAL_PROGRESS.finish(ok && !GLOBAL_PROGRESS.is_cancelled());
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
    let key = SessionKey::new(host, port, user, pass, passive_mode);
    with_session(&key, |ftp| {
        let ok = if is_directory {
            ftp.rmdir(remote_path).is_ok() || ftp.rm(remote_path).is_ok()
        } else {
            ftp.rm(remote_path).is_ok() || ftp.rmdir(remote_path).is_ok()
        };
        if ok {
            Ok(())
        } else {
            Err("Delete failed".to_string())
        }
    })
    .is_ok()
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
    let key = SessionKey::new(host, port, user, pass, passive_mode);
    with_session(&key, |ftp| {
        ftp.rename(old_remote_path, new_remote_path)
            .map_err(|e| format!("Rename failed: {}", e))
    })
    .is_ok()
}

pub fn ftp_mkdir(
    host: &str,
    port: u16,
    user: &str,
    pass: &str,
    remote_path: &str,
    passive_mode: bool,
) -> bool {
    let key = SessionKey::new(host, port, user, pass, passive_mode);
    with_session(&key, |ftp| {
        ftp.mkdir(remote_path)
            .map_err(|e| format!("Mkdir failed: {}", e))
    })
    .is_ok()
}
