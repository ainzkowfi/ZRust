package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.installer.PackageInstallerHelper
import com.example.model.FtpConnectionState
import com.example.model.ShizukuStatus
import com.example.model.SortField
import com.example.ui.components.ArchiveActionSheet
import com.example.ui.components.ArchiveInfoDialog
import com.example.ui.components.BatchRenameDialog
import com.example.ui.components.ChecksumDialog
import com.example.ui.components.CollapsibleProgressPill
import com.example.ui.components.ConflictResolverDialog
import com.example.ui.components.CreateArchiveDialog
import com.example.ui.components.CreateFolderDialog
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.EngineDiagnosticsSheet
import com.example.ui.components.ExtractDestinationDialog
import com.example.ui.components.FastScrollbar
import com.example.ui.components.FileActionSheet
import com.example.ui.components.FileRowItem
import com.example.ui.components.FirstUsePermissionsDialog
import com.example.ui.components.FolderActionSheet
import com.example.ui.components.FtpDisconnectConfirmDialog
import com.example.ui.components.FtpPanelLoginView
import com.example.ui.components.FtpProfileDialog
import com.example.ui.components.InstallerActionSheet
import com.example.ui.components.OperationProgressDialog
import com.example.ui.components.PropertiesDialog
import com.example.ui.components.QuickJumpDrawerSheet
import com.example.ui.components.RenameDialog
import com.example.ui.components.FloatingUpdatePill
import com.example.ui.components.SettingsSheet
import com.example.ui.components.UpdateChangelogSheet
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
import com.example.update.AppUpdateStatus
import com.example.viewmodel.ZRustViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

@Composable
fun ZRustScreen(
    viewModel: ZRustViewModel,
    onExitApp: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val shizukuStatus by viewModel.shizukuStatus.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val pagerState = rememberPagerState(
        initialPage = uiState.activePanelIndex,
        pageCount = { 2 }
    )
    val listStates = listOf(rememberLazyListState(), rememberLazyListState())

    var fabExpanded by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    // If Storage Space Analyzer is active, render it cleanly
    if (uiState.showStorageAnalyzer) {
        StorageAnalyzerScreen(
            currentPath = uiState.analyzerCurrentPath,
            entries = uiState.analyzerEntries,
            totalBytes = uiState.analyzerTotalBytes,
            totalFiles = uiState.analyzerTotalFiles,
            durationMs = uiState.analyzerDurationMs,
            isScanning = uiState.isAnalyzingStorage,
            usedRustNative = uiState.analyzerUsedRustNative,
            pendingDeleteEntry = uiState.pendingAnalyzerDeleteEntry,
            onBack = { viewModel.navigateAnalyzerUp() },
            onRefresh = { viewModel.analyzeStoragePath(uiState.analyzerCurrentPath) },
            onOpenFolder = { entry -> viewModel.analyzeStoragePath(entry.path) },
            onRequestDelete = { entry -> viewModel.requestAnalyzerDelete(entry) },
            onDismissDelete = { viewModel.dismissAnalyzerDelete() },
            onConfirmDelete = { viewModel.confirmAnalyzerDelete() }
        )
        return
    }

    // If built-in Text Viewer is active, render it cleanly
    uiState.textViewerState?.let { textState ->
        TextViewerScreen(
            state = textState,
            onClose = { viewModel.closeTextViewer() },
            onSave = { newContent -> viewModel.saveTextViewerContent(newContent) },
            onOpenWith = { viewModel.openFileWithChooser(textState.filePath) },
            onToggleEncoding = { enc -> viewModel.reloadTextViewerEncoding(enc) }
        )
        return
    }

    val openAllFilesSettings = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
                .onFailure {
                    val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(fallback) }
                }
        }
    }

    val ftpUploadPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.uploadUrisToFtp(uris)
        }
    }

    var permissionStepQueue by remember { mutableStateOf<List<String>>(emptyList()) }
    var awaitingSettingsResume by remember { mutableStateOf(false) }
    var hasTriggeredAutoRuntime by remember { mutableStateOf(false) }

    val openInstallUnknownApps = {
        runCatching {
            context.startActivity(PackageInstallerHelper.createUnknownSourcesIntent(context))
        }
    }

    lateinit var legacyStorageLauncher: androidx.activity.result.ActivityResultLauncher<Array<String>>

    fun dispatchNextPermissionStep() {
        val queue = permissionStepQueue
        if (queue.isEmpty()) return
        val next = queue.first()
        permissionStepQueue = queue.drop(1)
        when (next) {
            "LEGACY_STORAGE" -> {
                if (!viewModel.checkLegacyStorageAccess() && Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                    awaitingSettingsResume = false
                    legacyStorageLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        )
                    )
                } else {
                    dispatchNextPermissionStep()
                }
            }
            "ALL_FILES" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !viewModel.checkAllFilesAccess()) {
                    awaitingSettingsResume = true
                    openAllFilesSettings()
                } else {
                    dispatchNextPermissionStep()
                }
            }
            "INSTALL_PACKAGES" -> {
                if (!viewModel.checkInstallUnknownAppsAccess()) {
                    awaitingSettingsResume = true
                    openInstallUnknownApps()
                } else {
                    dispatchNextPermissionStep()
                }
            }
            "SHIZUKU" -> {
                awaitingSettingsResume = false
                viewModel.shizukuManager.requestPermissionOrReconnect()
            }
        }
    }

    legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsOnly()
        dispatchNextPermissionStep()
    }

    LaunchedEffect(uiState.showFirstUsePermissionsDialog) {
        if (uiState.showFirstUsePermissionsDialog && !hasTriggeredAutoRuntime) {
            hasTriggeredAutoRuntime = true
            if (!uiState.hasLegacyStorageAccess && Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                legacyStorageLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    )
                )
            }
            if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                viewModel.shizukuManager.requestPermissionOrReconnect()
            }
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        viewModel.setActivePanel(pagerState.currentPage)
    }

    LaunchedEffect(uiState.needsUnknownSourcesPermission) {
        if (uiState.needsUnknownSourcesPermission) {
            openInstallUnknownApps()
            viewModel.clearUnknownSourcesPrompt()
            viewModel.showMessage("Allow ZRust to install unknown apps, then tap Install again")
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsOnly()
                if (awaitingSettingsResume) {
                    awaitingSettingsResume = false
                    dispatchNextPermissionStep()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Per-panel scroll restoration
    val p0RestoreId = uiState.panels[0].scrollRestoreTarget?.requestId
    LaunchedEffect(p0RestoreId) {
        val target = uiState.panels[0].scrollRestoreTarget ?: return@LaunchedEffect
        listStates[0].scrollToItem(target.index, target.offset)
        viewModel.consumeScrollRestore(0, target.requestId)
    }

    val p1RestoreId = uiState.panels[1].scrollRestoreTarget?.requestId
    LaunchedEffect(p1RestoreId) {
        val target = uiState.panels[1].scrollRestoreTarget ?: return@LaunchedEffect
        listStates[1].scrollToItem(target.index, target.offset)
        viewModel.consumeScrollRestore(1, target.requestId)
    }

    LaunchedEffect(uiState.errorOrStatusMessage) {
        val msg = uiState.errorOrStatusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val activePanel = uiState.activePanel
    val oppositePanel = uiState.oppositePanel
    val activeListState = listStates[activePanel.panelIndex]

    var showFloatingUpOnScroll by remember { mutableStateOf(true) }
    LaunchedEffect(
        activePanel.panelIndex,
        activePanel.currentPath,
        activePanel.ftpCurrentPath,
        activePanel.archiveSubPath,
        activePanel.browsingArchivePath
    ) {
        showFloatingUpOnScroll = true
    }
    LaunchedEffect(activeListState) {
        var lastIndex = activeListState.firstVisibleItemIndex
        var lastOffset = activeListState.firstVisibleItemScrollOffset
        snapshotFlow { activeListState.firstVisibleItemIndex to activeListState.firstVisibleItemScrollOffset }
            .collect { (idx, off) ->
                if (idx == 0 && off == 0) {
                    showFloatingUpOnScroll = true
                } else if (idx > lastIndex || (idx == lastIndex && off > lastOffset + 12)) {
                    showFloatingUpOnScroll = false
                } else if (idx < lastIndex || (idx == lastIndex && off < lastOffset - 12)) {
                    showFloatingUpOnScroll = true
                }
                lastIndex = idx
                lastOffset = off
            }
    }

    BackHandler {
        val atFtpRoot = activePanel.isBrowsingFtp &&
            (activePanel.ftpNeedsLogin || activePanel.ftpCurrentPath.trimEnd('/').ifEmpty { "/" } == "/")
        when {
            fabExpanded -> fabExpanded = false
            uiState.isSearchActive -> viewModel.setSearchActive(false)
            activePanel.selectedPaths.isNotEmpty() -> viewModel.navigateUp()
            atFtpRoot -> viewModel.requestDisconnectFtpConfirmation(activePanel.panelIndex)
            !viewModel.navigateUp() -> onExitApp()
        }
    }

    val isMultiSelect = activePanel.selectedPaths.isNotEmpty()
    val showBottomBar = isMultiSelect || (uiState.clipboard != null && activePanel.browsingArchivePath == null && !activePanel.ftpNeedsLogin)
    val canDirectUploadToFtp = !activePanel.isBrowsingFtp &&
        activePanel.browsingArchivePath == null &&
        oppositePanel.isFtpConnected

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack),
        containerColor = AmoledBlack,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = SurfaceSheet,
                    contentColor = TextPrimary,
                    actionColor = ZArchiverGreen
                )
            }
        },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CharcoalTopBar)
                    .statusBarsPadding()
            ) {
                // Main Toolbar (Flat utility bar)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.isSearchActive) {
                        TextField(
                            value = uiState.searchQuery,
                            onValueChange = { viewModel.updateSearchQuery(it) },
                            placeholder = { Text("Search files...", color = TextMuted) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                cursorColor = ZArchiverGreen
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("search_input")
                        )
                        IconButton(onClick = { viewModel.setSearchActive(false) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close search", tint = TextPrimary)
                        }
                    } else if (isMultiSelect) {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear selection", tint = TextPrimary)
                        }
                        Text(
                            text = "${activePanel.selectedPaths.size} selected",
                            style = MaterialTheme.typography.titleMedium.copy(color = ZArchiverGreen),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { viewModel.selectAll() }) {
                            Icon(Icons.Filled.SelectAll, contentDescription = "Select all", tint = TextPrimary)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "ZRust",
                            style = MaterialTheme.typography.titleLarge.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val hasPendingUpdate = uiState.appUpdateStatus is AppUpdateStatus.UpdateAvailable ||
                            uiState.appUpdateStatus is AppUpdateStatus.Downloaded
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { viewModel.setShowSettings(true) }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("app_version_badge")
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (hasPendingUpdate) ZArchiverGreen else TextSecondary,
                                    fontWeight = if (hasPendingUpdate) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 11.sp
                                )
                            )
                            if (hasPendingUpdate) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(ZArchiverGreen)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { viewModel.setSearchActive(true) },
                            modifier = Modifier.testTag("search_button")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Search", tint = TextPrimary)
                        }
                        Box {
                            IconButton(
                                onClick = { showSortMenu = true },
                                modifier = Modifier.testTag("sort_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort", tint = TextPrimary)
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                                containerColor = SurfaceSheet
                            ) {
                                SortField.entries.forEach { field ->
                                    val selected = preferences.sortField == field
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (selected) {
                                                    "${field.label} (${if (preferences.sortAscending) "Asc" else "Desc"})"
                                                } else field.label,
                                                color = if (selected) ZArchiverGreen else TextPrimary
                                            )
                                        },
                                        onClick = {
                                            showSortMenu = false
                                            viewModel.setSort(field)
                                        },
                                        trailingIcon = {
                                            if (selected) {
                                                Icon(Icons.Filled.Check, contentDescription = null, tint = ZArchiverGreen)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { showMoreMenu = true },
                                modifier = Modifier.testTag("more_menu_button")
                            ) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = TextPrimary)
                            }
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                containerColor = SurfaceSheet
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Analyze Storage", color = TextPrimary) },
                                    leadingIcon = { Icon(Icons.Filled.PieChart, contentDescription = null, tint = ZArchiverGreen) },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.openStorageAnalyzer()
                                    },
                                    modifier = Modifier.testTag("menu_analyze_storage")
                                )
                                DropdownMenuItem(
                                    text = { Text("Engine & Shizuku Status", color = ZArchiverGreen) },
                                    leadingIcon = { Icon(Icons.Filled.Shield, contentDescription = null, tint = ZArchiverGreen) },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.setShowDiagnostics(true)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Settings & Updates", color = TextPrimary) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.Settings,
                                            contentDescription = null,
                                            tint = if (hasPendingUpdate) ZArchiverGreen else TextPrimary
                                        )
                                    },
                                    trailingIcon = {
                                        if (hasPendingUpdate) {
                                            Text(
                                                text = "NEW",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = ZArchiverGreen,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            )
                                        }
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.setShowSettings(true)
                                    },
                                    modifier = Modifier.testTag("menu_settings")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = HairlineDivider)

                // Thin 2-Tab Dual-Panel Indicator Bar (folder path only, 15% side breathing space, ".." truncation)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .background(CharcoalTopBar)
                ) {
                    uiState.panels.forEachIndexed { idx, panel ->
                        val isSelected = idx == uiState.activePanelIndex
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable {
                                    viewModel.setActivePanel(idx)
                                    coroutineScope.launch { pagerState.animateScrollToPage(idx) }
                                }
                                .testTag("panel_tab_$idx")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Spacer(modifier = Modifier.weight(0.15f))
                                Row(
                                    modifier = Modifier.weight(0.70f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    if (panel.isBrowsingFtp) {
                                        Icon(
                                            imageVector = Icons.Filled.Router,
                                            contentDescription = null,
                                            tint = if (isSelected) TextCodeBlue else TextMuted,
                                            modifier = Modifier
                                                .size(14.dp)
                                                .padding(end = 4.dp)
                                        )
                                    }
                                    DoubleDotPathText(
                                        path = panel.tabDisplayPath,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            color = if (isSelected) ZArchiverGreen else TextSecondary,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 12.sp
                                        ),
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                                Spacer(modifier = Modifier.weight(0.15f))
                            }
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .background(ZArchiverGreen)
                                        .align(Alignment.BottomCenter)
                                )
                            }
                        }
                        if (idx == 0) {
                            VerticalDivider(thickness = 1.dp, color = HairlineDivider)
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = HairlineDivider)

                // Clickable Breadcrumb Path Bar with live FTP status dot + Shortcuts trigger
                val breadcrumbScroll = rememberScrollState()
                val activeFtp = activePanel.activeFtpProfile
                val breadcrumbs: List<Pair<String, () -> Unit>> = remember(
                    activePanel.panelIndex,
                    activePanel.currentPath,
                    activePanel.browsingArchivePath,
                    activePanel.archiveSubPath,
                    activePanel.activeFtpProfile,
                    activePanel.ftpCurrentPath,
                    activePanel.ftpNeedsLogin
                ) {
                    when {
                        activeFtp != null && activePanel.ftpNeedsLogin -> {
                            listOf("${activeFtp.host}:${activeFtp.port}" to { viewModel.setShowShortcuts(true) })
                        }
                        activeFtp != null -> {
                            val parts = activePanel.ftpCurrentPath.trim('/').split('/').filter { it.isNotEmpty() }
                            buildList {
                                add("/" to { viewModel.navigateFtpTo("/", panelIndex = activePanel.panelIndex) })
                                var acc = ""
                                for (seg in parts) {
                                    acc = "$acc/$seg"
                                    val target = acc
                                    add(seg to { viewModel.navigateFtpTo(target, panelIndex = activePanel.panelIndex) })
                                }
                            }
                        }
                        activePanel.browsingArchivePath != null -> {
                            val arcName = File(activePanel.browsingArchivePath).name
                            val parts = activePanel.archiveSubPath.trim('/').split('/').filter { it.isNotEmpty() }
                            buildList {
                                add(arcName to { viewModel.navigateArchiveSubPath("", activePanel.panelIndex) })
                                var acc = ""
                                for (seg in parts) {
                                    acc = if (acc.isEmpty()) seg else "$acc/$seg"
                                    val target = acc
                                    add(seg to { viewModel.navigateArchiveSubPath(target, activePanel.panelIndex) })
                                }
                            }
                        }
                        else -> {
                            val parts = activePanel.currentPath.trim('/').split('/').filter { it.isNotEmpty() }
                            buildList {
                                add("/" to { viewModel.navigateTo("/", panelIndex = activePanel.panelIndex) })
                                var acc = ""
                                for (seg in parts) {
                                    acc = "$acc/$seg"
                                    val target = acc
                                    add(seg to { viewModel.navigateTo(target, panelIndex = activePanel.panelIndex) })
                                }
                            }
                        }
                    }
                }
                LaunchedEffect(breadcrumbs) {
                    breadcrumbScroll.animateScrollTo(breadcrumbScroll.maxValue)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(SurfaceElevated)
                        .padding(start = 10.dp, end = 2.dp)
                        .testTag("top_path_bar"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (activeFtp != null) {
                        val dotColor = when (activePanel.ftpConnectionState) {
                            FtpConnectionState.CONNECTED -> ZArchiverGreen
                            FtpConnectionState.CONNECTING,
                            FtpConnectionState.RECONNECTING -> WarningAmber
                            FtpConnectionState.DISCONNECTED -> TextMuted
                        }
                        Box(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                                .testTag("ftp_status_dot")
                        )
                        Text(
                            text = if (activePanel.ftpNeedsLogin) "FTP LOGIN • ${activeFtp.label}" else "FTP • ${activeFtp.label}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextCodeBlue,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    } else if (activePanel.browsingArchivePath != null) {
                        Text(
                            text = "ARCHIVE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = ZArchiverGreen,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(breadcrumbScroll),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        breadcrumbs.forEachIndexed { idx, (label, onJump) ->
                            val isLast = idx == breadcrumbs.lastIndex
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onJump)
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                                    .testTag("breadcrumb_$idx"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = if (isLast) TextPrimary else TextSecondary,
                                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    maxLines = 1
                                )
                            }
                            if (!isLast) {
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = TextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    if (activeFtp != null) {
                        IconButton(
                            onClick = { viewModel.requestDisconnectFtpConfirmation(activePanel.panelIndex) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ftp_disconnect_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Disconnect FTP",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { viewModel.setShowShortcuts(true) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("open_shortcuts_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = "Shortcuts",
                            tint = ZArchiverGreen
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = HairlineDivider)
            }
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                val minimizedProgress = uiState.operationProgress
                val showProgressPill = minimizedProgress != null && uiState.isProgressMinimized
                val updatePillRelease = uiState.floatingUpdateRelease?.takeIf { !uiState.showSettingsSheet }
                    ?: (uiState.appUpdateStatus as? AppUpdateStatus.Downloading)?.release?.takeIf { !uiState.showSettingsSheet }

                if (updatePillRelease != null) {
                    FloatingUpdatePill(
                        release = updatePillRelease,
                        updateStatus = uiState.appUpdateStatus,
                        onWhatsNew = { viewModel.openUpdateChangelog(updatePillRelease) },
                        onAction = { viewModel.downloadAvailableUpdate(updatePillRelease) },
                        onCancelDownload = { viewModel.cancelUpdateDownload() },
                        onDismiss = { viewModel.dismissFloatingUpdatePill() },
                        modifier = if (!showBottomBar && !showProgressPill) {
                            Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                        } else {
                            Modifier
                        }
                    )
                }
                if (showProgressPill && minimizedProgress != null) {
                    CollapsibleProgressPill(
                        progress = minimizedProgress,
                        onExpand = { viewModel.expandOperationProgress() },
                        onCancel = { viewModel.cancelActiveOperation() },
                        modifier = if (!showBottomBar) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier
                    )
                }
                AnimatedVisibility(
                    visible = showBottomBar,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    if (isMultiSelect) {
                        MultiSelectBottomBar(
                            selectedCount = activePanel.selectedPaths.size,
                            inArchiveView = activePanel.browsingArchivePath != null,
                            inFtpView = activePanel.isBrowsingFtp,
                            canDirectUploadToFtp = canDirectUploadToFtp,
                            onUploadToFtp = { viewModel.uploadSelectedToOppositeFtp() },
                            onCopy = { viewModel.copyOrMoveToOppositePanel(isCut = false) },
                            onCut = { viewModel.copyOrMoveToOppositePanel(isCut = true) },
                            onDownloadFtp = { viewModel.downloadSelectedFtpToOppositePanel() },
                            onBatchRename = { viewModel.openBatchRename() },
                            onDelete = { viewModel.setShowDeleteConfirm(true) },
                            onCompress = { viewModel.setShowCreateArchive(true) },
                            onSelectAll = { viewModel.selectAll() }
                        )
                    } else if (uiState.clipboard != null) {
                        val clip = uiState.clipboard!!
                        ClipboardPasteBar(
                            itemCount = clip.paths.size,
                            isCut = clip.isCut,
                            isUploadingToFtp = activePanel.isFtpConnected && clip.sourceFtpProfile == null,
                            isDownloadingFromFtp = !activePanel.isBrowsingFtp && clip.sourceFtpProfile != null,
                            onCancel = { viewModel.cancelClipboard() },
                            onPaste = { viewModel.pasteClipboardHere() }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            val hideFab = isMultiSelect ||
                activePanel.browsingArchivePath != null ||
                (activePanel.isBrowsingFtp && activePanel.ftpNeedsLogin)
            val showFloatingUp = activePanel.canNavigateUp &&
                preferences.showFloatingUpButton &&
                showFloatingUpOnScroll &&
                !isMultiSelect
            if (!hideFab || showFloatingUp) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                ) {
                    AnimatedVisibility(visible = showFloatingUp && !fabExpanded) {
                        SmallFloatingActionButton(
                            onClick = { viewModel.navigateUp(activePanel.panelIndex) },
                            containerColor = SurfaceSheet,
                            contentColor = ZArchiverGreen,
                            shape = CircleShape,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("floating_up_fab")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowUpward,
                                contentDescription = "Go up one folder"
                            )
                        }
                    }
                    if (!hideFab) {
                        AnimatedVisibility(visible = fabExpanded) {
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FabMenuOption(
                                    label = "New Folder",
                                    icon = Icons.Filled.CreateNewFolder,
                                    containerColor = AmberFolder,
                                    tag = "fab_new_folder",
                                    onClick = {
                                        fabExpanded = false
                                        viewModel.setShowCreateFolder(true)
                                    }
                                )
                                if (activePanel.isBrowsingFtp) {
                                    FabMenuOption(
                                        label = "Upload Files",
                                        icon = Icons.Filled.Upload,
                                        containerColor = TextCodeBlue,
                                        tag = "fab_ftp_upload",
                                        onClick = {
                                            fabExpanded = false
                                            ftpUploadPickerLauncher.launch(arrayOf("*/*"))
                                        }
                                    )
                                } else {
                                    FabMenuOption(
                                        label = "New Archive",
                                        icon = Icons.Filled.Archive,
                                        containerColor = ZArchiverGreen,
                                        tag = "fab_new_archive",
                                        onClick = {
                                            fabExpanded = false
                                            viewModel.setShowCreateArchive(true)
                                        }
                                    )
                                }
                            }
                        }
                        FloatingActionButton(
                            onClick = { fabExpanded = !fabExpanded },
                            containerColor = ZArchiverGreen,
                            contentColor = AmoledBlack,
                            shape = CircleShape,
                            modifier = Modifier.testTag("main_fab")
                        ) {
                            Icon(
                                imageVector = if (fabExpanded) Icons.Filled.Close else Icons.Filled.Add,
                                contentDescription = "Create folder or archive"
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .testTag("dual_panel_pager")
            ) { pageIdx ->
                val panel = uiState.panels[pageIdx]
                val panelListState = listStates[pageIdx]
                val displayedFiles = remember(panel.files, uiState.isSearchActive, uiState.searchQuery) {
                    if (uiState.isSearchActive && uiState.searchQuery.isNotBlank()) {
                        val q = uiState.searchQuery.trim().lowercase()
                        panel.files.filter { it.name.lowercase().contains(q) }
                    } else {
                        panel.files
                    }
                }

                if (panel.isBrowsingFtp && panel.ftpNeedsLogin && panel.activeFtpProfile != null) {
                    FtpPanelLoginView(
                        profile = panel.activeFtpProfile,
                        errorMessage = panel.ftpError,
                        isConnecting = panel.isLoading,
                        onConnect = { updated -> viewModel.connectPanelWithCredentials(pageIdx, updated) },
                        onDisconnect = { viewModel.disconnectFtp(pageIdx) },
                        modifier = Modifier.testTag("ftp_panel_login_$pageIdx")
                    )
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Connected FTP header bar inside this panel
                        if (panel.isFtpConnected && panel.activeFtpProfile != null) {
                            val profile = panel.activeFtpProfile
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .background(AmoledBlack)
                                    .padding(start = 14.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Router,
                                    contentDescription = null,
                                    tint = TextCodeBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${profile.username.ifBlank { "anonymous" }}@${profile.host}:${profile.port} • ${if (profile.passiveMode) "PASV" else "PORT"}",
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.openPanelFtpLoginView(pageIdx) },
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("ftp_panel_credentials_$pageIdx")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = "Edit FTP connection",
                                        tint = TextCodeBlue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                TextButton(
                                    onClick = { viewModel.disconnectFtp(pageIdx) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("ftp_panel_disconnect_$pageIdx")
                                ) {
                                    Text("Close", color = DangerRed, fontSize = 12.sp)
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = HairlineDivider)
                        }

                        if (!uiState.hasAllFilesAccess &&
                            shizukuStatus != ShizukuStatus.ACTIVE_PRIVILEGED &&
                            panel.browsingArchivePath == null &&
                            !panel.isBrowsingFtp &&
                            panel.currentPath.startsWith("/storage/emulated/0")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SurfaceElevated)
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Grant All Files Access or connect Shizuku for full storage.",
                                    style = MaterialTheme.typography.bodySmall.copy(color = WarningAmber),
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                TextButton(onClick = openAllFilesSettings) {
                                    Text("Grant", color = ZArchiverGreen, fontWeight = FontWeight.Bold)
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = HairlineDivider)
                        }

                        val pullRefreshState = rememberPullToRefreshState()
                        val isAtTop by remember(panelListState) {
                            derivedStateOf {
                                panelListState.firstVisibleItemIndex == 0 &&
                                    panelListState.firstVisibleItemScrollOffset == 0
                            }
                        }
                        var gestureStartedAtTop by remember(pageIdx) { mutableStateOf(false) }
                        var refreshGestureEligible by remember(pageIdx) { mutableStateOf(false) }
                        var horizontalSwipeLocked by remember(pageIdx) { mutableStateOf(false) }
                        var pointerIsDown by remember(pageIdx) { mutableStateOf(false) }
                        val overscrollY = remember(pageIdx) { Animatable(0f) }
                        val density = LocalDensity.current
                        val maxOverscrollPx = with(density) { 120.dp.toPx() }
                        val minUpThresholdPx = with(density) { 4.dp.toPx() }
                        val touchSlopCheckPx = with(density) { 8.dp.toPx() }
                        val maxReverseUpPx = with(density) { 10.dp.toPx() }
                        val maxHorizontalDxPx = with(density) { 14.dp.toPx() }
                        val canPullRefresh = refreshGestureEligible &&
                            gestureStartedAtTop &&
                            isAtTop &&
                            !pagerState.isScrollInProgress
                        val latestCanPullRefresh by rememberUpdatedState(canPullRefresh)
                        LaunchedEffect(canPullRefresh, panel.isLoading) {
                            if (!canPullRefresh && !panel.isLoading && pullRefreshState.distanceFraction > 0f) {
                                pullRefreshState.animateToHidden()
                            }
                        }
                        LaunchedEffect(overscrollY, maxOverscrollPx) {
                            overscrollY.updateBounds(
                                lowerBound = -maxOverscrollPx,
                                upperBound = maxOverscrollPx * 0.8f
                            )
                        }
                        LaunchedEffect(pointerIsDown) {
                            if (!pointerIsDown && overscrollY.value != 0f) {
                                delay(40)
                                if (!pointerIsDown && !overscrollY.isRunning && overscrollY.value != 0f) {
                                    overscrollY.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = 0.66f,
                                            stiffness = 260f
                                        )
                                    )
                                }
                            }
                        }
                        val springOverscrollConnection = remember(panelListState, maxOverscrollPx) {
                            object : NestedScrollConnection {
                                override fun onPreScroll(
                                    available: Offset,
                                    source: NestedScrollSource
                                ): Offset {
                                    val current = overscrollY.value
                                    if (current == 0f || source != NestedScrollSource.UserInput) {
                                        return Offset.Zero
                                    }
                                    if (current < 0f && available.y > 0f) {
                                        val damping = 1f / (1f + abs(current) / (maxOverscrollPx * 0.45f))
                                        val factor = 0.55f * damping
                                        val delta = available.y * factor
                                        val next = (current + delta).coerceAtMost(0f)
                                        val consumedY = (next - current) / factor
                                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            overscrollY.snapTo(next)
                                        }
                                        return Offset(0f, consumedY)
                                    }
                                    if (current > 0f && available.y < 0f) {
                                        val damping = 1f / (1f + abs(current) / (maxOverscrollPx * 0.45f))
                                        val factor = 0.45f * damping
                                        val delta = available.y * factor
                                        val next = (current + delta).coerceAtLeast(0f)
                                        val consumedY = (next - current) / factor
                                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            overscrollY.snapTo(next)
                                        }
                                        return Offset(0f, consumedY)
                                    }
                                    return Offset.Zero
                                }

                                override fun onPostScroll(
                                    consumed: Offset,
                                    available: Offset,
                                    source: NestedScrollSource
                                ): Offset {
                                    // Never consume SideEffect here: returning Zero lets DefaultFlingBehavior
                                    // cancel immediately when LazyColumn hits an edge instead of stalling
                                    // until the full decay curve finishes, handing remaining velocity straight to onPostFling.
                                    if (source != NestedScrollSource.UserInput) {
                                        return Offset.Zero
                                    }

                                    // Ignore horizontal pager swipes so left/right gestures never vertically bounce
                                    if (horizontalSwipeLocked || pagerState.isScrollInProgress) {
                                        return Offset.Zero
                                    }

                                    // Dragging UP past the last item keeps moving smoothly with rubber-band stretch
                                    if (available.y < 0f) {
                                        val current = overscrollY.value
                                        val damping = 1f / (1f + abs(current) / (maxOverscrollPx * 0.45f))
                                        val next = (current + available.y * 0.55f * damping)
                                            .coerceAtLeast(-maxOverscrollPx)
                                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            overscrollY.snapTo(next)
                                        }
                                        return Offset(0f, available.y)
                                    }

                                    // Dragging back up toward the top from lower in the list:
                                    // prevent PullToRefreshBox from triggering and rubber-band softly instead
                                    if (available.y > 0f && (!gestureStartedAtTop || !isAtTop)) {
                                        if (!gestureStartedAtTop) {
                                            val current = overscrollY.value
                                            val damping = 1f / (1f + abs(current) / (maxOverscrollPx * 0.45f))
                                            val next = (current + available.y * 0.45f * damping)
                                                .coerceAtMost(maxOverscrollPx * 0.8f)
                                            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                overscrollY.snapTo(next)
                                            }
                                        }
                                        return Offset(0f, available.y)
                                    }

                                    return Offset.Zero
                                }

                                override suspend fun onPostFling(
                                    consumed: Velocity,
                                    available: Velocity
                                ): Velocity {
                                    val current = overscrollY.value
                                    val allowBottomBounce = !horizontalSwipeLocked && !pagerState.isScrollInProgress
                                    val isFlickUpAtBottom = allowBottomBounce && available.y < -60f
                                    val isFlickDownAtTopFromBelow =
                                        allowBottomBounce && available.y > 80f && !gestureStartedAtTop
                                    if (current != 0f || isFlickUpAtBottom || isFlickDownAtTopFromBelow) {
                                        val initVel = when {
                                            current <= 0f && isFlickUpAtBottom ->
                                                (available.y * 1.15f).coerceIn(-5500f, 0f)
                                            current >= 0f && isFlickDownAtTopFromBelow ->
                                                (available.y * 0.85f).coerceIn(0f, 3800f)
                                            current < 0f && available.y > 80f ->
                                                (available.y * 0.25f).coerceIn(0f, 1200f)
                                            current > 0f && available.y < -80f ->
                                                (available.y * 0.25f).coerceIn(-1200f, 0f)
                                            else -> 0f
                                        }
                                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            overscrollY.animateTo(
                                                targetValue = 0f,
                                                initialVelocity = initVel,
                                                animationSpec = spring(
                                                    dampingRatio = 0.66f,
                                                    stiffness = 260f
                                                )
                                            )
                                        }
                                    }
                                    return if (
                                        (available.y < 0f && isFlickUpAtBottom) ||
                                        (available.y > 0f && (!gestureStartedAtTop || !isAtTop))
                                    ) {
                                        Velocity(0f, available.y)
                                    } else {
                                        Velocity.Zero
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(panelListState) {
                                    awaitPointerEventScope {
                                        var downPos = Offset.Zero
                                        var maxDownDy = 0f
                                        var lockedOut = true
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val pressedChanges = event.changes.filter { it.pressed }
                                            pointerIsDown = pressedChanges.isNotEmpty()
                                            if (event.changes.any { it.changedToDownIgnoreConsumed() }) {
                                                horizontalSwipeLocked = false
                                                if (pressedChanges.size > 1) {
                                                    gestureStartedAtTop = false
                                                    lockedOut = true
                                                    refreshGestureEligible = false
                                                } else {
                                                    val atTop =
                                                        panelListState.firstVisibleItemIndex == 0 &&
                                                            panelListState.firstVisibleItemScrollOffset == 0 &&
                                                            abs(overscrollY.value) < 1f
                                                    gestureStartedAtTop = atTop
                                                    downPos = pressedChanges.first().position
                                                    maxDownDy = 0f
                                                    lockedOut = !atTop
                                                    refreshGestureEligible = atTop
                                                }
                                            } else if (pressedChanges.isNotEmpty()) {
                                                if (pressedChanges.size > 1) {
                                                    lockedOut = true
                                                    refreshGestureEligible = false
                                                } else {
                                                    val pos = pressedChanges.first().position
                                                    val totalDx = pos.x - downPos.x
                                                    val totalDy = pos.y - downPos.y
                                                    if (!horizontalSwipeLocked &&
                                                        abs(totalDx) > touchSlopCheckPx &&
                                                        abs(totalDx) > abs(totalDy) * 0.85f
                                                    ) {
                                                        horizontalSwipeLocked = true
                                                    }
                                                    if (!lockedOut) {
                                                        if (totalDy > maxDownDy) {
                                                            maxDownDy = totalDy
                                                        }
                                                        val movedUp = totalDy < -minUpThresholdPx
                                                        val reversedUpAndDown =
                                                            (maxDownDy - totalDy) > maxReverseUpPx
                                                        val movedLeftOrRight =
                                                            horizontalSwipeLocked ||
                                                                abs(totalDx) > maxHorizontalDxPx ||
                                                                (abs(totalDx) > touchSlopCheckPx &&
                                                                    abs(totalDx) > totalDy.coerceAtLeast(0f) * 0.45f)
                                                        val scrolledAwayFromTop =
                                                            panelListState.firstVisibleItemIndex != 0 ||
                                                                panelListState.firstVisibleItemScrollOffset != 0
                                                        if (movedUp || reversedUpAndDown || movedLeftOrRight || scrolledAwayFromTop) {
                                                            lockedOut = true
                                                            refreshGestureEligible = false
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                .pullToRefresh(
                                    isRefreshing = panel.isLoading,
                                    state = pullRefreshState,
                                    enabled = canPullRefresh,
                                    onRefresh = {
                                        if (latestCanPullRefresh) {
                                            viewModel.reloadPanel(pageIdx)
                                        }
                                    }
                                )
                                .testTag("pull_to_refresh_$pageIdx")
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(springOverscrollConnection)
                            ) {
                                CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
                                    LazyColumn(
                                        state = panelListState,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer { translationY = overscrollY.value }
                                            .testTag("file_list_panel_$pageIdx"),
                                        contentPadding = PaddingValues(bottom = 88.dp)
                                    ) {
                                    if (panel.canNavigateUp) {
                                        item(key = "__parent_$pageIdx") {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .clickable { viewModel.navigateUp(pageIdx) }
                                                    .padding(horizontal = 16.dp)
                                                    .testTag("parent_dir_row_$pageIdx"),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.ArrowUpward,
                                                    contentDescription = "Parent folder",
                                                    tint = AmberFolder,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                                Spacer(modifier = Modifier.width(14.dp))
                                                Text(
                                                    text = "..",
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        color = TextPrimary,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Parent directory",
                                                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                                                )
                                            }
                                            HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                                        }
                                    }
                                    if (displayedFiles.isEmpty() && !panel.isLoading) {
                                        item(key = "__empty_$pageIdx") {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 72.dp, horizontal = 24.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.FolderOpen,
                                                    contentDescription = null,
                                                    tint = TextMuted,
                                                    modifier = Modifier.size(44.dp)
                                                )
                                                Text(
                                                    text = if (uiState.isSearchActive && uiState.searchQuery.isNotEmpty()) {
                                                        "No files match \"${uiState.searchQuery}\""
                                                    } else {
                                                        "Directory is empty"
                                                    },
                                                    style = MaterialTheme.typography.titleMedium.copy(color = TextSecondary)
                                                )
                                            }
                                        }
                                    } else {
                                        items(
                                            items = displayedFiles,
                                            key = { it.path }
                                        ) { node ->
                                            val selected = panel.selectedPaths.contains(node.path)
                                            val highlighted = panel.highlightedPath == node.path
                                            FileRowItem(
                                                node = node,
                                                isSelected = selected,
                                                isHighlighted = highlighted,
                                                inArchiveView = panel.browsingArchivePath != null || panel.isBrowsingFtp,
                                                onIconToggleSelect = { viewModel.toggleSelect(node.path, pageIdx) },
                                                onRowClick = {
                                                    viewModel.onRowPrimaryClick(
                                                        panelIndex = pageIdx,
                                                        node = node,
                                                        saveScrollIndex = panelListState.firstVisibleItemIndex,
                                                        saveScrollOffset = panelListState.firstVisibleItemScrollOffset
                                                    )
                                                },
                                                onRowLongClick = { viewModel.onRowLongClick(pageIdx, node) }
                                            )
                                        }
                                    }
                                }
                                }

                                // Draggable right-side fast-scroll thumb synced to this panel's LazyListState
                                FastScrollbar(
                                    listState = panelListState,
                                    modifier = Modifier.align(Alignment.CenterEnd)
                                )
                            }
                            PullToRefreshDefaults.Indicator(
                                state = pullRefreshState,
                                isRefreshing = panel.isLoading,
                                containerColor = SurfaceSheet,
                                color = ZArchiverGreen,
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        }
                    }
                }
            }
        }
    }

    // Installer Package Action Sheet (.apk, .xapk, .apks, .apkm)
    uiState.pendingInstallerActionTarget?.let { installerNode ->
        InstallerActionSheet(
            installerNode = installerNode,
            onDismiss = { viewModel.dismissInstallerActions() },
            onInstall = { viewModel.installPackage(installerNode) },
            onViewArchive = {
                viewModel.openArchiveView(
                    installerNode,
                    activeListState.firstVisibleItemIndex,
                    activeListState.firstVisibleItemScrollOffset
                )
            },
            onExtractHere = { viewModel.extractHere(installerNode) },
            onOpenWith = { viewModel.openFileWithChooser(installerNode.path) },
            onInfo = { viewModel.inspectArchiveInfo(installerNode) },
            onChecksum = { viewModel.openChecksumDialog(installerNode) },
            onProperties = { viewModel.openProperties(installerNode) },
            onDelete = { viewModel.deleteSingleFile(installerNode) }
        )
    }

    // Standard Archive Action Sheet
    uiState.pendingArchiveActionTarget?.let { archive ->
        ArchiveActionSheet(
            archive = archive,
            onDismiss = { viewModel.dismissArchiveActions() },
            onView = {
                viewModel.openArchiveView(
                    archive,
                    activeListState.firstVisibleItemIndex,
                    activeListState.firstVisibleItemScrollOffset
                )
            },
            onExtractHere = { viewModel.extractHere(archive) },
            onExtractToFolder = { viewModel.extractToSubfolder(archive) },
            onExtractPickDir = { viewModel.setPendingExtractPicker(archive) },
            onTest = { viewModel.testArchive(archive) },
            onInfo = { viewModel.inspectArchiveInfo(archive) },
            onChecksum = { viewModel.openChecksumDialog(archive) },
            onProperties = { viewModel.openProperties(archive) },
            onOpenWith = { viewModel.openFileWithChooser(archive.path) },
            onDelete = { viewModel.deleteSingleFile(archive) }
        )
    }

    // Regular File Action Sheet (Tap or Single-File Long-Press Menu)
    uiState.pendingFileActionTarget?.let { node ->
        FileActionSheet(
            node = node,
            inArchiveView = activePanel.browsingArchivePath != null,
            inFtpView = activePanel.isBrowsingFtp,
            onDismiss = { viewModel.dismissFileActions() },
            onOpenWith = { viewModel.openFileWithChooser(node.path) },
            onOpenAsText = { viewModel.openAsText(node) },
            onSelect = {
                viewModel.dismissFileActions()
                viewModel.toggleSelect(node.path)
            },
            onExtractSingle = { viewModel.extractEntryFromArchive(node) },
            onDownloadFtp = { viewModel.downloadSelectedFtpToOppositePanel(listOf(node.path)) },
            onRename = { viewModel.setPendingRename(node) },
            onCopy = { viewModel.stageClipboard(isCut = false, explicitPaths = listOf(node.path)) },
            onCut = { viewModel.stageClipboard(isCut = true, explicitPaths = listOf(node.path)) },
            onCompress = {
                viewModel.dismissFileActions()
                viewModel.toggleSelect(node.path)
                viewModel.setShowCreateArchive(true)
            },
            onChecksum = { viewModel.openChecksumDialog(node) },
            onProperties = { viewModel.openProperties(node) },
            onDelete = { viewModel.deleteSingleFile(node) }
        )
    }

    // Folder Long-Press Action Sheet
    uiState.pendingFolderActionTarget?.let { folderNode ->
        FolderActionSheet(
            folder = folderNode,
            isBookmarked = preferences.pinnedFolders.contains(folderNode.path),
            inFtpView = activePanel.isBrowsingFtp,
            onDismiss = { viewModel.dismissFolderActions() },
            onOpen = {
                viewModel.dismissFolderActions()
                if (activePanel.isBrowsingFtp) {
                    viewModel.navigateFtpTo(
                        folderNode.path,
                        activeListState.firstVisibleItemIndex,
                        activeListState.firstVisibleItemScrollOffset
                    )
                } else {
                    viewModel.navigateTo(
                        folderNode.path,
                        activeListState.firstVisibleItemIndex,
                        activeListState.firstVisibleItemScrollOffset
                    )
                }
            },
            onToggleBookmark = { viewModel.toggleBookmark(folderNode.path) },
            onSelect = {
                viewModel.dismissFolderActions()
                viewModel.toggleSelect(folderNode.path)
            },
            onRename = {
                viewModel.dismissFolderActions()
                viewModel.setPendingRename(folderNode)
            },
            onCopy = {
                viewModel.dismissFolderActions()
                viewModel.stageClipboard(isCut = false, explicitPaths = listOf(folderNode.path))
            },
            onCut = {
                viewModel.dismissFolderActions()
                viewModel.stageClipboard(isCut = true, explicitPaths = listOf(folderNode.path))
            },
            onCompress = {
                viewModel.dismissFolderActions()
                viewModel.toggleSelect(folderNode.path)
                viewModel.setShowCreateArchive(true)
            },
            onProperties = { viewModel.openProperties(folderNode) },
            onDelete = {
                viewModel.dismissFolderActions()
                viewModel.deleteSingleFile(folderNode)
            }
        )
    }

    if (uiState.showShortcutsDrawer) {
        QuickJumpDrawerSheet(
            locations = viewModel.quickLocations(),
            pinnedFolders = preferences.pinnedFolders,
            ftpProfiles = preferences.ftpProfiles,
            activeFtpProfileId = activePanel.activeFtpProfile?.id,
            currentPath = if (activePanel.isBrowsingFtp) "" else activePanel.currentPath,
            shizukuStatus = shizukuStatus,
            onDismiss = { viewModel.setShowShortcuts(false) },
            onSelectLocation = { viewModel.navigateTo(it) },
            onRemovePinned = { viewModel.removePinnedFolder(it) },
            onConnectFtp = { profile ->
                viewModel.connectToFtpProfile(
                    profile,
                    activeListState.firstVisibleItemIndex,
                    activeListState.firstVisibleItemScrollOffset
                )
            },
            onAddFtp = { viewModel.openAddFtpDialog() },
            onEditFtp = { profile -> viewModel.openEditFtpDialog(profile) },
            onDuplicateFtp = { profile -> viewModel.duplicateFtpProfile(profile) },
            onTestFtp = { profile -> viewModel.testFtpProfile(profile) },
            onDeleteFtp = { profile -> viewModel.deleteFtpProfile(profile) }
        )
    }

    if (uiState.showDiagnosticsSheet) {
        EngineDiagnosticsSheet(
            diagnostics = viewModel.getDiagnostics(),
            preferences = preferences,
            onDismiss = { viewModel.setShowDiagnostics(false) },
            onConnectShizuku = {
                viewModel.shizukuManager.requestPermissionOrReconnect()
            },
            onGrantAllFiles = openAllFilesSettings,
            onToggleFuseBypass = { viewModel.toggleFuseBypass() }
        )
    }

    if (uiState.showSettingsSheet) {
        SettingsSheet(
            preferences = preferences,
            diagnostics = viewModel.getDiagnostics(),
            updateStatus = uiState.appUpdateStatus,
            hasInstallUnknownApps = uiState.hasInstallUnknownAppsAccess,
            onDismiss = { viewModel.setShowSettings(false) },
            onCheckUpdates = { viewModel.checkForAppUpdate(manual = true) },
            onDownloadUpdate = { viewModel.downloadAvailableUpdate() },
            onCancelDownload = { viewModel.cancelUpdateDownload() },
            onInstallDownloadedUpdate = { viewModel.installDownloadedUpdate() },
            onToggleAutoCheckUpdates = { viewModel.toggleAutoCheckUpdates() },
            onToggleIncludePreReleases = { viewModel.toggleIncludePreReleases() },
            onUpdateRepoChanged = { repo -> viewModel.setUpdateRepo(repo) },
            onToggleFuseBypass = { viewModel.toggleFuseBypass() },
            onToggleFloatingUpButton = { viewModel.toggleFloatingUpButton() },
            onDefaultArchiveSettingsChanged = { fmt, lvl ->
                viewModel.setDefaultArchiveSettings(fmt, lvl)
            },
            onOpenDiagnostics = {
                viewModel.setShowSettings(false)
                viewModel.setShowDiagnostics(true)
            },
            onGrantInstallPermission = { openInstallUnknownApps() },
            onOpenChangelog = { release -> viewModel.openUpdateChangelog(release) }
        )
    }

    if (uiState.showCreateFolderDialog) {
        CreateFolderDialog(
            onDismiss = { viewModel.setShowCreateFolder(false) },
            onCreate = { viewModel.createNewFolder(it) }
        )
    }

    uiState.pendingRenameTarget?.let { target ->
        RenameDialog(
            node = target,
            onDismiss = { viewModel.setPendingRename(null) },
            onRename = { viewModel.renameNode(target, it) }
        )
    }

    if (uiState.showCreateArchiveDialog) {
        val sources = if (activePanel.selectedPaths.isNotEmpty()) {
            activePanel.selectedPaths.toList()
        } else {
            activePanel.files.map { it.path }
        }
        val defaultName = if (sources.size == 1) {
            File(sources.first()).nameWithoutExtension.ifEmpty { "archive" }
        } else {
            File(activePanel.currentPath).name.ifEmpty { "archive" }
        }
        CreateArchiveDialog(
            defaultBaseName = defaultName,
            sourceCount = sources.size,
            initialFormat = preferences.defaultFormat,
            initialCompression = preferences.defaultCompression,
            onDismiss = { viewModel.setShowCreateArchive(false) },
            onCompress = { name, format, level ->
                if (sources.isEmpty()) {
                    viewModel.setShowCreateArchive(false)
                    viewModel.showMessage("No files selected to compress")
                } else {
                    viewModel.createArchive(name, format, level, sources)
                }
            }
        )
    }

    uiState.pendingExtractPickDir?.let { (archive, initialDest) ->
        ExtractDestinationDialog(
            archive = archive,
            initialDest = initialDest ?: activePanel.currentPath,
            onDismiss = { viewModel.setPendingExtractPicker(null) },
            onExtract = { dest -> viewModel.startExtractToPath(archive, dest) }
        )
    }

    if (uiState.showDeleteConfirmDialog) {
        DeleteConfirmDialog(
            count = activePanel.selectedPaths.size,
            onDismiss = { viewModel.setShowDeleteConfirm(false) },
            onConfirm = { viewModel.deleteSelectedConfirmed() }
        )
    }

    uiState.pendingArchiveInfo?.let { info ->
        ArchiveInfoDialog(
            info = info,
            onDismiss = { viewModel.dismissArchiveInfo() }
        )
    }

    uiState.pendingPropertiesTarget?.let { target ->
        PropertiesDialog(
            node = target,
            onDismiss = { viewModel.dismissProperties() },
            onOpenChecksums = { viewModel.openChecksumDialog(target) }
        )
    }

    uiState.checksumTargetNode?.let { target ->
        ChecksumDialog(
            node = target,
            isComputing = uiState.isComputingChecksums,
            result = uiState.checksumResult,
            onCopied = { msg -> viewModel.showMessage(msg) },
            onDismiss = { viewModel.dismissChecksumDialog() }
        )
    }

    if (uiState.showBatchRenameDialog) {
        val selectedNodes = remember(activePanel.files, activePanel.selectedPaths) {
            activePanel.files.filter { activePanel.selectedPaths.contains(it.path) }
        }
        val siblingNames = remember(activePanel.files) {
            activePanel.files.map { it.name }.toSet()
        }
        BatchRenameDialog(
            selectedNodes = selectedNodes,
            existingSiblingNames = siblingNames,
            onDismiss = { viewModel.dismissBatchRename() },
            onExecute = { items -> viewModel.executeBatchRename(items) }
        )
    }

    if (uiState.showFtpProfileDialog) {
        FtpProfileDialog(
            initialProfile = uiState.editingFtpProfile,
            onDismiss = { viewModel.dismissFtpDialog() },
            onSave = { profile, connectNow -> viewModel.saveFtpProfile(profile, connectNow) }
        )
    }

    if (uiState.showFirstUsePermissionsDialog) {
        val hasStorageCombined = uiState.hasAllFilesAccess && uiState.hasLegacyStorageAccess
        FirstUsePermissionsDialog(
            hasStorageAccess = hasStorageCombined,
            hasInstallUnknownApps = uiState.hasInstallUnknownAppsAccess,
            shizukuStatus = shizukuStatus,
            onGrantStorage = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !uiState.hasAllFilesAccess) {
                    openAllFilesSettings()
                } else {
                    legacyStorageLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        )
                    )
                }
            },
            onGrantInstallUnknownApps = { openInstallUnknownApps() },
            onGrantShizuku = { viewModel.shizukuManager.requestPermissionOrReconnect() },
            onGrantAll = {
                val queue = buildList {
                    if (!uiState.hasLegacyStorageAccess && Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                        add("LEGACY_STORAGE")
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !uiState.hasAllFilesAccess) {
                        add("ALL_FILES")
                    }
                    if (!uiState.hasInstallUnknownAppsAccess) {
                        add("INSTALL_PACKAGES")
                    }
                    if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                        add("SHIZUKU")
                    }
                }
                permissionStepQueue = queue
                dispatchNextPermissionStep()
            },
            onDismiss = {
                permissionStepQueue = emptyList()
                awaitingSettingsResume = false
                viewModel.dismissFirstUsePermissions()
            }
        )
    }

    uiState.operationProgress?.let { prog ->
        if (!uiState.isProgressMinimized) {
            OperationProgressDialog(
                progress = prog,
                onCancel = { viewModel.cancelActiveOperation() },
                onMinimize = { viewModel.minimizeOperationProgress() }
            )
        }
    }

    uiState.pendingConflictPrompt?.let { prompt ->
        ConflictResolverDialog(
            prompt = prompt,
            onResolve = { action, applyToAll -> viewModel.resolveConflict(action, applyToAll) },
            onCancel = { viewModel.cancelConflict() }
        )
    }

    uiState.changelogSheetRelease?.let { release ->
        UpdateChangelogSheet(
            currentVersion = BuildConfig.VERSION_NAME,
            release = release,
            updateStatus = uiState.appUpdateStatus,
            commits = uiState.changelogCommits,
            compareUrl = uiState.changelogCompareUrl,
            sourceLabel = uiState.changelogSourceLabel,
            isLoadingCommits = uiState.isLoadingChangelog,
            commitsError = uiState.changelogError,
            onRetryCommits = { viewModel.retryLoadChangelog() },
            onDownloadOrInstall = {
                viewModel.downloadAvailableUpdate(release)
                viewModel.closeUpdateChangelog()
            },
            onCancelDownload = { viewModel.cancelUpdateDownload() },
            onLater = {
                viewModel.closeUpdateChangelog()
                viewModel.dismissFloatingUpdatePill()
            },
            onSkipVersion = { viewModel.skipUpdateVersion(release.tagName) },
            onDismiss = { viewModel.closeUpdateChangelog() }
        )
    }

    uiState.pendingDisconnectFtpPanel?.let { (_, profile) ->
        FtpDisconnectConfirmDialog(
            serverLabel = profile.label,
            onConfirmDisconnect = { viewModel.confirmDisconnectFtp() },
            onDismiss = { viewModel.dismissDisconnectFtp() }
        )
    }
}

@Composable
private fun MultiSelectBottomBar(
    selectedCount: Int,
    inArchiveView: Boolean,
    inFtpView: Boolean,
    canDirectUploadToFtp: Boolean,
    onUploadToFtp: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onDownloadFtp: () -> Unit,
    onBatchRename: () -> Unit,
    onDelete: () -> Unit,
    onCompress: () -> Unit,
    onSelectAll: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CharcoalTopBar)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        HorizontalDivider(thickness = 1.dp, color = HairlineDivider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (inFtpView) {
                BottomBarAction(Icons.Filled.Download, "Download", ZArchiverGreen, "bar_ftp_download", onDownloadFtp, Modifier.weight(1f))
                BottomBarAction(Icons.Filled.ContentCopy, "Copy →", TextPrimary, "bar_copy", onCopy, Modifier.weight(1f))
                BottomBarAction(Icons.Filled.ContentCut, "Move →", TextPrimary, "bar_cut", onCut, Modifier.weight(1f))
                if (selectedCount >= 2) {
                    BottomBarAction(
                        Icons.Filled.DriveFileRenameOutline,
                        "Rename",
                        AmberFolder,
                        "bar_batch_rename",
                        onBatchRename,
                        Modifier.weight(1f)
                    )
                }
                BottomBarAction(Icons.Filled.Delete, "Delete", DangerRed, "bar_delete", onDelete, Modifier.weight(1f))
                BottomBarAction(Icons.Filled.SelectAll, "All", AmberFolder, "bar_select_all", onSelectAll, Modifier.weight(1f))
            } else {
                if (canDirectUploadToFtp) {
                    BottomBarAction(
                        Icons.Filled.Upload,
                        "Upload",
                        TextCodeBlue,
                        "bar_upload_ftp",
                        onUploadToFtp,
                        Modifier.weight(1f)
                    )
                }
                BottomBarAction(Icons.Filled.ContentCopy, "Copy →", TextPrimary, "bar_copy", onCopy, Modifier.weight(1f))
                BottomBarAction(Icons.Filled.ContentCut, "Move →", TextPrimary, "bar_cut", onCut, Modifier.weight(1f))
                if (selectedCount >= 2 && !inArchiveView) {
                    BottomBarAction(
                        Icons.Filled.DriveFileRenameOutline,
                        "Rename",
                        AmberFolder,
                        "bar_batch_rename",
                        onBatchRename,
                        Modifier.weight(1f)
                    )
                }
                BottomBarAction(Icons.Filled.Archive, "Compress", ZArchiverGreen, "bar_compress", onCompress, Modifier.weight(1f))
                BottomBarAction(Icons.Filled.Delete, "Delete", DangerRed, "bar_delete", onDelete, Modifier.weight(1f))
                BottomBarAction(Icons.Filled.SelectAll, "All", AmberFolder, "bar_select_all", onSelectAll, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BottomBarAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(color = tint, fontSize = 9.sp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ClipboardPasteBar(
    itemCount: Int,
    isCut: Boolean,
    isUploadingToFtp: Boolean,
    isDownloadingFromFtp: Boolean,
    onCancel: () -> Unit,
    onPaste: () -> Unit
) {
    val actionLabel = when {
        isUploadingToFtp -> "Upload Here"
        isDownloadingFromFtp -> "Download Here"
        isCut -> "Move Here"
        else -> "Paste Here"
    }
    val actionIcon = when {
        isUploadingToFtp -> Icons.Filled.Upload
        isDownloadingFromFtp -> Icons.Filled.Download
        else -> Icons.Filled.ContentPaste
    }
    val statusVerb = when {
        isUploadingToFtp -> if (isCut) "Move to FTP" else "Upload to FTP"
        isDownloadingFromFtp -> "Download"
        isCut -> "Move"
        else -> "Copy"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CharcoalTopBar)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        HorizontalDivider(thickness = 1.dp, color = HairlineDivider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$itemCount item(s) • $statusVerb",
                style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCancel) {
                    Text("Cancel", color = TextSecondary)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ZArchiverGreen)
                        .clickable(onClick = onPaste)
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .testTag("paste_here_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = actionIcon,
                        contentDescription = actionLabel,
                        tint = AmoledBlack,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = AmoledBlack,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun FabMenuOption(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(SurfaceSheet)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(color = TextPrimary)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        SmallFloatingActionButton(
            onClick = onClick,
            containerColor = containerColor,
            contentColor = AmoledBlack,
            shape = CircleShape
        ) {
            Icon(icon, contentDescription = label)
        }
    }
}

@Composable
private fun DoubleDotPathText(
    path: String,
    style: TextStyle,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val fitted = remember(path, style, maxWidthPx) {
            ellipsizePathWithDoubleDot(path, maxWidthPx) { candidate ->
                textMeasurer.measure(
                    text = candidate,
                    style = style,
                    maxLines = 1,
                    softWrap = false
                ).size.width.toFloat()
            }
        }
        Text(
            text = fitted,
            style = style,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Clip
        )
    }
}

internal fun ellipsizePathWithDoubleDot(
    text: String,
    maxWidthPx: Float,
    measureWidth: (String) -> Float
): String {
    if (maxWidthPx <= 0f || text.isEmpty()) return ""
    if (measureWidth(text) <= maxWidthPx) return text
    if (measureWidth("..") > maxWidthPx) return ".."

    val lastSlash = text.lastIndexOf('/')
    if (lastSlash > 0 && lastSlash < text.length - 1) {
        val tail = text.substring(lastSlash)
        if (measureWidth("..$tail") <= maxWidthPx) {
            var lo = 0
            var hi = lastSlash
            var best = 0
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val candidate = text.substring(0, mid) + ".." + tail
                if (measureWidth(candidate) <= maxWidthPx) {
                    best = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            return text.substring(0, best) + ".." + tail
        }
    }

    var lo = 0
    var hi = text.length
    var best = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val candidate = text.take(mid) + ".."
        if (measureWidth(candidate) <= maxWidthPx) {
            best = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return text.take(best) + ".."
}
