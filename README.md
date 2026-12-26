# SageDevTools — Shizuku Battery, Wakelock, RAM & App Storage Profiler

**SageDevTools** is a production-ready Material Design 3 Android developer & power-user suite powered by [Shizuku](https://shizuku.rikka.app/). It delivers deep, real-time battery, partial/kernel wakelock, deep sleep, doze, RAM profiling, and full installed-app storage inspection and control directly from Android system services — with zero placeholder or mock data.

## Download APK

- Direct APK: [**SageDevTools.apk**](./SageDevTools.apk) (also available at [`releases/SageDevTools.apk`](./releases/SageDevTools.apk))

---

## Key Features

### Live Hardware Vitals (Available Immediately Without Shizuku)
- **Battery & Power Flow:** Live charge percentage, charging/discharging state, plug source (AC Fast, USB, Wireless, Dock), instantaneous & average current (mA), voltage (mV), real-time power draw (W), battery temperature (°C / °F), battery health, technology, charge counter (mAh), and cycle count (Android 14+).
- **Kernel Sleep & Uptime:** Real `SystemClock.elapsedRealtime()` vs `SystemClock.uptimeMillis()` deep sleep vs awake duration and percentage directly from the Linux kernel.
- **System Memory Pressure:** Real-time RAM usage from `ActivityManager.MemoryInfo` and `/proc/meminfo` (Total, Available, Buffers, Page Cache, Swap/ZRAM, Kernel Slab, Dirty pages, Page Tables, Kernel Stack).
- **Persistent Telemetry Timeline:** Local Room database records genuine hardware snapshots on your chosen polling interval (`3s`, `5s`, `15s`, `30s`, or Manual) and renders interactive sparkline charts for Power (W), RAM (%), Current (mA), and Temperature.

### Privileged Telemetry & Package Control via Shizuku (`UserService` + AIDL)
Once Shizuku is running and authorized, SageDevTools binds a dedicated privileged `UserService` (`PrivilegedTelemetryService`) over AIDL using `ParcelFileDescriptor` streaming pipes (preventing Binder `TransactionTooLargeException` on multi-megabyte system dumps) to unlock:

- **Full App Storage & Package Manager (`Apps` Tab):**
  - Lists every installed user and system app with its display label and true package ID (e.g., `org.videolan.vlc`), UID, version, running RAM footprint, and disabled/system badges.
  - Queries live **App Size**, **Data Size**, **Cache Size**, and **Total Size** directly via `IStorageStatsManager` (with automatic `dumpsys diskstats` and APK stat fallback).
  - Filter by **All**, **User**, **System**, **Running**, or **Disabled**, search by display name or true package ID, and sort ascending or descending by **Total Size**, **App Size**, **Data Size**, **Cache Size**, or **Name**.
  - One-tap developer actions per app: **Kill** (`am force-stop`), **Clear Cache** (live internal + external cache clear), **Clear Data** (`pm clear`, with confirmation), **Disable / Enable**, **Deep RAM**, **Launch**, **Copy Package ID**, **App Info**, plus global **Trim All Reclaimable App Caches** (`pm trim-caches`).
- **Battery Discharge & Wake Curve (`dumpsys batterystats`):** Interactive touch-scrubbing Canvas chart plotting battery percentage, voltage, temperature, Screen-On bands, screen-off Wakelock spikes, Deep Doze zones, and charging states.
- **Screen Time, Deep Sleep & Doze Analytics:** Screen-On Time (SoT), Screen-Off Time, Deep Sleep vs Awake (Screen Off) durations & ratio, Light Doze & Deep Doze durations, Screen-On and Screen-Off drain rates (`%/hr`), and Wi-Fi / Mobile Radio / GPS / Bluetooth subsystem timers.
- **Per-App Battery, Partial/Kernel Wakelocks & Wakeup Alarms:** Estimated power consumption (`mAh` and `%` share), foreground screen time, foreground service time, CPU User/System time, Wi-Fi & Mobile RX/TX network bytes, GPS/sensor/audio/video/camera usage, individual partial wakelock tags, Linux kernel wakelocks, and wakeup alarm counts.
- **Live Active Wakelocks Monitor (`dumpsys power`):** Inspect wake locks currently held in `PowerManagerService` in real time.
- **Per-App RAM & 24-Hour Memory Profiler (`dumpsys meminfo` + `dumpsys procstats`):** System RAM composition, ZRAM ratio, OOM priority bucket filters, on-demand deep per-app heap/binder/view dumps, and 24-hour Min/Avg/Max PSS & USS baselines.
- **Diagnostic Tools:** Export full diagnostic telemetry reports via Android's share sheet, reset `dumpsys batterystats` baseline, and switch between Dark Lab, Light Paper, and System themes.

---

## Shizuku Setup (No Root Required)

1. Install **Shizuku** on your Android device (Android 11+ supports Wireless Debugging without a PC).
2. Enable **Developer Options → Wireless Debugging** in Android Settings.
3. Open **Shizuku**, pair using Wireless Debugging, and tap **Start**.
4. Open **SageDevTools** and tap **Grant Shizuku Access** to start live privileged telemetry.

---

## Building From Source

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```
