package com.example.ui.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object TelemetryFormatters {

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "0s"
        val totalSeconds = ms / 1000L
        val days = totalSeconds / 86_400L
        val hours = (totalSeconds % 86_400L) / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            days > 0 -> "${days}d ${hours}h ${minutes}m"
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m ${seconds}s"
            totalSeconds > 0 -> "${seconds}s"
            else -> "${ms}ms"
        }
    }

    fun formatCompactDuration(ms: Long): String {
        if (ms <= 0L) return "0s"
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m ${seconds}s"
            totalSeconds > 0 -> "${seconds}s"
            else -> "${ms}ms"
        }
    }

    fun formatMemoryKb(kb: Long): String {
        val absKb = abs(kb)
        val sign = if (kb < 0) "-" else ""
        return when {
            absKb >= 1024L * 1024L -> String.format(Locale.US, "%s%.2f GB", sign, absKb / (1024.0 * 1024.0))
            absKb >= 1024L -> String.format(Locale.US, "%s%.1f MB", sign, absKb / 1024.0)
            else -> "$sign$absKb KB"
        }
    }

    fun formatMemoryBytes(bytes: Long): String = formatMemoryKb(bytes / 1024L)

    fun formatNetworkBytes(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    fun formatTemperature(tempC: Float, useFahrenheit: Boolean): String {
        return if (useFahrenheit) {
            val f = tempC * 9f / 5f + 32f
            String.format(Locale.US, "%.1f°F", f)
        } else {
            String.format(Locale.US, "%.1f°C", tempC)
        }
    }

    fun formatCurrentMa(currentMa: Float): String {
        val sign = if (currentMa > 0f) "+" else ""
        return String.format(Locale.US, "%s%.0f mA", sign, currentMa)
    }

    fun formatPowerWatts(watts: Float): String {
        val sign = if (watts > 0f) "+" else ""
        return String.format(Locale.US, "%s%.2f W", sign, watts)
    }

    fun formatMah(mah: Double): String {
        return when {
            mah >= 100.0 -> String.format(Locale.US, "%.0f mAh", mah)
            mah >= 10.0 -> String.format(Locale.US, "%.1f mAh", mah)
            else -> String.format(Locale.US, "%.2f mAh", mah)
        }
    }

    fun formatTimestamp(ms: Long): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(ms))
    }
}
