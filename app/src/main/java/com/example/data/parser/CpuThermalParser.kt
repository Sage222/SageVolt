package com.example.data.parser

import com.example.domain.model.CpuCoreInfo
import com.example.domain.model.CpuProcessInfo
import com.example.domain.model.CpuThermalSnapshot
import com.example.domain.model.ThermalZoneInfo

data class ProcStatSample(
    val totalActive: Long,
    val totalAll: Long,
    val perCore: Map<Int, Pair<Long, Long>>
)

object CpuThermalParser {

    private val cpuLineRegex = Regex("""^cpu(\d*)\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s+(\d+)""")
    private val thermalTempRegex = Regex("""Temperature\{mValue=([-\d.]+),\s*mType=(\d+),\s*mName=([^,]+),\s*mStatus=(\d+)\}""")
    private val thermalStatusRegex = Regex("""Thermal Status:\s*(\d+)""")
    private val cpuInfoProcRegex = Regex("""^\s*([\d.]+)%\s+(\d+)/([^:\s]+):(?:\s+([\d.]+)%\s+user\s*\+\s*([\d.]+)%\s+kernel)?""")

    fun parseProcStat(raw: String): ProcStatSample? {
        if (raw.isBlank()) return null
        var totalActive = 0L
        var totalAll = 0L
        val perCore = mutableMapOf<Int, Pair<Long, Long>>()

        for (line in raw.lineSequence()) {
            val match = cpuLineRegex.find(line.trim()) ?: continue
            val coreStr = match.groupValues[1]
            val user = match.groupValues[2].toLongOrNull() ?: 0L
            val nice = match.groupValues[3].toLongOrNull() ?: 0L
            val system = match.groupValues[4].toLongOrNull() ?: 0L
            val idle = match.groupValues[5].toLongOrNull() ?: 0L
            val iowait = match.groupValues[6].toLongOrNull() ?: 0L
            val irq = match.groupValues[7].toLongOrNull() ?: 0L
            val softirq = match.groupValues[8].toLongOrNull() ?: 0L

            val active = user + nice + system + irq + softirq
            val all = active + idle + iowait
            if (coreStr.isEmpty()) {
                totalActive = active
                totalAll = all
            } else {
                val idx = coreStr.toIntOrNull() ?: continue
                perCore[idx] = active to all
            }
        }
        if (totalAll == 0L && perCore.isEmpty()) return null
        return ProcStatSample(totalActive, totalAll, perCore)
    }

    fun computeLoadPercent(prev: ProcStatSample?, curr: ProcStatSample?): Pair<Float, Map<Int, Float>> {
        if (prev == null || curr == null) return 0f to emptyMap()
        val deltaAll = (curr.totalAll - prev.totalAll).coerceAtLeast(1L)
        val deltaActive = (curr.totalActive - prev.totalActive).coerceAtLeast(0L)
        val overallPct = ((deltaActive.toFloat() / deltaAll.toFloat()) * 100f).coerceIn(0f, 100f)

        val coreLoads = mutableMapOf<Int, Float>()
        for ((coreIdx, currPair) in curr.perCore) {
            val prevPair = prev.perCore[coreIdx] ?: continue
            val dAll = (currPair.second - prevPair.second).coerceAtLeast(1L)
            val dAct = (currPair.first - prevPair.first).coerceAtLeast(0L)
            coreLoads[coreIdx] = ((dAct.toFloat() / dAll.toFloat()) * 100f).coerceIn(0f, 100f)
        }
        return overallPct to coreLoads
    }

    /**
     * Parses `dumpsys thermalservice` output into live thermal zones and throttling status.
     */
    fun parseThermalService(raw: String): Pair<Int, List<ThermalZoneInfo>> {
        if (raw.isBlank()) return 0 to emptyList()
        var throttlingStatus = thermalStatusRegex.find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val zones = linkedMapOf<String, ThermalZoneInfo>()

        for (match in thermalTempRegex.findAll(raw)) {
            val value = match.groupValues[1].toFloatOrNull() ?: continue
            if (value <= -50f || value > 160f) continue
            val typeId = match.groupValues[2].toIntOrNull() ?: -1
            val name = match.groupValues[3].trim()
            val status = match.groupValues[4].toIntOrNull() ?: 0
            if (status > throttlingStatus) throttlingStatus = status

            val typeLabel = when (typeId) {
                0 -> "CPU"
                1 -> "GPU"
                2 -> "Battery"
                3 -> "Skin"
                4 -> "USB Port"
                5 -> "Power Amp"
                6 -> "BCL Voltage"
                7 -> "BCL Current"
                8 -> "BCL Percent"
                9 -> "NPU"
                10 -> "Modem"
                11 -> "Display"
                else -> "Sensor"
            }
            zones[name] = ThermalZoneInfo(
                name = name,
                typeLabel = typeLabel,
                temperatureC = value,
                statusCode = status
            )
        }

        val sorted = zones.values.sortedByDescending { it.temperatureC }
        return throttlingStatus to sorted
    }

    /**
     * Parses `dumpsys cpuinfo` into top live CPU-consuming processes.
     */
    fun parseCpuInfoProcesses(raw: String, limit: Int = 15): List<CpuProcessInfo> {
        if (raw.isBlank()) return emptyList()
        val list = mutableListOf<CpuProcessInfo>()
        for (line in raw.lineSequence()) {
            val match = cpuInfoProcRegex.find(line) ?: continue
            val totalPct = match.groupValues[1].toFloatOrNull() ?: continue
            val pid = match.groupValues[2].toIntOrNull() ?: continue
            val name = match.groupValues[3].trim()
            val userPct = match.groupValues[4].toFloatOrNull() ?: 0f
            val kernelPct = match.groupValues[5].toFloatOrNull() ?: 0f
            list += CpuProcessInfo(
                pid = pid,
                processName = name,
                totalCpuPct = totalPct,
                userCpuPct = userPct,
                kernelCpuPct = kernelPct
            )
        }
        return list.sortedByDescending { it.totalCpuPct }.take(limit)
    }

    fun buildSnapshot(
        cores: List<CpuCoreInfo>,
        overallLoadPct: Float,
        loadAvg1m: String,
        thermalServiceRaw: String,
        cpuInfoRaw: String,
        batteryTempC: Float
    ): CpuThermalSnapshot {
        val (throttleStatus, zones) = parseThermalService(thermalServiceRaw)
        val processes = parseCpuInfoProcesses(cpuInfoRaw)
        val allZones = if (zones.isEmpty() && batteryTempC > 0f) {
            listOf(ThermalZoneInfo("battery_sensor", "Battery", batteryTempC, 0))
        } else {
            zones
        }
        val throttleLabel = when (throttleStatus) {
            0 -> "Nominal"
            1 -> "Light"
            2 -> "Moderate"
            3 -> "Severe"
            4 -> "Critical"
            5 -> "Emergency"
            else -> "Shutdown"
        }
        return CpuThermalSnapshot(
            collectedAtMs = System.currentTimeMillis(),
            overallLoadPct = overallLoadPct,
            loadAverage1m = loadAvg1m,
            cores = cores,
            thermalZones = allZones,
            throttlingStatusCode = throttleStatus,
            throttlingLabel = throttleLabel,
            topProcesses = processes
        )
    }
}
