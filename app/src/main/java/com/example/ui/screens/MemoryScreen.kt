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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.example.domain.model.AppMemorySummary
import com.example.domain.model.OomCategory
import com.example.ui.MemoryAppSort
import com.example.ui.TelemetryUiState
import com.example.ui.components.BarSegment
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
fun MemoryScreen(
    uiState: TelemetryUiState,
    preferences: UserPreferences,
    onRefresh: () -> Unit,
    onGrantRoot: () -> Unit,
    onGrantShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onInstallShizuku: () -> Unit,
    onRetryPrivilege: () -> Unit,
    onAppClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    val vitals = uiState.hardwareVitals
    val report = uiState.memoryReport
    val procMem = report?.procMemInfo?.takeIf { it.memTotalKb > 0L } ?: vitals.procMemInfo

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedOom by rememberSaveable { mutableStateOf<OomCategory?>(null) }
    var selectedSort by rememberSaveable { mutableStateOf(MemoryAppSort.PSS) }

    val filteredApps = remember(report, searchQuery, selectedOom, selectedSort, preferences.showSystemProcesses) {
        val base = report?.apps.orEmpty().filter { app ->
            if (!preferences.showSystemProcesses && app.primaryOomCategory in setOf(OomCategory.NATIVE, OomCategory.SYSTEM)) {
                return@filter false
            }
            if (selectedOom != null && app.primaryOomCategory != selectedOom) return@filter false
            if (searchQuery.isBlank()) true
            else app.appLabel.contains(searchQuery, ignoreCase = true) ||
                app.packageName.contains(searchQuery, ignoreCase = true)
        }
        when (selectedSort) {
            MemoryAppSort.PSS -> base.sortedByDescending { it.totalPssKb }
            MemoryAppSort.PRIVATE_DIRTY -> base.sortedByDescending { it.privateDirtyKb }
            MemoryAppSort.RSS -> base.sortedByDescending { it.rssKb }
            MemoryAppSort.SWAP -> base.sortedByDescending { it.swapPssKb }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("memory_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Live System RAM & ZRAM Composition (Always real via /proc/meminfo + enriched by dumpsys meminfo)
        item(key = "ram_composition") {
            TelemetryCard {
                SectionHeader(
                    title = stringResource(R.string.section_ram_composition),
                    icon = Icons.Rounded.Memory,
                    accentColor = accents.cyan,
                    trailing = {
                        if (uiState.isRefreshingMemory) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else if (uiState.privilegeState.isReady) {
                            IconButton(
                                onClick = onRefresh,
                                modifier = Modifier.testTag("refresh_memory_button")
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
                Spacer(Modifier.height(12.dp))

                val sys = report?.systemSummary
                val segments = if (sys != null && sys.totalRamKb > 0L) {
                    listOf(
                        BarSegment("Active PSS", sys.activePssKb.toFloat(), TelemetryFormatters.formatMemoryKb(sys.activePssKb), accents.cyan),
                        BarSegment("Kernel & Slab", sys.kernelKb.toFloat(), TelemetryFormatters.formatMemoryKb(sys.kernelKb), accents.violet),
                        BarSegment("Cached", (sys.cachedPssKb + sys.cachedKernelKb).toFloat(), TelemetryFormatters.formatMemoryKb(sys.cachedPssKb + sys.cachedKernelKb), accents.amber),
                        BarSegment("Free", sys.freeRamKb.toFloat(), TelemetryFormatters.formatMemoryKb(sys.freeRamKb), accents.emerald)
                    )
                } else {
                    val activeUsed = (procMem.usedKb - procMem.slabKb).coerceAtLeast(0L)
                    listOf(
                        BarSegment("Active Used", activeUsed.toFloat(), TelemetryFormatters.formatMemoryKb(activeUsed), accents.cyan),
                        BarSegment("Kernel Slab", procMem.slabKb.toFloat(), TelemetryFormatters.formatMemoryKb(procMem.slabKb), accents.violet),
                        BarSegment("Page Cache", procMem.cachedKb.toFloat(), TelemetryFormatters.formatMemoryKb(procMem.cachedKb), accents.amber),
                        BarSegment("Available", procMem.memAvailableKb.toFloat(), TelemetryFormatters.formatMemoryKb(procMem.memAvailableKb), accents.emerald)
                    )
                }

                SegmentedDistributionBar(segments = segments)

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricPillTile(
                        label = "Total RAM",
                        value = TelemetryFormatters.formatMemoryKb(
                            sys?.totalRamKb?.takeIf { it > 0L } ?: (vitals.totalRamBytes / 1024L)
                        ),
                        sublabel = "Avail ${TelemetryFormatters.formatMemoryBytes(vitals.availRamBytes)}",
                        accentColor = accents.cyan,
                        modifier = Modifier.weight(1f)
                    )
                    MetricPillTile(
                        label = "ZRAM / Swap",
                        value = TelemetryFormatters.formatMemoryKb(
                            sys?.zramPhysicalKb?.takeIf { it > 0L } ?: procMem.swapUsedKb
                        ),
                        sublabel = if (sys != null && sys.zramOrigKb > 0L) {
                            "Orig ${TelemetryFormatters.formatMemoryKb(sys.zramOrigKb)}"
                        } else {
                            "Total ${TelemetryFormatters.formatMemoryKb(procMem.swapTotalKb)}"
                        },
                        accentColor = accents.violet,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (procMem.memTotalKb > 0L) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricPillTile(
                            label = "Buffers / Dirty",
                            value = TelemetryFormatters.formatMemoryKb(procMem.buffersKb),
                            sublabel = "Dirty ${TelemetryFormatters.formatMemoryKb(procMem.dirtyKb)}",
                            accentColor = accents.amber,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillTile(
                            label = "Page Tables",
                            value = TelemetryFormatters.formatMemoryKb(procMem.pageTablesKb),
                            sublabel = "KStack ${TelemetryFormatters.formatMemoryKb(procMem.kernelStackKb)}",
                            accentColor = accents.emerald,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 2. Privileged locked state when not yet connected
        if (!uiState.privilegeState.isReady && report == null) {
            item(key = "memory_locked_hero") {
                PrivilegeLockedHeroCard(
                    title = "Per-App RAM Profiler",
                    description = stringResource(R.string.msg_shizuku_required_memory),
                    unlockedCapabilities = listOf(
                        "Exact Total PSS, Private Dirty, RSS & ZRAM Swap per running app and process",
                        "OOM priority buckets (Foreground, Services, Persistent, System, Native, Cached)",
                        "Tap any app for Native Heap, Dalvik/ART Heap, Graphics/EGL, Code, Views & Binders",
                        "24-hour Min / Avg / Max RAM baselines parsed from dumpsys procstats"
                    ),
                    privilegeState = uiState.privilegeState,
                    onGrantRootClick = onGrantRoot,
                    onGrantShizukuClick = onGrantShizuku,
                    onOpenShizukuClick = onOpenShizuku,
                    onInstallShizukuClick = onInstallShizuku,
                    onRetryClick = onRetryPrivilege
                )
            }
            return@LazyColumn
        }

        if (uiState.isRefreshingMemory && report == null) {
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
                        Text("Streaming dumpsys meminfo & procstats…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            return@LazyColumn
        }

        if (uiState.memoryError != null) {
            item {
                TelemetryCard(accentBorder = accents.coral) {
                    SectionHeader(
                        title = "Memory Profiler Error",
                        icon = Icons.Rounded.ErrorOutline,
                        accentColor = accents.coral
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = uiState.memoryError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (report != null) {
            // 3. OOM Bucket Filter + Search + Sort
            item(key = "memory_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TelemetrySearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Filter apps or processes by name…"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = selectedOom == null,
                                onClick = { selectedOom = null },
                                label = { Text("All (${report.apps.size})", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        val buckets = listOf(
                            OomCategory.FOREGROUND,
                            OomCategory.VISIBLE,
                            OomCategory.SERVICES,
                            OomCategory.CACHED,
                            OomCategory.SYSTEM,
                            OomCategory.PERSISTENT,
                            OomCategory.NATIVE
                        )
                        items(buckets) { bucket ->
                            val count = report.apps.count { it.primaryOomCategory == bucket }
                            if (count > 0) {
                                FilterChip(
                                    selected = selectedOom == bucket,
                                    onClick = { selectedOom = if (selectedOom == bucket) null else bucket },
                                    label = { Text("${bucket.label} ($count)", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(MemoryAppSort.entries) { sort ->
                            FilterChip(
                                selected = selectedSort == sort,
                                onClick = { selectedSort = sort },
                                label = { Text("Sort: ${sort.label}", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            // 4. Per-App Memory List
            if (filteredApps.isEmpty()) {
                item { EmptyListNotice(stringResource(R.string.msg_no_matching_apps)) }
            } else {
                val maxPss = filteredApps.maxOfOrNull { it.totalPssKb }?.coerceAtLeast(1L) ?: 1L
                items(filteredApps, key = { "mem_app_${it.packageName}" }) { app ->
                    AppMemoryRowCard(
                        app = app,
                        maxPssKb = maxPss,
                        onClick = { onAppClick(app.packageName) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppMemoryRowCard(
    app: AppMemorySummary,
    maxPssKb: Long,
    onClick: () -> Unit
) {
    val accents = LocalTelemetryAccents.current
    val progress = (app.totalPssKb.toFloat() / maxPssKb.toFloat()).coerceIn(0f, 1f)
    val oomColor = oomCategoryColor(app.primaryOomCategory)

    TelemetryCard(
        onClick = onClick,
        modifier = Modifier.testTag("memory_app_card_${app.packageName}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MonogramBadge(label = app.appLabel, accentColor = oomColor)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = app.appLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(oomColor.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = app.primaryOomCategory.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = oomColor
                        )
                    }
                }
                Text(
                    text = "${app.packageName} · ${app.processCount} proc${if (app.processCount != 1) "s" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = TelemetryFormatters.formatMemoryKb(app.totalPssKb),
                    style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                    color = accents.cyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "PSS",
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
            color = accents.cyan,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "RSS ${TelemetryFormatters.formatMemoryKb(app.rssKb)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Swap ${TelemetryFormatters.formatMemoryKb(app.swapPssKb)}",
                style = MaterialTheme.typography.labelSmall,
                color = if (app.swapPssKb > 10_240L) accents.violet else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (app.avg24hPssKb != null) {
                Text(
                    text = "24h Avg ${TelemetryFormatters.formatMemoryKb(app.avg24hPssKb)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accents.emerald
                )
            } else {
                Text(
                    text = "Priv ${TelemetryFormatters.formatMemoryKb(app.privateDirtyKb)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun oomCategoryColor(category: OomCategory): Color {
    val accents = LocalTelemetryAccents.current
    return when (category) {
        OomCategory.FOREGROUND -> accents.emerald
        OomCategory.VISIBLE, OomCategory.PERCEPTIBLE -> accents.cyan
        OomCategory.SERVICES -> accents.amber
        OomCategory.SYSTEM, OomCategory.PERSISTENT -> accents.violet
        OomCategory.NATIVE -> accents.coral
        OomCategory.CACHED, OomCategory.OTHER -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
