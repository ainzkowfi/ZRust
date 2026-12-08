use std::borrow::Cow;

/// Translates Android FUSE-mounted paths (/storage/emulated/0 or /sdcard)
/// to direct /data/media/0 paths when executing inside the privileged Shizuku UID.
pub fn resolve_path(path: &str, fuse_bypass: bool) -> Cow<'_, str> {
    if !fuse_bypass {
        return Cow::Borrowed(path);
    }
    if let Some(rest) = path.strip_prefix("/storage/emulated/0") {
        Cow::Owned(format!("/data/media/0{}", rest))
    } else if let Some(rest) = path.strip_prefix("/sdcard") {
        Cow::Owned(format!("/data/media/0{}", rest))
    } else {
        Cow::Borrowed(path)
    }
}
