package com.example.nativebridge

/**
 * JNI bridge to libzrust_engine.so (multi-threaded Rust core).
 * Gracefully reports availability so ZRust falls back to CoreArchiveEngine
 * when running without prebuilt NDK binaries.
 */
object NativeEngine {
    val isLoaded: Boolean by lazy {
        try {
            System.loadLibrary("zrust_engine")
            nativeInitThreadPool(6)
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    external fun nativeInitThreadPool(maxThreads: Int): Int

    external fun nativeListDirectory(
        path: String,
        indexOutPath: String,
        fuseBypass: Boolean,
        showHidden: Boolean
    ): String

    external fun nativeListArchive(
        archivePath: String,
        subPath: String,
        indexOutPath: String,
        fuseBypass: Boolean
    ): String

    external fun nativeExtractArchive(
        archivePath: String,
        destDir: String,
        fuseBypass: Boolean
    ): Boolean

    external fun nativeCreateArchive(
        outputPath: String,
        sourcePaths: Array<String>,
        format: String,
        compressionLevel: Int,
        fuseBypass: Boolean
    ): Boolean

    external fun nativeTestArchive(
        archivePath: String,
        fuseBypass: Boolean
    ): Boolean

    external fun nativeCopyOrMove(
        sourcePaths: Array<String>,
        destDir: String,
        isMove: Boolean,
        fuseBypass: Boolean
    ): Boolean

    external fun nativeDeletePaths(
        paths: Array<String>,
        fuseBypass: Boolean
    ): Boolean

    external fun nativeComputeChecksums(
        path: String,
        fuseBypass: Boolean
    ): String

    external fun nativeBatchRename(
        oldPaths: Array<String>,
        newPaths: Array<String>,
        fuseBypass: Boolean
    ): Int

    external fun nativeAnalyzeStorage(
        rootPath: String,
        outPath: String,
        fuseBypass: Boolean
    ): String

    external fun nativeFtpConnectAndList(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remotePath: String,
        passiveMode: Boolean,
        indexOutPath: String
    ): String

    external fun nativeFtpDownload(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remoteFilePath: String,
        localDestPath: String,
        passiveMode: Boolean
    ): Boolean

    external fun nativeFtpUpload(
        host: String,
        port: Int,
        user: String,
        pass: String,
        localFilePath: String,
        remoteDestPath: String,
        passiveMode: Boolean
    ): Boolean

    external fun nativeFtpDelete(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remotePath: String,
        isDirectory: Boolean,
        passiveMode: Boolean
    ): Boolean

    external fun nativeFtpRename(
        host: String,
        port: Int,
        user: String,
        pass: String,
        oldRemotePath: String,
        newRemotePath: String,
        passiveMode: Boolean
    ): Boolean

    external fun nativeFtpMkdir(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remotePath: String,
        passiveMode: Boolean
    ): Boolean

    external fun nativeFtpConnect(
        sessionId: String,
        host: String,
        port: Int,
        user: String,
        pass: String,
        passiveMode: Boolean
    ): String

    external fun nativeFtpDisconnect(
        sessionId: String
    ): Boolean

    external fun nativeFtpKeepAlive(
        sessionId: String
    ): Boolean

    external fun nativeGetProgress(): LongArray

    external fun nativeCancelOperation()
}
