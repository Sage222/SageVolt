package com.example.data.parser

import com.example.domain.model.AppDeepMemoryDetail
import com.example.domain.model.AppMemorySummary
import com.example.domain.model.FullMemoryReport
import com.example.domain.model.MeminfoSystemSummary
import com.example.domain.model.MemoryCategoryRow
import com.example.domain.model.OomCategory
import com.example.domain.model.ProcMemInfo
import com.example.domain.model.ProcStatsMemoryWindow
import com.example.domain.model.ProcessMemoryInfo

object MemoryStatsParser {

    private val procMemLineRegex = Regex("""^([A-Za-z0-9_()]+):\s+(\d+)\s*kB""")
    private val processMemRegex = Regex(
        """^\s*([\d,]+)K:\s+([^\s(]+)\s+\(pid\s+(\d+)(?:[^)]*)\)(?:\s+\(([\d,]+)K\s+in\s+swap\))?"""
    )
    private val oomHeaderRegex = Regex("""^\s*([\d,]+)K:\s+(Native|System|Persistent|Persistent Service|Foreground|Visible|Perceptible|Perceptible Low|Heavy Weight|Backup|A Services|B Services|Previous|Home|Cached)\b""")
    private val summaryKbRegex = Regex("""([\d,]+)K""")
    private val zramLineRegex = Regex("""ZRAM:\s*([\d,]+)K\s+physical\s+used\s+for\s+([\d,]+)K\s+in\s+swap\s+\(([\d,]+)K\s+total\s+swap\)""")
    private val procStatsMemRegex = Regex(
        """\((\d+)\s+samples\):\s+([\d.]+[KMG]B)-([\d.]+[KMG]B)-([\d.]+[KMG]B)/([\d.]+[KMG]B)-([\d.]+[KMG]B)-([\d.]+[KMG]B)"""
    )
    private val procStatsPkgHeaderRegex = Regex("""^\s*\*\s+([^\s/]+)\s*/\s*([a-z0-9_]+)\s*/""")

    fun parseProcMemInfo(raw: String): ProcMemInfo {
        if (raw.isBlank()) return ProcMemInfo()
        val map = mutableMapOf<String, Long>()
        raw.lineSequence().forEach { line ->
            procMemLineRegex.find(line)?.let { m ->
                map[m.groupValues[1]] = m.groupValues[2].toLongOrNull() ?: 0L
            }
        }
        return ProcMemInfo(
            memTotalKb = map["MemTotal"] ?: 0L,
            memFreeKb = map["MemFree"] ?: 0L,
            memAvailableKb = map["MemAvailable"] ?: 0L,
            buffersKb = map["Buffers"] ?: 0L,
            cachedKb = map["Cached"] ?: 0L,
            swapCachedKb = map["SwapCached"] ?: 0L,
            activeKb = map["Active"] ?: 0L,
            inactiveKb = map["Inactive"] ?: 0L,
            swapTotalKb = map["SwapTotal"] ?: 0L,
            swapFreeKb = map["SwapFree"] ?: 0L,
            dirtyKb = map["Dirty"] ?: 0L,
            slabKb = map["Slab"] ?: 0L,
            sReclaimableKb = map["SReclaimable"] ?: 0L,
            kernelStackKb = map["KernelStack"] ?: 0L,
            pageTablesKb = map["PageTables"] ?: 0L
        )
    }

    fun parseFullMemoryReport(
        dumpsysMeminfo: String,
        procMemInfoRaw: String,
        procStatsOutput: String,
        packageToUidMap: Map<String, Int>,
        labelResolver: (String) -> String
    ): FullMemoryReport {
        val procMemInfo = parseProcMemInfo(procMemInfoRaw)
        val procStatsMap = parseProcStats24h(procStatsOutput)

        var section = ""
        var currentOom = OomCategory.OTHER
        val oomTotals = mutableMapOf<OomCategory, Long>()
        val pidToOom = mutableMapOf<Int, OomCategory>()
        val pidToRss = mutableMapOf<Int, Long>()
        val pidToPss = mutableMapOf<Int, Triple<String, Long, Long>>() // processName, pssKb, swapKb

        var totalRamKb = procMemInfo.memTotalKb
        var freeRamKb = procMemInfo.memAvailableKb
        var usedRamKb = procMemInfo.usedKb
        var lostRamKb = 0L
        var cachedPssKb = 0L
        var cachedKernelKb = procMemInfo.cachedKb
        var activePssKb = 0L
        var kernelKb = procMemInfo.slabKb
        var zramPhysKb = 0L
        var zramOrigKb = 0L
        var zramSwapTotalKb = procMemInfo.swapTotalKb

        dumpsysMeminfo.lineSequence().forEach { line ->
            val trimmed = line.trim()
            when {
                trimmed.startsWith("Total RSS by process:") -> {
                    section = "RSS_PROC"
                    return@forEach
                }
                trimmed.startsWith("Total PSS by process:") -> {
                    section = "PSS_PROC"
                    return@forEach
                }
                trimmed.startsWith("Total PSS by OOM adjustment:") -> {
                    section = "PSS_OOM"
                    return@forEach
                }
                trimmed.startsWith("Total PSS by category:") -> {
                    section = "PSS_CAT"
                    return@forEach
                }
                trimmed.startsWith("Total RAM:") -> {
                    section = "SUMMARY"
                    extractFirstKb(trimmed)?.let { totalRamKb = it }
                    return@forEach
                }
                trimmed.startsWith("Free RAM:") -> {
                    extractFirstKb(trimmed)?.let { freeRamKb = it }
                    Regex("""\(([\d,]+)K\s+cached\s+pss\s+\+\s+([\d,]+)K\s+cached\s+kernel""").find(trimmed)?.let { m ->
                        cachedPssKb = parseKb(m.groupValues[1])
                        cachedKernelKb = parseKb(m.groupValues[2])
                    }
                    return@forEach
                }
                trimmed.startsWith("Used RAM:") -> {
                    extractFirstKb(trimmed)?.let { usedRamKb = it }
                    Regex("""\(([\d,]+)K\s+used\s+pss\s+\+\s+([\d,]+)K\s+kernel\)""").find(trimmed)?.let { m ->
                        activePssKb = parseKb(m.groupValues[1])
                        kernelKb = parseKb(m.groupValues[2])
                    }
                    return@forEach
                }
                trimmed.startsWith("Lost RAM:") -> {
                    extractFirstKb(trimmed)?.let { lostRamKb = it }
                    return@forEach
                }
                trimmed.startsWith("ZRAM:") -> {
                    zramLineRegex.find(trimmed)?.let { m ->
                        zramPhysKb = parseKb(m.groupValues[1])
                        zramOrigKb = parseKb(m.groupValues[2])
                        zramSwapTotalKb = parseKb(m.groupValues[3])
                    }
                    return@forEach
                }
            }

            when (section) {
                "RSS_PROC" -> {
                    processMemRegex.find(line)?.let { m ->
                        val rss = parseKb(m.groupValues[1])
                        val pid = m.groupValues[3].toIntOrNull() ?: return@let
                        pidToRss[pid] = rss
                    }
                }
                "PSS_PROC" -> {
                    processMemRegex.find(line)?.let { m ->
                        val pss = parseKb(m.groupValues[1])
                        val procName = m.groupValues[2]
                        val pid = m.groupValues[3].toIntOrNull() ?: return@let
                        val swap = if (m.groupValues[4].isNotBlank()) parseKb(m.groupValues[4]) else 0L
                        pidToPss[pid] = Triple(procName, pss, swap)
                    }
                }
                "PSS_OOM" -> {
                    val oomHeader = oomHeaderRegex.find(line)
                    if (oomHeader != null) {
                        val bucketKb = parseKb(oomHeader.groupValues[1])
                        currentOom = mapOomLabel(oomHeader.groupValues[2])
                        oomTotals[currentOom] = (oomTotals[currentOom] ?: 0L) + bucketKb
                    } else {
                        processMemRegex.find(line)?.let { m ->
                            val pid = m.groupValues[3].toIntOrNull() ?: return@let
                            pidToOom[pid] = currentOom
                            if (pid !in pidToPss) {
                                val pss = parseKb(m.groupValues[1])
                                val procName = m.groupValues[2]
                                val swap = if (m.groupValues[4].isNotBlank()) parseKb(m.groupValues[4]) else 0L
                                pidToPss[pid] = Triple(procName, pss, swap)
                            }
                        }
                    }
                }
            }
        }

        val processes = pidToPss.map { (pid, triple) ->
            val (procName, pssKb, swapKb) = triple
            val pkg = procName.substringBefore(":")
            val oom = pidToOom[pid] ?: OomCategory.OTHER
            ProcessMemoryInfo(
                pid = pid,
                processName = procName,
                packageName = pkg,
                appLabel = labelResolver(pkg),
                totalPssKb = pssKb,
                privateDirtyKb = (pssKb - swapKb).coerceAtLeast(0L),
                privateCleanKb = 0L,
                swapPssKb = swapKb,
                rssKb = pidToRss[pid] ?: pssKb,
                oomCategory = oom
            )
        }.sortedByDescending { it.totalPssKb }

        val apps = processes
            .groupBy { it.packageName }
            .map { (pkg, procs) ->
                val sortedProcs = procs.sortedByDescending { it.totalPssKb }
                val ps24 = procStatsMap[pkg]
                AppMemorySummary(
                    packageName = pkg,
                    appLabel = labelResolver(pkg),
                    uid = packageToUidMap[pkg] ?: -1,
                    totalPssKb = procs.sumOf { it.totalPssKb },
                    privateDirtyKb = procs.sumOf { it.privateDirtyKb },
                    privateCleanKb = procs.sumOf { it.privateCleanKb },
                    swapPssKb = procs.sumOf { it.swapPssKb },
                    rssKb = procs.sumOf { it.rssKb },
                    processCount = procs.size,
                    primaryOomCategory = sortedProcs.minByOrNull { it.oomCategory.ordinal }?.oomCategory
                        ?: OomCategory.OTHER,
                    processes = sortedProcs,
                    avg24hPssKb = ps24?.avgPssKb,
                    max24hPssKb = ps24?.maxPssKb,
                    avg24hUssKb = ps24?.avgUssKb,
                    max24hUssKb = ps24?.maxUssKb
                )
            }
            .sortedByDescending { it.totalPssKb }

        val systemSummary = MeminfoSystemSummary(
            totalRamKb = totalRamKb,
            freeRamKb = freeRamKb,
            usedRamKb = usedRamKb,
            lostRamKb = lostRamKb,
            cachedPssKb = cachedPssKb,
            cachedKernelKb = cachedKernelKb,
            activePssKb = activePssKb,
            kernelKb = kernelKb,
            zramPhysicalKb = zramPhysKb,
            zramOrigKb = zramOrigKb,
            zramSwapTotalKb = zramSwapTotalKb,
            oomTotalsKb = oomTotals
        )

        return FullMemoryReport(
            collectedAtMs = System.currentTimeMillis(),
            procMemInfo = procMemInfo,
            systemSummary = systemSummary,
            apps = apps,
            processes = processes
        )
    }

    fun parseAppDeepMeminfo(
        packageName: String,
        appLabel: String,
        rawOutput: String,
        procStats24h: ProcStatsMemoryWindow? = null
    ): AppDeepMemoryDetail {
        val pids = mutableListOf<Int>()
        val categoryTotals = linkedMapOf<String, MutableCategory>()
        var totalPss = 0L
        var privateDirty = 0L
        var privateClean = 0L
        var swapDirty = 0L
        var rss = 0L
        var views = 0
        var viewRootImpl = 0
        var appContexts = 0
        var activities = 0
        var assets = 0
        var localBinders = 0
        var proxyBinders = 0
        var sqlMemKb = 0L

        val pidRegex = Regex("""MEMINFO in pid (\d+)""")
        val categoryNames = listOf(
            "Native Heap", "Dalvik Heap", "Dalvik Other", "Stack", "Ashmem",
            "Gfx dev", "Other dev", ".so mmap", ".jar mmap", ".apk mmap",
            ".ttf mmap", ".dex mmap", ".oat mmap", ".art mmap", "Other mmap",
            "EGL mtrack", "GL mtrack", "Unknown"
        )

        rawOutput.lineSequence().forEach { line ->
            val trimmed = line.trim()
            pidRegex.find(trimmed)?.groupValues?.get(1)?.toIntOrNull()?.let { pid ->
                if (pid !in pids) pids += pid
            }

            if (trimmed.startsWith("TOTAL ") && !trimmed.startsWith("TOTAL PSS") && !trimmed.startsWith("TOTAL SWAP")) {
                val nums = trimmed.removePrefix("TOTAL").trim().split(Regex("""\s+""")).mapNotNull { it.toLongOrNull() }
                if (nums.size >= 4) {
                    totalPss += nums[0]
                    privateDirty += nums[1]
                    privateClean += nums[2]
                    swapDirty += nums[3]
                    if (nums.size >= 5) rss += nums[4]
                }
                return@forEach
            }

            for (cat in categoryNames) {
                if (trimmed.startsWith(cat)) {
                    val nums = trimmed.removePrefix(cat).trim().split(Regex("""\s+""")).mapNotNull { it.toLongOrNull() }
                    if (nums.size >= 4) {
                        val acc = categoryTotals.getOrPut(cat) { MutableCategory(cat) }
                        acc.pss += nums[0]
                        acc.privDirty += nums[1]
                        acc.privClean += nums[2]
                        acc.swapDirty += nums[3]
                        if (nums.size >= 5) acc.rss += nums[4]
                    }
                    return@forEach
                }
            }

            Regex("""Views:\s*(\d+)""").find(trimmed)?.groupValues?.get(1)?.toIntOrNull()?.let { views += it }
            Regex("""ViewRootImpl:\s*(\d+)""").find(trimmed)?.groupValues?.get(1)?.toIntOrNull()?.let { viewRootImpl += it }
            Regex("""AppContexts:\s*(\d+)""").find(trimmed)?.groupValues?.get(1)?.toIntOrNull()?.let { appContexts += it }
            Regex("""Activities:\s*(\d+)""").find(trimmed)?.groupValues?.get(1)?.toIntOrNull()?.let { activities += it }
            Regex("""Assets:\s*(\d+)""").find(trimmed)?.groupValues?.get(1)?.toIntOrNull()?.let { assets += it }
            Regex("""Local Binders:\s*(\d+)""").find(trimmed)?.groupValues?.get(1)?.toIntOrNull()?.let { localBinders += it }
            Regex("""Proxy Binders:\s*(\d+)""").find(trimmed)?.groupValues?.get(1)?.toIntOrNull()?.let { proxyBinders += it }
            Regex("""MEMORY_USED:\s*(\d+)""").find(trimmed)?.groupValues?.get(1)?.toLongOrNull()?.let { sqlMemKb += it }
        }

        val rows = categoryTotals.values
            .filter { it.pss > 0L || it.rss > 0L }
            .map {
                MemoryCategoryRow(
                    name = it.name,
                    pssTotalKb = it.pss,
                    privateDirtyKb = it.privDirty,
                    privateCleanKb = it.privClean,
                    swapDirtyKb = it.swapDirty,
                    rssTotalKb = it.rss
                )
            }
            .sortedByDescending { it.pssTotalKb }

        if (totalPss == 0L && rows.isNotEmpty()) {
            totalPss = rows.sumOf { it.pssTotalKb }
            privateDirty = rows.sumOf { it.privateDirtyKb }
            privateClean = rows.sumOf { it.privateCleanKb }
            swapDirty = rows.sumOf { it.swapDirtyKb }
            rss = rows.sumOf { it.rssTotalKb }
        }

        return AppDeepMemoryDetail(
            packageName = packageName,
            appLabel = appLabel,
            pids = pids,
            totalPssKb = totalPss,
            privateDirtyKb = privateDirty,
            privateCleanKb = privateClean,
            swapDirtyKb = swapDirty,
            rssKb = rss,
            categories = rows,
            views = views,
            viewRootImpl = viewRootImpl,
            appContexts = appContexts,
            activities = activities,
            assets = assets,
            localBinders = localBinders,
            proxyBinders = proxyBinders,
            sqlMemoryUsedKb = sqlMemKb,
            procStats24h = procStats24h
        )
    }

    fun parseProcStats24h(raw: String): Map<String, ProcStatsMemoryWindow> {
        if (raw.isBlank()) return emptyMap()
        val result = mutableMapOf<String, ProcStatsMemoryWindow>()
        var currentPkg: String? = null
        raw.lineSequence().forEach { line ->
            procStatsPkgHeaderRegex.find(line)?.let { m ->
                currentPkg = m.groupValues[1].substringBefore(":")
                return@forEach
            }
            val pkg = currentPkg ?: return@forEach
            procStatsMemRegex.find(line)?.let { m ->
                val samples = m.groupValues[1].toIntOrNull() ?: 0
                val minPss = parseHumanMemToKb(m.groupValues[2])
                val avgPss = parseHumanMemToKb(m.groupValues[3])
                val maxPss = parseHumanMemToKb(m.groupValues[4])
                val minUss = parseHumanMemToKb(m.groupValues[5])
                val avgUss = parseHumanMemToKb(m.groupValues[6])
                val maxUss = parseHumanMemToKb(m.groupValues[7])
                val existing = result[pkg]
                if (existing == null || avgPss > existing.avgPssKb) {
                    result[pkg] = ProcStatsMemoryWindow(
                        packageName = pkg,
                        minPssKb = minPss,
                        avgPssKb = avgPss,
                        maxPssKb = maxPss,
                        minUssKb = minUss,
                        avgUssKb = avgUss,
                        maxUssKb = maxUss,
                        samples = samples
                    )
                }
            }
        }
        return result
    }

    private fun parseHumanMemToKb(token: String): Long {
        val upper = token.uppercase()
        return when {
            upper.endsWith("GB") -> ((upper.removeSuffix("GB").toDoubleOrNull() ?: 0.0) * 1024 * 1024).toLong()
            upper.endsWith("MB") -> ((upper.removeSuffix("MB").toDoubleOrNull() ?: 0.0) * 1024).toLong()
            upper.endsWith("KB") -> (upper.removeSuffix("KB").toDoubleOrNull() ?: 0.0).toLong()
            else -> 0L
        }
    }

    private fun mapOomLabel(label: String): OomCategory = when (label) {
        "Native" -> OomCategory.NATIVE
        "System" -> OomCategory.SYSTEM
        "Persistent", "Persistent Service" -> OomCategory.PERSISTENT
        "Foreground" -> OomCategory.FOREGROUND
        "Visible" -> OomCategory.VISIBLE
        "Perceptible", "Perceptible Low" -> OomCategory.PERCEPTIBLE
        "A Services", "B Services" -> OomCategory.SERVICES
        "Cached", "Previous", "Home" -> OomCategory.CACHED
        else -> OomCategory.OTHER
    }

    private fun extractFirstKb(line: String): Long? =
        summaryKbRegex.find(line)?.groupValues?.get(1)?.let(::parseKb)

    private fun parseKb(raw: String): Long =
        raw.replace(",", "").trim().toLongOrNull() ?: 0L

    private class MutableCategory(
        val name: String,
        var pss: Long = 0L,
        var privDirty: Long = 0L,
        var privClean: Long = 0L,
        var swapDirty: Long = 0L,
        var rss: Long = 0L
    )
}
