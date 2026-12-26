package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.domain.model.ActivePrivilegeEngine
import com.example.domain.model.PrivilegeState
import com.example.shizuku.ShizukuManager
import com.example.ui.TelemetryViewModel
import com.example.ui.screens.AppBatteryDetailScreen
import com.example.ui.screens.AppMemoryDetailScreen
import com.example.ui.screens.AppPowerControlSheet
import com.example.ui.screens.AppsScreen
import com.example.ui.screens.BatteryScreen
import com.example.ui.screens.CpuThermalScreen
import com.example.ui.screens.LogcatScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.LocalTelemetryAccents
import com.example.ui.theme.VoltPulseTheme
import kotlinx.serialization.Serializable

@Serializable
data object OverviewRoute

@Serializable
data object BatteryRoute

@Serializable
data object MemoryRoute

@Serializable
data object AppsRoute

@Serializable
data object ToolsRoute

@Serializable
data class AppBatteryDetailRoute(val uid: Int)

@Serializable
data class AppMemoryDetailRoute(val packageName: String)

@Serializable
data object CpuThermalRoute

@Serializable
data class LogcatRoute(val packageName: String? = null)

private data class TopLevelDestination(
    val route: Any,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: TelemetryViewModel = viewModel()
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()

            VoltPulseTheme(themeMode = preferences.themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SageDevToolsApp(viewModel = viewModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SageDevToolsApp(viewModel: TelemetryViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val snapshots by viewModel.recentSnapshots.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val accents = LocalTelemetryAccents.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.recheckPrivilege()
    }

    LaunchedEffect(uiState.statusSnackbar) {
        uiState.statusSnackbar?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    val destinations = remember {
        listOf(
            TopLevelDestination(
                route = OverviewRoute,
                labelRes = R.string.nav_overview,
                selectedIcon = Icons.Rounded.Dashboard,
                unselectedIcon = Icons.Outlined.Dashboard,
                testTag = "nav_overview"
            ),
            TopLevelDestination(
                route = BatteryRoute,
                labelRes = R.string.nav_battery,
                selectedIcon = Icons.Rounded.BatteryStd,
                unselectedIcon = Icons.Outlined.BatteryStd,
                testTag = "nav_battery"
            ),
            TopLevelDestination(
                route = MemoryRoute,
                labelRes = R.string.nav_memory,
                selectedIcon = Icons.Rounded.Memory,
                unselectedIcon = Icons.Outlined.Memory,
                testTag = "nav_memory"
            ),
            TopLevelDestination(
                route = AppsRoute,
                labelRes = R.string.nav_apps,
                selectedIcon = Icons.Rounded.Apps,
                unselectedIcon = Icons.Outlined.Apps,
                testTag = "nav_apps"
            ),
            TopLevelDestination(
                route = ToolsRoute,
                labelRes = R.string.nav_tools,
                selectedIcon = Icons.Rounded.Build,
                unselectedIcon = Icons.Outlined.Build,
                testTag = "nav_tools"
            )
        )
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val isTopLevel = currentDest == null ||
        currentDest.hasRoute<OverviewRoute>() ||
        currentDest.hasRoute<BatteryRoute>() ||
        currentDest.hasRoute<MemoryRoute>() ||
        currentDest.hasRoute<AppsRoute>() ||
        currentDest.hasRoute<ToolsRoute>()

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openShizuku: () -> Unit = { openShizukuApp(context) }
    val installShizuku: () -> Unit = { openShizukuStoreOrWebsite(context) }
    val openAppSettings: (String) -> Unit = { pkg -> openPackageSettings(context, pkg) }
    val launchPackage: (String) -> Unit = { pkg ->
        val launched = launchInstalledPackage(context, pkg)
        if (!launched) {
            viewModel.showMessage("No launchable activity for $pkg")
        }
    }
    val copyPackageName: (String) -> Unit = { pkg ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Package Name", pkg))
        viewModel.showMessage("Copied $pkg")
    }
    val shareText: (String, String) -> Unit = { subject, body ->
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        context.startActivity(Intent.createChooser(intent, subject))
    }
    val shareDiagnostics: () -> Unit = {
        shareText("SageDevTools Telemetry Report", viewModel.buildExportDiagnosticsText())
    }

    // Global Per-App Background & Wakelock Restrictions Modal Sheet
    if (uiState.isLoadingPowerPolicy || uiState.powerControlPolicy != null || uiState.powerPolicyError != null) {
        AppPowerControlSheet(
            policy = uiState.powerControlPolicy,
            isLoading = uiState.isLoadingPowerPolicy,
            isMutating = uiState.isMutatingPowerPolicy,
            error = uiState.powerPolicyError,
            onDismiss = viewModel::dismissPowerPolicySheet,
            onSelectBucket = viewModel::updateStandbyBucket,
            onToggleRunInBackground = viewModel::toggleRunInBackground,
            onToggleWakeLock = viewModel::toggleWakeLockOp,
            onToggleDozeWhitelist = viewModel::toggleDozeWhitelist
        )
    }

    val privSubtitle = when (val p = uiState.privilegeState) {
        is PrivilegeState.Connected -> {
            if (p.engine == ActivePrivilegeEngine.DIRECT_ROOT) "DIRECT ROOT · UID 0"
            else "SHIZUKU · ${p.engineLabel.removePrefix("SHIZUKU · ")}"
        }
        is PrivilegeState.Connecting -> "CONNECTING ENGINE…"
        else -> "LIVE HARDWARE TELEMETRY"
    }
    val privColor = when (val p = uiState.privilegeState) {
        is PrivilegeState.Connected -> {
            if (p.engine == ActivePrivilegeEngine.DIRECT_ROOT) accents.violet else accents.emerald
        }
        else -> accents.cyan
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                if (isTopLevel) {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = privSubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = privColor
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { viewModel.refreshAll() },
                                modifier = Modifier.testTag("top_refresh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_refresh),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                }
            },
            bottomBar = {
                if (isTopLevel && !useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        destinations.forEach { dest ->
                            val selected = isRouteSelected(dest.route, currentDest)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTopLevel && useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        destinations.forEach { dest ->
                            val selected = isRouteSelected(dest.route, currentDest)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = OverviewRoute,
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = 840.dp)
                    ) {
                        composable<OverviewRoute> {
                            OverviewScreen(
                                uiState = uiState,
                                snapshots = snapshots,
                                preferences = preferences,
                                onSelectPrivilegeMode = viewModel::setPrivilegeMode,
                                onGrantRoot = viewModel::requestRootAccess,
                                onGrantShizuku = viewModel::requestShizukuPermission,
                                onOpenShizuku = openShizuku,
                                onInstallShizuku = installShizuku,
                                onRetryPrivilege = viewModel::recheckPrivilege,
                                onNavigateToBattery = { navigateTopLevel(BatteryRoute) },
                                onNavigateToMemory = { navigateTopLevel(MemoryRoute) },
                                onNavigateToCpuThermal = { navController.navigate(CpuThermalRoute) },
                                onNavigateToLogcat = { navController.navigate(LogcatRoute(null)) }
                            )
                        }

                        composable<BatteryRoute> {
                            BatteryScreen(
                                uiState = uiState,
                                preferences = preferences,
                                onRefresh = viewModel::refreshBatteryReport,
                                onGrantRoot = viewModel::requestRootAccess,
                                onGrantShizuku = viewModel::requestShizukuPermission,
                                onOpenShizuku = openShizuku,
                                onInstallShizuku = installShizuku,
                                onRetryPrivilege = viewModel::recheckPrivilege,
                                onAppClick = { uid ->
                                    navController.navigate(AppBatteryDetailRoute(uid))
                                }
                            )
                        }

                        composable<MemoryRoute> {
                            MemoryScreen(
                                uiState = uiState,
                                preferences = preferences,
                                onRefresh = viewModel::refreshMemoryReport,
                                onGrantRoot = viewModel::requestRootAccess,
                                onGrantShizuku = viewModel::requestShizukuPermission,
                                onOpenShizuku = openShizuku,
                                onInstallShizuku = installShizuku,
                                onRetryPrivilege = viewModel::recheckPrivilege,
                                onAppClick = { pkg ->
                                    navController.navigate(AppMemoryDetailRoute(pkg))
                                }
                            )
                        }

                        composable<AppsRoute> {
                            AppsScreen(
                                uiState = uiState,
                                onRefresh = viewModel::refreshInstalledAppsReport,
                                onGrantRoot = viewModel::requestRootAccess,
                                onGrantShizuku = viewModel::requestShizukuPermission,
                                onOpenShizuku = openShizuku,
                                onInstallShizuku = installShizuku,
                                onRetryPrivilege = viewModel::recheckPrivilege,
                                onKillApp = viewModel::forceStopPackage,
                                onClearCache = viewModel::clearPackageCache,
                                onClearData = viewModel::clearPackageData,
                                onToggleEnabled = viewModel::setPackageEnabled,
                                onBatchKill = viewModel::batchKillPackages,
                                onBatchClearCache = viewModel::batchClearCachePackages,
                                onTrimAllCaches = viewModel::trimAllAppCaches,
                                onInspectRam = { pkg ->
                                    navController.navigate(AppMemoryDetailRoute(pkg))
                                },
                                onOpenPowerControls = viewModel::loadAppPowerPolicy,
                                onOpenLogcat = { pkg ->
                                    navController.navigate(LogcatRoute(pkg))
                                },
                                onLaunchApp = launchPackage,
                                onOpenAppSettings = openAppSettings,
                                onCopyPackageName = copyPackageName
                            )
                        }

                        composable<ToolsRoute> {
                            ToolsScreen(
                                uiState = uiState,
                                preferences = preferences,
                                onSelectPrivilegeMode = viewModel::setPrivilegeMode,
                                onGrantRoot = viewModel::requestRootAccess,
                                onGrantShizuku = viewModel::requestShizukuPermission,
                                onOpenShizuku = openShizuku,
                                onInstallShizuku = installShizuku,
                                onRetryPrivilege = viewModel::recheckPrivilege,
                                onOpenCpuThermal = { navController.navigate(CpuThermalRoute) },
                                onOpenLogcat = { navController.navigate(LogcatRoute(null)) },
                                onSetForceDoze = viewModel::setForceDoze,
                                onSetAnimationScale = viewModel::setAnimationScale,
                                onDropKernelCaches = viewModel::dropKernelPageCaches,
                                onResetBatteryStats = viewModel::resetBatteryStats,
                                onExportReport = shareDiagnostics,
                                onClearHistory = viewModel::clearLocalHistory,
                                onSetPollInterval = viewModel::setPollInterval,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetShowSystem = viewModel::setShowSystemProcesses,
                                onSetUseFahrenheit = viewModel::setUseFahrenheit
                            )
                        }

                        composable<AppBatteryDetailRoute> { entry ->
                            val route = entry.toRoute<AppBatteryDetailRoute>()
                            AppBatteryDetailScreen(
                                uid = route.uid,
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onOpenAppSettings = openAppSettings,
                                onOpenPowerControls = viewModel::loadAppPowerPolicy,
                                onForceStop = viewModel::forceStopPackage
                            )
                        }

                        composable<AppMemoryDetailRoute> { entry ->
                            val route = entry.toRoute<AppMemoryDetailRoute>()
                            AppMemoryDetailScreen(
                                packageName = route.packageName,
                                uiState = uiState,
                                onLoadDetail = viewModel::loadAppDeepMemory,
                                onBack = { navController.popBackStack() },
                                onOpenAppSettings = openAppSettings,
                                onForceStop = viewModel::forceStopPackage
                            )
                        }

                        composable<CpuThermalRoute> {
                            CpuThermalScreen(
                                snapshot = uiState.cpuThermalSnapshot,
                                privilegeState = uiState.privilegeState,
                                useFahrenheit = preferences.useFahrenheit,
                                onStartPolling = viewModel::startCpuThermalPolling,
                                onStopPolling = viewModel::stopCpuThermalPolling,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<LogcatRoute> { entry ->
                            val route = entry.toRoute<LogcatRoute>()
                            LogcatScreen(
                                initialPackageFilter = route.packageName,
                                privilegeState = uiState.privilegeState,
                                logcatEntries = uiState.logcatEntries,
                                isStreaming = uiState.isLogcatStreaming,
                                isPaused = uiState.isLogcatPaused,
                                activePackageFilter = uiState.logcatPackageFilter,
                                resolvedPid = uiState.logcatResolvedPid,
                                recentCrashes = uiState.recentCrashes,
                                isLoadingCrashes = uiState.isLoadingCrashes,
                                crashesError = uiState.crashesError,
                                kernelDmesgLines = uiState.kernelDmesgLines,
                                isLoadingDmesg = uiState.isLoadingDmesg,
                                dmesgError = uiState.dmesgError,
                                onStartLogcat = viewModel::startLogcatStream,
                                onStopLogcat = viewModel::stopLogcatStream,
                                onTogglePause = viewModel::toggleLogcatPause,
                                onClearLogcat = viewModel::clearLogcatBuffer,
                                onRefreshCrashes = viewModel::refreshCrashes,
                                onRefreshDmesg = viewModel::refreshKernelDmesg,
                                onShareLogs = { payload ->
                                    if (payload.isBlank()) {
                                        viewModel.showMessage("No log lines to share.")
                                    } else {
                                        shareText("SageDevTools Logcat Export", payload)
                                    }
                                },
                                onGrantRootClick = viewModel::requestRootAccess,
                                onGrantShizukuClick = viewModel::requestShizukuPermission,
                                onOpenShizukuClick = openShizuku,
                                onInstallShizukuClick = installShizuku,
                                onRetryPrivilegeClick = viewModel::recheckPrivilege,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun isRouteSelected(route: Any, currentDest: androidx.navigation.NavDestination?): Boolean {
    return when (route) {
        OverviewRoute -> currentDest?.hasRoute<OverviewRoute>() == true
        BatteryRoute -> currentDest?.hasRoute<BatteryRoute>() == true
        MemoryRoute -> currentDest?.hasRoute<MemoryRoute>() == true
        AppsRoute -> currentDest?.hasRoute<AppsRoute>() == true
        ToolsRoute -> currentDest?.hasRoute<ToolsRoute>() == true
        else -> false
    }
}

private fun openShizukuApp(context: Context) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
    } else {
        openShizukuStoreOrWebsite(context)
    }
}

private fun openShizukuStoreOrWebsite(context: Context) {
    val uri = Uri.parse("https://shizuku.rikka.app/")
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun openPackageSettings(context: Context, packageName: String) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun launchInstalledPackage(context: Context, packageName: String): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
