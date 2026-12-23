package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ConflictAction
import com.example.model.FileConflictPrompt
import com.example.model.OperationProgress
import com.example.ui.theme.AmberFolder
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalTopBar
import com.example.ui.theme.DangerRed
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TextCodeBlue
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.ZArchiverGreen
import com.example.update.AppReleaseInfo
import java.util.Locale

@Composable
fun CollapsibleProgressPill(
    progress: OperationProgress,
    onExpand: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceSheet)
            .border(1.dp, ZArchiverGreen.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .clickable(onClick = onExpand)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            .testTag("collapsible_progress_pill"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = progress.title,
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = String.format(Locale.US, "%.1f MB/s", progress.speedMBps),
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = ZArchiverGreen,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
            LinearProgressIndicator(
                progress = { progress.fraction },
                color = ZArchiverGreen,
                trackColor = CharcoalTopBar,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
            Text(
                text = "${Formatters.formatBytes(progress.bytesProcessed)} / ${Formatters.formatBytes(progress.bytesTotal)} • ETA ${Formatters.formatEta(progress.etaSeconds)}",
                style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary, fontSize = 10.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onExpand,
            modifier = Modifier.testTag("expand_progress_button")
        ) {
            Icon(
                imageVector = Icons.Filled.ExpandLess,
                contentDescription = "Expand progress details",
                tint = ZArchiverGreen
            )
        }
        IconButton(
            onClick = onCancel,
            modifier = Modifier.testTag("pill_cancel_operation_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Cancel operation",
                tint = DangerRed
            )
        }
    }
}

@Composable
fun ConflictResolverDialog(
    prompt: FileConflictPrompt,
    onResolve: (action: ConflictAction, applyToAll: Boolean) -> Unit,
    onCancel: () -> Unit
) {
    var applyToAll by remember { mutableStateOf(false) }
    val sizesMatch = prompt.sourceSize == prompt.destSize
    val crcMatch = prompt.sourceCrcHex != null && prompt.destCrcHex != null &&
        prompt.sourceCrcHex.equals(prompt.destCrcHex, ignoreCase = true)

    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = SurfaceSheet,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = WarningAmber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "File Already Exists",
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = prompt.fileName,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = ZArchiverGreen,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(CharcoalTopBar)
                        .border(1.dp, HairlineDivider, RoundedCornerShape(6.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Source: ${Formatters.formatBytes(prompt.sourceSize)} • ${Formatters.formatTimestamp(prompt.sourceModMs)}",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary)
                    )
                    Text(
                        text = "Target: ${Formatters.formatBytes(prompt.destSize)} • ${Formatters.formatTimestamp(prompt.destModMs)}",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                    if (prompt.sourceCrcHex != null && prompt.destCrcHex != null) {
                        Text(
                            text = if (crcMatch) "CRC32 identical (${prompt.sourceCrcHex})" else "CRC32 differs (${prompt.sourceCrcHex} vs ${prompt.destCrcHex})",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (crcMatch) ZArchiverGreen else WarningAmber,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                    } else if (sizesMatch) {
                        Text(
                            text = "Sizes match",
                            style = MaterialTheme.typography.labelSmall.copy(color = AmberFolder)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { applyToAll = !applyToAll },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = applyToAll,
                        onCheckedChange = { applyToAll = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = ZArchiverGreen,
                            checkmarkColor = AmoledBlack
                        )
                    )
                    Text(
                        text = "Apply to all remaining conflicts",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { onResolve(ConflictAction.OVERWRITE, applyToAll) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ZArchiverGreen,
                            contentColor = AmoledBlack
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("conflict_overwrite")
                    ) {
                        Text("Overwrite", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { onResolve(ConflictAction.OVERWRITE_OLDER, applyToAll) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("conflict_overwrite_older")
                    ) {
                        Text("Overwrite if Older", color = TextCodeBlue)
                    }
                    OutlinedButton(
                        onClick = { onResolve(ConflictAction.AUTO_RENAME, applyToAll) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("conflict_auto_rename")
                    ) {
                        Text("Auto-Rename", color = AmberFolder)
                    }
                    OutlinedButton(
                        onClick = { onResolve(ConflictAction.SKIP_IDENTICAL, applyToAll) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("conflict_skip")
                    ) {
                        Text("Skip Identical / Keep Target", color = TextPrimary)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("conflict_cancel")
            ) {
                Text("Cancel Transfer", color = DangerRed)
            }
        }
    )
}

@Composable
fun UpdateAvailableDialog(
    currentVersion: String,
    release: AppReleaseInfo,
    onDownload: () -> Unit,
    onLater: () -> Unit,
    onSkipVersion: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onLater,
        containerColor = SurfaceSheet,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    tint = ZArchiverGreen,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Update Available (${release.tagName})",
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Installed: v$currentVersion • New: ${release.tagName} (${
                        if (release.apkSizeBytes > 0L) Formatters.formatBytes(release.apkSizeBytes) else "APK"
                    })",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )
                if (release.body.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(AmoledBlack)
                            .border(1.dp, HairlineDivider, RoundedCornerShape(6.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        Text(
                            text = release.body,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownload,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ZArchiverGreen,
                    contentColor = AmoledBlack
                ),
                modifier = Modifier.testTag("update_dialog_download")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Download APK", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = onSkipVersion,
                    modifier = Modifier.testTag("update_dialog_skip")
                ) {
                    Text("Skip Version", color = TextMuted)
                }
                TextButton(
                    onClick = onLater,
                    modifier = Modifier.testTag("update_dialog_later")
                ) {
                    Text("Later", color = TextSecondary)
                }
            }
        }
    )
}

@Composable
fun FtpDisconnectConfirmDialog(
    serverLabel: String,
    onConfirmDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSheet,
        title = { Text("Disconnect FTP?", color = TextPrimary) },
        text = {
            Text(
                text = "Close the live FTP session to \"$serverLabel\"?",
                color = TextSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDisconnect,
                colors = ButtonDefaults.buttonColors(
                    containerColor = DangerRed,
                    contentColor = AmoledBlack
                ),
                modifier = Modifier.testTag("confirm_ftp_disconnect")
            ) {
                Text("Disconnect")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Stay Connected", color = ZArchiverGreen)
            }
        }
    )
}
