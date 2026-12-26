package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CpuCoreInfo
import com.example.domain.model.CpuThermalSnapshot
import com.example.domain.model.PrivilegeState
import com.example.ui.components.MetricPillTile
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.TelemetryMonoStyle
import com.example.ui.util.TelemetryFormatters
import java.util.Locale

@Composable
fun CpuThermalScreen(
    snapshot: CpuThermalSnapshot,
    privilegeState: PrivilegeState,
    useFahrenheit: Boolean,
    onStartPolling: () -> Unit,
    onStopPolling: () -> Unit,
    onBack: () -> Unit
) {
    val accents = LocalTelemetryAccents.current

    DisposableEffect(Unit) {
        onStartPolling()
        onDispose { onStopPolling() }
    }

    val throttleColor = when (snapshot.throttlingStatusCode) {
        0 -> accents.emerald
        1 -> accents.cyan
        2 -> accents.amber
        else -> accents.coral
    }

    val onlineCount = snapshot.cores.count { it.isOnline }
    val peakFreqMhz = (snapshot.cores.maxOfOrNull { it.currentFreqKhz } ?: 0L) / 1000L

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("cpu_thermal_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("cpu_thermal_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CPU Frequencies & Thermal Lab",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (privilegeState.isReady) {
                            "Live 1.5s polling · ${snapshot.cores.size} cores · Thermal & Process telemetry"
                        } else {
                            "Live sysfs polling · Connect Root/Shizuku for thermal zones & CPU processes"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // KPI Summary Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricPillTile(
                    label = "CPU Load",
                    value = String.format(Locale.US, "%.1f%%", snapshot.overallLoadPct),
                    accentColor = if (snapshot.overallLoadPct > 80f) accents.coral else accents.cyan,
                    sublabel = "1m avg: ${snapshot.loadAverage1m}",
                    modifier = Modifier.weight(1f)
                )
                MetricPillTile(
                    label = "Peak Clock",
                    value = if (peakFreqMhz > 0L) "$peakFreqMhz MHz" else "--",
                    accentColor = accents.emerald,
                    sublabel = "$onlineCount/${snapshot.cores.size} online",
                    modifier = Modifier.weight(1f)
                )
                MetricPillTile(
                    label = "Thermal",
                    value = snapshot.throttlingLabel,
                    accentColor = throttleColor,
                    sublabel = "${snapshot.thermalZones.size} sensors",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Per-Core Frequency & Load Canvas Chart
        item {
            TelemetryCard {
                SectionHeader(
                    title = "Per-Core Clocks & Utilization",
                    icon = Icons.Rounded.Speed,
                    accentColor = accents.cyan
                )
                Spacer(Modifier.height(14.dp))
                if (snapshot.cores.isEmpty()) {
                    Text(
                        text = "Sampling CPU core frequencies…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    CpuCoresCanvasBarChart(
                        cores = snapshot.cores,
                        barColor = accents.cyan,
                        loadColor = accents.emerald,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    snapshot.cores.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { core ->
                                CpuCoreChipRow(core = core, modifier = Modifier.weight(1f))
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Thermal Zones Card
        item {
            TelemetryCard {
                SectionHeader(
                    title = "Hardware Thermal Zones",
                    icon = Icons.Rounded.DeviceThermostat,
                    accentColor = throttleColor,
                    trailing = {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = throttleColor.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = snapshot.throttlingLabel.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = throttleColor,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                )
                Spacer(Modifier.height(12.dp))
                if (snapshot.thermalZones.isEmpty()) {
                    Text(
                        text = "No thermal sensors reported yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    snapshot.thermalZones.take(12).forEach { zone ->
                        val tempColor = when {
                            zone.temperatureC >= 55f -> accents.coral
                            zone.temperatureC >= 42f -> accents.amber
                            else -> accents.emerald
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = zone.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = zone.typeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = TelemetryFormatters.formatTemperature(zone.temperatureC, useFahrenheit),
                                style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                                color = tempColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Top Live CPU Processes
        item {
            SectionHeader(
                title = "Top Live CPU Processes",
                icon = Icons.Rounded.DeveloperBoard,
                accentColor = accents.amber
            )
        }

        if (snapshot.topProcesses.isEmpty()) {
            item {
                TelemetryCard {
                    Text(
                        text = if (privilegeState.isReady) {
                            "Waiting for `dumpsys cpuinfo` process sample…"
                        } else {
                            "Connect Direct Root or Shizuku to view live per-process CPU usage (`dumpsys cpuinfo`)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(snapshot.topProcesses, key = { "${it.pid}_${it.processName}" }) { proc ->
                TelemetryCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = null,
                            tint = if (proc.totalCpuPct >= 15f) accents.coral else accents.amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = proc.processName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "PID ${proc.pid} · User ${String.format(Locale.US, "%.1f%%", proc.userCpuPct)} · Kernel ${String.format(Locale.US, "%.1f%%", proc.kernelCpuPct)}",
                                style = MaterialTheme.typography.labelSmall.merge(TelemetryMonoStyle),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = String.format(Locale.US, "%.1f%%", proc.totalCpuPct),
                            style = MaterialTheme.typography.titleMedium.merge(TelemetryMonoStyle),
                            color = if (proc.totalCpuPct >= 15f) accents.coral else accents.cyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun CpuCoresCanvasBarChart(
    cores: List<CpuCoreInfo>,
    barColor: Color,
    loadColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (cores.isEmpty()) return@Canvas
        val count = cores.size
        val gap = 10.dp.toPx()
        val totalGap = gap * (count - 1).coerceAtLeast(0)
        val barWidth = ((size.width - totalGap) / count).coerceAtLeast(8f)
        val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())

        cores.forEachIndexed { idx, core ->
            val left = idx * (barWidth + gap)
            // Background track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(left, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = radius
            )
            // Frequency ratio fill
            val freqHeight = (size.height * core.freqFraction).coerceAtLeast(if (core.isOnline) 6f else 0f)
            drawRoundRect(
                color = barColor.copy(alpha = 0.32f),
                topLeft = Offset(left, size.height - freqHeight),
                size = Size(barWidth, freqHeight),
                cornerRadius = radius
            )
            // Load % inner fill
            val loadFrac = (core.loadPct / 100f).coerceIn(0f, 1f)
            val loadHeight = (size.height * loadFrac).coerceAtLeast(if (core.loadPct > 0.5f) 4f else 0f)
            drawRoundRect(
                color = loadColor,
                topLeft = Offset(left, size.height - loadHeight),
                size = Size(barWidth, loadHeight),
                cornerRadius = radius
            )
        }
    }
}

@Composable
private fun CpuCoreChipRow(
    core: CpuCoreInfo,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    val curMhz = core.currentFreqKhz / 1000L
    val maxMhz = core.maxFreqKhz / 1000L
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "CPU ${core.coreIndex}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (!core.isOnline) "Offline" else if (curMhz > 0L) "$curMhz / $maxMhz MHz" else "Online",
                    style = MaterialTheme.typography.labelSmall.merge(TelemetryMonoStyle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = String.format(Locale.US, "%.0f%%", core.loadPct),
                style = MaterialTheme.typography.labelLarge.merge(TelemetryMonoStyle),
                color = if (core.loadPct > 75f) accents.coral else accents.emerald,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
