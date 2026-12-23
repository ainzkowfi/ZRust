package com.example.shizuku

import android.content.Context
import android.os.Process
import androidx.annotation.Keep
import com.example.engine.CoreArchiveEngine
import com.example.engine.FtpClientEngine
import com.example.nativebridge.NativeEngine
import java.io.File
import java.io.FileInputStream
import kotlin.system.exitProcess

/**
 * Privileged Shizuku UserService executing inside the Shizuku UID (shell/root).
 * Uses NativeEngine (libzrust_engine.so) when bundled, otherwise CoreArchiveEngine,
 * always enforcing zero-Binder-overflow binary index files and FUSE bypass.
 */
class ZRustUserService : IZRustService.Stub {

    @Keep
    constructor()

    @Suppress("UNUSED_PARAMETER")
    @Keep
    constructor(context: Context)

    private val useRustNative: Boolean
        get() = NativeEngine.isLoaded

    override fun destroy() {
        exitProcess(0)
    }

    override fun getEngineInfo(): String {
        val uid = Process.myUid()
        val core = if (useRustNative) "Rust (libzrust_engine.so)" else "JVM-NIO + CommonsCompress"
        return "UID=$uid | Core=$core | Threads=${CoreArchiveEngine.thermalThreadCap()}"
    }

    override fun listDirectory(
        path: String,
        indexOutPath: String,
        fuseBypass: Boolean,
        showHidden: Boolean
    ): String {
        return if (useRustNative) {
            NativeEngine.nativeListDirectory(path, indexOutPath, fuseBypass, showHidden)
        } else {
            CoreArchiveEngine.listDirectoryToBin(path, indexOutPath, fuseBypass, showHidden)
        }
    }

    override fun listArchive(
        archivePath: String,
        subPath: String,
        indexOutPath: String,
        fuseBypass: Boolean
    ): String {
        return if (useRustNative) {
            NativeEngine.nativeListArchive(archivePath, subPath, indexOutPath, fuseBypass)
        } else {
            CoreArchiveEngine.listArchiveToBin(archivePath, subPath, indexOutPath, fuseBypass)
        }
    }

    override fun extractArchive(archivePath: String, destDir: String, fuseBypass: Boolean): Boolean {
        return if (useRustNative) {
            NativeEngine.nativeExtractArchive(archivePath, destDir, fuseBypass)
        } else {
            CoreArchiveEngine.extractArchive(archivePath, destDir, fuseBypass)
        }
    }

    override fun createArchive(
        outputPath: String,
        sourcePaths: Array<String>,
        format: String,
        compressionLevel: Int,
        fuseBypass: Boolean
    ): Boolean {
        return if (useRustNative) {
            NativeEngine.nativeCreateArchive(outputPath, sourcePaths, format, compressionLevel, fuseBypass)
        } else {
            CoreArchiveEngine.createArchive(outputPath, sourcePaths, format, compressionLevel, fuseBypass)
        }
    }

    override fun testArchive(archivePath: String, fuseBypass: Boolean): Boolean {
        return if (useRustNative) {
            NativeEngine.nativeTestArchive(archivePath, fuseBypass)
        } else {
            CoreArchiveEngine.testArchive(archivePath, fuseBypass)
        }
    }

    override fun copyOrMove(
        sourcePaths: Array<String>,
        destDir: String,
        isMove: Boolean,
        fuseBypass: Boolean
    ): Boolean {
        return if (useRustNative) {
            NativeEngine.nativeCopyOrMove(sourcePaths, destDir, isMove, fuseBypass)
        } else {
            CoreArchiveEngine.copyOrMove(sourcePaths, destDir, isMove, fuseBypass)
        }
    }

    override fun deletePaths(paths: Array<String>, fuseBypass: Boolean): Boolean {
        return if (useRustNative) {
            NativeEngine.nativeDeletePaths(paths, fuseBypass)
        } else {
            CoreArchiveEngine.deletePaths(paths, fuseBypass)
        }
    }

    override fun createDirectory(path: String, fuseBypass: Boolean): Boolean {
        return CoreArchiveEngine.createDirectory(path, fuseBypass)
    }

    override fun renamePath(oldPath: String, newPath: String, fuseBypass: Boolean): Boolean {
        return CoreArchiveEngine.renamePath(oldPath, newPath, fuseBypass)
    }

    override fun writeTextFile(path: String, content: String, fuseBypass: Boolean): Boolean {
        return CoreArchiveEngine.writeTextFile(path, content, fuseBypass)
    }

    override fun computeChecksums(path: String, fuseBypass: Boolean): String {
        return if (useRustNative) {
            NativeEngine.nativeComputeChecksums(path, fuseBypass)
        } else {
            CoreArchiveEngine.computeChecksums(path, fuseBypass)
        }
    }

    override fun batchRename(oldPaths: Array<String>, newPaths: Array<String>, fuseBypass: Boolean): Int {
        return if (useRustNative) {
            NativeEngine.nativeBatchRename(oldPaths, newPaths, fuseBypass)
        } else {
            CoreArchiveEngine.batchRename(oldPaths, newPaths, fuseBypass)
        }
    }

    override fun analyzeStorage(rootPath: String, outPath: String, fuseBypass: Boolean): String {
        return if (useRustNative) {
            NativeEngine.nativeAnalyzeStorage(rootPath, outPath, fuseBypass)
        } else {
            CoreArchiveEngine.analyzeStorageToBin(rootPath, outPath, fuseBypass)
        }
    }

    override fun ftpConnectAndList(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remotePath: String,
        passiveMode: Boolean,
        indexOutPath: String
    ): String {
        return if (useRustNative) {
            NativeEngine.nativeFtpConnectAndList(host, port, user, pass, remotePath, passiveMode, indexOutPath)
        } else {
            FtpClientEngine.connectAndListToBin(host, port, user, pass, remotePath, passiveMode, indexOutPath)
        }
    }

    override fun ftpDownload(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remoteFilePath: String,
        localDestPath: String,
        passiveMode: Boolean,
        fuseBypass: Boolean
    ): Boolean {
        val resolvedDest = CoreArchiveEngine.resolveFusePath(localDestPath, fuseBypass)
        return if (useRustNative) {
            NativeEngine.nativeFtpDownload(host, port, user, pass, remoteFilePath, resolvedDest, passiveMode)
        } else {
            FtpClientEngine.downloadFile(host, port, user, pass, remoteFilePath, resolvedDest, passiveMode, false)
        }
    }

    override fun ftpUpload(
        host: String,
        port: Int,
        user: String,
        pass: String,
        localFilePath: String,
        remoteDestPath: String,
        passiveMode: Boolean,
        fuseBypass: Boolean
    ): Boolean {
        val resolvedSrc = CoreArchiveEngine.resolveFusePath(localFilePath, fuseBypass)
        return if (useRustNative) {
            NativeEngine.nativeFtpUpload(host, port, user, pass, resolvedSrc, remoteDestPath, passiveMode)
        } else {
            FtpClientEngine.uploadFile(host, port, user, pass, resolvedSrc, remoteDestPath, passiveMode, false)
        }
    }

    override fun ftpDelete(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remotePath: String,
        isDirectory: Boolean,
        passiveMode: Boolean
    ): Boolean {
        return if (useRustNative) {
            NativeEngine.nativeFtpDelete(host, port, user, pass, remotePath, isDirectory, passiveMode)
        } else {
            FtpClientEngine.deleteRemote(host, port, user, pass, remotePath, isDirectory, passiveMode)
        }
    }

    override fun ftpRename(
        host: String,
        port: Int,
        user: String,
        pass: String,
        oldRemotePath: String,
        newRemotePath: String,
        passiveMode: Boolean
    ): Boolean {
        return if (useRustNative) {
            NativeEngine.nativeFtpRename(host, port, user, pass, oldRemotePath, newRemotePath, passiveMode)
        } else {
            FtpClientEngine.renameRemote(host, port, user, pass, oldRemotePath, newRemotePath)
        }
    }

    override fun ftpMkdir(
        host: String,
        port: Int,
        user: String,
        pass: String,
        remotePath: String,
        passiveMode: Boolean
    ): Boolean {
        return if (useRustNative) {
            NativeEngine.nativeFtpMkdir(host, port, user, pass, remotePath, passiveMode)
        } else {
            FtpClientEngine.mkdirRemote(host, port, user, pass, remotePath)
        }
    }

    override fun ftpConnect(
        sessionId: String,
        host: String,
        port: Int,
        user: String,
        pass: String,
        passiveMode: Boolean
    ): String {
        return if (useRustNative) {
            NativeEngine.nativeFtpConnect(sessionId, host, port, user, pass, passiveMode)
        } else {
            FtpClientEngine.connectSession(sessionId, host, port, user, pass, passiveMode)
        }
    }

    override fun ftpDisconnect(sessionId: String): Boolean {
        return if (useRustNative) {
            NativeEngine.nativeFtpDisconnect(sessionId)
        } else {
            FtpClientEngine.disconnectSession(sessionId)
        }
    }

    override fun ftpKeepAlive(sessionId: String): Boolean {
        return if (useRustNative) {
            NativeEngine.nativeFtpKeepAlive(sessionId)
        } else {
            FtpClientEngine.keepAlive(sessionId)
        }
    }

    override fun extractArchiveEntryToFile(
        archivePath: String,
        entryPath: String,
        destDir: String,
        fuseBypass: Boolean
    ): Boolean {
        return CoreArchiveEngine.extractArchive(archivePath, destDir, fuseBypass, entryPath)
    }

    override fun installPackages(apkPaths: Array<String>, fuseBypass: Boolean): String {
        if (apkPaths.isEmpty()) return "ERROR: No APK files provided"
        return try {
            val resolvedFiles = apkPaths.map { File(CoreArchiveEngine.resolveFusePath(it, fuseBypass)) }
            if (resolvedFiles.any { !it.exists() }) {
                return "ERROR: Missing APK file in staging"
            }

            if (resolvedFiles.size == 1) {
                val apk = resolvedFiles.first()
                val proc = ProcessBuilder("pm", "install-create", "-r", "-S", apk.length().toString())
                    .redirectErrorStream(true)
                    .start()
                val createOut = proc.inputStream.bufferedReader().readText()
                proc.waitFor()
                val sessionId = Regex("\\[(\\d+)\\]").find(createOut)?.groupValues?.getOrNull(1)
                    ?: return "ERROR: $createOut"

                val writeProc = ProcessBuilder("pm", "install-write", "-S", apk.length().toString(), sessionId, apk.name, "-")
                    .redirectErrorStream(true)
                    .start()
                FileInputStream(apk).use { inp ->
                    writeProc.outputStream.use { out -> inp.copyTo(out, 128 * 1024) }
                }
                val writeOut = writeProc.inputStream.bufferedReader().readText()
                val writeCode = writeProc.waitFor()
                if (writeCode != 0) return "ERROR: $writeOut"

                val commitProc = ProcessBuilder("pm", "install-commit", sessionId)
                    .redirectErrorStream(true)
                    .start()
                val commitOut = commitProc.inputStream.bufferedReader().readText()
                val commitCode = commitProc.waitFor()
                if (commitCode == 0 && commitOut.contains("Success", ignoreCase = true)) {
                    "OK: Installed ${apk.name}"
                } else {
                    "ERROR: $commitOut"
                }
            } else {
                val totalBytes = resolvedFiles.sumOf { it.length() }
                val createProc = ProcessBuilder("pm", "install-create", "-r", "-S", totalBytes.toString())
                    .redirectErrorStream(true)
                    .start()
                val createOut = createProc.inputStream.bufferedReader().readText()
                createProc.waitFor()
                val sessionId = Regex("\\[(\\d+)\\]").find(createOut)?.groupValues?.getOrNull(1)
                    ?: return "ERROR: $createOut"

                for ((index, apk) in resolvedFiles.withIndex()) {
                    val safeName = "split_${index}_${apk.name.replace(Regex("[^A-Za-z0-9._-]"), "_")}"
                    val writeProc = ProcessBuilder("pm", "install-write", "-S", apk.length().toString(), sessionId, safeName, "-")
                        .redirectErrorStream(true)
                        .start()
                    FileInputStream(apk).use { inp ->
                        writeProc.outputStream.use { out -> inp.copyTo(out, 128 * 1024) }
                    }
                    val writeOut = writeProc.inputStream.bufferedReader().readText()
                    if (writeProc.waitFor() != 0) return "ERROR: $writeOut"
                }

                val commitProc = ProcessBuilder("pm", "install-commit", sessionId)
                    .redirectErrorStream(true)
                    .start()
                val commitOut = commitProc.inputStream.bufferedReader().readText()
                val commitCode = commitProc.waitFor()
                if (commitCode == 0 && commitOut.contains("Success", ignoreCase = true)) {
                    "OK: Installed ${resolvedFiles.size} split APKs"
                } else {
                    "ERROR: $commitOut"
                }
            }
        } catch (t: Throwable) {
            "ERROR: ${t.message ?: "Install failed"}"
        }
    }

    override fun getProgress(): LongArray {
        return if (useRustNative) {
            NativeEngine.nativeGetProgress()
        } else {
            CoreArchiveEngine.getProgressSnapshot()
        }
    }

    override fun cancelOperation() {
        if (useRustNative) {
            NativeEngine.nativeCancelOperation()
        } else {
            CoreArchiveEngine.cancelOperation()
        }
    }
}
