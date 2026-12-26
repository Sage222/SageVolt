package com.example.data.parser

import com.example.domain.model.FullInstalledAppsReport
import com.example.domain.model.InstalledAppStorageInfo

data class ParsedPackageRecord(
    val packageName: String,
    val apkPath: String,
    val uid: Int
)

data class PackageSizeTriple(
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long
)

object AppStorageParser {

    // Matches: package:/data/app/~~xyz/org.videolan.vlc-abc/base.apk=org.videolan.vlc uid:10245
    private val pmListLineRegex = Regex("""^package:(.+)=([^\s=]+)(?:\s+uid:(\d+))?""")
    private val simplePkgRegex = Regex("""^package:([^\s]+)""")
    private val jsonStringRegex = Regex(""""([^"]+)"""")
    private val numberRegex = Regex("""\d+""")

    fun parsePmListPackages(raw: String): List<ParsedPackageRecord> {
        if (raw.isBlank()) return emptyList()
        val seen = LinkedHashMap<String, ParsedPackageRecord>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            val full = pmListLineRegex.find(trimmed)
            if (full != null) {
                val apkPath = full.groupValues[1]
                val pkg = full.groupValues[2]
                val uid = full.groupValues[3].toIntOrNull() ?: -1
                if (pkg.isNotBlank() && pkg !in seen) {
                    seen[pkg] = ParsedPackageRecord(pkg, apkPath, uid)
                }
            } else {
                val simple = simplePkgRegex.find(trimmed)
                if (simple != null) {
                    val pkg = simple.groupValues[1].substringAfterLast('=')
                    if (pkg.isNotBlank() && pkg !in seen) {
                        seen[pkg] = ParsedPackageRecord(pkg, "", -1)
                    }
                }
            }
        }
        return seen.values.toList()
    }

    fun parsePackageNameSet(raw: String): Set<String> {
        if (raw.isBlank()) return emptySet()
        val result = HashSet<String>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("package:")) {
                val pkg = trimmed.removePrefix("package:").substringBefore(' ').substringAfterLast('=').trim()
                if (pkg.isNotBlank()) result += pkg
            }
        }
        return result
    }

    /**
     * Parses `dumpsys diskstats` cached package size arrays as a fast cross-Android fallback.
     * Format:
     *   Package Names: ["org.videolan.vlc","com.whatsapp",...]
     *   App Sizes: [123456,234567,...]
     *   App Data Sizes: [45678,56789,...]
     *   Cache Sizes: [1234,2345,...]
     */
    fun parseDiskStatsSizes(raw: String): Map<String, PackageSizeTriple> {
        if (raw.isBlank()) return emptyMap()
        var names: List<String> = emptyList()
        var appSizes: List<Long> = emptyList()
        var dataSizes: List<Long> = emptyList()
        var cacheSizes: List<Long> = emptyList()

        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("Package Names:") -> {
                    names = jsonStringRegex.findAll(trimmed.substringAfter(':'))
                        .map { it.groupValues[1] }
                        .toList()
                }
                trimmed.startsWith("App Sizes:") -> {
                    appSizes = numberRegex.findAll(trimmed.substringAfter(':'))
                        .mapNotNull { it.value.toLongOrNull() }
                        .toList()
                }
                trimmed.startsWith("App Data Sizes:") -> {
                    dataSizes = numberRegex.findAll(trimmed.substringAfter(':'))
                        .mapNotNull { it.value.toLongOrNull() }
                        .toList()
                }
                trimmed.startsWith("Cache Sizes:") -> {
                    cacheSizes = numberRegex.findAll(trimmed.substringAfter(':'))
                        .mapNotNull { it.value.toLongOrNull() }
                        .toList()
                }
            }
        }

        if (names.isEmpty()) return emptyMap()
        val result = HashMap<String, PackageSizeTriple>(names.size)
        for (i in names.indices) {
            result[names[i]] = PackageSizeTriple(
                appBytes = appSizes.getOrElse(i) { 0L }.coerceAtLeast(0L),
                dataBytes = dataSizes.getOrElse(i) { 0L }.coerceAtLeast(0L),
                cacheBytes = cacheSizes.getOrElse(i) { 0L }.coerceAtLeast(0L)
            )
        }
        return result
    }

    /**
     * Parses streamed `packageName|appBytes|dataBytes|cacheBytes` output from
     * PrivilegedTelemetryService.queryAllPackageStorageStats().
     */
    fun parseLiveStorageStatsStream(raw: String): Map<String, PackageSizeTriple> {
        if (raw.isBlank()) return emptyMap()
        val result = HashMap<String, PackageSizeTriple>()
        raw.lineSequence().forEach { line ->
            val parts = line.trim().split('|')
            if (parts.size == 4) {
                val pkg = parts[0]
                val app = parts[1].toLongOrNull() ?: 0L
                val data = parts[2].toLongOrNull() ?: 0L
                val cache = parts[3].toLongOrNull() ?: 0L
                if (pkg.isNotBlank()) {
                    result[pkg] = PackageSizeTriple(
                        appBytes = app.coerceAtLeast(0L),
                        dataBytes = data.coerceAtLeast(0L),
                        cacheBytes = cache.coerceAtLeast(0L)
                    )
                }
            }
        }
        return result
    }

    fun buildInstalledAppsReport(
        records: List<ParsedPackageRecord>,
        systemPackages: Set<String>,
        disabledPackages: Set<String>,
        liveSizes: Map<String, PackageSizeTriple>,
        diskStatsSizes: Map<String, PackageSizeTriple>,
        runningPssKbByPackage: Map<String, Long>,
        labelResolver: (String) -> String,
        versionResolver: (String) -> String,
        apkFileSizeFallback: (String) -> Long
    ): FullInstalledAppsReport {
        val items = records.map { rec ->
            val sizes = liveSizes[rec.packageName]
                ?: diskStatsSizes[rec.packageName]
                ?: PackageSizeTriple(
                    appBytes = apkFileSizeFallback(rec.apkPath),
                    dataBytes = 0L,
                    cacheBytes = 0L
                )
            val pssKb = runningPssKbByPackage[rec.packageName] ?: 0L
            InstalledAppStorageInfo(
                packageName = rec.packageName,
                appLabel = labelResolver(rec.packageName),
                uid = rec.uid,
                apkPath = rec.apkPath,
                versionName = versionResolver(rec.packageName),
                isSystemApp = rec.packageName in systemPackages,
                isDisabled = rec.packageName in disabledPackages,
                isRunning = pssKb > 0L,
                appSizeBytes = sizes.appBytes,
                dataSizeBytes = sizes.dataBytes,
                cacheSizeBytes = sizes.cacheBytes,
                ramPssKb = pssKb
            )
        }.sortedByDescending { it.totalSizeBytes }

        return FullInstalledAppsReport(
            collectedAtMs = System.currentTimeMillis(),
            apps = items,
            totalAppBytes = items.sumOf { it.appSizeBytes },
            totalDataBytes = items.sumOf { it.dataSizeBytes },
            totalCacheBytes = items.sumOf { it.cacheSizeBytes }
        )
    }
}
