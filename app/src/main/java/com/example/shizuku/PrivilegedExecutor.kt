package com.example.shizuku

import android.content.Context
import com.example.data.local.PrivilegeBackendMode
import com.example.domain.model.ActivePrivilegeEngine
import com.example.domain.model.PrivilegeState
import com.example.domain.model.ShizukuState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/**
 * Unified Dual-Backend Privileged Coordinator supporting BOTH Direct Root (`su`)
 * and Shizuku (`UserService` via AIDL) according to the user's selected PrivilegeBackendMode.
 */
class PrivilegedExecutor(context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val shizukuManager = ShizukuManager(context)
    val rootManager = DirectRootManager()

    private val _mode = MutableStateFlow(PrivilegeBackendMode.AUTO)
    val mode: StateFlow<PrivilegeBackendMode> = _mode.asStateFlow()

    private val _privilegeState = MutableStateFlow<PrivilegeState>(
        PrivilegeState.Disconnected(
            shizukuState = ShizukuState.NotRunning,
            rootAvailable = rootManager.hasSuBinary(),
            rootDenied = false,
            mode = PrivilegeBackendMode.AUTO
        )
    )
    val privilegeState: StateFlow<PrivilegeState> = _privilegeState.asStateFlow()

    init {
        scope.launch {
            combine(_mode, shizukuManager.state, rootManager.status) { mode, shizuku, root ->
                resolveUnifiedState(mode, shizuku, root)
            }.collect { resolved ->
                _privilegeState.value = resolved
            }
        }
    }

    fun start() {
        shizukuManager.startListening()
        rootManager.refreshPassive()
    }

    fun stop() {
        shizukuManager.stopListening()
        scope.cancel()
    }

    fun setMode(newMode: PrivilegeBackendMode) {
        _mode.value = newMode
        if (newMode == PrivilegeBackendMode.ROOT && !rootManager.isGranted && rootManager.hasSuBinary()) {
            scope.launch { rootManager.requestRootAccess() }
        } else {
            refreshAll()
        }
    }

    fun refreshAll() {
        shizukuManager.refreshState()
        rootManager.refreshPassive()
    }

    fun requestShizukuPermission() {
        shizukuManager.requestPermission()
    }

    suspend fun requestRootAccess(): Boolean {
        return rootManager.requestRootAccess()
    }

    private fun resolveUnifiedState(
        mode: PrivilegeBackendMode,
        shizuku: ShizukuState,
        root: RootStatus
    ): PrivilegeState {
        val rootAvailable = root !is RootStatus.Unavailable
        val rootDenied = root is RootStatus.Denied

        return when (mode) {
            PrivilegeBackendMode.ROOT -> when (root) {
                is RootStatus.Granted -> PrivilegeState.Connected(
                    engine = ActivePrivilegeEngine.DIRECT_ROOT,
                    uid = root.uid,
                    engineLabel = "DIRECT ROOT (UID 0)",
                    detailLabel = root.suVersion
                )
                is RootStatus.Checking -> PrivilegeState.Connecting("Requesting Root (su) access…")
                else -> PrivilegeState.Disconnected(
                    shizukuState = shizuku,
                    rootAvailable = rootAvailable,
                    rootDenied = rootDenied,
                    mode = mode
                )
            }

            PrivilegeBackendMode.SHIZUKU -> when (shizuku) {
                is ShizukuState.Connected -> PrivilegeState.Connected(
                    engine = ActivePrivilegeEngine.SHIZUKU,
                    uid = shizuku.uid,
                    engineLabel = "SHIZUKU · ${shizuku.modeLabel}",
                    detailLabel = "API v${shizuku.shizukuVersion}"
                )
                is ShizukuState.Binding -> PrivilegeState.Connecting("Binding Shizuku UserService…")
                else -> PrivilegeState.Disconnected(
                    shizukuState = shizuku,
                    rootAvailable = rootAvailable,
                    rootDenied = rootDenied,
                    mode = mode
                )
            }

            PrivilegeBackendMode.AUTO -> when {
                root is RootStatus.Granted -> PrivilegeState.Connected(
                    engine = ActivePrivilegeEngine.DIRECT_ROOT,
                    uid = root.uid,
                    engineLabel = "DIRECT ROOT (UID 0)",
                    detailLabel = root.suVersion
                )
                shizuku is ShizukuState.Connected -> PrivilegeState.Connected(
                    engine = ActivePrivilegeEngine.SHIZUKU,
                    uid = shizuku.uid,
                    engineLabel = "SHIZUKU · ${shizuku.modeLabel}",
                    detailLabel = "API v${shizuku.shizukuVersion}"
                )
                root is RootStatus.Checking -> PrivilegeState.Connecting("Requesting Root (su) access…")
                shizuku is ShizukuState.Binding -> PrivilegeState.Connecting("Binding Shizuku UserService…")
                else -> PrivilegeState.Disconnected(
                    shizukuState = shizuku,
                    rootAvailable = rootAvailable,
                    rootDenied = rootDenied,
                    mode = mode
                )
            }
        }
    }

    val isReady: Boolean get() = _privilegeState.value.isReady
    val isRootPrivileged: Boolean get() = _privilegeState.value.isRoot
    val activeEngine: ActivePrivilegeEngine get() = _privilegeState.value.engine

    suspend fun runCommand(vararg command: String, timeoutMs: Long = 20_000L): CommandExecutionResult {
        return when (activeEngine) {
            ActivePrivilegeEngine.DIRECT_ROOT -> rootManager.runCommand(*command, timeoutMs = timeoutMs)
            ActivePrivilegeEngine.SHIZUKU -> shizukuManager.runCommand(*command, timeoutMs = timeoutMs)
            ActivePrivilegeEngine.NONE -> CommandExecutionResult("", false, "No privileged backend connected (enable Shizuku or Root).")
        }
    }

    suspend fun queryAllPackageStorageStats(
        packages: List<String>,
        timeoutMs: Long = 25_000L
    ): CommandExecutionResult {
        return when (activeEngine) {
            ActivePrivilegeEngine.SHIZUKU -> shizukuManager.queryAllPackageStorageStats(packages, timeoutMs)
            // In Direct Root mode, repository merges dumpsys diskstats + live root single-package du
            ActivePrivilegeEngine.DIRECT_ROOT -> CommandExecutionResult("", false, "Use diskstats + root du")
            ActivePrivilegeEngine.NONE -> CommandExecutionResult("", false, "Not connected")
        }
    }

    suspend fun querySinglePackageStorageStats(packageName: String, apkPath: String): String {
        return when (activeEngine) {
            ActivePrivilegeEngine.SHIZUKU -> {
                val res = shizukuManager.queryAllPackageStorageStats(listOf(packageName), timeoutMs = 8_000L)
                if (res.success) res.output else ""
            }
            ActivePrivilegeEngine.DIRECT_ROOT -> rootManager.querySinglePackageSizesRoot(packageName, apkPath)
            ActivePrivilegeEngine.NONE -> ""
        }
    }

    suspend fun clearPackageCache(packageName: String): CommandExecutionResult {
        return when (activeEngine) {
            ActivePrivilegeEngine.DIRECT_ROOT -> rootManager.clearPackageCache(packageName)
            ActivePrivilegeEngine.SHIZUKU -> shizukuManager.clearPackageCache(packageName)
            ActivePrivilegeEngine.NONE -> CommandExecutionResult("", false, "No privileged backend connected.")
        }
    }

    suspend fun dropKernelPageCaches(): CommandExecutionResult {
        return when {
            activeEngine == ActivePrivilegeEngine.DIRECT_ROOT -> rootManager.dropKernelPageCaches()
            activeEngine == ActivePrivilegeEngine.SHIZUKU && isRootPrivileged -> {
                shizukuManager.runCommand("sh", "-c", "sync && echo 3 > /proc/sys/vm/drop_caches && echo OK", timeoutMs = 10_000L)
            }
            else -> CommandExecutionResult("", false, "Root (UID 0) access is required to drop kernel page caches.")
        }
    }

    fun streamLogcat(pidFilter: Int? = null): Flow<String> {
        return when (activeEngine) {
            ActivePrivilegeEngine.DIRECT_ROOT -> rootManager.streamLogcat(pidFilter)
            ActivePrivilegeEngine.SHIZUKU -> shizukuManager.streamLogcat(pidFilter)
            ActivePrivilegeEngine.NONE -> emptyFlow()
        }
    }
}
