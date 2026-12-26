package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.UserPreferences
import com.example.domain.model.AlarmWakeupEntry
import com.example.domain.model.AppBatteryStats
import com.example.domain.model.WakelockEntry
import com.example.ui.BatteryAppSort
import com.example.ui.BatterySubTab
import com.example.ui.TelemetryUiState
import com.example.ui.components.BarSegment
import com.example.ui.components.BatteryHistoryCurveChart
import com.example.ui.components.MetricPillTile
import com.example.ui.components.MonogramBadge
import com.example.ui.components.PrivilegeLockedHeroCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedDistributionBar
import com.example.ui.components.TelemetryCard
import com.example.ui.components.TelemetrySearchBar
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.TelemetryMonoStyle
import com.example.ui.util.TelemetryFormatters

@Composable
fun BatteryScreen(
    uiState: TelemetryUiState,
    preferences: UserPreferences,
    onRefresh: () -> Unit,
    onGrantRoot: () -> Unit,
    onGrantShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onInstallShizuku: () -> Unit,
    onRetryPrivilege: () -> Unit,
    onAppClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    var selectedSubTab by rememberSaveable { mutableStateOf(BatterySubTab.APPS) }
    var selectedSort by rememberSaveable { mutableStateOf(BatteryAppSort.POWER) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val report = uiState.batteryReport

    if (!uiState.privilegeState.isReady && report == null) {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .testTag("battery_screen_locked"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                val vitals = uiState.hardwareVitals
                TelemetryCard {
                    SectionHeader(
                        title = "Live Battery Sensor",
                        icon = Icons.Rounded.BatteryStd,
                        accentColor = accents.emerald
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricPillTile(
                            label = "Charge",
                            value = "${vitals.batteryLevelPct}%",
                            sublabel = vitals.statusLabel,
                            accentColor = accents.emerald,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillTile(
                            label = "Current",
                            value = TelemetryFormatters.formatCurrentMa(vitals.currentNowMa),
                            sublabel = "${vitals.voltageMv} mV",
                            accentColor = accents.amber,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillTile(
                            label = "Kernel Sleep",
                            value = "${String.format("%.1f", vitals.deepSleepPct)}%",
                            sublabel = TelemetryFormatters.formatCompactDuration(vitals.deepSleepMs),
                            accentColor = accents.violet,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            item {
                PrivilegeLockedHeroCard(
                    title = "Deep Battery & Wakelock Engine",
                    description = stringResource(R.string.msg_shizuku_required_battery),
                    unlockedCapabilities = listOf(
                        "Per-app mAh drain, foreground screen time & CPU user/system breakdown",
                        "Full Partial Wakelock & Linux Kernel Wakelock tag timers and acquire counts",
                        "Interactive Battery Discharge, Screen-On, Wakelock & Doze timeline curve",
                        "Deep Sleep vs Awake (Screen Off) ratio, Light/Deep Doze & Wakeup Alarms"
                    ),
                    privilegeState = uiState.privilegeState,
                    onGrantRootClick = onGrantRoot,
                    onGrantShizukuClick = onGrantShizuku,
                    onOpenShizukuClick = onOpenShizuku,
                    onInstallShizukuClick = onInstallShizuku,
                    onRetryClick = onRetryPrivilege
                )
            }
        }
        return
    }

    val filteredApps = remember(report, searchQuery, selectedSort, preferences.showSystemProcesses) {
        val base = report?.apps.orEmpty()
            .filter { app ->
                if (!preferences.showSystemProcesses && app.uid < 10_000) return@filter false
                if (searchQuery.isBlank()) true
                else app.appLabel.contains(searchQuery, ignoreCase = true) ||
                    app.packageName.contains(searchQuery, ignoreCase = true)
            }
        when (selectedSort) {
            BatteryAppSort.POWER -> base.sortedByDescending { it.estimatedPowerMah }
            BatteryAppSort.WAKELOCK -> base.sortedByDescending { it.partialWakelockMs }
            BatteryAppSort.CPU -> base.sortedByDescending { it.totalCpuMs }
            BatteryAppSort.FOREGROUND -> base.sortedByDescending { it.foregroundTimeMs }
        }
    }

    val filteredPartialWl = remember(report, searchQuery) {
        report?.partialWakelocks.orEmpty().filter {
            searchQuery.isBlank() ||
                it.name.contains(searchQuery, ignoreCase = true) ||
                it.appLabel.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }

    val filteredKernelWl = remember(report, searchQuery) {
        report?.kernelWakelocks.orEmpty().filter {
            searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true)
        }
    }

    val filteredAlarms = remember(report, searchQuery) {
        report?.wakeupAlarms.orEmpty().filter {
            searchQuery.isBlank() ||
                it.appLabel.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true) ||
                it.topTag.contains(searchQuery, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("battery_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (uiState.isRefreshingBattery && report == null) {
            item {
                TelemetryCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "Streaming dumpsys batterystats…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            return@LazyColumn
        }

        if (uiState.batteryError != null) {
            item {
                TelemetryCard(accentBorder = accents.coral) {
                    SectionHeader(
                        title = "Battery Telemetry Error",
                        icon = Icons.Rounded.BatteryAlert,
                        accentColor = accents.coral,
                        trailing = {
                            IconButton(onClick = onRefresh) {
                                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_refresh))
                            }
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = uiState.batteryError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (report != null) {
            val sum = report.summary

            // 1. Battery Discharge & Wake State Timeline Graph
            item(key = "battery_curve") {
                TelemetryCard {
                    SectionHeader(
                        title = stringResource(R.string.section_battery_history),
                        icon = Icons.Rounded.Timeline,
                        accentColor = accents.emerald,
                        trailing = {
                            if (uiState.isRefreshingBattery) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                IconButton(
                                    onClick = onRefresh,
                                    modifier = Modifier.testTag("refresh_battery_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.action_refresh),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    BatteryHistoryCurveChart(
                        points = report.history,
                        useFahrenheit = preferences.useFahrenheit
                    )
                }
            }

            // 2. Screen Time, Deep Sleep & Doze Breakdown
            item(key = "power_states") {
                TelemetryCard {
                    SectionHeader(
                        title = stringResource(R.string.section_power_states),
                        icon = Icons.Rounded.Bedtime,
                        accentColor = accents.violet,
                        trailing = {
                            Text(
                                text = "Sleep ${String.format("%.1f", sum.deepSleepRatioPct)}%",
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
                                label = "Screen On (SoT)",
                                value = sum.screenOnTimeMs.toFloat(),
                                formattedValue = TelemetryFormatters.formatCompactDuration(sum.screenOnTimeMs),
                                color = accents.amber
                            ),
                            BarSegment(
                                label = "Deep Sleep",
                                value = sum.deepSleepTimeMs.toFloat(),
                                formattedValue = TelemetryFormatters.formatCompactDuration(sum.deepSleepTimeMs),
                                color = accents.violet
                            ),
                            BarSegment(
                                label = "Awake (Screen Off)",
                                value = sum.awakeScreenOffTimeMs.toFloat(),
                                formattedValue = TelemetryFormatters.formatCompactDuration(sum.awakeScreenOffTimeMs),
                                color = accents.coral
                            ),
                            BarSegment(
                                label = "Deep Doze",
                                value = sum.deepDozeTimeMs.toFloat(),
                                formattedValue = TelemetryFormatters.formatCompactDuration(sum.deepDozeTimeMs),
                                color = accents.cyan
                            )
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricPillTile(
                            label = "Screen-On Drain",
                            value = if (sum.screenOnDrainPerHour > 0f) String.format("%.1f%%/hr", sum.screenOnDrainPerHour) else "${sum.screenOnDischargePct.toInt()}%",
                            sublabel = "Total ${sum.screenOnDischargePct.toInt()}% used",
                            accentColor = accents.amber,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillTile(
                            label = "Screen-Off Drain",
                            value = if (sum.screenOffDrainPerHour > 0f) String.format("%.2f%%/hr", sum.screenOffDrainPerHour) else "${sum.screenOffDischargePct.toInt()}%",
                            sublabel = "Light Doze: ${TelemetryFormatters.formatCompactDuration(sum.lightDozeTimeMs)}",
                            accentColor = accents.emerald,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricPillTile(
                            label = "Time on Battery",
                            value = TelemetryFormatters.formatCompactDuration(sum.timeOnBatteryMs),
                            sublabel = if (sum.estimatedCapacityMah > 0) "Cap ${sum.estimatedCapacityMah.toInt()} mAh" else "Since unplug",
                            accentColor = accents.cyan,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillTile(
                            label = "Total Wakelocks",
                            value = TelemetryFormatters.formatCompactDuration(sum.totalPartialWakelockMs),
                            sublabel = "Kernel: ${TelemetryFormatters.formatCompactDuration(sum.totalKernelWakelockMs)}",
                            accentColor = accents.coral,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 3. Radios & Subsystems Strip
            item(key = "subsystems") {
                TelemetryCard {
                    SectionHeader(
                        title = "Radios & Subsystems",
                        icon = Icons.Rounded.SignalCellularAlt,
                        accentColor = accents.cyan
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricPillTile(
                            label = "Wi-Fi On",
                            value = TelemetryFormatters.formatCompactDuration(sum.wifiOnTimeMs),
                            accentColor = accents.cyan,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillTile(
                            label = "Mobile Radio",
                            value = TelemetryFormatters.formatCompactDuration(sum.mobileRadioActiveMs),
                            accentColor = accents.amber,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillTile(
                            label = "GPS Active",
                            value = TelemetryFormatters.formatCompactDuration(sum.gpsOnTimeMs),
                            accentColor = accents.emerald,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 4. Segmented Tab Bar (Apps / Partial WL / Kernel WL / Alarms)
            item(key = "subtab_bar") {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("battery_subtab_selector")
                ) {
                    BatterySubTab.entries.forEachIndexed { index, tab ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index, BatterySubTab.entries.size),
                            selected = selectedSubTab == tab,
                            onClick = { selectedSubTab = tab },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }

            // 5. Search & Sort Controls
            item(key = "search_and_sort") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TelemetrySearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = when (selectedSubTab) {
                            BatterySubTab.APPS -> "Filter apps or packages…"
                            BatterySubTab.PARTIAL_WAKELOCKS -> "Filter partial wakelock tags…"
                            BatterySubTab.KERNEL_WAKELOCKS -> "Filter kernel wakelocks…"
                            BatterySubTab.ALARMS -> "Filter wakeup alarms…"
                        }
                    )
                    if (selectedSubTab == BatterySubTab.APPS) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(BatteryAppSort.entries) { sort ->
                                FilterChip(
                                    selected = selectedSort == sort,
                                    onClick = { selectedSort = sort },
                                    label = { Text(sort.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            }

            // 6. Active Sub-Tab List Content
            when (selectedSubTab) {
                BatterySubTab.APPS -> {
                    if (filteredApps.isEmpty()) {
                        item {
                            EmptyListNotice(stringResource(R.string.msg_no_matching_apps))
                        }
                    } else {
                        val maxPower = filteredApps.maxOfOrNull { it.estimatedPowerMah }?.coerceAtLeast(0.01) ?: 1.0
                        items(filteredApps, key = { "bat_app_${it.uid}" }) { app ->
                            AppBatteryRowCard(
                                app = app,
                                maxPowerMah = maxPower,
                                onClick = { onAppClick(app.uid) }
                            )
                        }
                    }
                }

                BatterySubTab.PARTIAL_WAKELOCKS -> {
                    if (filteredPartialWl.isEmpty()) {
                        item { EmptyListNotice(stringResource(R.string.msg_no_wakelocks)) }
                    } else {
                        val maxMs = filteredPartialWl.maxOfOrNull { it.totalTimeMs }?.coerceAtLeast(1L) ?: 1L
                        items(
                            items = filteredPartialWl.take(120),
                            key = { "pwl_${it.uid}_${it.name}_${it.count}" }
                        ) { wl ->
                            WakelockRowCard(
                                entry = wl,
                                maxDurationMs = maxMs,
                                accentColor = accents.coral
                            )
                        }
                    }
                }

                BatterySubTab.KERNEL_WAKELOCKS -> {
                    if (filteredKernelWl.isEmpty()) {
                        item { EmptyListNotice(stringResource(R.string.msg_no_wakelocks)) }
                    } else {
                        val maxMs = filteredKernelWl.maxOfOrNull { it.totalTimeMs }?.coerceAtLeast(1L) ?: 1L
                        items(
                            items = filteredKernelWl.take(120),
                            key = { "kwl_${it.name}_${it.count}" }
                        ) { wl ->
                            WakelockRowCard(
                                entry = wl,
                                maxDurationMs = maxMs,
                                accentColor = accents.violet
                            )
                        }
                    }
                }

                BatterySubTab.ALARMS -> {
                    if (filteredAlarms.isEmpty()) {
                        item { EmptyListNotice(stringResource(R.string.msg_no_alarms)) }
                    } else {
                        val maxWakeups = filteredAlarms.maxOfOrNull { it.wakeups }?.coerceAtLeast(1) ?: 1
                        items(
                            items = filteredAlarms.take(120),
                            key = { "alarm_${it.uid}_${it.packageName}" }
                        ) { alarm ->
                            AlarmWakeupRowCard(
                                entry = alarm,
                                maxWakeups = maxWakeups
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppBatteryRowCard(
    app: AppBatteryStats,
    maxPowerMah: Double,
    onClick: () -> Unit
) {
    val accents = LocalTelemetryAccents.current
    val progress = (app.estimatedPowerMah / maxPowerMah).toFloat().coerceIn(0f, 1f)
    val accent = when {
        app.partialWakelockMs > 15 * 60_000L -> accents.coral
        app.powerSharePct >= 15f -> accents.amber
        else -> accents.emerald
    }

    TelemetryCard(
        onClick = onClick,
        modifier = Modifier.testTag("battery_app_card_${app.uid}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MonogramBadge(label = app.appLabel, accentColor = accent)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${app.packageName} · UID ${app.uid}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = TelemetryFormatters.formatMah(app.estimatedPowerMah),
                    style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = String.format("%.1f%%", app.powerSharePct),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = accent,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "WL ${TelemetryFormatters.formatCompactDuration(app.partialWakelockMs)} (${app.partialWakelockCount}x)",
                style = MaterialTheme.typography.labelSmall,
                color = if (app.partialWakelockMs > 60_000L) accents.coral else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "CPU ${TelemetryFormatters.formatCompactDuration(app.totalCpuMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "FG ${TelemetryFormatters.formatCompactDuration(app.foregroundTimeMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WakelockRowCard(
    entry: WakelockEntry,
    maxDurationMs: Long,
    accentColor: Color
) {
    val progress = (entry.totalTimeMs.toFloat() / maxDurationMs.toFloat()).coerceIn(0f, 1f)
    TelemetryCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.LockClock,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${entry.appLabel} · ${entry.count} acquires" +
                        if (entry.maxDurationMs > 0L) " · max ${TelemetryFormatters.formatCompactDuration(entry.maxDurationMs)}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = TelemetryFormatters.formatCompactDuration(entry.totalTimeMs),
                style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = accentColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    }
}

@Composable
private fun AlarmWakeupRowCard(
    entry: AlarmWakeupEntry,
    maxWakeups: Int
) {
    val accents = LocalTelemetryAccents.current
    val progress = (entry.wakeups.toFloat() / maxWakeups.toFloat()).coerceIn(0f, 1f)
    TelemetryCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(accents.amber.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Alarm,
                    contentDescription = null,
                    tint = accents.amber,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.appLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.topTag.ifBlank { entry.packageName },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${entry.wakeups} wakeups",
                    style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                    color = accents.amber,
                    fontWeight = FontWeight.Bold
                )
                if (entry.runtimeMs > 0L) {
                    Text(
                        text = TelemetryFormatters.formatCompactDuration(entry.runtimeMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = accents.amber,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    }
}

@Composable
internal fun EmptyListNotice(message: String) {
    TelemetryCard {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp)
        )
    }
}
