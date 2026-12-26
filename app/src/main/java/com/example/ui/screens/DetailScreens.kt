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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AppBatteryStats
import com.example.ui.TelemetryUiState
import com.example.ui.components.BarSegment
import com.example.ui.components.MetricPillTile
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedDistributionBar
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.TelemetryMonoStyle
import com.example.ui.util.TelemetryFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBatteryDetailScreen(
    uid: Int,
    uiState: TelemetryUiState,
    onBack: () -> Unit,
    onOpenAppSettings: (String) -> Unit,
    onOpenPowerControls: (String) -> Unit,
    onForceStop: (String) -> Unit
) {
    val accents = LocalTelemetryAccents.current
    val app: AppBatteryStats? = uiState.batteryReport?.apps?.firstOrNull { it.uid == uid }
    var showStopConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = app?.appLabel ?: "UID $uid",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (app != null) {
                            Text(
                                text = "${app.packageName} · UID ${app.uid}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_navigate_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        if (app == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("App battery record no longer available. Refresh battery telemetry.", style = MaterialTheme.typography.bodyMedium)
            }
            return@Scaffold
        }

        if (showStopConfirm) {
            AlertDialog(
                onDismissRequest = { showStopConfirm = false },
                title = { Text("Force Stop ${app.appLabel}?") },
                text = { Text("This executes `am force-stop ${app.packageName}` via the active privileged engine, terminating all background services and wakelocks for this app.") },
                confirmButton = {
                    Button(
                        onClick = {
                            showStopConfirm = false
                            onForceStop(app.packageName)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accents.coral)
                    ) {
                        Text("Force Stop")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showStopConfirm = false }) { Text("Cancel") }
                }
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("app_battery_detail_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Summary metrics
            item {
                TelemetryCard {
                    SectionHeader(
                        title = "Power & Execution Profile",
                        icon = Icons.Rounded.BatteryChargingFull,
                        accentColor = accents.amber
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricPillTile(
                            label = "Estimated Drain",
                            value = TelemetryFormatters.formatMah(app.estimatedPowerMah),
                            sublabel = String.format("%.1f%% of app total", app.powerSharePct),
                            accentColor = accents.amber,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillTile(
                            label = "Partial Wakelocks",
                            value = TelemetryFormatters.formatCompactDuration(app.partialWakelockMs),
                            sublabel = "${app.partialWakelockCount} acquires",
                            accentColor = accents.coral,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricPillTile(
                            label = "Foreground Screen",
                            value = TelemetryFormatters.formatCompactDuration(app.foregroundTimeMs),
                            sublabel = "FGS ${TelemetryFormatters.formatCompactDuration(app.foregroundServiceTimeMs)}",
                            accentColor = accents.emerald,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillTile(
                            label = "CPU Total",
                            value = TelemetryFormatters.formatCompactDuration(app.totalCpuMs),
                            sublabel = "U:${TelemetryFormatters.formatCompactDuration(app.cpuUserMs)} S:${TelemetryFormatters.formatCompactDuration(app.cpuSystemMs)}",
                            accentColor = accents.cyan,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Network, Sensors & Hardware
            item {
                TelemetryCard {
                    SectionHeader(
                        title = "Network, Sensors & Wakeups",
                        icon = Icons.Rounded.DataUsage,
                        accentColor = accents.cyan
                    )
                    Spacer(Modifier.height(10.dp))
                    InfoKeyValueRow("Wakeup Alarms", "${app.wakeupAlarms} wakeups")
                    InfoKeyValueRow("Full / Screen Wakelocks", TelemetryFormatters.formatCompactDuration(app.fullWakelockMs))
                    InfoKeyValueRow(
                        "Wi-Fi RX / TX",
                        "${TelemetryFormatters.formatNetworkBytes(app.wifiRxBytes)} / ${TelemetryFormatters.formatNetworkBytes(app.wifiTxBytes)}"
                    )
                    InfoKeyValueRow(
                        "Mobile RX / TX",
                        "${TelemetryFormatters.formatNetworkBytes(app.mobileRxBytes)} / ${TelemetryFormatters.formatNetworkBytes(app.mobileTxBytes)}"
                    )
                    InfoKeyValueRow("GPS Active", TelemetryFormatters.formatCompactDuration(app.gpsTimeMs))
                    InfoKeyValueRow("Sensors Active", TelemetryFormatters.formatCompactDuration(app.sensorTimeMs))
                    InfoKeyValueRow("Audio / Video / Camera", "${TelemetryFormatters.formatCompactDuration(app.audioTimeMs)} / ${TelemetryFormatters.formatCompactDuration(app.videoTimeMs)} / ${TelemetryFormatters.formatCompactDuration(app.cameraTimeMs)}")
                }
            }

            // Actions
            if (app.uid >= 10_000 && !app.packageName.startsWith("uid.")) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (uiState.privilegeState.isReady) {
                            Button(
                                onClick = { onOpenPowerControls(app.packageName) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("battery_detail_power_controls_button")
                            ) {
                                Icon(Icons.Rounded.BatterySaver, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Restrict Background & Wakelock Controls")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenAppSettings(app.packageName) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_open_settings))
                            }
                            if (uiState.privilegeState.isReady) {
                                Button(
                                    onClick = { showStopConfirm = true },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = accents.coral)
                                ) {
                                    Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_force_stop))
                                }
                            }
                        }
                    }
                }
            }

            // Per-tag Partial Wakelocks
            item {
                SectionHeader(
                    title = "Partial Wakelock Tags (${app.wakelocks.size})",
                    icon = Icons.Rounded.LockClock,
                    accentColor = accents.coral,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (app.wakelocks.isEmpty()) {
                item { EmptyListNotice("No partial wakelocks recorded for this app.") }
            } else {
                items(app.wakelocks, key = { "app_wl_${it.name}_${it.count}" }) { wl ->
                    TelemetryCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = wl.name,
                                    style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${wl.count} acquires" +
                                        if (wl.maxDurationMs > 0L) " · max hold ${TelemetryFormatters.formatCompactDuration(wl.maxDurationMs)}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = TelemetryFormatters.formatCompactDuration(wl.totalTimeMs),
                                style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                                color = accents.coral,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppMemoryDetailScreen(
    packageName: String,
    uiState: TelemetryUiState,
    onLoadDetail: (String) -> Unit,
    onBack: () -> Unit,
    onOpenAppSettings: (String) -> Unit,
    onForceStop: (String) -> Unit
) {
    val accents = LocalTelemetryAccents.current
    val summaryApp = uiState.memoryReport?.apps?.firstOrNull { it.packageName == packageName }
    val detail = uiState.selectedAppDeepMemory?.takeIf { it.packageName == packageName }
    var showStopConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(packageName) {
        onLoadDetail(packageName)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = detail?.appLabel ?: summaryApp?.appLabel ?: packageName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("memory_detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_navigate_back)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onLoadDetail(packageName) }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_refresh)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        if (showStopConfirm) {
            AlertDialog(
                onDismissRequest = { showStopConfirm = false },
                title = { Text("Force Stop ${summaryApp?.appLabel ?: packageName}?") },
                text = { Text("This runs `am force-stop $packageName` via the active privileged engine and releases its active RAM processes.") },
                confirmButton = {
                    Button(
                        onClick = {
                            showStopConfirm = false
                            onForceStop(packageName)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accents.coral)
                    ) {
                        Text("Force Stop")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showStopConfirm = false }) { Text("Cancel") }
                }
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("app_memory_detail_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uiState.isLoadingDeepMemory && detail == null) {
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
                            Text("Running `dumpsys meminfo $packageName`…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            if (uiState.deepMemoryError != null && detail == null) {
                item {
                    TelemetryCard(accentBorder = accents.coral) {
                        Text(
                            text = uiState.deepMemoryError,
                            style = MaterialTheme.typography.bodySmall,
                            color = accents.coral
                        )
                    }
                }
            }

            if (detail != null) {
                // 1. Totals + Stacked Category Bar
                item {
                    TelemetryCard {
                        SectionHeader(
                            title = "Deep Heap & Memory Footprint",
                            icon = Icons.Rounded.Memory,
                            accentColor = accents.cyan,
                            trailing = {
                                if (detail.pids.isNotEmpty()) {
                                    Text(
                                        text = "PID ${detail.pids.joinToString(",")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricPillTile(
                                label = "Total PSS",
                                value = TelemetryFormatters.formatMemoryKb(detail.totalPssKb),
                                sublabel = "Priv Dirty ${TelemetryFormatters.formatMemoryKb(detail.privateDirtyKb)}",
                                accentColor = accents.cyan,
                                modifier = Modifier.weight(1f)
                            )
                            MetricPillTile(
                                label = "Total RSS",
                                value = TelemetryFormatters.formatMemoryKb(detail.rssKb),
                                sublabel = "Swap ${TelemetryFormatters.formatMemoryKb(detail.swapDirtyKb)}",
                                accentColor = accents.violet,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (detail.categories.isNotEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            val palette = listOf(accents.cyan, accents.emerald, accents.amber, accents.violet, accents.coral)
                            val topCats = detail.categories.take(4)
                            val otherKb = detail.categories.drop(4).sumOf { it.pssTotalKb }
                            val segments = topCats.mapIndexed { idx, row ->
                                BarSegment(
                                    label = row.name,
                                    value = row.pssTotalKb.toFloat(),
                                    formattedValue = TelemetryFormatters.formatMemoryKb(row.pssTotalKb),
                                    color = palette[idx % palette.size]
                                )
                            } + if (otherKb > 0L) {
                                listOf(
                                    BarSegment(
                                        label = "Other",
                                        value = otherKb.toFloat(),
                                        formattedValue = TelemetryFormatters.formatMemoryKb(otherKb),
                                        color = palette[4]
                                    )
                                )
                            } else emptyList()
                            SegmentedDistributionBar(segments = segments)
                        }
                    }
                }

                // 2. 24-Hour ProcStats Baseline
                detail.procStats24h?.let { ps ->
                    item {
                        TelemetryCard {
                            SectionHeader(
                                title = "24-Hour Memory Baseline (${ps.samples} samples)",
                                icon = Icons.Rounded.Layers,
                                accentColor = accents.emerald
                            )
                            Spacer(Modifier.height(10.dp))
                            InfoKeyValueRow(
                                "PSS (Min / Avg / Max)",
                                "${TelemetryFormatters.formatMemoryKb(ps.minPssKb)} / ${TelemetryFormatters.formatMemoryKb(ps.avgPssKb)} / ${TelemetryFormatters.formatMemoryKb(ps.maxPssKb)}"
                            )
                            InfoKeyValueRow(
                                "USS (Min / Avg / Max)",
                                "${TelemetryFormatters.formatMemoryKb(ps.minUssKb)} / ${TelemetryFormatters.formatMemoryKb(ps.avgUssKb)} / ${TelemetryFormatters.formatMemoryKb(ps.maxUssKb)}"
                            )
                        }
                    }
                }

                // 3. Android Objects & Binders
                item {
                    TelemetryCard {
                        SectionHeader(
                            title = "Runtime Objects, Views & Binders",
                            icon = Icons.Rounded.Layers,
                            accentColor = accents.amber
                        )
                        Spacer(Modifier.height(10.dp))
                        InfoKeyValueRow("Views / ViewRootImpl", "${detail.views} / ${detail.viewRootImpl}")
                        InfoKeyValueRow("Activities / AppContexts", "${detail.activities} / ${detail.appContexts}")
                        InfoKeyValueRow("Local / Proxy Binders", "${detail.localBinders} / ${detail.proxyBinders}")
                        InfoKeyValueRow("Assets", "${detail.assets}")
                        InfoKeyValueRow("SQLite Memory Used", TelemetryFormatters.formatMemoryKb(detail.sqlMemoryUsedKb))
                    }
                }

                // 4. Actions
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onOpenAppSettings(packageName) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_open_settings))
                        }
                        if (uiState.privilegeState.isReady) {
                            Button(
                                onClick = { showStopConfirm = true },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = accents.coral)
                            ) {
                                Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_force_stop))
                            }
                        }
                    }
                }

                // 5. Full Category Breakdown Table
                item {
                    SectionHeader(
                        title = "Memory Category Table (${detail.categories.size})",
                        icon = Icons.Rounded.Memory,
                        accentColor = accents.cyan,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(detail.categories, key = { "cat_${it.name}" }) { cat ->
                    TelemetryCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = cat.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = TelemetryFormatters.formatMemoryKb(cat.pssTotalKb),
                                style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                                color = accents.cyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Dirty ${TelemetryFormatters.formatMemoryKb(cat.privateDirtyKb)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Clean ${TelemetryFormatters.formatMemoryKb(cat.privateCleanKb)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Swap ${TelemetryFormatters.formatMemoryKb(cat.swapDirtyKb)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Running Processes for this package
            if (summaryApp != null && summaryApp.processes.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Live Processes (${summaryApp.processes.size})",
                        icon = Icons.Rounded.Memory,
                        accentColor = accents.violet,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(summaryApp.processes, key = { "proc_${it.pid}" }) { proc ->
                    TelemetryCard {
                        InfoKeyValueRow("${proc.processName} (PID ${proc.pid})", TelemetryFormatters.formatMemoryKb(proc.totalPssKb))
                        InfoKeyValueRow("OOM Bucket / RSS", "${proc.oomCategory.label} · ${TelemetryFormatters.formatMemoryKb(proc.rssKb)}")
                    }
                }
            }
        }
    }
}
