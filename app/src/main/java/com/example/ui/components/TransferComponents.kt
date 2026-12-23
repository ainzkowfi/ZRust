package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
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
import com.example.update.AppUpdateStatus
import com.example.update.ChangelogCommit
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
fun FloatingUpdatePill(
    release: AppReleaseInfo,
    updateStatus: AppUpdateStatus,
    onWhatsNew: () -> Unit,
    onAction: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDownloading = updateStatus is AppUpdateStatus.Downloading &&
        updateStatus.release.tagName == release.tagName
    val isDownloaded = updateStatus is AppUpdateStatus.Downloaded &&
        updateStatus.release.tagName == release.tagName

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceSheet)
            .border(1.dp, ZArchiverGreen.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            .testTag("floating_update_pill"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.SystemUpdate,
                contentDescription = null,
                tint = ZArchiverGreen,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onWhatsNew)
                    .padding(vertical = 2.dp)
                    .testTag("floating_update_whats_new")
            ) {
                Text(
                    text = when {
                        isDownloading -> "Downloading ${release.tagName}"
                        isDownloaded -> "Ready to install ${release.tagName}"
                        else -> "Update ${release.tagName} available"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        isDownloading -> {
                            val dl = updateStatus as AppUpdateStatus.Downloading
                            String.format(
                                Locale.US,
                                "%s • %.1f MB/s",
                                Formatters.formatBytes(dl.bytesDownloaded),
                                dl.speedMBps
                            )
                        }
                        isDownloaded -> "Tap Install or What's new"
                        else -> "What's new • ${
                            if (release.apkSizeBytes > 0L) Formatters.formatBytes(release.apkSizeBytes) else "APK"
                        }"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (isDownloading) TextSecondary else ZArchiverGreen,
                        fontSize = 11.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isDownloading) {
                IconButton(
                    onClick = onCancelDownload,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("floating_update_cancel_download")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Cancel update download",
                        tint = DangerRed
                    )
                }
            } else {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("floating_update_action_button")
                ) {
                    Text(
                        text = if (isDownloaded) "Install" else "Update",
                        color = ZArchiverGreen,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("floating_update_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss update reminder",
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        if (isDownloading) {
            val dl = updateStatus as AppUpdateStatus.Downloading
            if (dl.totalBytes > 0L) {
                LinearProgressIndicator(
                    progress = { dl.fraction },
                    color = ZArchiverGreen,
                    trackColor = CharcoalTopBar,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp, bottom = 2.dp)
                        .height(3.dp)
                )
            } else {
                LinearProgressIndicator(
                    color = ZArchiverGreen,
                    trackColor = CharcoalTopBar,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp, bottom = 2.dp)
                        .height(3.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateChangelogSheet(
    currentVersion: String,
    release: AppReleaseInfo,
    updateStatus: AppUpdateStatus,
    commits: List<ChangelogCommit>,
    compareUrl: String?,
    sourceLabel: String,
    isLoadingCommits: Boolean,
    commitsError: String?,
    onRetryCommits: () -> Unit,
    onDownloadOrInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onLater: () -> Unit,
    onSkipVersion: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDownloading = updateStatus is AppUpdateStatus.Downloading &&
        updateStatus.release.tagName == release.tagName
    val isDownloaded = updateStatus is AppUpdateStatus.Downloaded &&
        updateStatus.release.tagName == release.tagName
    val githubUrl = compareUrl?.takeIf { it.startsWith("https://") }
        ?: release.htmlUrl.takeIf { it.startsWith("https://") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceSheet,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SystemUpdate,
                            contentDescription = null,
                            tint = ZArchiverGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "What's New in ${release.tagName}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Installed: v$currentVersion • ${
                            if (release.apkSizeBytes > 0L) Formatters.formatBytes(release.apkSizeBytes) else "APK"
                        }${if (release.isPreRelease) " • Pre-release" else ""}",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("changelog_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close changelog",
                        tint = TextSecondary
                    )
                }
            }

            HorizontalDivider(color = HairlineDivider)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 340.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isLoadingCommits) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = ZArchiverGreen,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Loading commit history...",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                }

                if (commits.isNotEmpty()) {
                    if (sourceLabel.isNotBlank()) {
                        Text(
                            text = sourceLabel.uppercase(Locale.US),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = ZArchiverGreen,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AmoledBlack)
                            .border(1.dp, HairlineDivider, RoundedCornerShape(8.dp))
                            .padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        commits.forEachIndexed { idx, commit ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(ZArchiverGreen)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = commit.title,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (commit.shortSha.isNotEmpty()) {
                                            Text(
                                                text = commit.shortSha,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = TextCodeBlue,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp
                                                ),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(SurfaceElevated)
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                        if (commit.relativeDate.isNotEmpty()) {
                                            Text(
                                                text = commit.relativeDate,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = TextMuted,
                                                    fontSize = 10.sp
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            if (idx < commits.lastIndex) {
                                HorizontalDivider(
                                    color = HairlineDivider.copy(alpha = 0.5f),
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                )
                            }
                        }
                    }
                } else if (!isLoadingCommits && commitsError != null && release.body.isBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(CharcoalTopBar)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = commitsError,
                            style = MaterialTheme.typography.bodySmall.copy(color = WarningAmber),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRetryCommits) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = TextCodeBlue)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Retry", color = TextCodeBlue)
                        }
                    }
                }

                if (release.body.isNotBlank()) {
                    Text(
                        text = "RELEASE NOTES",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AmoledBlack)
                            .border(1.dp, HairlineDivider, RoundedCornerShape(8.dp))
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

            if (isDownloading) {
                val dl = updateStatus as AppUpdateStatus.Downloading
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Downloading ${dl.release.apkName}...",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary)
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f MB/s", dl.speedMBps),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = ZArchiverGreen,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    LinearProgressIndicator(
                        progress = { dl.fraction },
                        color = ZArchiverGreen,
                        trackColor = CharcoalTopBar,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    )
                    TextButton(
                        onClick = onCancelDownload,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Cancel Download", color = DangerRed)
                    }
                }
            } else {
                Button(
                    onClick = onDownloadOrInstall,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZArchiverGreen,
                        contentColor = AmoledBlack
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("changelog_download_button")
                ) {
                    Icon(
                        imageVector = if (isDownloaded) Icons.Filled.InstallMobile else Icons.Filled.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isDownloaded) "Install Update" else "Update / Download APK",
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onLater,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("changelog_later_button")
                    ) {
                        Text("Later", color = TextSecondary)
                    }
                    TextButton(
                        onClick = onSkipVersion,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("changelog_skip_button")
                    ) {
                        Text("Skip this version", color = TextMuted)
                    }
                }
                if (githubUrl != null) {
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(githubUrl))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("changelog_github_link")
                    ) {
                        Text("View on GitHub", color = TextCodeBlue, fontSize = 11.sp)
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "View on GitHub",
                            tint = TextCodeBlue,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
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
