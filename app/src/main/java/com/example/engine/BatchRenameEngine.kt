package com.example.engine

import com.example.model.BatchRenameCaseMode
import com.example.model.BatchRenameConfig
import com.example.model.BatchRenameCounterMode
import com.example.model.BatchRenameExtMode
import com.example.model.BatchRenamePreviewItem
import com.example.model.FileNode
import java.io.File
import java.util.Locale

/**
 * Pure transformation & collision-detection engine for Multi-Select Batch Rename.
 */
object BatchRenameEngine {

    data class PreviewResult(
        val items: List<BatchRenamePreviewItem>,
        val regexError: String? = null,
        val hasConflicts: Boolean = false,
        val changedCount: Int = 0
    )

    fun buildPreview(
        selectedNodes: List<FileNode>,
        existingSiblingNames: Set<String>,
        config: BatchRenameConfig
    ): PreviewResult {
        val regexResult: Result<Regex?> = if (config.useRegex && config.findText.isNotEmpty()) {
            runCatching {
                val opts = if (config.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
                Regex(config.findText, opts)
            }
        } else {
            Result.success(null)
        }

        if (regexResult.isFailure) {
            val err = regexResult.exceptionOrNull()?.message ?: "Invalid regular expression"
            val unchanged = selectedNodes.map { node ->
                BatchRenamePreviewItem(
                    node = node,
                    oldName = node.name,
                    newName = node.name,
                    targetPath = node.path,
                    changed = false,
                    hasConflict = false
                )
            }
            return PreviewResult(items = unchanged, regexError = err)
        }

        val compiledRegex = regexResult.getOrNull()
        val selectedNames = selectedNodes.map { it.name }.toSet()
        val untouchedSiblings = existingSiblingNames - selectedNames

        val rawNewNames = selectedNodes.mapIndexed { index, node ->
            transformName(
                node = node,
                counterValue = config.startNumber + index,
                config = config,
                compiledRegex = compiledRegex
            )
        }

        val duplicateCounts = rawNewNames.groupingBy { it }.eachCount()
        var anyConflict = false
        var changedCount = 0

        val items = selectedNodes.mapIndexed { index, node ->
            val newName = rawNewNames[index]
            val changed = newName != node.name
            if (changed) changedCount++

            val invalidName = newName.isBlank() || newName.contains('/') || newName == "." || newName == ".."
            val collidesWithDuplicate = (duplicateCounts[newName] ?: 0) > 1
            val collidesWithUntouched = newName in untouchedSiblings && changed
            val hasConflict = invalidName || collidesWithDuplicate || collidesWithUntouched
            if (hasConflict) anyConflict = true

            val parent = File(node.path).parent ?: ""
            val targetPath = when {
                parent.isEmpty() -> newName
                parent.endsWith("/") -> "$parent$newName"
                else -> "$parent/$newName"
            }

            BatchRenamePreviewItem(
                node = node,
                oldName = node.name,
                newName = newName,
                targetPath = targetPath,
                changed = changed,
                hasConflict = hasConflict
            )
        }

        return PreviewResult(
            items = items,
            regexError = null,
            hasConflicts = anyConflict,
            changedCount = changedCount
        )
    }

    private fun transformName(
        node: FileNode,
        counterValue: Int,
        config: BatchRenameConfig,
        compiledRegex: Regex?
    ): String {
        val isDir = node.isDirectory
        val dotIdx = if (!isDir) node.name.lastIndexOf('.') else -1
        var stem = if (dotIdx > 0) node.name.substring(0, dotIdx) else node.name
        var ext = if (dotIdx > 0) node.name.substring(dotIdx + 1) else ""

        // 1. Find & Replace on stem
        if (config.findText.isNotEmpty()) {
            val replacementExpanded = expandCounterTokens(config.replaceText, counterValue, config.counterMode)
            stem = if (compiledRegex != null) {
                compiledRegex.replace(stem, replacementExpanded)
            } else {
                stem.replace(
                    oldValue = config.findText,
                    newValue = replacementExpanded,
                    ignoreCase = !config.caseSensitive
                )
            }
        }

        // 2. Prefix / Suffix on stem (also expands any #/##/### tokens inside prefix or suffix)
        val expandedPrefix = expandCounterTokens(config.prefix, counterValue, config.counterMode)
        val expandedSuffix = expandCounterTokens(config.suffix, counterValue, config.counterMode)
        stem = "$expandedPrefix$stem$expandedSuffix"

        // 3. Automatic sequential counter if enabled and user didn't place # tokens manually
        val manualTokenUsed = hasHashToken(config.prefix) ||
            hasHashToken(config.suffix) ||
            (config.findText.isNotEmpty() && hasHashToken(config.replaceText))
        if (config.counterMode != BatchRenameCounterMode.OFF && !manualTokenUsed) {
            val formatted = counterValue.toString().padStart(config.counterMode.digits, '0')
            stem = "${stem}_$formatted"
        }

        // 4. Case option on stem
        stem = when (config.caseMode) {
            BatchRenameCaseMode.UNCHANGED -> stem
            BatchRenameCaseMode.LOWER -> stem.lowercase(Locale.ROOT)
            BatchRenameCaseMode.UPPER -> stem.uppercase(Locale.ROOT)
            BatchRenameCaseMode.TITLE -> toTitleCase(stem)
        }

        if (isDir) {
            return stem.trim().ifEmpty { node.name }
        }

        // 5. Extension option for files
        val finalExt = when (config.extMode) {
            BatchRenameExtMode.KEEP -> ext
            BatchRenameExtMode.LOWER -> ext.lowercase(Locale.ROOT)
            BatchRenameExtMode.UPPER -> ext.uppercase(Locale.ROOT)
            BatchRenameExtMode.REPLACE -> config.customExtension.trim().trimStart('.')
        }

        val cleanStem = stem.trim().ifEmpty { node.name.substringBeforeLast('.') }
        return if (finalExt.isEmpty()) cleanStem else "$cleanStem.$finalExt"
    }

    private fun hasHashToken(input: String): Boolean = input.contains('#')

    private fun expandCounterTokens(
        input: String,
        counterValue: Int,
        fallbackMode: BatchRenameCounterMode
    ): String {
        if (!input.contains('#')) return input
        return Regex("#+").replace(input) { match ->
            val width = maxOf(match.value.length, fallbackMode.digits.coerceAtLeast(1))
            counterValue.toString().padStart(width, '0')
        }
    }

    private fun toTitleCase(input: String): String {
        val sb = StringBuilder(input.length)
        var capNext = true
        for (ch in input) {
            if (!ch.isLetterOrDigit()) {
                sb.append(ch)
                capNext = true
            } else if (capNext) {
                sb.append(ch.titlecaseChar())
                capNext = false
            } else {
                sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString()
    }
}
