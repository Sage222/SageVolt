package com.example.data.parser

import com.example.domain.model.AppPowerPolicy
import com.example.domain.model.StandbyBucket

object AppPowerPolicyParser {

    /**
     * Parses `am get-standby-bucket <pkg>` output (returns numeric value like 10, 20, 30, 40, 45, 50 or name).
     */
    fun parseStandbyBucket(raw: String): StandbyBucket {
        val trimmed = raw.trim().lowercase()
        val numeric = Regex("""\b(\d+)\b""").find(trimmed)?.groupValues?.get(1)?.toIntOrNull()
        if (numeric != null) {
            return when {
                numeric <= 10 -> StandbyBucket.ACTIVE
                numeric <= 20 -> StandbyBucket.WORKING_SET
                numeric <= 30 -> StandbyBucket.FREQUENT
                numeric <= 40 -> StandbyBucket.RARE
                else -> StandbyBucket.RESTRICTED
            }
        }
        return when {
            trimmed.contains("active") -> StandbyBucket.ACTIVE
            trimmed.contains("working") -> StandbyBucket.WORKING_SET
            trimmed.contains("frequent") -> StandbyBucket.FREQUENT
            trimmed.contains("rare") -> StandbyBucket.RARE
            trimmed.contains("restricted") -> StandbyBucket.RESTRICTED
            else -> StandbyBucket.UNKNOWN
        }
    }

    /**
     * Parses `appops get <pkg> RUN_ANY_IN_BACKGROUND` or `appops get <pkg> WAKE_LOCK`.
     * Returns true when allowed (default/allow), false when restricted (ignore/deny).
     */
    fun parseAppOpAllowed(raw: String, opName: String): Boolean {
        val lower = raw.lowercase()
        if (lower.contains("no operations")) return true
        val line = raw.lineSequence().firstOrNull {
            it.contains(opName, ignoreCase = true)
        } ?: raw
        val normalized = line.lowercase()
        return when {
            normalized.contains(": ignore") || normalized.contains("mode=ignore") -> false
            normalized.contains(": deny") || normalized.contains("mode=deny") -> false
            normalized.contains(": errored") -> false
            else -> true
        }
    }

    /**
     * Parses `dumpsys deviceidle whitelist` output to check whether `packageName` is exempted from Doze.
     */
    fun parseDozeWhitelisted(raw: String, packageName: String): Boolean {
        if (raw.isBlank()) return false
        return raw.lineSequence().any { line ->
            val parts = line.trim().split(',')
            parts.size >= 2 && parts[1].trim() == packageName
        }
    }

    fun buildPolicy(
        packageName: String,
        appLabel: String,
        standbyRaw: String,
        runInBgRaw: String,
        wakeLockRaw: String,
        dozeWhitelistRaw: String
    ): AppPowerPolicy {
        return AppPowerPolicy(
            packageName = packageName,
            appLabel = appLabel,
            standbyBucket = parseStandbyBucket(standbyRaw),
            runAnyInBackgroundAllowed = parseAppOpAllowed(runInBgRaw, "RUN_ANY_IN_BACKGROUND"),
            wakeLockAllowed = parseAppOpAllowed(wakeLockRaw, "WAKE_LOCK"),
            isDozeWhitelisted = parseDozeWhitelisted(dozeWhitelistRaw, packageName)
        )
    }
}
