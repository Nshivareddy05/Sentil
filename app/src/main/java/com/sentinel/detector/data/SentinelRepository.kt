package com.sentinel.detector.data

import android.content.Context
import android.os.Build
import com.sentinel.detector.domain.model.AppSettings
import com.sentinel.detector.domain.model.CameraInspectionFinding
import com.sentinel.detector.domain.model.HardwareStatus
import com.sentinel.detector.domain.model.RiskLevel
import com.sentinel.detector.domain.model.ScanSession
import com.sentinel.detector.domain.model.ScanSource
import com.sentinel.detector.domain.model.UnifiedFinding
import com.sentinel.detector.domain.model.toUnified
import com.sentinel.detector.scanner.BluetoothScannerManager
import com.sentinel.detector.scanner.CameraInspectionManager
import com.sentinel.detector.scanner.MagnetometerMonitor
import com.sentinel.detector.scanner.WifiNetworkScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class SentinelRepository(
    context: Context
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val preferences = LocalPreferencesRepository(appContext)
    val bluetoothScanner = BluetoothScannerManager(appContext)
    val wifiScanner = WifiNetworkScanner(appContext)
    val cameraManager = CameraInspectionManager(appContext)
    val magnetometer = MagnetometerMonitor(appContext)

    private val _cameraFindings = MutableStateFlow<List<CameraInspectionFinding>>(emptyList())
    val cameraFindings: StateFlow<List<CameraInspectionFinding>> = _cameraFindings.asStateFlow()

    val settingsFlow: Flow<AppSettings> = preferences.settingsFlow
    val historyFlow: Flow<List<ScanSession>> = preferences.historyFlow

    val unifiedFindingsFlow: Flow<List<UnifiedFinding>> = combine(
        bluetoothScanner.state,
        wifiScanner.state,
        _cameraFindings
    ) { bleState, wifiState, camSnapshots ->
        val all = buildList {
            bleState.findings.forEach { add(it.toUnified()) }
            wifiState.findings.forEach { add(it.toUnified()) }
            camSnapshots.forEach { add(it.toUnified()) }
        }
        all.sortedWith(
            compareByDescending<UnifiedFinding> { it.riskLevel.ordinal }
                .thenByDescending { it.confidencePercent }
                .thenByDescending { it.timestampMillis }
        )
    }

    fun getHardwareStatus(): HardwareStatus {
        return HardwareStatus(
            hasBluetoothFeature = bluetoothScanner.isBluetoothSupported(),
            isBluetoothEnabled = bluetoothScanner.isBluetoothEnabled(),
            wifiSummary = wifiScanner.inspectNetworkSummary(),
            cameras = cameraManager.inspectCameraCapabilities(),
            androidSdkInt = Build.VERSION.SDK_INT
        )
    }

    fun recordBluetoothSession(
        findingsCount: Int,
        highCount: Int,
        medCount: Int,
        lowCount: Int,
        startedAt: Long,
        completedAt: Long,
        highlights: List<String>
    ) {
        scope.launch {
            preferences.addScanSession(
                ScanSession(
                    id = UUID.randomUUID().toString(),
                    source = ScanSource.BLUETOOTH,
                    startedAtMillis = startedAt,
                    completedAtMillis = completedAt,
                    totalItems = findingsCount,
                    highRiskCount = highCount,
                    mediumRiskCount = medCount,
                    lowRiskCount = lowCount,
                    summary = "Scanned Bluetooth environment: $findingsCount device(s) ($highCount high, $medCount medium, $lowCount low).",
                    highlights = highlights
                )
            )
        }
    }

    fun recordWifiSession(
        findingsCount: Int,
        highCount: Int,
        medCount: Int,
        lowCount: Int,
        startedAt: Long,
        completedAt: Long,
        highlights: List<String>
    ) {
        scope.launch {
            preferences.addScanSession(
                ScanSession(
                    id = UUID.randomUUID().toString(),
                    source = ScanSource.WIFI,
                    startedAtMillis = startedAt,
                    completedAtMillis = completedAt,
                    totalItems = findingsCount,
                    highRiskCount = highCount,
                    mediumRiskCount = medCount,
                    lowRiskCount = lowCount,
                    summary = "Scanned Wi-Fi APs & LAN: $findingsCount item(s) ($highCount high, $medCount medium, $lowCount low).",
                    highlights = highlights
                )
            )
        }
    }

    fun recordCameraSnapshot(finding: CameraInspectionFinding) {
        _cameraFindings.update { current -> (listOf(finding) + current).take(25) }
        scope.launch {
            preferences.addScanSession(
                ScanSession(
                    id = UUID.randomUUID().toString(),
                    source = finding.source,
                    startedAtMillis = finding.timestampMillis,
                    completedAtMillis = finding.timestampMillis,
                    totalItems = 1,
                    highRiskCount = if (finding.riskLevel == RiskLevel.HIGH) 1 else 0,
                    mediumRiskCount = if (finding.riskLevel == RiskLevel.MEDIUM) 1 else 0,
                    lowRiskCount = if (finding.riskLevel == RiskLevel.LOW) 1 else 0,
                    summary = "${finding.source.displayName} check (${finding.lensFacingLabel}): ${finding.hotspotCount} candidate region(s).",
                    highlights = listOf(finding.classificationSummary)
                )
            )
        }
    }

    fun clearLiveCameraSnapshots() {
        _cameraFindings.value = emptyList()
    }

    fun releaseAllHardware() {
        bluetoothScanner.release()
        wifiScanner.release()
        cameraManager.stopCamera()
        magnetometer.stop()
    }
}
