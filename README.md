# SENTINEL – Hidden Camera Detector

SENTINEL is a local-first, privacy-respecting Android security inspection application built with **Kotlin**, **Jetpack Compose**, **Material 3**, and native Android **Bluetooth LE**, **Wi-Fi / NSD / SSDP**, and **Camera2** APIs.

---

## Implemented Features

1. **Unified Risk Assessment Dashboard**
   - Aggregates live Bluetooth LE, Wi-Fi LAN, Visual Lens, and Infrared inspection findings into a single prioritized feed.
   - Transparent 3-tier classification:
     - **Low**: Unknown or generic device with no camera-specific heuristic indicators.
     - **Medium**: Suspicious characteristics observed (single heuristic indicator).
     - **High**: Multiple independent camera indicators observed (still requires physical verification).
   - Expandable evidence cards explain *why* each item was flagged and display observed metadata.

2. **Bluetooth LE + Classic Scanner (`BluetoothScannerManager`)**
   - Dual-mode discovery using `BluetoothLeScanner` (BLE) and `BluetoothAdapter.startDiscovery()` (Classic BR/EDR), displaying device name, MAC address (subject to Android privacy/BLE randomization), transport mode, `BluetoothClass` category, RSSI, Tx power, approximate path-loss distance, manufacturer ID/data, and advertised service UUIDs.
   - Tap-to-inspect modal for each discovered transmitter.
   - Duplicate-scan guard (`AtomicBoolean`) and full `SecurityException` / adapter-disabled / `ScanCallback` error handling.

3. **Wi-Fi AP / SoftAP + Local Network Scanner (`WifiNetworkScanner`)**
   - Scans nearby 802.11 Wi-Fi access points / standalone camera SoftAP hotspots (`WifiManager.startScan` / `scanResults`, works even when not connected to a router) and, when connected, inspects the active LAN subnet via `ConnectivityManager`, `NsdManager` (`_rtsp._tcp.`, `_onvif._tcp.`, `_http._tcp.`), SSDP multicast (`239.255.255.250:1900` with `MulticastLock` safely released in `finally`), and bounded safe TCP connect checks (`80, 443, 554, 8000, 8080, 8554, 8899, 37777`).
   - Performs **no** credential guessing, brute-forcing, or exploitation.
   - Clearly explains Android 10+ ARP/MAC restrictions and that devices on isolated guest VLANs or separate networks cannot be discovered.

4. **Visual Lens Inspection (`CameraInspectionManager`, `FrameAnalyzer` + `MagnetometerMonitor`)**
   - Live `Camera2` preview with in-session flashlight torch toggle (`CaptureRequest.FLASH_MODE_TORCH`), `1x–4x` digital zoom (`SCALER_CROP_REGION`), and `Low EV` exposure compensation toggle.
   - Dense `step=2` multi-scale YUV luminance plane analysis highlighting compact specular glints on a Compose `Canvas` overlay, plus live magnetic anomaly (µT) sweep readout via `Sensor.TYPE_MAGNETIC_FIELD` when present.
   - Guided manual inspection checklist and explicit non-proof disclaimer.

5. **Infrared (IR) Inspection**
   - Inspects `CameraCharacteristics` (hardware level, max ISO, lens facing, capabilities, IR-cut filter notes).
   - Allows switching between Rear, Front, and Monochrome/External cameras.
   - Highlights isolated point light sources and documents IR hardware limitations & false positives (TV remotes, FaceID/ToF, router LEDs).

6. **Local Scan History, Settings & Privacy Transparency**
   - Persisted locally via Jetpack DataStore Preferences (`allowBackup="false"`).
   - Zero ads, zero analytics, zero accounts, zero outbound uploads.
   - Pre-prompt rationale dialogs explain every permission before requesting it.

---

## Architecture

```
com.sentinel.detector
├── domain/
│   ├── model/         # RiskLevel, ScanSource, Findings, ScanSession, AppSettings, HardwareStatus
│   └── classifier/    # Pure Kotlin RiskClassifier heuristic engine
├── scanner/           # PermissionHelper, BluetoothScannerManager, WifiNetworkScanner, CameraInspectionManager, FrameAnalyzer
├── data/              # LocalPreferencesRepository (DataStore), SentinelRepository
└── ui/
    ├── theme/         # Dark cybersecurity Material 3 theme
    ├── components/    # Reusable cards, badges, rationale dialogs, evidence expanders
    ├── screens/       # Dashboard, Bluetooth, Wi-Fi, Lens, Infrared, History, Settings, Privacy
    └── SentinelViewModel.kt
```

---

## Setup & Build Instructions

### Prerequisites
- Java OpenJDK 17 (`JAVA_HOME=/usr/lib/jvm/java-17-openjdk`)
- Android SDK (`platforms;android-35`, `build-tools;35.0.0`, `platform-tools`)
- Gradle Wrapper (`./gradlew`, included in project)

### Build Debug APK & Run Unit Tests
```bash
cd /home/shiva-reddy/Projects/Sentinel
./gradlew testDebugUnitTest assembleDebug
```
The debug APK is generated at:
`app/build/outputs/apk/debug/app-debug.apk`

### Install on Emulator or Physical Device
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Generate a Signed Release APK
1. Create a release keystore (keep it safe and out of version control):
   ```bash
   keytool -genkey -v -keystore sentinel-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias sentinel
   ```
2. Add signing configuration in `app/build.gradle.kts` (or pass via `gradle.properties`/environment variables) inside `android { signingConfigs { create("release") { ... } } buildTypes { release { signingConfig = signingConfigs.getByName("release") } } }`.
3. Build the minified release APK (ProGuard/R8 & resource shrinking enabled):
   ```bash
   ./gradlew assembleRelease
   ```
   Output: `app/build/outputs/apk/release/app-release.apk`

---

## Known Limitations & Physical Testing Guidance

- **No Hidden Camera Guarantee**: Software heuristics cannot guarantee 100% detection of wired, offline, SD-card-only, or disguised cameras. Always perform a thorough physical inspection.
- **Android 10+ MAC Privacy**: Android restricts reading `/proc/net/arp` on API 29+, so Wi-Fi host MAC addresses and OUI vendor lookups are often unavailable on modern Android versions.
- **Network Isolation**: Guest Wi-Fi client isolation, separate VLANs, or cellular cameras cannot be seen from your local Wi-Fi subnet.
- **BLE Address Randomization**: Many BLE devices rotate MAC addresses periodically.
- **IR-Cut Filters**: Rear smartphone cameras usually filter out 850nm/940nm infrared LEDs. Test your front and rear cameras against an ordinary TV remote button in a dark room to observe your hardware's actual IR sensitivity.
- **Physical Device Testing**: Real Bluetooth LE scanning, local Wi-Fi subnet/NSD/SSDP discovery, physical LED flashlight torch, Camera2 hardware capabilities, and physical IR-filter sensitivity must be tested on a real Android phone connected over USB debugging (`adb`).
