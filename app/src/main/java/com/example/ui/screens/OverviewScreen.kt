package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.example.R
import com.example.data.local.PrivilegeBackendMode
import com.example.data.local.TelemetrySnapshotEntity
import com.example.data.local.UserPreferences
import com.example.ui.TelemetryUiState
import com.example.ui.components.BarSegment
import com.example.ui.components.LiveSeriesSparklineChart
import com.example.ui.components.MetricPillTile
import com.example.ui.components.PrivilegeStatusBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedDistributionBar
import com.example.ui.components.TelemetryCard
import com.example.ui.components.TelemetryRadialGauge
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.TelemetryMonoStyle
import com.example.ui.util.TelemetryFormatters
import kotlin.math.abs

@Composable
fun OverviewScreen(
    uiState: TelemetryUiState,
    snapshots: List<TelemetrySnapshotEntity>,
    preferences: UserPreferences,
    onSelectPrivilegeMode: (PrivilegeBackendMode) -> Unit,
    onGrantRoot: () -> Unit,
    onGrantShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onInstallShizuku: () -> Unit,
    onRetryPrivilege: () -> Unit,
    onNavigateToBattery: () -> Unit,
    onNavigateToMemory: () -> Unit,
    onNavigateToCpuThermal: () -> Unit,
    onNavigateToLogcat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    val vitals = uiState.hardwareVitals
    val orderedSnapshots = remember(snapshots) { snapshots.asReversed() }
    var chartMetricIdx by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("overview_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Unified Privilege Engine Status Banner (Direct Root + Shizuku)
        item(key = "privilege_banner") {
            PrivilegeStatusBanner(
                state = uiState.privilegeState,
                selectedMode = preferences.privilegeMode,
                onSelectMode = onSelectPrivilegeMode,
                onGrantRootClick = onGrantRoot,
                onGrantShizukuClick = onGrantShizuku,
                onOpenShizukuClick = onOpenShizuku,
                onInstallShizukuClick = onInstallShizuku,
                onRetryClick = onRetryPrivilege
            )
        }

        // 1b. Live Hardware & Developer Labs Quick Access Strip
        item(key = "labs_strip") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onNavigateToCpuThermal,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("overview_cpu_thermal_button")
                ) {
                    Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp), tint = accents.cyan)
                    Spacer(Modifier.width(6.dp))
                    Text("CPU & Thermal", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onNavigateToLogcat,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("overview_logcat_button")
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp), tint = accents.emerald)
                    Spacer(Modifier.width(6.dp))
                    Text("Logcat & Crash", maxLines = 1)
                }
            }
        }

        // 2. Dual Precision Gauges (Battery + RAM)
        item(key = "hero_gauges") {
            TelemetryCard {
                SectionHeader(
                    title = stringResource(R.string.section_hardware_vitals),
                    icon = Icons.Rounded.Bolt,
                    accentColor = accents.cyan,
                    trailing = {
                        Text(
                            text = TelemetryFormatters.formatTimestamp(vitals.timestampMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TelemetryRadialGauge(
                            progress = vitals.batteryLevelPct / 100f,
                            primaryValue = "${vitals.batteryLevelPct}%",
                            subtitle = vitals.statusLabel,
                            accentColor = when {
                                vitals.isCharging -> accents.emerald
                                vitals.batteryLevelPct <= 20 -> accents.coral
                                else -> accents.amber
                            }
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = vitals.plugSource,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TelemetryRadialGauge(
                            progress = vitals.ramUsedPct / 100f,
                            primaryValue = "${vitals.ramUsedPct.toInt()}%",
                            subtitle = "RAM USED",
                            accentColor = if (vitals.ramUsedPct >= 85f) accents.coral else accents.cyan
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${TelemetryFormatters.formatMemoryBytes(vitals.usedRamBytes)} / ${TelemetryFormatters.formatMemoryBytes(vitals.totalRamBytes)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 3. Live Power & Thermal Telemetry Grid
        item(key = "power_thermal") {
            TelemetryCard {
                SectionHeader(
                    title = stringResource(R.string.section_power_flow),
                    icon = Icons.Rounded.BatteryChargingFull,
                    accentColor = accents.amber
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricPillTile(
                        label = "Instant Current",
                        value = TelemetryFormatters.formatCurrentMa(vitals.currentNowMa),
                        sublabel = "Avg ${TelemetryFormatters.formatCurrentMa(vitals.currentAvgMa)}",
                        accentColor = if (vitals.currentNowMa >= 0f) accents.emerald else accents.amber,
                        modifier = Modifier.weight(1f)
                    )
                    MetricPillTile(
                        label = "Power Draw",
                        value = TelemetryFormatters.formatPowerWatts(vitals.powerWatts),
                        sublabel = "${vitals.voltageMv} mV",
                        accentColor = accents.cyan,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricPillTile(
                        label = "Battery Temp",
                        value = TelemetryFormatters.formatTemperature(vitals.temperatureC, preferences.useFahrenheit),
                        sublabel = "Health: ${vitals.healthLabel}",
                        accentColor = if (vitals.temperatureC >= 40f) accents.coral else accents.emerald,
                        modifier = Modifier.weight(1f)
                    )
                    MetricPillTile(
                        label = "Charge Counter",
                        value = if (vitals.chargeCounterMah > 0f) TelemetryFormatters.formatMah(vitals.chargeCounterMah.toDouble()) else "N/A",
                        sublabel = vitals.cycleCount?.let { "$it cycles · ${vitals.technology}" } ?: vitals.technology,
                        accentColor = accents.violet,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4. Kernel Deep Sleep vs Awake Uptime Card (100% real from SystemClock)
        item(key = "kernel_sleep") {
            TelemetryCard {
                SectionHeader(
                    title = stringResource(R.string.section_sleep_ratio),
                    icon = Icons.Rounded.Bedtime,
                    accentColor = accents.violet,
                    trailing = {
                        Text(
                            text = "${String.format("%.1f", vitals.deepSleepPct)}% SLEEP",
                            style = MaterialTheme.typography.labelMedium,
                            color = accents.violet,
                            fontWeight = FontWeight.Bold
                        )
                    }
                )
                Spacer(Modifier.height(12.dp))
                SegmentedDistributionBar(
                    segments = listOf(
                        BarSegment(
                            label = "Deep Sleep",
                            value = vitals.deepSleepMs.toFloat(),
                            formattedValue = TelemetryFormatters.formatDuration(vitals.deepSleepMs),
                            color = accents.violet
                        ),
                        BarSegment(
                            label = "Awake Uptime",
                            value = vitals.uptimeMs.toFloat(),
                            formattedValue = TelemetryFormatters.formatDuration(vitals.uptimeMs),
                            color = accents.amber
                        )
                    )
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Total Since Boot: ${TelemetryFormatters.formatDuration(vitals.elapsedRealtimeMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 5. Shizuku Privileged Highlights (shown once reports arrive)
        val batReport = uiState.batteryReport
        val memReport = uiState.memoryReport
        if (batReport != null || memReport != null) {
            item(key = "shizuku_highlights") {
                TelemetryCard(accentBorder = accents.emerald.copy(alpha = 0.45f)) {
                    SectionHeader(
                        title = "Privileged Deep Highlights",
                        icon = Icons.Rounded.Memory,
                        accentColor = accents.emerald
                    )
                    Spacer(Modifier.height(12.dp))
                    if (batReport != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricPillTile(
                                label = "Screen On Time",
                                value = TelemetryFormatters.formatCompactDuration(batReport.summary.screenOnTimeMs),
                                sublabel = "On Bat: ${TelemetryFormatters.formatCompactDuration(batReport.summary.timeOnBatteryMs)}",
                                accentColor = accents.amber,
                                modifier = Modifier.weight(1f)
                            )
                            MetricPillTile(
                                label = "Partial Wakelocks",
                                value = TelemetryFormatters.formatCompactDuration(batReport.summary.totalPartialWakelockMs),
                                sublabel = "${batReport.partialWakelocks.size} tags tracked",
                                accentColor = accents.coral,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (memReport != null) {
                        val topApp = memReport.apps.firstOrNull()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricPillTile(
                                label = "Top RAM Holder",
                                value = topApp?.let { TelemetryFormatters.formatMemoryKb(it.totalPssKb) } ?: "—",
                                sublabel = topApp?.appLabel ?: "Scanning",
                                accentColor = accents.cyan,
                                modifier = Modifier.weight(1f)
                            )
                            MetricPillTile(
                                label = "ZRAM Compressed",
                                value = TelemetryFormatters.formatMemoryKb(memReport.systemSummary.zramPhysicalKb),
                                sublabel = "${memReport.processes.size} live processes",
                                accentColor = accents.violet,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = onNavigateToBattery,
                            label = { Text("Inspect Wakelocks & SoT") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = false,
                            onClick = onNavigateToMemory,
                            label = { Text("Inspect RAM Profiler") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 6. Live Accumulated Room Telemetry History Sparkline
        item(key = "live_history") {
            TelemetryCard {
                SectionHeader(
                    title = stringResource(R.string.section_live_history),
                    icon = Icons.Rounded.ShowChart,
                    accentColor = accents.cyan,
                    trailing = {
                        Text(
                            text = "${orderedSnapshots.size} pts",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val metrics = listOf("Power", "RAM %", "Current", "Temp")
                    metrics.forEachIndexed { idx, label ->
                        FilterChip(
                            selected = chartMetricIdx == idx,
                            onClick = { chartMetricIdx = idx },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("overview_chart_tab_$idx")
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                when (chartMetricIdx) {
                    0 -> LiveSeriesSparklineChart(
                        values = orderedSnapshots.map { abs(it.powerWatts) },
                        accentColor = accents.amber,
                        unitLabel = "W",
                        minFloor = 0f
                    )
                    1 -> LiveSeriesSparklineChart(
                        values = orderedSnapshots.map { it.ramUsedPct },
                        accentColor = accents.cyan,
                        unitLabel = "%",
                        minFloor = 0f,
                        maxCeil = 100f
                    )
                    2 -> LiveSeriesSparklineChart(
                        values = orderedSnapshots.map { it.currentMa },
                        accentColor = accents.emerald,
                        unitLabel = "mA"
                    )
                    else -> LiveSeriesSparklineChart(
                        values = orderedSnapshots.map {
                            if (preferences.useFahrenheit) it.temperatureC * 9f / 5f + 32f else it.temperatureC
                        },
                        accentColor = accents.coral,
                        unitLabel = if (preferences.useFahrenheit) "°F" else "°C"
                    )
                }
            }
        }

        // 7. Device & Kernel Footprint
        item(key = "device_info") {
            TelemetryCard {
                SectionHeader(
                    title = "Hardware & Kernel Environment",
                    icon = Icons.Rounded.PhoneAndroid,
                    accentColor = accents.cyan
                )
                Spacer(Modifier.height(10.dp))
                InfoKeyValueRow("Device", vitals.deviceModel)
                InfoKeyValueRow("OS", vitals.androidVersion)
                InfoKeyValueRow("Kernel", vitals.kernelVersion)
                if (vitals.procMemInfo.memTotalKb > 0L) {
                    InfoKeyValueRow(
                        "Kernel Buffers / Cached",
                        "${TelemetryFormatters.formatMemoryKb(vitals.procMemInfo.buffersKb)} / ${TelemetryFormatters.formatMemoryKb(vitals.procMemInfo.cachedKb)}"
                    )
                    InfoKeyValueRow(
                        "Swap Used / Total",
                        "${TelemetryFormatters.formatMemoryKb(vitals.procMemInfo.swapUsedKb)} / ${TelemetryFormatters.formatMemoryKb(vitals.procMemInfo.swapTotalKb)}"
                    )
                }
            }
        }
    }
}

@Composable
internal fun InfoKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.merge(TelemetryMonoStyle),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
