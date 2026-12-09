package com.sentinel.detector.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class BluetoothDeviceFinding(
    val id: String,
    val deviceName: String?,
    val macAddress: String?,
    val macAvailabilityNote: String,
    val rssi: Int,
    val txPower: Int?,
    val estimatedDistanceMeters: Double?,
    val isConnectable: Boolean?,
    val transportType: String = "BLE",
    val deviceClassLabel: String? = null,
    val manufacturerId: Int?,
    val manufacturerName: String?,
    val manufacturerDataHex: String?,
    val serviceUuids: List<String>,
    val advertisingFlags: Int?,
    val riskLevel: RiskLevel,
    val confidencePercent: Int,
    val classificationSummary: String,
    val evidence: List<DetectionEvidence>,
    val lastSeenMillis: Long
)

@Serializable
data class WifiDeviceFinding(
    val id: String,
    val ipAddress: String,
    val hostname: String?,
    val macAddress: String?,
    val macAvailabilityNote: String,
    val vendorHint: String?,
    val discoveryMethods: List<String>,
    val openPorts: List<Int>,
    val serviceNames: List<String>,
    val ssdpServerInfo: String?,
    val rssiDbm: Int? = null,
    val frequencyMhz: Int? = null,
    val isSoftApCandidate: Boolean = false,
    val riskLevel: RiskLevel,
    val confidencePercent: Int,
    val classificationSummary: String,
    val evidence: List<DetectionEvidence>,
    val lastSeenMillis: Long
)

@Serializable
data class HotspotRegion(
    val normalizedX: Float,
    val normalizedY: Float,
    val normalizedRadius: Float,
    val intensity: Float,
    val contrastScore: Float
)

@Serializable
data class CameraInspectionFinding(
    val id: String,
    val source: ScanSource,
    val cameraId: String,
    val lensFacingLabel: String,
    val torchEnabled: Boolean,
    val hotspotCount: Int,
    val peakLuminance: Int,
    val riskLevel: RiskLevel,
    val confidencePercent: Int,
    val classificationSummary: String,
    val evidence: List<DetectionEvidence>,
    val notes: String,
    val timestampMillis: Long
)

data class UnifiedFinding(
    val id: String,
    val title: String,
    val subtitle: String,
    val source: ScanSource,
    val riskLevel: RiskLevel,
    val confidencePercent: Int,
    val classificationSummary: String,
    val evidence: List<DetectionEvidence>,
    val technicalMetadata: List<Pair<String, String>>,
    val timestampMillis: Long
)

fun BluetoothDeviceFinding.toUnified(): UnifiedFinding = UnifiedFinding(
    id = "ble_$id",
    title = deviceName?.takeIf { it.isNotBlank() } ?: "Unnamed ${transportType} Device",
    subtitle = "${macAddress ?: macAvailabilityNote} • ${if (rssi != Int.MIN_VALUE) "$rssi dBm" else "Classic BT"}",
    source = ScanSource.BLUETOOTH,
    riskLevel = riskLevel,
    confidencePercent = confidencePercent,
    classificationSummary = classificationSummary,
    evidence = evidence,
    technicalMetadata = buildList {
        add("Transport" to transportType)
        deviceClassLabel?.let { add("Device Class" to it) }
        add("MAC" to (macAddress ?: macAvailabilityNote))
        if (rssi != Int.MIN_VALUE) add("RSSI" to "$rssi dBm")
        txPower?.let { add("Tx Power" to "$it dBm") }
        estimatedDistanceMeters?.let { add("Est. Distance" to String.format("%.1f m (approx.)", it)) }
        manufacturerName?.let { add("Vendor Hint" to it) }
        if (serviceUuids.isNotEmpty()) add("Service UUIDs" to serviceUuids.joinToString(", "))
    },
    timestampMillis = lastSeenMillis
)

fun WifiDeviceFinding.toUnified(): UnifiedFinding = UnifiedFinding(
    id = "wifi_$id",
    title = hostname?.takeIf { it.isNotBlank() } ?: ipAddress,
    subtitle = if (isSoftApCandidate) {
        "Wi-Fi AP (${macAddress ?: ipAddress}) • ${rssiDbm ?: 0} dBm"
    } else {
        "$ipAddress • Ports: ${if (openPorts.isEmpty()) "None detected" else openPorts.joinToString(",")}"
    },
    source = ScanSource.WIFI,
    riskLevel = riskLevel,
    confidencePercent = confidencePercent,
    classificationSummary = classificationSummary,
    evidence = evidence,
    technicalMetadata = buildList {
        if (isSoftApCandidate) {
            add("Type" to "Nearby Wi-Fi Access Point (SoftAP/Router)")
            rssiDbm?.let { add("Signal" to "$it dBm") }
            frequencyMhz?.let { add("Band" to "$it MHz") }
        } else {
            add("IP Address" to ipAddress)
        }
        hostname?.let { add("SSID / Hostname" to it) }
        add("MAC / BSSID" to (macAddress ?: macAvailabilityNote))
        vendorHint?.let { add("OUI Vendor" to it) }
        if (discoveryMethods.isNotEmpty()) add("Discovery" to discoveryMethods.joinToString(", "))
        if (openPorts.isNotEmpty()) add("Open Ports" to openPorts.joinToString(", "))
        if (serviceNames.isNotEmpty()) add("Services" to serviceNames.joinToString(", "))
        ssdpServerInfo?.let { add("Info" to it) }
    },
    timestampMillis = lastSeenMillis
)

fun CameraInspectionFinding.toUnified(): UnifiedFinding = UnifiedFinding(
    id = "cam_$id",
    title = "${source.displayName} Snapshot ($lensFacingLabel)",
    subtitle = "$hotspotCount candidate region(s) • Peak Y=$peakLuminance",
    source = source,
    riskLevel = riskLevel,
    confidencePercent = confidencePercent,
    classificationSummary = classificationSummary,
    evidence = evidence,
    technicalMetadata = buildList {
        add("Camera ID" to "$cameraId ($lensFacingLabel)")
        add("Flashlight" to if (torchEnabled) "On" else "Off")
        add("Candidate Regions" to hotspotCount.toString())
        add("Peak Luminance" to "$peakLuminance / 255")
        add("Note" to notes)
    },
    timestampMillis = timestampMillis
)
