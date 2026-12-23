package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.ZRustPreferences
import com.example.model.CompressionLevel
import com.example.model.CreateArchiveFormat
import com.example.model.EngineDiagnostics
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
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateStatus
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    preferences: ZRustPreferences,
    diagnostics: EngineDiagnostics,
    updateStatus: AppUpdateStatus,
    hasInstallUnknownApps: Boolean,
    onDismiss: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallDownloadedUpdate: () -> Unit,
    onToggleAutoCheckUpdates: () -> Unit,
    onToggleIncludePreReleases: () -> Unit,
    onUpdateRepoChanged: (String) -> Unit,
    onToggleFuseBypass: () -> Unit,
    onToggleFloatingUpButton: () -> Unit = {},
    onDefaultArchiveSettingsChanged: (CreateArchiveFormat, CompressionLevel) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onGrantInstallPermission: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showEditRepoDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceSheet,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag("settings_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = null,
                        tint = ZArchiverGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close Settings",
                        tint = TextSecondary
                    )
                }
            }

            HorizontalDivider(color = HairlineDivider)

            // Section 1: Version Awareness & In-App Updates
            Text(
                text = "VERSION & APP UPDATES",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = ZArchiverGreen,
                    fontWeight = FontWeight.Bold
                )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(CharcoalTopBar)
                    .border(1.dp, HairlineDivider, RoundedCornerShape(8.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ZRust v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier.testTag("settings_installed_version")
                        )
                        Text(
                            text = if (diagnostics.nativeRustLoaded) {
                                "Core: Native Rust NDK"
                            } else {
                                "Core: JVM Fallback"
                            } + " • Checked: ${Formatters.formatTimestamp(preferences.lastUpdateCheckMs)}",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        tint = if (updateStatus is AppUpdateStatus.UpdateAvailable ||
                            updateStatus is AppUpdateStatus.Downloaded
                        ) ZArchiverGreen else TextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }

                HorizontalDivider(color = HairlineDivider)

                when (updateStatus) {
                    AppUpdateStatus.Idle -> {
                        Text(
                            text = "Check ${preferences.updateRepo} for new APK releases and install directly in-app.",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                        Button(
                            onClick = onCheckUpdates,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ZArchiverGreen,
                                contentColor = AmoledBlack
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("check_updates_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Check for Updates", fontWeight = FontWeight.Bold)
                        }
                    }

                    AppUpdateStatus.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                color = ZArchiverGreen,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Checking ${preferences.updateRepo}...",
                                style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary)
                            )
                        }
                    }

                    is AppUpdateStatus.UpToDate -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = ZArchiverGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "You're up to date (${updateStatus.latestVersion})",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = ZArchiverGreen,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onCheckUpdates,
                                modifier = Modifier.testTag("recheck_updates_button")
                            ) {
                                Text("Check Again", color = TextCodeBlue)
                            }
                        }
                        if (updateStatus.releaseNotes.isNotBlank()) {
                            ReleaseNotesBox(updateStatus.releaseNotes)
                        }
                    }

                    is AppUpdateStatus.UpdateAvailable -> {
                        val rel = updateStatus.release
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "New Version Available: ${rel.tagName}",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        color = ZArchiverGreen,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    modifier = Modifier.testTag("update_available_title")
                                )
                                if (rel.isPreRelease) {
                                    Text(
                                        text = "PRE-RELEASE",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = AmberFolder,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                            }
                            Text(
                                text = "${rel.apkName} • ${
                                    if (rel.apkSizeBytes > 0L) Formatters.formatBytes(rel.apkSizeBytes) else "Size unknown"
                                }",
                                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                            )
                            if (rel.body.isNotBlank()) {
                                ReleaseNotesBox(rel.body)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onDownloadUpdate,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ZArchiverGreen,
                                        contentColor = AmoledBlack
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("download_update_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Download APK", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                if (rel.htmlUrl.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(rel.htmlUrl))
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = "View release notes online",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is AppUpdateStatus.Downloading -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Downloading ${updateStatus.release.apkName}",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f MB/s", updateStatus.speedMBps),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = ZArchiverGreen,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                            if (updateStatus.totalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { updateStatus.fraction },
                                    color = ZArchiverGreen,
                                    trackColor = SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = ZArchiverGreen,
                                    trackColor = SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val totalLabel = if (updateStatus.totalBytes > 0L) {
                                    Formatters.formatBytes(updateStatus.totalBytes)
                                } else "--"
                                Text(
                                    text = "${Formatters.formatBytes(updateStatus.bytesDownloaded)} / $totalLabel",
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                                )
                                TextButton(
                                    onClick = onCancelDownload,
                                    modifier = Modifier.testTag("cancel_update_download_button")
                                ) {
                                    Text("Cancel", color = DangerRed)
                                }
                            }
                        }
                    }

                    is AppUpdateStatus.Downloaded -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = ZArchiverGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Update ${updateStatus.release.tagName} ready to install",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = ZArchiverGreen,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                            Text(
                                text = "SHA-256: ${updateStatus.verifiedSha256.take(16)}...",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = TextMuted,
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onInstallDownloadedUpdate,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ZArchiverGreen,
                                        contentColor = AmoledBlack
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("install_update_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.InstallMobile,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Install Update", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(onClick = onCheckUpdates) {
                                    Text("Re-check", maxLines = 1)
                                }
                            }
                        }
                    }

                    is AppUpdateStatus.Error -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = WarningAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = updateStatus.message,
                                    style = MaterialTheme.typography.bodySmall.copy(color = WarningAmber),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onCheckUpdates,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ZArchiverGreen,
                                        contentColor = AmoledBlack
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Retry Check", fontWeight = FontWeight.Bold)
                                }
                                if (updateStatus.previousRelease != null) {
                                    OutlinedButton(
                                        onClick = onDownloadUpdate,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Retry Download", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Update Settings Toggles
            SettingsSwitchRow(
                title = "Auto-check updates on launch",
                subtitle = "Silently verify newer GitHub releases when ZRust opens",
                checked = preferences.autoCheckUpdates,
                onCheckedChange = { onToggleAutoCheckUpdates() },
                tag = "switch_auto_check_updates"
            )
            SettingsSwitchRow(
                title = "Include pre-releases & debug APKs",
                subtitle = "Check alpha, beta, and v*-debug CI release builds",
                checked = preferences.includePreReleases,
                onCheckedChange = { onToggleIncludePreReleases() },
                tag = "switch_include_prereleases"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showEditRepoDialog = true }
                    .padding(vertical = 4.dp)
                    .testTag("edit_update_repo_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Update Repository (GitHub)", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = preferences.updateRepo,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = TextCodeBlue,
                            fontFamily = FontFamily.Monospace
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { showEditRepoDialog = true },
                    modifier = Modifier.testTag("edit_update_repo_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit GitHub repository",
                        tint = ZArchiverGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            HorizontalDivider(color = HairlineDivider)

            // Section 2: Engine & Privileges
            Text(
                text = "ENGINE & PRIVILEGES",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextMuted,
                    fontWeight = FontWeight.Bold
                )
            )
            SettingsSwitchRow(
                title = "FUSE Bypass (/data/media/0)",
                subtitle = "Accelerate /storage/emulated/0 when Shizuku is active",
                checked = preferences.fuseBypassEnabled,
                onCheckedChange = { onToggleFuseBypass() },
                tag = "settings_fuse_bypass_switch"
            )
            SettingsSwitchRow(
                title = "Floating Up button",
                subtitle = "Show floating ↑ mini-FAB above + when inside a subfolder",
                checked = preferences.showFloatingUpButton,
                onCheckedChange = { onToggleFloatingUpButton() },
                tag = "settings_floating_up_switch"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenDiagnostics)
                    .padding(vertical = 6.dp)
                    .testTag("settings_open_diagnostics"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Engine & Shizuku Diagnostics", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = diagnostics.shizukuStatus.label,
                        style = MaterialTheme.typography.bodySmall.copy(color = ZArchiverGreen)
                    )
                }
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = "Open Diagnostics",
                    tint = ZArchiverGreen,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (!hasInstallUnknownApps) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceElevated)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Install Unknown Apps",
                            style = MaterialTheme.typography.bodyMedium.copy(color = WarningAmber)
                        )
                        Text(
                            text = "Required for one-tap in-app APK updates without Shizuku",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                    TextButton(onClick = onGrantInstallPermission) {
                        Text("Allow", color = ZArchiverGreen, fontWeight = FontWeight.Bold)
                    }
                }
            }

            HorizontalDivider(color = HairlineDivider)

            // Section 3: Archive Creation Defaults
            Text(
                text = "ARCHIVE DEFAULTS",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextMuted,
                    fontWeight = FontWeight.Bold
                )
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CreateArchiveFormat.entries.forEach { fmt ->
                    FilterChip(
                        selected = preferences.defaultFormat == fmt,
                        onClick = { onDefaultArchiveSettingsChanged(fmt, preferences.defaultCompression) },
                        label = { Text(fmt.extension.uppercase()) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ZArchiverGreen,
                            selectedLabelColor = AmoledBlack
                        )
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CompressionLevel.entries.forEach { lvl ->
                    FilterChip(
                        selected = preferences.defaultCompression == lvl,
                        onClick = { onDefaultArchiveSettingsChanged(preferences.defaultFormat, lvl) },
                        label = { Text(lvl.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberFolder,
                            selectedLabelColor = AmoledBlack
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showEditRepoDialog) {
        var repoInput by remember(preferences.updateRepo) { mutableStateOf(preferences.updateRepo) }
        var errorMsg by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showEditRepoDialog = false },
            containerColor = SurfaceSheet,
            title = { Text("GitHub Update Repository", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter owner/repository hosting ZRust GitHub Releases APKs.",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = {
                            repoInput = it
                            errorMsg = null
                        },
                        label = { Text("owner/repo") },
                        singleLine = true,
                        isError = errorMsg != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_repo_input")
                    )
                    errorMsg?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall.copy(color = DangerRed))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val normalized = AppUpdateManager.normalizeRepoSlug(repoInput)
                        if (normalized == null) {
                            errorMsg = "Format must be owner/repo (e.g. ainzkowfi/ZRust)"
                        } else {
                            onUpdateRepoChanged(normalized)
                            showEditRepoDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZArchiverGreen,
                        contentColor = AmoledBlack
                    ),
                    modifier = Modifier.testTag("save_update_repo_button")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            onUpdateRepoChanged(AppUpdateManager.DEFAULT_UPDATE_REPO)
                            showEditRepoDialog = false
                        }
                    ) {
                        Text("Reset", color = AmberFolder)
                    }
                    TextButton(onClick = { showEditRepoDialog = false }) {
                        Text("Cancel", color = TextSecondary)
                    }
                }
            }
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCheckedChange)
            .padding(vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary))
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary))
        }
        Switch(
            checked = checked,
            onCheckedChange = { onCheckedChange() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = AmoledBlack,
                checkedTrackColor = ZArchiverGreen
            )
        )
    }
}

@Composable
private fun ReleaseNotesBox(notes: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 120.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(AmoledBlack)
            .border(1.dp, HairlineDivider, RoundedCornerShape(6.dp))
            .verticalScroll(rememberScrollState())
            .padding(10.dp)
    ) {
        Text(
            text = notes,
            style = MaterialTheme.typography.bodySmall.copy(
                color = TextSecondary,
                fontSize = 11.sp
            )
        )
    }
}
