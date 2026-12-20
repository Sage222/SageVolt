package com.example.data.parser

import com.example.domain.model.ActiveWakelock
import com.example.domain.model.AlarmWakeupEntry
import com.example.domain.model.AppBatteryStats
import com.example.domain.model.BatteryHistoryPoint
import com.example.domain.model.BatterySystemSummary
import com.example.domain.model.FullBatteryReport
import com.example.domain.model.WakelockEntry
import kotlin.math.abs

object BatteryStatsParser {

    private val durationTokenRegex = Regex("""(\d+)\s*(ms|d|h|m|s)(?=\s|\d|$)""")
    private val historyLineRegex = Regex(
        """^\s*([+-]?(?:\d+d)?(?:\d+h)?(?:\d+m(?!s))?(?:\d+s)?(?:\d+ms)?|0)\s+\(\d+\)\s+(\d{3})\s+(.*)$"""
    )
    private val activeWakelockRegex = Regex(
        """^\s*([A-Z0-9_]+_WAKE_LOCK|DOZE_WAKE_LOCK|DRAW_WAKE_LOCK)\s+'([^']*)'(?:\s+\S+)?\s+ACQ=([^\s(]+).*?\(uid=(\d+)\s+pid=(\d+)(?:[^)]*pkg=([^\s)]+))?"""
    )

    fun parseAndroidDurationMs(raw: String): Long {
        val cleaned = raw.trim().removePrefix("+").removePrefix("-")
        if (cleaned.isEmpty() || cleaned == "0") return 0L
        var total = 0L
        for (m in durationTokenRegex.findAll(cleaned)) {
            val value = m.groupValues[1].toLongOrNull() ?: 0L
            total += when (m.groupValues[2]) {
                "d" -> value * 86_400_000L
                "h" -> value * 3_600_000L
                "m" -> value * 60_000L
                "s" -> value * 1_000L
                "ms" -> value
                else -> 0L
            }
        }
        return total
    }

    fun parseFullReport(
        checkinOutput: String,
        humanOutput: String,
        powerOutput: String,
        alarmOutput: String,
        uidToPackageMap: Map<Int, String>,
        labelResolver: (String) -> String
    ): FullBatteryReport {
        val uidBuilders = mutableMapOf<Int, MutableUidBattery>()
        val kernelWakelocks = mutableListOf<WakelockEntry>()
        val allPartialWakelocks = mutableListOf<WakelockEntry>()
        val alarmMap = mutableMapOf<Int, MutableAlarmEntry>()

        var batteryRealtimeMs = 0L
        var batteryUptimeMs = 0L
        var screenOffRealtimeMs = 0L
        var screenOffUptimeMs = 0L
        var screenOnTimeMs = 0L
        var wifiOnTimeMs = 0L
        var mobileRadioActiveMs = 0L
        var gpsOnTimeMs = 0L
        var bluetoothOnTimeMs = 0L
        var lightDozeTimeMs = 0L
        var deepDozeTimeMs = 0L
        var screenOnDischargePct = 0f
        var screenOffDischargePct = 0f
        var totalDischargePct = 0
        var totalDischargeMah = 0.0
        var estimatedCapacityMah = 0.0
        var startClockMs = 0L
        var totalPartialWakelockMs = 0L
        var totalKernelWakelockMs = 0L

        fun getUid(uid: Int): MutableUidBattery =
            uidBuilders.getOrPut(uid) {
                val pkg = resolveUidPackage(uid, uidToPackageMap)
                MutableUidBattery(uid = uid, packageName = pkg)
            }

        // 1. Parse machine-readable --checkin CSV lines
        checkinOutput.lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            val cols = splitCsvLine(line)
            if (cols.size < 4) return@forEach
            // Format: version,uid,aggregation,section,values...
            val uid = cols[1].toIntOrNull() ?: 0
            val agg = cols[2]
            val section = cols[3]
            // Prefer 'l' (since last unplugged) or 'i' (info/current), skip 'c' if we want unplugged stats,
            // though some sections use 'i'.
            if (agg != "l" && agg != "i" && agg != "u") return@forEach

            when (section) {
                "bt" -> {
                    // bt: startCount, batteryRealtime, batteryUptime, totalRealtime, totalUptime, startClockTime,
                    // batteryScreenOffRealtime, batteryScreenOffUptime, estimatedBatteryCapacity
                    if (cols.size >= 10) {
                        batteryRealtimeMs = cols.getOrNull(5)?.toLongOrNull() ?: batteryRealtimeMs
                        batteryUptimeMs = cols.getOrNull(6)?.toLongOrNull() ?: batteryUptimeMs
                        startClockMs = cols.getOrNull(9)?.toLongOrNull() ?: startClockMs
                        screenOffRealtimeMs = cols.getOrNull(10)?.toLongOrNull() ?: screenOffRealtimeMs
                        screenOffUptimeMs = cols.getOrNull(11)?.toLongOrNull() ?: screenOffUptimeMs
                        val cap = cols.getOrNull(12)?.toDoubleOrNull()
                        if (cap != null && cap > 0) estimatedCapacityMah = cap
                    }
                }
                "m" -> {
                    // Misc section: screenOnTime, phoneOnTime, wifiOnTime, wifiRunningTime, btOnTime,
                    // mobileRx, mobileTx, wifiRx, wifiTx, fullWl, partialWl, mobileActiveTime, ...
                    if (cols.size >= 16) {
                        screenOnTimeMs = cols.getOrNull(4)?.toLongOrNull() ?: screenOnTimeMs
                        wifiOnTimeMs = cols.getOrNull(6)?.toLongOrNull() ?: wifiOnTimeMs
                        bluetoothOnTimeMs = cols.getOrNull(8)?.toLongOrNull() ?: bluetoothOnTimeMs
                        totalPartialWakelockMs = cols.getOrNull(14)?.toLongOrNull() ?: totalPartialWakelockMs
                        mobileRadioActiveMs = cols.getOrNull(15)?.toLongOrNull() ?: mobileRadioActiveMs
                        // Android 9+ includes device idle light/full near indices 21..26
                        if (cols.size >= 25) {
                            val light = cols.getOrNull(22)?.toLongOrNull()
                            val full = cols.getOrNull(24)?.toLongOrNull()
                            if (light != null && light > 0) lightDozeTimeMs = light
                            if (full != null && full > 0) deepDozeTimeMs = full
                        }
                    }
                }
                "dc" -> {
                    // Discharge: lowPct, highPct, screenOnDischarge, screenOffDischarge, screenDozeDischarge, totalMah
                    val low = cols.getOrNull(4)?.toIntOrNull() ?: 0
                    val high = cols.getOrNull(5)?.toIntOrNull() ?: 0
                    val onDis = cols.getOrNull(6)?.toFloatOrNull() ?: 0f
                    val offDis = cols.getOrNull(7)?.toFloatOrNull() ?: 0f
                    if (high > 0) totalDischargePct = high
                    if (onDis > 0f) screenOnDischargePct = onDis
                    if (offDis > 0f) screenOffDischargePct = offDis
                    val mah = cols.getOrNull(9)?.toDoubleOrNull()
                    if (mah != null && mah > 0) totalDischargeMah = mah
                }
                "kwl" -> {
                    // Kernel wakelock: name, timeMs, count
                    val name = cols.getOrNull(4)?.trim('"').orEmpty()
                    val timeMs = cols.getOrNull(5)?.toLongOrNull() ?: 0L
                    val count = cols.getOrNull(6)?.toIntOrNull() ?: 0
                    if (name.isNotEmpty() && timeMs > 0L) {
                        totalKernelWakelockMs += timeMs
                        kernelWakelocks += WakelockEntry(
                            name = name,
                            packageName = "android.kernel",
                            appLabel = "Linux Kernel",
                            uid = 0,
                            totalTimeMs = timeMs,
                            count = count,
                            isKernel = true
                        )
                    }
                }
                "wl" -> {
                    // UID wakelock: name, fullTime, fullType, fullCount, partialTime, partialType, partialCount, windowTime...
                    // Note: Android checkin format has multiple variants:
                    // Variant A (Android 10+): wl, name, fullTotal, f, fullCount, fullMax, fullCur, partialTotal, p, partialCount, partialMax, partialCur, ...
                    // Variant B (older): wl, name, fullTotal, f, fullCount, partialTotal, p, partialCount, windowTotal, w, windowCount
                    val name = cols.getOrNull(4)?.trim('"').orEmpty()
                    if (name.isNotEmpty() && uid >= 0) {
                        val b = getUid(uid)
                        var partialTime = 0L
                        var partialCount = 0
                        var partialMax = 0L
                        var fullTime = 0L
                        for (idx in 5 until cols.size) {
                            when (cols[idx]) {
                                "p" -> {
                                    partialTime = cols.getOrNull(idx - 1)?.toLongOrNull() ?: 0L
                                    partialCount = cols.getOrNull(idx + 1)?.toIntOrNull() ?: 0
                                    partialMax = cols.getOrNull(idx + 2)?.toLongOrNull() ?: 0L
                                }
                                "f" -> {
                                    fullTime = cols.getOrNull(idx - 1)?.toLongOrNull() ?: 0L
                                }
                            }
                        }
                        if (fullTime > 0L) b.fullWakelockMs += fullTime
                        if (partialTime > 0L) {
                            b.partialWakelockMs += partialTime
                            b.partialWakelockCount += partialCount
                            val entry = WakelockEntry(
                                name = name,
                                packageName = b.packageName,
                                appLabel = labelResolver(b.packageName),
                                uid = uid,
                                totalTimeMs = partialTime,
                                count = partialCount,
                                isKernel = false,
                                maxDurationMs = partialMax
                            )
                            b.wakelocks += entry
                            allPartialWakelocks += entry
                        }
                    }
                }
                "cpu" -> {
                    val userMs = cols.getOrNull(4)?.toLongOrNull() ?: 0L
                    val sysMs = cols.getOrNull(5)?.toLongOrNull() ?: 0L
                    if (uid >= 0 && (userMs > 0L || sysMs > 0L)) {
                        val b = getUid(uid)
                        b.cpuUserMs += userMs
                        b.cpuSystemMs += sysMs
                    }
                }
                "fg" -> {
                    val timeMs = cols.getOrNull(4)?.toLongOrNull() ?: 0L
                    if (uid >= 0 && timeMs > 0L) {
                        getUid(uid).foregroundTimeMs += timeMs
                    }
                }
                "fgs" -> {
                    val timeMs = cols.getOrNull(4)?.toLongOrNull() ?: 0L
                    if (uid >= 0 && timeMs > 0L) {
                        getUid(uid).foregroundServiceTimeMs += timeMs
                    }
                }
                "nt" -> {
                    // nt: mobileRxBytes, mobileTxBytes, wifiRxBytes, wifiTxBytes, ...
                    if (uid >= 0 && cols.size >= 8) {
                        val b = getUid(uid)
                        b.mobileRxBytes += cols.getOrNull(4)?.toLongOrNull() ?: 0L
                        b.mobileTxBytes += cols.getOrNull(5)?.toLongOrNull() ?: 0L
                        b.wifiRxBytes += cols.getOrNull(6)?.toLongOrNull() ?: 0L
                        b.wifiTxBytes += cols.getOrNull(7)?.toLongOrNull() ?: 0L
                    }
                }
                "pwi" -> {
                    // Power use item: label, mAh
                    val label = cols.getOrNull(4).orEmpty()
                    val mah = cols.getOrNull(5)?.toDoubleOrNull() ?: 0.0
                    if (label == "uid" && uid >= 0 && mah > 0.0) {
                        getUid(uid).estimatedPowerMah += mah
                    } else if (label == "cap" && mah > 0.0 && estimatedCapacityMah <= 0.0) {
                        estimatedCapacityMah = mah
                    }
                }
                "wua" -> {
                    // Wakeup alarm: tag, count
                    val tag = cols.getOrNull(4)?.trim('"').orEmpty()
                    val count = cols.getOrNull(5)?.toIntOrNull() ?: 0
                    if (uid >= 0 && count > 0) {
                        val b = getUid(uid)
                        b.wakeupAlarms += count
                        val alarm = alarmMap.getOrPut(uid) {
                            MutableAlarmEntry(uid, b.packageName)
                        }
                        alarm.wakeups += count
                        if (count > alarm.topTagCount) {
                            alarm.topTagCount = count
                            alarm.topTag = tag
                        }
                    }
                }
                "apk" -> {
                    // apk: wakeups, pkgName, serviceName, startTime, starts, launches
                    val wakeups = cols.getOrNull(4)?.toIntOrNull() ?: 0
                    val pkg = cols.getOrNull(5)?.trim('"').orEmpty()
                    if (uid >= 0) {
                        val b = getUid(uid)
                        if (pkg.isNotEmpty() && b.packageName.startsWith("uid.")) {
                            b.packageName = pkg
                        }
                        if (wakeups > 0 && b.wakeupAlarms == 0) {
                            b.wakeupAlarms += wakeups
                            val alarm = alarmMap.getOrPut(uid) { MutableAlarmEntry(uid, b.packageName) }
                            alarm.wakeups += wakeups
                        }
                    }
                }
                "st" -> {
                    // Sensor time: sensorNum, actualTimeMs, ...
                    val sensorId = cols.getOrNull(4)?.toIntOrNull()
                    val timeMs = cols.getOrNull(5)?.toLongOrNull() ?: 0L
                    if (uid >= 0 && timeMs > 0L) {
                        val b = getUid(uid)
                        if (sensorId == -10000) {
                            b.gpsTimeMs += timeMs
                            gpsOnTimeMs += timeMs
                        } else {
                            b.sensorTimeMs += timeMs
                        }
                    }
                }
                "aud" -> {
                    val timeMs = cols.getOrNull(4)?.toLongOrNull() ?: 0L
                    if (uid >= 0 && timeMs > 0L) getUid(uid).audioTimeMs += timeMs
                }
                "vid" -> {
                    val timeMs = cols.getOrNull(4)?.toLongOrNull() ?: 0L
                    if (uid >= 0 && timeMs > 0L) getUid(uid).videoTimeMs += timeMs
                }
                "cam" -> {
                    val timeMs = cols.getOrNull(4)?.toLongOrNull() ?: 0L
                    if (uid >= 0 && timeMs > 0L) getUid(uid).cameraTimeMs += timeMs
                }
            }
        }

        // 2. Enrich & fallback with human-readable dumpsys batterystats
        val humanMetrics = parseHumanSummaryAndHistory(humanOutput)
        if (batteryRealtimeMs <= 0L) batteryRealtimeMs = humanMetrics.timeOnBatteryMs
        if (screenOnTimeMs <= 0L) screenOnTimeMs = humanMetrics.screenOnTimeMs
        if (lightDozeTimeMs <= 0L) lightDozeTimeMs = humanMetrics.lightDozeMs
        if (deepDozeTimeMs <= 0L) deepDozeTimeMs = humanMetrics.deepDozeMs
        if (estimatedCapacityMah <= 0.0) estimatedCapacityMah = humanMetrics.estimatedCapacityMah
        if (totalDischargeMah <= 0.0) totalDischargeMah = humanMetrics.computedDrainMah
        if (screenOnDischargePct <= 0f) screenOnDischargePct = humanMetrics.screenOnDischargePct
        if (screenOffDischargePct <= 0f) screenOffDischargePct = humanMetrics.screenOffDischargePct
        if (totalDischargePct <= 0) totalDischargePct = (screenOnDischargePct + screenOffDischargePct).toInt()

        // Fill per-UID power from human dump if checkin pwi was absent (Android 14+ sometimes omits pwi in checkin)
        if (humanMetrics.humanUidPowerMah.isNotEmpty()) {
            for ((uid, mah) in humanMetrics.humanUidPowerMah) {
                val b = getUid(uid)
                if (b.estimatedPowerMah <= 0.0) {
                    b.estimatedPowerMah = mah
                }
            }
        }

        // Compute Screen-off & Deep Sleep accurately
        val screenOffTimeMs = if (screenOffRealtimeMs > 0L) {
            screenOffRealtimeMs
        } else {
            (batteryRealtimeMs - screenOnTimeMs).coerceAtLeast(0L)
        }
        val awakeScreenOffMs = if (screenOffUptimeMs > 0L) {
            screenOffUptimeMs
        } else {
            (batteryUptimeMs - screenOnTimeMs).coerceAtLeast(0L)
        }
        val deepSleepTimeMs = (screenOffTimeMs - awakeScreenOffMs).coerceAtLeast(0L)

        val screenOnHours = screenOnTimeMs / 3_600_000f
        val screenOffHours = screenOffTimeMs / 3_600_000f
        val screenOnDrainPerHr = if (screenOnHours > 0.01f && screenOnDischargePct > 0f) {
            screenOnDischargePct / screenOnHours
        } else 0f
        val screenOffDrainPerHr = if (screenOffHours > 0.01f && screenOffDischargePct > 0f) {
            screenOffDischargePct / screenOffHours
        } else 0f

        // 3. Parse dumpsys alarm for additional wakeup counts if available
        if (alarmOutput.isNotBlank()) {
            parseAlarmStats(alarmOutput, uidToPackageMap, alarmMap)
        }

        // 4. Parse active live wakelocks from dumpsys power
        val activeWakelocks = parseActiveWakelocks(powerOutput, uidToPackageMap)

        // 5. Build final sorted per-app stats
        val totalAppPower = uidBuilders.values.sumOf { it.estimatedPowerMah }.coerceAtLeast(0.01)
        val apps = uidBuilders.values
            .filter {
                it.estimatedPowerMah > 0.0 ||
                    it.partialWakelockMs > 0L ||
                    it.cpuUserMs + it.cpuSystemMs > 0L ||
                    it.foregroundTimeMs > 0L ||
                    it.wakeupAlarms > 0
            }
            .map { b ->
                val label = labelResolver(b.packageName)
                val share = ((b.estimatedPowerMah / totalAppPower) * 100.0).toFloat().coerceIn(0f, 100f)
                AppBatteryStats(
                    uid = b.uid,
                    packageName = b.packageName,
                    appLabel = label,
                    estimatedPowerMah = b.estimatedPowerMah,
                    powerSharePct = share,
                    foregroundTimeMs = b.foregroundTimeMs,
                    foregroundServiceTimeMs = b.foregroundServiceTimeMs,
                    cpuUserMs = b.cpuUserMs,
                    cpuSystemMs = b.cpuSystemMs,
                    partialWakelockMs = b.partialWakelockMs,
                    partialWakelockCount = b.partialWakelockCount,
                    fullWakelockMs = b.fullWakelockMs,
                    wakeupAlarms = b.wakeupAlarms,
                    wifiRxBytes = b.wifiRxBytes,
                    wifiTxBytes = b.wifiTxBytes,
                    mobileRxBytes = b.mobileRxBytes,
                    mobileTxBytes = b.mobileTxBytes,
                    gpsTimeMs = b.gpsTimeMs,
                    sensorTimeMs = b.sensorTimeMs,
                    audioTimeMs = b.audioTimeMs,
                    videoTimeMs = b.videoTimeMs,
                    cameraTimeMs = b.cameraTimeMs,
                    wakelocks = b.wakelocks.sortedByDescending { it.totalTimeMs }
                )
            }
            .sortedWith(
                compareByDescending<AppBatteryStats> { it.estimatedPowerMah }
                    .thenByDescending { it.partialWakelockMs }
                    .thenByDescending { it.totalCpuMs }
            )

        val wakeupAlarms = alarmMap.values
            .filter { it.wakeups > 0 }
            .map { entry ->
                AlarmWakeupEntry(
                    packageName = entry.packageName,
                    appLabel = labelResolver(entry.packageName),
                    uid = entry.uid,
                    wakeups = entry.wakeups,
                    runtimeMs = entry.runtimeMs,
                    topTag = entry.topTag
                )
            }
            .sortedByDescending { it.wakeups }

        val computedTotalPartial = if (totalPartialWakelockMs > 0L) {
            totalPartialWakelockMs
        } else {
            allPartialWakelocks.sumOf { it.totalTimeMs }
        }

        val summary = BatterySystemSummary(
            timeOnBatteryMs = batteryRealtimeMs,
            screenOnTimeMs = screenOnTimeMs,
            screenOffTimeMs = screenOffTimeMs,
            deepSleepTimeMs = deepSleepTimeMs,
            awakeScreenOffTimeMs = awakeScreenOffMs,
            lightDozeTimeMs = lightDozeTimeMs,
            deepDozeTimeMs = deepDozeTimeMs,
            screenOnDischargePct = screenOnDischargePct,
            screenOffDischargePct = screenOffDischargePct,
            screenOnDrainPerHour = screenOnDrainPerHr,
            screenOffDrainPerHour = screenOffDrainPerHr,
            totalDischargePct = totalDischargePct,
            totalDischargeMah = totalDischargeMah,
            estimatedCapacityMah = estimatedCapacityMah,
            wifiOnTimeMs = wifiOnTimeMs,
            mobileRadioActiveMs = mobileRadioActiveMs,
            gpsOnTimeMs = gpsOnTimeMs,
            bluetoothOnTimeMs = bluetoothOnTimeMs,
            totalPartialWakelockMs = computedTotalPartial,
            totalKernelWakelockMs = totalKernelWakelockMs,
            startClockTimeLabel = humanMetrics.startClockLabel
        )

        return FullBatteryReport(
            collectedAtMs = System.currentTimeMillis(),
            summary = summary,
            apps = apps,
            partialWakelocks = allPartialWakelocks.sortedByDescending { it.totalTimeMs },
            kernelWakelocks = kernelWakelocks.sortedByDescending { it.totalTimeMs },
            wakeupAlarms = wakeupAlarms,
            history = humanMetrics.historyPoints,
            activeWakelocks = activeWakelocks
        )
    }

    private data class HumanParseResult(
        val timeOnBatteryMs: Long = 0L,
        val screenOnTimeMs: Long = 0L,
        val lightDozeMs: Long = 0L,
        val deepDozeMs: Long = 0L,
        val estimatedCapacityMah: Double = 0.0,
        val computedDrainMah: Double = 0.0,
        val screenOnDischargePct: Float = 0f,
        val screenOffDischargePct: Float = 0f,
        val startClockLabel: String = "",
        val humanUidPowerMah: Map<Int, Double> = emptyMap(),
        val historyPoints: List<BatteryHistoryPoint> = emptyList()
    )

    private fun parseHumanSummaryAndHistory(humanOutput: String): HumanParseResult {
        if (humanOutput.isBlank()) return HumanParseResult()

        var timeOnBatteryMs = 0L
        var screenOnTimeMs = 0L
        var lightDozeMs = 0L
        var deepDozeMs = 0L
        var capacityMah = 0.0
        var computedDrainMah = 0.0
        var screenOnDisPct = 0f
        var screenOffDisPct = 0f
        var startClockLabel = ""
        val uidPower = mutableMapOf<Int, Double>()
        val history = mutableListOf<BatteryHistoryPoint>()

        var inHistory = false
        var inPowerUse = false
        var currentScreenOn = false
        var currentCharging = false
        var currentWakeLock = false
        var currentWifi = false
        var currentDoze = false
        var baseTimeMs = System.currentTimeMillis()

        val uidPowerRegex = Regex("""^\s*Uid\s+([a-z0-9_]+):\s+([\d.]+)""")
        val pctDischargeRegex = Regex("""(\d+(?:\.\d+)?)%""")
        val voltRegex = Regex("""(\d{3,4})mV""")
        val tempRegex = Regex("""\b(\d{2,3})\s+""")

        humanOutput.lineSequence().forEach { line ->
            val trimmed = line.trim()

            if (trimmed.startsWith("Battery History")) {
                inHistory = true
                inPowerUse = false
                return@forEach
            }
            if (inHistory && (trimmed.isEmpty() || trimmed.startsWith("Per-PID Stats") || trimmed.startsWith("Statistics since last charge"))) {
                inHistory = false
            }

            if (inHistory) {
                if (trimmed.contains("START")) {
                    val dateIdx = trimmed.indexOf("START")
                    if (dateIdx >= 0) startClockLabel = trimmed.substring(dateIdx)
                }
                val m = historyLineRegex.matchEntire(line)
                if (m != null) {
                    val relMs = parseAndroidDurationMs(m.groupValues[1])
                    val pct = m.groupValues[2].toIntOrNull()?.coerceIn(0, 100) ?: return@forEach
                    val rest = m.groupValues[3]
                    if (rest.contains("+screen")) currentScreenOn = true
                    if (rest.contains("-screen")) currentScreenOn = false
                    if (rest.contains("+charging") || rest.contains("status=charging")) currentCharging = true
                    if (rest.contains("-charging") || rest.contains("status=discharging")) currentCharging = false
                    if (rest.contains("+wake_lock")) currentWakeLock = true
                    if (rest.contains("-wake_lock")) currentWakeLock = false
                    if (rest.contains("+wifi_running") || rest.contains("+wifi ")) currentWifi = true
                    if (rest.contains("-wifi_running") || rest.contains("-wifi ")) currentWifi = false
                    if (rest.contains("device_idle=full") || rest.contains("device_idle=light")) currentDoze = true
                    if (rest.contains("device_idle=off")) currentDoze = false

                    val voltage = voltRegex.find(rest)?.groupValues?.get(1)?.toIntOrNull()
                    val temp = tempRegex.find(rest)?.groupValues?.get(1)?.toIntOrNull()

                    history += BatteryHistoryPoint(
                        timestampMs = baseTimeMs + relMs,
                        relativeTimeMs = relMs,
                        batteryPct = pct,
                        voltageMv = voltage,
                        tempDeciC = temp,
                        screenOn = currentScreenOn,
                        charging = currentCharging,
                        wakeLockHeld = currentWakeLock,
                        wifiRunning = currentWifi,
                        dozeActive = currentDoze
                    )
                }
                return@forEach
            }

            if (trimmed.startsWith("Estimated power use (mAh):")) {
                inPowerUse = true
                return@forEach
            }
            if (inPowerUse) {
                if (trimmed.isEmpty()) {
                    inPowerUse = false
                } else {
                    if (trimmed.startsWith("Capacity:")) {
                        Regex("""Capacity:\s*([\d.]+)""").find(trimmed)?.groupValues?.get(1)?.toDoubleOrNull()?.let {
                            capacityMah = it
                        }
                        Regex("""Computed drain:\s*([\d.]+)""").find(trimmed)?.groupValues?.get(1)?.toDoubleOrNull()?.let {
                            computedDrainMah = it
                        }
                    } else {
                        uidPowerRegex.find(trimmed)?.let { m ->
                            val uidStr = m.groupValues[1]
                            val mah = m.groupValues[2].toDoubleOrNull() ?: 0.0
                            val parsedUid = parseAndroidUidString(uidStr)
                            if (parsedUid >= 0 && mah > 0.0) {
                                uidPower[parsedUid] = mah
                            }
                        }
                    }
                }
            }

            when {
                trimmed.startsWith("Time on battery:") -> {
                    val part = trimmed.substringAfter("Time on battery:").substringBefore("(")
                    val parsed = parseAndroidDurationMs(part)
                    if (parsed > 0L) timeOnBatteryMs = parsed
                }
                trimmed.startsWith("Screen on:") -> {
                    val part = trimmed.substringAfter("Screen on:").substringBefore("(")
                    val parsed = parseAndroidDurationMs(part)
                    if (parsed > 0L) screenOnTimeMs = parsed
                }
                trimmed.startsWith("Discharge (screen on):") -> {
                    pctDischargeRegex.find(trimmed)?.groupValues?.get(1)?.toFloatOrNull()?.let {
                        screenOnDisPct = it
                    }
                }
                trimmed.startsWith("Discharge (screen off):") -> {
                    pctDischargeRegex.find(trimmed)?.groupValues?.get(1)?.toFloatOrNull()?.let {
                        screenOffDisPct = it
                    }
                }
                trimmed.startsWith("Light idling time:") || trimmed.startsWith("Device light idling time:") -> {
                    val part = trimmed.substringAfter(":").substringBefore("(")
                    val parsed = parseAndroidDurationMs(part)
                    if (parsed > 0L) lightDozeMs = parsed
                }
                trimmed.startsWith("Idling time:") || trimmed.startsWith("Device idling time:") -> {
                    val part = trimmed.substringAfter(":").substringBefore("(")
                    val parsed = parseAndroidDurationMs(part)
                    if (parsed > 0L) deepDozeMs = parsed
                }
            }
        }

        // Downsample history to max 160 points for smooth rendering while keeping endpoints & transitions
        val condensedHistory = if (history.size > 160) {
            val step = history.size.toFloat() / 160f
            (0 until 160).map { i -> history[(i * step).toInt().coerceAtMost(history.lastIndex)] }
        } else {
            history
        }

        return HumanParseResult(
            timeOnBatteryMs = timeOnBatteryMs,
            screenOnTimeMs = screenOnTimeMs,
            lightDozeMs = lightDozeMs,
            deepDozeMs = deepDozeMs,
            estimatedCapacityMah = capacityMah,
            computedDrainMah = computedDrainMah,
            screenOnDischargePct = screenOnDisPct,
            screenOffDischargePct = screenOffDisPct,
            startClockLabel = startClockLabel,
            humanUidPowerMah = uidPower,
            historyPoints = condensedHistory
        )
    }

    fun parseActiveWakelocks(
        powerOutput: String,
        uidToPackageMap: Map<Int, String>
    ): List<ActiveWakelock> {
        if (powerOutput.isBlank()) return emptyList()
        val result = mutableListOf<ActiveWakelock>()
        var inWakeLocks = false
        powerOutput.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("Wake Locks:")) {
                inWakeLocks = true
                return@forEach
            }
            if (inWakeLocks) {
                if (trimmed.isEmpty() || trimmed.startsWith("Suspend Blockers:") || trimmed.startsWith("Display Power:")) {
                    inWakeLocks = false
                    return@forEach
                }
                activeWakelockRegex.find(line)?.let { m ->
                    val type = m.groupValues[1]
                    val tag = m.groupValues[2]
                    val acq = m.groupValues[3]
                    val uid = m.groupValues[4].toIntOrNull() ?: 0
                    val pid = m.groupValues[5].toIntOrNull() ?: 0
                    val pkg = m.groupValues[6].ifBlank { resolveUidPackage(uid, uidToPackageMap) }
                    result += ActiveWakelock(
                        type = type,
                        tag = tag,
                        durationMs = abs(parseAndroidDurationMs(acq)),
                        uid = uid,
                        pid = pid,
                        packageName = pkg
                    )
                }
            }
        }
        return result.sortedByDescending { it.durationMs }
    }

    private fun parseAlarmStats(
        alarmOutput: String,
        uidToPackageMap: Map<Int, String>,
        alarmMap: MutableMap<Int, MutableAlarmEntry>
    ) {
        val headerRegex = Regex("""^\s*u0a(\d+):([^\s]+)\s+\+([^\s]+)\s+running,\s+(\d+)\s+wakeups:""")
        val systemRegex = Regex("""^\s*(\d+):([^\s]+)\s+\+([^\s]+)\s+running,\s+(\d+)\s+wakeups:""")
        var inStats = false
        alarmOutput.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("Alarm Stats:")) {
                inStats = true
                return@forEach
            }
            if (!inStats) return@forEach
            val m1 = headerRegex.matchEntire(line)
            val m2 = if (m1 == null) systemRegex.matchEntire(line) else null
            val uid: Int
            val pkg: String
            val runtimeStr: String
            val wakeups: Int
            if (m1 != null) {
                uid = 10000 + (m1.groupValues[1].toIntOrNull() ?: 0)
                pkg = m1.groupValues[2]
                runtimeStr = m1.groupValues[3]
                wakeups = m1.groupValues[4].toIntOrNull() ?: 0
            } else if (m2 != null) {
                uid = m2.groupValues[1].toIntOrNull() ?: 0
                pkg = m2.groupValues[2]
                runtimeStr = m2.groupValues[3]
                wakeups = m2.groupValues[4].toIntOrNull() ?: 0
            } else {
                return@forEach
            }
            if (wakeups > 0) {
                val resolvedPkg = pkg.ifBlank { resolveUidPackage(uid, uidToPackageMap) }
                val entry = alarmMap.getOrPut(uid) { MutableAlarmEntry(uid, resolvedPkg) }
                if (wakeups > entry.wakeups) entry.wakeups = wakeups
                entry.runtimeMs = parseAndroidDurationMs(runtimeStr)
            }
        }
    }

    fun parseAndroidUidString(raw: String): Int {
        raw.toIntOrNull()?.let { return it }
        val appMatch = Regex("""u(\d+)a(\d+)""").matchEntire(raw)
        if (appMatch != null) {
            val userId = appMatch.groupValues[1].toIntOrNull() ?: 0
            val appId = appMatch.groupValues[2].toIntOrNull() ?: 0
            return userId * 100_000 + 10_000 + appId
        }
        val sysMatch = Regex("""u(\d+)s(\d+)""").matchEntire(raw)
        if (sysMatch != null) {
            val userId = sysMatch.groupValues[1].toIntOrNull() ?: 0
            val sysId = sysMatch.groupValues[2].toIntOrNull() ?: 0
            return userId * 100_000 + sysId
        }
        return -1
    }

    private fun resolveUidPackage(uid: Int, uidMap: Map<Int, String>): String {
        uidMap[uid]?.let { return it }
        return when (uid) {
            0 -> "android.root"
            1000 -> "android.system"
            1001 -> "com.android.phone"
            1002 -> "com.android.bluetooth"
            1010 -> "android.wifi"
            1013 -> "android.mediaserver"
            1027 -> "com.android.nfc"
            2000 -> "com.android.shell"
            else -> "uid.$uid"
        }
    }

    private fun splitCsvLine(line: String): List<String> {
        val result = ArrayList<String>(16)
        val current = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result += current.toString()
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
        }
        result += current.toString()
        return result
    }

    private class MutableUidBattery(
        val uid: Int,
        var packageName: String,
        var estimatedPowerMah: Double = 0.0,
        var foregroundTimeMs: Long = 0L,
        var foregroundServiceTimeMs: Long = 0L,
        var cpuUserMs: Long = 0L,
        var cpuSystemMs: Long = 0L,
        var partialWakelockMs: Long = 0L,
        var partialWakelockCount: Int = 0,
        var fullWakelockMs: Long = 0L,
        var wakeupAlarms: Int = 0,
        var wifiRxBytes: Long = 0L,
        var wifiTxBytes: Long = 0L,
        var mobileRxBytes: Long = 0L,
        var mobileTxBytes: Long = 0L,
        var gpsTimeMs: Long = 0L,
        var sensorTimeMs: Long = 0L,
        var audioTimeMs: Long = 0L,
        var videoTimeMs: Long = 0L,
        var cameraTimeMs: Long = 0L,
        val wakelocks: MutableList<WakelockEntry> = mutableListOf()
    )

    private class MutableAlarmEntry(
        val uid: Int,
        val packageName: String,
        var wakeups: Int = 0,
        var runtimeMs: Long = 0L,
        var topTag: String = "",
        var topTagCount: Int = 0
    )
}
