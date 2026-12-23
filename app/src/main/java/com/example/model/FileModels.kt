package com.example.model

enum class ArchiveExtension(val label: String) {
    ZIP("ZIP"),
    SEVEN_Z("7Z"),
    TAR("TAR"),
    TAR_GZ("TAR.GZ"),
    TAR_BZ2("TAR.BZ2"),
    TAR_XZ("TAR.XZ"),
    GZ("GZ"),
    BZ2("BZ2"),
    XZ("XZ"),
    RAR("RAR"),
    APK("APK"),
    XAPK("XAPK"),
    APKS("APKS"),
    APKM("APKM"),
    ISO("ISO"),
    CAB("CAB"),
    NONE("");

    val isInstallerPackage: Boolean
        get() = this == APK || this == XAPK || this == APKS || this == APKM
}

enum class FileCategory {
    FOLDER,
    INSTALLER,
    ARCHIVE,
    TEXT_CODE,
    MEDIA,
    UNKNOWN
}

enum class CreateArchiveFormat(val extension: String, val displayName: String) {
    ZIP("zip", "ZIP (Deflate / Store)"),
    SEVEN_Z("7z", "7z (LZMA2)"),
    TAR("tar", "TAR (Uncompressed)"),
    TAR_GZ("tar.gz", "TAR.GZ (Gzip)"),
    TAR_BZ2("tar.bz2", "TAR.BZ2 (BZip2)"),
    TAR_XZ("tar.xz", "TAR.XZ (LZMA2)")
}

enum class CompressionLevel(val level: Int, val label: String) {
    STORE(0, "Store (Fastest, 0%)"),
    FASTEST(1, "Fastest"),
    FAST(3, "Fast"),
    NORMAL(6, "Normal (Recommended)"),
    MAXIMUM(8, "Maximum"),
    ULTRA(9, "Ultra")
}

enum class SortField(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    DATE("Date Modified"),
    TYPE("Type")
}

data class FileNode(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val isArchive: Boolean,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val lastModifiedMs: Long,
    val permissionsMask: Int,
    val childCount: Int
) {
    val archiveExtension: ArchiveExtension
        get() = if (isDirectory) ArchiveExtension.NONE else detectArchiveExtension(name)

    val isInstallerPackage: Boolean
        get() = !isDirectory && archiveExtension.isInstallerPackage

    val isTextDocument: Boolean
        get() = !isDirectory && isTextExtension(name)

    val fileCategory: FileCategory
        get() = when {
            isDirectory -> FileCategory.FOLDER
            archiveExtension.isInstallerPackage -> FileCategory.INSTALLER
            isArchive || archiveExtension != ArchiveExtension.NONE -> FileCategory.ARCHIVE
            isTextExtension(name) -> FileCategory.TEXT_CODE
            isMediaExtension(name) -> FileCategory.MEDIA
            else -> FileCategory.UNKNOWN
        }

    val extensionBadge: String
        get() {
            if (isDirectory) return ""
            if (archiveExtension != ArchiveExtension.NONE) return archiveExtension.label
            val ext = name.substringAfterLast('.', "").uppercase()
            return if (ext.isNotEmpty() && ext != name.uppercase() && ext.length <= 6) ext else "?"
        }

    companion object {
        private val TEXT_EXTENSIONS = setOf(
            "txt", "log", "json", "xml", "cfg", "ini", "conf", "toml", "yaml", "yml",
            "sh", "rs", "kt", "kts", "java", "c", "cpp", "h", "hpp", "py", "md",
            "csv", "properties", "gradle", "js", "ts", "html", "css", "sql",
            "rsc", "script"
        )

        private val MEDIA_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "svg",
            "mp4", "mkv", "avi", "mov", "webm", "3gp",
            "mp3", "flac", "wav", "ogg", "m4a", "aac", "opus"
        )

        fun isTextExtension(name: String): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            return ext != name.lowercase() && ext in TEXT_EXTENSIONS
        }

        fun isMediaExtension(name: String): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            return ext != name.lowercase() && ext in MEDIA_EXTENSIONS
        }

        fun detectArchiveExtension(name: String): ArchiveExtension {
            val lower = name.lowercase()
            return when {
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> ArchiveExtension.TAR_GZ
                lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") -> ArchiveExtension.TAR_BZ2
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> ArchiveExtension.TAR_XZ
                lower.endsWith(".zip") -> ArchiveExtension.ZIP
                lower.endsWith(".7z") -> ArchiveExtension.SEVEN_Z
                lower.endsWith(".tar") -> ArchiveExtension.TAR
                lower.endsWith(".gz") -> ArchiveExtension.GZ
                lower.endsWith(".bz2") -> ArchiveExtension.BZ2
                lower.endsWith(".xz") -> ArchiveExtension.XZ
                lower.endsWith(".rar") -> ArchiveExtension.RAR
                lower.endsWith(".apk") -> ArchiveExtension.APK
                lower.endsWith(".xapk") -> ArchiveExtension.XAPK
                lower.endsWith(".apks") -> ArchiveExtension.APKS
                lower.endsWith(".apkm") -> ArchiveExtension.APKM
                lower.endsWith(".iso") -> ArchiveExtension.ISO
                lower.endsWith(".cab") -> ArchiveExtension.CAB
                else -> ArchiveExtension.NONE
            }
        }
    }
}

enum class OpStatus(val code: Long) {
    IDLE(0L),
    RUNNING(1L),
    COMPLETED(2L),
    CANCELLED(3L),
    ERROR(4L);

    companion object {
        fun fromCode(code: Long): OpStatus = entries.firstOrNull { it.code == code } ?: IDLE
    }
}

data class OperationProgress(
    val title: String = "",
    val detail: String = "",
    val bytesProcessed: Long = 0L,
    val bytesTotal: Long = 0L,
    val filesProcessed: Long = 0L,
    val filesTotal: Long = 0L,
    val status: OpStatus = OpStatus.IDLE,
    val speedMBps: Double = 0.0,
    val etaSeconds: Long = 0L,
    val activeThreads: Int = 4,
    val fuseBypassed: Boolean = false
) {
    val fraction: Float
        get() = if (bytesTotal > 0L) {
            (bytesProcessed.toDouble() / bytesTotal.toDouble()).toFloat().coerceIn(0f, 1f)
        } else if (filesTotal > 0L) {
            (filesProcessed.toDouble() / filesTotal.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class ArchiveInfo(
    val path: String,
    val name: String,
    val formatLabel: String,
    val entryCount: Int,
    val uncompressedBytes: Long,
    val compressedBytes: Long
) {
    val ratioPercent: Int
        get() = if (uncompressedBytes > 0L) {
            ((compressedBytes.toDouble() / uncompressedBytes.toDouble()) * 100.0).toInt().coerceIn(0, 999)
        } else 100
}

enum class ShizukuStatus(val label: String) {
    ACTIVE_PRIVILEGED("Shizuku Active (Privileged)"),
    PERMISSION_REQUIRED("Shizuku Permission Needed"),
    NOT_RUNNING("Shizuku Not Running"),
    NOT_INSTALLED("Shizuku Not Installed")
}

data class EngineDiagnostics(
    val shizukuStatus: ShizukuStatus,
    val nativeRustLoaded: Boolean,
    val fuseBypassActive: Boolean,
    val thermalThreadCap: Int,
    val lastIndexPath: String,
    val lastIndexSizeBytes: Long,
    val lastIndexEntries: Int,
    val allFilesAccessGranted: Boolean
)

data class ScrollRestoreTarget(
    val requestId: Long,
    val index: Int,
    val offset: Int
)

data class FileChecksums(
    val fileName: String,
    val filePath: String,
    val fileSize: Long,
    val crc32: String,
    val md5: String,
    val sha1: String,
    val sha256: String,
    val usedRustNative: Boolean = false
) {
    fun matchingAlgorithms(query: String): List<String> {
        val norm = query.trim().lowercase()
        if (norm.isEmpty()) return emptyList()
        val matches = ArrayList<String>(4)
        if (crc32.lowercase() == norm) matches.add("CRC32")
        if (md5.lowercase() == norm) matches.add("MD5")
        if (sha1.lowercase() == norm) matches.add("SHA-1")
        if (sha256.lowercase() == norm) matches.add("SHA-256")
        return matches
    }
}

enum class BatchRenameCounterMode(val token: String, val digits: Int, val label: String) {
    OFF("", 0, "Off"),
    ONE("#", 1, "#"),
    TWO("##", 2, "##"),
    THREE("###", 3, "###")
}

enum class BatchRenameCaseMode(val label: String) {
    UNCHANGED("Keep"),
    LOWER("lowercase"),
    UPPER("UPPERCASE"),
    TITLE("Title Case")
}

enum class BatchRenameExtMode(val label: String) {
    KEEP("Keep Ext"),
    LOWER("lower ext"),
    UPPER("UPPER ext"),
    REPLACE("Custom Ext")
}

data class BatchRenameConfig(
    val findText: String = "",
    val replaceText: String = "",
    val useRegex: Boolean = false,
    val caseSensitive: Boolean = false,
    val prefix: String = "",
    val suffix: String = "",
    val counterMode: BatchRenameCounterMode = BatchRenameCounterMode.OFF,
    val startNumber: Int = 1,
    val caseMode: BatchRenameCaseMode = BatchRenameCaseMode.UNCHANGED,
    val extMode: BatchRenameExtMode = BatchRenameExtMode.KEEP,
    val customExtension: String = ""
)

data class BatchRenamePreviewItem(
    val node: FileNode,
    val oldName: String,
    val newName: String,
    val targetPath: String,
    val changed: Boolean,
    val hasConflict: Boolean
)

data class StorageEntry(
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val fileCount: Long,
    val name: String,
    val path: String
)

enum class FtpConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING
}

enum class ConflictAction {
    SKIP_IDENTICAL,
    OVERWRITE,
    OVERWRITE_OLDER,
    AUTO_RENAME
}

data class FileConflictPrompt(
    val fileName: String,
    val sourceSize: Long,
    val destSize: Long,
    val sourceModMs: Long,
    val destModMs: Long,
    val sourceCrcHex: String? = null,
    val destCrcHex: String? = null
)

data class FtpProfile(
    val id: String,
    val label: String,
    val host: String,
    val port: Int = 21,
    val username: String = "admin",
    val password: String = "",
    val initialPath: String = "/",
    val passiveMode: Boolean = true,
    val useFtps: Boolean = false
)

data class PanelState(
    val panelIndex: Int,
    val currentPath: String,
    val browsingArchivePath: String? = null,
    val archiveSubPath: String = "",
    val activeFtpProfile: FtpProfile? = null,
    val ftpCurrentPath: String = "/",
    val ftpNeedsLogin: Boolean = false,
    val ftpConnectionState: FtpConnectionState = FtpConnectionState.DISCONNECTED,
    val ftpError: String? = null,
    val files: List<FileNode> = emptyList(),
    val selectedPaths: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val scrollRestoreTarget: ScrollRestoreTarget? = null,
    val highlightedPath: String? = null,
    val lastIndexPath: String = "",
    val lastIndexSizeBytes: Long = 0L,
    val lastIndexEntries: Int = 0
) {
    val isBrowsingFtp: Boolean
        get() = activeFtpProfile != null

    val isFtpConnected: Boolean
        get() = activeFtpProfile != null && !ftpNeedsLogin

    val canNavigateUp: Boolean
        get() = when {
            activeFtpProfile != null -> true
            browsingArchivePath != null -> true
            else -> currentPath != "/"
        }

    val tabFolderName: String
        get() = when {
            activeFtpProfile != null -> {
                if (ftpNeedsLogin) {
                    activeFtpProfile.label
                } else {
                    val trimmed = ftpCurrentPath.trimEnd('/')
                    if (trimmed.isEmpty()) "${activeFtpProfile.label}:/" else trimmed.substringAfterLast('/').ifEmpty { activeFtpProfile.label }
                }
            }
            browsingArchivePath != null -> {
                if (archiveSubPath.isNotEmpty()) {
                    archiveSubPath.substringAfterLast('/')
                } else {
                    browsingArchivePath.trimEnd('/').substringAfterLast('/').ifEmpty { "Archive" }
                }
            }
            currentPath == "/" -> "/"
            else -> currentPath.trimEnd('/').substringAfterLast('/').ifEmpty { "Storage" }
        }

    val tabDisplayPath: String
        get() = when {
            activeFtpProfile != null -> {
                val remote = if (ftpNeedsLogin) activeFtpProfile.initialPath else ftpCurrentPath
                "${activeFtpProfile.label}:$remote"
            }
            browsingArchivePath != null -> {
                val arcName = browsingArchivePath.trimEnd('/').substringAfterLast('/').ifEmpty { "archive" }
                if (archiveSubPath.isNotEmpty()) "$arcName/$archiveSubPath" else arcName
            }
            else -> currentPath
        }
}


