package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.HardwareVitalsCollector
import com.example.data.TelemetryRepository
import com.example.data.local.PrivilegeBackendMode
import com.example.data.local.TelemetrySnapshotEntity
import com.example.data.local.ThemeMode
import com.example.data.local.UserPreferences
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.VoltPulseDatabase
import com.example.data.parser.LogcatCrashParser
import com.example.domain.model.ActivePrivilegeEngine
import com.example.domain.model.AppDeepMemoryDetail
import com.example.domain.model.AppPowerPolicy
import com.example.domain.model.CpuThermalSnapshot
import com.example.domain.model.CrashDropboxEntry
import com.example.domain.model.DevControlsState
import com.example.domain.model.FullBatteryReport
import com.example.domain.model.FullInstalledAppsReport
import com.example.domain.model.FullMemoryReport
import com.example.domain.model.HardwareVitals
import com.example.domain.model.LogcatEntry
import com.example.domain.model.PrivilegeState
import com.example.domain.model.ShizukuState
import com.example.domain.model.StandbyBucket
import com.example.shizuku.PrivilegedExecutor
import com.example.ui.util.TelemetryFormatters
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class BatterySubTab(val label: String) {
    APPS("Apps"),
    PARTIAL_WAKELOCKS("Partial WL"),
    KERNEL_WAKELOCKS("Kernel WL"),
    ALARMS("Alarms")
}

enum class BatteryAppSort(val label: String) {
    POWER("Power mAh"),
    WAKELOCK("Wakelocks"),
    CPU("CPU Time"),
    FOREGROUND("Screen Time")
}

enum class MemoryAppSort(val label: String) {
    PSS("Total PSS"),
    PRIVATE_DIRTY("Private"),
    RSS("RSS"),
    SWAP("ZRAM Swap")
}

enum class AppStorageSort(val label: String) {
    TOTAL_SIZE("Total Size"),
    APP_SIZE("App Size"),
    DATA_SIZE("Data Size"),
    CACHE_SIZE("Cache Size"),
    NAME("Name")
}

enum class AppCategoryFilter(val label: String) {
    ALL("All"),
    USER("User"),
    SYSTEM("System"),
    RUNNING("Running"),
    DISABLED("Disabled")
}

data class TelemetryUiState(
    val shizukuState: ShizukuState = ShizukuState.NotRunning,
    val privilegeState: PrivilegeState = PrivilegeState.Disconnected(
        shizukuState = ShizukuState.NotRunning,
        rootAvailable = false,
        rootDenied = false,
        mode = PrivilegeBackendMode.AUTO
    ),
    val hardwareVitals: HardwareVitals = HardwareVitals(),
    val batteryReport: FullBatteryReport? = null,
    val memoryReport: FullMemoryReport? = null,
    val installedAppsReport: FullInstalledAppsReport? = null,
    val isRefreshingBattery: Boolean = false,
    val isRefreshingMemory: Boolean = false,
    val isRefreshingApps: Boolean = false,
    val busyActionPackage: String? = null,
    val batchProgressLabel: String? = null,
    val batteryError: String? = null,
    val memoryError: String? = null,
    val appsError: String? = null,
    val selectedAppDeepMemory: AppDeepMemoryDetail? = null,
    val isLoadingDeepMemory: Boolean = false,
    val deepMemoryError: String? = null,
    // Background & Wakelock Power Controls Sheet
    val powerControlPolicy: AppPowerPolicy? = null,
    val isLoadingPowerPolicy: Boolean = false,
    val isMutatingPowerPolicy: Boolean = false,
    val powerPolicyError: String? = null,
    // CPU & Thermal Monitor
    val cpuThermalSnapshot: CpuThermalSnapshot = CpuThermalSnapshot(),
    val isPollingCpuThermal: Boolean = false,
    // Logcat, Crashes & Kernel dmesg
    val logcatEntries: List<LogcatEntry> = emptyList(),
    val isLogcatStreaming: Boolean = false,
    val isLogcatPaused: Boolean = false,
    val logcatPackageFilter: String? = null,
    val logcatResolvedPid: Int? = null,
    val recentCrashes: List<CrashDropboxEntry> = emptyList(),
    val isLoadingCrashes: Boolean = false,
    val crashesError: String? = null,
    val kernelDmesgLines: List<String> = emptyList(),
    val isLoadingDmesg: Boolean = false,
    val dmesgError: String? = null,
    // Developer & Root Quick Controls
    val devControlsState: DevControlsState = DevControlsState(),
    val isBusyDevControl: Boolean = false,
    val statusSnackbar: String? = null
)

class TelemetryViewModel(application: Application) : AndroidViewModel(application) {

    val privilegedExecutor = PrivilegedExecutor(application.applicationContext)
    val shizukuManager get() = privilegedExecutor.shizukuManager

    private val hardwareCollector = HardwareVitalsCollector(application.applicationContext)
    private val database = VoltPulseDatabase.getInstance(application.applicationContext)
    private val repository = TelemetryRepository(
        hardwareCollector = hardwareCollector,
        executor = privilegedExecutor,
        snapshotDao = database.snapshotDao()
    )
    private val prefsRepo = UserPreferencesRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(TelemetryUiState())
    val uiState: StateFlow<TelemetryUiState> = _uiState.asStateFlow()

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = UserPreferences()
    )

    val recentSnapshots: StateFlow<List<TelemetrySnapshotEntity>> = repository.recentSnapshots.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    private var pollingJob: Job? = null
    private var cpuThermalJob: Job? = null
    private var logcatJob: Job? = null
    private var lastConnectedEngine: ActivePrivilegeEngine = ActivePrivilegeEngine.NONE

    companion object {
        private const val MAX_LOGCAT_RING_SIZE = 1000
    }

    init {
        privilegedExecutor.start()

        viewModelScope.launch {
            privilegedExecutor.shizukuManager.state.collectLatest { shizuku ->
                _uiState.update { it.copy(shizukuState = shizuku) }
            }
        }

        viewModelScope.launch {
            privilegedExecutor.privilegeState.collectLatest { privState ->
                _uiState.update { it.copy(privilegeState = privState) }
                if (privState is PrivilegeState.Connected && privState.engine != lastConnectedEngine) {
                    lastConnectedEngine = privState.engine
                    refreshPrivilegedTelemetry()
                    refreshDevControls()
                } else if (privState !is PrivilegeState.Connected) {
                    lastConnectedEngine = ActivePrivilegeEngine.NONE
                }
            }
        }

        viewModelScope.launch {
            preferences.collectLatest { prefs ->
                if (privilegedExecutor.mode.value != prefs.privilegeMode) {
                    privilegedExecutor.setMode(prefs.privilegeMode)
                }
                startHardwarePolling(prefs.pollIntervalSeconds)
            }
        }
    }

    private fun startHardwarePolling(intervalSeconds: Int) {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            captureHardwareTick()
            if (intervalSeconds <= 0) return@launch
            while (isActive) {
                delay(intervalSeconds * 1000L)
                captureHardwareTick()
            }
        }
    }

    private suspend fun captureHardwareTick() {
        runCatching {
            val vitals = repository.collectAndStoreHardwareVitals()
            _uiState.update { it.copy(hardwareVitals = vitals) }
        }
    }

    // ── Privilege Engine Controls ───────────────────────────────────────────────

    fun setPrivilegeMode(mode: PrivilegeBackendMode) {
        viewModelScope.launch {
            prefsRepo.setPrivilegeMode(mode)
            privilegedExecutor.setMode(mode)
        }
    }

    fun requestRootAccess() {
        viewModelScope.launch {
            val granted = privilegedExecutor.requestRootAccess()
            if (granted) {
                _uiState.update { it.copy(statusSnackbar = "Direct Root (UID 0) access granted.") }
            } else {
                _uiState.update { it.copy(statusSnackbar = "Root access denied or `su` unavailable on this device.") }
            }
        }
    }

    fun requestShizukuPermission() {
        privilegedExecutor.requestShizukuPermission()
    }

    fun recheckPrivilege() {
        privilegedExecutor.refreshAll()
    }

    // ── Core Telemetry Refresh ──────────────────────────────────────────────────

    fun refreshAll() {
        viewModelScope.launch {
            captureHardwareTick()
            privilegedExecutor.refreshAll()
            if (privilegedExecutor.isReady) {
                refreshPrivilegedTelemetry()
                refreshDevControls()
            }
        }
    }

    fun refreshPrivilegedTelemetry() {
        refreshBatteryReport()
        refreshMemoryReport()
        refreshInstalledAppsReport()
    }

    fun refreshBatteryReport() {
        if (!privilegedExecutor.isReady) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingBattery = true, batteryError = null) }
            val result = repository.fetchFullBatteryReport()
            result.fold(
                onSuccess = { report ->
                    _uiState.update {
                        it.copy(
                            batteryReport = report,
                            isRefreshingBattery = false,
                            batteryError = null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isRefreshingBattery = false,
                            batteryError = err.message ?: "Failed to read battery stats"
                        )
                    }
                }
            )
        }
    }

    fun refreshMemoryReport() {
        if (!privilegedExecutor.isReady) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingMemory = true, memoryError = null) }
            val result = repository.fetchFullMemoryReport()
            result.fold(
                onSuccess = { report ->
                    _uiState.update { state ->
                        val pssMap = report.apps.associate { it.packageName to it.totalPssKb }
                        val updatedAppsReport = state.installedAppsReport?.let { appsRep ->
                            appsRep.copy(
                                apps = appsRep.apps.map { app ->
                                    val pss = pssMap[app.packageName] ?: 0L
                                    app.copy(isRunning = pss > 0L, ramPssKb = pss)
                                }
                            )
                        }
                        state.copy(
                            memoryReport = report,
                            installedAppsReport = updatedAppsReport ?: state.installedAppsReport,
                            isRefreshingMemory = false,
                            memoryError = null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isRefreshingMemory = false,
                            memoryError = err.message ?: "Failed to read memory info"
                        )
                    }
                }
            )
        }
    }

    fun refreshInstalledAppsReport() {
        if (!privilegedExecutor.isReady) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingApps = true, appsError = null) }
            val runningMap = _uiState.value.memoryReport?.apps
                ?.associate { it.packageName to it.totalPssKb }
                ?: emptyMap()
            val result = repository.fetchFullInstalledAppsReport(runningMap)
            result.fold(
                onSuccess = { report ->
                    _uiState.update {
                        it.copy(
                            installedAppsReport = report,
                            isRefreshingApps = false,
                            appsError = null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isRefreshingApps = false,
                            appsError = err.message ?: "Failed to read installed apps & storage sizes"
                        )
                    }
                }
            )
        }
    }

    private suspend fun updateSinglePackageStorageInState(
        packageName: String,
        forceStopped: Boolean = false,
        disabledState: Boolean? = null
    ) {
        val apkPath = _uiState.value.installedAppsReport?.apps
            ?.firstOrNull { it.packageName == packageName }
            ?.apkPath
            .orEmpty()
        val freshSizes = repository.querySinglePackageSize(packageName, apkPath)
        _uiState.update { state ->
            val report = state.installedAppsReport ?: return@update state
            val updatedList = report.apps.map { app ->
                if (app.packageName != packageName) app
                else app.copy(
                    appSizeBytes = freshSizes?.appBytes ?: app.appSizeBytes,
                    dataSizeBytes = freshSizes?.dataBytes ?: app.dataSizeBytes,
                    cacheSizeBytes = freshSizes?.cacheBytes ?: app.cacheSizeBytes,
                    isRunning = if (forceStopped) false else app.isRunning,
                    ramPssKb = if (forceStopped) 0L else app.ramPssKb,
                    isDisabled = disabledState ?: app.isDisabled
                )
            }
            state.copy(
                installedAppsReport = report.copy(
                    apps = updatedList,
                    totalAppBytes = updatedList.sumOf { it.appSizeBytes },
                    totalDataBytes = updatedList.sumOf { it.dataSizeBytes },
                    totalCacheBytes = updatedList.sumOf { it.cacheSizeBytes }
                )
            )
        }
    }

    fun loadAppDeepMemory(packageName: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedAppDeepMemory = null,
                    isLoadingDeepMemory = true,
                    deepMemoryError = null
                )
            }
            val result = repository.fetchAppDeepMemoryDetail(packageName)
            result.fold(
                onSuccess = { detail ->
                    _uiState.update {
                        it.copy(
                            selectedAppDeepMemory = detail,
                            isLoadingDeepMemory = false,
                            deepMemoryError = null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingDeepMemory = false,
                            deepMemoryError = err.message ?: "Failed to inspect app memory"
                        )
                    }
                }
            )
        }
    }

    // ── Single & Batch App Actions ──────────────────────────────────────────────

    fun resetBatteryStats() {
        viewModelScope.launch {
            val res = repository.resetBatteryStats()
            res.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusSnackbar = "Battery stats baseline reset.") }
                    refreshBatteryReport()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusSnackbar = "Reset failed: ${err.message}") }
                }
            )
        }
    }

    fun forceStopPackage(packageName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(busyActionPackage = packageName) }
            val res = repository.forceStopApp(packageName)
            res.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusSnackbar = "Killed $packageName", busyActionPackage = null) }
                    delay(350L)
                    updateSinglePackageStorageInState(packageName, forceStopped = true)
                    refreshMemoryReport()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusSnackbar = "Kill failed: ${err.message}", busyActionPackage = null) }
                }
            )
        }
    }

    fun clearPackageCache(packageName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(busyActionPackage = packageName) }
            val res = repository.clearAppCache(packageName)
            res.fold(
                onSuccess = {
                    delay(450L)
                    updateSinglePackageStorageInState(packageName)
                    _uiState.update { it.copy(statusSnackbar = "Cleared cache for $packageName", busyActionPackage = null) }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusSnackbar = "Clear cache failed: ${err.message}", busyActionPackage = null) }
                }
            )
        }
    }

    fun clearPackageData(packageName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(busyActionPackage = packageName) }
            val res = repository.clearAppData(packageName)
            res.fold(
                onSuccess = {
                    delay(500L)
                    updateSinglePackageStorageInState(packageName, forceStopped = true)
                    _uiState.update { it.copy(statusSnackbar = "Cleared all data for $packageName", busyActionPackage = null) }
                    refreshMemoryReport()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusSnackbar = "Clear data failed: ${err.message}", busyActionPackage = null) }
                }
            )
        }
    }

    fun setPackageEnabled(packageName: String, enabled: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(busyActionPackage = packageName) }
            val res = repository.setAppEnabled(packageName, enabled)
            res.fold(
                onSuccess = {
                    delay(350L)
                    updateSinglePackageStorageInState(packageName, forceStopped = !enabled, disabledState = !enabled)
                    val verb = if (enabled) "Enabled" else "Disabled"
                    _uiState.update { it.copy(statusSnackbar = "$verb $packageName", busyActionPackage = null) }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusSnackbar = "Action failed: ${err.message}", busyActionPackage = null) }
                }
            )
        }
    }

    fun batchKillPackages(packages: Set<String>) {
        if (packages.isEmpty() || !privilegedExecutor.isReady) return
        viewModelScope.launch {
            var successCount = 0
            val total = packages.size
            packages.forEachIndexed { idx, pkg ->
                _uiState.update { it.copy(batchProgressLabel = "Killing ${idx + 1}/$total…") }
                if (repository.forceStopApp(pkg).isSuccess) {
                    successCount++
                    updateSinglePackageStorageInState(pkg, forceStopped = true)
                }
            }
            _uiState.update {
                it.copy(
                    batchProgressLabel = null,
                    statusSnackbar = "Force-stopped $successCount of $total selected apps."
                )
            }
            refreshMemoryReport()
        }
    }

    fun batchClearCachePackages(packages: Set<String>) {
        if (packages.isEmpty() || !privilegedExecutor.isReady) return
        viewModelScope.launch {
            var successCount = 0
            val total = packages.size
            packages.forEachIndexed { idx, pkg ->
                _uiState.update { it.copy(batchProgressLabel = "Clearing cache ${idx + 1}/$total…") }
                if (repository.clearAppCache(pkg).isSuccess) {
                    successCount++
                    updateSinglePackageStorageInState(pkg)
                }
            }
            _uiState.update {
                it.copy(
                    batchProgressLabel = null,
                    statusSnackbar = "Cleared cache for $successCount of $total selected apps."
                )
            }
        }
    }

    fun trimAllAppCaches() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingApps = true) }
            val res = repository.trimAllAppCaches()
            res.fold(
                onSuccess = {
                    delay(700L)
                    _uiState.update { it.copy(statusSnackbar = "Trimmed reclaimable caches across all apps.") }
                    refreshInstalledAppsReport()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isRefreshingApps = false, statusSnackbar = "Trim caches failed: ${err.message}") }
                }
            )
        }
    }

    // ── Background & Wakelock Restrictions Sheet ────────────────────────────────

    fun loadAppPowerPolicy(packageName: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    powerControlPolicy = null,
                    isLoadingPowerPolicy = true,
                    powerPolicyError = null
                )
            }
            val res = repository.fetchAppPowerPolicy(packageName)
            res.fold(
                onSuccess = { policy ->
                    _uiState.update {
                        it.copy(
                            powerControlPolicy = policy,
                            isLoadingPowerPolicy = false,
                            powerPolicyError = null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingPowerPolicy = false,
                            powerPolicyError = err.message ?: "Unable to read app power policy"
                        )
                    }
                }
            )
        }
    }

    fun dismissPowerPolicySheet() {
        _uiState.update {
            it.copy(powerControlPolicy = null, isLoadingPowerPolicy = false, powerPolicyError = null)
        }
    }

    fun updateStandbyBucket(packageName: String, bucket: StandbyBucket) {
        viewModelScope.launch {
            _uiState.update { it.copy(isMutatingPowerPolicy = true) }
            val res = repository.setStandbyBucket(packageName, bucket)
            res.fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            powerControlPolicy = state.powerControlPolicy?.copy(standbyBucket = bucket),
                            isMutatingPowerPolicy = false,
                            statusSnackbar = "Set $packageName standby bucket to ${bucket.label}"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isMutatingPowerPolicy = false,
                            statusSnackbar = "Standby update failed: ${err.message}"
                        )
                    }
                }
            )
        }
    }

    fun toggleRunInBackground(packageName: String, allowed: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isMutatingPowerPolicy = true) }
            val res = repository.setAppOpAllowed(packageName, "RUN_ANY_IN_BACKGROUND", allowed)
            res.fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            powerControlPolicy = state.powerControlPolicy?.copy(runAnyInBackgroundAllowed = allowed),
                            isMutatingPowerPolicy = false,
                            statusSnackbar = if (allowed) "Allowed background execution" else "Restricted background execution"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(isMutatingPowerPolicy = false, statusSnackbar = "AppOps failed: ${err.message}")
                    }
                }
            )
        }
    }

    fun toggleWakeLockOp(packageName: String, allowed: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isMutatingPowerPolicy = true) }
            val res = repository.setAppOpAllowed(packageName, "WAKE_LOCK", allowed)
            res.fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            powerControlPolicy = state.powerControlPolicy?.copy(wakeLockAllowed = allowed),
                            isMutatingPowerPolicy = false,
                            statusSnackbar = if (allowed) "Allowed partial wakelocks" else "Ignored partial wakelocks for app"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(isMutatingPowerPolicy = false, statusSnackbar = "Wakelock op failed: ${err.message}")
                    }
                }
            )
        }
    }

    fun toggleDozeWhitelist(packageName: String, whitelisted: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isMutatingPowerPolicy = true) }
            val res = repository.setDozeWhitelist(packageName, whitelisted)
            res.fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            powerControlPolicy = state.powerControlPolicy?.copy(isDozeWhitelisted = whitelisted),
                            isMutatingPowerPolicy = false,
                            statusSnackbar = if (whitelisted) "Added to Doze whitelist" else "Removed from Doze whitelist"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(isMutatingPowerPolicy = false, statusSnackbar = "Doze whitelist failed: ${err.message}")
                    }
                }
            )
        }
    }

    // ── Live CPU & Thermal Monitor Polling (Lifecycle-Scoped) ───────────────────

    fun startCpuThermalPolling() {
        if (cpuThermalJob?.isActive == true) return
        _uiState.update { it.copy(isPollingCpuThermal = true) }
        cpuThermalJob = viewModelScope.launch {
            while (isActive) {
                runCatching {
                    val snap = repository.fetchCpuThermalSnapshot(_uiState.value.hardwareVitals.temperatureC)
                    _uiState.update { it.copy(cpuThermalSnapshot = snap) }
                }
                delay(1_500L)
            }
        }
    }

    fun stopCpuThermalPolling() {
        cpuThermalJob?.cancel()
        cpuThermalJob = null
        _uiState.update { it.copy(isPollingCpuThermal = false) }
    }

    // ── Live Logcat, Crash Dropbox & Kernel dmesg ───────────────────────────────

    fun startLogcatStream(packageFilter: String? = null) {
        logcatJob?.cancel()
        if (!privilegedExecutor.isReady) {
            _uiState.update {
                it.copy(
                    isLogcatStreaming = false,
                    logcatPackageFilter = packageFilter,
                    logcatResolvedPid = null
                )
            }
            return
        }
        logcatJob = viewModelScope.launch {
            val pid = if (!packageFilter.isNullOrBlank()) repository.resolvePackagePid(packageFilter) else null
            _uiState.update {
                it.copy(
                    isLogcatStreaming = true,
                    isLogcatPaused = false,
                    logcatPackageFilter = packageFilter,
                    logcatResolvedPid = pid,
                    logcatEntries = emptyList()
                )
            }
            val buffer = ArrayDeque<LogcatEntry>(MAX_LOGCAT_RING_SIZE)
            var pendingBatch = mutableListOf<LogcatEntry>()
            var lastEmitMs = System.currentTimeMillis()

            repository.streamLogcat(pid).collect { rawLine ->
                if (_uiState.value.isLogcatPaused) return@collect
                val parsed = LogcatCrashParser.parseLogcatLine(rawLine) ?: return@collect
                pendingBatch.add(parsed)
                val now = System.currentTimeMillis()
                if (pendingBatch.size >= 20 || now - lastEmitMs >= 200L) {
                    for (item in pendingBatch) {
                        if (buffer.size >= MAX_LOGCAT_RING_SIZE) buffer.removeFirst()
                        buffer.addLast(item)
                    }
                    pendingBatch = mutableListOf()
                    lastEmitMs = now
                    _uiState.update { it.copy(logcatEntries = buffer.toList()) }
                }
            }
            if (pendingBatch.isNotEmpty()) {
                for (item in pendingBatch) {
                    if (buffer.size >= MAX_LOGCAT_RING_SIZE) buffer.removeFirst()
                    buffer.addLast(item)
                }
                _uiState.update { it.copy(logcatEntries = buffer.toList()) }
            }
            _uiState.update { it.copy(isLogcatStreaming = false) }
        }
    }

    fun stopLogcatStream() {
        logcatJob?.cancel()
        logcatJob = null
        _uiState.update { it.copy(isLogcatStreaming = false) }
    }

    fun toggleLogcatPause() {
        _uiState.update { it.copy(isLogcatPaused = !it.isLogcatPaused) }
    }

    fun clearLogcatBuffer() {
        _uiState.update { it.copy(logcatEntries = emptyList()) }
    }

    fun refreshCrashes() {
        if (!privilegedExecutor.isReady) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingCrashes = true, crashesError = null) }
            repository.fetchRecentCrashes().fold(
                onSuccess = { list ->
                    _uiState.update { it.copy(recentCrashes = list, isLoadingCrashes = false, crashesError = null) }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isLoadingCrashes = false, crashesError = err.message) }
                }
            )
        }
    }

    fun refreshKernelDmesg() {
        if (!privilegedExecutor.isReady) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDmesg = true, dmesgError = null) }
            repository.fetchKernelDmesg().fold(
                onSuccess = { lines ->
                    _uiState.update { it.copy(kernelDmesgLines = lines, isLoadingDmesg = false, dmesgError = null) }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(isLoadingDmesg = false, dmesgError = err.message) }
                }
            )
        }
    }

    // ── Developer & Root Quick Controls ─────────────────────────────────────────

    fun refreshDevControls() {
        if (!privilegedExecutor.isReady) return
        viewModelScope.launch {
            repository.fetchDevControlsState().onSuccess { state ->
                _uiState.update { it.copy(devControlsState = state) }
            }
        }
    }

    fun setForceDoze(enable: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyDevControl = true) }
            repository.setForceDoze(enable).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isBusyDevControl = false,
                            statusSnackbar = if (enable) "Forced Deep Doze mode active." else "Restored normal Doze state."
                        )
                    }
                    refreshDevControls()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(isBusyDevControl = false, statusSnackbar = "Doze command failed: ${err.message}")
                    }
                }
            )
        }
    }

    fun setAnimationScale(scale: Float) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyDevControl = true) }
            repository.setAnimationScales(scale).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isBusyDevControl = false,
                            statusSnackbar = "Set system animation scales to ${scale}x."
                        )
                    }
                    refreshDevControls()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(isBusyDevControl = false, statusSnackbar = "Scale update failed: ${err.message}")
                    }
                }
            )
        }
    }

    fun dropKernelPageCaches() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyDevControl = true) }
            repository.dropKernelPageCaches().fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isBusyDevControl = false,
                            statusSnackbar = "Dropped kernel page caches & slab reclaimables (UID 0)."
                        )
                    }
                    captureHardwareTick()
                    refreshMemoryReport()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(isBusyDevControl = false, statusSnackbar = "Drop caches failed: ${err.message}")
                    }
                }
            )
        }
    }

    // ── Preferences & Diagnostics Export ────────────────────────────────────────

    fun showMessage(msg: String) {
        _uiState.update { it.copy(statusSnackbar = msg) }
    }

    fun clearLocalHistory() {
        viewModelScope.launch {
            repository.clearSnapshotHistory()
            _uiState.update { it.copy(statusSnackbar = "Cleared local telemetry snapshot history.") }
        }
    }

    fun setPollInterval(seconds: Int) {
        viewModelScope.launch { prefsRepo.setPollIntervalSeconds(seconds) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setShowSystemProcesses(show: Boolean) {
        viewModelScope.launch { prefsRepo.setShowSystemProcesses(show) }
    }

    fun setUseFahrenheit(useFahrenheit: Boolean) {
        viewModelScope.launch { prefsRepo.setUseFahrenheit(useFahrenheit) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(statusSnackbar = null) }
    }

    fun buildExportDiagnosticsText(): String {
        val st = _uiState.value
        val v = st.hardwareVitals
        val bat = st.batteryReport
        val mem = st.memoryReport
        val apps = st.installedAppsReport
        val sb = StringBuilder()
        sb.appendLine("=== SageDevTools Telemetry Diagnostics Report ===")
        sb.appendLine("Device: ${v.deviceModel} | ${v.androidVersion}")
        sb.appendLine("Kernel: ${v.kernelVersion}")
        sb.appendLine("Privilege Engine: ${st.privilegeState}")
        sb.appendLine()
        sb.appendLine("[Live Hardware Vitals]")
        sb.appendLine("Battery: ${v.batteryLevelPct}% (${v.statusLabel}, ${v.plugSource}, Health=${v.healthLabel})")
        sb.appendLine("Current: ${TelemetryFormatters.formatCurrentMa(v.currentNowMa)} | Voltage: ${v.voltageMv} mV | Power: ${TelemetryFormatters.formatPowerWatts(v.powerWatts)}")
        sb.appendLine("Temp: ${TelemetryFormatters.formatTemperature(v.temperatureC, false)}")
        sb.appendLine("Uptime: ${TelemetryFormatters.formatDuration(v.elapsedRealtimeMs)} | Deep Sleep: ${TelemetryFormatters.formatDuration(v.deepSleepMs)} (${String.format("%.1f%%", v.deepSleepPct)})")
        sb.appendLine("RAM: ${TelemetryFormatters.formatMemoryBytes(v.usedRamBytes)} / ${TelemetryFormatters.formatMemoryBytes(v.totalRamBytes)} (${String.format("%.1f%%", v.ramUsedPct)})")

        if (bat != null) {
            sb.appendLine()
            sb.appendLine("[Privileged Battery Stats Summary]")
            sb.appendLine("Time on Battery: ${TelemetryFormatters.formatDuration(bat.summary.timeOnBatteryMs)}")
            sb.appendLine("Screen On: ${TelemetryFormatters.formatDuration(bat.summary.screenOnTimeMs)} | Screen Off: ${TelemetryFormatters.formatDuration(bat.summary.screenOffTimeMs)}")
            sb.appendLine("Deep Sleep: ${TelemetryFormatters.formatDuration(bat.summary.deepSleepTimeMs)} (${String.format("%.1f%%", bat.summary.deepSleepRatioPct)})")
            sb.appendLine("Awake (Screen Off): ${TelemetryFormatters.formatDuration(bat.summary.awakeScreenOffTimeMs)}")
            sb.appendLine("Doze Light: ${TelemetryFormatters.formatDuration(bat.summary.lightDozeTimeMs)} | Doze Deep: ${TelemetryFormatters.formatDuration(bat.summary.deepDozeTimeMs)}")
            sb.appendLine("Top Battery Apps:")
            bat.apps.take(15).forEach { app ->
                sb.appendLine(" - ${app.appLabel} (${app.packageName}): ${TelemetryFormatters.formatMah(app.estimatedPowerMah)} | WL=${TelemetryFormatters.formatCompactDuration(app.partialWakelockMs)} (${app.partialWakelockCount}x) | CPU=${TelemetryFormatters.formatCompactDuration(app.totalCpuMs)}")
            }
        }

        if (mem != null) {
            sb.appendLine()
            sb.appendLine("[Privileged RAM Profiler]")
            sb.appendLine("Total: ${TelemetryFormatters.formatMemoryKb(mem.systemSummary.totalRamKb)} | Used: ${TelemetryFormatters.formatMemoryKb(mem.systemSummary.usedRamKb)} | Free: ${TelemetryFormatters.formatMemoryKb(mem.systemSummary.freeRamKb)} | ZRAM: ${TelemetryFormatters.formatMemoryKb(mem.systemSummary.zramPhysicalKb)}")
            sb.appendLine("Top Memory Apps (PSS):")
            mem.apps.take(15).forEach { app ->
                sb.appendLine(" - ${app.appLabel} (${app.packageName}): PSS=${TelemetryFormatters.formatMemoryKb(app.totalPssKb)} | RSS=${TelemetryFormatters.formatMemoryKb(app.rssKb)} | Swap=${TelemetryFormatters.formatMemoryKb(app.swapPssKb)} | ${app.primaryOomCategory.label}")
            }
        }

        if (apps != null) {
            sb.appendLine()
            sb.appendLine("[Installed Apps Storage (${apps.apps.size} packages)]")
            sb.appendLine("Total: ${TelemetryFormatters.formatMemoryBytes(apps.grandTotalBytes)} (App: ${TelemetryFormatters.formatMemoryBytes(apps.totalAppBytes)}, Data: ${TelemetryFormatters.formatMemoryBytes(apps.totalDataBytes)}, Cache: ${TelemetryFormatters.formatMemoryBytes(apps.totalCacheBytes)})")
            apps.apps.take(20).forEach { app ->
                sb.appendLine(" - ${app.packageName} (${app.appLabel}): Total=${TelemetryFormatters.formatMemoryBytes(app.totalSizeBytes)} | App=${TelemetryFormatters.formatMemoryBytes(app.appSizeBytes)} | Data=${TelemetryFormatters.formatMemoryBytes(app.dataSizeBytes)} | Cache=${TelemetryFormatters.formatMemoryBytes(app.cacheSizeBytes)}")
            }
        }
        return sb.toString()
    }

    override fun onCleared() {
        pollingJob?.cancel()
        cpuThermalJob?.cancel()
        logcatJob?.cancel()
        privilegedExecutor.stop()
        super.onCleared()
    }
}
