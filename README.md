# SageDevTools — Root & Shizuku Battery, Wakelock, RAM, CPU, Logcat & App Storage Suite

**SageDevTools** is a production-ready Material Design 3 Android developer & power-user suite supporting **both Direct Root (`su` — Magisk / KernelSU / APatch)** and **Shizuku (No-Root Wireless Debugging / ADB)**. It delivers deep, real-time battery, partial/kernel wakelock, deep sleep, doze, RAM, CPU frequency & thermal, live Logcat/crash/`dmesg`, background power restriction, and full installed-app storage inspection directly from Android system services — with zero placeholder or mock data.

## Download APK

- Direct APK: [**SageDevTools.apk**](./SageDevTools.apk) (also available at [`releases/SageDevTools.apk`](./releases/SageDevTools.apk))

---

## Key Features

### Dual Privileged Engine (Direct Root `su` + Shizuku)
- Switch seamlessly between **Auto**, **Shizuku**, and **Root (su)** right from the Overview or Tools tab.
- **Direct Root (`su`, UID 0):** Works natively with Magisk, KernelSU, and APatch — no Shizuku required. Passively detects `su` without unsolicited popups and unlocks root-only features like **Kernel `dmesg` ring buffer** and **Drop Kernel Page Caches (`drop_caches`)**.
- **Shizuku (`UserService` + AIDL):** Full non-root support via Wireless Debugging or ADB using `ParcelFileDescriptor` streaming pipes past Binder transaction limits.

### Live Hardware Vitals (Available Immediately Without Root or Shizuku)
- **Battery & Power Flow:** Live charge percentage, charging/discharging state, plug source (AC Fast, USB, Wireless, Dock), instantaneous & average current (mA), voltage (mV), real-time power draw (W), battery temperature (°C / °F), battery health, technology, charge counter (mAh), and cycle count (Android 14+).
- **Kernel Sleep & Uptime:** Real `SystemClock.elapsedRealtime()` vs `SystemClock.uptimeMillis()` deep sleep vs awake duration and percentage.
- **System Memory Pressure:** Real-time RAM usage from `ActivityManager.MemoryInfo` and `/proc/meminfo` (Total, Available, Buffers, Page Cache, Swap/ZRAM, Kernel Slab, Dirty pages, Page Tables, Kernel Stack).
- **Persistent Telemetry Timeline:** Local Room database records live hardware snapshots on your chosen polling interval (`3s`, `5s`, `15s`, `30s`, or Manual) and renders sparkline charts for Power (W), RAM (%), Current (mA), and Temperature.

### Privileged Telemetry, Diagnostics & Control
- **Full App Storage & Batch Package Manager (`Apps` Tab):**
  - Lists every installed user and system app with its display label and true package ID (e.g., `org.videolan.vlc`), UID, version, running RAM footprint, and disabled/system badges.
  - Queries live **App Size**, **Data Size**, **Cache Size**, and **Total Size**, sortable ascending or descending.
  - **Batch Select Mode:** Multi-select apps to **Kill Selected** or **Clear Cache Selected** in a single batch with live progress and reclaimable cache total.
  - Per-app controls: **Kill**, **Clear Cache**, **Clear Data**, **Disable / Enable**, **Power Controls**, **Live Logcat**, **Deep RAM**, **Launch**, **Copy Package ID**, and **App Info**, plus global **Trim Caches**.
- **Per-App Background & Wakelock Restrictions Engine:**
  - Adjust live **App Standby Bucket** (`Active`, `Working Set`, `Frequent`, `Rare`, `Restricted`) via `am set-standby-bucket`.
  - Toggle `RUN_ANY_IN_BACKGROUND` and `WAKE_LOCK` AppOps (`allow` / `ignore`) and **Doze Whitelist** directly from Battery Detail or Apps cards.
- **Live CPU Frequencies, Load & Thermal Lab:**
  - Lifecycle-aware 1.5s live monitor showing per-core CPU frequency & `/proc/stat` delta load bars, 1-minute load average, hardware thermal zones & throttling state (`dumpsys thermalservice`), and top live CPU processes (`dumpsys cpuinfo`).
- **Live Logcat, Crash/ANR & Kernel `dmesg` Inspector:**
  - Real-time streaming `logcat -v threadtime` with 1,000-line ring buffer, severity filters (`V`/`D`/`I`/`W`/`E`), keyword & per-app PID filtering, Pause/Resume, Clear, and Share.
  - **Crashes & ANRs** sub-tab (`dumpsys dropbox`) and **Root-Only Kernel `dmesg`** sub-tab.
- **Battery Discharge Curve, Deep Sleep, Wakelocks & RAM Profiler:**
  - Interactive Battery Discharge & Wake State timeline curve (`dumpsys batterystats`), Screen-On Time (SoT), Deep Sleep vs Awake (Screen Off), Light/Deep Doze, Partial & Kernel Wakelocks, Wakeup Alarms, Live Active Wakelocks (`dumpsys power`), and per-app PSS/RSS/Swap/Heap/Binder RAM profiling (`dumpsys meminfo` + `dumpsys procstats`).
- **System & Root Quick Controls (`Tools` Tab):**
  - **Force Deep Doze** (`dumpsys deviceidle force-idle` / `unforce`), **System Animation Scale Presets** (`0x`, `0.5x`, `1x`, `1.5x`), **Root-Only Drop Kernel Page Caches** (`sync && echo 3 > /proc/sys/vm/drop_caches`), reset battery stats baseline, and export full diagnostic reports.

---

## Activation Guide

### Rooted Devices (Magisk / KernelSU / APatch)
1. Open **SageDevTools** and choose **Auto** or **Root (su)** in the privilege banner.
2. Tap **Grant Root** and approve the superuser prompt for UID 0 access.

### Non-Root Devices (Shizuku)
1. Install **Shizuku** on your Android device (Android 11+ supports Wireless Debugging without a PC).
2. Enable **Developer Options → Wireless Debugging**, pair in Shizuku, and tap **Start**.
3. Return to **SageDevTools** and tap **Grant Shizuku Access**.

---

## Building From Source

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```
