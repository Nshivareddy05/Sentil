package com.sentinel.detector.domain.model

import kotlinx.serialization.Serializable

/**
 * Transparent 3-tier classification aligned with Sentinel's evidentiary standards.
 * No finding is ever labeled a "confirmed hidden camera" without independent indicators
 * and physical verification.
 */
@Serializable
enum class RiskLevel(
    val label: String,
    val description: String
) {
    LOW(
        label = "Low",
        description = "Unknown or generic device with no camera-specific indicators"
    ),
    MEDIUM(
        label = "Medium",
        description = "Suspicious characteristics observed; single heuristic indicator"
    ),
    HIGH(
        label = "High",
        description = "Multiple independent camera indicators observed; inspect physically"
    )
}

@Serializable
enum class ScanSource(val displayName: String) {
    BLUETOOTH("Bluetooth LE"),
    WIFI("Wi-Fi / LAN"),
    LENS_INSPECTION("Visual Lens"),
    INFRARED_INSPECTION("Infrared")
}

@Serializable
enum class IndicatorCategory(val displayName: String) {
    NAME_PATTERN("Name / Hostname Pattern"),
    VENDOR_MATCH("Vendor / OUI Match"),
    SERVICE_CHARACTERISTIC("Advertised Service / Protocol"),
    CAMERA_PORT_OR_PROTOCOL("Camera Port / Stream Service"),
    PROXIMITY_ANOMALY("Signal / Proximity Anomaly"),
    OPTICAL_GLINT("Optical Specular Reflection"),
    INFRARED_EMISSION("Concentrated Light / IR Candidate")
}

@Serializable
data class DetectionEvidence(
    val ruleId: String,
    val category: IndicatorCategory,
    val summary: String,
    val detail: String,
    val weight: Int
)
