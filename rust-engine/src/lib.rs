mod analyzer;
mod archive_ops;
mod checksum;
mod fs_ops;
mod ftp_ops;
mod fuse_bypass;
mod index_bin;
mod progress;

use jni::objects::{JClass, JObjectArray, JString};
use jni::sys::{jboolean, jint, jlongArray, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use std::fs;
use std::path::Path;
use std::sync::OnceLock;

static THREAD_POOL_INIT: OnceLock<usize> = OnceLock::new();

pub(crate) fn active_thread_count() -> usize {
    THREAD_POOL_INIT.get().copied().unwrap_or_else(|| {
        let cap = num_cpus::get().saturating_sub(2).clamp(2, 6);
        let _ = THREAD_POOL_INIT.set(cap);
        THREAD_POOL_INIT.get().copied().unwrap_or(cap)
    })
}

fn init_thermal_safe_pool(requested_max: usize) -> usize {
    *THREAD_POOL_INIT.get_or_init(|| {
        let cores = num_cpus::get();
        let thermal_cap = cores.saturating_sub(2).clamp(2, 6);
        let threads = if requested_max > 0 {
            requested_max.min(thermal_cap).max(2)
        } else {
            thermal_cap
        };
        let _ = rayon::ThreadPoolBuilder::new()
            .num_threads(threads)
            .build_global();
        threads
    })
}

fn jstr(env: &mut JNIEnv, s: JString) -> String {
    if s.is_null() {
        return String::new();
    }
    env.get_string(&s).map(|v| v.into()).unwrap_or_default()
}

fn jstr_array(env: &mut JNIEnv, arr: JObjectArray) -> Vec<String> {
    if arr.is_null() {
        return Vec::new();
    }
    let len = env.get_array_length(&arr).unwrap_or(0).max(0);
    let mut out = Vec::with_capacity(len as usize);
    for i in 0..len {
        if let Ok(obj) = env.get_object_array_element(&arr, i) {
            if !obj.is_null() {
                let js = JString::from(obj);
                out.push(jstr(env, js));
            }
        }
    }
    out
}

fn to_jstring(env: &mut JNIEnv, value: &str) -> jstring {
    env.new_string(value)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeInitThreadPool(
    _env: JNIEnv,
    _cls: JClass,
    max_threads: jint,
) -> jint {
    init_thermal_safe_pool(max_threads.max(0) as usize) as jint
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeListDirectory(
    mut env: JNIEnv,
    _cls: JClass,
    path: JString,
    index_out_path: JString,
    fuse_bypass: jboolean,
    show_hidden: jboolean,
) -> jstring {
    init_thermal_safe_pool(6);
    let raw_path = jstr(&mut env, path);
    let out_path = jstr(&mut env, index_out_path);
    let resolved = fuse_bypass::resolve_path(&raw_path, fuse_bypass == JNI_TRUE);
    let _ = fs_ops::list_directory_to_bin(&resolved, &out_path, show_hidden == JNI_TRUE);
    to_jstring(&mut env, &out_path)
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeListArchive(
    mut env: JNIEnv,
    _cls: JClass,
    archive_path: JString,
    sub_path: JString,
    index_out_path: JString,
    fuse_bypass: jboolean,
) -> jstring {
    init_thermal_safe_pool(6);
    let raw_archive = jstr(&mut env, archive_path);
    let sub = jstr(&mut env, sub_path);
    let out_path = jstr(&mut env, index_out_path);
    let resolved = fuse_bypass::resolve_path(&raw_archive, fuse_bypass == JNI_TRUE);
    let _ = archive_ops::list_archive_to_bin(&resolved, &sub, &out_path);
    to_jstring(&mut env, &out_path)
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeExtractArchive(
    mut env: JNIEnv,
    _cls: JClass,
    archive_path: JString,
    dest_dir: JString,
    fuse_bypass: jboolean,
) -> jboolean {
    init_thermal_safe_pool(6);
    let raw_archive = jstr(&mut env, archive_path);
    let raw_dest = jstr(&mut env, dest_dir);
    let bypass = fuse_bypass == JNI_TRUE;
    let res_arc = fuse_bypass::resolve_path(&raw_archive, bypass);
    let res_dst = fuse_bypass::resolve_path(&raw_dest, bypass);
    if archive_ops::extract_archive(&res_arc, &res_dst).is_ok() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeCreateArchive(
    mut env: JNIEnv,
    _cls: JClass,
    output_path: JString,
    source_paths: JObjectArray,
    format: JString,
    compression_level: jint,
    fuse_bypass: jboolean,
) -> jboolean {
    init_thermal_safe_pool(6);
    let raw_out = jstr(&mut env, output_path);
    let fmt = jstr(&mut env, format);
    let raw_sources = jstr_array(&mut env, source_paths);
    let bypass = fuse_bypass == JNI_TRUE;
    let res_out = fuse_bypass::resolve_path(&raw_out, bypass);
    let res_sources: Vec<String> = raw_sources
        .iter()
        .map(|s| fuse_bypass::resolve_path(s, bypass).into_owned())
        .collect();
    if archive_ops::create_archive(&res_out, &res_sources, &fmt, compression_level).is_ok() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeTestArchive(
    mut env: JNIEnv,
    _cls: JClass,
    archive_path: JString,
    fuse_bypass: jboolean,
) -> jboolean {
    init_thermal_safe_pool(6);
    let raw_archive = jstr(&mut env, archive_path);
    let resolved = fuse_bypass::resolve_path(&raw_archive, fuse_bypass == JNI_TRUE);
    match archive_ops::test_archive(&resolved) {
        Ok(true) => JNI_TRUE,
        _ => JNI_FALSE,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeCopyOrMove(
    mut env: JNIEnv,
    _cls: JClass,
    source_paths: JObjectArray,
    dest_dir: JString,
    is_move: jboolean,
    fuse_bypass: jboolean,
) -> jboolean {
    init_thermal_safe_pool(6);
    let raw_sources = jstr_array(&mut env, source_paths);
    let raw_dest = jstr(&mut env, dest_dir);
    let bypass = fuse_bypass == JNI_TRUE;
    let res_sources: Vec<String> = raw_sources
        .iter()
        .map(|s| fuse_bypass::resolve_path(s, bypass).into_owned())
        .collect();
    let res_dest = fuse_bypass::resolve_path(&raw_dest, bypass);
    if fs_ops::copy_or_move_recursive(&res_sources, &res_dest, is_move == JNI_TRUE).is_ok() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeDeletePaths(
    mut env: JNIEnv,
    _cls: JClass,
    paths: JObjectArray,
    fuse_bypass: jboolean,
) -> jboolean {
    let raw_paths = jstr_array(&mut env, paths);
    let bypass = fuse_bypass == JNI_TRUE;
    let mut all_ok = true;
    for raw in raw_paths {
        let resolved = fuse_bypass::resolve_path(&raw, bypass);
        let p = Path::new(resolved.as_ref());
        let res = if p.is_dir() {
            fs::remove_dir_all(p)
        } else {
            fs::remove_file(p)
        };
        if res.is_err() {
            all_ok = false;
        }
    }
    if all_ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeGetProgress(
    env: JNIEnv,
    _cls: JClass,
) -> jlongArray {
    let snap = progress::GLOBAL_PROGRESS.snapshot();
    match env.new_long_array(5) {
        Ok(arr) => {
            if env.set_long_array_region(&arr, 0, &snap).is_ok() {
                arr.into_raw()
            } else {
                std::ptr::null_mut()
            }
        }
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeCancelOperation(
    _env: JNIEnv,
    _cls: JClass,
) {
    progress::GLOBAL_PROGRESS.cancel();
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeComputeChecksums(
    mut env: JNIEnv,
    _cls: JClass,
    path: JString,
    fuse_bypass: jboolean,
) -> jstring {
    let raw_path = jstr(&mut env, path);
    let resolved = fuse_bypass::resolve_path(&raw_path, fuse_bypass == JNI_TRUE);
    let result = checksum::compute_checksums(&resolved).unwrap_or_default();
    to_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeBatchRename(
    mut env: JNIEnv,
    _cls: JClass,
    old_paths: JObjectArray,
    new_paths: JObjectArray,
    fuse_bypass: jboolean,
) -> jint {
    let bypass = fuse_bypass == JNI_TRUE;
    let resolved_old: Vec<String> = jstr_array(&mut env, old_paths)
        .into_iter()
        .map(|s| fuse_bypass::resolve_path(&s, bypass).into_owned())
        .collect();
    let resolved_new: Vec<String> = jstr_array(&mut env, new_paths)
        .into_iter()
        .map(|s| fuse_bypass::resolve_path(&s, bypass).into_owned())
        .collect();
    fs_ops::batch_rename(&resolved_old, &resolved_new) as jint
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeAnalyzeStorage(
    mut env: JNIEnv,
    _cls: JClass,
    root_path: JString,
    out_path: JString,
    fuse_bypass: jboolean,
) -> jstring {
    init_thermal_safe_pool(6);
    let raw_root = jstr(&mut env, root_path);
    let out_file = jstr(&mut env, out_path);
    let resolved_root = fuse_bypass::resolve_path(&raw_root, fuse_bypass == JNI_TRUE);
    let _ = analyzer::analyze_storage_to_bin(&resolved_root, &out_file);
    to_jstring(&mut env, &out_file)
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeFtpConnectAndList(
    mut env: JNIEnv,
    _cls: JClass,
    host: JString,
    port: jint,
    user: JString,
    pass: JString,
    remote_path: JString,
    passive_mode: jboolean,
    index_out_path: JString,
) -> jstring {
    let h = jstr(&mut env, host);
    let u = jstr(&mut env, user);
    let p = jstr(&mut env, pass);
    let r = jstr(&mut env, remote_path);
    let out = jstr(&mut env, index_out_path);
    let res = match ftp_ops::ftp_connect_and_list(
        &h,
        port.clamp(1, 65535) as u16,
        &u,
        &p,
        &r,
        passive_mode == JNI_TRUE,
        &out,
    ) {
        Ok(path) => path,
        Err(err) => format!("ERROR:{}", err),
    };
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeFtpDownload(
    mut env: JNIEnv,
    _cls: JClass,
    host: JString,
    port: jint,
    user: JString,
    pass: JString,
    remote_file_path: JString,
    local_dest_path: JString,
    passive_mode: jboolean,
) -> jboolean {
    let h = jstr(&mut env, host);
    let u = jstr(&mut env, user);
    let p = jstr(&mut env, pass);
    let rf = jstr(&mut env, remote_file_path);
    let ld = jstr(&mut env, local_dest_path);
    if ftp_ops::ftp_download(
        &h,
        port.clamp(1, 65535) as u16,
        &u,
        &p,
        &rf,
        &ld,
        passive_mode == JNI_TRUE,
    ) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeFtpUpload(
    mut env: JNIEnv,
    _cls: JClass,
    host: JString,
    port: jint,
    user: JString,
    pass: JString,
    local_file_path: JString,
    remote_dest_path: JString,
    passive_mode: jboolean,
) -> jboolean {
    let h = jstr(&mut env, host);
    let u = jstr(&mut env, user);
    let p = jstr(&mut env, pass);
    let lf = jstr(&mut env, local_file_path);
    let rd = jstr(&mut env, remote_dest_path);
    if ftp_ops::ftp_upload(
        &h,
        port.clamp(1, 65535) as u16,
        &u,
        &p,
        &lf,
        &rd,
        passive_mode == JNI_TRUE,
    ) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeFtpDelete(
    mut env: JNIEnv,
    _cls: JClass,
    host: JString,
    port: jint,
    user: JString,
    pass: JString,
    remote_path: JString,
    is_directory: jboolean,
    passive_mode: jboolean,
) -> jboolean {
    let h = jstr(&mut env, host);
    let u = jstr(&mut env, user);
    let p = jstr(&mut env, pass);
    let rp = jstr(&mut env, remote_path);
    if ftp_ops::ftp_delete(
        &h,
        port.clamp(1, 65535) as u16,
        &u,
        &p,
        &rp,
        is_directory == JNI_TRUE,
        passive_mode == JNI_TRUE,
    ) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeFtpRename(
    mut env: JNIEnv,
    _cls: JClass,
    host: JString,
    port: jint,
    user: JString,
    pass: JString,
    old_remote_path: JString,
    new_remote_path: JString,
    passive_mode: jboolean,
) -> jboolean {
    let h = jstr(&mut env, host);
    let u = jstr(&mut env, user);
    let p = jstr(&mut env, pass);
    let old_p = jstr(&mut env, old_remote_path);
    let new_p = jstr(&mut env, new_remote_path);
    if ftp_ops::ftp_rename(
        &h,
        port.clamp(1, 65535) as u16,
        &u,
        &p,
        &old_p,
        &new_p,
        passive_mode == JNI_TRUE,
    ) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeFtpMkdir(
    mut env: JNIEnv,
    _cls: JClass,
    host: JString,
    port: jint,
    user: JString,
    pass: JString,
    remote_path: JString,
    passive_mode: jboolean,
) -> jboolean {
    let h = jstr(&mut env, host);
    let u = jstr(&mut env, user);
    let p = jstr(&mut env, pass);
    let rp = jstr(&mut env, remote_path);
    if ftp_ops::ftp_mkdir(
        &h,
        port.clamp(1, 65535) as u16,
        &u,
        &p,
        &rp,
        passive_mode == JNI_TRUE,
    ) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeFtpConnect(
    mut env: JNIEnv,
    _cls: JClass,
    session_id: JString,
    host: JString,
    port: jint,
    user: JString,
    pass: JString,
    passive_mode: jboolean,
) -> jstring {
    let sid = jstr(&mut env, session_id);
    let h = jstr(&mut env, host);
    let u = jstr(&mut env, user);
    let p = jstr(&mut env, pass);
    let res = match ftp_ops::ftp_connect(
        &sid,
        &h,
        port.clamp(1, 65535) as u16,
        &u,
        &p,
        passive_mode == JNI_TRUE,
    ) {
        Ok(()) => "OK".to_string(),
        Err(err) => format!("ERROR:{}", err),
    };
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeFtpDisconnect(
    mut env: JNIEnv,
    _cls: JClass,
    session_id: JString,
) -> jboolean {
    let sid = jstr(&mut env, session_id);
    if ftp_ops::ftp_disconnect(&sid) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativebridge_NativeEngine_nativeFtpKeepAlive(
    mut env: JNIEnv,
    _cls: JClass,
    session_id: JString,
) -> jboolean {
    let sid = jstr(&mut env, session_id);
    if ftp_ops::ftp_keep_alive(&sid) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}
