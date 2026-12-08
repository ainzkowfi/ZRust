package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.BatchRenameEngine
import com.example.model.BatchRenameCaseMode
import com.example.model.BatchRenameConfig
import com.example.model.BatchRenameCounterMode
import com.example.model.BatchRenameExtMode
import com.example.model.BatchRenamePreviewItem
import com.example.model.FileChecksums
import com.example.model.FileNode
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalTopBar
import com.example.ui.theme.DangerRed
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ZArchiverGreen

@Composable
fun PropertiesDialog(
    node: FileNode,
    onDismiss: () -> Unit,
    onOpenChecksums: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSheet,
        title = {
            Text(
                text = node.name,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PropertyRow("Type", if (node.isDirectory) "Directory" else node.fileCategory.name)
                PropertyRow("Path", node.path)
                PropertyRow(
                    "Size",
                    if (node.isDirectory) "${node.childCount} items" else "${Formatters.formatBytes(node.sizeBytes)} (${node.sizeBytes} B)"
                )
                PropertyRow("Modified", Formatters.formatTimestamp(node.lastModifiedMs))
                PropertyRow("Permissions", Formatters.formatPermissions(node.permissionsMask, node.isDirectory))
            }
        },
        confirmButton = {
            if (!node.isDirectory) {
                Button(
                    onClick = onOpenChecksums,
                    colors = ButtonDefaults.buttonColors(containerColor = ZArchiverGreen, contentColor = AmoledBlack),
                    modifier = Modifier.testTag("properties_checksum_button")
                ) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Checksum")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("Close", color = ZArchiverGreen) }
            }
        },
        dismissButton = {
            if (!node.isDirectory) {
                TextButton(onClick = onDismiss) { Text("Close", color = TextSecondary) }
            }
        }
    )
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(color = TextMuted, fontSize = 10.sp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ChecksumDialog(
    node: FileNode,
    isComputing: Boolean,
    result: FileChecksums?,
    onCopied: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var compareInput by remember(node.path) { mutableStateOf("") }
    val trimmedQuery = compareInput.trim()
    val matches = remember(trimmedQuery, result) {
        if (result == null || trimmedQuery.isEmpty()) emptyList() else result.matchingAlgorithms(trimmedQuery)
    }
    val hasCompareInput = trimmedQuery.isNotEmpty() && result != null
    val isMatch = matches.isNotEmpty()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .background(SurfaceSheet, RoundedCornerShape(8.dp))
                .border(1.dp, HairlineDivider, RoundedCornerShape(8.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Checksums",
                        style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
                    )
                    Text(
                        text = "${node.name} • ${Formatters.formatBytes(node.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (result != null) {
                    Text(
                        text = if (result.usedRustNative) "RUST" else "JVM",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = ZArchiverGreen,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }

            HorizontalDivider(color = HairlineDivider)

            if (isComputing) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Computing CRC32, MD5, SHA-1 & SHA-256...",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                    )
                    LinearProgressIndicator(
                        color = ZArchiverGreen,
                        trackColor = CharcoalTopBar,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            } else if (result != null) {
                ChecksumValueRow("CRC32", result.crc32) {
                    clipboard.setText(AnnotatedString(result.crc32))
                    onCopied("Copied CRC32")
                }
                HorizontalDivider(color = HairlineDivider)
                ChecksumValueRow("MD5", result.md5) {
                    clipboard.setText(AnnotatedString(result.md5))
                    onCopied("Copied MD5")
                }
                HorizontalDivider(color = HairlineDivider)
                ChecksumValueRow("SHA-1", result.sha1) {
                    clipboard.setText(AnnotatedString(result.sha1))
                    onCopied("Copied SHA-1")
                }
                HorizontalDivider(color = HairlineDivider)
                ChecksumValueRow("SHA-256", result.sha256) {
                    clipboard.setText(AnnotatedString(result.sha256))
                    onCopied("Copied SHA-256")
                }

                HorizontalDivider(color = HairlineDivider)

                val borderColor = when {
                    !hasCompareInput -> TextMuted
                    isMatch -> ZArchiverGreen
                    else -> DangerRed
                }

                OutlinedTextField(
                    value = compareInput,
                    onValueChange = { compareInput = it },
                    label = { Text("Compare Hash") },
                    placeholder = { Text("Paste expected CRC32 / MD5 / SHA-1 / SHA-256", color = TextMuted) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = TextPrimary
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = borderColor,
                        unfocusedBorderColor = borderColor,
                        focusedLabelColor = borderColor,
                        unfocusedLabelColor = TextSecondary,
                        cursorColor = ZArchiverGreen
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("checksum_compare_input")
                )

                if (hasCompareInput) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isMatch) ZArchiverGreen.copy(alpha = 0.16f) else DangerRed.copy(alpha = 0.16f),
                                RoundedCornerShape(4.dp)
                            )
                            .border(
                                1.dp,
                                if (isMatch) ZArchiverGreen else DangerRed,
                                RoundedCornerShape(4.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("checksum_compare_banner"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isMatch) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = if (isMatch) ZArchiverGreen else DangerRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isMatch) {
                                "Match verified (${matches.joinToString(", ")})"
                            } else {
                                "Mismatch: hash does not match any digest"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = if (isMatch) ZArchiverGreen else DangerRed,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("checksum_close_button")
                ) {
                    Text("Close", color = ZArchiverGreen)
                }
            }
        }
    }
}

@Composable
private fun ChecksumValueRow(
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextSecondary,
                    fontWeight = FontWeight.Bold
                )
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                    color = TextPrimary
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("checksum_value_$label")
            )
        }
        IconButton(
            onClick = onCopy,
            modifier = Modifier.testTag("checksum_copy_$label")
        ) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = "Copy $label",
                tint = ZArchiverGreen,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun BatchRenameDialog(
    selectedNodes: List<FileNode>,
    existingSiblingNames: Set<String>,
    onDismiss: () -> Unit,
    onExecute: (List<BatchRenamePreviewItem>) -> Unit
) {
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var caseSensitive by remember { mutableStateOf(false) }
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var counterMode by remember { mutableStateOf(BatchRenameCounterMode.OFF) }
    var startNumberText by remember { mutableStateOf("1") }
    var caseMode by remember { mutableStateOf(BatchRenameCaseMode.UNCHANGED) }
    var extMode by remember { mutableStateOf(BatchRenameExtMode.KEEP) }
    var customExt by remember { mutableStateOf("") }

    val config = remember(
        findText,
        replaceText,
        useRegex,
        caseSensitive,
        prefix,
        suffix,
        counterMode,
        startNumberText,
        caseMode,
        extMode,
        customExt
    ) {
        BatchRenameConfig(
            findText = findText,
            replaceText = replaceText,
            useRegex = useRegex,
            caseSensitive = caseSensitive,
            prefix = prefix,
            suffix = suffix,
            counterMode = counterMode,
            startNumber = startNumberText.toIntOrNull() ?: 1,
            caseMode = caseMode,
            extMode = extMode,
            customExtension = customExt
        )
    }

    val preview = remember(selectedNodes, existingSiblingNames, config) {
        BatchRenameEngine.buildPreview(selectedNodes, existingSiblingNames, config)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 20.dp)
                .background(SurfaceSheet, RoundedCornerShape(8.dp))
                .border(1.dp, HairlineDivider, RoundedCornerShape(8.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Batch Rename (${selectedNodes.size} items)",
                    style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
                )
                Text(
                    text = "${preview.changedCount} changed",
                    style = MaterialTheme.typography.labelSmall.copy(color = ZArchiverGreen)
                )
            }
            HorizontalDivider(color = HairlineDivider)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 310.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Find & Replace
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = findText,
                        onValueChange = { findText = it },
                        label = { Text("Find") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("batch_find_input")
                    )
                    OutlinedTextField(
                        value = replaceText,
                        onValueChange = { replaceText = it },
                        label = { Text("Replace") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("batch_replace_input")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = useRegex,
                            onCheckedChange = { useRegex = it },
                            colors = CheckboxDefaults.colors(checkedColor = ZArchiverGreen, checkmarkColor = AmoledBlack),
                            modifier = Modifier.testTag("batch_regex_toggle")
                        )
                        Text("Regex", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = caseSensitive,
                            onCheckedChange = { caseSensitive = it },
                            colors = CheckboxDefaults.colors(checkedColor = ZArchiverGreen, checkmarkColor = AmoledBlack)
                        )
                        Text("Match Case", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }

                if (preview.regexError != null) {
                    Text(
                        text = "Regex error: ${preview.regexError}",
                        style = MaterialTheme.typography.labelSmall.copy(color = DangerRed)
                    )
                }

                // Prefix / Suffix
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = prefix,
                        onValueChange = { prefix = it },
                        label = { Text("Prefix") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("batch_prefix_input")
                    )
                    OutlinedTextField(
                        value = suffix,
                        onValueChange = { suffix = it },
                        label = { Text("Suffix") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("batch_suffix_input")
                    )
                }

                // Sequential Counter
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Counter", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BatchRenameCounterMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = counterMode == mode,
                                    onClick = { counterMode = mode },
                                    label = { Text(mode.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ZArchiverGreen,
                                        selectedLabelColor = AmoledBlack
                                    )
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = startNumberText,
                        onValueChange = { v -> startNumberText = v.filter { it.isDigit() }.take(6) },
                        label = { Text("Start") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .width(86.dp)
                            .testTag("batch_start_num_input")
                    )
                }

                // Case & Extension Options
                Text("Case", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BatchRenameCaseMode.entries.forEach { mode ->
                        FilterChip(
                            selected = caseMode == mode,
                            onClick = { caseMode = mode },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ZArchiverGreen,
                                selectedLabelColor = AmoledBlack
                            )
                        )
                    }
                }

                Text("Extension", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BatchRenameExtMode.entries.forEach { mode ->
                        FilterChip(
                            selected = extMode == mode,
                            onClick = { extMode = mode },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ZArchiverGreen,
                                selectedLabelColor = AmoledBlack
                            )
                        )
                    }
                }

                if (extMode == BatchRenameExtMode.REPLACE) {
                    OutlinedTextField(
                        value = customExt,
                        onValueChange = { customExt = it },
                        label = { Text("New Extension (without dot)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            HorizontalDivider(color = HairlineDivider)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE PREVIEW",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                )
                if (preview.hasConflicts) {
                    Text(
                        text = "Name conflicts detected",
                        style = MaterialTheme.typography.labelSmall.copy(color = DangerRed)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 90.dp, max = 180.dp)
                    .background(AmoledBlack)
                    .border(1.dp, HairlineDivider)
                    .testTag("batch_rename_preview_list")
            ) {
                items(preview.items, key = { it.node.path }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = item.oldName,
                            style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val newColor = when {
                            item.hasConflict -> DangerRed
                            item.changed -> ZArchiverGreen
                            else -> TextMuted
                        }
                        Text(
                            text = "-> ${item.newName}" + if (item.hasConflict) " (conflict)" else "",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = newColor,
                                fontWeight = if (item.changed) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = HairlineDivider)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onDismiss) {
                    Text("Cancel", color = TextSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onExecute(preview.items) },
                    enabled = preview.regexError == null && !preview.hasConflicts && preview.changedCount > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = ZArchiverGreen, contentColor = AmoledBlack),
                    modifier = Modifier.testTag("batch_rename_apply_button")
                ) {
                    Text("Rename (${preview.changedCount})")
                }
            }
        }
    }
}
