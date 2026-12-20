package com.example.shizuku

import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.Executors
import kotlin.system.exitProcess

/**
 * Privileged service instantiated inside Shizuku's process (UID 2000 ADB shell or UID 0 root)
 * via Shizuku.bindUserService. Uses ParcelFileDescriptor pipes to stream large dumpsys outputs
 * safely past the 1 MB Binder transaction limit.
 */
@Keep
class PrivilegedTelemetryService : IPrivilegedTelemetryService.Stub() {

    private val ioExecutor = Executors.newCachedThreadPool()

    override fun destroy() {
        ioExecutor.shutdownNow()
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun executeCommandStream(command: Array<out String>?): ParcelFileDescriptor? {
        if (command.isNullOrEmpty() || !isAllowedCommand(command)) {
            return null
        }
        val pipe = ParcelFileDescriptor.createPipe()
        val readFd = pipe[0]
        val writeFd = pipe[1]

        ioExecutor.execute {
            var process: java.lang.Process? = null
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writeFd).use { out ->
                    process = ProcessBuilder(*command)
                        .redirectErrorStream(true)
                        .start()
                    process.inputStream.use { input ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                    process.waitFor()
                }
            } catch (_: Throwable) {
                try {
                    writeFd.close()
                } catch (_: Throwable) {
                }
            } finally {
                process?.destroy()
            }
        }
        return readFd
    }

    override fun executeCommand(command: Array<out String>?): String {
        if (command.isNullOrEmpty() || !isAllowedCommand(command)) {
            return ""
        }
        var process: java.lang.Process? = null
        return try {
            process = ProcessBuilder(*command)
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                val buffer = CharArray(8192)
                var read: Int
                while (reader.read(buffer).also { read = it } != -1) {
                    output.append(buffer, 0, read)
                    if (output.length > 512 * 1024) break
                }
            }
            process.waitFor()
            output.toString()
        } catch (e: Throwable) {
            "ERROR: ${e.message}"
        } finally {
            process?.destroy()
        }
    }

    private fun isAllowedCommand(command: Array<out String>): Boolean {
        val bin = command[0]
        return when (bin) {
            "dumpsys" -> {
                val service = command.getOrNull(1) ?: return false
                service in setOf("batterystats", "meminfo", "power", "battery", "alarm", "procstats", "deviceidle")
            }
            "pm" -> command.getOrNull(1) == "list" && command.getOrNull(2) == "packages"
            "am" -> command.getOrNull(1) == "force-stop" && command.size == 3
            "cat" -> command.getOrNull(1) in setOf("/proc/meminfo", "/proc/uptime", "/proc/stat", "/proc/loadavg")
            "getprop" -> command.size <= 2
            else -> false
        }
    }
}
