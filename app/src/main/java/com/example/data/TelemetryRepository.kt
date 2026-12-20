package com.example.data

import com.example.data.local.TelemetrySnapshotDao
import com.example.data.local.TelemetrySnapshotEntity
import com.example.data.parser.BatteryStatsParser
import com.example.data.parser.MemoryStatsParser
import com.example.domain.model.AppDeepMemoryDetail
import com.example.domain.model.FullBatteryReport
import com.example.domain.model.FullMemoryReport
import com.example.domain.model.HardwareVitals
import com.example.domain.model.ProcStatsMemoryWindow
import com.example.shizuku.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class TelemetryRepository(
    private val hardwareCollector: HardwareVitalsCollector,
    private val shizukuManager: ShizukuManager,
    private val snapshotDao: TelemetrySnapshotDao
) {
    private var cachedUidToPkg: Map<Int, String> = emptyMap()
    private var cachedPkgToUid: Map<String, Int> = emptyMap()
    private var cachedProcStats24h: Map<String, ProcStatsMemoryWindow> = emptyMap()

    val recentSnapshots: Flow<List<TelemetrySnapshotEntity>> =
        snapshotDao.observeRecentSnapshots(limit = 120)

    suspend fun collectAndStoreHardwareVitals(): HardwareVitals = withContext(Dispatchers.IO) {
        val vitals = hardwareCollector.collectHardwareVitals()
        snapshotDao.insertSnapshot(
            TelemetrySnapshotEntity(
                timestampMs = vitals.timestampMs,
                batteryPct = vitals.batteryLevelPct,
                isCharging = vitals.isCharging,
                currentMa = vitals.currentNowMa,
                voltageMv = vitals.voltageMv,
                powerWatts = vitals.powerWatts,
                temperatureC = vitals.temperatureC,
                ramUsedPct = vitals.ramUsedPct,
                ramUsedMb = vitals.usedRamBytes / (1024L * 1024L),
                ramTotalMb = vitals.totalRamBytes / (1024L * 1024L),
                deepSleepPct = vitals.deepSleepPct
            )
        )
        snapshotDao.pruneOldSnapshots(1500)
        vitals
    }

    suspend fun clearSnapshotHistory() = withContext(Dispatchers.IO) {
        snapshotDao.clearAll()
    }

    suspend fun refreshUidPackageMapping() = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) return@withContext
        val result = shizukuManager.runCommand("pm", "list", "packages", "-U", timeoutMs = 10_000L)
        if (!result.success || result.output.isBlank()) return@withContext

        val uidToPkg = mutableMapOf<Int, String>()
        val pkgToUid = mutableMapOf<String, Int>()
        val regex = Regex("""^package:([^\s]+)\s+uid:(\d+)""")
        result.output.lineSequence().forEach { line ->
            regex.find(line.trim())?.let { m ->
                val pkg = m.groupValues[1]
                val uid = m.groupValues[2].toIntOrNull() ?: return@let
                pkgToUid[pkg] = uid
                if (uid !in uidToPkg) {
                    uidToPkg[uid] = pkg
                }
            }
        }
        if (uidToPkg.isNotEmpty()) {
            cachedUidToPkg = uidToPkg
            cachedPkgToUid = pkgToUid
        }
    }

    suspend fun fetchFullBatteryReport(): Result<FullBatteryReport> = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) {
            return@withContext Result.failure(IllegalStateException("Shizuku is not connected."))
        }
        try {
            if (cachedUidToPkg.isEmpty()) {
                refreshUidPackageMapping()
            }
            coroutineScope {
                val checkinDeferred = async { shizukuManager.runCommand("dumpsys", "batterystats", "--checkin", timeoutMs = 25_000L) }
                val humanDeferred = async { shizukuManager.runCommand("dumpsys", "batterystats", timeoutMs = 25_000L) }
                val powerDeferred = async { shizukuManager.runCommand("dumpsys", "power", timeoutMs = 10_000L) }
                val alarmDeferred = async { shizukuManager.runCommand("dumpsys", "alarm", timeoutMs = 12_000L) }

                val checkin = checkinDeferred.await()
                val human = humanDeferred.await()
                val power = powerDeferred.await()
                val alarm = alarmDeferred.await()

                if (!checkin.success && !human.success) {
                    return@coroutineScope Result.failure(
                        IllegalStateException(checkin.error ?: human.error ?: "Failed to read dumpsys batterystats.")
                    )
                }

                val report = BatteryStatsParser.parseFullReport(
                    checkinOutput = checkin.output,
                    humanOutput = human.output,
                    powerOutput = power.output,
                    alarmOutput = alarm.output,
                    uidToPackageMap = cachedUidToPkg,
                    labelResolver = hardwareCollector::resolveAppLabel
                )
                Result.success(report)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun fetchFullMemoryReport(): Result<FullMemoryReport> = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) {
            return@withContext Result.failure(IllegalStateException("Shizuku is not connected."))
        }
        try {
            if (cachedPkgToUid.isEmpty()) {
                refreshUidPackageMapping()
            }
            coroutineScope {
                val meminfoDeferred = async { shizukuManager.runCommand("dumpsys", "meminfo", timeoutMs = 20_000L) }
                val procMemDeferred = async { shizukuManager.runCommand("cat", "/proc/meminfo", timeoutMs = 6_000L) }
                val procStatsDeferred = async { shizukuManager.runCommand("dumpsys", "procstats", "--hours", "24", timeoutMs = 15_000L) }

                val meminfoRes = meminfoDeferred.await()
                val procMemRes = procMemDeferred.await()
                val procStatsRes = procStatsDeferred.await()

                if (!meminfoRes.success) {
                    return@coroutineScope Result.failure(
                        IllegalStateException(meminfoRes.error ?: "Failed to read dumpsys meminfo.")
                    )
                }

                cachedProcStats24h = MemoryStatsParser.parseProcStats24h(procStatsRes.output)
                val report = MemoryStatsParser.parseFullMemoryReport(
                    dumpsysMeminfo = meminfoRes.output,
                    procMemInfoRaw = procMemRes.output,
                    procStatsOutput = procStatsRes.output,
                    packageToUidMap = cachedPkgToUid,
                    labelResolver = hardwareCollector::resolveAppLabel
                )
                Result.success(report)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun fetchAppDeepMemoryDetail(packageName: String): Result<AppDeepMemoryDetail> =
        withContext(Dispatchers.IO) {
            if (!shizukuManager.state.value.isReady) {
                return@withContext Result.failure(IllegalStateException("Shizuku is not connected."))
            }
            val result = shizukuManager.runCommand("dumpsys", "meminfo", packageName, timeoutMs = 15_000L)
            if (!result.success) {
                return@withContext Result.failure(
                    IllegalStateException(result.error ?: "Unable to read dumpsys meminfo for $packageName")
                )
            }
            val detail = MemoryStatsParser.parseAppDeepMeminfo(
                packageName = packageName,
                appLabel = hardwareCollector.resolveAppLabel(packageName),
                rawOutput = result.output,
                procStats24h = cachedProcStats24h[packageName]
            )
            Result.success(detail)
        }

    suspend fun resetBatteryStats(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) {
            return@withContext Result.failure(IllegalStateException("Shizuku is not connected."))
        }
        val res = shizukuManager.runCommand("dumpsys", "batterystats", "--reset", timeoutMs = 10_000L)
        if (res.success) Result.success(Unit) else Result.failure(IllegalStateException(res.error ?: "Reset failed"))
    }

    suspend fun forceStopApp(packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) {
            return@withContext Result.failure(IllegalStateException("Shizuku is not connected."))
        }
        val res = shizukuManager.runCommand("am", "force-stop", packageName, timeoutMs = 10_000L)
        if (res.success) Result.success(Unit) else Result.failure(IllegalStateException(res.error ?: "Force stop failed"))
    }
}
