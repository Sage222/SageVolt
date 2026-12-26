package com.example.shizuku

import android.annotation.SuppressLint
import android.app.usage.StorageStats
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.Executors
import kotlin.system.exitProcess

/**
 * Privileged service instantiated inside Shizuku's process (UID 2000 ADB shell or UID 0 root)
 * via Shizuku.bindUserService. Uses ParcelFileDescriptor pipes to stream large dumpsys outputs
 * and live IStorageStatsManager queries safely past the 1 MB Binder transaction limit.
 */
@Keep
class PrivilegedTelemetryService : IPrivilegedTelemetryService.Stub() {

    private val ioExecutor = Executors.newCachedThreadPool()
    private val safePkgRegex = Regex("""^[a-zA-Z0-9._]+$""")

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

    /**
     * Queries live StorageStats (appBytes, dataBytes, cacheBytes) via IStorageStatsManager
     * directly from Android's StorageStatsService (UID 2000 shell / UID 0 root) and streams
     * `packageName|appBytes|pureDataBytes|cacheBytes` lines over a ParcelFileDescriptor pipe.
     */
    @SuppressLint("PrivateApi")
    override fun queryAllPackageStorageStats(packages: Array<out String>?): ParcelFileDescriptor? {
        if (packages == null) return null
        val pipe = ParcelFileDescriptor.createPipe()
        val readFd = pipe[0]
        val writeFd = pipe[1]

        ioExecutor.execute {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writeFd).use { out ->
                    BufferedWriter(OutputStreamWriter(out), 32 * 1024).use { writer ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            val smClass = Class.forName("android.os.ServiceManager")
                            val getService = smClass.getMethod("getService", String::class.java)
                            val binder = getService.invoke(null, "storagestats") as? IBinder
                            if (binder != null) {
                                val stubClass = Class.forName("android.app.usage.IStorageStatsManager\$Stub")
                                val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
                                val storageStatsManager = asInterface.invoke(null, binder)
                                val queryMethod = storageStatsManager.javaClass.getMethod(
                                    "queryStatsForPackage",
                                    String::class.java,
                                    String::class.java,
                                    Int::class.javaPrimitiveType,
                                    String::class.java
                                )
                                val callingPkg = if (Process.myUid() == 0) "android" else "com.android.shell"
                                for (pkg in packages) {
                                    if (!safePkgRegex.matches(pkg)) continue
                                    try {
                                        val stats = queryMethod.invoke(
                                            storageStatsManager,
                                            null, // internal primary storage UUID
                                            pkg,
                                            0,
                                            callingPkg
                                        ) as? StorageStats
                                        if (stats != null) {
                                            val appBytes = stats.appBytes.coerceAtLeast(0L)
                                            val cacheBytes = stats.cacheBytes.coerceAtLeast(0L)
                                            // Android StorageStats.dataBytes includes cacheBytes
                                            val pureDataBytes = (stats.dataBytes - cacheBytes).coerceAtLeast(0L)
                                            writer.write("$pkg|$appBytes|$pureDataBytes|$cacheBytes\n")
                                        }
                                    } catch (_: Throwable) {
                                        // Skip unreadable/uninstalled package
                                    }
                                }
                            }
                        }
                        writer.flush()
                    }
                }
            } catch (_: Throwable) {
                try {
                    writeFd.close()
                } catch (_: Throwable) {
                }
            }
        }
        return readFd
    }

    /**
     * Clears internal and external cache for a single package using Android 14+ `pm clear --cache-only`,
     * IPackageManager.deleteApplicationCacheFilesAsUser via Binder, and external cache cleanup.
     */
    @SuppressLint("PrivateApi")
    override fun clearPackageCache(packageName: String?): String {
        if (packageName.isNullOrBlank() || !safePkgRegex.matches(packageName)) {
            return "ERROR: Invalid package name"
        }
        var succeeded = false
        val notes = mutableListOf<String>()

        // 1. Try Android 14+ native `pm clear --cache-only <pkg>`
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                val proc = ProcessBuilder("pm", "clear", "--cache-only", packageName)
                    .redirectErrorStream(true)
                    .start()
                val out = proc.inputStream.bufferedReader().readText().trim()
                val code = proc.waitFor()
                if (code == 0 && out.contains("Success", ignoreCase = true)) {
                    succeeded = true
                    notes += "pm-cache-only"
                }
            }
        }

        // 2. Invoke IPackageManager.deleteApplicationCacheFilesAsUser(pkg, 0, null) via Binder
        runCatching {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getMethod("getService", String::class.java)
            val binder = getService.invoke(null, "package") as? IBinder
            if (binder != null) {
                val stubClass = Class.forName("android.content.pm.IPackageManager\$Stub")
                val pm = stubClass.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
                val observerClass = Class.forName("android.content.pm.IPackageDataObserver")
                val invoked = runCatching {
                    val m = pm.javaClass.getMethod(
                        "deleteApplicationCacheFilesAsUser",
                        String::class.java,
                        Int::class.javaPrimitiveType,
                        observerClass
                    )
                    m.invoke(pm, packageName, 0, null)
                    true
                }.getOrElse {
                    val m = pm.javaClass.getMethod(
                        "deleteApplicationCacheFiles",
                        String::class.java,
                        observerClass
                    )
                    m.invoke(pm, packageName, null)
                    true
                }
                if (invoked) {
                    succeeded = true
                    notes += "ipm-delete-cache"
                }
            }
        }

        // 3. Also clean external cache dir if accessible
        runCatching {
            val extCache = File("/storage/emulated/0/Android/data/$packageName/cache")
            if (extCache.exists() && extCache.isDirectory) {
                extCache.listFiles()?.forEach { it.deleteRecursively() }
                succeeded = true
                notes += "ext-cache"
            }
        }

        // 4. If running as root (UID 0), also wipe internal cache dirs directly
        if (Process.myUid() == 0) {
            runCatching {
                listOf(
                    File("/data/user/0/$packageName/cache"),
                    File("/data/user/0/$packageName/code_cache")
                ).forEach { dir ->
                    if (dir.exists() && dir.isDirectory) {
                        dir.listFiles()?.forEach { it.deleteRecursively() }
                        succeeded = true
                    }
                }
            }
        }

        return if (succeeded) "OK:${notes.joinToString(",")}" else "ERROR: Unable to clear cache for $packageName"
    }

    private fun isAllowedCommand(command: Array<out String>): Boolean {
        val bin = command[0]
        return when (bin) {
            "dumpsys" -> {
                val service = command.getOrNull(1) ?: return false
                service in setOf("batterystats", "meminfo", "power", "battery", "alarm", "procstats", "deviceidle", "diskstats")
            }
            "pm" -> when (command.getOrNull(1)) {
                "list" -> command.getOrNull(2) == "packages"
                "clear" -> {
                    val pkg = command.lastOrNull() ?: return false
                    safePkgRegex.matches(pkg) && (command.size == 3 || (command.size == 4 && command[2] == "--cache-only"))
                }
                "disable-user" -> {
                    val pkg = command.lastOrNull() ?: return false
                    safePkgRegex.matches(pkg) && command.size == 5 && command[2] == "--user" && command[3] == "0"
                }
                "enable" -> {
                    val pkg = command.getOrNull(2) ?: return false
                    safePkgRegex.matches(pkg) && command.size == 3
                }
                "trim-caches" -> command.size == 3
                else -> false
            }
            "am" -> command.getOrNull(1) == "force-stop" &&
                command.size == 3 &&
                safePkgRegex.matches(command[2])
            "cat" -> command.getOrNull(1) in setOf("/proc/meminfo", "/proc/uptime", "/proc/stat", "/proc/loadavg")
            "getprop" -> command.size <= 2
            else -> false
        }
    }
}
