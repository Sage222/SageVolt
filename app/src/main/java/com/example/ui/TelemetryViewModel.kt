package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.HardwareVitalsCollector
import com.example.data.TelemetryRepository
import com.example.data.local.TelemetrySnapshotEntity
import com.example.data.local.ThemeMode
import com.example.data.local.UserPreferences
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.VoltPulseDatabase
import com.example.domain.model.AppDeepMemoryDetail
import com.example.domain.model.FullBatteryReport
import com.example.domain.model.FullMemoryReport
import com.example.domain.model.HardwareVitals
import com.example.domain.model.ShizukuState
import com.example.shizuku.ShizukuManager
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

data class TelemetryUiState(
    val shizukuState: ShizukuState = ShizukuState.NotRunning,
    val hardwareVitals: HardwareVitals = HardwareVitals(),
    val batteryReport: FullBatteryReport? = null,
    val memoryReport: FullMemoryReport? = null,
    val isRefreshingBattery: Boolean = false,
    val isRefreshingMemory: Boolean = false,
    val batteryError: String? = null,
    val memoryError: String? = null,
    val selectedAppDeepMemory: AppDeepMemoryDetail? = null,
    val isLoadingDeepMemory: Boolean = false,
    val deepMemoryError: String? = null,
    val statusSnackbar: String? = null
)

class TelemetryViewModel(application: Application) : AndroidViewModel(application) {

    val shizukuManager = ShizukuManager(application.applicationContext)
    private val hardwareCollector = HardwareVitalsCollector(application.applicationContext)
    private val database = VoltPulseDatabase.getInstance(application.applicationContext)
    private val repository = TelemetryRepository(
        hardwareCollector = hardwareCollector,
        shizukuManager = shizukuManager,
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

    init {
        shizukuManager.startListening()

        viewModelScope.launch {
            shizukuManager.state.collectLatest { state ->
                _uiState.update { it.copy(shizukuState = state) }
                if (state is ShizukuState.Connected) {
                    refreshPrivilegedTelemetry()
                }
            }
        }

        viewModelScope.launch {
            preferences.collectLatest { prefs ->
                startHardwarePolling(prefs.pollIntervalSeconds)
            }
        }
    }

    private fun startHardwarePolling(intervalSeconds: Int) {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            // Always capture one immediate real reading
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

    fun refreshAll() {
        viewModelScope.launch {
            captureHardwareTick()
            shizukuManager.refreshState()
            if (shizukuManager.state.value.isReady) {
                refreshPrivilegedTelemetry()
            }
        }
    }

    fun refreshPrivilegedTelemetry() {
        refreshBatteryReport()
        refreshMemoryReport()
    }

    fun refreshBatteryReport() {
        if (!shizukuManager.state.value.isReady) return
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
        if (!shizukuManager.state.value.isReady) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingMemory = true, memoryError = null) }
            val result = repository.fetchFullMemoryReport()
            result.fold(
                onSuccess = { report ->
                    _uiState.update {
                        it.copy(
                            memoryReport = report,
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

    fun requestShizukuPermission() {
        shizukuManager.requestPermission()
    }

    fun recheckShizuku() {
        shizukuManager.refreshState()
    }

    fun resetBatteryStats() {
        viewModelScope.launch {
            val res = repository.resetBatteryStats()
            res.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusSnackbar = "Battery stats baseline reset via Shizuku.") }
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
            val res = repository.forceStopApp(packageName)
            res.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusSnackbar = "Force-stopped $packageName") }
                    delay(400L)
                    refreshMemoryReport()
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusSnackbar = "Force-stop failed: ${err.message}") }
                }
            )
        }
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
        val sb = StringBuilder()
        sb.appendLine("=== VoltPulse Telemetry Diagnostics Report ===")
        sb.appendLine("Device: ${v.deviceModel} | ${v.androidVersion}")
        sb.appendLine("Kernel: ${v.kernelVersion}")
        sb.appendLine("Shizuku: ${st.shizukuState}")
        sb.appendLine()
        sb.appendLine("[Live Hardware Vitals]")
        sb.appendLine("Battery: ${v.batteryLevelPct}% (${v.statusLabel}, ${v.plugSource}, Health=${v.healthLabel})")
        sb.appendLine("Current: ${TelemetryFormatters.formatCurrentMa(v.currentNowMa)} | Voltage: ${v.voltageMv} mV | Power: ${TelemetryFormatters.formatPowerWatts(v.powerWatts)}")
        sb.appendLine("Temp: ${TelemetryFormatters.formatTemperature(v.temperatureC, false)}")
        sb.appendLine("Uptime: ${TelemetryFormatters.formatDuration(v.elapsedRealtimeMs)} | Deep Sleep: ${TelemetryFormatters.formatDuration(v.deepSleepMs)} (${String.format("%.1f%%", v.deepSleepPct)})")
        sb.appendLine("RAM: ${TelemetryFormatters.formatMemoryBytes(v.usedRamBytes)} / ${TelemetryFormatters.formatMemoryBytes(v.totalRamBytes)} (${String.format("%.1f%%", v.ramUsedPct)})")

        if (bat != null) {
            sb.appendLine()
            sb.appendLine("[Shizuku Battery Stats Summary]")
            sb.appendLine("Time on Battery: ${TelemetryFormatters.formatDuration(bat.summary.timeOnBatteryMs)}")
            sb.appendLine("Screen On: ${TelemetryFormatters.formatDuration(bat.summary.screenOnTimeMs)} | Screen Off: ${TelemetryFormatters.formatDuration(bat.summary.screenOffTimeMs)}")
            sb.appendLine("Deep Sleep: ${TelemetryFormatters.formatDuration(bat.summary.deepSleepTimeMs)} (${String.format("%.1f%%", bat.summary.deepSleepRatioPct)})")
            sb.appendLine("Awake (Screen Off): ${TelemetryFormatters.formatDuration(bat.summary.awakeScreenOffTimeMs)}")
            sb.appendLine("Doze Light: ${TelemetryFormatters.formatDuration(bat.summary.lightDozeTimeMs)} | Doze Deep: ${TelemetryFormatters.formatDuration(bat.summary.deepDozeTimeMs)}")
            sb.appendLine("Top Battery Apps:")
            bat.apps.take(15).forEach { app ->
                sb.appendLine(" - ${app.appLabel} (${app.packageName}): ${TelemetryFormatters.formatMah(app.estimatedPowerMah)} | WL=${TelemetryFormatters.formatCompactDuration(app.partialWakelockMs)} (${app.partialWakelockCount}x) | CPU=${TelemetryFormatters.formatCompactDuration(app.totalCpuMs)}")
            }
            sb.appendLine("Top Partial Wakelocks:")
            bat.partialWakelocks.take(15).forEach { wl ->
                sb.appendLine(" - ${wl.name} [${wl.appLabel}]: ${TelemetryFormatters.formatCompactDuration(wl.totalTimeMs)} (${wl.count}x)")
            }
        }

        if (mem != null) {
            sb.appendLine()
            sb.appendLine("[Shizuku RAM Profiler]")
            sb.appendLine("Total: ${TelemetryFormatters.formatMemoryKb(mem.systemSummary.totalRamKb)} | Used: ${TelemetryFormatters.formatMemoryKb(mem.systemSummary.usedRamKb)} | Free: ${TelemetryFormatters.formatMemoryKb(mem.systemSummary.freeRamKb)} | ZRAM: ${TelemetryFormatters.formatMemoryKb(mem.systemSummary.zramPhysicalKb)}")
            sb.appendLine("Top Memory Apps (PSS):")
            mem.apps.take(15).forEach { app ->
                sb.appendLine(" - ${app.appLabel} (${app.packageName}): PSS=${TelemetryFormatters.formatMemoryKb(app.totalPssKb)} | RSS=${TelemetryFormatters.formatMemoryKb(app.rssKb)} | Swap=${TelemetryFormatters.formatMemoryKb(app.swapPssKb)} | ${app.primaryOomCategory.label}")
            }
        }
        return sb.toString()
    }

    override fun onCleared() {
        pollingJob?.cancel()
        shizukuManager.stopListening()
        super.onCleared()
    }
}
