package com.example.engine

import com.example.model.FileNode
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Zero-Binder-Overflow binary index codec.
 *
 * Matches the exact layout produced by rust-engine/src/index_bin.rs ("ZRID" v1):
 * Header: [4B magic "ZRID"][4B u32 version=1][4B u32 entry_count]
 * Entry:  [1B flags (0x01=dir, 0x02=archive)]
 *         [8B u64 size_bytes][8B u64 compressed_bytes]
 *         [8B i64 modified_ms][4B u32 perms][4B u32 child_count]
 *         [2B u16 name_len][name_utf8][2B u16 path_len][path_utf8]
 */
object BinaryIndexCodec {
    private val MAGIC = byteArrayOf('Z'.code.toByte(), 'R'.code.toByte(), 'I'.code.toByte(), 'D'.code.toByte())
    private const val VERSION = 1

    fun writeIndex(outFile: File, entries: List<FileNode>): Long {
        outFile.parentFile?.mkdirs()
        BufferedOutputStream(FileOutputStream(outFile), 64 * 1024).use { bos ->
            val header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            header.put(MAGIC)
            header.putInt(VERSION)
            header.putInt(entries.size)
            bos.write(header.array())

            val fixed = ByteBuffer.allocate(33).order(ByteOrder.LITTLE_ENDIAN)
            val lenBuf = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)

            for (entry in entries) {
                fixed.clear()
                var flags = 0
                if (entry.isDirectory) flags = flags or 0x01
                if (entry.isArchive) flags = flags or 0x02
                fixed.put(flags.toByte())
                fixed.putLong(entry.sizeBytes)
                fixed.putLong(entry.compressedBytes)
                fixed.putLong(entry.lastModifiedMs)
                fixed.putInt(entry.permissionsMask)
                fixed.putInt(entry.childCount)
                bos.write(fixed.array())

                val nameBytes = entry.name.toByteArray(Charsets.UTF_8)
                val nameLen = nameBytes.size.coerceAtMost(65535)
                lenBuf.clear()
                lenBuf.putShort(nameLen.toShort())
                bos.write(lenBuf.array())
                bos.write(nameBytes, 0, nameLen)

                val pathBytes = entry.path.toByteArray(Charsets.UTF_8)
                val pathLen = pathBytes.size.coerceAtMost(65535)
                lenBuf.clear()
                lenBuf.putShort(pathLen.toShort())
                bos.write(lenBuf.array())
                bos.write(pathBytes, 0, pathLen)
            }
            bos.flush()
        }
        return outFile.length()
    }

    /**
     * Memory-maps the index file via FileChannel.map (zero extra Binder copies)
     * and parses entries in little-endian order.
     */
    fun readIndexMapped(indexFile: File): List<FileNode> {
        if (!indexFile.exists() || indexFile.length() < 12L) return emptyList()
        RandomAccessFile(indexFile, "r").use { raf ->
            val channel = raf.channel
            val mapped = channel.map(FileChannel.MapMode.READ_ONLY, 0L, channel.size())
            mapped.order(ByteOrder.LITTLE_ENDIAN)

            val magic = ByteArray(4)
            mapped.get(magic)
            if (!magic.contentEquals(MAGIC)) return emptyList()

            val version = mapped.int
            if (version != VERSION) return emptyList()

            val count = mapped.int.coerceAtLeast(0)
            val result = ArrayList<FileNode>(count)

            for (i in 0 until count) {
                if (mapped.remaining() < 37) break
                val flags = mapped.get().toInt() and 0xFF
                val isDir = (flags and 0x01) != 0
                val isArchive = (flags and 0x02) != 0
                val sizeBytes = mapped.long
                val compressedBytes = mapped.long
                val modifiedMs = mapped.long
                val permsMask = mapped.int
                val childCount = mapped.int

                val nameLen = mapped.short.toInt() and 0xFFFF
                if (mapped.remaining() < nameLen + 2) break
                val nameBytes = ByteArray(nameLen)
                mapped.get(nameBytes)

                val pathLen = mapped.short.toInt() and 0xFFFF
                if (mapped.remaining() < pathLen) break
                val pathBytes = ByteArray(pathLen)
                mapped.get(pathBytes)

                result.add(
                    FileNode(
                        name = String(nameBytes, Charsets.UTF_8),
                        path = String(pathBytes, Charsets.UTF_8),
                        isDirectory = isDir,
                        isArchive = isArchive,
                        sizeBytes = sizeBytes,
                        compressedBytes = compressedBytes,
                        lastModifiedMs = modifiedMs,
                        permissionsMask = permsMask,
                        childCount = childCount
                    )
                )
            }
            return result
        }
    }

    private val ANALYSIS_MAGIC = byteArrayOf('Z'.code.toByte(), 'R'.code.toByte(), 'A'.code.toByte(), 'N'.code.toByte())

    fun writeAnalysis(outFile: File, entries: List<com.example.model.StorageEntry>): Long {
        outFile.parentFile?.mkdirs()
        BufferedOutputStream(FileOutputStream(outFile), 64 * 1024).use { bos ->
            val header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            header.put(ANALYSIS_MAGIC)
            header.putInt(VERSION)
            header.putInt(entries.size)
            bos.write(header.array())

            val fixed = ByteBuffer.allocate(17).order(ByteOrder.LITTLE_ENDIAN)
            val lenBuf = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)

            for (entry in entries) {
                fixed.clear()
                fixed.put(if (entry.isDirectory) 1.toByte() else 0.toByte())
                fixed.putLong(entry.sizeBytes)
                fixed.putLong(entry.fileCount)
                bos.write(fixed.array())

                val nameBytes = entry.name.toByteArray(Charsets.UTF_8)
                val nameLen = nameBytes.size.coerceAtMost(65535)
                lenBuf.clear()
                lenBuf.putShort(nameLen.toShort())
                bos.write(lenBuf.array())
                bos.write(nameBytes, 0, nameLen)

                val pathBytes = entry.path.toByteArray(Charsets.UTF_8)
                val pathLen = pathBytes.size.coerceAtMost(65535)
                lenBuf.clear()
                lenBuf.putShort(pathLen.toShort())
                bos.write(lenBuf.array())
                bos.write(pathBytes, 0, pathLen)
            }
            bos.flush()
        }
        return outFile.length()
    }

    fun readAnalysisMapped(indexFile: File): List<com.example.model.StorageEntry> {
        if (!indexFile.exists() || indexFile.length() < 12L) return emptyList()
        RandomAccessFile(indexFile, "r").use { raf ->
            val channel = raf.channel
            val mapped = channel.map(FileChannel.MapMode.READ_ONLY, 0L, channel.size())
            mapped.order(ByteOrder.LITTLE_ENDIAN)

            val magic = ByteArray(4)
            mapped.get(magic)
            if (!magic.contentEquals(ANALYSIS_MAGIC)) return emptyList()

            val version = mapped.int
            if (version != VERSION) return emptyList()

            val count = mapped.int.coerceAtLeast(0)
            val result = ArrayList<com.example.model.StorageEntry>(count)

            for (i in 0 until count) {
                if (mapped.remaining() < 21) break
                val isDir = (mapped.get().toInt() and 0x01) != 0
                val sizeBytes = mapped.long
                val fileCount = mapped.long

                val nameLen = mapped.short.toInt() and 0xFFFF
                if (mapped.remaining() < nameLen + 2) break
                val nameBytes = ByteArray(nameLen)
                mapped.get(nameBytes)

                val pathLen = mapped.short.toInt() and 0xFFFF
                if (mapped.remaining() < pathLen) break
                val pathBytes = ByteArray(pathLen)
                mapped.get(pathBytes)

                result.add(
                    com.example.model.StorageEntry(
                        isDirectory = isDir,
                        sizeBytes = sizeBytes,
                        fileCount = fileCount,
                        name = String(nameBytes, Charsets.UTF_8),
                        path = String(pathBytes, Charsets.UTF_8)
                    )
                )
            }
            return result
        }
    }
}
