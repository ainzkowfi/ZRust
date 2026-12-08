package com.example.engine

import com.example.model.ArchiveExtension
import com.example.model.ArchiveInfo
import com.example.model.FileNode
import com.example.model.OpStatus
import com.example.model.StorageEntry
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * High-speed streaming filesystem & multi-format archive engine with lock-free
 * atomic progress counters, FUSE path translation, and ZipSlip path-traversal protection.
 */
object CoreArchiveEngine {

    val bytesProcessed = AtomicLong(0L)
    val bytesTotal = AtomicLong(0L)
    val filesProcessed = AtomicLong(0L)
    val filesTotal = AtomicLong(0L)
    val statusCode = AtomicLong(OpStatus.IDLE.code)
    val cancelled = AtomicBoolean(false)

    fun thermalThreadCap(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        return (cores - 2).coerceIn(2, 6)
    }

    fun resolveFusePath(path: String, fuseBypass: Boolean): String {
        if (!fuseBypass) return path
        return when {
            path == "/storage/emulated/0" || path.startsWith("/storage/emulated/0/") ->
                "/data/media/0" + path.removePrefix("/storage/emulated/0")
            path == "/sdcard" || path.startsWith("/sdcard/") ->
                "/data/media/0" + path.removePrefix("/sdcard")
            else -> path
        }
    }

    fun resetProgress(totalBytes: Long, totalFiles: Long) {
        bytesProcessed.set(0L)
        bytesTotal.set(totalBytes)
        filesProcessed.set(0L)
        filesTotal.set(totalFiles)
        cancelled.set(false)
        statusCode.set(OpStatus.RUNNING.code)
    }

    fun finishProgress(success: Boolean) {
        val next = when {
            cancelled.get() -> OpStatus.CANCELLED.code
            success -> OpStatus.COMPLETED.code
            else -> OpStatus.ERROR.code
        }
        statusCode.set(next)
    }

    fun getProgressSnapshot(): LongArray = longArrayOf(
        bytesProcessed.get(),
        bytesTotal.get(),
        filesProcessed.get(),
        filesTotal.get(),
        statusCode.get()
    )

    fun cancelOperation() {
        cancelled.set(true)
        statusCode.set(OpStatus.CANCELLED.code)
    }

    fun listDirectoryToBin(
        dirPath: String,
        indexOutPath: String,
        fuseBypass: Boolean,
        showHidden: Boolean
    ): String {
        val resolved = resolveFusePath(dirPath, fuseBypass)
        val dir = File(resolved)
        val children = dir.listFiles() ?: emptyArray()
        val nodes = ArrayList<FileNode>(children.size)

        for (child in children) {
            val name = child.name
            if (!showHidden && name.startsWith(".")) continue
            val isDir = child.isDirectory
            val isArc = !isDir && FileNode.detectArchiveExtension(name) != ArchiveExtension.NONE
            val childCount = if (isDir) (child.list()?.size ?: 0) else 0
            val perms = buildPermissionMask(child)
            nodes.add(
                FileNode(
                    name = name,
                    path = if (dirPath.endsWith("/")) "$dirPath$name" else "$dirPath/$name",
                    isDirectory = isDir,
                    isArchive = isArc,
                    sizeBytes = if (isDir) 0L else child.length(),
                    compressedBytes = if (isDir) 0L else child.length(),
                    lastModifiedMs = child.lastModified(),
                    permissionsMask = perms,
                    childCount = childCount
                )
            )
        }
        BinaryIndexCodec.writeIndex(File(indexOutPath), nodes)
        return indexOutPath
    }

    fun listArchiveToBin(
        archivePath: String,
        subPath: String,
        indexOutPath: String,
        fuseBypass: Boolean
    ): String {
        val resolved = resolveFusePath(archivePath, fuseBypass)
        val file = File(resolved)
        val prefix = subPath.trim('/')
        val ext = FileNode.detectArchiveExtension(file.name)
        val childMap = linkedMapOf<String, FileNode>()

        fun recordEntry(rawName: String, isDir: Boolean, size: Long, compSize: Long, modTime: Long) {
            val clean = rawName.trim('/')
            if (clean.isEmpty()) return
            val rel = if (prefix.isEmpty()) {
                clean
            } else {
                val p = "$prefix/"
                if (!clean.startsWith(p)) return
                clean.removePrefix(p)
            }
            if (rel.isEmpty()) return
            val slashIdx = rel.indexOf('/')
            val immediateName = if (slashIdx >= 0) rel.substring(0, slashIdx) else rel
            val immediateIsDir = slashIdx >= 0 || isDir
            val fullEntryPath = if (prefix.isEmpty()) immediateName else "$prefix/$immediateName"
            val existing = childMap[immediateName]
            if (existing == null) {
                childMap[immediateName] = FileNode(
                    name = immediateName,
                    path = fullEntryPath,
                    isDirectory = immediateIsDir,
                    isArchive = !immediateIsDir && FileNode.detectArchiveExtension(immediateName) != ArchiveExtension.NONE,
                    sizeBytes = if (immediateIsDir) 0L else size.coerceAtLeast(0L),
                    compressedBytes = if (immediateIsDir) 0L else compSize.coerceAtLeast(0L),
                    lastModifiedMs = modTime,
                    permissionsMask = if (immediateIsDir) 493 else 420,
                    childCount = if (immediateIsDir && slashIdx >= 0) 1 else 0
                )
            } else if (immediateIsDir) {
                childMap[immediateName] = existing.copy(
                    isDirectory = true,
                    childCount = existing.childCount + 1
                )
            }
        }

        when (ext) {
            ArchiveExtension.ZIP, ArchiveExtension.APK,
            ArchiveExtension.XAPK, ArchiveExtension.APKS, ArchiveExtension.APKM -> {
                ZipFile(file).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        recordEntry(e.name, e.isDirectory, e.size, e.compressedSize, e.time)
                    }
                }
            }
            ArchiveExtension.SEVEN_Z -> {
                SevenZFile.builder().setFile(file).get().use { sz ->
                    for (e in sz.entries) {
                        recordEntry(
                            e.name,
                            e.isDirectory,
                            e.size,
                            e.size,
                            if (e.hasLastModifiedDate) e.lastModifiedDate.time else 0L
                        )
                    }
                }
            }
            ArchiveExtension.TAR, ArchiveExtension.TAR_GZ, ArchiveExtension.TAR_BZ2, ArchiveExtension.TAR_XZ -> {
                openTarInputStream(file, ext).use { tis ->
                    var entry: TarArchiveEntry? = tis.nextEntry
                    while (entry != null) {
                        recordEntry(
                            entry.name,
                            entry.isDirectory,
                            entry.size,
                            entry.size,
                            entry.modTime?.time ?: 0L
                        )
                        entry = tis.nextEntry
                    }
                }
            }
            ArchiveExtension.GZ, ArchiveExtension.BZ2, ArchiveExtension.XZ -> {
                val innerName = file.name.substringBeforeLast('.')
                recordEntry(innerName, false, file.length(), file.length(), file.lastModified())
            }
            else -> {
                // Unsupported binary formats (e.g., proprietary RAR5 without libzrust_engine.so)
            }
        }

        BinaryIndexCodec.writeIndex(File(indexOutPath), childMap.values.toList())
        return indexOutPath
    }

    fun inspectArchive(archivePath: String, fuseBypass: Boolean): ArchiveInfo {
        val resolved = resolveFusePath(archivePath, fuseBypass)
        val file = File(resolved)
        val ext = FileNode.detectArchiveExtension(file.name)
        var count = 0
        var uncompressed = 0L

        when (ext) {
            ArchiveExtension.ZIP, ArchiveExtension.APK,
            ArchiveExtension.XAPK, ArchiveExtension.APKS, ArchiveExtension.APKM -> {
                ZipFile(file).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        if (!e.isDirectory) {
                            count++
                            if (e.size > 0) uncompressed += e.size
                        }
                    }
                }
            }
            ArchiveExtension.SEVEN_Z -> {
                SevenZFile.builder().setFile(file).get().use { sz ->
                    for (e in sz.entries) {
                        if (!e.isDirectory) {
                            count++
                            if (e.size > 0) uncompressed += e.size
                        }
                    }
                }
            }
            ArchiveExtension.TAR, ArchiveExtension.TAR_GZ, ArchiveExtension.TAR_BZ2, ArchiveExtension.TAR_XZ -> {
                openTarInputStream(file, ext).use { tis ->
                    var e = tis.nextEntry
                    while (e != null) {
                        if (!e.isDirectory) {
                            count++
                            if (e.size > 0) uncompressed += e.size
                        }
                        e = tis.nextEntry
                    }
                }
            }
            else -> {
                count = 1
                uncompressed = file.length()
            }
        }

        return ArchiveInfo(
            path = archivePath,
            name = file.name,
            formatLabel = ext.label.ifEmpty { "ARCHIVE" },
            entryCount = count,
            uncompressedBytes = uncompressed,
            compressedBytes = file.length()
        )
    }

    fun extractArchive(
        archivePath: String,
        destDir: String,
        fuseBypass: Boolean,
        entryPrefixFilter: String? = null
    ): Boolean {
        val resolvedArchive = File(resolveFusePath(archivePath, fuseBypass))
        val resolvedDest = File(resolveFusePath(destDir, fuseBypass))
        if (!resolvedArchive.exists()) return false
        resolvedDest.mkdirs()

        val ext = FileNode.detectArchiveExtension(resolvedArchive.name)
        return try {
            when (ext) {
                ArchiveExtension.ZIP, ArchiveExtension.APK,
                ArchiveExtension.XAPK, ArchiveExtension.APKS, ArchiveExtension.APKM ->
                    extractZip(resolvedArchive, resolvedDest, entryPrefixFilter)
                ArchiveExtension.SEVEN_Z -> extractSevenZ(resolvedArchive, resolvedDest, entryPrefixFilter)
                ArchiveExtension.TAR, ArchiveExtension.TAR_GZ, ArchiveExtension.TAR_BZ2, ArchiveExtension.TAR_XZ ->
                    extractTar(resolvedArchive, ext, resolvedDest, entryPrefixFilter)
                ArchiveExtension.GZ, ArchiveExtension.BZ2, ArchiveExtension.XZ ->
                    extractSingleCompressed(resolvedArchive, ext, resolvedDest)
                else -> {
                    resetProgress(0L, 0L)
                    finishProgress(false)
                    false
                }
            }
        } catch (_: Exception) {
            finishProgress(false)
            false
        }
    }

    private fun extractZip(archive: File, destRoot: File, filter: String?): Boolean {
        ZipFile(archive).use { zip ->
            var totalBytes = 0L
            var totalFiles = 0L
            val all = ArrayList<ZipEntry>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                if (matchesFilter(e.name, filter)) {
                    all.add(e)
                    if (!e.isDirectory) {
                        totalBytes += e.size.coerceAtLeast(0L)
                        totalFiles++
                    }
                }
            }
            resetProgress(totalBytes, totalFiles)

            val buf = ByteArray(128 * 1024)
            for (e in all) {
                if (cancelled.get()) {
                    finishProgress(false)
                    return false
                }
                val target = safeResolve(destRoot, stripFilterPrefix(e.name, filter)) ?: continue
                if (e.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    zip.getInputStream(e).use { input ->
                        BufferedOutputStream(FileOutputStream(target), 128 * 1024).use { out ->
                            copyWithProgress(input, out, buf)
                        }
                    }
                    filesProcessed.incrementAndGet()
                }
            }
            finishProgress(true)
            return true
        }
    }

    private fun extractSevenZ(archive: File, destRoot: File, filter: String?): Boolean {
        SevenZFile.builder().setFile(archive).get().use { sz ->
            var totalBytes = 0L
            var totalFiles = 0L
            for (e in sz.entries) {
                if (matchesFilter(e.name, filter) && !e.isDirectory) {
                    totalBytes += e.size.coerceAtLeast(0L)
                    totalFiles++
                }
            }
            resetProgress(totalBytes, totalFiles)

            val buf = ByteArray(128 * 1024)
            var entry: SevenZArchiveEntry? = sz.nextEntry
            while (entry != null) {
                if (cancelled.get()) {
                    finishProgress(false)
                    return false
                }
                if (matchesFilter(entry.name, filter)) {
                    val target = safeResolve(destRoot, stripFilterPrefix(entry.name, filter))
                    if (target != null) {
                        if (entry.isDirectory) {
                            target.mkdirs()
                        } else {
                            target.parentFile?.mkdirs()
                            BufferedOutputStream(FileOutputStream(target), 128 * 1024).use { out ->
                                var read: Int
                                while (sz.read(buf).also { read = it } > 0) {
                                    if (cancelled.get()) {
                                        finishProgress(false)
                                        return false
                                    }
                                    out.write(buf, 0, read)
                                    bytesProcessed.addAndGet(read.toLong())
                                }
                            }
                            filesProcessed.incrementAndGet()
                        }
                    }
                }
                entry = sz.nextEntry
            }
            finishProgress(true)
            return true
        }
    }

    private fun extractTar(
        archive: File,
        ext: ArchiveExtension,
        destRoot: File,
        filter: String?
    ): Boolean {
        resetProgress(archive.length(), 1L)
        val buf = ByteArray(128 * 1024)
        openTarInputStream(archive, ext).use { tis ->
            var entry: ArchiveEntry? = tis.nextEntry
            while (entry != null) {
                if (cancelled.get()) {
                    finishProgress(false)
                    return false
                }
                if (matchesFilter(entry.name, filter)) {
                    val target = safeResolve(destRoot, stripFilterPrefix(entry.name, filter))
                    if (target != null) {
                        if (entry.isDirectory) {
                            target.mkdirs()
                        } else {
                            target.parentFile?.mkdirs()
                            BufferedOutputStream(FileOutputStream(target), 128 * 1024).use { out ->
                                copyWithProgress(tis, out, buf)
                            }
                            filesProcessed.incrementAndGet()
                        }
                    }
                }
                entry = tis.nextEntry
            }
        }
        finishProgress(true)
        return true
    }

    private fun extractSingleCompressed(
        archive: File,
        ext: ArchiveExtension,
        destRoot: File
    ): Boolean {
        resetProgress(archive.length(), 1L)
        val outName = archive.name.substringBeforeLast('.').ifEmpty { "extracted_file" }
        val target = safeResolve(destRoot, outName) ?: return false
        target.parentFile?.mkdirs()
        val buf = ByteArray(128 * 1024)
        val raw = BufferedInputStream(FileInputStream(archive), 128 * 1024)
        val comp: InputStream = when (ext) {
            ArchiveExtension.GZ -> GzipCompressorInputStream(raw)
            ArchiveExtension.BZ2 -> BZip2CompressorInputStream(raw)
            ArchiveExtension.XZ -> XZCompressorInputStream(raw)
            else -> raw
        }
        comp.use { input ->
            BufferedOutputStream(FileOutputStream(target), 128 * 1024).use { out ->
                copyWithProgress(input, out, buf)
            }
        }
        filesProcessed.incrementAndGet()
        finishProgress(true)
        return true
    }

    fun createArchive(
        outputPath: String,
        sourcePaths: Array<String>,
        format: String,
        compressionLevel: Int,
        fuseBypass: Boolean
    ): Boolean {
        val resolvedOut = File(resolveFusePath(outputPath, fuseBypass))
        resolvedOut.parentFile?.mkdirs()

        val files = ArrayList<Pair<File, String>>()
        var totalBytes = 0L
        for (raw in sourcePaths) {
            val f = File(resolveFusePath(raw, fuseBypass))
            if (f.exists()) {
                totalBytes += collectFiles(f, f.name, files)
            }
        }
        resetProgress(totalBytes, files.size.toLong())

        return try {
            val fmt = format.lowercase()
            val buf = ByteArray(128 * 1024)
            when (fmt) {
                "7z" -> {
                    SevenZOutputFile(resolvedOut).use { sz ->
                        for ((file, relName) in files) {
                            if (cancelled.get()) {
                                finishProgress(false)
                                return false
                            }
                            val entry = sz.createArchiveEntry(file, relName)
                            sz.putArchiveEntry(entry)
                            if (file.isFile) {
                                BufferedInputStream(FileInputStream(file), 128 * 1024).use { inp ->
                                    var r: Int
                                    while (inp.read(buf).also { r = it } != -1) {
                                        if (cancelled.get()) {
                                            finishProgress(false)
                                            return false
                                        }
                                        sz.write(buf, 0, r)
                                        bytesProcessed.addAndGet(r.toLong())
                                    }
                                }
                            }
                            sz.closeArchiveEntry()
                            filesProcessed.incrementAndGet()
                        }
                        sz.finish()
                    }
                }
                "tar", "tar.gz", "tgz", "tar.bz2", "tar.xz" -> {
                    val baseOut = BufferedOutputStream(FileOutputStream(resolvedOut), 128 * 1024)
                    val wrappedOut: OutputStream = when (fmt) {
                        "tar.gz", "tgz" -> GzipCompressorOutputStream(baseOut)
                        "tar.bz2" -> BZip2CompressorOutputStream(baseOut)
                        "tar.xz" -> XZCompressorOutputStream(baseOut)
                        else -> baseOut
                    }
                    TarArchiveOutputStream(wrappedOut).apply {
                        setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                        setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                    }.use { tos ->
                        for ((file, relName) in files) {
                            if (cancelled.get()) {
                                finishProgress(false)
                                return false
                            }
                            val entry = tos.createArchiveEntry(file, relName)
                            tos.putArchiveEntry(entry)
                            if (file.isFile) {
                                BufferedInputStream(FileInputStream(file), 128 * 1024).use { inp ->
                                    copyWithProgress(inp, tos, buf)
                                }
                            }
                            tos.closeArchiveEntry()
                            filesProcessed.incrementAndGet()
                        }
                        tos.finish()
                    }
                }
                else -> {
                    ZipOutputStream(BufferedOutputStream(FileOutputStream(resolvedOut), 128 * 1024)).use { zos ->
                        val lvl = compressionLevel.coerceIn(0, 9)
                        zos.setLevel(if (lvl == 0) Deflater.NO_COMPRESSION else lvl)
                        for ((file, relName) in files) {
                            if (cancelled.get()) {
                                finishProgress(false)
                                return false
                            }
                            val entryName = if (file.isDirectory && !relName.endsWith("/")) "$relName/" else relName
                            val ze = ZipEntry(entryName)
                            ze.time = file.lastModified()
                            zos.putNextEntry(ze)
                            if (file.isFile) {
                                BufferedInputStream(FileInputStream(file), 128 * 1024).use { inp ->
                                    copyWithProgress(inp, zos, buf)
                                }
                            }
                            zos.closeEntry()
                            filesProcessed.incrementAndGet()
                        }
                    }
                }
            }
            finishProgress(true)
            true
        } catch (_: Exception) {
            finishProgress(false)
            false
        }
    }

    fun testArchive(archivePath: String, fuseBypass: Boolean): Boolean {
        val file = File(resolveFusePath(archivePath, fuseBypass))
        if (!file.exists()) return false
        val ext = FileNode.detectArchiveExtension(file.name)
        val buf = ByteArray(128 * 1024)
        return try {
            when (ext) {
                ArchiveExtension.ZIP, ArchiveExtension.APK,
                ArchiveExtension.XAPK, ArchiveExtension.APKS, ArchiveExtension.APKM -> {
                    ZipFile(file).use { zip ->
                        var totalBytes = 0L
                        var totalFiles = 0L
                        val all = ArrayList<ZipEntry>()
                        val entries = zip.entries()
                        while (entries.hasMoreElements()) {
                            val e = entries.nextElement()
                            all.add(e)
                            if (!e.isDirectory) {
                                totalBytes += e.size.coerceAtLeast(0L)
                                totalFiles++
                            }
                        }
                        resetProgress(totalBytes, totalFiles)
                        for (e in all) {
                            if (cancelled.get()) {
                                finishProgress(false)
                                return false
                            }
                            if (!e.isDirectory) {
                                zip.getInputStream(e).use { inp ->
                                    drainStream(inp, buf)
                                }
                                filesProcessed.incrementAndGet()
                            }
                        }
                    }
                    finishProgress(true)
                    true
                }
                ArchiveExtension.SEVEN_Z -> {
                    SevenZFile.builder().setFile(file).get().use { sz ->
                        resetProgress(file.length(), 1L)
                        var entry = sz.nextEntry
                        while (entry != null) {
                            if (cancelled.get()) {
                                finishProgress(false)
                                return false
                            }
                            if (!entry.isDirectory) {
                                var r: Int
                                while (sz.read(buf).also { r = it } > 0) {
                                    bytesProcessed.addAndGet(r.toLong())
                                }
                                filesProcessed.incrementAndGet()
                            }
                            entry = sz.nextEntry
                        }
                    }
                    finishProgress(true)
                    true
                }
                ArchiveExtension.TAR, ArchiveExtension.TAR_GZ, ArchiveExtension.TAR_BZ2, ArchiveExtension.TAR_XZ -> {
                    resetProgress(file.length(), 1L)
                    openTarInputStream(file, ext).use { tis ->
                        var e = tis.nextEntry
                        while (e != null) {
                            if (cancelled.get()) {
                                finishProgress(false)
                                return false
                            }
                            if (!e.isDirectory) {
                                drainStream(tis, buf)
                                filesProcessed.incrementAndGet()
                            }
                            e = tis.nextEntry
                        }
                    }
                    finishProgress(true)
                    true
                }
                else -> {
                    resetProgress(file.length(), 1L)
                    finishProgress(false)
                    false
                }
            }
        } catch (_: Exception) {
            finishProgress(false)
            false
        }
    }

    fun copyOrMove(
        sourcePaths: Array<String>,
        destDir: String,
        isMove: Boolean,
        fuseBypass: Boolean
    ): Boolean {
        val destRoot = File(resolveFusePath(destDir, fuseBypass))
        destRoot.mkdirs()

        val resolvedSources = sourcePaths.map { File(resolveFusePath(it, fuseBypass)) }.filter { it.exists() }
        var totalBytes = 0L
        var totalFiles = 0L
        for (s in resolvedSources) {
            val pair = measureTree(s)
            totalBytes += pair.first
            totalFiles += pair.second
        }
        resetProgress(totalBytes, totalFiles)

        return try {
            for (src in resolvedSources) {
                if (cancelled.get()) {
                    finishProgress(false)
                    return false
                }
                val dst = uniqueTarget(destRoot, src.name)
                if (isMove && src.renameTo(dst)) {
                    val pair = measureTree(dst)
                    bytesProcessed.addAndGet(pair.first)
                    filesProcessed.addAndGet(pair.second)
                    continue
                }
                copyTree(src, dst)
                if (isMove) {
                    src.deleteRecursively()
                }
            }
            finishProgress(true)
            true
        } catch (_: Exception) {
            finishProgress(false)
            false
        }
    }

    fun deletePaths(paths: Array<String>, fuseBypass: Boolean): Boolean {
        var allOk = true
        for (raw in paths) {
            val f = File(resolveFusePath(raw, fuseBypass))
            if (f.exists()) {
                val deleted = if (f.isDirectory) f.deleteRecursively() else f.delete()
                if (!deleted) allOk = false
            }
        }
        return allOk
    }

    fun createDirectory(path: String, fuseBypass: Boolean): Boolean {
        val dir = File(resolveFusePath(path, fuseBypass))
        return dir.exists() || dir.mkdirs()
    }

    fun renamePath(oldPath: String, newPath: String, fuseBypass: Boolean): Boolean {
        val oldFile = File(resolveFusePath(oldPath, fuseBypass))
        val newFile = File(resolveFusePath(newPath, fuseBypass))
        return oldFile.exists() && oldFile.renameTo(newFile)
    }

    fun writeTextFile(path: String, content: String, fuseBypass: Boolean): Boolean {
        return try {
            val file = File(resolveFusePath(path, fuseBypass))
            file.parentFile?.mkdirs()
            file.writeText(content, Charsets.UTF_8)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Single-pass streaming CRC32, MD5, SHA-1, and SHA-256 checksum computation.
     * Returns "crc32|md5|sha1|sha256" lowercase hex string, or "" on failure.
     */
    fun computeChecksums(path: String, fuseBypass: Boolean): String {
        val file = File(resolveFusePath(path, fuseBypass))
        if (!file.exists() || !file.isFile) return ""
        return try {
            val crc = CRC32()
            val md5 = MessageDigest.getInstance("MD5")
            val sha1 = MessageDigest.getInstance("SHA-1")
            val sha256 = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(256 * 1024)
            BufferedInputStream(FileInputStream(file), 256 * 1024).use { inp ->
                var r: Int
                while (inp.read(buf).also { r = it } != -1) {
                    crc.update(buf, 0, r)
                    md5.update(buf, 0, r)
                    sha1.update(buf, 0, r)
                    sha256.update(buf, 0, r)
                }
            }
            val crcHex = "%08x".format(crc.value)
            val md5Hex = md5.digest().joinToString("") { "%02x".format(it) }
            val sha1Hex = sha1.digest().joinToString("") { "%02x".format(it) }
            val sha256Hex = sha256.digest().joinToString("") { "%02x".format(it) }
            "$crcHex|$md5Hex|$sha1Hex|$sha256Hex"
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Two-phase collision-safe batch rename matching rust-engine/src/fs_ops.rs.
     */
    fun batchRename(oldPaths: Array<String>, newPaths: Array<String>, fuseBypass: Boolean): Int {
        if (oldPaths.size != newPaths.size || oldPaths.isEmpty()) return 0
        val pairs = ArrayList<Pair<File, File>>(oldPaths.size)
        for (i in oldPaths.indices) {
            val oldFile = File(resolveFusePath(oldPaths[i], fuseBypass))
            val newFile = File(resolveFusePath(newPaths[i], fuseBypass))
            if (oldFile.absolutePath != newFile.absolutePath && oldFile.exists()) {
                pairs.add(oldFile to newFile)
            }
        }
        if (pairs.isEmpty()) return 0

        val nonce = System.nanoTime()
        val staged = ArrayList<Triple<File, File, File>>(pairs.size)
        for ((idx, pair) in pairs.withIndex()) {
            val (oldFile, finalFile) = pair
            val tmpFile = File("${oldFile.absolutePath}.zrust_tmp_${nonce}_$idx")
            if (oldFile.renameTo(tmpFile)) {
                staged.add(Triple(oldFile, tmpFile, finalFile))
            }
        }

        var renamed = 0
        for ((origFile, tmpFile, finalFile) in staged) {
            if (!finalFile.exists() && tmpFile.renameTo(finalFile)) {
                renamed++
            } else {
                tmpFile.renameTo(origFile)
            }
        }
        return renamed
    }

    /**
     * Multi-threaded storage space analyzer (Kotlin fallback matching ZRAN v1 binary format).
     */
    fun analyzeStorageToBin(rootPath: String, outPath: String, fuseBypass: Boolean): String {
        resetProgress(0L, 0L)
        val resolvedRoot = File(resolveFusePath(rootPath, fuseBypass))
        val children = resolvedRoot.listFiles() ?: emptyArray()
        val subdirs = ArrayList<File>()
        var looseBytes = 0L
        var looseCount = 0L

        for (child in children) {
            if (Files.isSymbolicLink(child.toPath())) continue
            if (child.isDirectory) {
                subdirs.add(child)
            } else if (child.isFile) {
                looseBytes += child.length()
                looseCount++
            }
        }

        val pool = Executors.newFixedThreadPool(thermalThreadCap())
        val entries = ArrayList<StorageEntry>(subdirs.size + 1)
        try {
            val tasks = subdirs.map { dir ->
                Callable {
                    val (bytes, count) = measureTreeIterative(dir)
                    StorageEntry(
                        isDirectory = true,
                        sizeBytes = bytes,
                        fileCount = count,
                        name = dir.name,
                        path = dir.absolutePath
                    )
                }
            }
            val futures = pool.invokeAll(tasks)
            for (future in futures) {
                runCatching { entries.add(future.get()) }
            }
        } finally {
            pool.shutdownNow()
        }

        if (looseCount > 0L) {
            entries.add(
                StorageEntry(
                    isDirectory = false,
                    sizeBytes = looseBytes,
                    fileCount = looseCount,
                    name = "(Loose Files)",
                    path = resolvedRoot.absolutePath
                )
            )
        }

        entries.sortByDescending { it.sizeBytes }
        BinaryIndexCodec.writeAnalysis(File(outPath), entries)
        finishProgress(!cancelled.get())
        return outPath
    }

    private fun measureTreeIterative(root: File): Pair<Long, Long> {
        var bytes = 0L
        var count = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        while (stack.isNotEmpty() && !cancelled.get()) {
            val current = stack.removeLast()
            val list = current.listFiles() ?: continue
            for (child in list) {
                if (Files.isSymbolicLink(child.toPath())) continue
                if (child.isDirectory) {
                    stack.addLast(child)
                } else if (child.isFile) {
                    val len = child.length()
                    bytes += len
                    count++
                    bytesProcessed.addAndGet(len)
                    filesProcessed.incrementAndGet()
                }
            }
        }
        return bytes to count
    }

    private fun copyTree(src: File, dst: File) {
        if (cancelled.get()) throw IOException("Cancelled")
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child ->
                copyTree(child, File(dst, child.name))
            }
        } else {
            dst.parentFile?.mkdirs()
            FileInputStream(src).channel.use { inCh ->
                FileOutputStream(dst).channel.use { outCh ->
                    val size = inCh.size()
                    var pos = 0L
                    val chunk = 4L * 1024L * 1024L
                    while (pos < size) {
                        if (cancelled.get()) throw IOException("Cancelled")
                        val transferred = inCh.transferTo(pos, chunk, outCh)
                        if (transferred <= 0L) break
                        pos += transferred
                        bytesProcessed.addAndGet(transferred)
                    }
                }
            }
            filesProcessed.incrementAndGet()
        }
    }

    private fun openTarInputStream(file: File, ext: ArchiveExtension): TarArchiveInputStream {
        val buffered = BufferedInputStream(FileInputStream(file), 128 * 1024)
        val stream: InputStream = when (ext) {
            ArchiveExtension.TAR_GZ -> GzipCompressorInputStream(buffered)
            ArchiveExtension.TAR_BZ2 -> BZip2CompressorInputStream(buffered)
            ArchiveExtension.TAR_XZ -> XZCompressorInputStream(buffered)
            else -> buffered
        }
        return TarArchiveInputStream(stream)
    }

    private fun copyWithProgress(input: InputStream, output: OutputStream, buf: ByteArray) {
        var read: Int
        while (input.read(buf).also { read = it } != -1) {
            if (cancelled.get()) throw IOException("Cancelled")
            output.write(buf, 0, read)
            bytesProcessed.addAndGet(read.toLong())
        }
    }

    private fun drainStream(input: InputStream, buf: ByteArray) {
        var read: Int
        while (input.read(buf).also { read = it } != -1) {
            if (cancelled.get()) throw IOException("Cancelled")
            bytesProcessed.addAndGet(read.toLong())
        }
    }

    private fun collectFiles(root: File, rel: String, out: MutableList<Pair<File, String>>): Long {
        var sum = 0L
        if (root.isDirectory) {
            val children = root.listFiles()
            if (children.isNullOrEmpty()) {
                out.add(root to "$rel/")
            } else {
                for (c in children) {
                    sum += collectFiles(c, "$rel/${c.name}", out)
                }
            }
        } else {
            out.add(root to rel)
            sum += root.length()
        }
        return sum
    }

    private fun measureTree(root: File): Pair<Long, Long> {
        if (!root.exists()) return 0L to 0L
        if (root.isFile) return root.length() to 1L
        var bytes = 0L
        var count = 0L
        root.listFiles()?.forEach { c ->
            val p = measureTree(c)
            bytes += p.first
            count += p.second
        }
        return bytes to count
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_($i)$ext")
            i++
        }
        return candidate
    }

    private fun matchesFilter(entryName: String, filter: String?): Boolean {
        if (filter.isNullOrBlank()) return true
        val cleanEntry = entryName.trim('/')
        val cleanFilter = filter.trim('/')
        return cleanEntry == cleanFilter || cleanEntry.startsWith("$cleanFilter/")
    }

    private fun stripFilterPrefix(entryName: String, filter: String?): String {
        if (filter.isNullOrBlank()) return entryName
        val cleanFilter = filter.trim('/')
        val parent = cleanFilter.substringBeforeLast('/', "")
        return if (parent.isEmpty()) entryName else entryName.trimStart('/').removePrefix("$parent/")
    }

    private fun safeResolve(destRoot: File, relPath: String): File? {
        val clean = relPath.trimStart('/')
        if (clean.isEmpty()) return null
        val target = File(destRoot, clean)
        val rootCanonical = destRoot.canonicalPath
        val targetCanonical = target.canonicalPath
        return if (targetCanonical == rootCanonical || targetCanonical.startsWith("$rootCanonical${File.separator}")) {
            target
        } else {
            null
        }
    }

    private fun buildPermissionMask(file: File): Int {
        var mask = 0
        if (file.canRead()) mask = mask or 0b100_100_100
        if (file.canWrite()) mask = mask or 0b010_000_000
        if (file.canExecute() || file.isDirectory) mask = mask or 0b001_001_001
        return mask
    }
}
