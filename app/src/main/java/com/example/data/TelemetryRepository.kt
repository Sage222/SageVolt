package com.example.data

import com.example.data.local.TelemetrySnapshotDao
import com.example.data.local.TelemetrySnapshotEntity
import com.example.data.parser.AppPowerPolicyParser
import com.example.data.parser.AppStorageParser
import com.example.data.parser.BatteryStatsParser
import com.example.data.parser.CpuThermalParser
import com.example.data.parser.LogcatCrashParser
import com.example.data.parser.MemoryStatsParser
import com.example.data.parser.PackageSizeTriple
import com.example.data.parser.ProcStatSample
import com.example.domain.model.ActivePrivilegeEngine
import com.example.domain.model.AnimationScales
import com.example.domain.model.AppDeepMemoryDetail
import com.example.domain.model.AppPowerPolicy
import com.example.domain.model.CpuCoreInfo
import com.example.domain.model.CpuThermalSnapshot
import com.example.domain.model.CrashDropboxEntry
import com.example.domain.model.DevControlsState
import com.example.domain.model.FullBatteryReport
import com.example.domain.model.FullInstalledAppsReport
import com.example.domain.model.FullMemoryReport
import com.example.domain.model.HardwareVitals
import com.example.domain.model.ProcStatsMemoryWindow
import com.example.domain.model.StandbyBucket
import com.example.shizuku.PrivilegedExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class TelemetryRepository(
    private val hardwareCollector: HardwareVitalsCollector,
    private val executor: PrivilegedExecutor,
    private val snapshotDao: TelemetrySnapshotDao
) {
    private var cachedUidToPkg: Map<Int, String> = emptyMap()
    private var cachedPkgToUid: Map<String, Int> = emptyMap()
    private var cachedProcStats24h: Map<String, ProcStatsMemoryWindow> = emptyMap()
    private var lastProcStatSample: ProcStatSample? = null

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
        if (!executor.isReady) return@withContext
        val result = executor.runCommand("pm", "list", "packages", "-U", timeoutMs = 10_000L)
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
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("No privileged engine connected (enable Shizuku or Root)."))
        }
        try {
            if (cachedUidToPkg.isEmpty()) {
                refreshUidPackageMapping()
            }
            coroutineScope {
                val checkinDeferred = async { executor.runCommand("dumpsys", "batterystats", "--checkin", timeoutMs = 25_000L) }
                val humanDeferred = async { executor.runCommand("dumpsys", "batterystats", timeoutMs = 25_000L) }
                val powerDeferred = async { executor.runCommand("dumpsys", "power", timeoutMs = 10_000L) }
                val alarmDeferred = async { executor.runCommand("dumpsys", "alarm", timeoutMs = 12_000L) }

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
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("No privileged engine connected (enable Shizuku or Root)."))
        }
        try {
            if (cachedPkgToUid.isEmpty()) {
                refreshUidPackageMapping()
            }
            coroutineScope {
                val meminfoDeferred = async { executor.runCommand("dumpsys", "meminfo", timeoutMs = 20_000L) }
                val procMemDeferred = async { executor.runCommand("cat", "/proc/meminfo", timeoutMs = 6_000L) }
                val procStatsDeferred = async { executor.runCommand("dumpsys", "procstats", "--hours", "24", timeoutMs = 15_000L) }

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
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("No privileged engine connected (enable Shizuku or Root)."))
        }
        try {
            coroutineScope {
                val allPkgsDeferred = async { executor.runCommand("pm", "list", "packages", "-f", "-U", "--user", "0", timeoutMs = 12_000L) }
                val sysPkgsDeferred = async { executor.runCommand("pm", "list", "packages", "-s", "--user", "0", timeoutMs = 10_000L) }
                val disabledPkgsDeferred = async { executor.runCommand("pm", "list", "packages", "-d", "--user", "0", timeoutMs = 10_000L) }
                val diskStatsDeferred = async { executor.runCommand("dumpsys", "diskstats", timeoutMs = 12_000L) }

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

                // Query live exact StorageStats via IStorageStatsManager when on Shizuku
                val liveStatsRes = executor.queryAllPackageStorageStats(
                    packages = records.map { it.packageName },
                    timeoutMs = 25_000L
                )
                val liveSizes = if (liveStatsRes.success && liveStatsRes.output.isNotBlank()) {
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

    suspend fun querySinglePackageSize(packageName: String, apkPath: String = ""): PackageSizeTriple? =
        withContext(Dispatchers.IO) {
            if (!executor.isReady) return@withContext null
            val raw = executor.querySinglePackageStorageStats(packageName, apkPath)
            if (raw.isBlank()) return@withContext null
            AppStorageParser.parseLiveStorageStatsStream(raw)[packageName]
        }

    suspend fun fetchAppDeepMemoryDetail(packageName: String): Result<AppDeepMemoryDetail> =
        withContext(Dispatchers.IO) {
            if (!executor.isReady) {
                return@withContext Result.failure(IllegalStateException("No privileged engine connected."))
            }
            val result = executor.runCommand("dumpsys", "meminfo", packageName, timeoutMs = 15_000L)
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
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("No privileged engine connected."))
        }
        val res = executor.runCommand("dumpsys", "batterystats", "--reset", timeoutMs = 10_000L)
        if (res.success) Result.success(Unit) else Result.failure(IllegalStateException(res.error ?: "Reset failed"))
    }

    suspend fun forceStopApp(packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("No privileged engine connected."))
        }
        val res = executor.runCommand("am", "force-stop", packageName, timeoutMs = 10_000L)
        if (res.success) Result.success(Unit) else Result.failure(IllegalStateException(res.error ?: "Force stop failed"))
    }

    suspend fun clearAppCache(packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("No privileged engine connected."))
        }
        val res = executor.clearPackageCache(packageName)
        if (res.success) Result.success(Unit) else Result.failure(IllegalStateException(res.error ?: "Cache clear failed"))
    }

    suspend fun clearAppData(packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("No privileged engine connected."))
        }
        val res = executor.runCommand("pm", "clear", packageName, timeoutMs = 15_000L)
        if (res.success && !res.output.contains("Failed", ignoreCase = true)) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException(res.output.ifBlank { res.error ?: "Clear data failed" }))
        }
    }

    suspend fun setAppEnabled(packageName: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("No privileged engine connected."))
        }
        val res = if (enabled) {
            executor.runCommand("pm", "enable", packageName, timeoutMs = 10_000L)
        } else {
            executor.runCommand("pm", "disable-user", "--user", "0", packageName, timeoutMs = 10_000L)
        }
        if (res.success && !res.output.contains("SecurityException", ignoreCase = true)) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException(res.output.ifBlank { res.error ?: "State change failed" }))
        }
    }

    suspend fun trimAllAppCaches(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("No privileged engine connected."))
        }
        val res = executor.runCommand("pm", "trim-caches", "999G", timeoutMs = 20_000L)
        if (res.success) Result.success(Unit) else Result.failure(IllegalStateException(res.error ?: "Trim caches failed"))
    }

    // ── Background & Wakelock Power Controls ────────────────────────────────────

    suspend fun fetchAppPowerPolicy(packageName: String): Result<AppPowerPolicy> = withContext(Dispatchers.IO) {
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("Connect Shizuku or Root to inspect power policies."))
        }
        try {
            coroutineScope {
                val standbyDef = async { executor.runCommand("am", "get-standby-bucket", packageName, timeoutMs = 6_000L) }
                val bgOpDef = async { executor.runCommand("appops", "get", packageName, "RUN_ANY_IN_BACKGROUND", timeoutMs = 6_000L) }
                val wlOpDef = async { executor.runCommand("appops", "get", packageName, "WAKE_LOCK", timeoutMs = 6_000L) }
                val wlDozeDef = async { executor.runCommand("dumpsys", "deviceidle", "whitelist", timeoutMs = 6_000L) }

                val policy = AppPowerPolicyParser.buildPolicy(
                    packageName = packageName,
                    appLabel = hardwareCollector.resolveAppLabel(packageName),
                    standbyRaw = standbyDef.await().output,
                    runInBgRaw = bgOpDef.await().output,
                    wakeLockRaw = wlOpDef.await().output,
                    dozeWhitelistRaw = wlDozeDef.await().output
                )
                Result.success(policy)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun setStandbyBucket(packageName: String, bucket: StandbyBucket): Result<Unit> = withContext(Dispatchers.IO) {
        if (!executor.isReady) return@withContext Result.failure(IllegalStateException("Not connected"))
        if (bucket == StandbyBucket.UNKNOWN) return@withContext Result.failure(IllegalArgumentException("Invalid bucket"))
        val res = executor.runCommand("am", "set-standby-bucket", packageName, bucket.cliValue, timeoutMs = 6_000L)
        if (res.success && !res.output.contains("Error", ignoreCase = true)) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException(res.output.ifBlank { res.error ?: "Failed to set standby bucket" }))
        }
    }

    suspend fun setAppOpAllowed(packageName: String, opName: String, allowed: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!executor.isReady) return@withContext Result.failure(IllegalStateException("Not connected"))
            val mode = if (allowed) "allow" else "ignore"
            val res = executor.runCommand("appops", "set", packageName, opName, mode, timeoutMs = 6_000L)
            if (res.success && !res.output.contains("Error", ignoreCase = true)) {
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException(res.output.ifBlank { res.error ?: "Failed to update $opName" }))
            }
        }

    suspend fun setDozeWhitelist(packageName: String, whitelisted: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!executor.isReady) return@withContext Result.failure(IllegalStateException("Not connected"))
            val arg = if (whitelisted) "+$packageName" else "-$packageName"
            val res = executor.runCommand("dumpsys", "deviceidle", "whitelist", arg, timeoutMs = 6_000L)
            if (res.success) Result.success(Unit) else Result.failure(IllegalStateException(res.error ?: "Doze whitelist update failed"))
        }

    // ── Live CPU Frequencies, Load & Thermal Monitor ────────────────────────────

    suspend fun fetchCpuThermalSnapshot(batteryTempC: Float): CpuThermalSnapshot = withContext(Dispatchers.IO) {
        val coreCount = Runtime.getRuntime().availableProcessors().coerceIn(1, 16)

        // Read /proc/stat & /proc/loadavg (prefer privileged for strict SELinux devices, fallback to local file)
        val procStatRaw = if (executor.isReady) {
            executor.runCommand("cat", "/proc/stat", timeoutMs = 4_000L).output
        } else {
            runCatching { File("/proc/stat").readText() }.getOrDefault("")
        }
        val loadAvgRaw = if (executor.isReady) {
            executor.runCommand("cat", "/proc/loadavg", timeoutMs = 4_000L).output
        } else {
            runCatching { File("/proc/loadavg").readText() }.getOrDefault("")
        }
        val loadAvg1m = loadAvgRaw.trim().split(Regex("""\s+""")).firstOrNull()?.takeIf { it.isNotBlank() } ?: "--"

        val currentStat = CpuThermalParser.parseProcStat(procStatRaw)
        val (overallLoad, perCoreLoad) = CpuThermalParser.computeLoadPercent(lastProcStatSample, currentStat)
        if (currentStat != null) lastProcStatSample = currentStat

        // Read per-core frequencies (fast direct sysfs first, fallback to privileged cat if SELinux blocks)
        val cores = (0 until coreCount).map { idx ->
            val base = "/sys/devices/system/cpu/cpu$idx/cpufreq"
            val cur = readSysfsLong("$base/scaling_cur_freq")
            val min = readSysfsLong("$base/cpuinfo_min_freq").takeIf { it > 0L }
                ?: readSysfsLong("$base/scaling_min_freq")
            val max = readSysfsLong("$base/cpuinfo_max_freq").takeIf { it > 0L }
                ?: readSysfsLong("$base/scaling_max_freq")
            val online = readSysfsLong("/sys/devices/system/cpu/cpu$idx/online", default = 1L) != 0L
            CpuCoreInfo(
                coreIndex = idx,
                currentFreqKhz = cur,
                minFreqKhz = min,
                maxFreqKhz = max.coerceAtLeast(cur),
                loadPct = perCoreLoad[idx] ?: 0f,
                isOnline = online || cur > 0L
            )
        }

        var thermalRaw = ""
        var cpuInfoRaw = ""
        if (executor.isReady) {
            coroutineScope {
                val thermDef = async { executor.runCommand("dumpsys", "thermalservice", timeoutMs = 6_000L) }
                val cpuDef = async { executor.runCommand("dumpsys", "cpuinfo", timeoutMs = 6_000L) }
                thermalRaw = thermDef.await().output
                cpuInfoRaw = cpuDef.await().output
            }
        }

        CpuThermalParser.buildSnapshot(
            cores = cores,
            overallLoadPct = overallLoad,
            loadAvg1m = loadAvg1m,
            thermalServiceRaw = thermalRaw,
            cpuInfoRaw = cpuInfoRaw,
            batteryTempC = batteryTempC
        )
    }

    private suspend fun readSysfsLong(path: String, default: Long = 0L): Long {
        val local = runCatching { File(path).takeIf { it.canRead() }?.readText()?.trim()?.toLongOrNull() }.getOrNull()
        if (local != null) return local
        if (executor.isReady) {
            val res = executor.runCommand("cat", path, timeoutMs = 2_000L)
            if (res.success) {
                res.output.trim().toLongOrNull()?.let { return it }
            }
        }
        return default
    }

    // ── Logcat, Crash/ANR & Kernel dmesg ────────────────────────────────────────

    suspend fun resolvePackagePid(packageName: String): Int? = withContext(Dispatchers.IO) {
        if (!executor.isReady) return@withContext null
        val res = executor.runCommand("pidof", packageName, timeoutMs = 4_000L)
        if (!res.success) return@withContext null
        res.output.trim().split(Regex("""\s+""")).firstOrNull()?.toIntOrNull()
    }

    fun streamLogcat(pidFilter: Int? = null): Flow<String> = executor.streamLogcat(pidFilter)

    suspend fun fetchRecentCrashes(): Result<List<CrashDropboxEntry>> = withContext(Dispatchers.IO) {
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("Connect Shizuku or Root to inspect crash dropbox."))
        }
        val res = executor.runCommand("dumpsys", "dropbox", timeoutMs = 10_000L)
        if (!res.success) {
            return@withContext Result.failure(IllegalStateException(res.error ?: "Unable to read dumpsys dropbox"))
        }
        Result.success(LogcatCrashParser.parseDropboxCrashes(res.output))
    }

    suspend fun fetchKernelDmesg(): Result<List<String>> = withContext(Dispatchers.IO) {
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("Not connected"))
        }
        if (!executor.isRootPrivileged) {
            return@withContext Result.failure(IllegalStateException("Root (UID 0) access is required to read kernel dmesg ring buffer."))
        }
        val res = if (executor.activeEngine == ActivePrivilegeEngine.DIRECT_ROOT) {
            executor.rootManager.runShellScript("dmesg | tail -n 250", timeoutMs = 8_000L)
        } else {
            executor.runCommand("dmesg", timeoutMs = 8_000L)
        }
        if (!res.success || res.output.isBlank()) {
            return@withContext Result.failure(IllegalStateException(res.error ?: "Unable to read kernel dmesg"))
        }
        val lines = res.output.lineSequence().map { it.trimEnd() }.filter { it.isNotBlank() }.toList().takeLast(250)
        Result.success(lines)
    }

    // ── Developer & Root Quick Controls ─────────────────────────────────────────

    suspend fun fetchDevControlsState(): Result<DevControlsState> = withContext(Dispatchers.IO) {
        if (!executor.isReady) {
            return@withContext Result.failure(IllegalStateException("Not connected"))
        }
        try {
            coroutineScope {
                val idleDef = async { executor.runCommand("dumpsys", "deviceidle", "get", "deep", timeoutMs = 5_000L) }
                val winDef = async { executor.runCommand("settings", "get", "global", "window_animation_scale", timeoutMs = 5_000L) }
                val transDef = async { executor.runCommand("settings", "get", "global", "transition_animation_scale", timeoutMs = 5_000L) }
                val animDef = async { executor.runCommand("settings", "get", "global", "animator_duration_scale", timeoutMs = 5_000L) }

                val idleState = idleDef.await().output.trim().ifBlank { "ACTIVE" }
                val winScale = winDef.await().output.trim().toFloatOrNull() ?: 1.0f
                val transScale = transDef.await().output.trim().toFloatOrNull() ?: 1.0f
                val animScale = animDef.await().output.trim().toFloatOrNull() ?: 1.0f

                Result.success(
                    DevControlsState(
                        isDeepDozeForced = idleState.equals("IDLE", ignoreCase = true),
                        deviceIdleStateLabel = idleState,
                        animationScales = AnimationScales(
                            windowScale = winScale,
                            transitionScale = transScale,
                            animatorScale = animScale
                        )
                    )
                )
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun setForceDoze(enable: Boolean): Result<String> = withContext(Dispatchers.IO) {
        if (!executor.isReady) return@withContext Result.failure(IllegalStateException("Not connected"))
        val res = if (enable) {
            executor.runCommand("dumpsys", "deviceidle", "force-idle", "deep", timeoutMs = 6_000L)
        } else {
            executor.runCommand("dumpsys", "deviceidle", "unforce", timeoutMs = 6_000L)
        }
        if (res.success) Result.success(res.output.trim().ifBlank { if (enable) "IDLE" else "ACTIVE" })
        else Result.failure(IllegalStateException(res.error ?: "Doze toggle failed"))
    }

    suspend fun setAnimationScales(scale: Float): Result<Unit> = withContext(Dispatchers.IO) {
        if (!executor.isReady) return@withContext Result.failure(IllegalStateException("Not connected"))
        val value = scale.toString()
        val r1 = executor.runCommand("settings", "put", "global", "window_animation_scale", value, timeoutMs = 5_000L)
        val r2 = executor.runCommand("settings", "put", "global", "transition_animation_scale", value, timeoutMs = 5_000L)
        val r3 = executor.runCommand("settings", "put", "global", "animator_duration_scale", value, timeoutMs = 5_000L)
        if (r1.success && r2.success && r3.success) Result.success(Unit)
        else Result.failure(IllegalStateException(r1.error ?: r2.error ?: r3.error ?: "Failed to update animation scale"))
    }

    suspend fun dropKernelPageCaches(): Result<Unit> = withContext(Dispatchers.IO) {
        val res = executor.dropKernelPageCaches()
        if (res.success) Result.success(Unit)
        else Result.failure(IllegalStateException(res.error ?: "Failed to drop kernel page caches"))
    }
}
