package com.sentinel.detector.domain.classifier

import com.sentinel.detector.domain.model.DetectionEvidence
import com.sentinel.detector.domain.model.IndicatorCategory
import com.sentinel.detector.domain.model.RiskLevel
import kotlin.math.pow

data class ClassificationResult(
    val riskLevel: RiskLevel,
    val confidencePercent: Int,
    val summary: String,
    val evidence: List<DetectionEvidence>
)

/**
 * Pure heuristic classification engine.
 * Evaluates independent indicator categories so no device is escalated to HIGH
 * on a single weak signal, and optical/IR findings never claim certainty alone.
 */
object RiskClassifier {

    private val cameraNameKeywords = listOf(
        "ipcam", "ip_cam", "ip-cam", "esp32-cam", "esp32cam", "esp_cam",
        "hikvision", "dahua", "reolink", "ezviz", "amcrest", "foscam",
        "wyze", "tapo", "arlo", "blink", "ringcam", "yi-cam", "yicam",
        "mini_cam", "minicam", "spycam", "hidden", "nvr", "dvr", "onvif",
        "rtsp", "webcam", "cam360", "v380", "hdcam", "wifi_cam", "wificam",
        "hdminicam", "lookcam", "hdwificam", "bcam", "ipc-", "ipc_"
    )

    private val genericCamSubstrings = listOf("cam_", "_cam", "camera")

    private val suspiciousSoftApPrefixes = listOf(
        "ipc_", "ipc-", "v380", "mv_", "hdminicam", "lookcam", "esp32",
        "esp_", "dg-", "ai_cam", "cam_", "wificam", "ipcam", "ezviz", "tapo_cam"
    )

    // Bluetooth SIG Company IDs commonly seen in DIY/IoT/IP-camera modules vs common consumer phones
    private val suspiciousBleCompanyIds: Map<Int, String> = mapOf(
        0x02E5 to "Espressif Systems (ESP32 IoT/Camera SoC)",
        0x07D0 to "Hangzhou Tuya Information Technology (Smart IoT/Cam Ecosystem)",
        0x038F to "Xiaomi / Yi IoT Ecosystem"
    )

    private val benignConsumerBleCompanyIds: Map<Int, String> = mapOf(
        0x004C to "Apple, Inc.",
        0x0006 to "Microsoft",
        0x00E0 to "Google LLC",
        0x0075 to "Samsung Electronics",
        0x012D to "Sony Corporation",
        0x009E to "Bose Corporation",
        0x0059 to "Nordic Semiconductor (Generic BLE SoC)"
    )

    // Well-known camera & IoT-camera MAC OUI prefixes (upper-case, colon-separated)
    private val cameraMacOuiVendors: Map<String, String> = mapOf(
        "C0:56:E3" to "Hikvision Digital Technology",
        "B4:A3:82" to "Hikvision Digital Technology",
        "4C:BD:8F" to "Hikvision Digital Technology",
        "3C:EF:8C" to "Dahua Technology",
        "A0:BD:1D" to "Dahua Technology",
        "E0:50:8B" to "Dahua Technology",
        "00:40:8C" to "Axis Communications",
        "AC:CC:8E" to "Axis Communications",
        "EC:71:DB" to "Reolink Innovation",
        "24:0A:C4" to "Espressif (ESP32 module)",
        "30:AE:A4" to "Espressif (ESP32 module)",
        "7C:9E:BD" to "Espressif (ESP32 module)",
        "A4:CF:12" to "Espressif (ESP32 module)",
        "2C:AA:8E" to "Wyze Labs",
        "7C:78:B2" to "Wyze Labs",
        "00:62:6E" to "Foscam Intelligent Technology",
        "9C:8E:CD" to "Amcrest Technologies"
    )

    private val cameraServiceUuidHints: Map<String, String> = mapOf(
        "00001106" to "Bluetooth Imaging / Still Image Profile UUID",
        "00001815" to "Automation IO Service UUID",
        "0000fe95" to "Xiaomi/Mijia IoT Provisioning UUID (often smart sensors/cams)",
        "0000fd50" to "Tuya Smart IoT Provisioning UUID"
    )

    private val cameraNetworkPorts: Map<Int, String> = mapOf(
        554 to "RTSP Video Streaming (554)",
        8554 to "Alternate RTSP Streaming (8554)",
        37777 to "Dahua DVR/IP Camera Protocol (37777)",
        8000 to "Hikvision / IP Camera SDK Port (8000)",
        8899 to "ONVIF Device Discovery / Control (8899)",
        1935 to "RTMP Live Video Stream (1935)"
    )

    fun resolveBleVendorName(manufacturerId: Int?): String? {
        if (manufacturerId == null) return null
        return suspiciousBleCompanyIds[manufacturerId]
            ?: benignConsumerBleCompanyIds[manufacturerId]
    }

    fun resolveMacOuiVendor(macAddress: String?): String? {
        if (macAddress.isNullOrBlank() || macAddress.length < 8) return null
        val prefix = macAddress.uppercase().take(8)
        return cameraMacOuiVendors[prefix]
    }

    fun estimateBleDistanceMeters(rssi: Int, txPower: Int?): Double? {
        if (rssi >= 0 || rssi < -115) return null
        val referenceTx = txPower?.takeIf { it in -100..20 } ?: -59
        val ratio = (referenceTx - rssi) / 22.0
        return 10.0.pow(ratio).coerceIn(0.2, 50.0)
    }

    fun classifyBluetoothDevice(
        deviceName: String?,
        macAddress: String?,
        rssi: Int,
        manufacturerId: Int?,
        serviceUuids: List<String>,
        isCameraDeviceClass: Boolean = false,
        deviceClassLabel: String? = null
    ): ClassificationResult {
        val evidence = mutableListOf<DetectionEvidence>()
        val normalizedName = deviceName?.trim()?.lowercase().orEmpty()

        // 1. Name pattern check
        val matchedKeyword = cameraNameKeywords.firstOrNull { normalizedName.contains(it) }
            ?: genericCamSubstrings.firstOrNull { normalizedName.contains(it) }
        if (matchedKeyword != null) {
            evidence += DetectionEvidence(
                ruleId = "BLE_NAME_KEYWORD",
                category = IndicatorCategory.NAME_PATTERN,
                summary = "Camera-related advertised name pattern ('$matchedKeyword')",
                detail = "Advertised name '$deviceName' matched camera/streaming keyword '$matchedKeyword'. " +
                    "Device names can be spoofed or shared by non-camera accessories.",
                weight = 35
            )
        }

        // 2. Vendor / Manufacturer ID or MAC OUI check
        val suspiciousManufacturer = manufacturerId?.let { suspiciousBleCompanyIds[it] }
        val macVendor = resolveMacOuiVendor(macAddress)
        if (suspiciousManufacturer != null || macVendor != null) {
            val detailParts = buildList {
                suspiciousManufacturer?.let {
                    add("Bluetooth SIG manufacturer ID 0x${manufacturerId?.toString(16)?.uppercase()} maps to $it.")
                }
                macVendor?.let {
                    add("MAC OUI prefix matches $it.")
                }
            }.joinToString(" ")
            evidence += DetectionEvidence(
                ruleId = "BLE_VENDOR_ECOSYSTEM",
                category = IndicatorCategory.VENDOR_MATCH,
                summary = "IoT / Camera ecosystem vendor identifier",
                detail = "$detailParts Note: these chipsets are also used in smart plugs, lights, and sensors.",
                weight = 30
            )
        }

        // 3. Service UUID or BluetoothClass Imaging/Camcorder check
        val matchedUuid = serviceUuids.firstNotNullOfOrNull { uuid ->
            val lower = uuid.lowercase()
            cameraServiceUuidHints.entries.firstOrNull { lower.startsWith(it.key) }?.let { uuid to it.value }
        }
        if (matchedUuid != null || isCameraDeviceClass) {
            val detailText = buildList {
                matchedUuid?.let {
                    add("Service UUID ${it.first} (${it.second}) is associated with imaging or IoT provisioning.")
                }
                if (isCameraDeviceClass) {
                    add("Bluetooth Class reports imaging/video camera class (${deviceClassLabel ?: "Camcorder/Camera"}). ")
                }
            }.joinToString(" ")
            evidence += DetectionEvidence(
                ruleId = if (isCameraDeviceClass) "BT_CAMERA_CLASS" else "BLE_SERVICE_UUID",
                category = IndicatorCategory.SERVICE_CHARACTERISTIC,
                summary = if (isCameraDeviceClass) {
                    "Bluetooth device class indicates camera/camcorder"
                } else {
                    "IoT/Imaging BLE service UUID advertised"
                },
                detail = detailText,
                weight = if (isCameraDeviceClass) 38 else 25
            )
        }

        // 4. Proximity anomaly ONLY counts as supporting info when unnamed and very close
        if (normalizedName.isBlank() && rssi in -48..-1) {
            evidence += DetectionEvidence(
                ruleId = "BLE_CLOSE_UNNAMED",
                category = IndicatorCategory.PROXIMITY_ANOMALY,
                summary = "Strong signal from unnamed BLE advertiser ($rssi dBm)",
                detail = "An unnamed BLE transmitter is within very close range ($rssi dBm). Many benign devices (wearables, laptops, beacons) advertise without names.",
                weight = 15
            )
        }

        val distinctCategories = evidence.map { it.category }.toSet()
        val cameraIndicatorCategories = distinctCategories - IndicatorCategory.PROXIMITY_ANOMALY

        val riskLevel = when {
            cameraIndicatorCategories.size >= 2 -> RiskLevel.HIGH
            cameraIndicatorCategories.size == 1 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

        val rawScore = evidence.sumOf { it.weight }
        val confidence = when (riskLevel) {
            RiskLevel.LOW -> rawScore.coerceIn(5, 22)
            RiskLevel.MEDIUM -> rawScore.coerceIn(35, 58)
            RiskLevel.HIGH -> rawScore.coerceIn(65, 86)
        }

        val rssiText = if (rssi != Int.MIN_VALUE) " ($rssi dBm)" else ""
        val summary = when (riskLevel) {
            RiskLevel.LOW -> if (deviceClassLabel != null) {
                "Nearby $deviceClassLabel$rssiText — no camera-specific indicators observed."
            } else {
                "Unknown Bluetooth device$rssiText — no camera-specific heuristic indicators."
            }
            RiskLevel.MEDIUM -> "Suspicious Bluetooth characteristics — single indicator (${cameraIndicatorCategories.first().displayName}); verify visually."
            RiskLevel.HIGH -> "Multiple independent camera indicators (${cameraIndicatorCategories.joinToString { it.displayName }}); physical inspection recommended."
        }

        return ClassificationResult(
            riskLevel = riskLevel,
            confidencePercent = confidence,
            summary = summary,
            evidence = evidence
        )
    }

    fun classifyWifiAccessPoint(
        ssid: String?,
        bssid: String?,
        rssiDbm: Int,
        capabilities: String
    ): ClassificationResult {
        val evidence = mutableListOf<DetectionEvidence>()
        val cleanSsid = ssid?.trim().orEmpty()
        val lowerSsid = cleanSsid.lowercase()

        val matchedKeyword = cameraNameKeywords.firstOrNull { lowerSsid.contains(it) }
            ?: genericCamSubstrings.firstOrNull { lowerSsid.contains(it) }
            ?: suspiciousSoftApPrefixes.firstOrNull { lowerSsid.startsWith(it) && cleanSsid.length >= 5 }

        if (matchedKeyword != null) {
            evidence += DetectionEvidence(
                ruleId = "WIFI_AP_CAMERA_SSID",
                category = IndicatorCategory.NAME_PATTERN,
                summary = "Camera/SoftAP-like Wi-Fi SSID pattern ('$matchedKeyword')",
                detail = "Nearby Wi-Fi network '$cleanSsid' matches common standalone camera AP naming ('$matchedKeyword'). " +
                    "Verify whether this belongs to a known device or smartphone hotspot.",
                weight = 38
            )
        }

        val ouiVendor = resolveMacOuiVendor(bssid)
        if (ouiVendor != null) {
            evidence += DetectionEvidence(
                ruleId = "WIFI_AP_BSSID_OUI",
                category = IndicatorCategory.VENDOR_MATCH,
                summary = "AP BSSID OUI matches $ouiVendor",
                detail = "Access point MAC OUI ($bssid) maps to $ouiVendor, used in IP cameras or Espressif IoT modules.",
                weight = 32
            )
        }

        // Open/unencrypted SoftAP matching an unverified generic prefix is a weak supporting characteristic only if paired
        val isOpenAp = !capabilities.contains("WPA", ignoreCase = true) &&
            !capabilities.contains("WEP", ignoreCase = true) &&
            !capabilities.contains("SAE", ignoreCase = true)
        if (isOpenAp && matchedKeyword != null) {
            evidence += DetectionEvidence(
                ruleId = "WIFI_AP_OPEN_SOFTAP",
                category = IndicatorCategory.SERVICE_CHARACTERISTIC,
                summary = "Unencrypted SoftAP configuration hotspot",
                detail = "This Wi-Fi access point advertises open/unencrypted setup ($capabilities), typical of standalone Wi-Fi spy/IoT camera provisioning hotspots.",
                weight = 22
            )
        }

        val distinctCategories = evidence.map { it.category }.toSet()
        val riskLevel = when {
            distinctCategories.size >= 2 -> RiskLevel.HIGH
            distinctCategories.size == 1 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

        val rawScore = evidence.sumOf { it.weight }
        val confidence = when (riskLevel) {
            RiskLevel.LOW -> 12
            RiskLevel.MEDIUM -> rawScore.coerceIn(36, 58)
            RiskLevel.HIGH -> rawScore.coerceIn(66, 85)
        }

        val label = cleanSsid.ifBlank { "<Hidden SSID>" }
        val summary = when (riskLevel) {
            RiskLevel.LOW -> "Nearby Wi-Fi AP '$label' ($rssiDbm dBm) — standard access point characteristics."
            RiskLevel.MEDIUM -> "Suspicious Wi-Fi AP '$label' ($rssiDbm dBm) — single indicator (${distinctCategories.first().displayName})."
            RiskLevel.HIGH -> "High-suspicion SoftAP '$label' ($rssiDbm dBm) — multiple camera indicators; check signal proximity."
        }

        return ClassificationResult(
            riskLevel = riskLevel,
            confidencePercent = confidence,
            summary = summary,
            evidence = evidence
        )
    }

    fun classifyWifiDevice(
        ipAddress: String,
        hostname: String?,
        macAddress: String?,
        openPorts: List<Int>,
        serviceNames: List<String>,
        ssdpServerInfo: String?
    ): ClassificationResult {
        val evidence = mutableListOf<DetectionEvidence>()
        val combinedText = listOfNotNull(
            hostname,
            serviceNames.joinToString(" "),
            ssdpServerInfo
        ).joinToString(" ").lowercase()

        val matchedKeyword = cameraNameKeywords.firstOrNull { combinedText.contains(it) }
            ?: genericCamSubstrings.firstOrNull { combinedText.contains(it) }
        val hasCameraMdns = serviceNames.any { svc ->
            val lower = svc.lowercase()
            lower.contains("_rtsp") || lower.contains("_onvif") || lower.contains("camera") || lower.contains("ipcam")
        }
        if (matchedKeyword != null || hasCameraMdns) {
            evidence += DetectionEvidence(
                ruleId = "WIFI_SERVICE_OR_HOSTNAME",
                category = IndicatorCategory.NAME_PATTERN,
                summary = "Camera-related hostname or mDNS/SSDP descriptor",
                detail = "Host/service text matched camera or streaming signature (${matchedKeyword ?: serviceNames.joinToString()}).",
                weight = 35
            )
        }

        val matchedPorts = openPorts.mapNotNull { port -> cameraNetworkPorts[port]?.let { port to it } }
        if (matchedPorts.isNotEmpty()) {
            evidence += DetectionEvidence(
                ruleId = "WIFI_CAMERA_PORTS",
                category = IndicatorCategory.CAMERA_PORT_OR_PROTOCOL,
                summary = "Video streaming / camera control port(s) open: ${matchedPorts.joinToString { it.first.toString() }}",
                detail = "TCP connect probe found reachable port(s): ${matchedPorts.joinToString("; ") { it.second }}. " +
                    "Media servers, smart TVs, or routers can also expose RTSP/8000.",
                weight = 40
            )
        }

        val ouiVendor = resolveMacOuiVendor(macAddress)
        if (ouiVendor != null) {
            evidence += DetectionEvidence(
                ruleId = "WIFI_MAC_OUI",
                category = IndicatorCategory.VENDOR_MATCH,
                summary = "Hardware MAC OUI matches $ouiVendor",
                detail = "MAC address prefix corresponds to $ouiVendor, a manufacturer of IP cameras or IoT modules.",
                weight = 30
            )
        }

        val distinctCategories = evidence.map { it.category }.toSet()
        val riskLevel = when {
            distinctCategories.size >= 2 -> RiskLevel.HIGH
            distinctCategories.size == 1 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

        val rawScore = evidence.sumOf { it.weight }
        val confidence = when (riskLevel) {
            RiskLevel.LOW -> 12
            RiskLevel.MEDIUM -> rawScore.coerceIn(38, 58)
            RiskLevel.HIGH -> rawScore.coerceIn(68, 88)
        }

        val summary = when (riskLevel) {
            RiskLevel.LOW -> "Unknown local network host ($ipAddress) — no camera ports or signatures detected."
            RiskLevel.MEDIUM -> "Suspicious network characteristics — single indicator (${distinctCategories.first().displayName}); confirm device ownership."
            RiskLevel.HIGH -> "Multiple independent camera indicators (${distinctCategories.joinToString { it.displayName }}); verify device physically."
        }

        return ClassificationResult(
            riskLevel = riskLevel,
            confidencePercent = confidence,
            summary = summary,
            evidence = evidence
        )
    }

    fun classifyOpticalInspection(
        hotspotCount: Int,
        peakLuminance: Int,
        torchEnabled: Boolean
    ): ClassificationResult {
        val evidence = mutableListOf<DetectionEvidence>()
        if (hotspotCount > 0) {
            evidence += DetectionEvidence(
                ruleId = "OPTICAL_SPECULAR_GLINT",
                category = IndicatorCategory.OPTICAL_GLINT,
                summary = "$hotspotCount localized specular reflection region(s) highlighted",
                detail = "Detected concentrated bright spot(s) (peak luminance $peakLuminance/255, flashlight=${if (torchEnabled) "ON" else "OFF"}). " +
                    "Optical glints are commonly caused by glass, screws, glossy plastic, mirrors, or water droplets and NEVER prove a camera exists.",
                weight = 40
            )
        }

        val riskLevel = if (hotspotCount > 0) RiskLevel.MEDIUM else RiskLevel.LOW
        val confidence = if (hotspotCount > 0) (30 + hotspotCount * 5).coerceAtMost(50) else 10
        val summary = if (hotspotCount > 0) {
            "Specular reflection candidate(s) observed — inspect the exact spot closely with your eyes."
        } else {
            "No concentrated specular lens-like reflections highlighted in current frame."
        }

        return ClassificationResult(
            riskLevel = riskLevel,
            confidencePercent = confidence,
            summary = summary,
            evidence = evidence
        )
    }

    fun classifyInfraredInspection(
        hotspotCount: Int,
        peakLuminance: Int,
        likelyHasIrFilter: Boolean
    ): ClassificationResult {
        val evidence = mutableListOf<DetectionEvidence>()
        if (hotspotCount > 0) {
            evidence += DetectionEvidence(
                ruleId = "IR_POINT_SOURCE_CANDIDATE",
                category = IndicatorCategory.INFRARED_EMISSION,
                summary = "$hotspotCount concentrated point light source(s) detected in preview",
                detail = "Observed bright localized point source(s) (peak Y=$peakLuminance/255). " +
                    (if (likelyHasIrFilter) {
                        "Note: this camera likely has an IR-cut filter, reducing sensitivity to 850nm/940nm IR LEDs."
                    } else {
                        "This sensor may pass near-IR light, which can appear white/violet."
                    }) + " False positives include status LEDs, TV remotes, FaceID/LiDAR sensors, and stray light.",
                weight = 42
            )
        }

        val riskLevel = if (hotspotCount > 0) RiskLevel.MEDIUM else RiskLevel.LOW
        val confidence = if (hotspotCount > 0) (32 + hotspotCount * 5).coerceAtMost(52) else 10
        val summary = if (hotspotCount > 0) {
            "Point light / possible IR candidate observed — verify in darkness and rule out benign LEDs or remotes."
        } else {
            "No concentrated point light / IR candidates highlighted in current frame."
        }

        return ClassificationResult(
            riskLevel = riskLevel,
            confidencePercent = confidence,
            summary = summary,
            evidence = evidence
        )
    }
}
