# VoltPulse — Shizuku Battery, Wakelock & RAM Telemetry Profiler

**VoltPulse** is a production-ready Material Design 3 Android application that uses [Shizuku](https://shizuku.rikka.app/) to collect deep, real-time system and per-app battery, wakelock, deep sleep, doze, and RAM telemetry directly from Android system services — with zero placeholder or mock data.

## Download APK

- Direct APK: [**VoltPulse.apk**](./VoltPulse.apk) (also available at [`releases/VoltPulse.apk`](./releases/VoltPulse.apk))

---

## Key Features

### Live Hardware Vitals (Available Immediately Without Shizuku)
- **Battery & Power Flow:** Live charge percentage, charging/discharging state, plug source (AC Fast, USB, Wireless, Dock), instantaneous & average current (mA), voltage (mV), real-time power draw (W), battery temperature (°C / °F), battery health, technology, charge counter (mAh), and cycle count (Android 14+).
- **Kernel Sleep & Uptime:** Real `SystemClock.elapsedRealtime()` vs `SystemClock.uptimeMillis()` deep sleep vs awake duration and percentage directly from the Linux kernel.
- **System Memory Pressure:** Real-time RAM usage from `ActivityManager.MemoryInfo` and `/proc/meminfo` (Total, Available, Buffers, Page Cache, Swap/ZRAM, Kernel Slab, Dirty pages, Page Tables, Kernel Stack).
- **Persistent Telemetry Timeline:** Live Room database records genuine hardware snapshots on your chosen polling interval (`3s`, `5s`, `15s`, `30s`, or Manual) and renders interactive sparkline charts for Power (W), RAM (%), Current (mA), and Temperature.

### Privileged Telemetry via Shizuku (`UserService` + AIDL)
Once Shizuku is running and authorized, VoltPulse binds a dedicated privileged `UserService` (`PrivilegedTelemetryService`) over AIDL using `ParcelFileDescriptor` streaming pipes (preventing Binder `TransactionTooLargeException` on multi-megabyte system dumps) to unlock:

- **Battery Discharge & Wake Curve (`dumpsys batterystats`):** Interactive touch-scrubbing Canvas chart plotting battery percentage, voltage, temperature, Screen-On bands, screen-off Wakelock spikes, Deep Doze zones, and charging states.
- **Screen Time, Deep Sleep & Doze Analytics:** Screen-On Time (SoT), Screen-Off Time, Deep Sleep vs Awake (Screen Off) durations & ratio, Light Doze & Deep Doze durations, Screen-On and Screen-Off drain rates (`%/hr`), and Wi-Fi / Mobile Radio / GPS / Bluetooth subsystem timers.
- **Per-App Battery & Partial Wakelock Breakdown:** Estimated power consumption (`mAh` and `%` share), foreground screen time, foreground service time, CPU User/System time, Wi-Fi & Mobile RX/TX network bytes, GPS/sensor/audio/video/camera usage, and every individual partial wakelock tag with hold duration, acquire count, and maximum single hold time.
- **Kernel Wakelocks & Wakeup Alarms:** Full ranked list of Linux kernel wakelocks (`kwl`) and per-app wakeup alarm counts (`dumpsys batterystats` + `dumpsys alarm`).
- **Live Active Wakelocks Monitor (`dumpsys power`):** Inspect wake locks currently held in `PowerManagerService` in real time, including lock type, tag, duration, UID, PID, and package.
- **Per-App RAM & 24-Hour Memory Profiler (`dumpsys meminfo` + `dumpsys procstats`):**
  - Full system RAM composition (Active PSS, Kernel & Slab, Cached PSS/Kernel, Free, Lost RAM) and ZRAM physical vs uncompressed swap ratio.
  - Filterable by OOM priority bucket (`Foreground`, `Visible`, `Services`, `Cached`, `System`, `Persistent`, `Native`) and sortable by Total PSS, Private Dirty, RSS, or ZRAM Swap.
  - Tap any app for a deep on-demand `dumpsys meminfo <package>` dump showing Native Heap, Dalvik/ART Heap, Graphics/EGL/GL, Code (`.so`/`.dex`/`.oat`/`.apk`), Stack, Ashmem, Android object counters (`Views`, `ViewRootImpl`, `Activities`, `AppContexts`, `Assets`, `Local/Proxy Binders`, `SQLite`), and 24-hour Min/Avg/Max PSS & USS baselines.
- **Diagnostic Tools & Controls:**
  - Export full diagnostic telemetry reports via Android's share sheet.
  - Reset Android battery statistics baseline (`dumpsys batterystats --reset`) with confirmation.
  - Force-stop runaway background apps (`am force-stop <package>`) with confirmation.
  - Adaptive Material 3 layout with `NavigationBar` on phones and `NavigationRail` on tablets/foldables, plus Dark Lab, Light Paper, and System themes.

---

## Shizuku Setup (No Root Required)

1. Install **Shizuku** on your Android device (Android 11+ supports Wireless Debugging without a PC).
2. Enable **Developer Options → Wireless Debugging** in Android Settings.
3. Open **Shizuku**, pair using Wireless Debugging, and tap **Start**.
4. Open **VoltPulse** and tap **Grant Shizuku Access** to start live privileged telemetry.

---

## Architecture & Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material Design 3, Custom Compose Canvas Charts
- **Privileged IPC:** Shizuku API `13.1.5` (`Shizuku.bindUserService` + AIDL `IPrivilegedTelemetryService` with `ParcelFileDescriptor` streaming)
- **Persistence:** Room (local telemetry snapshot history) & Jetpack DataStore Preferences
- **Navigation:** Navigation Compose with `@Serializable` type-safe routes
- **Typography:** Bundled local fonts (`Space Grotesk`, `Plus Jakarta Sans`, `JetBrains Mono`)

## Building From Source

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```
