package com.example.data

import com.example.data.local.TelemetrySnapshotDao
import com.example.data.local.TelemetrySnapshotEntity
import com.example.data.parser.AppStorageParser
import com.example.data.parser.BatteryStatsParser
import com.example.data.parser.MemoryStatsParser
import com.example.data.parser.PackageSizeTriple
import com.example.domain.model.AppDeepMemoryDetail
import com.example.domain.model.FullBatteryReport
import com.example.domain.model.FullInstalledAppsReport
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

    suspend fun fetchFullInstalledAppsReport(
        runningPssKbByPackage: Map<String, Long>
    ): Result<FullInstalledAppsReport> = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) {
            return@withContext Result.failure(IllegalStateException("Shizuku is not connected."))
        }
        try {
            coroutineScope {
                val allPkgsDeferred = async { shizukuManager.runCommand("pm", "list", "packages", "-f", "-U", "--user", "0", timeoutMs = 12_000L) }
                val sysPkgsDeferred = async { shizukuManager.runCommand("pm", "list", "packages", "-s", "--user", "0", timeoutMs = 10_000L) }
                val disabledPkgsDeferred = async { shizukuManager.runCommand("pm", "list", "packages", "-d", "--user", "0", timeoutMs = 10_000L) }
                val diskStatsDeferred = async { shizukuManager.runCommand("dumpsys", "diskstats", timeoutMs = 12_000L) }

                val allPkgsRes = allPkgsDeferred.await()
                if (!allPkgsRes.success || allPkgsRes.output.isBlank()) {
                    return@coroutineScope Result.failure(
                        IllegalStateException(allPkgsRes.error ?: "Failed to enumerate installed packages via pm.")
                    )
                }

                val records = AppStorageParser.parsePmListPackages(allPkgsRes.output)
                val sysSet = AppStorageParser.parsePackageNameSet(sysPkgsDeferred.await().output)
                val disabledSet = AppStorageParser.parsePackageNameSet(disabledPkgsDeferred.await().output)
                val diskStatsSizes = AppStorageParser.parseDiskStatsSizes(diskStatsDeferred.await().output)

                // Query live exact StorageStats via IStorageStatsManager inside Shizuku UserService
                val liveStatsRes = shizukuManager.queryAllPackageStorageStats(
                    packages = records.map { it.packageName },
                    timeoutMs = 25_000L
                )
                val liveSizes = if (liveStatsRes.success) {
                    AppStorageParser.parseLiveStorageStatsStream(liveStatsRes.output)
                } else {
                    emptyMap()
                }

                val report = AppStorageParser.buildInstalledAppsReport(
                    records = records,
                    systemPackages = sysSet,
                    disabledPackages = disabledSet,
                    liveSizes = liveSizes,
                    diskStatsSizes = diskStatsSizes,
                    runningPssKbByPackage = runningPssKbByPackage,
                    labelResolver = hardwareCollector::resolveAppLabel,
                    versionResolver = hardwareCollector::resolveAppVersion,
                    apkFileSizeFallback = hardwareCollector::getApkFileSizeBytes
                )
                Result.success(report)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun querySinglePackageSize(packageName: String): PackageSizeTriple? = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) return@withContext null
        val res = shizukuManager.queryAllPackageStorageStats(listOf(packageName), timeoutMs = 8_000L)
        if (!res.success) return@withContext null
        AppStorageParser.parseLiveStorageStatsStream(res.output)[packageName]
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

    suspend fun clearAppCache(packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) {
            return@withContext Result.failure(IllegalStateException("Shizuku is not connected."))
        }
        val res = shizukuManager.clearPackageCache(packageName)
        if (res.success) Result.success(Unit) else Result.failure(IllegalStateException(res.error ?: "Cache clear failed"))
    }

    suspend fun clearAppData(packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) {
            return@withContext Result.failure(IllegalStateException("Shizuku is not connected."))
        }
        val res = shizukuManager.runCommand("pm", "clear", packageName, timeoutMs = 15_000L)
        if (res.success && !res.output.contains("Failed", ignoreCase = true)) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException(res.output.ifBlank { res.error ?: "Clear data failed" }))
        }
    }

    suspend fun setAppEnabled(packageName: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) {
            return@withContext Result.failure(IllegalStateException("Shizuku is not connected."))
        }
        val res = if (enabled) {
            shizukuManager.runCommand("pm", "enable", packageName, timeoutMs = 10_000L)
        } else {
            shizukuManager.runCommand("pm", "disable-user", "--user", "0", packageName, timeoutMs = 10_000L)
        }
        if (res.success && !res.output.contains("SecurityException", ignoreCase = true)) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException(res.output.ifBlank { res.error ?: "State change failed" }))
        }
    }

    suspend fun trimAllAppCaches(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!shizukuManager.state.value.isReady) {
            return@withContext Result.failure(IllegalStateException("Shizuku is not connected."))
        }
        val res = shizukuManager.runCommand("pm", "trim-caches", "999G", timeoutMs = 20_000L)
        if (res.success) Result.success(Unit) else Result.failure(IllegalStateException(res.error ?: "Trim caches failed"))
    }
}
