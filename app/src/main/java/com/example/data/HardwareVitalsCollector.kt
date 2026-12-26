package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import com.example.data.parser.MemoryStatsParser
import com.example.domain.model.HardwareVitals
import com.example.domain.model.ProcMemInfo
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class HardwareVitalsCollector(private val context: Context) {

    private val labelCache = ConcurrentHashMap<String, String>()

    fun collectHardwareVitals(): HardwareVitals {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val statusLabel = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "Unknown"
        }

        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val plugSource = when {
            plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> "AC Fast"
            plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> "USB"
            plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> "Wireless"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                plugged and BatteryManager.BATTERY_PLUGGED_DOCK != 0 -> "Dock"
            else -> "Battery"
        }

        val health = batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val healthLabel = when (health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }

        val technology = batteryIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "Li-ion" }
        val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f

        val cycleCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            batteryIntent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it >= 0 }
        } else {
            null
        }

        val rawCurrentNow = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val rawCurrentAvg = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE) ?: 0
        val currentNowMa = normalizeCurrentMa(rawCurrentNow, isCharging)
        val currentAvgMa = normalizeCurrentMa(rawCurrentAvg, isCharging)

        val powerWatts = if (voltageMv > 0) {
            (voltageMv / 1000f) * (currentNowMa / 1000f)
        } else 0f

        val chargeCounterUah = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: 0
        val chargeCounterMah = if (chargeCounterUah > 0 && chargeCounterUah != Int.MIN_VALUE) {
            chargeCounterUah / 1000f
        } else 0f

        val elapsedMs = SystemClock.elapsedRealtime()
        val uptimeMs = SystemClock.uptimeMillis()
        val deepSleepMs = (elapsedMs - uptimeMs).coerceAtLeast(0L)

        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val procMemInfo = readLocalProcMemInfo()

        return HardwareVitals(
            timestampMs = System.currentTimeMillis(),
            batteryLevelPct = pct,
            isCharging = isCharging,
            statusLabel = statusLabel,
            plugSource = plugSource,
            healthLabel = healthLabel,
            technology = technology,
            voltageMv = voltageMv,
            currentNowMa = currentNowMa,
            currentAvgMa = currentAvgMa,
            powerWatts = powerWatts,
            temperatureC = tempC,
            chargeCounterMah = chargeCounterMah,
            cycleCount = cycleCount,
            elapsedRealtimeMs = elapsedMs,
            uptimeMs = uptimeMs,
            deepSleepMs = deepSleepMs,
            totalRamBytes = memInfo.totalMem,
            availRamBytes = memInfo.availMem,
            lowMemory = memInfo.lowMemory,
            lowMemThresholdBytes = memInfo.threshold,
            procMemInfo = procMemInfo,
            deviceModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            kernelVersion = System.getProperty("os.version") ?: "Linux"
        )
    }

    fun readLocalProcMemInfo(): ProcMemInfo {
        return try {
            val file = File("/proc/meminfo")
            if (file.canRead()) {
                MemoryStatsParser.parseProcMemInfo(file.readText())
            } else {
                ProcMemInfo()
            }
        } catch (_: Throwable) {
            ProcMemInfo()
        }
    }

    fun resolveAppLabel(packageName: String): String {
        if (packageName.isBlank()) return "Unknown"
        labelCache[packageName]?.let { return it }

        val wellKnown = when (packageName) {
            "android.root" -> "Kernel / Root"
            "android.system" -> "Android System"
            "android.kernel" -> "Linux Kernel"
            "android.wifi" -> "Wi-Fi Subsystem"
            "android.mediaserver" -> "Media Server"
            "com.android.shell" -> "ADB Shell"
            "com.android.phone" -> "Cellular & Phone"
            "com.android.bluetooth" -> "Bluetooth Stack"
            "system_server" -> "System Server"
            else -> null
        }
        if (wellKnown != null) {
            labelCache[packageName] = wellKnown
            return wellKnown
        }

        val resolved = try {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString().ifBlank { beautifyPackageName(packageName) }
        } catch (_: PackageManager.NameNotFoundException) {
            beautifyPackageName(packageName)
        } catch (_: Throwable) {
            beautifyPackageName(packageName)
        }
        labelCache[packageName] = resolved
        return resolved
    }

    fun resolveAppVersion(packageName: String): String {
        if (packageName.isBlank()) return ""
        return try {
            val info = context.packageManager.getPackageInfo(packageName, 0)
            info.versionName.orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    fun getApkFileSizeBytes(apkPath: String): Long {
        if (apkPath.isBlank()) return 0L
        return runCatching {
            val f = File(apkPath)
            if (f.exists() && f.isFile) f.length().coerceAtLeast(0L) else 0L
        }.getOrDefault(0L)
    }

    private fun beautifyPackageName(pkg: String): String {
        if (pkg.startsWith("uid.")) return "System (${pkg.uppercase()})"
        val last = pkg.substringAfterLast('.').substringBefore(':')
        return if (last.isNotBlank()) {
            last.replaceFirstChar { it.uppercase() }
        } else {
            pkg
        }
    }

    private fun normalizeCurrentMa(raw: Int, isCharging: Boolean): Float {
        if (raw == Int.MIN_VALUE || raw == 0) return 0f
        val magnitudeMa = if (abs(raw) > 10_000) abs(raw) / 1000f else abs(raw).toFloat()
        return if (isCharging) magnitudeMa else -magnitudeMa
    }
}
