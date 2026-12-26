package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.domain.model.InstalledAppStorageInfo
import com.example.ui.AppCategoryFilter
import com.example.ui.AppStorageSort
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

private sealed interface PendingAppAction {
    val app: InstalledAppStorageInfo
    data class ClearData(override val app: InstalledAppStorageInfo) : PendingAppAction
    data class DisableApp(override val app: InstalledAppStorageInfo) : PendingAppAction
}

@Composable
fun AppsScreen(
    uiState: TelemetryUiState,
    onRefresh: () -> Unit,
    onGrantRoot: () -> Unit,
    onGrantShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onInstallShizuku: () -> Unit,
    onRetryPrivilege: () -> Unit,
    onKillApp: (String) -> Unit,
    onClearCache: (String) -> Unit,
    onClearData: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onBatchKill: (Set<String>) -> Unit,
    onBatchClearCache: (Set<String>) -> Unit,
    onTrimAllCaches: () -> Unit,
    onInspectRam: (String) -> Unit,
    onOpenPowerControls: (String) -> Unit,
    onOpenLogcat: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onOpenAppSettings: (String) -> Unit,
    onCopyPackageName: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = LocalTelemetryAccents.current
    val report = uiState.installedAppsReport

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(AppCategoryFilter.ALL) }
    var selectedSort by rememberSaveable { mutableStateOf(AppStorageSort.TOTAL_SIZE) }
    var sortDescending by rememberSaveable { mutableStateOf(true) }
    var expandedPkg by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf<PendingAppAction?>(null) }
    var showTrimConfirm by remember { mutableStateOf(false) }
    var isBatchMode by rememberSaveable { mutableStateOf(false) }
    var selectedPackages by remember { mutableStateOf(setOf<String>()) }

    if (!uiState.privilegeState.isReady && report == null) {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .testTag("apps_screen_locked"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                PrivilegeLockedHeroCard(
                    title = "App Storage & Package Manager",
                    description = "Connect Direct Root or Shizuku to enumerate every installed user and system package with exact App, Data, and Cache sizes and batch developer controls.",
                    unlockedCapabilities = listOf(
                        "Full package list with true package IDs (e.g. org.videolan.vlc), UID & version",
                        "Live App Size, Data Size, Cache Size & Total Size sortable up or down",
                        "One-tap & Batch Kill, Clear Cache, Clear Data, Disable/Enable & Power Controls",
                        "Per-app Live Logcat & Deep RAM inspection directly from each package card"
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

    pendingAction?.let { action ->
        when (action) {
            is PendingAppAction.ClearData -> {
                AlertDialog(
                    onDismissRequest = { pendingAction = null },
                    title = { Text("Clear All Data?") },
                    text = {
                        Text(
                            "Runs `pm clear ${action.app.packageName}` via Shizuku. This permanently deletes ${TelemetryFormatters.formatMemoryBytes(action.app.dataSizeBytes)} of app data, accounts, databases, and cache for ${action.app.appLabel}."
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                pendingAction = null
                                onClearData(action.app.packageName)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accents.coral)
                        ) {
                            Text("Clear Data")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingAction = null }) { Text("Cancel") }
                    }
                )
            }
            is PendingAppAction.DisableApp -> {
                AlertDialog(
                    onDismissRequest = { pendingAction = null },
                    title = { Text("Disable ${action.app.appLabel}?") },
                    text = {
                        Text(
                            "Runs `pm disable-user --user 0 ${action.app.packageName}` via Shizuku. You can re-enable it anytime from the Disabled filter."
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                pendingAction = null
                                onToggleEnabled(action.app.packageName, false)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accents.amber, contentColor = Color.Black)
                        ) {
                            Text("Disable")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingAction = null }) { Text("Cancel") }
                    }
                )
            }
        }
    }

    if (showTrimConfirm) {
        AlertDialog(
            onDismissRequest = { showTrimConfirm = false },
            title = { Text("Trim All Reclaimable Caches?") },
            text = {
                Text("Executes `pm trim-caches 999G` via Shizuku to ask Android to reclaim all non-essential cached files across installed apps.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTrimConfirm = false
                        onTrimAllCaches()
                    }
                ) {
                    Text("Trim Caches")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTrimConfirm = false }) { Text("Cancel") }
            }
        )
    }

    val filteredApps = remember(report, searchQuery, selectedCategory, selectedSort, sortDescending) {
        val base = report?.apps.orEmpty().filter { app ->
            val categoryMatch = when (selectedCategory) {
                AppCategoryFilter.ALL -> true
                AppCategoryFilter.USER -> !app.isSystemApp
                AppCategoryFilter.SYSTEM -> app.isSystemApp
                AppCategoryFilter.RUNNING -> app.isRunning
                AppCategoryFilter.DISABLED -> app.isDisabled
            }
            if (!categoryMatch) return@filter false
            if (searchQuery.isBlank()) true
            else app.packageName.contains(searchQuery, ignoreCase = true) ||
                app.appLabel.contains(searchQuery, ignoreCase = true)
        }
        val sorted = when (selectedSort) {
            AppStorageSort.TOTAL_SIZE -> base.sortedByDescending { it.totalSizeBytes }
            AppStorageSort.APP_SIZE -> base.sortedByDescending { it.appSizeBytes }
            AppStorageSort.DATA_SIZE -> base.sortedByDescending { it.dataSizeBytes }
            AppStorageSort.CACHE_SIZE -> base.sortedByDescending { it.cacheSizeBytes }
            AppStorageSort.NAME -> base.sortedBy { it.packageName.lowercase() }
        }
        if (selectedSort == AppStorageSort.NAME) {
            if (sortDescending) sorted else sorted.reversed()
        } else {
            if (sortDescending) sorted else sorted.reversed()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("apps_screen"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
                bottom = if (isBatchMode && selectedPackages.isNotEmpty()) 112.dp else 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uiState.batchProgressLabel != null) {
                item(key = "batch_progress") {
                    TelemetryCard(accentBorder = accents.cyan.copy(alpha = 0.6f)) {
                        Text(
                            text = uiState.batchProgressLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = accents.cyan
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            if (uiState.isRefreshingApps && report == null) {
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
                                text = "Querying live StorageStats for all packages…",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
                return@LazyColumn
            }

        if (uiState.appsError != null) {
            item {
                TelemetryCard(accentBorder = accents.coral) {
                    SectionHeader(
                        title = "App Storage Scan Error",
                        icon = Icons.Rounded.ErrorOutline,
                        accentColor = accents.coral,
                        trailing = {
                            IconButton(onClick = onRefresh) {
                                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_refresh))
                            }
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = uiState.appsError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (report != null) {
            // 1. Storage Summary Header Card
            item(key = "apps_storage_summary") {
                TelemetryCard {
                    SectionHeader(
                        title = "App Storage Footprint",
                        icon = Icons.Rounded.Storage,
                        accentColor = accents.cyan,
                        trailing = {
                            if (uiState.isRefreshingApps) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                IconButton(
                                    onClick = onRefresh,
                                    modifier = Modifier.testTag("refresh_apps_button")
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
                    SegmentedDistributionBar(
                        segments = listOf(
                            BarSegment(
                                label = "App Code",
                                value = report.totalAppBytes.toFloat(),
                                formattedValue = TelemetryFormatters.formatMemoryBytes(report.totalAppBytes),
                                color = accents.cyan
                            ),
                            BarSegment(
                                label = "App Data",
                                value = report.totalDataBytes.toFloat(),
                                formattedValue = TelemetryFormatters.formatMemoryBytes(report.totalDataBytes),
                                color = accents.amber
                            ),
                            BarSegment(
                                label = "Cache",
                                value = report.totalCacheBytes.toFloat(),
                                formattedValue = TelemetryFormatters.formatMemoryBytes(report.totalCacheBytes),
                                color = accents.coral
                            )
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricPillTile(
                            label = "Packages",
                            value = "${report.apps.size}",
                            sublabel = "${report.apps.count { !it.isSystemApp }} user · ${report.apps.count { it.isSystemApp }} sys",
                            accentColor = accents.cyan,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillTile(
                            label = "Total Cache",
                            value = TelemetryFormatters.formatMemoryBytes(report.totalCacheBytes),
                            sublabel = "Grand ${TelemetryFormatters.formatMemoryBytes(report.grandTotalBytes)}",
                            accentColor = accents.coral,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showTrimConfirm = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("trim_all_caches_button")
                        ) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Trim Caches", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                isBatchMode = !isBatchMode
                                if (!isBatchMode) selectedPackages = emptySet()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_select_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isBatchMode) Icons.Rounded.Close else Icons.Rounded.Checklist,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (isBatchMode) accents.amber else accents.cyan
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isBatchMode) "Exit Batch" else "Batch Select", maxLines = 1)
                        }
                    }
                }
            }

            // 2. Search, Category Filter & Size Sort Bar
            item(key = "apps_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TelemetrySearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Search package (e.g. org.videolan.vlc) or name…"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(AppCategoryFilter.entries) { cat ->
                            val count = when (cat) {
                                AppCategoryFilter.ALL -> report.apps.size
                                AppCategoryFilter.USER -> report.apps.count { !it.isSystemApp }
                                AppCategoryFilter.SYSTEM -> report.apps.count { it.isSystemApp }
                                AppCategoryFilter.RUNNING -> report.apps.count { it.isRunning }
                                AppCategoryFilter.DISABLED -> report.apps.count { it.isDisabled }
                            }
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text("${cat.label} ($count)", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(AppStorageSort.entries) { sort ->
                                FilterChip(
                                    selected = selectedSort == sort,
                                    onClick = { selectedSort = sort },
                                    label = { Text(sort.label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("apps_sort_${sort.name.lowercase()}")
                                )
                            }
                        }
                        IconButton(
                            onClick = { sortDescending = !sortDescending },
                            modifier = Modifier.testTag("apps_sort_direction_button")
                        ) {
                            Icon(
                                imageVector = if (sortDescending) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                                contentDescription = if (sortDescending) "Descending sort" else "Ascending sort",
                                tint = accents.cyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // 3. Installed Apps List
            if (filteredApps.isEmpty()) {
                item { EmptyListNotice(stringResource(R.string.msg_no_matching_apps)) }
            } else {
                items(filteredApps, key = { "installed_app_${it.packageName}" }) { app ->
                    val isExpanded = !isBatchMode && expandedPkg == app.packageName
                    val isBusy = uiState.busyActionPackage == app.packageName
                    val isSelected = app.packageName in selectedPackages
                    InstalledAppStorageCard(
                        app = app,
                        highlightSort = selectedSort,
                        isExpanded = isExpanded,
                        isBusy = isBusy,
                        isBatchMode = isBatchMode,
                        isBatchSelected = isSelected,
                        onToggleBatchSelect = {
                            selectedPackages = if (isSelected) {
                                selectedPackages - app.packageName
                            } else {
                                selectedPackages + app.packageName
                            }
                        },
                        onToggleExpand = {
                            if (isBatchMode) {
                                selectedPackages = if (isSelected) selectedPackages - app.packageName else selectedPackages + app.packageName
                            } else {
                                expandedPkg = if (isExpanded) null else app.packageName
                            }
                        },
                        onKill = { onKillApp(app.packageName) },
                        onClearCache = { onClearCache(app.packageName) },
                        onRequestClearData = { pendingAction = PendingAppAction.ClearData(app) },
                        onRequestToggleEnabled = {
                            if (app.isDisabled) {
                                onToggleEnabled(app.packageName, true)
                            } else {
                                pendingAction = PendingAppAction.DisableApp(app)
                            }
                        },
                        onInspectRam = { onInspectRam(app.packageName) },
                        onOpenPowerControls = { onOpenPowerControls(app.packageName) },
                        onOpenLogcat = { onOpenLogcat(app.packageName) },
                        onLaunch = { onLaunchApp(app.packageName) },
                        onOpenSettings = { onOpenAppSettings(app.packageName) },
                        onCopyPackage = { onCopyPackageName(app.packageName) }
                    )
                }
            }
        }
    }

    // Floating Batch Cleanup Action Bar
    if (isBatchMode && selectedPackages.isNotEmpty() && report != null) {
        val selectedCacheBytes = remember(selectedPackages, report) {
            report.apps.filter { it.packageName in selectedPackages }.sumOf { it.cacheSizeBytes }
        }
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("apps_batch_action_bar"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selectedPackages.size} selected · Cache ${TelemetryFormatters.formatMemoryBytes(selectedCacheBytes)}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { selectedPackages = emptySet() }) {
                        Text("Clear")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val targets = selectedPackages
                            selectedPackages = emptySet()
                            isBatchMode = false
                            onBatchKill(targets)
                        },
                        enabled = uiState.batchProgressLabel == null,
                        colors = ButtonDefaults.buttonColors(containerColor = accents.coral),
                        modifier = Modifier.weight(1f).testTag("batch_kill_button")
                    ) {
                        Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Kill Selected", maxLines = 1)
                    }
                    Button(
                        onClick = {
                            val targets = selectedPackages
                            selectedPackages = emptySet()
                            isBatchMode = false
                            onBatchClearCache(targets)
                        },
                        enabled = uiState.batchProgressLabel == null,
                        colors = ButtonDefaults.buttonColors(containerColor = accents.amber, contentColor = Color.Black),
                        modifier = Modifier.weight(1f).testTag("batch_clear_cache_button")
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Cache", maxLines = 1)
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstalledAppStorageCard(
    app: InstalledAppStorageInfo,
    highlightSort: AppStorageSort,
    isExpanded: Boolean,
    isBusy: Boolean,
    isBatchMode: Boolean,
    isBatchSelected: Boolean,
    onToggleBatchSelect: () -> Unit,
    onToggleExpand: () -> Unit,
    onKill: () -> Unit,
    onClearCache: () -> Unit,
    onRequestClearData: () -> Unit,
    onRequestToggleEnabled: () -> Unit,
    onInspectRam: () -> Unit,
    onOpenPowerControls: () -> Unit,
    onOpenLogcat: () -> Unit,
    onLaunch: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopyPackage: () -> Unit
) {
    val accents = LocalTelemetryAccents.current
    val badgeColor = when {
        app.isDisabled -> accents.coral
        app.isRunning -> accents.emerald
        app.isSystemApp -> accents.violet
        else -> accents.cyan
    }

    val headlineMetric = when (highlightSort) {
        AppStorageSort.APP_SIZE -> TelemetryFormatters.formatMemoryBytes(app.appSizeBytes)
        AppStorageSort.DATA_SIZE -> TelemetryFormatters.formatMemoryBytes(app.dataSizeBytes)
        AppStorageSort.CACHE_SIZE -> TelemetryFormatters.formatMemoryBytes(app.cacheSizeBytes)
        else -> TelemetryFormatters.formatMemoryBytes(app.totalSizeBytes)
    }
    val headlineTag = when (highlightSort) {
        AppStorageSort.APP_SIZE -> "APP"
        AppStorageSort.DATA_SIZE -> "DATA"
        AppStorageSort.CACHE_SIZE -> "CACHE"
        else -> "TOTAL"
    }
    val headlineColor = when (highlightSort) {
        AppStorageSort.APP_SIZE -> accents.cyan
        AppStorageSort.DATA_SIZE -> accents.amber
        AppStorageSort.CACHE_SIZE -> accents.coral
        else -> MaterialTheme.colorScheme.onSurface
    }

    TelemetryCard(
        onClick = onToggleExpand,
        accentBorder = if (isExpanded) accents.cyan.copy(alpha = 0.65f) else null,
        modifier = Modifier.testTag("installed_app_card_${app.packageName}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isBatchMode) {
                Checkbox(
                    checked = isBatchSelected,
                    onCheckedChange = { onToggleBatchSelect() },
                    modifier = Modifier.testTag("batch_check_${app.packageName}")
                )
            } else {
                MonogramBadge(label = app.appLabel, accentColor = badgeColor)
            }
            Spacer(Modifier.width(10.dp))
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
                    if (app.isRunning) {
                        Spacer(Modifier.width(6.dp))
                        MiniStatusTag("RUN", accents.emerald)
                    }
                    if (app.isDisabled) {
                        Spacer(Modifier.width(6.dp))
                        MiniStatusTag("OFF", accents.coral)
                    } else if (app.isSystemApp) {
                        Spacer(Modifier.width(6.dp))
                        MiniStatusTag("SYS", accents.violet)
                    }
                }
                Spacer(Modifier.height(2.dp))
                // Prominent true package name (e.g. org.videolan.vlc)
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.labelMedium.merge(TelemetryMonoStyle),
                    color = accents.cyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        text = headlineMetric,
                        style = MaterialTheme.typography.titleSmall.merge(TelemetryMonoStyle),
                        color = headlineColor,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = headlineTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (isExpanded) "Collapse actions" else "Expand actions",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(Modifier.height(10.dp))

        // Mini proportional 3-segment storage bar (App / Data / Cache)
        val total = app.totalSizeBytes.coerceAtLeast(1L).toFloat()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            if (app.appSizeBytes > 0L) {
                Box(
                    modifier = Modifier
                        .weight((app.appSizeBytes / total).coerceAtLeast(0.02f))
                        .height(5.dp)
                        .background(accents.cyan)
                )
            }
            if (app.dataSizeBytes > 0L) {
                Box(
                    modifier = Modifier
                        .weight((app.dataSizeBytes / total).coerceAtLeast(0.02f))
                        .height(5.dp)
                        .background(accents.amber)
                )
            }
            if (app.cacheSizeBytes > 0L) {
                Box(
                    modifier = Modifier
                        .weight((app.cacheSizeBytes / total).coerceAtLeast(0.02f))
                        .height(5.dp)
                        .background(accents.coral)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Tabular App / Data / Cache sizes row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "App ${TelemetryFormatters.formatMemoryBytes(app.appSizeBytes)}",
                style = MaterialTheme.typography.labelSmall.merge(TelemetryMonoStyle),
                color = accents.cyan
            )
            Text(
                text = "Data ${TelemetryFormatters.formatMemoryBytes(app.dataSizeBytes)}",
                style = MaterialTheme.typography.labelSmall.merge(TelemetryMonoStyle),
                color = accents.amber
            )
            Text(
                text = "Cache ${TelemetryFormatters.formatMemoryBytes(app.cacheSizeBytes)}",
                style = MaterialTheme.typography.labelSmall.merge(TelemetryMonoStyle),
                color = if (app.cacheSizeBytes > 5L * 1024L * 1024L) accents.coral else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Expanded Developer Control Dock
        AnimatedVisibility(visible = isExpanded) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Spacer(Modifier.height(8.dp))

                // Package Metadata
                val metaParts = buildList {
                    if (app.uid >= 0) add("UID ${app.uid}")
                    if (app.versionName.isNotBlank()) add("v${app.versionName}")
                    if (app.ramPssKb > 0L) add("RAM ${TelemetryFormatters.formatMemoryKb(app.ramPssKb)}")
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AssistChip(
                        onClick = onKill,
                        enabled = !isBusy,
                        label = { Text("Kill") },
                        leadingIcon = {
                            Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = accents.coral)
                        },
                        modifier = Modifier.testTag("action_kill_${app.packageName}")
                    )
                    AssistChip(
                        onClick = onClearCache,
                        enabled = !isBusy,
                        label = { Text("Clear Cache") },
                        leadingIcon = {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp), tint = accents.amber)
                        },
                        modifier = Modifier.testTag("action_clear_cache_${app.packageName}")
                    )
                    AssistChip(
                        onClick = onRequestClearData,
                        enabled = !isBusy,
                        label = { Text("Clear Data") },
                        leadingIcon = {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp), tint = accents.coral)
                        },
                        colors = AssistChipDefaults.assistChipColors(labelColor = accents.coral),
                        modifier = Modifier.testTag("action_clear_data_${app.packageName}")
                    )
                    AssistChip(
                        onClick = onRequestToggleEnabled,
                        enabled = !isBusy,
                        label = { Text(if (app.isDisabled) "Enable" else "Disable") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (app.isDisabled) Icons.Rounded.CheckCircle else Icons.Rounded.Block,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (app.isDisabled) accents.emerald else accents.violet
                            )
                        }
                    )
                    AssistChip(
                        onClick = onOpenPowerControls,
                        label = { Text("Power Controls") },
                        leadingIcon = {
                            Icon(Icons.Rounded.BatterySaver, contentDescription = null, modifier = Modifier.size(16.dp), tint = accents.emerald)
                        },
                        modifier = Modifier.testTag("action_power_controls_${app.packageName}")
                    )
                    AssistChip(
                        onClick = onOpenLogcat,
                        label = { Text("Logcat") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp), tint = accents.cyan)
                        },
                        modifier = Modifier.testTag("action_logcat_${app.packageName}")
                    )
                    AssistChip(
                        onClick = onInspectRam,
                        label = { Text("Deep RAM") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(16.dp), tint = accents.cyan)
                        }
                    )
                    if (!app.isDisabled) {
                        AssistChip(
                            onClick = onLaunch,
                            label = { Text("Launch") },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Rounded.Launch, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                    AssistChip(
                        onClick = onCopyPackage,
                        label = { Text("Copy ID") },
                        leadingIcon = {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                    AssistChip(
                        onClick = onOpenSettings,
                        label = { Text("App Info") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniStatusTag(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}
