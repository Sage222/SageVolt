package com.example.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.example.BuildConfig
import com.example.domain.model.ShizukuState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider
import java.io.BufferedReader
import java.io.InputStreamReader

data class CommandExecutionResult(
    val output: String,
    val success: Boolean,
    val error: String? = null
)

class ShizukuManager(private val context: Context) {

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE_SHIZUKU = 4109
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<ShizukuState>(ShizukuState.NotRunning)
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    @Volatile
    private var service: IPrivilegedTelemetryService? = null

    @Volatile
    private var isBound = false

    @Volatile
    private var isBinding = false

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, PrivilegedTelemetryService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("telemetry")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            isBinding = false
            if (binder != null && binder.pingBinder()) {
                val proxy = IPrivilegedTelemetryService.Stub.asInterface(binder)
                service = proxy
                isBound = true
                val uid = runCatching { proxy.uid }.getOrElse { Shizuku.getUid() }
                val version = runCatching { Shizuku.getVersion() }.getOrElse { -1 }
                val mode = when (uid) {
                    0 -> "ROOT (UID 0)"
                    2000 -> "ADB SHELL (UID 2000)"
                    else -> "UID $uid"
                }
                _state.value = ShizukuState.Connected(
                    uid = uid,
                    shizukuVersion = version,
                    modeLabel = mode
                )
            } else {
                service = null
                isBound = false
                refreshState()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            isBinding = false
            service = null
            isBound = false
            refreshState()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        isBinding = false
        service = null
        isBound = false
        refreshState()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    bindUserService()
                } else {
                    _state.value = ShizukuState.PermissionRequired(permanentlyDenied = false)
                }
            }
        }

    fun startListening() {
        runCatching { Shizuku.addBinderReceivedListenerSticky(binderReceivedListener) }
        runCatching { Shizuku.addBinderDeadListener(binderDeadListener) }
        runCatching { Shizuku.addRequestPermissionResultListener(permissionResultListener) }
        refreshState()
    }

    fun stopListening() {
        runCatching { Shizuku.removeBinderReceivedListener(binderReceivedListener) }
        runCatching { Shizuku.removeBinderDeadListener(binderDeadListener) }
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionResultListener) }
        unbindUserService()
    }

    fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun refreshState() {
        // Check live Shizuku/Sui binder FIRST (works for Shizuku, Sui, and forks regardless of package visibility)
        var binderAlive = isBinderAlive()
        if (!binderAlive) {
            // Proactively query our ShizukuProvider in case binder arrived before listener registration
            runCatching { ShizukuProvider.requestBinderForNonProviderProcess(context) }
            binderAlive = isBinderAlive()
        }

        if (!binderAlive) {
            service = null
            isBound = false
            isBinding = false
            _state.value = if (isShizukuInstalled()) {
                ShizukuState.NotRunning
            } else {
                ShizukuState.NotInstalled
            }
            return
        }

        if (runCatching { Shizuku.isPreV11() }.getOrDefault(false)) {
            _state.value = ShizukuState.Error("Shizuku v11 or higher is required for UserService telemetry.")
            return
        }

        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (!granted) {
            val shouldShow = runCatching { Shizuku.shouldShowRequestPermissionRationale() }.getOrDefault(false)
            _state.value = ShizukuState.PermissionRequired(permanentlyDenied = shouldShow)
            return
        }

        val currentService = service
        if (currentService != null && currentService.asBinder().pingBinder()) {
            val uid = runCatching { currentService.uid }.getOrElse { Shizuku.getUid() }
            val version = runCatching { Shizuku.getVersion() }.getOrElse { -1 }
            val mode = when (uid) {
                0 -> "ROOT (UID 0)"
                2000 -> "ADB SHELL (UID 2000)"
                else -> "UID $uid"
            }
            _state.value = ShizukuState.Connected(uid = uid, shizukuVersion = version, modeLabel = mode)
        } else {
            bindUserService()
        }
    }

    private fun isBinderAlive(): Boolean {
        return runCatching {
            Shizuku.pingBinder() || (Shizuku.getBinder()?.pingBinder() == true)
        }.getOrDefault(false)
    }

    fun requestPermission() {
        if (!isBinderAlive()) {
            refreshState()
            return
        }
        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindUserService()
            } else {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            }
        } catch (e: Throwable) {
            _state.value = ShizukuState.Error(e.message ?: "Failed to request Shizuku permission")
        }
    }

    private fun bindUserService() {
        if ((isBound && service?.asBinder()?.pingBinder() == true) || isBinding) return
        isBinding = true
        _state.value = ShizukuState.Binding
        mainHandler.post {
            try {
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
            } catch (e: Throwable) {
                isBinding = false
                _state.value = ShizukuState.Error("Unable to bind Shizuku UserService: ${e.message}")
            }
        }
    }

    private fun unbindUserService() {
        isBinding = false
        if (isBound) {
            runCatching {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            }
            isBound = false
            service = null
        }
    }

    suspend fun runCommand(vararg command: String, timeoutMs: Long = 20_000L): CommandExecutionResult =
        withContext(Dispatchers.IO) {
            val proxy = service
            if (proxy == null || !proxy.asBinder().pingBinder()) {
                return@withContext CommandExecutionResult(
                    output = "",
                    success = false,
                    error = "Shizuku telemetry service is not bound."
                )
            }
            val result = withTimeoutOrNull(timeoutMs) {
                try {
                    val pfd = proxy.executeCommandStream(command)
                        ?: return@withTimeoutOrNull CommandExecutionResult(
                            output = "",
                            success = false,
                            error = "Command rejected or stream unavailable."
                        )
                    val sb = StringBuilder(64 * 1024)
                    ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                        BufferedReader(InputStreamReader(input), 32 * 1024).use { reader ->
                            val buffer = CharArray(16 * 1024)
                            var read: Int
                            while (reader.read(buffer).also { read = it } != -1) {
                                sb.append(buffer, 0, read)
                            }
                        }
                    }
                    CommandExecutionResult(output = sb.toString(), success = true)
                } catch (e: Throwable) {
                    CommandExecutionResult(
                        output = "",
                        success = false,
                        error = e.message ?: "Shizuku IPC error"
                    )
                }
            }
            result ?: CommandExecutionResult(
                output = "",
                success = false,
                error = "Command timed out after ${timeoutMs}ms"
            )
        }

    suspend fun queryAllPackageStorageStats(
        packages: List<String>,
        timeoutMs: Long = 25_000L
    ): CommandExecutionResult = withContext(Dispatchers.IO) {
        val proxy = service
        if (proxy == null || !proxy.asBinder().pingBinder()) {
            return@withContext CommandExecutionResult("", false, "Shizuku telemetry service is not bound.")
        }
        val result = withTimeoutOrNull(timeoutMs) {
            try {
                val pfd = proxy.queryAllPackageStorageStats(packages.toTypedArray())
                    ?: return@withTimeoutOrNull CommandExecutionResult("", false, "StorageStats stream unavailable.")
                val sb = StringBuilder(64 * 1024)
                ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                    BufferedReader(InputStreamReader(input), 32 * 1024).use { reader ->
                        val buffer = CharArray(16 * 1024)
                        var read: Int
                        while (reader.read(buffer).also { read = it } != -1) {
                            sb.append(buffer, 0, read)
                        }
                    }
                }
                CommandExecutionResult(output = sb.toString(), success = true)
            } catch (e: Throwable) {
                CommandExecutionResult("", false, e.message ?: "StorageStats IPC error")
            }
        }
        result ?: CommandExecutionResult("", false, "StorageStats query timed out")
    }

    suspend fun clearPackageCache(packageName: String): CommandExecutionResult = withContext(Dispatchers.IO) {
        val proxy = service
        if (proxy == null || !proxy.asBinder().pingBinder()) {
            return@withContext CommandExecutionResult("", false, "Shizuku telemetry service is not bound.")
        }
        try {
            val response = proxy.clearPackageCache(packageName) ?: ""
            if (response.startsWith("OK")) {
                CommandExecutionResult(output = response, success = true)
            } else {
                CommandExecutionResult(output = response, success = false, error = response.removePrefix("ERROR:").trim())
            }
        } catch (e: Throwable) {
            CommandExecutionResult("", false, e.message ?: "Cache clear IPC failed")
        }
    }

    /**
     * Streams live `logcat -v threadtime` lines over a ParcelFileDescriptor pipe from Shizuku.
     * Closing the pipe on flow cancellation terminates the remote `logcat` process cleanly.
     */
    fun streamLogcat(pidFilter: Int? = null): Flow<String> = callbackFlow {
        val proxy = service
        if (proxy == null || !proxy.asBinder().pingBinder()) {
            close()
            return@callbackFlow
        }
        val cmd = if (pidFilter != null && pidFilter > 0) {
            arrayOf("logcat", "-v", "threadtime", "-T", "150", "--pid=$pidFilter")
        } else {
            arrayOf("logcat", "-v", "threadtime", "-T", "150")
        }
        var pfd: ParcelFileDescriptor? = null
        try {
            pfd = proxy.executeCommandStream(cmd)
            if (pfd != null) {
                ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                    BufferedReader(InputStreamReader(input), 16 * 1024).use { reader ->
                        while (isActive) {
                            val line = reader.readLine() ?: break
                            trySend(line)
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // Normal on cancellation / broken pipe
        } finally {
            runCatching { pfd?.close() }
        }
        awaitClose {
            runCatching { pfd?.close() }
        }
    }.flowOn(Dispatchers.IO)
}
