package com.example

import com.example.data.parser.BatteryStatsParser
import com.example.data.parser.MemoryStatsParser
import com.example.domain.model.OomCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryParserTest {

    @Test
    fun parsesAndroidDurationFormatsAccurately() {
        assertEquals(0L, BatteryStatsParser.parseAndroidDurationMs("0"))
        assertEquals(90_500L, BatteryStatsParser.parseAndroidDurationMs("1m 30s 500ms"))
        assertEquals(7_530_250L, BatteryStatsParser.parseAndroidDurationMs("+2h5m30s250ms"))
        assertEquals(90_061_000L, BatteryStatsParser.parseAndroidDurationMs("1d 1h 1m 1s"))
    }

    @Test
    fun parsesBatteryCheckinAndHumanHistoryAndActiveWakelocks() {
        val checkin = """
            9,0,l,bt,1,14400000,5400000,14400000,5400000,1734700000000,10800000,1800000,5000
            9,0,l,m,3600000,0,7200000,7200000,600000,0,0,0,0,0,1200000,900000,3600000,0,0,0,0,0,1800000,0,5400000
            9,0,l,dc,20,22,15,5,1,1000
            9,0,l,kwl,"PowerManagerService.WakeLocks",1200000,48
            9,10234,l,wl,"*job*/com.app.sync",0,f,0,0,0,420000,p,12,60000,0
            9,10234,l,cpu,180000,45000
            9,10234,l,fg,1200000,4
            9,10234,l,nt,1048576,524288,10485760,2097152
            9,10234,l,pwi,uid,315.4
            9,10234,l,wua,"*walarm*:com.app.sync.PING",19
        """.trimIndent()

        val human = """
            Battery History (2% used):
                        0 (1) RESET:TIME: 2026-12-20-10-00-00
                        0 (2) 095 4150mV 295 +screen -charging
                  +30m00s (2) 090 4090mV 312 -screen +wake_lock
                 +1h00m00s (2) 088 4070mV 280 -wake_lock device_idle=full

            Statistics since last charge:
              Time on battery: 4h 0m 0s 0ms (100.0%)
              Screen on: 1h 0m 0s 0ms (25.0%)
              Discharge (screen on): 15%
              Discharge (screen off): 5%
        """.trimIndent()

        val power = """
            Wake Locks: size=1
              PARTIAL_WAKE_LOCK '*job*/com.app.sync' ACQ=-15s200ms (uid=10234 pid=4210 pkg=com.app.sync)
            Suspend Blockers: size=0
        """.trimIndent()

        val report = BatteryStatsParser.parseFullReport(
            checkinOutput = checkin,
            humanOutput = human,
            powerOutput = power,
            alarmOutput = "",
            uidToPackageMap = mapOf(10234 to "com.app.sync"),
            labelResolver = { pkg -> if (pkg == "com.app.sync") "Sync Engine" else pkg }
        )

        assertEquals(14_400_000L, report.summary.timeOnBatteryMs)
        assertEquals(3_600_000L, report.summary.screenOnTimeMs)
        assertEquals(9_000_000L, report.summary.deepSleepTimeMs)
        assertEquals(1, report.apps.size)
        val app = report.apps.first()
        assertEquals("Sync Engine", app.appLabel)
        assertEquals(315.4, app.estimatedPowerMah, 0.01)
        assertEquals(420_000L, app.partialWakelockMs)
        assertEquals(12, app.partialWakelockCount)
        assertEquals(19, app.wakeupAlarms)
        assertEquals(1, report.kernelWakelocks.size)
        assertEquals(3, report.history.size)
        assertEquals(1, report.activeWakelocks.size)
        assertEquals(15_200L, report.activeWakelocks.first().durationMs)
    }

    @Test
    fun parsesProcMeminfoDumpsysMeminfoAndDeepAppDump() {
        val procMem = """
            MemTotal:       12288000 kB
            MemFree:         1024000 kB
            MemAvailable:    4096000 kB
            Buffers:          128000 kB
            Cached:          2048000 kB
            SwapTotal:       4096000 kB
            SwapFree:        3072000 kB
            Slab:             512000 kB
        """.trimIndent()

        val meminfo = """
            Total RSS by process:
              420,000K: com.example.browser (pid 2201 / activities)
            Total PSS by process:
              260,000K: com.example.browser (pid 2201 / activities) (20,000K in swap)
              110,000K: system (pid 1012)
            Total PSS by OOM adjustment:
              110,000K: System
                  110,000K: system (pid 1012)
              260,000K: Foreground
                  260,000K: com.example.browser (pid 2201 / activities) (20,000K in swap)
            Total RAM: 12,288,000K (status normal)
             Free RAM: 4,096,000K (1,500,000K cached pss + 2,000,000K cached kernel + 596,000K free)
             Used RAM: 7,500,000K (5,500,000K used pss + 2,000,000K kernel)
             Lost RAM: 692,000K
                 ZRAM: 256,000K physical used for 1,024,000K in swap (4,096,000K total swap)
        """.trimIndent()

        val report = MemoryStatsParser.parseFullMemoryReport(
            dumpsysMeminfo = meminfo,
            procMemInfoRaw = procMem,
            procStatsOutput = "",
            packageToUidMap = mapOf("com.example.browser" to 10199),
            labelResolver = { if (it == "com.example.browser") "Browser" else it }
        )

        assertEquals(12_288_000L, report.systemSummary.totalRamKb)
        assertEquals(256_000L, report.systemSummary.zramPhysicalKb)
        assertEquals(2, report.apps.size)
        val browser = report.apps.first()
        assertEquals("Browser", browser.appLabel)
        assertEquals(260_000L, browser.totalPssKb)
        assertEquals(420_000L, browser.rssKb)
        assertEquals(20_000L, browser.swapPssKb)
        assertEquals(OomCategory.FOREGROUND, browser.primaryOomCategory)

        val deepDump = """
            ** MEMINFO in pid 2201 [com.example.browser] **
              Native Heap    95000    92000        0     4000   101000
              Dalvik Heap    45000    41000        0     1000    52000
              EGL mtrack     64000    64000        0        0    64000
              TOTAL         260000   220000    12000    20000   420000
             Objects
                           Views:      142         ViewRootImpl:        2
                     AppContexts:        5           Activities:        1
                          Assets:       12        Local Binders:       44
                   Proxy Binders:       39
             SQL
                     MEMORY_USED:      820
        """.trimIndent()

        val detail = MemoryStatsParser.parseAppDeepMeminfo("com.example.browser", "Browser", deepDump)
        assertEquals(listOf(2201), detail.pids)
        assertEquals(260_000L, detail.totalPssKb)
        assertEquals(142, detail.views)
        assertEquals(820L, detail.sqlMemoryUsedKb)
        assertTrue(detail.categories.any { it.name == "Native Heap" && it.pssTotalKb == 95_000L })
    }

    @Test
    fun parsesInstalledAppsAndStorageSizes() {
        val pmRaw = """
            package:/data/app/~~abc/org.videolan.vlc-123/base.apk=org.videolan.vlc uid:10245
            package:/system/priv-app/Settings/Settings.apk=com.android.settings uid:1000
        """.trimIndent()
        val sysRaw = "package:com.android.settings\n"
        val diskStats = """
            Package Names: ["org.videolan.vlc","com.android.settings"]
            App Sizes: [85000000,42000000]
            App Data Sizes: [12000000,5000000]
            Cache Sizes: [3400000,1000000]
        """.trimIndent()
        val liveStream = "org.videolan.vlc|90000000|15000000|6500000\n"

        val records = com.example.data.parser.AppStorageParser.parsePmListPackages(pmRaw)
        val sysSet = com.example.data.parser.AppStorageParser.parsePackageNameSet(sysRaw)
        val diskMap = com.example.data.parser.AppStorageParser.parseDiskStatsSizes(diskStats)
        val liveMap = com.example.data.parser.AppStorageParser.parseLiveStorageStatsStream(liveStream)

        val report = com.example.data.parser.AppStorageParser.buildInstalledAppsReport(
            records = records,
            systemPackages = sysSet,
            disabledPackages = emptySet(),
            liveSizes = liveMap,
            diskStatsSizes = diskMap,
            runningPssKbByPackage = mapOf("org.videolan.vlc" to 48_000L),
            labelResolver = { if (it == "org.videolan.vlc") "VLC" else "Settings" },
            versionResolver = { "3.6.0" },
            apkFileSizeFallback = { 0L }
        )

        assertEquals(2, report.apps.size)
        val vlc = report.apps.first()
        assertEquals("org.videolan.vlc", vlc.packageName)
        assertEquals("VLC", vlc.appLabel)
        assertEquals(90_000_000L, vlc.appSizeBytes)
        assertEquals(15_000_000L, vlc.dataSizeBytes)
        assertEquals(6_500_000L, vlc.cacheSizeBytes)
        assertEquals(111_500_000L, vlc.totalSizeBytes)
        assertTrue(vlc.isRunning)

        val settings = report.apps[1]
        assertEquals("com.android.settings", settings.packageName)
        assertTrue(settings.isSystemApp)
        assertEquals(42_000_000L, settings.appSizeBytes)
    }

    @Test
    fun parsesCpuProcStatThermalAndCpuInfo() {
        val stat1 = """
            cpu  1000 100 400 8000 500 0 0 0 0 0
            cpu0 500 50 200 4000 250 0 0 0 0 0
            cpu1 500 50 200 4000 250 0 0 0 0 0
        """.trimIndent()
        val stat2 = """
            cpu  1400 100 600 8400 500 0 0 0 0 0
            cpu0 800 50 300 4100 250 0 0 0 0 0
            cpu1 600 50 300 4300 250 0 0 0 0 0
        """.trimIndent()
        val s1 = com.example.data.parser.CpuThermalParser.parseProcStat(stat1)
        val s2 = com.example.data.parser.CpuThermalParser.parseProcStat(stat2)
        val (overall, perCore) = com.example.data.parser.CpuThermalParser.computeLoadPercent(s1, s2)
        assertEquals(60.0f, overall, 0.5f)
        assertEquals(80.0f, perCore[0] ?: 0f, 0.5f)
        assertEquals(40.0f, perCore[1] ?: 0f, 0.5f)

        val thermalRaw = """
            Thermal Status: 2
            Current temperatures from HAL:
              Temperature{mValue=44.5, mType=0, mName=cpu-big-0, mStatus=2}
              Temperature{mValue=36.2, mType=2, mName=battery, mStatus=0}
        """.trimIndent()
        val (status, zones) = com.example.data.parser.CpuThermalParser.parseThermalService(thermalRaw)
        assertEquals(2, status)
        assertEquals(2, zones.size)
        assertEquals("cpu-big-0", zones.first().name)
        assertEquals("CPU", zones.first().typeLabel)

        val cpuInfoRaw = """
            Load: 4.12 / 3.80 / 3.25
              24.5% 1890/com.android.systemui: 16.0% user + 8.5% kernel
              12.2% 2450/org.videolan.vlc: 10.1% user + 2.1% kernel
        """.trimIndent()
        val procs = com.example.data.parser.CpuThermalParser.parseCpuInfoProcesses(cpuInfoRaw)
        assertEquals(2, procs.size)
        assertEquals("com.android.systemui", procs.first().processName)
        assertEquals(24.5f, procs.first().totalCpuPct, 0.1f)
    }

    @Test
    fun parsesAppPowerPolicyStandbyAppOpsAndDozeWhitelist() {
        assertEquals(
            com.example.domain.model.StandbyBucket.RARE,
            com.example.data.parser.AppPowerPolicyParser.parseStandbyBucket("40\n")
        )
        assertEquals(
            com.example.domain.model.StandbyBucket.RESTRICTED,
            com.example.data.parser.AppPowerPolicyParser.parseStandbyBucket("45")
        )
        assertEquals(
            false,
            com.example.data.parser.AppPowerPolicyParser.parseAppOpAllowed(
                "RUN_ANY_IN_BACKGROUND: ignore; time=+2d",
                "RUN_ANY_IN_BACKGROUND"
            )
        )
        assertEquals(
            true,
            com.example.data.parser.AppPowerPolicyParser.parseAppOpAllowed(
                "No operations.",
                "WAKE_LOCK"
            )
        )
        val whitelistRaw = """
            system,com.android.vending,10122
            user,org.videolan.vlc,10245
        """.trimIndent()
        assertTrue(com.example.data.parser.AppPowerPolicyParser.parseDozeWhitelisted(whitelistRaw, "org.videolan.vlc"))
        assertEquals(false, com.example.data.parser.AppPowerPolicyParser.parseDozeWhitelisted(whitelistRaw, "com.example.other"))
    }

    @Test
    fun parsesLogcatThreadtimeAndDropboxCrashes() {
        val line = "12-26 00:08:27.123  1234  5678 E AndroidRuntime: FATAL EXCEPTION: main"
        val entry = com.example.data.parser.LogcatCrashParser.parseLogcatLine(line)
        assertTrue(entry != null)
        assertEquals(com.example.domain.model.LogLevel.ERROR, entry!!.level)
        assertEquals(1234, entry.pid)
        assertEquals("AndroidRuntime", entry.tag)
        assertEquals("FATAL EXCEPTION: main", entry.message)

        val dropboxRaw = """
            2026-12-26 00:02:10 data_app_crash (text, 2418 bytes)
            2026-12-26 00:05:44 data_app_anr (text, 8192 bytes)
            2026-12-26 00:06:00 event_log (text, 100 bytes)
        """.trimIndent()
        val crashes = com.example.data.parser.LogcatCrashParser.parseDropboxCrashes(dropboxRaw)
        assertEquals(2, crashes.size)
        assertEquals("ANR", crashes.first().category)
        assertEquals("App Crash", crashes[1].category)
    }

    @Test
    fun directRootManagerInitializesSafelyWithoutCrash() {
        val manager = com.example.shizuku.DirectRootManager()
        val initialStatus = manager.status.value
        assertTrue(
            initialStatus is com.example.shizuku.RootStatus.AvailableNotGranted ||
                initialStatus is com.example.shizuku.RootStatus.Unavailable
        )
        manager.refreshPassive()
        val detected = manager.detectPassiveAvailability()
        assertEquals(initialStatus, detected)
        assertEquals(false, manager.isGranted)
    }
}
