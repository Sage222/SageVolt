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
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ThemeMode
import com.example.data.local.UserPreferences
import com.example.ui.TelemetryUiState
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShizukuStatusBanner
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.TelemetryMonoStyle
import com.example.ui.util.TelemetryFormatters

@Composable
fun ToolsScreen(
    uiState: TelemetryUiState,
    preferences: UserPreferences,
    onGrantShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onInstallShizuku: () -> Unit,
    onRetryShizuku: () -> Unit,
    onResetBatteryStats: () -> Unit,
    onExportReport: () -> Unit,
    onClearHistory: () -> Unit,
    onSetPollInterval: (Int) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetShowSystem: (Boolean) -> Unit,
    onSetUseFahrenheit: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    var showResetConfirm by remember { mutableStateOf(false) }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset Battery Stats Baseline?") },
            text = { Text("Executes `dumpsys batterystats --reset` via Shizuku. Useful when starting a clean drain & wakelock measurement test.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetBatteryStats()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accents.amber)
                ) {
                    Text("Reset Stats")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tools_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Shizuku Engine Control
        item(key = "tools_shizuku") {
            ShizukuStatusBanner(
                state = uiState.shizukuState,
                onGrantClick = onGrantShizuku,
                onOpenShizukuClick = onOpenShizuku,
                onInstallShizukuClick = onInstallShizuku,
                onRetryClick = onRetryShizuku
            )
        }

        // 2. Live Active Wakelocks right now (from dumpsys power)
        item(key = "active_wakelocks") {
            val active = uiState.batteryReport?.activeWakelocks.orEmpty()
            TelemetryCard {
                SectionHeader(
                    title = "${stringResource(R.string.section_active_wakelocks)} (${active.size})",
                    icon = Icons.Rounded.LockClock,
                    accentColor = accents.coral
                )
                Spacer(Modifier.height(10.dp))
                if (!uiState.shizukuState.isReady) {
                    Text(
                        text = "Authorize Shizuku to inspect live wake locks currently held in PowerManagerService.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (active.isEmpty()) {
                    Text(
                        text = "No active wake locks currently held by apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = accents.emerald
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        active.take(12).forEach { wl ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = wl.tag,
                                        style = MaterialTheme.typography.labelMedium.merge(TelemetryMonoStyle),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${wl.type} · ${wl.packageName} (PID ${wl.pid})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = TelemetryFormatters.formatCompactDuration(wl.durationMs),
                                    style = MaterialTheme.typography.labelMedium.merge(TelemetryMonoStyle),
                                    color = accents.coral,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Diagnostic Actions & Export
        item(key = "tools_actions") {
            TelemetryCard {
                SectionHeader(
                    title = stringResource(R.string.section_diagnostics),
                    icon = Icons.Rounded.Build,
                    accentColor = accents.cyan
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onExportReport,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_report_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_export_report))
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showResetConfirm = true },
                        enabled = uiState.shizukuState.isReady,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reset_batterystats_button")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset Stats")
                    }
                    OutlinedButton(
                        onClick = onClearHistory,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("clear_history_button")
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Logs")
                    }
                }
            }
        }

        // 4. Preferences (Polling, Theme, Units, System Filter)
        item(key = "tools_prefs") {
            TelemetryCard {
                SectionHeader(
                    title = "Telemetry Preferences",
                    icon = Icons.Rounded.Tune,
                    accentColor = accents.emerald
                )
                Spacer(Modifier.height(12.dp))

                Text(
                    text = "LIVE HARDWARE POLLING INTERVAL",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(3 to "3s", 5 to "5s", 15 to "15s", 30 to "30s", 0 to "Manual").forEach { (sec, label) ->
                        FilterChip(
                            selected = preferences.pollIntervalSeconds == sec,
                            onClick = { onSetPollInterval(sec) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "APPEARANCE THEME",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show System & Kernel Processes", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Include UID < 10000 and Native/System OOM buckets",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.showSystemProcesses,
                        onCheckedChange = onSetShowSystem
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Display Temperature in Fahrenheit", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Switch battery thermal telemetry between °C and °F",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.useFahrenheit,
                        onCheckedChange = onSetUseFahrenheit
                    )
                }
            }
        }

        // 5. Shizuku Wireless Debugging Setup Guide
        item(key = "shizuku_guide") {
            TelemetryCard {
                SectionHeader(
                    title = "Shizuku Activation Guide (No Root Needed)",
                    icon = Icons.Rounded.Info,
                    accentColor = accents.violet
                )
                Spacer(Modifier.height(10.dp))
                val steps = listOf(
                    "1. Install Shizuku from Google Play or GitHub.",
                    "2. Enable Developer Options → Wireless Debugging on your phone.",
                    "3. Open Shizuku, pair with Wireless Debugging, and tap Start.",
                    "4. Return to SageDevTools and tap Grant Shizuku Access to begin live privileged telemetry."
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    steps.forEach { step ->
                        Text(
                            text = step,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
