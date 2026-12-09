package com.sentinel.detector.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class ScanSession(
    val id: String,
    val source: ScanSource,
    val startedAtMillis: Long,
    val completedAtMillis: Long,
    val totalItems: Int,
    val highRiskCount: Int,
    val mediumRiskCount: Int,
    val lowRiskCount: Int,
    val summary: String,
    val highlights: List<String> = emptyList()
)

@Serializable
data class AppSettings(
    val bleScanDurationSeconds: Int = 12,
    val bleLowLatencyMode: Boolean = true,
    val enableActiveWifiPortProbe: Boolean = true,
    val enableMdnsAndSsdp: Boolean = true,
    val lensSensitivity: Float = 0.65f,
    val infraredSensitivity: Float = 0.60f,
    val keepScreenAwakeDuringCamera: Boolean = true,
    val enableBeepAlerts: Boolean = true
)

data class CameraCapabilityInfo(
    val cameraId: String,
    val lensFacingLabel: String,
    val hasFlash: Boolean,
    val hardwareLevelLabel: String,
    val capabilities: List<String>,
    val maxIso: Int?,
    val likelyHasIrFilter: Boolean,
    val irFilterNote: String
)

data class WifiNetworkSummary(
    val isConnectedToWifi: Boolean,
    val ssid: String?,
    val localIp: String?,
    val subnetCidr: String?,
    val gatewayIp: String?
)

data class HardwareStatus(
    val hasBluetoothFeature: Boolean,
    val isBluetoothEnabled: Boolean,
    val wifiSummary: WifiNetworkSummary,
    val cameras: List<CameraCapabilityInfo>,
    val androidSdkInt: Int
)
