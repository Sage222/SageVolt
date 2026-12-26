package com.example.shizuku

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

sealed interface RootStatus {
    data object Unavailable : RootStatus
    data object AvailableNotGranted : RootStatus
    data object Checking : RootStatus
    data class Granted(val uid: Int = 0, val suVersion: String = "su") : RootStatus
    data class Denied(val message: String = "Root access denied") : RootStatus
}

/**
 * Direct Root (`su`) backend supporting Magisk, KernelSU, APatch, and standard su binaries.
 * Passively checks binary availability without triggering unsolicited superuser prompts;
 * only invokes `su` when the user explicitly selects Root mode or taps Grant Root Access.
 */
class DirectRootManager {

    private val safePkgRegex = Regex("""^[a-zA-Z0-9._]+$""")

    private val knownSuPaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/vendor/bin/su",
        "/product/bin/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su",
        "/data/adb/magisk/su"
    )

    private val _status = MutableStateFlow<RootStatus>(
        if (hasSuBinary()) RootStatus.AvailableNotGranted else RootStatus.Unavailable
    )
    val status: StateFlow<RootStatus> = _status.asStateFlow()

    val isGranted: Boolean get() = _status.value is RootStatus.Granted

    fun detectPassiveAvailability(): RootStatus {
        val current = _status.value
        if (current is RootStatus.Granted) return current
        return if (hasSuBinary()) RootStatus.AvailableNotGranted else RootStatus.Unavailable
    }

    fun hasSuBinary(): Boolean {
        if (knownSuPaths.any { path -> runCatching { File(path).exists() }.getOrDefault(false) }) {
            return true
        }
        val pathEnv = System.getenv("PATH").orEmpty()
        return pathEnv.split(':').any { dir ->
            dir.isNotBlank() && runCatching { File(dir, "su").exists() }.getOrDefault(false)
        }
    }

    fun refreshPassive() {
        if (_status.value !is RootStatus.Granted) {
            _status.value = if (hasSuBinary()) RootStatus.AvailableNotGranted else RootStatus.Unavailable
        }
    }

    suspend fun requestRootAccess(): Boolean = withContext(Dispatchers.IO) {
        _status.value = RootStatus.Checking
        val idResult = executeRawSu("id", timeoutMs = 15_000L)
        if (idResult.success && idResult.output.contains("uid=0")) {
            val verRes = executeRawSu("su -v 2>/dev/null || echo su", timeoutMs = 4_000L)
            val version = verRes.output.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { "su" }
            _status.value = RootStatus.Granted(uid = 0, suVersion = version)
            true
        } else {
            val binaryExists = hasSuBinary()
            _status.value = if (!binaryExists) {
                RootStatus.Unavailable
            } else {
                RootStatus.Denied(
                    idResult.error ?: "Superuser permission was denied or su timed out."
                )
            }
            false
        }
    }

    suspend fun runCommand(vararg command: String, timeoutMs: Long = 20_000L): CommandExecutionResult =
        withContext(Dispatchers.IO) {
            if (!isGranted) {
                return@withContext CommandExecutionResult("", false, "Root access is not granted.")
            }
            if (command.isEmpty()) {
                return@withContext CommandExecutionResult("", false, "Empty command.")
            }
            val escaped = command.joinToString(" ") { shellQuote(it) }
            executeRawSu(escaped, timeoutMs)
        }

    suspend fun runShellScript(script: String, timeoutMs: Long = 20_000L): CommandExecutionResult =
        withContext(Dispatchers.IO) {
            if (!isGranted) {
                return@withContext CommandExecutionResult("", false, "Root access is not granted.")
            }
            executeRawSu(script, timeoutMs)
        }

    suspend fun clearPackageCache(packageName: String): CommandExecutionResult = withContext(Dispatchers.IO) {
        if (!isGranted) {
            return@withContext CommandExecutionResult("", false, "Root access is not granted.")
        }
        if (!safePkgRegex.matches(packageName)) {
            return@withContext CommandExecutionResult("", false, "Invalid package name.")
        }
        val script = buildString {
            append("pm clear --cache-only ").append(packageName).append(" 2>/dev/null; ")
            append("rm -rf /data/user/0/").append(packageName).append("/cache/* ")
            append("/data/user/0/").append(packageName).append("/code_cache/* ")
            append("/storage/emulated/0/Android/data/").append(packageName).append("/cache/* 2>/dev/null; ")
            append("echo OK")
        }
        val res = executeRawSu(script, timeoutMs = 15_000L)
        if (res.success && res.output.contains("OK")) {
            CommandExecutionResult("OK:root-cache-clear", true)
        } else {
            CommandExecutionResult(res.output, false, res.error ?: "Root cache clear failed")
        }
    }

    /**
     * Queries exact live single-package storage sizes (app/data/cache) directly as root via `du -sb`/`du -sk`.
     */
    suspend fun querySinglePackageSizesRoot(packageName: String, apkPath: String): String =
        withContext(Dispatchers.IO) {
            if (!isGranted || !safePkgRegex.matches(packageName)) return@withContext ""
            val apkDir = apkPath.substringBeforeLast('/', "")
            val appCmd = if (apkDir.startsWith("/data/app/") || apkDir.startsWith("/system/") || apkDir.startsWith("/product/") || apkDir.startsWith("/vendor/")) {
                "du -sk ${shellQuote(apkDir)} 2>/dev/null | cut -f1"
            } else {
                "echo 0"
            }
            val script = """
                APP_KB=$($appCmd)
                DATA_TOTAL_KB=$(du -sk /data/user/0/$packageName 2>/dev/null | cut -f1)
                CACHE_INT_KB=$(du -sk /data/user/0/$packageName/cache 2>/dev/null | cut -f1)
                CODE_CACHE_KB=$(du -sk /data/user/0/$packageName/code_cache 2>/dev/null | cut -f1)
                CACHE_EXT_KB=$(du -sk /storage/emulated/0/Android/data/$packageName/cache 2>/dev/null | cut -f1)
                APP_B=$(( ${'$'}{APP_KB:-0} * 1024 ))
                CACHE_KB=$(( ${'$'}{CACHE_INT_KB:-0} + ${'$'}{CODE_CACHE_KB:-0} + ${'$'}{CACHE_EXT_KB:-0} ))
                DATA_PURE_KB=$(( ${'$'}{DATA_TOTAL_KB:-0} - ${'$'}{CACHE_INT_KB:-0} - ${'$'}{CODE_CACHE_KB:-0} ))
                if [ "${'$'}DATA_PURE_KB" -lt 0 ]; then DATA_PURE_KB=0; fi
                DATA_B=$(( ${'$'}DATA_PURE_KB * 1024 ))
                CACHE_B=$(( ${'$'}CACHE_KB * 1024 ))
                echo "$packageName|${'$'}APP_B|${'$'}DATA_B|${'$'}CACHE_B"
            """.trimIndent()
            val res = executeRawSu(script, timeoutMs = 8_000L)
            if (res.success) res.output else ""
        }

    suspend fun dropKernelPageCaches(): CommandExecutionResult = withContext(Dispatchers.IO) {
        if (!isGranted) {
            return@withContext CommandExecutionResult("", false, "Root access is required to drop kernel caches.")
        }
        val res = executeRawSu("sync && echo 3 > /proc/sys/vm/drop_caches && echo OK", timeoutMs = 10_000L)
        if (res.success && res.output.contains("OK")) {
            CommandExecutionResult("OK", true)
        } else {
            CommandExecutionResult(res.output, false, res.error ?: "Failed to drop kernel page caches")
        }
    }

    fun streamLogcat(pidFilter: Int? = null): Flow<String> = callbackFlow {
        var process: Process? = null
        try {
            val cmd = if (pidFilter != null && pidFilter > 0) {
                "logcat -v threadtime -T 250 --pid=$pidFilter"
            } else {
                "logcat -v threadtime -T 250"
            }
            process = ProcessBuilder("su", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            BufferedReader(InputStreamReader(process.inputStream), 16 * 1024).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    trySend(line)
                }
            }
        } catch (_: Throwable) {
            // Stream closed or interrupted
        } finally {
            process?.destroy()
        }
        awaitClose {
            runCatching { process?.destroy() }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun executeRawSu(shellCommand: String, timeoutMs: Long): CommandExecutionResult {
        val result = withTimeoutOrNull(timeoutMs) {
            var process: Process? = null
            try {
                process = ProcessBuilder("su", "-c", shellCommand)
                    .redirectErrorStream(true)
                    .start()
                val sb = StringBuilder(32 * 1024)
                BufferedReader(InputStreamReader(process.inputStream), 32 * 1024).use { reader ->
                    val buffer = CharArray(16 * 1024)
                    var read: Int
                    while (reader.read(buffer).also { read = it } != -1) {
                        sb.append(buffer, 0, read)
                    }
                }
                val exitCode = process.waitFor()
                CommandExecutionResult(
                    output = sb.toString(),
                    success = exitCode == 0 || sb.isNotEmpty(),
                    error = if (exitCode != 0 && sb.isBlank()) "su exited with code $exitCode" else null
                )
            } catch (e: Throwable) {
                CommandExecutionResult("", false, e.message ?: "su execution failed")
            } finally {
                process?.destroy()
            }
        }
        return result ?: CommandExecutionResult("", false, "Root command timed out after ${timeoutMs}ms")
    }

    private fun shellQuote(arg: String): String {
        if (arg.isEmpty()) return "''"
        if (arg.all { it.isLetterOrDigit() || it in "._-/:=@+," }) return arg
        return "'" + arg.replace("'", "'\\''") + "'"
    }
}
