package com.example.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    private val dateFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatTimestamp(epochMs: Long): String {
        if (epochMs <= 0L) return "--"
        return dateFormatter.format(Date(epochMs))
    }

    fun formatPermissions(mask: Int, isDir: Boolean): String {
        val prefix = if (isDir) 'd' else '-'
        val chars = charArrayOf(
            prefix,
            if ((mask and 0b100_000_000) != 0) 'r' else '-',
            if ((mask and 0b010_000_000) != 0) 'w' else '-',
            if ((mask and 0b001_000_000) != 0) 'x' else '-',
            if ((mask and 0b000_100_000) != 0) 'r' else '-',
            if ((mask and 0b000_010_000) != 0) 'w' else '-',
            if ((mask and 0b000_001_000) != 0) 'x' else '-',
            if ((mask and 0b000_000_100) != 0) 'r' else '-',
            if ((mask and 0b000_000_010) != 0) 'w' else '-',
            if ((mask and 0b000_000_001) != 0) 'x' else '-'
        )
        return String(chars)
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return "--"
        val m = seconds / 60L
        val s = seconds % 60L
        return if (m > 0) "${m}m ${s}s" else "${s}s"
    }
}
