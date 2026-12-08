package com.example.installer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.engine.CoreArchiveEngine
import com.example.model.ArchiveExtension
import com.example.model.FileNode
import com.example.shizuku.IZRustService
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

sealed class PackageInstallOutcome {
    data class Started(val message: String) : PackageInstallOutcome()
    data object NeedsInstallPermission : PackageInstallOutcome()
    data class Failed(val reason: String) : PackageInstallOutcome()
}

/**
 * Handles .apk, .xapk, .apks, and .apkm installation via Android PackageInstaller.Session
 * (including multi-package split APK commits and bundled Android/obb extraction via Shizuku),
 * plus content:// FileProvider staging and Intent.createChooser "Open With" launching.
 */
object PackageInstallerHelper {

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createUnknownSourcesIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun installPackage(
        context: Context,
        packagePath: String,
        shizukuService: IZRustService?,
        fuseBypass: Boolean
    ): PackageInstallOutcome {
        val ext = FileNode.detectArchiveExtension(File(packagePath).name)
        if (!ext.isInstallerPackage) {
            return PackageInstallOutcome.Failed("Unsupported package format")
        }

        if (shizukuService == null && !canRequestPackageInstalls(context)) {
            return PackageInstallOutcome.NeedsInstallPermission
        }

        val stageDir = File(context.cacheDir, "install_stage_${System.currentTimeMillis()}")
        return try {
            if (ext == ArchiveExtension.APK) {
                if (shizukuService != null) {
                    val out = runCatching {
                        shizukuService.installPackages(arrayOf(packagePath), fuseBypass)
                    }.getOrNull()
                    if (out != null && out.startsWith("OK:")) {
                        return PackageInstallOutcome.Started(out.removePrefix("OK:").trim())
                    }
                }
                val readableApk = stageIfRestricted(context, packagePath, stageDir, shizukuService, fuseBypass)
                    ?: return PackageInstallOutcome.Failed("Unable to read APK file")
                commitPackageSession(context, listOf(readableApk))
                PackageInstallOutcome.Started("Installing ${File(packagePath).name}...")
            } else {
                // .xapk / .apks / .apkm bundle
                stageDir.mkdirs()
                val extractedOk = if (shizukuService != null) {
                    runCatching {
                        shizukuService.extractArchive(packagePath, stageDir.absolutePath, fuseBypass)
                    }.getOrElse {
                        CoreArchiveEngine.extractArchive(packagePath, stageDir.absolutePath, fuseBypass)
                    }
                } else {
                    CoreArchiveEngine.extractArchive(packagePath, stageDir.absolutePath, fuseBypass)
                }
                if (!extractedOk) {
                    stageDir.deleteRecursively()
                    return PackageInstallOutcome.Failed("Failed to unpack ${File(packagePath).name}")
                }

                // Copy bundled Android/obb folder if present (common in .xapk)
                val obbCount = copyBundledObbIfPresent(stageDir, shizukuService, fuseBypass)

                val apkFiles = stageDir.walkTopDown()
                    .filter { it.isFile && it.extension.equals("apk", ignoreCase = true) }
                    .sortedWith(
                        compareBy<File> { !it.name.equals("base.apk", ignoreCase = true) }
                            .thenBy { it.name.lowercase() }
                    )
                    .toList()

                if (apkFiles.isEmpty()) {
                    stageDir.deleteRecursively()
                    return PackageInstallOutcome.Failed("No split .apk files found inside ${File(packagePath).name}")
                }

                if (shizukuService != null) {
                    val out = runCatching {
                        shizukuService.installPackages(apkFiles.map { it.absolutePath }.toTypedArray(), false)
                    }.getOrNull()
                    stageDir.deleteRecursively()
                    if (out != null && out.startsWith("OK:")) {
                        val obbSuffix = if (obbCount > 0) " + $obbCount OBB item(s)" else ""
                        return PackageInstallOutcome.Started(out.removePrefix("OK:").trim() + obbSuffix)
                    } else if (out != null && out.startsWith("ERROR:")) {
                        return PackageInstallOutcome.Failed(out.removePrefix("ERROR:").trim())
                    }
                }

                commitPackageSession(context, apkFiles)
                val obbNote = if (obbCount > 0) " (copied $obbCount OBB asset(s))" else ""
                PackageInstallOutcome.Started("Installing ${apkFiles.size} split APK(s)$obbNote...")
            }
        } catch (t: Throwable) {
            stageDir.deleteRecursively()
            PackageInstallOutcome.Failed(t.message ?: "Package installation failed")
        }
    }

    private fun copyBundledObbIfPresent(
        stageDir: File,
        shizukuService: IZRustService?,
        fuseBypass: Boolean
    ): Int {
        val obbRoot = File(stageDir, "Android/obb")
        if (!obbRoot.exists() || !obbRoot.isDirectory) return 0
        val children = obbRoot.listFiles()?.toList().orEmpty()
        if (children.isEmpty()) return 0

        val destObb = File(Environment.getExternalStorageDirectory(), "Android/obb").absolutePath
        val sourcePaths = children.map { it.absolutePath }.toTypedArray()
        val copied = if (shizukuService != null) {
            runCatching {
                shizukuService.copyOrMove(sourcePaths, destObb, false, fuseBypass)
            }.getOrDefault(false)
        } else {
            CoreArchiveEngine.copyOrMove(sourcePaths, destObb, false, false)
        }
        return if (copied) children.size else 0
    }

    private fun commitPackageSession(context: Context, apkFiles: List<File>) {
        val installer = context.packageManager.packageInstaller
        val totalSize = apkFiles.sumOf { it.length() }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            if (totalSize > 0L) setSize(totalSize)
        }

        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            val buffer = ByteArray(128 * 1024)
            apkFiles.forEachIndexed { index, apk ->
                val splitName = "split_${index}_${apk.name.replace(Regex("[^A-Za-z0-9._-]"), "_")}"
                session.openWrite(splitName, 0L, apk.length()).use { out ->
                    FileInputStream(apk).use { inp ->
                        var read: Int
                        while (inp.read(buffer).also { read = it } != -1) {
                            out.write(buffer, 0, read)
                        }
                    }
                    session.fsync(out)
                }
            }

            val callbackIntent = Intent(context, InstallResultReceiver::class.java)
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
            session.commit(pendingIntent.intentSender)
        } catch (t: Throwable) {
            session.abandon()
            throw t
        } finally {
            session.close()
        }
    }

    private fun stageIfRestricted(
        context: Context,
        path: String,
        stageDir: File,
        shizukuService: IZRustService?,
        fuseBypass: Boolean
    ): File? {
        val rawFile = File(path)
        val needsStaging = path.contains("/Android/data", ignoreCase = true) ||
            path.contains("/Android/obb", ignoreCase = true) ||
            !rawFile.canRead()
        if (!needsStaging && rawFile.exists()) return rawFile

        stageDir.mkdirs()
        val staged = File(stageDir, rawFile.name)
        val copied = if (shizukuService != null) {
            runCatching {
                shizukuService.copyOrMove(arrayOf(path), stageDir.absolutePath, false, fuseBypass)
            }.getOrDefault(false)
        } else {
            runCatching {
                rawFile.inputStream().use { inp ->
                    FileOutputStream(staged).use { out -> inp.copyTo(out) }
                }
                true
            }.getOrDefault(false)
        }
        return if (copied && staged.exists()) staged else null
    }

    /**
     * Stages restricted files (/Android/data, /Android/obb) to cacheDir if needed,
     * resolves content:// URI via FileProvider, detects MIME type, and triggers
     * Android's Intent.createChooser "Open with" dialog.
     */
    fun openWithSystemChooser(
        context: Context,
        filePath: String,
        shizukuService: IZRustService?,
        fuseBypass: Boolean
    ): Result<Unit> {
        return runCatching {
            val raw = File(filePath)
            val openStageDir = File(context.cacheDir, "open_stage").apply { mkdirs() }
            val needsStage = filePath.contains("/Android/data", ignoreCase = true) ||
                filePath.contains("/Android/obb", ignoreCase = true) ||
                !raw.exists() ||
                !raw.canRead()

            val targetFile = if (needsStage) {
                val staged = File(openStageDir, raw.name)
                if (staged.exists()) staged.delete()
                val ok = if (shizukuService != null) {
                    runCatching {
                        shizukuService.copyOrMove(arrayOf(filePath), openStageDir.absolutePath, false, fuseBypass)
                    }.getOrDefault(false)
                } else {
                    false
                }
                if (ok && staged.exists()) staged else raw
            } else {
                raw
            }

            require(targetFile.exists()) { "File is not accessible" }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                targetFile
            )
            val mime = detectMimeType(targetFile)
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(viewIntent, "Open with").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
        }
    }

    fun detectMimeType(file: File): String {
        val ext = file.extension.lowercase()
        if (ext == "apk") return "application/vnd.android.package-archive"
        if (ext in setOf("txt", "log", "md", "rs", "kt", "kts", "sh", "cfg", "ini", "conf", "toml", "yaml", "yml")) {
            return "text/plain"
        }
        if (ext == "json") return "application/json"
        if (ext == "xml") return "text/xml"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }
}
