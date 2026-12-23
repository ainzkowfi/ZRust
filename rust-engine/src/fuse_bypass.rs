use std::borrow::Cow;
use std::fs;
use std::path::Path;

/// Translates Android FUSE-mounted paths (`/storage/emulated/0` or `/sdcard`)
/// to direct `/data/media/0` paths only when executing inside a privileged
/// context (root UID 0 or elevated Shizuku shell with verified read/write
/// access to `/data/media/0`). Gracefully falls back to the original path
/// so normal Android 11–16 scoped storage never breaks silently.
pub fn resolve_path(path: &str, fuse_bypass: bool) -> Cow<'_, str> {
    if !fuse_bypass {
        return Cow::Borrowed(path);
    }

    let rest = if let Some(r) = path.strip_prefix("/storage/emulated/0") {
        if r.is_empty() || r.starts_with('/') {
            Some(r)
        } else {
            None
        }
    } else if let Some(r) = path.strip_prefix("/sdcard") {
        if r.is_empty() || r.starts_with('/') {
            Some(r)
        } else {
            None
        }
    } else {
        None
    };

    let Some(suffix) = rest else {
        return Cow::Borrowed(path);
    };

    if !can_access_data_media() {
        return Cow::Borrowed(path);
    }

    let candidate = format!("/data/media/0{}", suffix);
    // Double-check parent/target exists when bypassing for an existing path;
    // for a brand-new output file, verify the parent directory is reachable.
    let cand_path = Path::new(&candidate);
    if cand_path.exists()
        || cand_path
            .parent()
            .map(|p| fs::metadata(p).map(|m| m.is_dir()).unwrap_or(false))
            .unwrap_or(false)
    {
        Cow::Owned(candidate)
    } else {
        Cow::Borrowed(path)
    }
}

fn can_access_data_media() -> bool {
    let euid = unsafe { libc::geteuid() };
    if euid == 0 {
        return fs::metadata("/data/media/0").is_ok();
    }
    // Non-root UID (e.g., adb shell 2000 or standard app UID): probe read_dir
    // rather than assuming /data/media/0 is reachable under SELinux.
    fs::read_dir("/data/media/0").is_ok()
}
