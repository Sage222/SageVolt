package com.example.data.parser

import com.example.domain.model.CrashDropboxEntry
import com.example.domain.model.LogLevel
import com.example.domain.model.LogcatEntry
import java.util.concurrent.atomic.AtomicLong

object LogcatCrashParser {

    private val idCounter = AtomicLong(1L)

    // Standard `logcat -v threadtime`:
    // 12-26 00:08:27.123  1234  5678 I ActivityManager: Displayed com.example/.MainActivity
    private val threadtimeRegex = Regex(
        """^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d{3})\s+(\d+)\s+(\d+)\s+([VDIWEFA])\s+([^:]+?)\s*:\s*(.*)$"""
    )

    // `dumpsys dropbox` header line:
    // 2026-12-26 00:04:12 data_app_crash (text, 2418 bytes)
    private val dropboxLineRegex = Regex(
        """^(\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2})\s+(\S+)\s+\(([^)]+)\)"""
    )

    fun parseLogcatLine(rawLine: String): LogcatEntry? {
        val trimmed = rawLine.trimEnd()
        if (trimmed.isEmpty() || trimmed.startsWith("--------- beginning of")) return null

        val match = threadtimeRegex.find(trimmed)
        if (match != null) {
            val ts = match.groupValues[1]
            val pid = match.groupValues[2].toIntOrNull() ?: 0
            val tid = match.groupValues[3].toIntOrNull() ?: 0
            val level = when (match.groupValues[4]) {
                "V" -> LogLevel.VERBOSE
                "D" -> LogLevel.DEBUG
                "I" -> LogLevel.INFO
                "W" -> LogLevel.WARN
                "E", "F", "A" -> LogLevel.ERROR
                else -> LogLevel.INFO
            }
            val tag = match.groupValues[5].trim()
            val message = match.groupValues[6]
            return LogcatEntry(
                id = idCounter.getAndIncrement(),
                timestamp = ts,
                pid = pid,
                tid = tid,
                level = level,
                tag = tag,
                message = message,
                rawLine = trimmed
            )
        }

        // Fallback for non-threadtime lines (e.g., continuation lines)
        return LogcatEntry(
            id = idCounter.getAndIncrement(),
            timestamp = "",
            pid = 0,
            tid = 0,
            level = LogLevel.VERBOSE,
            tag = "raw",
            message = trimmed,
            rawLine = trimmed
        )
    }

    /**
     * Parses `dumpsys dropbox` summary into recent crash, ANR, and tombstone records.
     */
    fun parseDropboxCrashes(raw: String, limit: Int = 40): List<CrashDropboxEntry> {
        if (raw.isBlank()) return emptyList()
        val entries = mutableListOf<CrashDropboxEntry>()
        val interestingTags = setOf(
            "data_app_crash",
            "data_app_anr",
            "data_app_native_crash",
            "system_app_crash",
            "system_app_anr",
            "system_server_crash",
            "system_server_anr",
            "SYSTEM_TOMBSTONE"
        )
        for (line in raw.lineSequence()) {
            val match = dropboxLineRegex.find(line.trim()) ?: continue
            val ts = match.groupValues[1]
            val tag = match.groupValues[2]
            val details = match.groupValues[3]
            if (tag in interestingTags || tag.contains("crash", ignoreCase = true) || tag.contains("anr", ignoreCase = true)) {
                val category = when {
                    tag.contains("anr", ignoreCase = true) -> "ANR"
                    tag.contains("native", ignoreCase = true) || tag.contains("tombstone", ignoreCase = true) -> "Native Crash"
                    else -> "App Crash"
                }
                entries += CrashDropboxEntry(
                    timestamp = ts,
                    tag = tag,
                    category = category,
                    summary = details
                )
            }
        }
        return entries.reversed().take(limit)
    }
}
