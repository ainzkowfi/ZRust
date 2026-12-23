package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.ZRustPreferences
import com.example.model.ArchiveInfo
import com.example.model.CompressionLevel
import com.example.model.CreateArchiveFormat
import com.example.model.EngineDiagnostics
import com.example.model.FileNode
import com.example.model.FtpProfile
import com.example.model.OperationProgress
import com.example.model.ShizukuStatus
import com.example.ui.theme.AmberFolder
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.AndroidInstallerGreen
import com.example.ui.theme.CharcoalTopBar
import com.example.ui.theme.DangerRed
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TextCodeBlue
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.ZArchiverGreen
import com.example.viewmodel.QuickLocation
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstallerActionSheet(
    installerNode: FileNode,
    onDismiss: () -> Unit,
    onInstall: () -> Unit,
    onViewArchive: () -> Unit,
    onExtractHere: () -> Unit,
    onOpenWith: () -> Unit,
    onInfo: () -> Unit,
    onChecksum: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceSheet,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    text = installerNode.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${installerNode.archiveExtension.label} Package • ${Formatters.formatBytes(installerNode.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall.copy(color = AndroidInstallerGreen)
                )
            }
            HorizontalDivider(color = HairlineDivider)
            SheetActionRow(Icons.Filled.InstallMobile, "Install", AndroidInstallerGreen, "action_install", onInstall)
            SheetActionRow(Icons.Filled.Visibility, "View", ZArchiverGreen, "action_view_pkg", onViewArchive)
            SheetActionRow(Icons.Filled.Unarchive, "Extract here", AmberFolder, "action_extract_pkg", onExtractHere)
            SheetActionRow(Icons.AutoMirrored.Filled.OpenInNew, "Open", TextCodeBlue, "action_open_pkg", onOpenWith)
            SheetActionRow(Icons.Filled.Fingerprint, "Checksum", ZArchiverGreen, "action_checksum_pkg", onChecksum)
            SheetActionRow(Icons.Filled.Info, "Archive Information", TextSecondary, "action_info_pkg", onInfo)
            SheetActionRow(Icons.Filled.Info, "Properties", TextSecondary, "action_properties_pkg", onProperties)
            HorizontalDivider(color = HairlineDivider)
            SheetActionRow(Icons.Filled.Delete, "Delete", DangerRed, "action_delete_pkg", onDelete)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveActionSheet(
    archive: FileNode,
    onDismiss: () -> Unit,
    onView: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractToFolder: () -> Unit,
    onExtractPickDir: () -> Unit,
    onTest: () -> Unit,
    onInfo: () -> Unit,
    onChecksum: () -> Unit,
    onProperties: () -> Unit,
    onOpenWith: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val baseName = archive.name.substringBeforeLast('.')
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceSheet,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    text = archive.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${archive.archiveExtension.label} • ${Formatters.formatBytes(archive.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )
            }
            HorizontalDivider(color = HairlineDivider)
            SheetActionRow(Icons.Filled.Visibility, "View", ZArchiverGreen, "action_view", onView)
            SheetActionRow(Icons.Filled.Unarchive, "Extract here", ZArchiverGreen, "action_extract_here", onExtractHere)
            SheetActionRow(Icons.Filled.CreateNewFolder, "Extract to $baseName/", AmberFolder, "action_extract_sub", onExtractToFolder)
            SheetActionRow(Icons.Filled.FolderOpen, "Extract...", TextPrimary, "action_extract_pick", onExtractPickDir)
            SheetActionRow(Icons.Filled.Verified, "Test", ZArchiverGreen, "action_test", onTest)
            SheetActionRow(Icons.AutoMirrored.Filled.OpenInNew, "Open", TextCodeBlue, "action_open_archive", onOpenWith)
            SheetActionRow(Icons.Filled.Fingerprint, "Checksum", ZArchiverGreen, "action_checksum_archive", onChecksum)
            SheetActionRow(Icons.Filled.Info, "Archive Information", TextSecondary, "action_info", onInfo)
            SheetActionRow(Icons.Filled.Info, "Properties", TextSecondary, "action_properties_archive", onProperties)
            HorizontalDivider(color = HairlineDivider)
            SheetActionRow(Icons.Filled.Delete, "Delete", DangerRed, "action_delete", onDelete)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionSheet(
    node: FileNode,
    inArchiveView: Boolean,
    inFtpView: Boolean = false,
    onDismiss: () -> Unit,
    onOpenWith: () -> Unit,
    onOpenAsText: () -> Unit,
    onSelect: () -> Unit,
    onExtractSingle: () -> Unit,
    onDownloadFtp: () -> Unit = {},
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onCompress: () -> Unit,
    onChecksum: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceSheet,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${Formatters.formatBytes(node.sizeBytes)} • ${Formatters.formatPermissions(node.permissionsMask, node.isDirectory)} • ${Formatters.formatTimestamp(node.lastModifiedMs)}",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )
            }
            HorizontalDivider(color = HairlineDivider)
            if (inArchiveView) {
                SheetActionRow(Icons.Filled.Unarchive, "Extract this item here", ZArchiverGreen, "action_extract_entry", onExtractSingle)
            } else if (inFtpView) {
                SheetActionRow(Icons.Filled.Download, "Download to Local Folder", ZArchiverGreen, "action_ftp_download", onDownloadFtp)
                SheetActionRow(Icons.Filled.Description, "Open / Edit as Text", TextCodeBlue, "action_open_text", onOpenAsText)
                SheetActionRow(Icons.Filled.CheckBox, "Select", ZArchiverGreen, "action_select_file", onSelect)
                SheetActionRow(Icons.Filled.ContentCopy, "Copy to Clipboard", TextPrimary, "action_copy", onCopy)
                SheetActionRow(Icons.Filled.DriveFileRenameOutline, "Rename", TextPrimary, "action_rename", onRename)
                SheetActionRow(Icons.Filled.Info, "Properties", TextSecondary, "action_properties", onProperties)
                HorizontalDivider(color = HairlineDivider)
                SheetActionRow(Icons.Filled.Delete, "Delete", DangerRed, "action_delete_single", onDelete)
            } else {
                SheetActionRow(Icons.AutoMirrored.Filled.OpenInNew, "Open", ZArchiverGreen, "action_open", onOpenWith)
                SheetActionRow(Icons.Filled.Description, "Open as Text", TextCodeBlue, "action_open_text", onOpenAsText)
                SheetActionRow(Icons.Filled.CheckBox, "Select", ZArchiverGreen, "action_select_file", onSelect)
                SheetActionRow(Icons.Filled.DriveFileRenameOutline, "Rename", TextPrimary, "action_rename", onRename)
                SheetActionRow(Icons.Filled.ContentCopy, "Copy", TextPrimary, "action_copy", onCopy)
                SheetActionRow(Icons.Filled.ContentCut, "Cut", TextPrimary, "action_cut", onCut)
                SheetActionRow(Icons.Filled.Archive, "Compress", AmberFolder, "action_compress_single", onCompress)
                SheetActionRow(Icons.Filled.Fingerprint, "Checksum", ZArchiverGreen, "action_checksum", onChecksum)
                SheetActionRow(Icons.Filled.Info, "Properties", TextSecondary, "action_properties", onProperties)
                HorizontalDivider(color = HairlineDivider)
                SheetActionRow(Icons.Filled.Delete, "Delete", DangerRed, "action_delete_single", onDelete)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderActionSheet(
    folder: FileNode,
    isBookmarked: Boolean,
    inFtpView: Boolean = false,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onCompress: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceSheet,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (inFtpView) "Remote Folder • ${folder.path}" else "${folder.childCount} items • ${folder.path}",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            HorizontalDivider(color = HairlineDivider)
            if (!inFtpView) {
                SheetActionRow(
                    icon = if (isBookmarked) Icons.Filled.BookmarkRemove else Icons.Filled.BookmarkAdd,
                    label = if (isBookmarked) "Remove Bookmark" else "Add as Bookmark",
                    tint = if (isBookmarked) WarningAmber else ZArchiverGreen,
                    tag = "action_folder_bookmark",
                    onClick = onToggleBookmark
                )
            }
            SheetActionRow(Icons.Filled.Folder, "Open", AmberFolder, "action_folder_open", onOpen)
            SheetActionRow(Icons.Filled.CheckBox, "Select", ZArchiverGreen, "action_folder_select", onSelect)
            SheetActionRow(Icons.Filled.DriveFileRenameOutline, "Rename", TextPrimary, "action_folder_rename", onRename)
            if (!inFtpView) {
                SheetActionRow(Icons.Filled.ContentCopy, "Copy", TextPrimary, "action_folder_copy", onCopy)
                SheetActionRow(Icons.Filled.ContentCut, "Cut", TextPrimary, "action_folder_cut", onCut)
                SheetActionRow(Icons.Filled.Archive, "Compress", AmberFolder, "action_folder_compress", onCompress)
            }
            SheetActionRow(Icons.Filled.Info, "Properties", TextSecondary, "action_folder_properties", onProperties)
            HorizontalDivider(color = HairlineDivider)
            SheetActionRow(Icons.Filled.Delete, "Delete", DangerRed, "action_folder_delete", onDelete)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun QuickJumpDrawerSheet(
    locations: List<QuickLocation>,
    pinnedFolders: List<String>,
    ftpProfiles: List<FtpProfile>,
    activeFtpProfileId: String?,
    currentPath: String,
    shizukuStatus: ShizukuStatus,
    onDismiss: () -> Unit,
    onSelectLocation: (String) -> Unit,
    onRemovePinned: (String) -> Unit,
    onConnectFtp: (FtpProfile) -> Unit,
    onAddFtp: () -> Unit,
    onEditFtp: (FtpProfile) -> Unit,
    onDuplicateFtp: (FtpProfile) -> Unit = {},
    onTestFtp: (FtpProfile) -> Unit = {},
    onDeleteFtp: (FtpProfile) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxVisibleBookmarks = 4

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceSheet,
        contentColor = TextPrimary
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val maxModalHeight = (maxHeight * 0.72f).coerceAtLeast(320.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxModalHeight)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp)
            ) {
                Text(
                    text = "Shortcuts",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag("shortcuts_drawer_title")
                )

                if (pinnedFolders.isNotEmpty()) {
                    HorizontalDivider(color = HairlineDivider)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PINNED SHORTCUTS",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                        )
                        if (pinnedFolders.size > maxVisibleBookmarks) {
                            Text(
                                text = "${pinnedFolders.size} • Scroll",
                                style = MaterialTheme.typography.labelSmall.copy(color = ZArchiverGreen)
                            )
                        }
                    }
                    if (pinnedFolders.size > maxVisibleBookmarks) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(212.dp)
                                .testTag("pinned_shortcuts_scroll_list")
                        ) {
                            items(
                                items = pinnedFolders,
                                key = { it }
                            ) { pinnedPath ->
                                PinnedShortcutRow(
                                    pinnedPath = pinnedPath,
                                    isCurrent = currentPath == pinnedPath,
                                    onSelect = { onSelectLocation(pinnedPath) },
                                    onRemove = { onRemovePinned(pinnedPath) }
                                )
                            }
                        }
                    } else {
                        pinnedFolders.forEach { pinnedPath ->
                            PinnedShortcutRow(
                                pinnedPath = pinnedPath,
                                isCurrent = currentPath == pinnedPath,
                                onSelect = { onSelectLocation(pinnedPath) },
                                onRemove = { onRemovePinned(pinnedPath) }
                            )
                        }
                    }
                }

            HorizontalDivider(color = HairlineDivider)
            Text(
                text = "STORAGE LOCATIONS",
                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            locations.forEach { loc ->
                val isCurrent = currentPath == loc.path
                val icon = when {
                    loc.path.endsWith("Download") -> Icons.Filled.Download
                    loc.path.contains("Android/") -> Icons.Filled.Security
                    else -> Icons.Filled.Storage
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(if (isCurrent) ZArchiverGreen.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { onSelectLocation(loc.path) }
                        .padding(horizontal = 20.dp)
                        .testTag("quick_jump_${loc.label}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = loc.label,
                        tint = if (isCurrent) ZArchiverGreen else AmberFolder,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = loc.label,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isCurrent) ZArchiverGreen else TextPrimary
                            )
                        )
                        Text(
                            text = loc.subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = HairlineDivider)
            }
            HorizontalDivider(color = HairlineDivider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "FTP CONNECTIONS",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                )
                TextButton(
                    onClick = onAddFtp,
                    modifier = Modifier.testTag("quick_jump_add_ftp")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        tint = ZArchiverGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add FTP Server", color = ZArchiverGreen, style = MaterialTheme.typography.labelMedium)
                }
            }

            if (ftpProfiles.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable(onClick = onAddFtp)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudQueue,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = "Tap to add a RouterOS / FTP server",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                    )
                }
                HorizontalDivider(color = HairlineDivider)
            } else {
                ftpProfiles.forEach { profile ->
                    val isActiveFtp = activeFtpProfileId == profile.id
                    var showFtpMenu by remember(profile.id) { mutableStateOf(false) }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .background(if (isActiveFtp) ZArchiverGreen.copy(alpha = 0.14f) else Color.Transparent)
                                .combinedClickable(
                                    onClick = { onConnectFtp(profile) },
                                    onLongClick = { showFtpMenu = true }
                                )
                                .padding(start = 20.dp, end = 4.dp)
                                .testTag("ftp_profile_${profile.label}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Router,
                                contentDescription = profile.label,
                                tint = if (isActiveFtp) ZArchiverGreen else TextCodeBlue,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.label,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        color = if (isActiveFtp) ZArchiverGreen else TextPrimary,
                                        fontWeight = if (isActiveFtp) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${profile.username.ifBlank { "anonymous" }}@${profile.host}:${profile.port}${profile.initialPath}" +
                                        (if (profile.passiveMode) " • PASV" else " • PORT") +
                                        (if (profile.useFtps) " • FTPS" else ""),
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onEditFtp(profile) },
                                modifier = Modifier.testTag("edit_ftp_${profile.label}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Edit FTP server",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDeleteFtp(profile) },
                                modifier = Modifier.testTag("delete_ftp_${profile.label}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Delete FTP server",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showFtpMenu,
                            onDismissRequest = { showFtpMenu = false },
                            containerColor = SurfaceSheet
                        ) {
                            DropdownMenuItem(
                                text = { Text("Connect", color = ZArchiverGreen) },
                                onClick = {
                                    showFtpMenu = false
                                    onConnectFtp(profile)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Test Connection", color = TextCodeBlue) },
                                onClick = {
                                    showFtpMenu = false
                                    onTestFtp(profile)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Edit", color = TextPrimary) },
                                onClick = {
                                    showFtpMenu = false
                                    onEditFtp(profile)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate", color = AmberFolder) },
                                onClick = {
                                    showFtpMenu = false
                                    onDuplicateFtp(profile)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = DangerRed) },
                                onClick = {
                                    showFtpMenu = false
                                    onDeleteFtp(profile)
                                }
                            )
                        }
                    }
                    HorizontalDivider(color = HairlineDivider)
                }
            }
        }
        }
    }
}

@Composable
private fun PinnedShortcutRow(
    pinnedPath: String,
    isCurrent: Boolean,
    onSelect: () -> Unit,
    onRemove: () -> Unit
) {
    val folderName = File(pinnedPath).name.ifEmpty { pinnedPath }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(if (isCurrent) ZArchiverGreen.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onSelect)
            .padding(start = 20.dp, end = 8.dp)
            .testTag("pinned_shortcut_$folderName"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Bookmark,
            contentDescription = "Pinned folder",
            tint = ZArchiverGreen,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folderName,
                style = MaterialTheme.typography.bodyLarge.copy(
                    color = if (isCurrent) ZArchiverGreen else TextPrimary,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = pinnedPath,
                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier.testTag("delete_pinned_$folderName")
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Remove bookmark",
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
    HorizontalDivider(color = HairlineDivider)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EngineDiagnosticsSheet(
    diagnostics: EngineDiagnostics,
    preferences: ZRustPreferences,
    onDismiss: () -> Unit,
    onConnectShizuku: () -> Unit,
    onGrantAllFiles: () -> Unit,
    onToggleFuseBypass: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceSheet,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "ZRust Engine & Privileges",
                style = MaterialTheme.typography.titleMedium
            )
            HorizontalDivider(color = HairlineDivider)

            DiagnosticRow(
                label = "Privilege Layer",
                value = diagnostics.shizukuStatus.label,
                valueColor = if (diagnostics.shizukuStatus == ShizukuStatus.ACTIVE_PRIVILEGED) ZArchiverGreen else WarningAmber
            )
            DiagnosticRow(
                label = "Active Core",
                value = if (diagnostics.nativeRustLoaded) "Rust (libzrust_engine.so)" else "JVM-NIO + CommonsCompress",
                valueColor = TextPrimary
            )
            DiagnosticRow(
                label = "Thermal Thread Cap",
                value = "${diagnostics.thermalThreadCap} worker threads (num_cpus - 2)",
                valueColor = TextSecondary
            )
            DiagnosticRow(
                label = "Zero-Copy Binary Index",
                value = "${diagnostics.lastIndexEntries} entries • ${Formatters.formatBytes(diagnostics.lastIndexSizeBytes)}",
                valueColor = TextSecondary
            )
            Text(
                text = diagnostics.lastIndexPath.ifEmpty { "Not indexed yet" },
                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider(color = HairlineDivider)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("FUSE Bypass (/data/media/0)", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Translate /storage/emulated/0 when Shizuku is active",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                }
                Switch(
                    checked = preferences.fuseBypassEnabled,
                    onCheckedChange = { onToggleFuseBypass() },
                    colors = SwitchDefaults.colors(checkedThumbColor = AmoledBlack, checkedTrackColor = ZArchiverGreen)
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onConnectShizuku,
                    colors = ButtonDefaults.buttonColors(containerColor = ZArchiverGreen, contentColor = AmoledBlack),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Connect Shizuku", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onGrantAllFiles,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (diagnostics.allFilesAccessGranted) "Storage Granted" else "All Files Access",
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
fun CreateFolderDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var name by remember { mutableStateOf("New Folder") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSheet,
        title = { Text("Create Folder", color = TextPrimary) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Folder name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_folder_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name) },
                colors = ButtonDefaults.buttonColors(containerColor = ZArchiverGreen, contentColor = AmoledBlack),
                modifier = Modifier.testTag("confirm_create_folder")
            ) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

@Composable
fun RenameDialog(
    node: FileNode,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var name by remember(node.path) { mutableStateOf(node.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSheet,
        title = { Text("Rename", color = TextPrimary) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("New name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onRename(name) },
                colors = ButtonDefaults.buttonColors(containerColor = ZArchiverGreen, contentColor = AmoledBlack)
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

@Composable
fun CreateArchiveDialog(
    defaultBaseName: String,
    sourceCount: Int,
    initialFormat: CreateArchiveFormat = CreateArchiveFormat.ZIP,
    initialCompression: CompressionLevel = CompressionLevel.NORMAL,
    onDismiss: () -> Unit,
    onCompress: (String, CreateArchiveFormat, CompressionLevel) -> Unit
) {
    var archiveName by remember(defaultBaseName) { mutableStateOf(defaultBaseName) }
    var selectedFormat by remember(initialFormat) { mutableStateOf(initialFormat) }
    var selectedLevel by remember(initialCompression) { mutableStateOf(initialCompression) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSheet,
        title = { Text("Create Archive ($sourceCount items)", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = archiveName,
                    onValueChange = { archiveName = it },
                    label = { Text("Archive name") },
                    suffix = { Text(".${selectedFormat.extension}", color = ZArchiverGreen) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("archive_name_input")
                )
                Text("Archive format", style = MaterialTheme.typography.labelMedium.copy(color = TextSecondary))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CreateArchiveFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = selectedFormat == fmt,
                            onClick = { selectedFormat = fmt },
                            label = { Text(fmt.extension.uppercase()) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ZArchiverGreen,
                                selectedLabelColor = AmoledBlack
                            )
                        )
                    }
                }
                Text("Compression level", style = MaterialTheme.typography.labelMedium.copy(color = TextSecondary))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompressionLevel.entries.forEach { lvl ->
                        FilterChip(
                            selected = selectedLevel == lvl,
                            onClick = { selectedLevel = lvl },
                            label = { Text(lvl.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberFolder,
                                selectedLabelColor = AmoledBlack
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCompress(archiveName, selectedFormat, selectedLevel) },
                colors = ButtonDefaults.buttonColors(containerColor = ZArchiverGreen, contentColor = AmoledBlack),
                modifier = Modifier.testTag("confirm_create_archive")
            ) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

@Composable
fun ExtractDestinationDialog(
    archive: FileNode,
    initialDest: String,
    onDismiss: () -> Unit,
    onExtract: (String) -> Unit
) {
    var dest by remember(initialDest) { mutableStateOf(initialDest) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSheet,
        title = { Text("Extract ${archive.name}", color = TextPrimary) },
        text = {
            OutlinedTextField(
                value = dest,
                onValueChange = { dest = it },
                label = { Text("Destination folder path") },
                singleLine = false,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onExtract(dest.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = ZArchiverGreen, contentColor = AmoledBlack)
            ) {
                Text("Extract")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

@Composable
fun DeleteConfirmDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSheet,
        title = { Text("Delete $count item(s)?", color = TextPrimary) },
        text = {
            Text(
                "This permanently removes the selected files or folders from storage.",
                color = TextSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = AmoledBlack),
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

@Composable
fun ArchiveInfoDialog(
    info: ArchiveInfo,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSheet,
        title = { Text(info.name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DiagnosticRow("Format", info.formatLabel, ZArchiverGreen)
                DiagnosticRow("Files", "${info.entryCount}", TextPrimary)
                DiagnosticRow("Uncompressed", Formatters.formatBytes(info.uncompressedBytes), TextPrimary)
                DiagnosticRow("Compressed", Formatters.formatBytes(info.compressedBytes), TextSecondary)
                DiagnosticRow("Ratio", "${info.ratioPercent}%", AmberFolder)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = ZArchiverGreen) }
        }
    )
}

@Composable
fun OperationProgressDialog(
    progress: OperationProgress,
    onCancel: () -> Unit,
    onMinimize: () -> Unit = {}
) {
    Dialog(onDismissRequest = onMinimize) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceSheet)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = progress.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = String.format("%.1f MB/s", progress.speedMBps),
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = ZArchiverGreen,
                        fontWeight = FontWeight.Bold
                    )
                )
            }

            Text(
                text = progress.detail,
                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            LinearProgressIndicator(
                progress = { progress.fraction },
                color = ZArchiverGreen,
                trackColor = CharcoalTopBar,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${Formatters.formatBytes(progress.bytesProcessed)} / ${Formatters.formatBytes(progress.bytesTotal)}",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary)
                )
                Text(
                    text = "ETA ${Formatters.formatEta(progress.etaSeconds)}",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = null,
                        tint = AmberFolder,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${progress.activeThreads} threads" + if (progress.fuseBypassed) " • FUSE bypass" else "",
                        style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                    )
                }
                Row {
                    TextButton(
                        onClick = onMinimize,
                        modifier = Modifier.testTag("minimize_operation_button")
                    ) {
                        Text("Background", color = ZArchiverGreen)
                    }
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("cancel_operation_button")
                    ) {
                        Text("Cancel", color = DangerRed)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(color = if (tint == DangerRed) DangerRed else TextPrimary)
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(color = valueColor, fontWeight = FontWeight.Medium)
        )
    }
}

@Composable
fun FirstUsePermissionsDialog(
    hasStorageAccess: Boolean,
    hasInstallUnknownApps: Boolean,
    shizukuStatus: ShizukuStatus,
    onGrantStorage: () -> Unit,
    onGrantInstallUnknownApps: () -> Unit,
    onGrantShizuku: () -> Unit,
    onGrantAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val shizukuNeedsPerm = shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED
    val shizukuGranted = shizukuStatus == ShizukuStatus.ACTIVE_PRIVILEGED
    val anyGrantableMissing = !hasStorageAccess || !hasInstallUnknownApps || shizukuNeedsPerm

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceSheet)
                .padding(20.dp)
                .testTag("first_use_permissions_dialog"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = "Permissions setup",
                    tint = ZArchiverGreen,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Grant ZRust Permissions",
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
            Text(
                text = "Allow storage, package installer, and Shizuku permissions for full archive, APK/XAPK, and /Android access.",
                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
            )

            HorizontalDivider(color = HairlineDivider)

            PermissionChecklistRow(
                title = "All Files Storage",
                subtitle = "Read, write & archive device files",
                granted = hasStorageAccess,
                statusText = if (hasStorageAccess) "GRANTED" else null,
                tag = "perm_grant_storage",
                onGrant = onGrantStorage
            )
            HorizontalDivider(color = HairlineDivider)

            PermissionChecklistRow(
                title = "Install Unknown Apps",
                subtitle = "Install .apk, .xapk, .apks & .apkm",
                granted = hasInstallUnknownApps,
                statusText = if (hasInstallUnknownApps) "GRANTED" else null,
                tag = "perm_grant_install",
                onGrant = onGrantInstallUnknownApps
            )
            HorizontalDivider(color = HairlineDivider)

            val shizukuStatusLabel = when (shizukuStatus) {
                ShizukuStatus.ACTIVE_PRIVILEGED -> "ACTIVE"
                ShizukuStatus.PERMISSION_REQUIRED -> null
                ShizukuStatus.NOT_RUNNING -> "NOT RUNNING"
                ShizukuStatus.NOT_INSTALLED -> "OPTIONAL"
            }
            PermissionChecklistRow(
                title = "Shizuku Privileged Access",
                subtitle = "Access /Android/data, /obb & FUSE bypass",
                granted = shizukuGranted,
                statusText = shizukuStatusLabel,
                tag = "perm_grant_shizuku",
                onGrant = onGrantShizuku
            )

            HorizontalDivider(color = HairlineDivider)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("perm_skip_button")
                ) {
                    Text(if (anyGrantableMissing) "Skip" else "Done", color = TextSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        if (anyGrantableMissing) onGrantAll() else onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZArchiverGreen,
                        contentColor = AmoledBlack
                    ),
                    modifier = Modifier.testTag("perm_grant_all_button")
                ) {
                    Text(if (anyGrantableMissing) "Grant All" else "Continue")
                }
            }
        }
    }
}

@Composable
private fun PermissionChecklistRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    statusText: String?,
    tag: String,
    onGrant: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium
                )
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (statusText != null) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (granted) ZArchiverGreen else TextMuted,
                    fontWeight = FontWeight.Bold
                )
            )
        } else {
            OutlinedButton(
                onClick = onGrant,
                modifier = Modifier.testTag(tag)
            ) {
                Text("Grant", color = ZArchiverGreen)
            }
        }
    }
}
