package com.sentinel.detector.ui

import android.app.Application
import android.os.Build
import android.view.TextureView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sentinel.detector.data.SentinelRepository
import com.sentinel.detector.domain.classifier.DetectionSignalTracker
import com.sentinel.detector.domain.classifier.SignalGraphState
import com.sentinel.detector.domain.model.AppSettings
import com.sentinel.detector.domain.model.HardwareStatus
import com.sentinel.detector.domain.model.RiskLevel
import com.sentinel.detector.domain.model.ScanSession
import com.sentinel.detector.domain.model.UnifiedFinding
import com.sentinel.detector.domain.model.WifiNetworkSummary
import com.sentinel.detector.scanner.BeepAlertManager
import com.sentinel.detector.scanner.BluetoothScanUiState
import com.sentinel.detector.scanner.CameraInspectionUiState
import com.sentinel.detector.scanner.MagnetometerState
import com.sentinel.detector.scanner.PermissionHelper
import com.sentinel.detector.scanner.PermissionRationale
import com.sentinel.detector.scanner.PermissionScope
import com.sentinel.detector.scanner.WifiScanUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SentinelViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SentinelRepository(application)
    private val beepAlertManager = BeepAlertManager()
    private val signalTracker = DetectionSignalTracker()

    val settings: StateFlow<AppSettings> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val history: StateFlow<List<ScanSession>> = repository.historyFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val bluetoothState: StateFlow<BluetoothScanUiState> = repository.bluetoothScanner.state
    val wifiState: StateFlow<WifiScanUiState> = repository.wifiScanner.state
    val cameraState: StateFlow<CameraInspectionUiState> = repository.cameraManager.state
    val magnetometerState: StateFlow<MagnetometerState> = repository.magnetometer.state

    private val _signalGraph = MutableStateFlow(SignalGraphState())
    val signalGraph: StateFlow<SignalGraphState> = _signalGraph.asStateFlow()

    val unifiedFindings: StateFlow<List<UnifiedFinding>> = repository.unifiedFindingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _hardwareStatus = MutableStateFlow(
        HardwareStatus(
            hasBluetoothFeature = true,
            isBluetoothEnabled = false,
            wifiSummary = WifiNetworkSummary(false, null, null, null, null),
            cameras = emptyList(),
            androidSdkInt = Build.VERSION.SDK_INT
        )
    )
    val hardwareStatus: StateFlow<HardwareStatus> = _hardwareStatus.asStateFlow()

    private val _pendingRationale = MutableStateFlow<PermissionRationale?>(null)
    val pendingRationale: StateFlow<PermissionRationale?> = _pendingRationale.asStateFlow()

    private val _selectedRiskFilter = MutableStateFlow<RiskLevel?>(null)
    val selectedRiskFilter: StateFlow<RiskLevel?> = _selectedRiskFilter.asStateFlow()

    private var pendingActionAfterPermission: (() -> Unit)? = null
    private var activeCameraIsInfrared: Boolean = false

    init {
        refreshHardwareStatus()
        observeSignalTelemetry()
    }

    private fun observeSignalTelemetry() {
        // Wireless BLE + Wi-Fi indicator observer
        viewModelScope.launch {
            combine(bluetoothState, wifiState) { ble, wifi -> ble to wifi }.collect { (ble, wifi) ->
                val suspiciousBle = ble.findings.firstOrNull { it.riskLevel != RiskLevel.LOW }
                val suspiciousWifi = wifi.findings.firstOrNull { it.riskLevel != RiskLevel.LOW }

                val topWireless = listOfNotNull(
                    suspiciousBle?.let { Triple("ble_${it.id}", it.riskLevel, it.deviceName ?: it.macAddress ?: "BLE Device") },
                    suspiciousWifi?.let { Triple("wifi_${it.id}", it.riskLevel, it.hostname ?: it.ipAddress) }
                ).maxByOrNull { it.second.ordinal }

                if (topWireless != null) {
                    val (alertId, risk, label) = topWireless
                    val level = if (risk == RiskLevel.HIGH) 86 else 52
                    recordSignalPoint(
                        levelPercent = level,
                        riskLevel = risk,
                        label = label,
                        newWirelessAlertId = alertId,
                        fromActiveCamera = false
                    )
                }
            }
        }

        // Camera2 optical/IR frame observer
        viewModelScope.launch {
            cameraState.collect { cam ->
                if (cam.isCameraActive) {
                    if (cam.hotspots.isNotEmpty()) {
                        val level = (44 + cam.hotspots.size * 7).coerceIn(42, 64)
                        val modeLabel = if (activeCameraIsInfrared) {
                            "IR point light (${cam.hotspots.size})"
                        } else {
                            "Lens reflection (${cam.hotspots.size})"
                        }
                        recordSignalPoint(
                            levelPercent = level,
                            riskLevel = RiskLevel.MEDIUM,
                            label = modeLabel,
                            fromActiveCamera = true
                        )
                    } else {
                        val baseline = (cam.meanLuminance / 14).coerceIn(5, 22)
                        recordSignalPoint(
                            levelPercent = baseline,
                            riskLevel = RiskLevel.LOW,
                            label = null,
                            fromActiveCamera = false
                        )
                    }
                }
            }
        }

        // Continuous live sweep ticker (~4 Hz) using real Magnetometer delta when Camera isn't driving frames
        viewModelScope.launch {
            while (isActive) {
                delay(260L)
                val camActive = cameraState.value.isCameraActive
                val mag = magnetometerState.value
                if (!camActive && mag.isAvailable && mag.isActive) {
                    val delta = mag.deltaUt
                    val magAbs = mag.magnitudeUt
                    val isStrongSpike = (delta >= 32f && magAbs >= 78f) || magAbs >= 135f
                    if (isStrongSpike) {
                        val level = (36 + (delta * 0.45f)).toInt().coerceIn(36, 62)
                        recordSignalPoint(
                            levelPercent = level,
                            riskLevel = RiskLevel.MEDIUM,
                            label = "EM/Magnetic spike (${magAbs.toInt()} µT)",
                            fromActiveCamera = true
                        )
                    } else {
                        val calmLevel = (5 + (delta * 0.6f)).toInt().coerceIn(5, 24)
                        recordSignalPoint(
                            levelPercent = calmLevel,
                            riskLevel = RiskLevel.LOW,
                            label = null,
                            fromActiveCamera = false
                        )
                    }
                }
            }
        }
    }

    private fun recordSignalPoint(
        levelPercent: Int,
        riskLevel: RiskLevel,
        label: String?,
        newWirelessAlertId: String? = null,
        fromActiveCamera: Boolean = false
    ) {
        val outcome = signalTracker.recordSample(
            nowMillis = System.currentTimeMillis(),
            levelPercent = levelPercent,
            riskLevel = riskLevel,
            label = label,
            newWirelessAlertId = newWirelessAlertId,
            fromActiveCamera = fromActiveCamera
        )
        _signalGraph.value = outcome.state
        if (outcome.shouldBeep && settings.value.enableBeepAlerts) {
            beepAlertManager.playDetectionBeep(isHighRisk = outcome.isHighUrgency)
        }
    }

    fun refreshHardwareStatus() {
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) {
                repository.wifiScanner.refreshNetworkSummary()
                repository.getHardwareStatus()
            }
            _hardwareStatus.value = status
        }
    }

    fun setRiskFilter(riskLevel: RiskLevel?) {
        _selectedRiskFilter.value = riskLevel
    }

    fun toggleBeepAlerts() {
        updateSettings { it.copy(enableBeepAlerts = !it.enableBeepAlerts) }
    }

    fun startQuickWirelessScan() {
        val context = getApplication<Application>()
        val hasBt = PermissionHelper.hasPermissions(context, PermissionScope.BLUETOOTH)
        val hasWifi = PermissionHelper.canRunBasicWifiDiscovery(context)

        if (hasBt) startBluetoothScan()
        if (hasWifi) startWifiScan()

        if (!hasBt) {
            requestScopeAction(PermissionScope.BLUETOOTH) { startBluetoothScan() }
        } else if (!hasWifi) {
            requestScopeAction(PermissionScope.WIFI) { startWifiScan() }
        }
    }

    fun requestScopeAction(
        scope: PermissionScope,
        onAuthorized: () -> Unit
    ) {
        val context = getApplication<Application>()
        val hasPerm = when (scope) {
            PermissionScope.WIFI -> PermissionHelper.canRunBasicWifiDiscovery(context)
            else -> PermissionHelper.hasPermissions(context, scope)
        }
        if (hasPerm) {
            onAuthorized()
        } else {
            pendingActionAfterPermission = onAuthorized
            _pendingRationale.value = PermissionHelper.rationaleFor(scope)
        }
    }

    fun dismissRationale() {
        _pendingRationale.value = null
        pendingActionAfterPermission = null
    }

    fun onPermissionDialogConfirmed(): List<String> {
        val perms = _pendingRationale.value?.permissions.orEmpty()
        _pendingRationale.value = null
        return perms
    }

    fun onPermissionResult(results: Map<String, Boolean>) {
        refreshHardwareStatus()
        val action = pendingActionAfterPermission
        pendingActionAfterPermission = null
        if (results.values.any { it }) {
            action?.invoke()
        }
    }

    fun startBluetoothScan() {
        requestScopeAction(PermissionScope.BLUETOOTH) {
            val currentSettings = settings.value
            repository.bluetoothScanner.startScan(
                durationSeconds = currentSettings.bleScanDurationSeconds,
                lowLatency = currentSettings.bleLowLatencyMode
            ) { list, startedAt, completedAt ->
                repository.recordBluetoothSession(
                    findingsCount = list.size,
                    highCount = list.count { it.riskLevel == RiskLevel.HIGH },
                    medCount = list.count { it.riskLevel == RiskLevel.MEDIUM },
                    lowCount = list.count { it.riskLevel == RiskLevel.LOW },
                    startedAt = startedAt,
                    completedAt = completedAt,
                    highlights = list.filter { it.riskLevel != RiskLevel.LOW }
                        .take(3)
                        .map { "${it.deviceName ?: it.id}: ${it.classificationSummary}" }
                )
            }
        }
    }

    fun stopBluetoothScan() {
        repository.bluetoothScanner.stopScan { list, completedAt ->
            if (list.isNotEmpty()) {
                repository.recordBluetoothSession(
                    findingsCount = list.size,
                    highCount = list.count { it.riskLevel == RiskLevel.HIGH },
                    medCount = list.count { it.riskLevel == RiskLevel.MEDIUM },
                    lowCount = list.count { it.riskLevel == RiskLevel.LOW },
                    startedAt = completedAt,
                    completedAt = completedAt,
                    highlights = list.filter { it.riskLevel != RiskLevel.LOW }
                        .take(3)
                        .map { "${it.deviceName ?: it.id}: ${it.classificationSummary}" }
                )
            }
        }
    }

    fun clearBluetoothResults() = repository.bluetoothScanner.clearResults()

    fun startWifiScan() {
        requestScopeAction(PermissionScope.WIFI) {
            val currentSettings = settings.value
            repository.wifiScanner.startScan(
                enableActivePortProbe = currentSettings.enableActiveWifiPortProbe,
                enableMdnsAndSsdp = currentSettings.enableMdnsAndSsdp
            ) { list, startedAt, completedAt ->
                repository.recordWifiSession(
                    findingsCount = list.size,
                    highCount = list.count { it.riskLevel == RiskLevel.HIGH },
                    medCount = list.count { it.riskLevel == RiskLevel.MEDIUM },
                    lowCount = list.count { it.riskLevel == RiskLevel.LOW },
                    startedAt = startedAt,
                    completedAt = completedAt,
                    highlights = list.filter { it.riskLevel != RiskLevel.LOW }
                        .take(3)
                        .map { "${it.hostname ?: it.ipAddress}: ${it.classificationSummary}" }
                )
            }
        }
    }

    fun stopWifiScan() = repository.wifiScanner.stopScan()

    fun clearWifiResults() = repository.wifiScanner.clearResults()

    fun startCameraPreview(
        textureView: TextureView,
        preferredCameraId: String? = null,
        isInfraredMode: Boolean,
        startWithTorch: Boolean = false
    ) {
        activeCameraIsInfrared = isInfraredMode
        val currentSettings = settings.value
        val sensitivity = if (isInfraredMode) {
            currentSettings.infraredSensitivity
        } else {
            currentSettings.lensSensitivity
        }
        repository.cameraManager.startCamera(
            textureView = textureView,
            preferredCameraId = preferredCameraId,
            isInfraredMode = isInfraredMode,
            sensitivity = sensitivity,
            startWithTorch = startWithTorch
        )
    }

    fun setTorchEnabled(enabled: Boolean) = repository.cameraManager.setTorchEnabled(enabled)

    fun setZoomRatio(ratio: Float) = repository.cameraManager.setZoomRatio(ratio)

    fun setLowExposureEnabled(enabled: Boolean) = repository.cameraManager.setLowExposureEnabled(enabled)

    fun startMagnetometer() = repository.magnetometer.start()

    fun stopMagnetometer() = repository.magnetometer.stop()

    fun resetMagnetometerBaseline() = repository.magnetometer.resetBaseline()

    fun updateLensSensitivity(value: Float) {
        viewModelScope.launch {
            repository.preferences.updateSettings { it.copy(lensSensitivity = value) }
        }
        repository.cameraManager.updateAnalysisSettings(value, isInfrared = false)
    }

    fun updateInfraredSensitivity(value: Float) {
        viewModelScope.launch {
            repository.preferences.updateSettings { it.copy(infraredSensitivity = value) }
        }
        repository.cameraManager.updateAnalysisSettings(value, isInfrared = true)
    }

    fun captureInspectionSnapshot(isInfraredMode: Boolean) {
        val snapshot = repository.cameraManager.captureInspectionSnapshot(isInfraredMode)
        repository.recordCameraSnapshot(snapshot)
    }

    fun stopCamera() {
        repository.cameraManager.stopCamera()
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            repository.preferences.updateSettings(transform)
        }
    }

    fun deleteHistorySession(sessionId: String) {
        viewModelScope.launch {
            repository.preferences.deleteScanSession(sessionId)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.preferences.clearAllHistory()
        }
        repository.clearLiveCameraSnapshots()
    }

    override fun onCleared() {
        super.onCleared()
        repository.releaseAllHardware()
        beepAlertManager.release()
    }
}
