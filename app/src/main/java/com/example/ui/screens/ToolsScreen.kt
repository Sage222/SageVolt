package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PrivilegeBackendMode
import com.example.data.local.ThemeMode
import com.example.data.local.UserPreferences
import com.example.ui.TelemetryUiState
import com.example.ui.components.PrivilegeStatusBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryCard
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.TelemetryMonoStyle
import com.example.ui.util.TelemetryFormatters

@Composable
fun ToolsScreen(
    uiState: TelemetryUiState,
    preferences: UserPreferences,
    onSelectPrivilegeMode: (PrivilegeBackendMode) -> Unit,
    onGrantRoot: () -> Unit,
    onGrantShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onInstallShizuku: () -> Unit,
    onRetryPrivilege: () -> Unit,
    onOpenCpuThermal: () -> Unit,
    onOpenLogcat: () -> Unit,
    onSetForceDoze: (Boolean) -> Unit,
    onSetAnimationScale: (Float) -> Unit,
    onDropKernelCaches: () -> Unit,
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
    var showDropCachesConfirm by remember { mutableStateOf(false) }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset Battery Stats Baseline?") },
            text = { Text("Executes `dumpsys batterystats --reset` via the active privileged engine. Useful when starting a clean drain & wakelock measurement test.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetBatteryStats()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accents.amber, contentColor = Color.Black)
                ) {
                    Text("Reset Stats")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showDropCachesConfirm) {
        AlertDialog(
            onDismissRequest = { showDropCachesConfirm = false },
            title = { Text("Drop Kernel Page Caches (Root)?") },
            text = { Text("Executes `sync && echo 3 > /proc/sys/vm/drop_caches` as UID 0 root to flush clean filesystem pagecache, dentries, and inodes without killing running apps.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDropCachesConfirm = false
                        onDropKernelCaches()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accents.violet, contentColor = Color.Black)
                ) {
                    Text("Drop Caches")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDropCachesConfirm = false }) { Text("Cancel") }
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
        // 1. Unified Privilege Engine Control (Direct Root + Shizuku)
        item(key = "tools_privilege") {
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

        // 2. Hardware & Developer Labs Launcher
        item(key = "tools_dev_labs") {
            TelemetryCard(accentBorder = accents.cyan.copy(alpha = 0.45f)) {
                SectionHeader(
                    title = "Hardware & Developer Labs",
                    icon = Icons.Rounded.Speed,
                    accentColor = accents.cyan
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenCpuThermal,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tools_open_cpu_thermal")
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("CPU & Thermal", maxLines = 1)
                    }
                    Button(
                        onClick = onOpenLogcat,
                        colors = ButtonDefaults.buttonColors(containerColor = accents.emerald, contentColor = Color.Black),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tools_open_logcat")
                    ) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Logcat & dmesg", maxLines = 1)
                    }
                }
            }
        }

        // 3. System & Root Quick Controls (Doze, Animation Scale, Root Drop Caches)
        item(key = "tools_system_controls") {
            val devState = uiState.devControlsState
            val isReady = uiState.privilegeState.isReady
            val isRoot = uiState.privilegeState.isRoot

            TelemetryCard {
                SectionHeader(
                    title = "System & Root Quick Controls",
                    icon = Icons.Rounded.Bedtime,
                    accentColor = accents.violet
                )
                Spacer(Modifier.height(12.dp))

                // Force Deep Doze
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Force Deep Doze Mode", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (isReady) {
                                "Current DeviceIdle state: ${devState.deviceIdleStateLabel}"
                            } else {
                                "Connect Root or Shizuku to control `dumpsys deviceidle`"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = devState.isDeepDozeForced,
                        enabled = isReady && !uiState.isBusyDevControl,
                        onCheckedChange = onSetForceDoze,
                        modifier = Modifier.testTag("toggle_force_doze")
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Animation Scale Presets
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Animation, contentDescription = null, tint = accents.cyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "SYSTEM ANIMATION SCALES",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0.0f to "Off (0x)", 0.5f to "0.5x", 1.0f to "1x", 1.5f to "1.5x").forEach { (scale, label) ->
                        FilterChip(
                            selected = devState.animationScales.unifiedPreset == scale,
                            enabled = isReady && !uiState.isBusyDevControl,
                            onClick = { onSetAnimationScale(scale) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("anim_scale_$scale")
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Root-only Drop Kernel Page Caches
                OutlinedButton(
                    onClick = { showDropCachesConfirm = true },
                    enabled = isRoot && !uiState.isBusyDevControl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("drop_kernel_caches_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CleaningServices,
                        contentDescription = null,
                        tint = if (isRoot) accents.violet else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isRoot) "Drop Kernel Page Caches (Root UID 0)" else "Drop Kernel Page Caches (Requires Root UID 0)",
                        maxLines = 1
                    )
                }
            }
        }

        // 4. Live Active Wakelocks right now (from dumpsys power)
        item(key = "active_wakelocks") {
            val active = uiState.batteryReport?.activeWakelocks.orEmpty()
            TelemetryCard {
                SectionHeader(
                    title = "${stringResource(R.string.section_active_wakelocks)} (${active.size})",
                    icon = Icons.Rounded.LockClock,
                    accentColor = accents.coral
                )
                Spacer(Modifier.height(10.dp))
                if (!uiState.privilegeState.isReady) {
                    Text(
                        text = "Connect Direct Root or Shizuku to inspect live wake locks currently held in PowerManagerService.",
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

        // 5. Diagnostic Actions & Export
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
                        enabled = uiState.privilegeState.isReady,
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

        // 6. Preferences (Polling, Theme, Units, System Filter)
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
                            "Switch battery & thermal telemetry between °C and °F",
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

        // 7. Dual Activation Guide (Direct Root & Shizuku)
        item(key = "privilege_guide") {
            TelemetryCard {
                SectionHeader(
                    title = "Root (su) & Shizuku Activation Guide",
                    icon = Icons.Rounded.Info,
                    accentColor = accents.violet
                )
                Spacer(Modifier.height(10.dp))
                val steps = listOf(
                    "Rooted Devices (Magisk / KernelSU / APatch): Select Root (su) or Auto above and tap Grant Root to elevate directly to UID 0 (also unlocks kernel dmesg & drop_caches).",
                    "Non-Root Devices (Shizuku): Install Shizuku, enable Developer Options → Wireless Debugging, start Shizuku, then tap Grant Shizuku Access.",
                    "Switching Modes: Use the Auto / Shizuku / Root chips at the top of Overview or Tools at any time without restarting the app."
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
