package com.example.domain.model

import com.example.data.local.PrivilegeBackendMode

sealed interface ShizukuState {
    data object NotInstalled : ShizukuState
    data object NotRunning : ShizukuState
    data class PermissionRequired(val permanentlyDenied: Boolean = false) : ShizukuState
    data object Binding : ShizukuState
    data class Connected(
        val uid: Int,
        val shizukuVersion: Int,
        val modeLabel: String
    ) : ShizukuState
    data class Error(val message: String) : ShizukuState

    val isReady: Boolean get() = this is Connected
}

enum class ActivePrivilegeEngine {
    NONE,
    SHIZUKU,
    DIRECT_ROOT
}

sealed interface PrivilegeState {
    val engine: ActivePrivilegeEngine get() = ActivePrivilegeEngine.NONE

    data class Connected(
        override val engine: ActivePrivilegeEngine,
        val uid: Int,
        val engineLabel: String,
        val detailLabel: String
    ) : PrivilegeState

    data class Connecting(val message: String) : PrivilegeState

    data class Disconnected(
        val shizukuState: ShizukuState,
        val rootAvailable: Boolean,
        val rootDenied: Boolean,
        val mode: PrivilegeBackendMode
    ) : PrivilegeState

    val isReady: Boolean get() = this is Connected
    val isRoot: Boolean get() = this is Connected && uid == 0
}

data class ProcMemInfo(
    val memTotalKb: Long = 0L,
    val memFreeKb: Long = 0L,
    val memAvailableKb: Long = 0L,
    val buffersKb: Long = 0L,
    val cachedKb: Long = 0L,
    val swapCachedKb: Long = 0L,
    val activeKb: Long = 0L,
    val inactiveKb: Long = 0L,
    val swapTotalKb: Long = 0L,
    val swapFreeKb: Long = 0L,
    val dirtyKb: Long = 0L,
    val slabKb: Long = 0L,
    val sReclaimableKb: Long = 0L,
    val kernelStackKb: Long = 0L,
    val pageTablesKb: Long = 0L
) {
    val usedKb: Long get() = (memTotalKb - memAvailableKb).coerceAtLeast(0L)
    val swapUsedKb: Long get() = (swapTotalKb - swapFreeKb).coerceAtLeast(0L)
    val usedFraction: Float
        get() = if (memTotalKb > 0) (usedKb.toFloat() / memTotalKb.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Live hardware vitals readable directly from Android OS APIs + /proc/meminfo
 * without requiring Shizuku (100% real device telemetry at all times).
 */
data class HardwareVitals(
    val timestampMs: Long = System.currentTimeMillis(),
    val batteryLevelPct: Int = 0,
    val isCharging: Boolean = false,
    val statusLabel: String = "Unknown",
    val plugSource: String = "Battery",
    val healthLabel: String = "Unknown",
    val technology: String = "Li-ion",
    val voltageMv: Int = 0,
    val currentNowMa: Float = 0f,
    val currentAvgMa: Float = 0f,
    val powerWatts: Float = 0f,
    val temperatureC: Float = 0f,
    val chargeCounterMah: Float = 0f,
    val cycleCount: Int? = null,
    val elapsedRealtimeMs: Long = 0L,
    val uptimeMs: Long = 0L,
    val deepSleepMs: Long = 0L,
    val totalRamBytes: Long = 0L,
    val availRamBytes: Long = 0L,
    val lowMemory: Boolean = false,
    val lowMemThresholdBytes: Long = 0L,
    val procMemInfo: ProcMemInfo = ProcMemInfo(),
    val deviceModel: String = "",
    val androidVersion: String = "",
    val kernelVersion: String = ""
) {
    val usedRamBytes: Long get() = (totalRamBytes - availRamBytes).coerceAtLeast(0L)
    val ramUsedPct: Float
        get() = if (totalRamBytes > 0L) (usedRamBytes.toFloat() / totalRamBytes.toFloat()) * 100f else 0f
    val deepSleepPct: Float
        get() = if (elapsedRealtimeMs > 0L) (deepSleepMs.toFloat() / elapsedRealtimeMs.toFloat()) * 100f else 0f
    val awakePct: Float
        get() = (100f - deepSleepPct).coerceIn(0f, 100f)
}

data class BatteryHistoryPoint(
    val timestampMs: Long,
    val relativeTimeMs: Long,
    val batteryPct: Int,
    val voltageMv: Int?,
    val tempDeciC: Int?,
    val screenOn: Boolean,
    val charging: Boolean,
    val wakeLockHeld: Boolean,
    val wifiRunning: Boolean,
    val dozeActive: Boolean
)

data class WakelockEntry(
    val name: String,
    val packageName: String,
    val appLabel: String,
    val uid: Int,
    val totalTimeMs: Long,
    val count: Int,
    val isKernel: Boolean,
    val maxDurationMs: Long = 0L
)

data class AlarmWakeupEntry(
    val packageName: String,
    val appLabel: String,
    val uid: Int,
    val wakeups: Int,
    val runtimeMs: Long,
    val topTag: String = ""
)

data class ActiveWakelock(
    val type: String,
    val tag: String,
    val durationMs: Long,
    val uid: Int,
    val pid: Int,
    val packageName: String
)

data class AppBatteryStats(
    val uid: Int,
    val packageName: String,
    val appLabel: String,
    val estimatedPowerMah: Double,
    val powerSharePct: Float,
    val foregroundTimeMs: Long,
    val foregroundServiceTimeMs: Long,
    val cpuUserMs: Long,
    val cpuSystemMs: Long,
    val partialWakelockMs: Long,
    val partialWakelockCount: Int,
    val fullWakelockMs: Long,
    val wakeupAlarms: Int,
    val wifiRxBytes: Long,
    val wifiTxBytes: Long,
    val mobileRxBytes: Long,
    val mobileTxBytes: Long,
    val gpsTimeMs: Long,
    val sensorTimeMs: Long,
    val audioTimeMs: Long,
    val videoTimeMs: Long,
    val cameraTimeMs: Long,
    val wakelocks: List<WakelockEntry>
) {
    val totalCpuMs: Long get() = cpuUserMs + cpuSystemMs
    val totalNetworkBytes: Long get() = wifiRxBytes + wifiTxBytes + mobileRxBytes + mobileTxBytes
}

data class BatterySystemSummary(
    val timeOnBatteryMs: Long = 0L,
    val screenOnTimeMs: Long = 0L,
    val screenOffTimeMs: Long = 0L,
    val deepSleepTimeMs: Long = 0L,
    val awakeScreenOffTimeMs: Long = 0L,
    val lightDozeTimeMs: Long = 0L,
    val deepDozeTimeMs: Long = 0L,
    val screenOnDischargePct: Float = 0f,
    val screenOffDischargePct: Float = 0f,
    val screenOnDrainPerHour: Float = 0f,
    val screenOffDrainPerHour: Float = 0f,
    val totalDischargePct: Int = 0,
    val totalDischargeMah: Double = 0.0,
    val estimatedCapacityMah: Double = 0.0,
    val wifiOnTimeMs: Long = 0L,
    val mobileRadioActiveMs: Long = 0L,
    val gpsOnTimeMs: Long = 0L,
    val bluetoothOnTimeMs: Long = 0L,
    val totalPartialWakelockMs: Long = 0L,
    val totalKernelWakelockMs: Long = 0L,
    val startClockTimeLabel: String = ""
) {
    val deepSleepRatioPct: Float
        get() = if (screenOffTimeMs > 0L) {
            (deepSleepTimeMs.toFloat() / screenOffTimeMs.toFloat() * 100f).coerceIn(0f, 100f)
        } else if (timeOnBatteryMs > 0L) {
            (deepSleepTimeMs.toFloat() / timeOnBatteryMs.toFloat() * 100f).coerceIn(0f, 100f)
        } else 0f
}

data class FullBatteryReport(
    val collectedAtMs: Long = System.currentTimeMillis(),
    val summary: BatterySystemSummary = BatterySystemSummary(),
    val apps: List<AppBatteryStats> = emptyList(),
    val partialWakelocks: List<WakelockEntry> = emptyList(),
    val kernelWakelocks: List<WakelockEntry> = emptyList(),
    val wakeupAlarms: List<AlarmWakeupEntry> = emptyList(),
    val history: List<BatteryHistoryPoint> = emptyList(),
    val activeWakelocks: List<ActiveWakelock> = emptyList()
)

enum class OomCategory(val label: String) {
    NATIVE("Native"),
    SYSTEM("System"),
    PERSISTENT("Persistent"),
    FOREGROUND("Foreground"),
    VISIBLE("Visible"),
    PERCEPTIBLE("Perceptible"),
    SERVICES("Services"),
    CACHED("Cached"),
    OTHER("Other")
}

data class ProcessMemoryInfo(
    val pid: Int,
    val processName: String,
    val packageName: String,
    val appLabel: String,
    val totalPssKb: Long,
    val privateDirtyKb: Long,
    val privateCleanKb: Long,
    val swapPssKb: Long,
    val rssKb: Long,
    val oomCategory: OomCategory
)

data class ProcStatsMemoryWindow(
    val packageName: String,
    val minPssKb: Long,
    val avgPssKb: Long,
    val maxPssKb: Long,
    val minUssKb: Long,
    val avgUssKb: Long,
    val maxUssKb: Long,
    val samples: Int
)

data class AppMemorySummary(
    val packageName: String,
    val appLabel: String,
    val uid: Int,
    val totalPssKb: Long,
    val privateDirtyKb: Long,
    val privateCleanKb: Long,
    val swapPssKb: Long,
    val rssKb: Long,
    val processCount: Int,
    val primaryOomCategory: OomCategory,
    val processes: List<ProcessMemoryInfo>,
    val avg24hPssKb: Long? = null,
    val max24hPssKb: Long? = null,
    val avg24hUssKb: Long? = null,
    val max24hUssKb: Long? = null
)

data class MeminfoSystemSummary(
    val totalRamKb: Long = 0L,
    val freeRamKb: Long = 0L,
    val usedRamKb: Long = 0L,
    val lostRamKb: Long = 0L,
    val cachedPssKb: Long = 0L,
    val cachedKernelKb: Long = 0L,
    val activePssKb: Long = 0L,
    val kernelKb: Long = 0L,
    val zramPhysicalKb: Long = 0L,
    val zramOrigKb: Long = 0L,
    val zramSwapTotalKb: Long = 0L,
    val oomTotalsKb: Map<OomCategory, Long> = emptyMap()
)

data class MemoryCategoryRow(
    val name: String,
    val pssTotalKb: Long,
    val privateDirtyKb: Long,
    val privateCleanKb: Long,
    val swapDirtyKb: Long,
    val rssTotalKb: Long
)

data class AppDeepMemoryDetail(
    val packageName: String,
    val appLabel: String,
    val pids: List<Int>,
    val totalPssKb: Long,
    val privateDirtyKb: Long,
    val privateCleanKb: Long,
    val swapDirtyKb: Long,
    val rssKb: Long,
    val categories: List<MemoryCategoryRow>,
    val views: Int = 0,
    val viewRootImpl: Int = 0,
    val appContexts: Int = 0,
    val activities: Int = 0,
    val assets: Int = 0,
    val localBinders: Int = 0,
    val proxyBinders: Int = 0,
    val sqlMemoryUsedKb: Long = 0L,
    val procStats24h: ProcStatsMemoryWindow? = null
)

data class FullMemoryReport(
    val collectedAtMs: Long = System.currentTimeMillis(),
    val procMemInfo: ProcMemInfo = ProcMemInfo(),
    val systemSummary: MeminfoSystemSummary = MeminfoSystemSummary(),
    val apps: List<AppMemorySummary> = emptyList(),
    val processes: List<ProcessMemoryInfo> = emptyList()
)

data class InstalledAppStorageInfo(
    val packageName: String,
    val appLabel: String,
    val uid: Int,
    val apkPath: String = "",
    val versionName: String = "",
    val isSystemApp: Boolean = false,
    val isDisabled: Boolean = false,
    val isRunning: Boolean = false,
    val appSizeBytes: Long = 0L,
    val dataSizeBytes: Long = 0L,
    val cacheSizeBytes: Long = 0L,
    val ramPssKb: Long = 0L
) {
    val totalSizeBytes: Long get() = appSizeBytes + dataSizeBytes + cacheSizeBytes
}

data class FullInstalledAppsReport(
    val collectedAtMs: Long = System.currentTimeMillis(),
    val apps: List<InstalledAppStorageInfo> = emptyList(),
    val totalAppBytes: Long = 0L,
    val totalDataBytes: Long = 0L,
    val totalCacheBytes: Long = 0L
) {
    val grandTotalBytes: Long get() = totalAppBytes + totalDataBytes + totalCacheBytes
}

// ── CPU Frequencies, Load & Thermal Models ──────────────────────────────────────

data class CpuCoreInfo(
    val coreIndex: Int,
    val currentFreqKhz: Long,
    val minFreqKhz: Long,
    val maxFreqKhz: Long,
    val loadPct: Float,
    val isOnline: Boolean = true
) {
    val freqFraction: Float
        get() = if (maxFreqKhz > 0L) (currentFreqKhz.toFloat() / maxFreqKhz.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ThermalZoneInfo(
    val name: String,
    val typeLabel: String,
    val temperatureC: Float,
    val statusCode: Int = 0
)

data class CpuProcessInfo(
    val pid: Int,
    val processName: String,
    val totalCpuPct: Float,
    val userCpuPct: Float,
    val kernelCpuPct: Float
)

data class CpuThermalSnapshot(
    val collectedAtMs: Long = System.currentTimeMillis(),
    val overallLoadPct: Float = 0f,
    val loadAverage1m: String = "0.00",
    val cores: List<CpuCoreInfo> = emptyList(),
    val thermalZones: List<ThermalZoneInfo> = emptyList(),
    val throttlingStatusCode: Int = 0,
    val throttlingLabel: String = "Nominal",
    val topProcesses: List<CpuProcessInfo> = emptyList()
)

// ── Background & Wakelock Power Policy Models ───────────────────────────────────

enum class StandbyBucket(val cliValue: String, val label: String, val shortLabel: String) {
    ACTIVE("active", "Active", "Active"),
    WORKING_SET("working_set", "Working Set", "Working"),
    FREQUENT("frequent", "Frequent", "Frequent"),
    RARE("rare", "Rare", "Rare"),
    RESTRICTED("restricted", "Restricted", "Restricted"),
    UNKNOWN("unknown", "Unknown", "Unknown")
}

data class AppPowerPolicy(
    val packageName: String,
    val appLabel: String,
    val standbyBucket: StandbyBucket = StandbyBucket.UNKNOWN,
    val runAnyInBackgroundAllowed: Boolean = true,
    val wakeLockAllowed: Boolean = true,
    val isDozeWhitelisted: Boolean = false
)

// ── Logcat, Crash & Kernel dmesg Models ─────────────────────────────────────────

enum class LogLevel(val code: Char, val label: String, val priority: Int) {
    VERBOSE('V', "Verbose", 0),
    DEBUG('D', "Debug", 1),
    INFO('I', "Info", 2),
    WARN('W', "Warn", 3),
    ERROR('E', "Error", 4)
}

data class LogcatEntry(
    val id: Long,
    val timestamp: String,
    val pid: Int,
    val tid: Int,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val rawLine: String
)

data class CrashDropboxEntry(
    val timestamp: String,
    val tag: String,
    val category: String,
    val summary: String
)

// ── Developer & Root Quick Controls ─────────────────────────────────────────────

data class AnimationScales(
    val windowScale: Float = 1.0f,
    val transitionScale: Float = 1.0f,
    val animatorScale: Float = 1.0f
) {
    val unifiedPreset: Float?
        get() = if (windowScale == transitionScale && transitionScale == animatorScale) windowScale else null
}

data class DevControlsState(
    val isDeepDozeForced: Boolean = false,
    val deviceIdleStateLabel: String = "Unknown",
    val animationScales: AnimationScales = AnimationScales()
)

