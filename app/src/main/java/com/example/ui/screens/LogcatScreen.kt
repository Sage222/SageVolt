package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.CrashDropboxEntry
import com.example.domain.model.LogLevel
import com.example.domain.model.LogcatEntry
import com.example.domain.model.PrivilegeState
import com.example.ui.components.PrivilegeLockedHeroCard
import com.example.ui.components.TelemetryCard
import com.example.ui.components.TelemetrySearchBar
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.TelemetryMonoStyle

private enum class LogInspectorMode(val label: String) {
    LOGCAT("Logcat"),
    CRASHES("Crashes/ANR"),
    DMESG("Kernel dmesg")
}

@Composable
fun LogcatScreen(
    initialPackageFilter: String?,
    privilegeState: PrivilegeState,
    logcatEntries: List<LogcatEntry>,
    isStreaming: Boolean,
    isPaused: Boolean,
    activePackageFilter: String?,
    resolvedPid: Int?,
    recentCrashes: List<CrashDropboxEntry>,
    isLoadingCrashes: Boolean,
    crashesError: String?,
    kernelDmesgLines: List<String>,
    isLoadingDmesg: Boolean,
    dmesgError: String?,
    onStartLogcat: (String?) -> Unit,
    onStopLogcat: () -> Unit,
    onTogglePause: () -> Unit,
    onClearLogcat: () -> Unit,
    onRefreshCrashes: () -> Unit,
    onRefreshDmesg: () -> Unit,
    onShareLogs: (String) -> Unit,
    onGrantRootClick: () -> Unit,
    onGrantShizukuClick: () -> Unit,
    onOpenShizukuClick: () -> Unit,
    onInstallShizukuClick: () -> Unit,
    onRetryPrivilegeClick: () -> Unit,
    onBack: () -> Unit
) {
    val accents = LocalTelemetryAccents.current
    var mode by rememberSaveable { mutableStateOf(LogInspectorMode.LOGCAT) }
    var minLevel by rememberSaveable { mutableStateOf(LogLevel.VERBOSE) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var currentPkgFilter by rememberSaveable { mutableStateOf(initialPackageFilter) }
    val listState = rememberLazyListState()

    DisposableEffect(privilegeState.isReady, currentPkgFilter, mode) {
        if (privilegeState.isReady && mode == LogInspectorMode.LOGCAT) {
            onStartLogcat(currentPkgFilter)
        }
        onDispose {
            onStopLogcat()
        }
    }

    LaunchedEffect(mode, privilegeState.isReady) {
        if (!privilegeState.isReady) return@LaunchedEffect
        when (mode) {
            LogInspectorMode.CRASHES -> onRefreshCrashes()
            LogInspectorMode.DMESG -> onRefreshDmesg()
            LogInspectorMode.LOGCAT -> Unit
        }
    }

    val filteredLogs = remember(logcatEntries, minLevel, searchQuery) {
        val q = searchQuery.trim()
        logcatEntries.filter { entry ->
            entry.level.priority >= minLevel.priority &&
                (q.isEmpty() ||
                    entry.tag.contains(q, ignoreCase = true) ||
                    entry.message.contains(q, ignoreCase = true) ||
                    entry.pid.toString() == q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("logcat_screen"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Top Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("logcat_back_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Logcat & Crash Inspector",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        !privilegeState.isReady -> "Privileged engine required"
                        mode == LogInspectorMode.LOGCAT && isPaused -> "Paused · ${filteredLogs.size} buffered lines"
                        mode == LogInspectorMode.LOGCAT && isStreaming -> "Live stream · ${filteredLogs.size} lines"
                        mode == LogInspectorMode.CRASHES -> "${recentCrashes.size} dropbox crash/ANR records"
                        else -> if (privilegeState.isRoot) "${kernelDmesgLines.size} kernel ring lines" else "Requires Root (UID 0)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (privilegeState.isReady && mode == LogInspectorMode.LOGCAT) {
                IconButton(
                    onClick = onTogglePause,
                    modifier = Modifier.testTag("logcat_pause_button")
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (isPaused) "Resume logcat" else "Pause logcat",
                        tint = if (isPaused) accents.emerald else accents.amber
                    )
                }
                IconButton(
                    onClick = onClearLogcat,
                    modifier = Modifier.testTag("logcat_clear_button")
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear buffer")
                }
                IconButton(
                    onClick = {
                        val payload = filteredLogs.joinToString("\n") { it.rawLine }
                        onShareLogs(payload)
                    },
                    modifier = Modifier.testTag("logcat_share_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share logcat")
                }
            } else if (privilegeState.isReady) {
                IconButton(
                    onClick = {
                        if (mode == LogInspectorMode.CRASHES) onRefreshCrashes() else onRefreshDmesg()
                    },
                    modifier = Modifier.testTag("logcat_refresh_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                }
            }
        }

        if (!privilegeState.isReady) {
            PrivilegeLockedHeroCard(
                title = "Live Logcat & Crash Inspector",
                description = "Connect Direct Root or Shizuku to stream real-time Android logcat output, inspect dropbox crashes & ANRs, and read kernel dmesg logs.",
                unlockedCapabilities = listOf(
                    "Real-time logcat -v threadtime streaming with severity & tag filters",
                    "Per-app PID filtering directly from the Apps tab",
                    "Recent App Crashes & ANR history from dumpsys dropbox",
                    "Kernel dmesg ring buffer inspection on Root (UID 0)"
                ),
                privilegeState = privilegeState,
                onGrantRootClick = onGrantRootClick,
                onGrantShizukuClick = onGrantShizukuClick,
                onOpenShizukuClick = onOpenShizukuClick,
                onInstallShizukuClick = onInstallShizukuClick,
                onRetryClick = onRetryPrivilegeClick
            )
            return@Column
        }

        // Mode Segmented Bar
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            LogInspectorMode.entries.forEachIndexed { idx, item ->
                SegmentedButton(
                    selected = mode == item,
                    onClick = { mode = item },
                    shape = SegmentedButtonDefaults.itemShape(idx, LogInspectorMode.entries.size),
                    modifier = Modifier.testTag("log_mode_${item.name.lowercase()}")
                ) {
                    Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        when (mode) {
            LogInspectorMode.LOGCAT -> {
                TelemetrySearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "Filter tag, message, or PID…"
                )

                // Active package filter chip + severity chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!currentPkgFilter.isNullOrBlank()) {
                        AssistChip(
                            onClick = { currentPkgFilter = null },
                            label = {
                                val pidSuffix = resolvedPid?.let { " (PID $it)" } ?: " (not running)"
                                Text("$currentPkgFilter$pidSuffix")
                            },
                            trailingIcon = {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear package filter", modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("clear_pkg_log_filter")
                        )
                    }
                    LogLevel.entries.forEach { lvl ->
                        FilterChip(
                            selected = minLevel == lvl,
                            onClick = { minLevel = lvl },
                            label = { Text("${lvl.code}+") },
                            modifier = Modifier.testTag("log_level_${lvl.code}")
                        )
                    }
                }

                // Logcat Feed
                if (filteredLogs.isEmpty()) {
                    TelemetryCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, tint = accents.cyan)
                            Text(
                                text = if (!currentPkgFilter.isNullOrBlank() && resolvedPid == null) {
                                    "$currentPkgFilter is not currently running (no active PID). Clear the package chip to view all system logs."
                                } else {
                                    "Listening for logcat events…"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredLogs, key = { it.id }) { entry ->
                            LogcatLineRow(entry = entry)
                        }
                    }
                }
            }

            LogInspectorMode.CRASHES -> {
                if (isLoadingCrashes) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (crashesError != null) {
                    TelemetryCard {
                        Text(crashesError, color = accents.coral, style = MaterialTheme.typography.bodyMedium)
                    }
                } else if (recentCrashes.isEmpty()) {
                    TelemetryCard {
                        Text(
                            text = "No recent app crashes or ANRs found in `dumpsys dropbox`.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(recentCrashes) { crash ->
                            val badgeColor = if (crash.category == "ANR") accents.amber else accents.coral
                            TelemetryCard(accentBorder = badgeColor.copy(alpha = 0.45f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.BugReport,
                                        contentDescription = null,
                                        tint = badgeColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = crash.tag,
                                        style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = badgeColor.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = crash.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = badgeColor,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "${crash.timestamp} · ${crash.summary}",
                                    style = MaterialTheme.typography.bodySmall.merge(TelemetryMonoStyle),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            LogInspectorMode.DMESG -> {
                if (!privilegeState.isRoot) {
                    TelemetryCard(accentBorder = accents.violet.copy(alpha = 0.5f)) {
                        Text(
                            text = "Root (UID 0) Required for Kernel dmesg",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Reading the Linux kernel ring buffer (`dmesg`) requires UID 0 root privileges (Direct Root `su` or Root-mode Shizuku). ADB shell UID 2000 cannot access kernel dmesg on modern Android kernels.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (isLoadingDmesg) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (dmesgError != null) {
                    TelemetryCard {
                        Text(dmesgError, color = accents.coral, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(kernelDmesgLines) { line ->
                            Text(
                                text = line,
                                style = TelemetryMonoStyle.copy(fontSize = 11.sp, lineHeight = 15.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogcatLineRow(entry: LogcatEntry) {
    val accents = LocalTelemetryAccents.current
    val levelColor = when (entry.level) {
        LogLevel.ERROR -> accents.coral
        LogLevel.WARN -> accents.amber
        LogLevel.INFO -> accents.emerald
        LogLevel.DEBUG -> accents.cyan
        LogLevel.VERBOSE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(levelColor.copy(alpha = 0.18f))
                .padding(horizontal = 5.dp, vertical = 1.dp)
        ) {
            Text(
                text = entry.level.code.toString(),
                style = TelemetryMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                color = levelColor
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${entry.timestamp} · ${entry.tag} [${entry.pid}]",
                style = TelemetryMonoStyle.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.message,
                style = TelemetryMonoStyle.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
