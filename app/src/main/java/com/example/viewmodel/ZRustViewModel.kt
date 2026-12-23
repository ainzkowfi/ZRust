package com.example.viewmodel

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.SettingsRepository
import com.example.data.ZRustPreferences
import com.example.engine.BinaryIndexCodec
import com.example.engine.CoreArchiveEngine
import com.example.engine.FtpClientEngine
import com.example.installer.InstallEvent
import com.example.installer.InstallEventBus
import com.example.installer.PackageInstallOutcome
import com.example.installer.PackageInstallerHelper
import com.example.model.ArchiveInfo
import com.example.model.BatchRenamePreviewItem
import com.example.model.CompressionLevel
import com.example.model.ConflictAction
import com.example.model.CreateArchiveFormat
import com.example.model.EngineDiagnostics
import com.example.model.FileChecksums
import com.example.model.FileConflictPrompt
import com.example.model.FileNode
import com.example.model.FtpConnectionState
import com.example.model.FtpProfile
import com.example.model.OpStatus
import com.example.model.OperationProgress
import com.example.model.PanelState
import com.example.model.ScrollRestoreTarget
import com.example.model.ShizukuStatus
import com.example.model.SortField
import com.example.model.StorageEntry
import com.example.nativebridge.NativeEngine
import com.example.shizuku.ShizukuManager
import com.example.ui.TextViewerEncoding
import com.example.ui.TextViewerState
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateStatus
import com.example.update.ChangelogCommit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.nio.charset.Charset
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class ClipboardState(
    val paths: List<String>,
    val isCut: Boolean,
    val sourceFtpProfile: FtpProfile? = null,
    val sourceFtpDirFlags: Map<String, Boolean> = emptyMap()
)

data class QuickLocation(
    val label: String,
    val subtitle: String,
    val path: String
)

private fun defaultPanel2Path(): String {
    val extRoot = Environment.getExternalStorageDirectory().absolutePath
    val dl = File(extRoot, "Download")
    return if (dl.exists() && dl.isDirectory) dl.absolutePath else extRoot
}

data class ZRustUiState(
    val panels: List<PanelState> = listOf(
        PanelState(
            panelIndex = 0,
            currentPath = Environment.getExternalStorageDirectory().absolutePath
        ),
        PanelState(
            panelIndex = 1,
            currentPath = defaultPanel2Path()
        )
    ),
    val activePanelIndex: Int = 0,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val clipboard: ClipboardState? = null,
    val operationProgress: OperationProgress? = null,
    val pendingArchiveActionTarget: FileNode? = null,
    val pendingInstallerActionTarget: FileNode? = null,
    val pendingFolderActionTarget: FileNode? = null,
    val pendingFileActionTarget: FileNode? = null,
    val pendingPropertiesTarget: FileNode? = null,
    val pendingArchiveInfo: ArchiveInfo? = null,
    val pendingPropertiesSha256: String? = null,
    val checksumTargetNode: FileNode? = null,
    val checksumResult: FileChecksums? = null,
    val isComputingChecksums: Boolean = false,
    val showBatchRenameDialog: Boolean = false,
    val showStorageAnalyzer: Boolean = false,
    val analyzerRootPath: String = Environment.getExternalStorageDirectory().absolutePath,
    val analyzerCurrentPath: String = Environment.getExternalStorageDirectory().absolutePath,
    val analyzerEntries: List<StorageEntry> = emptyList(),
    val analyzerTotalBytes: Long = 0L,
    val analyzerTotalFiles: Long = 0L,
    val analyzerDurationMs: Long = 0L,
    val isAnalyzingStorage: Boolean = false,
    val analyzerUsedRustNative: Boolean = false,
    val pendingAnalyzerDeleteEntry: StorageEntry? = null,
    val textViewerState: TextViewerState? = null,
    val showCreateFolderDialog: Boolean = false,
    val showCreateArchiveDialog: Boolean = false,
    val showShortcutsDrawer: Boolean = false,
    val showDeleteConfirmDialog: Boolean = false,
    val showDiagnosticsSheet: Boolean = false,
    val showSettingsSheet: Boolean = false,
    val showFtpProfileDialog: Boolean = false,
    val editingFtpProfile: FtpProfile? = null,
    val needsUnknownSourcesPermission: Boolean = false,
    val pendingExtractPickDir: Pair<FileNode, String?>? = null,
    val pendingRenameTarget: FileNode? = null,
    val hasAllFilesAccess: Boolean = false,
    val hasLegacyStorageAccess: Boolean = true,
    val hasInstallUnknownAppsAccess: Boolean = false,
    val showFirstUsePermissionsDialog: Boolean = false,
    val appUpdateStatus: AppUpdateStatus = AppUpdateStatus.Idle,
    val isProgressMinimized: Boolean = false,
    val pendingConflictPrompt: FileConflictPrompt? = null,
    val floatingUpdateRelease: AppReleaseInfo? = null,
    val changelogSheetRelease: AppReleaseInfo? = null,
    val changelogCommits: List<ChangelogCommit> = emptyList(),
    val changelogCompareUrl: String? = null,
    val changelogSourceLabel: String = "",
    val isLoadingChangelog: Boolean = false,
    val changelogError: String? = null,
    val pendingDisconnectFtpPanel: Pair<Int, FtpProfile>? = null,
    val errorOrStatusMessage: String? = null
) {
    val activePanel: PanelState
        get() = panels.getOrElse(activePanelIndex) { panels.first() }

    val oppositePanel: PanelState
        get() = panels.getOrElse(if (activePanelIndex == 0) 1 else 0) { panels.last() }
}

class ZRustViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val settingsRepo = SettingsRepository(appContext)
    val shizukuManager = ShizukuManager(appContext)

    val preferences: StateFlow<ZRustPreferences> = settingsRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ZRustPreferences()
    )

    val shizukuStatus: StateFlow<ShizukuStatus> = shizukuManager.status

    val panelScrollPositions: List<MutableMap<String, Pair<Int, Int>>> = listOf(
        mutableMapOf(),
        mutableMapOf()
    )

    private val _uiState = MutableStateFlow(ZRustUiState())
    val uiState: StateFlow<ZRustUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null
    private var activeOpJob: Job? = null
    private val highlightJobs = arrayOfNulls<Job>(2)
    private var analyzerJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var changelogJob: Job? = null
    private var cachedChangelogTag: String? = null
    private val updateDownloadCancelled = AtomicBoolean(false)
    private var activeRemoteTextTarget: Triple<Int, FtpProfile, String>? = null
    private var activeTextSourceFile: File? = null
    private var activeTextIsArchiveEntry: Boolean = false
    private var conflictDeferred: CompletableDeferred<Pair<ConflictAction, Boolean>>? = null
    private var batchConflictAction: ConflictAction? = null
    private val transferCancelled = AtomicBoolean(false)
    private val activeFtpSessionIds = mutableSetOf<String>()
    private val updateCooldownMs = 6L * 60L * 60L * 1000L
    private val pendingScrollKeyToRestore = arrayOfNulls<String>(2)
    private val pendingScrollResetOnEmptyKey = booleanArrayOf(false, false)
    private val pendingHighlightPath = arrayOfNulls<String>(2)
    private var scrollRequestSeq: Long = 0L

    init {
        shizukuManager.start()
        refreshPermissionsAndLoadInitial()
        observeInstallEvents()
        evaluateFirstUsePermissionsPrompt()
        scheduleStartupUpdateCheck()
    }

    override fun onCleared() {
        pollingJob?.cancel()
        val idsToClose = synchronized(activeFtpSessionIds) {
            val copy = activeFtpSessionIds.toList()
            activeFtpSessionIds.clear()
            copy
        }
        val svc = shizukuManager.getService()
        Thread({
            idsToClose.forEach { sid ->
                runCatching { svc?.ftpDisconnect(sid) }
                if (NativeEngine.isLoaded) {
                    runCatching { NativeEngine.nativeFtpDisconnect(sid) }
                }
            }
            runCatching { FtpClientEngine.disconnectAll() }
        }, "zrust-ftp-cleanup").start()
        shizukuManager.stop()
        super.onCleared()
    }

    private fun observeInstallEvents() {
        viewModelScope.launch {
            InstallEventBus.events.collect { event ->
                when (event) {
                    is InstallEvent.PendingUserAction -> {
                        runCatching {
                            event.confirmIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            appContext.startActivity(event.confirmIntent)
                        }.onFailure {
                            showMessage("Unable to launch Android package installer UI")
                        }
                    }
                    is InstallEvent.Success -> showMessage(event.message)
                    is InstallEvent.Failure -> showMessage(event.message)
                }
            }
        }
    }

    fun quickLocations(): List<QuickLocation> {
        val extRoot = Environment.getExternalStorageDirectory().absolutePath
        return listOf(
            QuickLocation("Internal Storage", extRoot, extRoot),
            QuickLocation("Download", "$extRoot/Download", "$extRoot/Download"),
            QuickLocation("Root /", "System root filesystem", "/")
        )
    }

    fun setActivePanel(index: Int) {
        val clamped = index.coerceIn(0, 1)
        if (_uiState.value.activePanelIndex != clamped) {
            _uiState.update { it.copy(activePanelIndex = clamped) }
        }
    }

    fun refreshPermissionsAndLoadInitial() {
        val allFiles = checkAllFilesAccess()
        val legacy = checkLegacyStorageAccess()
        val install = checkInstallUnknownAppsAccess()
        _uiState.update {
            it.copy(
                hasAllFilesAccess = allFiles,
                hasLegacyStorageAccess = legacy,
                hasInstallUnknownAppsAccess = install
            )
        }
        reloadPanel(0)
        reloadPanel(1)
    }

    fun refreshPermissionsOnly() {
        val allFiles = checkAllFilesAccess()
        val legacy = checkLegacyStorageAccess()
        val install = checkInstallUnknownAppsAccess()
        shizukuManager.refreshStatus()
        val shizukuNeedsPerm = shizukuStatus.value == ShizukuStatus.PERMISSION_REQUIRED
        val allGranted = allFiles && legacy && install && !shizukuNeedsPerm
        val wasShowingDialog = _uiState.value.showFirstUsePermissionsDialog

        _uiState.update {
            it.copy(
                hasAllFilesAccess = allFiles,
                hasLegacyStorageAccess = legacy,
                hasInstallUnknownAppsAccess = install
            )
        }
        reloadAllPanels()

        if (wasShowingDialog && allGranted) {
            dismissFirstUsePermissions(showGrantedToast = true)
        }
    }

    private fun evaluateFirstUsePermissionsPrompt() {
        viewModelScope.launch {
            val alreadyPrompted = runCatching { settingsRepo.isFirstLaunchPermissionsPrompted() }.getOrDefault(false)
            val allFiles = checkAllFilesAccess()
            val legacy = checkLegacyStorageAccess()
            val install = checkInstallUnknownAppsAccess()
            shizukuManager.refreshStatus()
            val shizukuNeedsPerm = shizukuStatus.value == ShizukuStatus.PERMISSION_REQUIRED
            _uiState.update {
                it.copy(
                    hasAllFilesAccess = allFiles,
                    hasLegacyStorageAccess = legacy,
                    hasInstallUnknownAppsAccess = install,
                    showFirstUsePermissionsDialog = !alreadyPrompted && (!allFiles || !legacy || !install || shizukuNeedsPerm)
                )
            }
        }
    }

    fun dismissFirstUsePermissions(showGrantedToast: Boolean = false) {
        _uiState.update {
            it.copy(
                showFirstUsePermissionsDialog = false,
                errorOrStatusMessage = if (showGrantedToast) "All permissions granted" else it.errorOrStatusMessage
            )
        }
        viewModelScope.launch {
            settingsRepo.setFirstLaunchPermissionsPrompted(true)
        }
    }

    fun checkAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            checkLegacyStorageAccess()
        }
    }

    fun checkLegacyStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            true
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            true
        } else {
            val readOk = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writeOk = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            readOk && writeOk
        }
    }

    fun checkInstallUnknownAppsAccess(): Boolean {
        return PackageInstallerHelper.canRequestPackageInstalls(appContext)
    }

    private fun updatePanel(panelIndex: Int, transform: (PanelState) -> PanelState) {
        _uiState.update { state ->
            val updated = state.panels.map { panel ->
                if (panel.panelIndex == panelIndex) transform(panel) else panel
            }
            state.copy(panels = updated)
        }
    }

    private fun locationKey(panel: PanelState): String {
        return when {
            panel.activeFtpProfile != null -> "ftp://${panel.activeFtpProfile.id}:${panel.ftpCurrentPath}"
            panel.browsingArchivePath != null -> "arc://${panel.browsingArchivePath}/${panel.archiveSubPath}"
            else -> panel.currentPath
        }
    }

    fun consumeScrollRestore(panelIndex: Int, requestId: Long) {
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        if (panel.scrollRestoreTarget?.requestId == requestId) {
            updatePanel(panelIndex) { it.copy(scrollRestoreTarget = null) }
        }
    }

    fun navigateTo(
        path: String,
        saveScrollIndex: Int? = null,
        saveScrollOffset: Int? = null,
        panelIndex: Int = _uiState.value.activePanelIndex
    ) {
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        if (saveScrollIndex != null && saveScrollOffset != null) {
            panelScrollPositions[panelIndex][locationKey(panel)] = saveScrollIndex to saveScrollOffset
        }
        pendingScrollKeyToRestore[panelIndex] = path
        pendingScrollResetOnEmptyKey[panelIndex] = true
        pendingHighlightPath[panelIndex] = null
        updatePanel(panelIndex) {
            it.copy(
                currentPath = path,
                browsingArchivePath = null,
                archiveSubPath = "",
                activeFtpProfile = null,
                ftpCurrentPath = "/",
                ftpNeedsLogin = false,
                ftpError = null,
                selectedPaths = emptySet()
            )
        }
        _uiState.update { it.copy(showShortcutsDrawer = false) }
        reloadPanel(panelIndex)
    }

    fun openAddFtpDialog() {
        _uiState.update {
            it.copy(
                showShortcutsDrawer = false,
                showFtpProfileDialog = true,
                editingFtpProfile = null
            )
        }
    }

    fun openEditFtpDialog(profile: FtpProfile) {
        _uiState.update {
            it.copy(
                showShortcutsDrawer = false,
                showFtpProfileDialog = true,
                editingFtpProfile = profile
            )
        }
    }

    fun dismissFtpDialog() {
        _uiState.update { it.copy(showFtpProfileDialog = false, editingFtpProfile = null) }
    }

    fun saveFtpProfile(profile: FtpProfile, connectNow: Boolean) {
        val targetPanel = _uiState.value.activePanelIndex
        _uiState.update { it.copy(showFtpProfileDialog = false, editingFtpProfile = null) }
        viewModelScope.launch {
            settingsRepo.saveFtpProfile(profile)
            if (connectNow) {
                connectToFtpProfile(profile, panelIndex = targetPanel)
            } else {
                _uiState.update { st ->
                    val updatedPanels = st.panels.map { p ->
                        if (p.activeFtpProfile?.id == profile.id) p.copy(activeFtpProfile = profile) else p
                    }
                    st.copy(
                        panels = updatedPanels,
                        errorOrStatusMessage = "Saved FTP profile \"${profile.label}\""
                    )
                }
            }
        }
    }

    fun deleteFtpProfile(profile: FtpProfile) {
        viewModelScope.launch {
            settingsRepo.deleteFtpProfile(profile.id)
            var disconnectedAny = false
            _uiState.value.panels.forEach { panel ->
                if (panel.activeFtpProfile?.id == profile.id) {
                    disconnectFtp(panel.panelIndex)
                    disconnectedAny = true
                }
            }
            if (!disconnectedAny) {
                showMessage("Deleted FTP profile \"${profile.label}\"")
            }
        }
    }

    fun duplicateFtpProfile(profile: FtpProfile) {
        viewModelScope.launch {
            val copy = profile.copy(
                id = UUID.randomUUID().toString(),
                label = "${profile.label} (Copy)"
            )
            settingsRepo.saveFtpProfile(copy)
            showMessage("Duplicated FTP server as \"${copy.label}\"")
        }
    }

    fun testFtpProfile(profile: FtpProfile) {
        if (profile.useFtps) {
            showMessage(FtpClientEngine.FTPS_UNSUPPORTED_ERROR)
            return
        }
        viewModelScope.launch {
            showMessage("Testing connection to ${profile.label}...")
            val res = withContext(Dispatchers.IO) {
                val sid = "test_${UUID.randomUUID()}"
                val nativeOrIpc = if (shizukuManager.getService() != null || NativeEngine.isLoaded) {
                    val out = ftpConnectSession(profile, sid)
                    ftpDisconnectSession(sid)
                    out
                } else {
                    null
                }
                if (nativeOrIpc != null) {
                    if (nativeOrIpc == "OK") Result.success("Connected to ${profile.host}:${profile.port}")
                    else Result.failure(IllegalStateException(nativeOrIpc.removePrefix("ERROR:").trim()))
                } else {
                    FtpClientEngine.testConnection(
                        host = profile.host,
                        port = profile.port,
                        user = profile.username,
                        pass = profile.password,
                        initialPath = profile.initialPath,
                        passiveMode = profile.passiveMode,
                        useFtps = profile.useFtps
                    )
                }
            }
            res.onSuccess { msg ->
                showMessage("OK: $msg")
            }.onFailure { err ->
                showMessage("Test failed: ${err.message ?: "Unable to connect"}")
            }
        }
    }

    fun connectToFtpProfile(
        profile: FtpProfile,
        saveScrollIndex: Int? = null,
        saveScrollOffset: Int? = null,
        panelIndex: Int = _uiState.value.activePanelIndex
    ) {
        if (profile.useFtps) {
            showMessage(FtpClientEngine.FTPS_UNSUPPORTED_ERROR)
            return
        }
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        if (saveScrollIndex != null && saveScrollOffset != null) {
            panelScrollPositions[panelIndex][locationKey(panel)] = saveScrollIndex to saveScrollOffset
        }
        val cleanInitial = profile.initialPath.trim().ifEmpty { "/" }.let {
            if (it.startsWith("/")) it else "/$it"
        }
        pendingScrollKeyToRestore[panelIndex] = "ftp://${profile.id}:$cleanInitial"
        pendingScrollResetOnEmptyKey[panelIndex] = true
        pendingHighlightPath[panelIndex] = null
        updatePanel(panelIndex) {
            it.copy(
                activeFtpProfile = profile,
                ftpCurrentPath = cleanInitial,
                ftpNeedsLogin = false,
                ftpConnectionState = FtpConnectionState.CONNECTING,
                ftpError = null,
                browsingArchivePath = null,
                archiveSubPath = "",
                selectedPaths = emptySet()
            )
        }
        _uiState.update { it.copy(showShortcutsDrawer = false) }
        reloadPanel(panelIndex, establishSession = true)
    }

    fun connectPanelWithCredentials(panelIndex: Int, updatedProfile: FtpProfile) {
        if (updatedProfile.useFtps) {
            updatePanel(panelIndex) {
                it.copy(
                    ftpNeedsLogin = true,
                    ftpConnectionState = FtpConnectionState.DISCONNECTED,
                    ftpError = FtpClientEngine.FTPS_UNSUPPORTED_ERROR
                )
            }
            return
        }
        viewModelScope.launch {
            settingsRepo.saveFtpProfile(updatedProfile)
            val cleanPath = updatedProfile.initialPath.trim().ifEmpty { "/" }.let {
                if (it.startsWith("/")) it else "/$it"
            }
            pendingScrollKeyToRestore[panelIndex] = "ftp://${updatedProfile.id}:$cleanPath"
            pendingScrollResetOnEmptyKey[panelIndex] = true
            pendingHighlightPath[panelIndex] = null
            updatePanel(panelIndex) {
                it.copy(
                    activeFtpProfile = updatedProfile,
                    ftpCurrentPath = cleanPath,
                    ftpNeedsLogin = false,
                    ftpConnectionState = FtpConnectionState.CONNECTING,
                    ftpError = null,
                    selectedPaths = emptySet()
                )
            }
            reloadPanel(panelIndex, establishSession = true)
        }
    }

    fun openPanelFtpLoginView(panelIndex: Int = _uiState.value.activePanelIndex) {
        updatePanel(panelIndex) {
            it.copy(
                ftpNeedsLogin = true,
                ftpConnectionState = FtpConnectionState.DISCONNECTED,
                ftpError = null,
                selectedPaths = emptySet()
            )
        }
    }

    fun navigateFtpTo(
        remotePath: String,
        saveScrollIndex: Int? = null,
        saveScrollOffset: Int? = null,
        panelIndex: Int = _uiState.value.activePanelIndex
    ) {
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        val profile = panel.activeFtpProfile ?: return
        if (saveScrollIndex != null && saveScrollOffset != null) {
            panelScrollPositions[panelIndex][locationKey(panel)] = saveScrollIndex to saveScrollOffset
        }
        val cleanPath = remotePath.trim().ifEmpty { "/" }.let {
            if (it.startsWith("/")) it else "/$it"
        }
        pendingScrollKeyToRestore[panelIndex] = "ftp://${profile.id}:$cleanPath"
        pendingScrollResetOnEmptyKey[panelIndex] = true
        pendingHighlightPath[panelIndex] = null
        updatePanel(panelIndex) {
            it.copy(
                ftpCurrentPath = cleanPath,
                ftpNeedsLogin = false,
                ftpError = null,
                selectedPaths = emptySet()
            )
        }
        reloadPanel(panelIndex)
    }

    fun requestDisconnectFtpConfirmation(panelIndex: Int = _uiState.value.activePanelIndex) {
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        val profile = panel.activeFtpProfile ?: return
        _uiState.update { it.copy(pendingDisconnectFtpPanel = panelIndex to profile) }
    }

    fun dismissDisconnectFtp() {
        _uiState.update { it.copy(pendingDisconnectFtpPanel = null) }
    }

    fun confirmDisconnectFtp() {
        val pending = _uiState.value.pendingDisconnectFtpPanel ?: return
        _uiState.update { it.copy(pendingDisconnectFtpPanel = null) }
        disconnectFtp(pending.first)
    }

    fun disconnectFtp(panelIndex: Int = _uiState.value.activePanelIndex) {
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        val profile = panel.activeFtpProfile ?: return
        val otherPanelStillUsing = _uiState.value.panels.any {
            it.panelIndex != panelIndex && it.activeFtpProfile?.id == profile.id
        }
        if (!otherPanelStillUsing) {
            viewModelScope.launch(Dispatchers.IO) {
                ftpDisconnectSession(profile.id)
            }
        }
        pendingScrollKeyToRestore[panelIndex] = panel.currentPath
        pendingScrollResetOnEmptyKey[panelIndex] = true
        pendingHighlightPath[panelIndex] = null
        updatePanel(panelIndex) {
            it.copy(
                activeFtpProfile = null,
                ftpCurrentPath = "/",
                ftpNeedsLogin = false,
                ftpConnectionState = FtpConnectionState.DISCONNECTED,
                ftpError = null,
                selectedPaths = emptySet()
            )
        }
        _uiState.update {
            it.copy(
                pendingFileActionTarget = null,
                pendingFolderActionTarget = null,
                pendingDisconnectFtpPanel = null
            )
        }
        reloadPanel(panelIndex)
    }

    fun openArchiveView(
        archiveNode: FileNode,
        saveScrollIndex: Int? = null,
        saveScrollOffset: Int? = null,
        panelIndex: Int = _uiState.value.activePanelIndex
    ) {
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        if (saveScrollIndex != null && saveScrollOffset != null) {
            panelScrollPositions[panelIndex][locationKey(panel)] = saveScrollIndex to saveScrollOffset
        }
        pendingScrollKeyToRestore[panelIndex] = "arc://${archiveNode.path}/"
        pendingScrollResetOnEmptyKey[panelIndex] = true
        pendingHighlightPath[panelIndex] = null
        updatePanel(panelIndex) {
            it.copy(
                browsingArchivePath = archiveNode.path,
                archiveSubPath = "",
                selectedPaths = emptySet()
            )
        }
        _uiState.update {
            it.copy(pendingArchiveActionTarget = null, pendingInstallerActionTarget = null)
        }
        reloadPanel(panelIndex)
    }

    fun navigateArchiveSubPath(
        subPath: String,
        panelIndex: Int = _uiState.value.activePanelIndex
    ) {
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        val arcPath = panel.browsingArchivePath ?: return
        val cleanSub = subPath.trim('/')
        pendingScrollKeyToRestore[panelIndex] = "arc://$arcPath/$cleanSub"
        pendingScrollResetOnEmptyKey[panelIndex] = true
        pendingHighlightPath[panelIndex] = null
        updatePanel(panelIndex) {
            it.copy(archiveSubPath = cleanSub, selectedPaths = emptySet())
        }
        reloadPanel(panelIndex)
    }

    fun navigateUp(panelIndex: Int = _uiState.value.activePanelIndex): Boolean {
        val state = _uiState.value
        if (state.textViewerState != null) {
            closeTextViewer()
            return true
        }
        val panel = state.panels.getOrNull(panelIndex) ?: return false
        if (panel.selectedPaths.isNotEmpty()) {
            updatePanel(panelIndex) { it.copy(selectedPaths = emptySet()) }
            return true
        }
        val ftpProfile = panel.activeFtpProfile
        if (ftpProfile != null) {
            if (panel.ftpNeedsLogin) {
                disconnectFtp(panelIndex)
                return true
            }
            val curRemote = panel.ftpCurrentPath.trimEnd('/').ifEmpty { "/" }
            if (curRemote != "/") {
                val parentRemote = FtpClientEngine.parentRemotePath(curRemote)
                pendingScrollKeyToRestore[panelIndex] = "ftp://${ftpProfile.id}:$parentRemote"
                pendingScrollResetOnEmptyKey[panelIndex] = true
                pendingHighlightPath[panelIndex] = curRemote
                updatePanel(panelIndex) {
                    it.copy(ftpCurrentPath = parentRemote, selectedPaths = emptySet())
                }
                reloadPanel(panelIndex)
            } else {
                disconnectFtp(panelIndex)
            }
            return true
        }

        val arcPath = panel.browsingArchivePath
        if (arcPath != null) {
            if (panel.archiveSubPath.isNotEmpty()) {
                val exitedSubPath = panel.archiveSubPath
                val parentSub = panel.archiveSubPath.substringBeforeLast('/', "")
                pendingScrollKeyToRestore[panelIndex] = "arc://$arcPath/$parentSub"
                pendingScrollResetOnEmptyKey[panelIndex] = true
                pendingHighlightPath[panelIndex] = exitedSubPath
                updatePanel(panelIndex) { it.copy(archiveSubPath = parentSub, selectedPaths = emptySet()) }
                reloadPanel(panelIndex)
            } else {
                pendingScrollKeyToRestore[panelIndex] = panel.currentPath
                pendingScrollResetOnEmptyKey[panelIndex] = true
                pendingHighlightPath[panelIndex] = arcPath
                updatePanel(panelIndex) {
                    it.copy(
                        browsingArchivePath = null,
                        archiveSubPath = "",
                        selectedPaths = emptySet()
                    )
                }
                reloadPanel(panelIndex)
            }
            return true
        }

        val current = panel.currentPath
        if (current == "/") return false
        val parent = File(current).parent ?: "/"
        pendingScrollKeyToRestore[panelIndex] = parent
        pendingScrollResetOnEmptyKey[panelIndex] = true
        pendingHighlightPath[panelIndex] = current
        updatePanel(panelIndex) {
            it.copy(
                currentPath = parent,
                browsingArchivePath = null,
                archiveSubPath = "",
                selectedPaths = emptySet()
            )
        }
        _uiState.update { it.copy(showShortcutsDrawer = false) }
        reloadPanel(panelIndex)
        return true
    }

    fun onRowPrimaryClick(
        panelIndex: Int,
        node: FileNode,
        saveScrollIndex: Int? = null,
        saveScrollOffset: Int? = null
    ) {
        setActivePanel(panelIndex)
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        if (panel.selectedPaths.isNotEmpty()) {
            toggleSelect(node.path, panelIndex)
            return
        }

        if (panel.activeFtpProfile != null) {
            when {
                node.isDirectory -> navigateFtpTo(node.path, saveScrollIndex, saveScrollOffset, panelIndex)
                node.isTextDocument -> openAsText(node, panelIndex)
                else -> _uiState.update {
                    it.copy(pendingFileActionTarget = node, pendingPropertiesSha256 = null)
                }
            }
            return
        }

        if (panel.browsingArchivePath != null) {
            if (node.isDirectory) {
                if (saveScrollIndex != null && saveScrollOffset != null) {
                    panelScrollPositions[panelIndex][locationKey(panel)] = saveScrollIndex to saveScrollOffset
                }
                pendingScrollKeyToRestore[panelIndex] = "arc://${panel.browsingArchivePath}/${node.path}"
                pendingScrollResetOnEmptyKey[panelIndex] = true
                pendingHighlightPath[panelIndex] = null
                updatePanel(panelIndex) { it.copy(archiveSubPath = node.path, selectedPaths = emptySet()) }
                reloadPanel(panelIndex)
            } else if (node.isTextDocument) {
                openAsText(node, panelIndex)
            } else {
                _uiState.update { it.copy(pendingFileActionTarget = node) }
            }
            return
        }

        when {
            node.isDirectory -> navigateTo(node.path, saveScrollIndex, saveScrollOffset, panelIndex)
            node.isInstallerPackage -> {
                if (saveScrollIndex != null && saveScrollOffset != null) {
                    panelScrollPositions[panelIndex][locationKey(panel)] = saveScrollIndex to saveScrollOffset
                }
                _uiState.update { it.copy(pendingInstallerActionTarget = node) }
            }
            node.isArchive -> {
                if (saveScrollIndex != null && saveScrollOffset != null) {
                    panelScrollPositions[panelIndex][locationKey(panel)] = saveScrollIndex to saveScrollOffset
                }
                _uiState.update { it.copy(pendingArchiveActionTarget = node) }
            }
            node.isTextDocument -> openAsText(node, panelIndex)
            else -> _uiState.update {
                it.copy(pendingFileActionTarget = node, pendingPropertiesSha256 = null)
            }
        }
    }

    fun onRowLongClick(panelIndex: Int, node: FileNode) {
        setActivePanel(panelIndex)
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        if (panel.browsingArchivePath == null && panel.selectedPaths.isEmpty()) {
            if (node.isDirectory) {
                _uiState.update { it.copy(pendingFolderActionTarget = node) }
            } else {
                _uiState.update { it.copy(pendingFileActionTarget = node, pendingPropertiesSha256 = null) }
            }
        } else {
            toggleSelect(node.path, panelIndex)
        }
    }

    fun toggleSelect(path: String, panelIndex: Int = _uiState.value.activePanelIndex) {
        updatePanel(panelIndex) { panel ->
            val next = panel.selectedPaths.toMutableSet()
            if (!next.add(path)) next.remove(path)
            panel.copy(selectedPaths = next)
        }
    }

    fun selectAll(panelIndex: Int = _uiState.value.activePanelIndex) {
        updatePanel(panelIndex) { panel ->
            val all = panel.files.map { it.path }.toSet()
            panel.copy(selectedPaths = all)
        }
    }

    fun clearSelection(panelIndex: Int = _uiState.value.activePanelIndex) {
        updatePanel(panelIndex) { it.copy(selectedPaths = emptySet()) }
    }

    fun toggleBookmark(folderPath: String) {
        val isPinned = preferences.value.pinnedFolders.contains(folderPath)
        _uiState.update { it.copy(pendingFolderActionTarget = null) }
        viewModelScope.launch {
            if (isPinned) {
                settingsRepo.unpinFolder(folderPath)
                showMessage("Removed bookmark: ${File(folderPath).name.ifEmpty { folderPath }}")
            } else {
                settingsRepo.pinFolder(folderPath)
                showMessage("Added bookmark: ${File(folderPath).name.ifEmpty { folderPath }}")
            }
        }
    }

    fun removePinnedFolder(path: String) {
        viewModelScope.launch {
            settingsRepo.unpinFolder(path)
        }
    }

    fun reloadAllPanels() {
        reloadPanel(0)
        reloadPanel(1)
    }

    fun reloadCurrent() {
        reloadPanel(_uiState.value.activePanelIndex)
    }

    fun reloadPanel(panelIndex: Int, establishSession: Boolean = false) {
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        if (panel.isBrowsingFtp && panel.ftpNeedsLogin) {
            updatePanel(panelIndex) {
                it.copy(isLoading = false, ftpConnectionState = FtpConnectionState.DISCONNECTED)
            }
            return
        }
        val prefs = preferences.value
        val fuseBypass = prefs.fuseBypassEnabled && shizukuStatus.value == ShizukuStatus.ACTIVE_PRIVILEGED

        viewModelScope.launch {
            updatePanel(panelIndex) {
                val nextConnState = if (it.activeFtpProfile != null) {
                    if (establishSession || it.ftpConnectionState == FtpConnectionState.DISCONNECTED) {
                        FtpConnectionState.CONNECTING
                    } else if (it.ftpConnectionState == FtpConnectionState.CONNECTED) {
                        it.ftpConnectionState
                    } else {
                        FtpConnectionState.RECONNECTING
                    }
                } else {
                    FtpConnectionState.DISCONNECTED
                }
                it.copy(isLoading = true, ftpError = null, ftpConnectionState = nextConnState)
            }
            var ftpError: String? = null
            val result = withContext(Dispatchers.IO) {
                val indexFile = resolveIndexFile(panelIndex)
                val service = shizukuManager.getService()
                val ftpProfile = panel.activeFtpProfile
                val outPath = when {
                    ftpProfile != null -> {
                        if (ftpProfile.useFtps) {
                            ftpError = FtpClientEngine.FTPS_UNSUPPORTED_ERROR
                            null
                        } else {
                            if (establishSession) {
                                val connOut = ftpConnectSession(ftpProfile, ftpProfile.id)
                                if (connOut.startsWith("ERROR:")) {
                                    ftpError = connOut.removePrefix("ERROR:").trim().ifEmpty { "FTP connection failed" }
                                    null
                                } else {
                                    val ftpOut = ftpListRaw(ftpProfile, panel.ftpCurrentPath, indexFile)
                                    if (ftpOut.startsWith("ERROR:")) {
                                        ftpError = ftpOut.removePrefix("ERROR:").trim().ifEmpty { "FTP listing failed" }
                                        null
                                    } else {
                                        ftpOut
                                    }
                                }
                            } else {
                                val ftpOut = ftpListRaw(ftpProfile, panel.ftpCurrentPath, indexFile)
                                if (ftpOut.startsWith("ERROR:")) {
                                    ftpError = ftpOut.removePrefix("ERROR:").trim().ifEmpty { "FTP connection failed" }
                                    null
                                } else {
                                    ftpOut
                                }
                            }
                        }
                    }
                    panel.browsingArchivePath != null -> {
                        if (service != null) {
                            runCatching {
                                service.listArchive(
                                    panel.browsingArchivePath,
                                    panel.archiveSubPath,
                                    indexFile.absolutePath,
                                    fuseBypass
                                )
                            }.getOrElse {
                                CoreArchiveEngine.listArchiveToBin(
                                    panel.browsingArchivePath,
                                    panel.archiveSubPath,
                                    indexFile.absolutePath,
                                    fuseBypass
                                )
                            }
                        } else {
                            CoreArchiveEngine.listArchiveToBin(
                                panel.browsingArchivePath,
                                panel.archiveSubPath,
                                indexFile.absolutePath,
                                fuseBypass
                            )
                        }
                    }
                    else -> {
                        // Hidden files (.*) are ALWAYS visible
                        if (service != null) {
                            runCatching {
                                service.listDirectory(
                                    panel.currentPath,
                                    indexFile.absolutePath,
                                    fuseBypass,
                                    true
                                )
                            }.getOrElse {
                                CoreArchiveEngine.listDirectoryToBin(
                                    panel.currentPath,
                                    indexFile.absolutePath,
                                    fuseBypass,
                                    true
                                )
                            }
                        } else {
                            CoreArchiveEngine.listDirectoryToBin(
                                panel.currentPath,
                                indexFile.absolutePath,
                                fuseBypass,
                                true
                            )
                        }
                    }
                }

                if (outPath == null) {
                    Triple(emptyList(), "", 0L)
                } else {
                    val outFile = File(outPath)
                    val parsed = BinaryIndexCodec.readIndexMapped(outFile)
                    val sorted = sortNodes(parsed, prefs.sortField, prefs.sortAscending)
                    Triple(sorted, outFile.absolutePath, outFile.length())
                }
            }

            val restoreKey = pendingScrollKeyToRestore[panelIndex]
            val resetIfMissing = pendingScrollResetOnEmptyKey[panelIndex]
            val highlightTarget = pendingHighlightPath[panelIndex]
            pendingScrollKeyToRestore[panelIndex] = null
            pendingScrollResetOnEmptyKey[panelIndex] = false
            pendingHighlightPath[panelIndex] = null

            val savedPair = restoreKey?.let { panelScrollPositions[panelIndex][it] }
            val nextScrollRestore = when {
                savedPair != null -> ScrollRestoreTarget(++scrollRequestSeq, savedPair.first, savedPair.second)
                resetIfMissing -> ScrollRestoreTarget(++scrollRequestSeq, 0, 0)
                else -> null
            }

            updatePanel(panelIndex) {
                val enterLogin = it.activeFtpProfile != null && ftpError != null
                val nextConnState = when {
                    it.activeFtpProfile == null -> FtpConnectionState.DISCONNECTED
                    ftpError != null -> FtpConnectionState.DISCONNECTED
                    else -> FtpConnectionState.CONNECTED
                }
                it.copy(
                    files = if (enterLogin) emptyList() else result.first,
                    isLoading = false,
                    ftpNeedsLogin = enterLogin,
                    ftpConnectionState = nextConnState,
                    ftpError = ftpError,
                    lastIndexPath = result.second,
                    lastIndexSizeBytes = result.third,
                    lastIndexEntries = result.first.size,
                    scrollRestoreTarget = nextScrollRestore,
                    highlightedPath = highlightTarget
                )
            }
            if (ftpError != null) {
                showMessage(ftpError!!)
            }

            if (highlightTarget != null) {
                highlightJobs[panelIndex]?.cancel()
                highlightJobs[panelIndex] = viewModelScope.launch {
                    delay(600L)
                    updatePanel(panelIndex) { st ->
                        if (st.highlightedPath == highlightTarget) st.copy(highlightedPath = null) else st
                    }
                }
            }
        }
    }

    fun setSearchActive(active: Boolean) {
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (!active) "" else it.searchQuery
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSort(field: SortField) {
        viewModelScope.launch {
            val cur = preferences.value
            val asc = if (cur.sortField == field) !cur.sortAscending else true
            settingsRepo.setSort(field, asc)
            _uiState.update { state ->
                val updatedPanels = state.panels.map { p ->
                    p.copy(files = sortNodes(p.files, field, asc))
                }
                state.copy(panels = updatedPanels)
            }
        }
    }

    fun toggleFuseBypass() {
        viewModelScope.launch {
            settingsRepo.setFuseBypass(!preferences.value.fuseBypassEnabled)
            reloadAllPanels()
        }
    }

    fun createNewFolder(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val panelIndex = _uiState.value.activePanelIndex
        val panel = _uiState.value.panels[panelIndex]
        val ftpProfile = panel.activeFtpProfile
        if (ftpProfile != null) {
            val remoteTarget = FtpClientEngine.joinRemotePath(panel.ftpCurrentPath, clean)
            viewModelScope.launch {
                val ok = withContext(Dispatchers.IO) { ftpMkdirSingle(ftpProfile, remoteTarget) }
                _uiState.update {
                    it.copy(
                        showCreateFolderDialog = false,
                        errorOrStatusMessage = if (ok) "Created remote folder \"$clean\"" else "Failed to create folder on ${ftpProfile.label}"
                    )
                }
                reloadPanel(panelIndex)
            }
            return
        }

        val parent = panel.currentPath
        val target = if (parent.endsWith("/")) "$parent$clean" else "$parent/$clean"
        val fuseBypass = isFuseBypassActive()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                shizukuManager.getService()?.let {
                    runCatching { it.createDirectory(target, fuseBypass) }.getOrNull()
                } ?: CoreArchiveEngine.createDirectory(target, fuseBypass)
            }
            _uiState.update {
                it.copy(
                    showCreateFolderDialog = false,
                    errorOrStatusMessage = if (ok) "Created folder \"$clean\"" else "Failed to create folder (check permissions)"
                )
            }
            reloadAllPanels()
        }
    }

    fun renameNode(node: FileNode, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty() || clean == node.name) {
            _uiState.update { it.copy(pendingRenameTarget = null) }
            return
        }
        val panelIndex = _uiState.value.activePanelIndex
        val panel = _uiState.value.panels[panelIndex]
        val ftpProfile = panel.activeFtpProfile
        if (ftpProfile != null) {
            val parent = FtpClientEngine.parentRemotePath(node.path)
            val target = FtpClientEngine.joinRemotePath(parent, clean)
            viewModelScope.launch {
                val ok = withContext(Dispatchers.IO) { ftpRenameSingle(ftpProfile, node.path, target) }
                _uiState.update {
                    it.copy(
                        pendingRenameTarget = null,
                        pendingFileActionTarget = null,
                        errorOrStatusMessage = if (ok) "Renamed to $clean" else "Remote rename failed"
                    )
                }
                reloadPanel(panelIndex)
            }
            return
        }

        val parent = File(node.path).parent ?: panel.currentPath
        val target = if (parent.endsWith("/")) "$parent$clean" else "$parent/$clean"
        val fuseBypass = isFuseBypassActive()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                shizukuManager.getService()?.let {
                    runCatching { it.renamePath(node.path, target, fuseBypass) }.getOrNull()
                } ?: CoreArchiveEngine.renamePath(node.path, target, fuseBypass)
            }
            _uiState.update {
                it.copy(
                    pendingRenameTarget = null,
                    pendingFileActionTarget = null,
                    errorOrStatusMessage = if (ok) "Renamed to $clean" else "Rename failed"
                )
            }
            reloadAllPanels()
        }
    }

    fun stageClipboard(isCut: Boolean, explicitPaths: List<String>? = null) {
        val panelIndex = _uiState.value.activePanelIndex
        val panel = _uiState.value.panels[panelIndex]
        val paths = explicitPaths ?: panel.selectedPaths.toList()
        if (paths.isEmpty()) return
        val ftpProfile = panel.activeFtpProfile
        val dirFlags = if (ftpProfile != null) {
            val byPath = panel.files.associateBy { it.path }
            paths.associateWith { byPath[it]?.isDirectory == true }
        } else {
            emptyMap()
        }
        updatePanel(panelIndex) { it.copy(selectedPaths = emptySet()) }
        _uiState.update {
            it.copy(
                clipboard = ClipboardState(
                    paths = paths,
                    isCut = isCut,
                    sourceFtpProfile = ftpProfile,
                    sourceFtpDirFlags = dirFlags
                ),
                pendingFileActionTarget = null,
                errorOrStatusMessage = when {
                    ftpProfile != null -> "${paths.size} remote item(s) ready to ${if (isCut) "move" else "copy"}"
                    else -> "${paths.size} item(s) ready to ${if (isCut) "move" else "copy"}"
                }
            )
        }
    }

    fun cancelClipboard() {
        _uiState.update { it.copy(clipboard = null) }
    }

    fun minimizeOperationProgress() {
        _uiState.update { it.copy(isProgressMinimized = true) }
    }

    fun expandOperationProgress() {
        _uiState.update { it.copy(isProgressMinimized = false) }
    }

    fun resolveConflict(action: ConflictAction, applyToAll: Boolean) {
        if (applyToAll) {
            batchConflictAction = action
        }
        val d = conflictDeferred
        conflictDeferred = null
        _uiState.update { it.copy(pendingConflictPrompt = null) }
        d?.complete(action to applyToAll)
    }

    fun cancelConflict() {
        transferCancelled.set(true)
        val d = conflictDeferred
        conflictDeferred = null
        _uiState.update { it.copy(pendingConflictPrompt = null) }
        d?.cancel()
    }

    private suspend fun resolveConflictIfNeeded(
        srcFile: File,
        destFile: File
    ): Pair<Boolean, File?> {
        if (!destFile.exists()) return true to destFile
        if (transferCancelled.get()) return false to null

        val srcSize = srcFile.length()
        val dstSize = destFile.length()
        val srcMod = srcFile.lastModified()
        val dstMod = destFile.lastModified()

        var action = batchConflictAction
        if (action == null) {
            val (srcCrc, dstCrc) = if (srcSize == dstSize && srcSize > 0L) {
                withContext(Dispatchers.IO) {
                    val s = parseCrc32Hex(CoreArchiveEngine.computeChecksums(srcFile.absolutePath, false))
                    val d = parseCrc32Hex(CoreArchiveEngine.computeChecksums(destFile.absolutePath, false))
                    s to d
                }
            } else {
                null to null
            }

            val deferred = CompletableDeferred<Pair<ConflictAction, Boolean>>()
            conflictDeferred = deferred
            _uiState.update {
                it.copy(
                    pendingConflictPrompt = FileConflictPrompt(
                        fileName = destFile.name,
                        sourceSize = srcSize,
                        destSize = dstSize,
                        sourceModMs = srcMod,
                        destModMs = dstMod,
                        sourceCrcHex = srcCrc,
                        destCrcHex = dstCrc
                    )
                )
            }
            val decision = try {
                deferred.await()
            } catch (_: Throwable) {
                return false to null
            }
            action = decision.first
        }

        return when (action) {
            ConflictAction.OVERWRITE -> true to destFile
            ConflictAction.OVERWRITE_OLDER -> {
                if (srcMod > dstMod) true to destFile else true to null
            }
            ConflictAction.SKIP_IDENTICAL -> {
                if (srcSize == dstSize) true to null else true to destFile
            }
            ConflictAction.AUTO_RENAME -> {
                true to generateUniqueDestFile(destFile)
            }
        }
    }

    private fun parseCrc32Hex(checksumOut: String): String? {
        if (checksumOut.isBlank() || checksumOut.startsWith("ERROR:")) return null
        return checksumOut.split('|').firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun generateUniqueDestFile(target: File): File {
        val parent = target.parentFile ?: return target
        val base = target.nameWithoutExtension
        val ext = target.extension
        var counter = 1
        while (counter < 10_000) {
            val candidateName = if (ext.isEmpty()) "${base}_($counter)" else "${base}_($counter).$ext"
            val candidate = File(parent, candidateName)
            if (!candidate.exists()) return candidate
            counter++
        }
        return File(parent, "${base}_${System.currentTimeMillis()}${if (ext.isEmpty()) "" else ".$ext"}")
    }

    private fun isSameFtpServer(a: FtpProfile, b: FtpProfile): Boolean {
        return a.host.equals(b.host, ignoreCase = true) &&
            a.port == b.port &&
            a.username == b.username
    }

    fun pasteClipboardHere() {
        val state = _uiState.value
        val clip = state.clipboard ?: return
        val destPanel = state.activePanel
        val destFtp = if (destPanel.isFtpConnected) destPanel.activeFtpProfile else null
        val srcFtp = clip.sourceFtpProfile
        val fuseBypass = isFuseBypassActive()

        // Case 1: Remote FTP -> Local active panel
        if (srcFtp != null && destFtp == null) {
            val destLocalDir = destPanel.currentPath
            launchTrackedOperation(
                title = "Downloading from ${srcFtp.label}",
                detail = "To $destLocalDir",
                fuseBypassed = fuseBypass
            ) {
                var allOk = true
                for (remotePath in clip.paths) {
                    val isDir = clip.sourceFtpDirFlags[remotePath] == true
                    if (!downloadRemoteTree(srcFtp, remotePath, isDir, destLocalDir, fuseBypass)) {
                        allOk = false
                    }
                }
                if (allOk) {
                    _uiState.update { it.copy(clipboard = null) }
                }
                allOk to if (allOk) "Downloaded ${clip.paths.size} item(s)" else "Download failed or cancelled"
            }
            return
        }

        // Case 2: Local -> Remote FTP active panel
        if (srcFtp == null && destFtp != null) {
            val destRemoteDir = destPanel.ftpCurrentPath
            uploadLocalPathsToFtp(
                profile = destFtp,
                localPaths = clip.paths,
                remoteDestDir = destRemoteDir,
                deleteOriginalsAfter = clip.isCut,
                clearClipboardOnSuccess = true
            )
            return
        }

        // Case 3: Local -> Local
        if (srcFtp == null && destFtp == null) {
            val destDir = destPanel.currentPath
            launchTrackedOperation(
                title = if (clip.isCut) "Moving files..." else "Copying files...",
                detail = "Destination: $destDir",
                fuseBypassed = fuseBypass
            ) {
                val ok = transferLocalPathsWithConflicts(clip.paths, destDir, clip.isCut, fuseBypass)
                if (ok) {
                    _uiState.update { it.copy(clipboard = null) }
                }
                ok to if (ok) {
                    "${if (clip.isCut) "Moved" else "Copied"} ${clip.paths.size} item(s)"
                } else {
                    if (transferCancelled.get()) "Transfer cancelled" else "Operation failed or cancelled"
                }
            }
            return
        }

        // Case 4: FTP -> FTP (same server move or bounded cache relay)
        if (srcFtp != null && destFtp != null) {
            val destRemoteDir = destPanel.ftpCurrentPath
            transferFtpToFtp(
                srcProfile = srcFtp,
                dstProfile = destFtp,
                remotePaths = clip.paths,
                dirFlags = clip.sourceFtpDirFlags,
                remoteSizes = emptyMap(),
                destRemoteDir = destRemoteDir,
                isCut = clip.isCut,
                clearClipboardOnSuccess = true
            )
        }
    }

    /**
     * True dual-pane Copy/Move from active panel directly into the opposite panel's active directory.
     */
    fun copyOrMoveToOppositePanel(isCut: Boolean) {
        val state = _uiState.value
        val srcPanel = state.activePanel
        val dstPanel = state.oppositePanel
        val paths = srcPanel.selectedPaths.toList()
        if (paths.isEmpty()) return

        if (dstPanel.browsingArchivePath != null || (dstPanel.isBrowsingFtp && dstPanel.ftpNeedsLogin)) {
            stageClipboard(isCut, paths)
            return
        }

        val srcArchive = srcPanel.browsingArchivePath
        val srcFtp = if (srcPanel.isFtpConnected) srcPanel.activeFtpProfile else null
        val dstFtp = if (dstPanel.isFtpConnected) dstPanel.activeFtpProfile else null
        val byPath = srcPanel.files.associateBy { it.path }
        val fuseBypass = isFuseBypassActive()

        // 1. Archive -> Local/Shizuku or FTP (single-entry/prefix extract without unpacking whole archive)
        if (srcArchive != null) {
            updatePanel(srcPanel.panelIndex) { it.copy(selectedPaths = emptySet()) }
            if (dstFtp != null) {
                val destRemoteDir = dstPanel.ftpCurrentPath
                launchTrackedOperation(
                    title = "Extracting to ${dstFtp.label}",
                    detail = "From ${File(srcArchive).name} → $destRemoteDir",
                    fuseBypassed = fuseBypass
                ) {
                    val stageDir = File(appContext.cacheDir, "arc_ftp_relay_${System.nanoTime()}").apply { mkdirs() }
                    try {
                        var allOk = true
                        for (entryPath in paths) {
                            if (transferCancelled.get()) {
                                allOk = false
                                break
                            }
                            if (!extractArchiveEntrySingle(srcArchive, entryPath, stageDir.absolutePath, fuseBypass)) {
                                allOk = false
                            }
                        }
                        val children = stageDir.listFiles().orEmpty()
                        if (allOk && children.isNotEmpty()) {
                            for (child in children) {
                                if (!uploadLocalTree(dstFtp, child, destRemoteDir, fuseBypass = false)) {
                                    allOk = false
                                }
                            }
                        } else if (children.isEmpty()) {
                            allOk = false
                        }
                        allOk to if (allOk) "Extracted & uploaded ${paths.size} item(s) to ${dstFtp.label}" else "Archive to FTP transfer failed"
                    } finally {
                        stageDir.deleteRecursively()
                    }
                }
            } else {
                val destDir = dstPanel.currentPath
                launchTrackedOperation(
                    title = "Extracting to Panel ${dstPanel.panelIndex + 1}",
                    detail = "Destination: $destDir",
                    fuseBypassed = fuseBypass
                ) {
                    var allOk = true
                    for (entryPath in paths) {
                        if (transferCancelled.get()) {
                            allOk = false
                            break
                        }
                        if (!extractArchiveEntrySingle(srcArchive, entryPath, destDir, fuseBypass)) {
                            allOk = false
                        }
                    }
                    allOk to if (allOk) "Extracted ${paths.size} item(s) to ${dstPanel.tabFolderName}" else "Extraction failed"
                }
            }
            return
        }

        // 2. FTP -> FTP (same server RNFR/RNTO move or bounded relay copy)
        if (srcFtp != null && dstFtp != null) {
            val dirFlags = paths.associateWith { byPath[it]?.isDirectory == true }
            val sizes = paths.associateWith { byPath[it]?.sizeBytes ?: -1L }
            updatePanel(srcPanel.panelIndex) { it.copy(selectedPaths = emptySet()) }
            transferFtpToFtp(
                srcProfile = srcFtp,
                dstProfile = dstFtp,
                remotePaths = paths,
                dirFlags = dirFlags,
                remoteSizes = sizes,
                destRemoteDir = dstPanel.ftpCurrentPath,
                isCut = isCut,
                clearClipboardOnSuccess = false
            )
            return
        }

        // 3. FTP -> Local/Shizuku (Safe Move verifies local size matches remote before deleting remote)
        if (srcFtp != null && dstFtp == null) {
            val destDir = dstPanel.currentPath
            updatePanel(srcPanel.panelIndex) { it.copy(selectedPaths = emptySet()) }
            launchTrackedOperation(
                title = if (isCut) "Moving from ${srcFtp.label}" else "Copying from ${srcFtp.label}",
                detail = "To $destDir",
                fuseBypassed = fuseBypass
            ) {
                var allOk = true
                var verifiedMoves = 0
                for (remotePath in paths) {
                    if (transferCancelled.get()) {
                        allOk = false
                        break
                    }
                    val node = byPath[remotePath]
                    val isDir = node?.isDirectory == true
                    val ok = downloadRemoteTree(srcFtp, remotePath, isDir, destDir, fuseBypass)
                    if (!ok) {
                        allOk = false
                    } else if (isCut) {
                        val name = remotePath.trimEnd('/').substringAfterLast('/')
                        val localDest = File(CoreArchiveEngine.resolveFusePath(File(destDir, name).absolutePath, fuseBypass))
                        val sizeOk = if (isDir) {
                            localDest.exists() && localDest.isDirectory
                        } else {
                            val expectedSize = node?.sizeBytes?.takeIf { it >= 0L }
                                ?: ftpGetRemoteFileSize(srcFtp, remotePath)
                            localDest.exists() && (expectedSize == null || localDest.length() == expectedSize)
                        }
                        if (sizeOk) {
                            if (ftpDeleteSingle(srcFtp, remotePath, isDir)) {
                                verifiedMoves++
                            } else {
                                allOk = false
                            }
                        } else {
                            allOk = false
                        }
                    }
                }
                allOk to if (allOk) {
                    if (isCut) "Moved $verifiedMoves item(s) to ${dstPanel.tabFolderName}"
                    else "Downloaded ${paths.size} item(s) to ${dstPanel.tabFolderName}"
                } else {
                    if (isCut) "Move incomplete; unverified remote sources kept" else "Download failed or cancelled"
                }
            }
            return
        }

        // 4. Local/Shizuku -> FTP (Safe Move verifies remote SIZE matches local before deleting source)
        if (srcFtp == null && dstFtp != null) {
            updatePanel(srcPanel.panelIndex) { it.copy(selectedPaths = emptySet()) }
            uploadLocalPathsToFtp(
                profile = dstFtp,
                localPaths = paths,
                remoteDestDir = dstPanel.ftpCurrentPath,
                deleteOriginalsAfter = isCut,
                clearClipboardOnSuccess = false
            )
            return
        }

        // 5. Local/Shizuku -> Local/Shizuku with conflict resolver
        val destDir = dstPanel.currentPath
        if (destDir == srcPanel.currentPath) {
            stageClipboard(isCut, paths)
            return
        }
        updatePanel(srcPanel.panelIndex) { it.copy(selectedPaths = emptySet()) }
        launchTrackedOperation(
            title = if (isCut) "Moving to Panel ${dstPanel.panelIndex + 1}" else "Copying to Panel ${dstPanel.panelIndex + 1}",
            detail = "Destination: $destDir",
            fuseBypassed = fuseBypass
        ) {
            val ok = transferLocalPathsWithConflicts(paths, destDir, isCut, fuseBypass)
            ok to if (ok) {
                "${if (isCut) "Moved" else "Copied"} ${paths.size} item(s) to ${dstPanel.tabFolderName}"
            } else {
                if (transferCancelled.get()) "Transfer cancelled" else "Operation failed or cancelled"
            }
        }
    }

    private suspend fun transferLocalPathsWithConflicts(
        sourcePaths: List<String>,
        destDir: String,
        isCut: Boolean,
        fuseBypass: Boolean
    ): Boolean {
        val service = shizukuManager.getService()
        val destDirFile = File(destDir)
        val canDirectAccess = !fuseBypass && destDirFile.exists() && destDirFile.canWrite() &&
            sourcePaths.all { p -> File(p).let { it.exists() && it.canRead() } }

        if (!canDirectAccess) {
            return if (service != null) {
                runCatching {
                    service.copyOrMove(sourcePaths.toTypedArray(), destDir, isCut, fuseBypass)
                }.getOrElse {
                    CoreArchiveEngine.copyOrMove(sourcePaths.toTypedArray(), destDir, isCut, fuseBypass)
                }
            } else {
                CoreArchiveEngine.copyOrMove(sourcePaths.toTypedArray(), destDir, isCut, fuseBypass)
            }
        }

        var allOk = true
        for (srcPath in sourcePaths) {
            if (transferCancelled.get()) return false
            val srcFile = File(srcPath)
            val target = File(destDirFile, srcFile.name)
            if (!copyOrMoveSingleLocal(srcFile, target, isCut)) {
                allOk = false
            }
        }
        return allOk
    }

    private suspend fun copyOrMoveSingleLocal(
        src: File,
        dest: File,
        isCut: Boolean
    ): Boolean {
        if (transferCancelled.get()) return false
        if (src.absolutePath == dest.absolutePath) return true
        if (src.isDirectory) {
            if (!dest.exists() && !dest.mkdirs()) return false
            val children = src.listFiles().orEmpty()
            var ok = true
            for (child in children) {
                if (!copyOrMoveSingleLocal(child, File(dest, child.name), isCut)) {
                    ok = false
                }
            }
            if (ok && isCut && src.listFiles().isNullOrEmpty()) {
                src.delete()
            }
            return ok
        }

        val (proceed, resolvedDest) = resolveConflictIfNeeded(src, dest)
        if (!proceed) return false
        if (resolvedDest == null) return true // Skipped by conflict policy

        return withContext(Dispatchers.IO) {
            if (isCut && src.renameTo(resolvedDest)) {
                return@withContext true
            }
            val copied = runCatching {
                resolvedDest.parentFile?.mkdirs()
                FileInputStream(src).use { inp ->
                    FileOutputStream(resolvedDest).use { out ->
                        inp.copyTo(out, 128 * 1024)
                    }
                }
                resolvedDest.length() == src.length()
            }.getOrDefault(false)
            if (copied && isCut) {
                src.delete()
            }
            copied
        }
    }

    private fun transferFtpToFtp(
        srcProfile: FtpProfile,
        dstProfile: FtpProfile,
        remotePaths: List<String>,
        dirFlags: Map<String, Boolean>,
        remoteSizes: Map<String, Long>,
        destRemoteDir: String,
        isCut: Boolean,
        clearClipboardOnSuccess: Boolean
    ) {
        val sameServer = isSameFtpServer(srcProfile, dstProfile)
        launchTrackedOperation(
            title = if (isCut) "Moving ${srcProfile.label} → ${dstProfile.label}" else "Copying ${srcProfile.label} → ${dstProfile.label}",
            detail = "To $destRemoteDir",
            fuseBypassed = false
        ) {
            val relayDir = File(appContext.cacheDir, "ftp_relay_${System.nanoTime()}").apply { mkdirs() }
            try {
                var allOk = true
                for (remotePath in remotePaths) {
                    if (transferCancelled.get()) {
                        allOk = false
                        break
                    }
                    val isDir = dirFlags[remotePath] == true
                    val name = remotePath.trimEnd('/').substringAfterLast('/').ifEmpty { "item" }
                    val targetRemote = FtpClientEngine.joinRemotePath(destRemoteDir, name)

                    if (sameServer && isCut) {
                        if (!ftpRenameSingle(srcProfile, remotePath, targetRemote)) {
                            allOk = false
                        }
                    } else {
                        val expectedSize = remoteSizes[remotePath]?.takeIf { it >= 0L }
                        val ok = relayRemoteTree(
                            srcProfile = srcProfile,
                            dstProfile = dstProfile,
                            srcRemotePath = remotePath,
                            isDir = isDir,
                            dstRemoteParentDir = destRemoteDir,
                            relayDir = relayDir,
                            isCut = isCut,
                            knownFileSize = expectedSize
                        )
                        if (!ok) allOk = false
                    }
                }
                if (allOk && clearClipboardOnSuccess) {
                    _uiState.update { it.copy(clipboard = null) }
                }
                allOk to if (allOk) {
                    "${if (isCut) "Moved" else "Copied"} ${remotePaths.size} item(s) to ${dstProfile.label}"
                } else {
                    "FTP-to-FTP transfer failed or partially completed"
                }
            } finally {
                relayDir.deleteRecursively()
            }
        }
    }

    private fun relayRemoteTree(
        srcProfile: FtpProfile,
        dstProfile: FtpProfile,
        srcRemotePath: String,
        isDir: Boolean,
        dstRemoteParentDir: String,
        relayDir: File,
        isCut: Boolean,
        knownFileSize: Long? = null
    ): Boolean {
        if (transferCancelled.get()) return false
        val name = srcRemotePath.trimEnd('/').substringAfterLast('/').ifEmpty { "item" }
        val dstRemotePath = FtpClientEngine.joinRemotePath(dstRemoteParentDir, name)
        if (!isDir) {
            val tempFile = File(relayDir, "relay_${System.nanoTime()}_${name.replace('/', '_')}")
            return try {
                val dlOk = ftpDownloadSingle(srcProfile, srcRemotePath, tempFile.absolutePath, false)
                if (!dlOk || !tempFile.exists()) return false
                val localSize = tempFile.length()
                val ulOk = ftpUploadSingle(dstProfile, tempFile.absolutePath, dstRemotePath, false)
                if (!ulOk) return false
                if (isCut) {
                    val dstSize = ftpGetRemoteFileSize(dstProfile, dstRemotePath)
                    val expected = knownFileSize ?: localSize
                    val verified = dstSize == null && localSize == expected || dstSize == localSize
                    if (verified) {
                        ftpDeleteSingle(srcProfile, srcRemotePath, false)
                    } else {
                        false
                    }
                } else {
                    true
                }
            } finally {
                tempFile.delete()
            }
        }

        ftpMkdirSingle(dstProfile, dstRemotePath)
        val scratchIdx = File(relayDir, "idx_${System.nanoTime()}.bin")
        val listRes = ftpListRaw(srcProfile, srcRemotePath, scratchIdx)
        if (listRes.startsWith("ERROR:")) {
            scratchIdx.delete()
            return false
        }
        val children = BinaryIndexCodec.readIndexMapped(File(listRes))
        scratchIdx.delete()
        var ok = true
        for (child in children) {
            if (!relayRemoteTree(srcProfile, dstProfile, child.path, child.isDirectory, dstRemotePath, relayDir, isCut, child.sizeBytes)) {
                ok = false
            }
        }
        if (ok && isCut) {
            ftpDeleteSingle(srcProfile, srcRemotePath, true)
        }
        return ok
    }

    private fun extractArchiveEntrySingle(
        archivePath: String,
        entryPath: String,
        destDir: String,
        fuseBypass: Boolean
    ): Boolean {
        val service = shizukuManager.getService()
        if (service != null) {
            val ipcOk = runCatching {
                service.extractArchiveEntryToFile(archivePath, entryPath, destDir, fuseBypass)
            }.getOrNull()
            if (ipcOk != null) return ipcOk
        }
        return CoreArchiveEngine.extractArchive(archivePath, destDir, fuseBypass, entryPath)
    }

    /**
     * Direct Import / Upload to FTP from the local panel into the opposite panel's connected FTP directory.
     */
    fun uploadSelectedToOppositeFtp() {
        val state = _uiState.value
        val srcPanel = state.activePanel
        val dstPanel = state.oppositePanel
        val ftpProfile = if (dstPanel.isFtpConnected) dstPanel.activeFtpProfile else null
        if (ftpProfile == null || srcPanel.isBrowsingFtp) return

        val paths = srcPanel.selectedPaths.toList()
        if (paths.isEmpty()) return
        updatePanel(srcPanel.panelIndex) { it.copy(selectedPaths = emptySet()) }
        uploadLocalPathsToFtp(
            profile = ftpProfile,
            localPaths = paths,
            remoteDestDir = dstPanel.ftpCurrentPath,
            deleteOriginalsAfter = false,
            clearClipboardOnSuccess = false
        )
    }

    /**
     * Direct Download from active FTP panel into the opposite panel's local directory (or Download/ fallback).
     */
    fun downloadSelectedFtpToOppositePanel(explicitPaths: List<String>? = null) {
        val state = _uiState.value
        val srcPanel = state.activePanel
        val dstPanel = state.oppositePanel
        val profile = srcPanel.activeFtpProfile ?: return
        val targets = explicitPaths ?: srcPanel.selectedPaths.toList()
        if (targets.isEmpty()) return

        val byPath = srcPanel.files.associateBy { it.path }
        val fuseBypass = isFuseBypassActive()
        val destDir = if (!dstPanel.isBrowsingFtp && dstPanel.browsingArchivePath == null) {
            dstPanel.currentPath
        } else {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
        }

        updatePanel(srcPanel.panelIndex) { it.copy(selectedPaths = emptySet()) }
        _uiState.update {
            it.copy(pendingFileActionTarget = null, pendingFolderActionTarget = null)
        }
        launchTrackedOperation(
            title = "Downloading from ${profile.label}",
            detail = "To $destDir",
            fuseBypassed = fuseBypass
        ) {
            var allOk = true
            for (remotePath in targets) {
                val isDir = byPath[remotePath]?.isDirectory == true
                if (!downloadRemoteTree(profile, remotePath, isDir, destDir, fuseBypass)) {
                    allOk = false
                }
            }
            allOk to if (allOk) "Downloaded ${targets.size} item(s) to $destDir" else "Download failed or cancelled"
        }
    }

    fun uploadUrisToFtp(uris: List<Uri>) {
        val state = _uiState.value
        val panel = state.activePanel
        val profile = panel.activeFtpProfile ?: return
        if (uris.isEmpty()) return
        val remoteDir = panel.ftpCurrentPath

        launchTrackedOperation(
            title = "Uploading to ${profile.label}",
            detail = "To $remoteDir",
            fuseBypassed = false
        ) {
            val stageDir = File(appContext.cacheDir, "ftp_upload_stage").apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }
            val localPaths = ArrayList<String>(uris.size)
            for ((index, uri) in uris.withIndex()) {
                val displayName = resolveUriDisplayName(uri) ?: "upload_$index"
                val safeName = displayName.replace('/', '_')
                val dest = File(stageDir, safeName)
                val copied = runCatching {
                    appContext.contentResolver.openInputStream(uri)?.use { inp ->
                        FileOutputStream(dest).use { out -> inp.copyTo(out, 128 * 1024) }
                    }
                    dest.exists()
                }.getOrDefault(false)
                if (copied) localPaths.add(dest.absolutePath)
            }
            if (localPaths.isEmpty()) {
                return@launchTrackedOperation false to "Unable to read selected file(s)"
            }
            var allOk = true
            for (path in localPaths) {
                if (!uploadLocalTree(profile, File(path), remoteDir, fuseBypass = false)) {
                    allOk = false
                }
            }
            stageDir.deleteRecursively()
            allOk to if (allOk) "Uploaded ${localPaths.size} file(s) to $remoteDir" else "Upload failed or cancelled"
        }
    }

    private fun uploadLocalPathsToFtp(
        profile: FtpProfile,
        localPaths: List<String>,
        remoteDestDir: String,
        deleteOriginalsAfter: Boolean,
        clearClipboardOnSuccess: Boolean
    ) {
        val fuseBypass = isFuseBypassActive()
        launchTrackedOperation(
            title = "Uploading to ${profile.label}",
            detail = "To $remoteDestDir",
            fuseBypassed = fuseBypass
        ) {
            var allOk = true
            val succeededSources = ArrayList<String>()
            val verifiedForDelete = ArrayList<String>()
            for (rawPath in localPaths) {
                if (transferCancelled.get()) {
                    allOk = false
                    break
                }
                val resolved = File(CoreArchiveEngine.resolveFusePath(rawPath, fuseBypass))
                val srcFile = if (resolved.exists()) resolved else File(rawPath)
                if (uploadLocalTree(profile, srcFile, remoteDestDir, fuseBypass)) {
                    succeededSources.add(rawPath)
                    if (deleteOriginalsAfter) {
                        if (srcFile.isFile) {
                            val remotePath = FtpClientEngine.joinRemotePath(remoteDestDir, srcFile.name)
                            val remoteSize = ftpGetRemoteFileSize(profile, remotePath)
                            if (remoteSize == null || remoteSize == srcFile.length()) {
                                verifiedForDelete.add(rawPath)
                            } else {
                                allOk = false
                            }
                        } else {
                            verifiedForDelete.add(rawPath)
                        }
                    }
                } else {
                    allOk = false
                }
            }
            if (deleteOriginalsAfter && verifiedForDelete.isNotEmpty()) {
                shizukuManager.getService()?.let { svc ->
                    runCatching { svc.deletePaths(verifiedForDelete.toTypedArray(), fuseBypass) }
                } ?: CoreArchiveEngine.deletePaths(verifiedForDelete.toTypedArray(), fuseBypass)
            }
            if (allOk && clearClipboardOnSuccess) {
                _uiState.update { it.copy(clipboard = null) }
            }
            allOk to if (allOk) {
                if (deleteOriginalsAfter) "Moved ${succeededSources.size} item(s) to $remoteDestDir"
                else "Uploaded ${succeededSources.size} item(s) to $remoteDestDir"
            } else {
                if (deleteOriginalsAfter) "Move incomplete; unverified local sources kept"
                else "Upload failed or partially completed"
            }
        }
    }

    fun deleteSelectedConfirmed() {
        val panelIndex = _uiState.value.activePanelIndex
        val panel = _uiState.value.panels[panelIndex]
        val targets = panel.selectedPaths.toList()
        if (targets.isEmpty()) return

        val ftpProfile = panel.activeFtpProfile
        if (ftpProfile != null) {
            val byPath = panel.files.associateBy { it.path }
            viewModelScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    var allOk = true
                    for (remotePath in targets) {
                        val isDir = byPath[remotePath]?.isDirectory == true
                        if (!ftpDeleteSingle(ftpProfile, remotePath, isDir)) {
                            allOk = false
                        }
                    }
                    allOk
                }
                updatePanel(panelIndex) { it.copy(selectedPaths = emptySet()) }
                _uiState.update {
                    it.copy(
                        showDeleteConfirmDialog = false,
                        errorOrStatusMessage = if (ok) "Deleted ${targets.size} remote item(s)" else "Some remote items could not be deleted"
                    )
                }
                reloadPanel(panelIndex)
            }
            return
        }

        val fuseBypass = isFuseBypassActive()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                shizukuManager.getService()?.let {
                    runCatching { it.deletePaths(targets.toTypedArray(), fuseBypass) }.getOrNull()
                } ?: CoreArchiveEngine.deletePaths(targets.toTypedArray(), fuseBypass)
            }
            updatePanel(panelIndex) { it.copy(selectedPaths = emptySet()) }
            _uiState.update {
                it.copy(
                    showDeleteConfirmDialog = false,
                    errorOrStatusMessage = if (ok) "Deleted ${targets.size} item(s)" else "Some items could not be deleted"
                )
            }
            reloadAllPanels()
        }
    }

    fun deleteSingleFile(node: FileNode) {
        val panelIndex = _uiState.value.activePanelIndex
        updatePanel(panelIndex) { it.copy(selectedPaths = setOf(node.path)) }
        _uiState.update {
            it.copy(
                pendingFileActionTarget = null,
                pendingArchiveActionTarget = null,
                pendingInstallerActionTarget = null,
                showDeleteConfirmDialog = true
            )
        }
    }

    fun extractHere(archive: FileNode) {
        val destDir = File(archive.path).parent ?: _uiState.value.activePanel.currentPath
        performExtract(archive.path, destDir, null)
    }

    fun extractToSubfolder(archive: FileNode) {
        val parent = File(archive.path).parent ?: _uiState.value.activePanel.currentPath
        val base = stripArchiveExtensions(archive.name)
        val destDir = if (parent.endsWith("/")) "$parent$base" else "$parent/$base"
        performExtract(archive.path, destDir, null)
    }

    fun extractEntryFromArchive(entry: FileNode) {
        val panel = _uiState.value.activePanel
        val archivePath = panel.browsingArchivePath ?: return
        val destDir = File(archivePath).parent ?: panel.currentPath
        performExtract(archivePath, destDir, entry.path)
    }

    fun startExtractToPath(archive: FileNode, destDir: String) {
        _uiState.update { it.copy(pendingExtractPickDir = null) }
        performExtract(archive.path, destDir, null)
    }

    private fun performExtract(archivePath: String, destDir: String, entryFilter: String?) {
        val fuseBypass = isFuseBypassActive()
        _uiState.update {
            it.copy(
                pendingArchiveActionTarget = null,
                pendingInstallerActionTarget = null,
                pendingFileActionTarget = null
            )
        }
        launchTrackedOperation(
            title = "Extracting ${File(archivePath).name}",
            detail = "To $destDir",
            fuseBypassed = fuseBypass
        ) {
            val service = shizukuManager.getService()
            val ok = if (service != null && entryFilter == null) {
                runCatching {
                    service.extractArchive(archivePath, destDir, fuseBypass)
                }.getOrElse {
                    CoreArchiveEngine.extractArchive(archivePath, destDir, fuseBypass, null)
                }
            } else {
                CoreArchiveEngine.extractArchive(archivePath, destDir, fuseBypass, entryFilter)
            }
            ok to if (ok) "Extracted to $destDir" else "Extraction failed or unsupported format"
        }
    }

    fun createArchive(
        archiveName: String,
        format: CreateArchiveFormat,
        level: CompressionLevel,
        sourcePaths: List<String>
    ) {
        val cleanBase = archiveName.trim().ifEmpty { "archive" }
        val finalName = if (cleanBase.lowercase().endsWith(".${format.extension}")) {
            cleanBase
        } else {
            "$cleanBase.${format.extension}"
        }
        val panelIndex = _uiState.value.activePanelIndex
        val parent = _uiState.value.panels[panelIndex].currentPath
        val outPath = if (parent.endsWith("/")) "$parent$finalName" else "$parent/$finalName"
        val fuseBypass = isFuseBypassActive()

        updatePanel(panelIndex) { it.copy(selectedPaths = emptySet()) }
        _uiState.update {
            it.copy(
                showCreateArchiveDialog = false,
                pendingFileActionTarget = null
            )
        }

        launchTrackedOperation(
            title = "Compressing $finalName",
            detail = "${sourcePaths.size} item(s) • ${format.displayName}",
            fuseBypassed = fuseBypass
        ) {
            val service = shizukuManager.getService()
            val ok = if (service != null) {
                runCatching {
                    service.createArchive(
                        outPath,
                        sourcePaths.toTypedArray(),
                        format.extension,
                        level.level,
                        fuseBypass
                    )
                }.getOrElse {
                    CoreArchiveEngine.createArchive(
                        outPath,
                        sourcePaths.toTypedArray(),
                        format.extension,
                        level.level,
                        fuseBypass
                    )
                }
            } else {
                CoreArchiveEngine.createArchive(
                    outPath,
                    sourcePaths.toTypedArray(),
                    format.extension,
                    level.level,
                    fuseBypass
                )
            }
            ok to if (ok) "Created $finalName" else "Compression failed or cancelled"
        }
    }

    fun testArchive(archive: FileNode) {
        val fuseBypass = isFuseBypassActive()
        _uiState.update {
            it.copy(
                pendingArchiveActionTarget = null,
                pendingInstallerActionTarget = null
            )
        }
        launchTrackedOperation(
            title = "Testing ${archive.name}",
            detail = "Verifying archive CRC & stream integrity",
            fuseBypassed = fuseBypass
        ) {
            val service = shizukuManager.getService()
            val ok = if (service != null) {
                runCatching { service.testArchive(archive.path, fuseBypass) }
                    .getOrElse { CoreArchiveEngine.testArchive(archive.path, fuseBypass) }
            } else {
                CoreArchiveEngine.testArchive(archive.path, fuseBypass)
            }
            ok to if (ok) "${archive.name}: No errors found" else "${archive.name}: Archive integrity test failed"
        }
    }

    fun inspectArchiveInfo(archive: FileNode) {
        val fuseBypass = isFuseBypassActive()
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching { CoreArchiveEngine.inspectArchive(archive.path, fuseBypass) }.getOrNull()
            }
            _uiState.update {
                it.copy(
                    pendingArchiveActionTarget = null,
                    pendingInstallerActionTarget = null,
                    pendingArchiveInfo = info
                )
            }
        }
    }

    fun installPackage(node: FileNode) {
        val fuseBypass = isFuseBypassActive()
        _uiState.update { it.copy(pendingInstallerActionTarget = null) }
        viewModelScope.launch {
            updatePanel(_uiState.value.activePanelIndex) { it.copy(isLoading = true) }
            val outcome = withContext(Dispatchers.IO) {
                PackageInstallerHelper.installPackage(
                    context = appContext,
                    packagePath = node.path,
                    shizukuService = shizukuManager.getService(),
                    fuseBypass = fuseBypass
                )
            }
            updatePanel(_uiState.value.activePanelIndex) { it.copy(isLoading = false) }
            when (outcome) {
                is PackageInstallOutcome.Started -> showMessage(outcome.message)
                is PackageInstallOutcome.Failed -> showMessage(outcome.reason)
                is PackageInstallOutcome.NeedsInstallPermission -> {
                    _uiState.update { it.copy(needsUnknownSourcesPermission = true) }
                }
            }
        }
    }

    fun clearUnknownSourcesPrompt() {
        _uiState.update { it.copy(needsUnknownSourcesPermission = false) }
    }

    fun openAsText(node: FileNode, panelIndex: Int = _uiState.value.activePanelIndex) {
        val fuseBypass = isFuseBypassActive()
        val panel = _uiState.value.panels.getOrNull(panelIndex) ?: return
        val ftpProfile = panel.activeFtpProfile
        val archivePath = panel.browsingArchivePath
        _uiState.update {
            it.copy(
                pendingFileActionTarget = null,
                pendingPropertiesSha256 = null
            )
        }
        updatePanel(panelIndex) { it.copy(isLoading = true) }
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                when {
                    ftpProfile != null -> {
                        val stageDir = File(appContext.cacheDir, "ftp_text_stage").apply { mkdirs() }
                        val staged = File(stageDir, node.name)
                        if (staged.exists()) staged.delete()
                        val downloaded = ftpDownloadSingle(ftpProfile, node.path, staged.absolutePath, false)
                        if (downloaded && staged.exists()) {
                            activeRemoteTextTarget = Triple(panelIndex, ftpProfile, node.path)
                            activeTextSourceFile = staged
                            activeTextIsArchiveEntry = false
                            readTextFromFile(
                                file = staged,
                                displayPath = node.path,
                                displayName = node.name,
                                remoteLabel = "FTP • ${ftpProfile.label}"
                            )
                        } else null
                    }
                    archivePath != null -> {
                        val stageDir = File(appContext.cacheDir, "arc_text_stage").apply {
                            if (exists()) deleteRecursively()
                            mkdirs()
                        }
                        val ok = extractArchiveEntrySingle(archivePath, node.path, stageDir.absolutePath, fuseBypass)
                        val extracted = if (ok) {
                            File(stageDir, node.path).takeIf { it.exists() && it.isFile }
                                ?: stageDir.walkTopDown().firstOrNull { it.isFile && it.name == node.name }
                        } else null
                        if (extracted != null) {
                            activeRemoteTextTarget = null
                            activeTextSourceFile = extracted
                            activeTextIsArchiveEntry = true
                            readTextFromFile(
                                file = extracted,
                                displayPath = node.path,
                                displayName = node.name,
                                remoteLabel = "ARCHIVE • ${File(archivePath).name}",
                                forceReadOnly = true
                            )
                        } else null
                    }
                    else -> {
                        activeRemoteTextTarget = null
                        activeTextIsArchiveEntry = false
                        readTextLowMemory(node, fuseBypass)
                    }
                }
            }
            updatePanel(panelIndex) { it.copy(isLoading = false) }
            _uiState.update {
                it.copy(
                    textViewerState = loaded,
                    errorOrStatusMessage = if (loaded == null) "Unable to read ${node.name}" else null
                )
            }
        }
    }

    fun reloadTextViewerEncoding(encoding: TextViewerEncoding) {
        val current = _uiState.value.textViewerState ?: return
        val sourceFile = activeTextSourceFile
            ?: current.stagedFilePath?.let { File(it) }
            ?: File(current.filePath)
        if (!sourceFile.exists() || !sourceFile.isFile) {
            showMessage("Source file unavailable for encoding reload")
            return
        }
        viewModelScope.launch {
            val reloaded = withContext(Dispatchers.IO) {
                readTextFromFile(
                    file = sourceFile,
                    displayPath = current.filePath,
                    displayName = current.fileName,
                    remoteLabel = current.remoteLabel,
                    encoding = encoding,
                    forceReadOnly = activeTextIsArchiveEntry || !current.editable
                )
            }
            if (reloaded != null) {
                _uiState.update { it.copy(textViewerState = reloaded) }
            } else {
                showMessage("Failed to decode as ${encoding.label}")
            }
        }
    }

    fun saveTextViewerContent(newText: String) {
        val current = _uiState.value.textViewerState ?: return
        if (activeTextIsArchiveEntry || !current.editable) {
            showMessage("Read-only preview")
            return
        }
        val fuseBypass = isFuseBypassActive()
        val remoteTarget = activeRemoteTextTarget
        val charset = runCatching { Charset.forName(current.encoding.charsetName) }.getOrDefault(Charsets.UTF_8)
        viewModelScope.launch {
            if (remoteTarget != null) {
                val (panelIdx, profile, remotePath) = remoteTarget
                val ok = withContext(Dispatchers.IO) {
                    val stageDir = File(appContext.cacheDir, "ftp_text_stage").apply { mkdirs() }
                    val staged = File(stageDir, current.fileName)
                    runCatching { staged.writeText(newText, charset) }.isSuccess &&
                        ftpUploadSingle(profile, staged.absolutePath, remotePath, false)
                }
                if (ok) {
                    _uiState.update {
                        it.copy(
                            textViewerState = current.copy(lines = newText.split('\n'), truncated = false),
                            errorOrStatusMessage = "Uploaded ${current.fileName} to ${profile.label}"
                        )
                    }
                    if (_uiState.value.panels.getOrNull(panelIdx)?.activeFtpProfile?.id == profile.id) {
                        reloadPanel(panelIdx)
                    }
                } else {
                    showMessage("Failed to upload ${current.fileName} to ${profile.label}")
                }
                return@launch
            }

            val ok = withContext(Dispatchers.IO) {
                shizukuManager.getService()?.let {
                    runCatching { it.writeTextFile(current.filePath, newText, fuseBypass) }.getOrNull()
                } ?: CoreArchiveEngine.writeTextFile(current.filePath, newText, fuseBypass)
            }
            if (ok) {
                _uiState.update {
                    it.copy(
                        textViewerState = current.copy(lines = newText.split('\n'), truncated = false),
                        errorOrStatusMessage = "Saved ${current.fileName}"
                    )
                }
                reloadAllPanels()
            } else {
                showMessage("Failed to save ${current.fileName}")
            }
        }
    }

    fun closeTextViewer() {
        activeRemoteTextTarget = null
        activeTextSourceFile = null
        activeTextIsArchiveEntry = false
        _uiState.update { it.copy(textViewerState = null) }
    }

    fun openFileWithChooser(filePath: String) {
        val fuseBypass = isFuseBypassActive()
        _uiState.update {
            it.copy(
                pendingFileActionTarget = null,
                pendingInstallerActionTarget = null,
                pendingArchiveActionTarget = null
            )
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                PackageInstallerHelper.openWithSystemChooser(
                    context = appContext,
                    filePath = filePath,
                    shizukuService = shizukuManager.getService(),
                    fuseBypass = fuseBypass
                )
            }
            res.onFailure { err ->
                val msg = if (err is ActivityNotFoundException) {
                    "No app installed to open this file"
                } else {
                    err.message ?: "Unable to open file"
                }
                showMessage(msg)
            }
        }
    }

    fun openProperties(node: FileNode) {
        _uiState.update {
            it.copy(
                pendingFileActionTarget = null,
                pendingFolderActionTarget = null,
                pendingArchiveActionTarget = null,
                pendingInstallerActionTarget = null,
                pendingPropertiesTarget = node
            )
        }
    }

    fun dismissProperties() {
        _uiState.update { it.copy(pendingPropertiesTarget = null) }
    }

    fun openChecksumDialog(node: FileNode) {
        if (node.isDirectory) return
        val fuseBypass = isFuseBypassActive()
        _uiState.update {
            it.copy(
                pendingFileActionTarget = null,
                pendingArchiveActionTarget = null,
                pendingInstallerActionTarget = null,
                pendingPropertiesTarget = null,
                checksumTargetNode = node,
                checksumResult = null,
                isComputingChecksums = true
            )
        }
        viewModelScope.launch {
            val (rawHashes, usedRust) = withContext(Dispatchers.IO) {
                val service = shizukuManager.getService()
                val str = when {
                    service != null -> runCatching { service.computeChecksums(node.path, fuseBypass) }.getOrNull()
                    NativeEngine.isLoaded -> runCatching { NativeEngine.nativeComputeChecksums(node.path, fuseBypass) }.getOrNull()
                    else -> null
                } ?: CoreArchiveEngine.computeChecksums(node.path, fuseBypass)
                str to (NativeEngine.isLoaded || service != null)
            }
            val parts = rawHashes.split('|')
            val result = if (parts.size == 4 && parts.all { it.isNotBlank() }) {
                FileChecksums(
                    fileName = node.name,
                    filePath = node.path,
                    fileSize = node.sizeBytes,
                    crc32 = parts[0],
                    md5 = parts[1],
                    sha1 = parts[2],
                    sha256 = parts[3],
                    usedRustNative = usedRust && NativeEngine.isLoaded
                )
            } else {
                null
            }
            _uiState.update {
                it.copy(
                    isComputingChecksums = false,
                    checksumResult = result,
                    errorOrStatusMessage = if (result == null) "Unable to compute checksums for ${node.name}" else null
                )
            }
        }
    }

    fun dismissChecksumDialog() {
        _uiState.update {
            it.copy(
                checksumTargetNode = null,
                checksumResult = null,
                isComputingChecksums = false
            )
        }
    }

    fun openBatchRename() {
        _uiState.update { it.copy(showBatchRenameDialog = true) }
    }

    fun dismissBatchRename() {
        _uiState.update { it.copy(showBatchRenameDialog = false) }
    }

    fun executeBatchRename(items: List<BatchRenamePreviewItem>) {
        val toRename = items.filter { it.changed && !it.hasConflict }
        if (toRename.isEmpty()) {
            _uiState.update { it.copy(showBatchRenameDialog = false) }
            return
        }
        val panelIndex = _uiState.value.activePanelIndex
        val panel = _uiState.value.panels[panelIndex]
        val ftpProfile = panel.activeFtpProfile
        if (ftpProfile != null) {
            viewModelScope.launch {
                val count = withContext(Dispatchers.IO) {
                    var okCount = 0
                    for (item in toRename) {
                        val parent = FtpClientEngine.parentRemotePath(item.node.path)
                        val remoteTarget = FtpClientEngine.joinRemotePath(parent, item.newName)
                        if (ftpRenameSingle(ftpProfile, item.node.path, remoteTarget)) {
                            okCount++
                        }
                    }
                    okCount
                }
                updatePanel(panelIndex) { it.copy(selectedPaths = emptySet()) }
                _uiState.update {
                    it.copy(
                        showBatchRenameDialog = false,
                        errorOrStatusMessage = if (count > 0) "Renamed $count remote item(s)" else "Remote batch rename failed"
                    )
                }
                reloadPanel(panelIndex)
            }
            return
        }

        val oldPaths = toRename.map { it.node.path }.toTypedArray()
        val newPaths = toRename.map { it.targetPath }.toTypedArray()
        val fuseBypass = isFuseBypassActive()

        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                val service = shizukuManager.getService()
                when {
                    service != null -> runCatching { service.batchRename(oldPaths, newPaths, fuseBypass) }.getOrNull()
                    NativeEngine.isLoaded -> runCatching { NativeEngine.nativeBatchRename(oldPaths, newPaths, fuseBypass) }.getOrNull()
                    else -> null
                } ?: CoreArchiveEngine.batchRename(oldPaths, newPaths, fuseBypass)
            }
            updatePanel(panelIndex) { it.copy(selectedPaths = emptySet()) }
            _uiState.update {
                it.copy(
                    showBatchRenameDialog = false,
                    errorOrStatusMessage = if (count > 0) "Renamed $count item(s)" else "Batch rename failed"
                )
            }
            reloadAllPanels()
        }
    }

    fun openStorageAnalyzer(
        startPath: String = _uiState.value.activePanel.let {
            if (!it.isBrowsingFtp && it.browsingArchivePath == null) it.currentPath
            else Environment.getExternalStorageDirectory().absolutePath
        }
    ) {
        _uiState.update {
            it.copy(
                showShortcutsDrawer = false,
                showStorageAnalyzer = true,
                analyzerRootPath = startPath,
                analyzerCurrentPath = startPath,
                analyzerEntries = emptyList(),
                analyzerTotalBytes = 0L,
                analyzerTotalFiles = 0L
            )
        }
        analyzeStoragePath(startPath)
    }

    fun closeStorageAnalyzer() {
        analyzerJob?.cancel()
        _uiState.update { it.copy(showStorageAnalyzer = false, isAnalyzingStorage = false) }
    }

    fun navigateAnalyzerUp(): Boolean {
        val state = _uiState.value
        val cur = state.analyzerCurrentPath.trimEnd('/')
        val root = state.analyzerRootPath.trimEnd('/')
        val fuseRoot = CoreArchiveEngine.resolveFusePath(root, true).trimEnd('/')
        if (cur.isEmpty() || cur == root || cur == fuseRoot || cur == "/") {
            closeStorageAnalyzer()
            return true
        }
        val parent = File(cur).parent ?: root
        analyzeStoragePath(parent)
        return true
    }

    fun analyzeStoragePath(path: String) {
        val fuseBypass = isFuseBypassActive()
        analyzerJob?.cancel()
        analyzerJob = viewModelScope.launch {
            val startMs = System.currentTimeMillis()
            _uiState.update {
                it.copy(
                    analyzerCurrentPath = path,
                    isAnalyzingStorage = true
                )
            }
            val (entries, usedRust) = withContext(Dispatchers.IO) {
                val outFile = resolveAnalysisFile()
                val service = shizukuManager.getService()
                val binPath = when {
                    service != null -> runCatching {
                        service.analyzeStorage(path, outFile.absolutePath, fuseBypass)
                    }.getOrNull()
                    NativeEngine.isLoaded -> runCatching {
                        NativeEngine.nativeAnalyzeStorage(path, outFile.absolutePath, fuseBypass)
                    }.getOrNull()
                    else -> null
                } ?: CoreArchiveEngine.analyzeStorageToBin(path, outFile.absolutePath, fuseBypass)

                val parsed = BinaryIndexCodec.readAnalysisMapped(File(binPath))
                parsed to (NativeEngine.isLoaded)
            }
            val elapsed = System.currentTimeMillis() - startMs
            val totalBytes = entries.sumOf { it.sizeBytes }
            val totalFiles = entries.sumOf { it.fileCount }
            _uiState.update {
                it.copy(
                    analyzerEntries = entries,
                    analyzerTotalBytes = totalBytes,
                    analyzerTotalFiles = totalFiles,
                    analyzerDurationMs = elapsed,
                    isAnalyzingStorage = false,
                    analyzerUsedRustNative = usedRust
                )
            }
        }
    }

    fun requestAnalyzerDelete(entry: StorageEntry) {
        _uiState.update { it.copy(pendingAnalyzerDeleteEntry = entry) }
    }

    fun dismissAnalyzerDelete() {
        _uiState.update { it.copy(pendingAnalyzerDeleteEntry = null) }
    }

    fun confirmAnalyzerDelete() {
        val entry = _uiState.value.pendingAnalyzerDeleteEntry ?: return
        val fuseBypass = isFuseBypassActive()
        _uiState.update { it.copy(pendingAnalyzerDeleteEntry = null, isAnalyzingStorage = true) }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                shizukuManager.getService()?.let {
                    runCatching { it.deletePaths(arrayOf(entry.path), fuseBypass) }.getOrNull()
                } ?: CoreArchiveEngine.deletePaths(arrayOf(entry.path), fuseBypass)
            }
            showMessage(if (ok) "Deleted ${entry.name}" else "Failed to delete ${entry.name}")
            analyzeStoragePath(_uiState.value.analyzerCurrentPath)
        }
    }

    fun computePropertiesSha256(node: FileNode) {
        openChecksumDialog(node)
    }

    fun cancelActiveOperation() {
        transferCancelled.set(true)
        conflictDeferred?.cancel()
        conflictDeferred = null
        _uiState.update { it.copy(pendingConflictPrompt = null) }
        viewModelScope.launch(Dispatchers.IO) {
            shizukuManager.getService()?.let { runCatching { it.cancelOperation() } }
            CoreArchiveEngine.cancelOperation()
        }
    }

    fun getDiagnostics(): EngineDiagnostics {
        val active = _uiState.value.activePanel
        return EngineDiagnostics(
            shizukuStatus = shizukuStatus.value,
            nativeRustLoaded = NativeEngine.isLoaded,
            fuseBypassActive = isFuseBypassActive(),
            thermalThreadCap = CoreArchiveEngine.thermalThreadCap(),
            lastIndexPath = active.lastIndexPath,
            lastIndexSizeBytes = active.lastIndexSizeBytes,
            lastIndexEntries = active.lastIndexEntries,
            allFilesAccessGranted = _uiState.value.hasAllFilesAccess
        )
    }

    // UI dialog triggers
    fun dismissArchiveActions() = _uiState.update { it.copy(pendingArchiveActionTarget = null) }
    fun dismissInstallerActions() = _uiState.update { it.copy(pendingInstallerActionTarget = null) }
    fun dismissFolderActions() = _uiState.update { it.copy(pendingFolderActionTarget = null) }
    fun dismissFileActions() = _uiState.update {
        it.copy(pendingFileActionTarget = null, pendingPropertiesSha256 = null)
    }
    fun dismissArchiveInfo() = _uiState.update { it.copy(pendingArchiveInfo = null) }
    fun setShowCreateFolder(show: Boolean) = _uiState.update { it.copy(showCreateFolderDialog = show) }
    fun setShowCreateArchive(show: Boolean) = _uiState.update { it.copy(showCreateArchiveDialog = show) }
    fun setShowShortcuts(show: Boolean) = _uiState.update { it.copy(showShortcutsDrawer = show) }
    fun setShowDeleteConfirm(show: Boolean) = _uiState.update { it.copy(showDeleteConfirmDialog = show) }
    fun setShowDiagnostics(show: Boolean) = _uiState.update { it.copy(showDiagnosticsSheet = show) }
    fun setShowSettings(show: Boolean) = _uiState.update { it.copy(showSettingsSheet = show) }
    fun setPendingRename(node: FileNode?) = _uiState.update { it.copy(pendingRenameTarget = node) }
    fun setPendingExtractPicker(node: FileNode?) {
        val activePath = _uiState.value.activePanel.currentPath
        val defaultDest = node?.let {
            val parent = File(it.path).parent ?: activePath
            val base = stripArchiveExtensions(it.name)
            if (parent.endsWith("/")) "$parent$base" else "$parent/$base"
        }
        _uiState.update {
            it.copy(
                pendingArchiveActionTarget = null,
                pendingInstallerActionTarget = null,
                pendingExtractPickDir = if (node != null && defaultDest != null) node to defaultDest else null
            )
        }
    }

    fun clearMessage() = _uiState.update { it.copy(errorOrStatusMessage = null) }
    fun showMessage(msg: String) = _uiState.update { it.copy(errorOrStatusMessage = msg) }

    private fun ftpConnectSession(profile: FtpProfile, sessionId: String): String {
        if (profile.useFtps) return "ERROR:${FtpClientEngine.FTPS_UNSUPPORTED_ERROR}"
        val service = shizukuManager.getService()
        val out = when {
            service != null -> runCatching {
                service.ftpConnect(sessionId, profile.host, profile.port, profile.username, profile.password, profile.passiveMode)
            }.getOrNull()
            NativeEngine.isLoaded -> runCatching {
                NativeEngine.nativeFtpConnect(sessionId, profile.host, profile.port, profile.username, profile.password, profile.passiveMode)
            }.getOrNull()
            else -> null
        } ?: FtpClientEngine.connectSession(
            sessionId = sessionId,
            host = profile.host,
            port = profile.port,
            user = profile.username,
            pass = profile.password,
            passiveMode = profile.passiveMode,
            useFtps = profile.useFtps
        )
        if (out == "OK") {
            synchronized(activeFtpSessionIds) { activeFtpSessionIds.add(sessionId) }
        }
        return out
    }

    private fun ftpDisconnectSession(sessionId: String): Boolean {
        synchronized(activeFtpSessionIds) { activeFtpSessionIds.remove(sessionId) }
        val service = shizukuManager.getService()
        if (service != null) {
            runCatching { return service.ftpDisconnect(sessionId) }
        }
        if (NativeEngine.isLoaded) {
            runCatching { return NativeEngine.nativeFtpDisconnect(sessionId) }
        }
        return FtpClientEngine.disconnectSession(sessionId)
    }

    private fun ftpGetRemoteFileSize(profile: FtpProfile, remotePath: String): Long? {
        return FtpClientEngine.getRemoteFileSize(
            host = profile.host,
            port = profile.port,
            user = profile.username,
            pass = profile.password,
            remotePath = remotePath,
            passiveMode = profile.passiveMode
        )
    }

    private fun ftpListRaw(profile: FtpProfile, remotePath: String, indexFile: File): String {
        val service = shizukuManager.getService()
        if (service != null) {
            val ipcRes = runCatching {
                service.ftpConnectAndList(
                    profile.host,
                    profile.port,
                    profile.username,
                    profile.password,
                    remotePath,
                    profile.passiveMode,
                    indexFile.absolutePath
                )
            }.getOrNull()
            if (ipcRes != null) return ipcRes
        }
        if (NativeEngine.isLoaded) {
            val jniRes = runCatching {
                NativeEngine.nativeFtpConnectAndList(
                    profile.host,
                    profile.port,
                    profile.username,
                    profile.password,
                    remotePath,
                    profile.passiveMode,
                    indexFile.absolutePath
                )
            }.getOrNull()
            if (jniRes != null) return jniRes
        }
        return FtpClientEngine.connectAndListToBin(
            profile.host,
            profile.port,
            profile.username,
            profile.password,
            remotePath,
            profile.passiveMode,
            indexFile.absolutePath
        )
    }

    private fun ftpDownloadSingle(
        profile: FtpProfile,
        remoteFilePath: String,
        localDestPath: String,
        fuseBypass: Boolean
    ): Boolean {
        val service = shizukuManager.getService()
        if (service != null) {
            val res = runCatching {
                service.ftpDownload(
                    profile.host, profile.port, profile.username, profile.password,
                    remoteFilePath, localDestPath, profile.passiveMode, fuseBypass
                )
            }.getOrNull()
            if (res != null) return res
        }
        if (NativeEngine.isLoaded) {
            val resolvedDest = CoreArchiveEngine.resolveFusePath(localDestPath, fuseBypass)
            File(resolvedDest).parentFile?.mkdirs()
            val res = runCatching {
                NativeEngine.nativeFtpDownload(
                    profile.host, profile.port, profile.username, profile.password,
                    remoteFilePath, resolvedDest, profile.passiveMode
                )
            }.getOrNull()
            if (res != null) return res
        }
        return FtpClientEngine.downloadFile(
            profile.host, profile.port, profile.username, profile.password,
            remoteFilePath, localDestPath, profile.passiveMode, fuseBypass
        )
    }

    private fun ftpUploadSingle(
        profile: FtpProfile,
        localFilePath: String,
        remoteDestPath: String,
        fuseBypass: Boolean
    ): Boolean {
        val service = shizukuManager.getService()
        if (service != null) {
            val res = runCatching {
                service.ftpUpload(
                    profile.host, profile.port, profile.username, profile.password,
                    localFilePath, remoteDestPath, profile.passiveMode, fuseBypass
                )
            }.getOrNull()
            if (res != null) return res
        }
        if (NativeEngine.isLoaded) {
            val resolvedSrc = CoreArchiveEngine.resolveFusePath(localFilePath, fuseBypass)
            val res = runCatching {
                NativeEngine.nativeFtpUpload(
                    profile.host, profile.port, profile.username, profile.password,
                    resolvedSrc, remoteDestPath, profile.passiveMode
                )
            }.getOrNull()
            if (res != null) return res
        }
        return FtpClientEngine.uploadFile(
            profile.host, profile.port, profile.username, profile.password,
            localFilePath, remoteDestPath, profile.passiveMode, fuseBypass
        )
    }

    private fun ftpDeleteSingle(
        profile: FtpProfile,
        remotePath: String,
        isDirectory: Boolean
    ): Boolean {
        val service = shizukuManager.getService()
        if (service != null) {
            val res = runCatching {
                service.ftpDelete(
                    profile.host, profile.port, profile.username, profile.password,
                    remotePath, isDirectory, profile.passiveMode
                )
            }.getOrNull()
            if (res != null) return res
        }
        if (NativeEngine.isLoaded) {
            val res = runCatching {
                NativeEngine.nativeFtpDelete(
                    profile.host, profile.port, profile.username, profile.password,
                    remotePath, isDirectory, profile.passiveMode
                )
            }.getOrNull()
            if (res != null) return res
        }
        return FtpClientEngine.deleteRemote(
            profile.host, profile.port, profile.username, profile.password,
            remotePath, isDirectory, profile.passiveMode
        )
    }

    private fun ftpRenameSingle(
        profile: FtpProfile,
        oldRemotePath: String,
        newRemotePath: String
    ): Boolean {
        val service = shizukuManager.getService()
        if (service != null) {
            val res = runCatching {
                service.ftpRename(
                    profile.host, profile.port, profile.username, profile.password,
                    oldRemotePath, newRemotePath, profile.passiveMode
                )
            }.getOrNull()
            if (res != null) return res
        }
        if (NativeEngine.isLoaded) {
            val res = runCatching {
                NativeEngine.nativeFtpRename(
                    profile.host, profile.port, profile.username, profile.password,
                    oldRemotePath, newRemotePath, profile.passiveMode
                )
            }.getOrNull()
            if (res != null) return res
        }
        return FtpClientEngine.renameRemote(
            profile.host, profile.port, profile.username, profile.password,
            oldRemotePath, newRemotePath
        )
    }

    private fun ftpMkdirSingle(profile: FtpProfile, remotePath: String): Boolean {
        val service = shizukuManager.getService()
        if (service != null) {
            val res = runCatching {
                service.ftpMkdir(
                    profile.host, profile.port, profile.username, profile.password,
                    remotePath, profile.passiveMode
                )
            }.getOrNull()
            if (res != null) return res
        }
        if (NativeEngine.isLoaded) {
            val res = runCatching {
                NativeEngine.nativeFtpMkdir(
                    profile.host, profile.port, profile.username, profile.password,
                    remotePath, profile.passiveMode
                )
            }.getOrNull()
            if (res != null) return res
        }
        return FtpClientEngine.mkdirRemote(
            profile.host, profile.port, profile.username, profile.password,
            remotePath
        )
    }

    private fun downloadRemoteTree(
        profile: FtpProfile,
        remotePath: String,
        isDirectory: Boolean,
        localDestParentDir: String,
        fuseBypass: Boolean
    ): Boolean {
        val name = remotePath.trimEnd('/').substringAfterLast('/').ifEmpty { "ftp_item" }
        if (!isDirectory) {
            val localTarget = if (localDestParentDir.endsWith("/")) {
                "$localDestParentDir$name"
            } else {
                "$localDestParentDir/$name"
            }
            return ftpDownloadSingle(profile, remotePath, localTarget, fuseBypass)
        }

        val childLocalDir = if (localDestParentDir.endsWith("/")) {
            "$localDestParentDir$name"
        } else {
            "$localDestParentDir/$name"
        }
        shizukuManager.getService()?.let {
            runCatching { it.createDirectory(childLocalDir, fuseBypass) }
        } ?: CoreArchiveEngine.createDirectory(childLocalDir, fuseBypass)

        val scratchIdx = File(appContext.cacheDir, "zrust_ftp_dl_${System.nanoTime()}.bin")
        val listRes = ftpListRaw(profile, remotePath, scratchIdx)
        if (listRes.startsWith("ERROR:")) {
            scratchIdx.delete()
            return false
        }
        val children = BinaryIndexCodec.readIndexMapped(File(listRes))
        scratchIdx.delete()
        var ok = true
        for (child in children) {
            if (!downloadRemoteTree(profile, child.path, child.isDirectory, childLocalDir, fuseBypass)) {
                ok = false
            }
        }
        return ok
    }

    private fun uploadLocalTree(
        profile: FtpProfile,
        localFile: File,
        remoteDestParentDir: String,
        fuseBypass: Boolean
    ): Boolean {
        if (!localFile.exists()) return false
        val targetRemote = FtpClientEngine.joinRemotePath(remoteDestParentDir, localFile.name)
        if (localFile.isFile) {
            return ftpUploadSingle(profile, localFile.absolutePath, targetRemote, fuseBypass)
        }
        if (localFile.isDirectory) {
            ftpMkdirSingle(profile, targetRemote)
            val children = localFile.listFiles() ?: return true
            var ok = true
            for (child in children) {
                if (!uploadLocalTree(profile, child, targetRemote, fuseBypass)) {
                    ok = false
                }
            }
            return ok
        }
        return false
    }

    private fun resolveUriDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun readTextLowMemory(node: FileNode, fuseBypass: Boolean): TextViewerState? {
        return runCatching {
            val raw = File(node.path)
            val service = shizukuManager.getService()
            val readableFile: File = if (raw.exists() && raw.canRead()) {
                raw
            } else {
                val stageDir = File(appContext.cacheDir, "text_stage").apply { mkdirs() }
                val staged = File(stageDir, raw.name)
                if (staged.exists()) staged.delete()
                val copied = if (service != null) {
                    runCatching {
                        service.copyOrMove(arrayOf(node.path), stageDir.absolutePath, false, fuseBypass)
                    }.getOrDefault(false)
                } else {
                    false
                }
                if (copied && staged.exists()) staged else return null
            }
            readTextFromFile(
                file = readableFile,
                displayPath = node.path,
                displayName = node.name,
                remoteLabel = null
            )
        }.getOrNull()
    }

    private fun readTextFromFile(
        file: File,
        displayPath: String,
        displayName: String,
        remoteLabel: String?,
        encoding: TextViewerEncoding = TextViewerEncoding.UTF_8,
        forceReadOnly: Boolean = false
    ): TextViewerState? {
        return runCatching {
            activeTextSourceFile = file
            val charset = runCatching { Charset.forName(encoding.charsetName) }.getOrDefault(Charsets.UTF_8)
            val maxBytes = 2 * 1024 * 1024
            var bytesRead = 0
            var truncated = false
            val lines = ArrayList<String>(256)
            BufferedReader(InputStreamReader(FileInputStream(file), charset), 32 * 1024).use { br ->
                var line: String? = br.readLine()
                while (line != null) {
                    bytesRead += line.length + 1
                    if (bytesRead > maxBytes) {
                        truncated = true
                        break
                    }
                    lines.add(line)
                    line = br.readLine()
                }
            }
            if (lines.isEmpty()) lines.add("")
            TextViewerState(
                filePath = displayPath,
                fileName = displayName,
                lines = lines,
                truncated = truncated,
                editable = !forceReadOnly && !truncated && file.length() <= 1024 * 1024,
                remoteLabel = remoteLabel,
                encoding = encoding,
                stagedFilePath = file.absolutePath
            )
        }.getOrNull()
    }

    private fun launchTrackedOperation(
        title: String,
        detail: String,
        fuseBypassed: Boolean,
        block: suspend () -> Pair<Boolean, String>
    ) {
        activeOpJob?.cancel()
        pollingJob?.cancel()
        transferCancelled.set(false)
        batchConflictAction = null
        conflictDeferred?.cancel()
        conflictDeferred = null

        val startTimeNs = System.nanoTime()
        _uiState.update {
            it.copy(
                isProgressMinimized = false,
                pendingConflictPrompt = null,
                operationProgress = OperationProgress(
                    title = title,
                    detail = detail,
                    status = OpStatus.RUNNING,
                    activeThreads = CoreArchiveEngine.thermalThreadCap(),
                    fuseBypassed = fuseBypassed
                )
            )
        }

        pollingJob = viewModelScope.launch(Dispatchers.IO) {
            var lastBytes = 0L
            var lastTickNs = startTimeNs
            var smoothedMBps = 0.0
            while (isActive) {
                delay(100L)
                val snap = shizukuManager.getService()?.let {
                    runCatching { it.getProgress() }.getOrNull()
                } ?: CoreArchiveEngine.getProgressSnapshot()

                if (snap.size >= 5) {
                    val nowNs = System.nanoTime()
                    val dtSec = ((nowNs - lastTickNs).coerceAtLeast(1L)) / 1_000_000_000.0
                    val processed = snap[0]
                    val total = snap[1]
                    val filesDone = snap[2]
                    val filesAll = snap[3]
                    val status = OpStatus.fromCode(snap[4])

                    val deltaBytes = (processed - lastBytes).coerceAtLeast(0L)
                    val instMBps = (deltaBytes / (1024.0 * 1024.0)) / dtSec
                    smoothedMBps = if (smoothedMBps == 0.0) instMBps else (smoothedMBps * 0.7 + instMBps * 0.3)
                    lastBytes = processed
                    lastTickNs = nowNs

                    val remainingBytes = (total - processed).coerceAtLeast(0L)
                    val eta = if (smoothedMBps > 0.05) {
                        ((remainingBytes / (1024.0 * 1024.0)) / smoothedMBps).toLong()
                    } else 0L

                    _uiState.update { state ->
                        state.copy(
                            operationProgress = OperationProgress(
                                title = title,
                                detail = detail,
                                bytesProcessed = processed,
                                bytesTotal = total,
                                filesProcessed = filesDone,
                                filesTotal = filesAll,
                                status = status,
                                speedMBps = smoothedMBps,
                                etaSeconds = eta,
                                activeThreads = CoreArchiveEngine.thermalThreadCap(),
                                fuseBypassed = fuseBypassed
                            )
                        )
                    }
                }
            }
        }

        activeOpJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { block() }
            pollingJob?.cancel()
            conflictDeferred?.cancel()
            conflictDeferred = null
            _uiState.update {
                it.copy(
                    operationProgress = null,
                    isProgressMinimized = false,
                    pendingConflictPrompt = null,
                    errorOrStatusMessage = result.second
                )
            }
            reloadAllPanels()
        }
    }

    private fun isFuseBypassActive(): Boolean {
        return preferences.value.fuseBypassEnabled && shizukuStatus.value == ShizukuStatus.ACTIVE_PRIVILEGED
    }

    private fun resolveIndexFile(panelIndex: Int): File {
        val fileName = "zrust_index_p$panelIndex.bin"
        if (shizukuStatus.value == ShizukuStatus.ACTIVE_PRIVILEGED) {
            val tmp = File("/data/local/tmp/$fileName")
            if (tmp.parentFile?.canWrite() == true || tmp.exists()) {
                return tmp
            }
        }
        return File(appContext.cacheDir, fileName)
    }

    private fun resolveAnalysisFile(): File {
        if (shizukuStatus.value == ShizukuStatus.ACTIVE_PRIVILEGED) {
            val tmp = File("/data/local/tmp/zrust_analyze.bin")
            if (tmp.parentFile?.canWrite() == true || tmp.exists()) {
                return tmp
            }
        }
        return File(appContext.cacheDir, "zrust_analyze.bin")
    }

    private fun sortNodes(nodes: List<FileNode>, field: SortField, ascending: Boolean): List<FileNode> {
        val comparator = Comparator<FileNode> { a, b ->
            if (a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            val cmp = when (field) {
                SortField.NAME -> a.name.lowercase().compareTo(b.name.lowercase())
                SortField.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                SortField.DATE -> a.lastModifiedMs.compareTo(b.lastModifiedMs)
                SortField.TYPE -> {
                    val extA = a.name.substringAfterLast('.', "").lowercase()
                    val extB = b.name.substringAfterLast('.', "").lowercase()
                    val c = extA.compareTo(extB)
                    if (c != 0) c else a.name.lowercase().compareTo(b.name.lowercase())
                }
            }
            if (ascending) cmp else -cmp
        }
        return nodes.sortedWith(comparator)
    }

    private fun scheduleStartupUpdateCheck() {
        viewModelScope.launch {
            delay(1800)
            val prefs = runCatching { settingsRepo.preferencesFlow.first() }.getOrNull() ?: return@launch
            if (prefs.autoCheckUpdates) {
                val nowMs = System.currentTimeMillis()
                if (nowMs - prefs.lastUpdateCheckMs >= updateCooldownMs) {
                    checkForAppUpdate(manual = false)
                }
            }
        }
    }

    fun checkForAppUpdate(manual: Boolean = true) {
        if (_uiState.value.appUpdateStatus is AppUpdateStatus.Downloading) return
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            if (manual) {
                _uiState.update { it.copy(appUpdateStatus = AppUpdateStatus.Checking) }
            }
            val prefs = runCatching { settingsRepo.preferencesFlow.first() }.getOrDefault(preferences.value)
            val result = withContext(Dispatchers.IO) {
                AppUpdateManager.checkLatestReleaseWithEtag(
                    repoSlug = prefs.updateRepo,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    includePreReleases = prefs.includePreReleases,
                    ifNoneMatchEtag = if (manual) null else prefs.updateEtag.ifBlank { null }
                )
            }
            val nowMs = System.currentTimeMillis()
            result.onSuccess { checkResult ->
                settingsRepo.setLastUpdateCheckMs(nowMs)
                when (checkResult) {
                    AppUpdateManager.CheckResult.NotModified -> {
                        if (manual) {
                            _uiState.update {
                                it.copy(
                                    appUpdateStatus = AppUpdateStatus.UpToDate(
                                        currentVersion = BuildConfig.VERSION_NAME,
                                        latestVersion = BuildConfig.VERSION_NAME,
                                        checkedAtMs = nowMs
                                    )
                                )
                            }
                        }
                    }
                    is AppUpdateManager.CheckResult.Checked -> {
                        val release = checkResult.release
                        val updateAvailable = checkResult.updateAvailable
                        checkResult.etag?.let { settingsRepo.setUpdateEtag(it) }
                        if (updateAvailable) {
                            if (!manual && release.tagName == prefs.skippedUpdateTag) {
                                return@onSuccess
                            }
                            val alreadyDownloaded = withContext(Dispatchers.IO) {
                                AppUpdateManager.findAlreadyDownloadedApk(appContext, release)
                            }
                            val nextStatus = if (alreadyDownloaded != null) {
                                AppUpdateStatus.Downloaded(release, alreadyDownloaded.first, alreadyDownloaded.second)
                            } else {
                                AppUpdateStatus.UpdateAvailable(
                                    currentVersion = BuildConfig.VERSION_NAME,
                                    release = release,
                                    checkedAtMs = nowMs
                                )
                            }
                            _uiState.update {
                                it.copy(
                                    appUpdateStatus = nextStatus,
                                    floatingUpdateRelease = release
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    appUpdateStatus = AppUpdateStatus.UpToDate(
                                        currentVersion = BuildConfig.VERSION_NAME,
                                        latestVersion = release.tagName,
                                        checkedAtMs = nowMs,
                                        releaseNotes = release.body,
                                        htmlUrl = release.htmlUrl
                                    ),
                                    floatingUpdateRelease = null
                                )
                            }
                        }
                    }
                }
            }.onFailure { err ->
                if (manual) {
                    _uiState.update {
                        it.copy(
                            appUpdateStatus = AppUpdateStatus.Error(
                                message = err.message ?: "Unable to check for updates"
                            )
                        )
                    }
                }
            }
        }
    }

    fun dismissFloatingUpdatePill() {
        _uiState.update { it.copy(floatingUpdateRelease = null) }
    }

    fun openUpdateChangelog(release: AppReleaseInfo, forceReload: Boolean = false) {
        val state = _uiState.value
        val alreadyCachedForTag = !forceReload &&
            cachedChangelogTag == release.tagName &&
            state.changelogCommits.isNotEmpty()
        _uiState.update {
            it.copy(
                changelogSheetRelease = release,
                changelogError = null,
                isLoadingChangelog = !alreadyCachedForTag,
                changelogCommits = if (alreadyCachedForTag) it.changelogCommits else emptyList(),
                changelogCompareUrl = if (alreadyCachedForTag) it.changelogCompareUrl else null,
                changelogSourceLabel = if (alreadyCachedForTag) it.changelogSourceLabel else ""
            )
        }
        if (alreadyCachedForTag) return

        changelogJob?.cancel()
        changelogJob = viewModelScope.launch {
            val prefs = runCatching { settingsRepo.preferencesFlow.first() }.getOrDefault(preferences.value)
            val res = withContext(Dispatchers.IO) {
                AppUpdateManager.fetchChangelog(
                    repoSlug = prefs.updateRepo,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    latestTag = release.tagName
                )
            }
            res.onSuccess { bundle ->
                cachedChangelogTag = release.tagName
                _uiState.update {
                    if (it.changelogSheetRelease?.tagName != release.tagName) it
                    else it.copy(
                        isLoadingChangelog = false,
                        changelogCommits = bundle.commits,
                        changelogCompareUrl = bundle.compareUrl,
                        changelogSourceLabel = bundle.sourceLabel,
                        changelogError = if (bundle.commits.isEmpty()) "No commit history found" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    if (it.changelogSheetRelease?.tagName != release.tagName) it
                    else it.copy(
                        isLoadingChangelog = false,
                        changelogError = err.message ?: "Unable to fetch commit history"
                    )
                }
            }
        }
    }

    fun retryLoadChangelog() {
        val release = _uiState.value.changelogSheetRelease ?: return
        openUpdateChangelog(release, forceReload = true)
    }

    fun closeUpdateChangelog() {
        _uiState.update { it.copy(changelogSheetRelease = null) }
    }

    fun skipUpdateVersion(tagName: String) {
        viewModelScope.launch {
            settingsRepo.setSkippedUpdateTag(tagName)
            _uiState.update {
                it.copy(
                    floatingUpdateRelease = null,
                    changelogSheetRelease = null,
                    errorOrStatusMessage = "Skipped version $tagName"
                )
            }
        }
    }

    fun toggleFloatingUpButton() {
        viewModelScope.launch {
            settingsRepo.setShowFloatingUpButton(!preferences.value.showFloatingUpButton)
        }
    }

    fun downloadAvailableUpdate(explicitRelease: AppReleaseInfo? = null) {
        val current = _uiState.value.appUpdateStatus
        val release: AppReleaseInfo = explicitRelease ?: when (current) {
            is AppUpdateStatus.UpdateAvailable -> current.release
            is AppUpdateStatus.Error -> current.previousRelease ?: return
            is AppUpdateStatus.Downloaded -> {
                installDownloadedUpdate()
                return
            }
            else -> _uiState.value.floatingUpdateRelease ?: _uiState.value.changelogSheetRelease ?: return
        }
        if (current is AppUpdateStatus.Downloaded && current.release.tagName == release.tagName) {
            installDownloadedUpdate()
            return
        }

        updateDownloadJob?.cancel()
        updateDownloadCancelled.set(false)
        _uiState.update {
            it.copy(
                appUpdateStatus = AppUpdateStatus.Downloading(
                    release = release,
                    bytesDownloaded = 0L,
                    totalBytes = release.apkSizeBytes,
                    speedMBps = 0.0
                )
            )
        }

        updateDownloadJob = viewModelScope.launch {
            val dlResult = withContext(Dispatchers.IO) {
                AppUpdateManager.downloadApk(
                    context = appContext,
                    release = release,
                    isCancelled = { updateDownloadCancelled.get() },
                    onProgress = { bytes, total, speed ->
                        _uiState.update {
                            it.copy(
                                appUpdateStatus = AppUpdateStatus.Downloading(
                                    release = release,
                                    bytesDownloaded = bytes,
                                    totalBytes = total,
                                    speedMBps = speed
                                )
                            )
                        }
                    }
                )
            }

            dlResult.onSuccess { (apkFile, shaHex) ->
                _uiState.update {
                    it.copy(
                        appUpdateStatus = AppUpdateStatus.Downloaded(
                            release = release,
                            apkFile = apkFile,
                            verifiedSha256 = shaHex
                        )
                    )
                }
                installDownloadedUpdate()
            }.onFailure { err ->
                if (updateDownloadCancelled.get()) {
                    _uiState.update {
                        it.copy(
                            appUpdateStatus = AppUpdateStatus.UpdateAvailable(
                                currentVersion = BuildConfig.VERSION_NAME,
                                release = release,
                                checkedAtMs = System.currentTimeMillis()
                            ),
                            errorOrStatusMessage = "Update download cancelled"
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            appUpdateStatus = AppUpdateStatus.Error(
                                message = err.message ?: "Failed to download update APK",
                                previousRelease = release
                            )
                        )
                    }
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadCancelled.set(true)
        updateDownloadJob?.cancel()
    }

    fun installDownloadedUpdate() {
        val status = _uiState.value.appUpdateStatus
        if (status !is AppUpdateStatus.Downloaded) return
        if (!status.apkFile.exists()) {
            _uiState.update {
                it.copy(
                    appUpdateStatus = AppUpdateStatus.UpdateAvailable(
                        currentVersion = BuildConfig.VERSION_NAME,
                        release = status.release,
                        checkedAtMs = System.currentTimeMillis()
                    ),
                    errorOrStatusMessage = "Downloaded update file missing; tap Download APK again"
                )
            }
            return
        }

        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                PackageInstallerHelper.installPackage(
                    context = appContext,
                    packagePath = status.apkFile.absolutePath,
                    shizukuService = shizukuManager.getService(),
                    fuseBypass = false
                )
            }
            when (outcome) {
                is PackageInstallOutcome.Started -> showMessage(outcome.message)
                PackageInstallOutcome.NeedsInstallPermission ->
                    _uiState.update { it.copy(needsUnknownSourcesPermission = true) }
                is PackageInstallOutcome.Failed -> showMessage(outcome.reason)
            }
        }
    }

    fun toggleAutoCheckUpdates() {
        viewModelScope.launch {
            settingsRepo.setAutoCheckUpdates(!preferences.value.autoCheckUpdates)
        }
    }

    fun toggleIncludePreReleases() {
        viewModelScope.launch {
            val next = !preferences.value.includePreReleases
            settingsRepo.setIncludePreReleases(next)
            if (_uiState.value.showSettingsSheet) {
                delay(100)
                checkForAppUpdate(manual = true)
            }
        }
    }

    fun setUpdateRepo(repo: String) {
        val normalized = AppUpdateManager.normalizeRepoSlug(repo) ?: return
        viewModelScope.launch {
            settingsRepo.setUpdateRepo(normalized)
            if (_uiState.value.showSettingsSheet) {
                delay(100)
                checkForAppUpdate(manual = true)
            }
        }
    }

    fun setDefaultArchiveSettings(format: CreateArchiveFormat, compression: CompressionLevel) {
        viewModelScope.launch {
            settingsRepo.setDefaultArchiveSettings(format, compression)
        }
    }

    private fun stripArchiveExtensions(name: String): String {
        val lower = name.lowercase()
        val multiExts = listOf(".tar.gz", ".tar.bz2", ".tar.xz")
        for (ext in multiExts) {
            if (lower.endsWith(ext)) return name.dropLast(ext.length)
        }
        return name.substringBeforeLast('.').ifEmpty { "${name}_extracted" }
    }
}
