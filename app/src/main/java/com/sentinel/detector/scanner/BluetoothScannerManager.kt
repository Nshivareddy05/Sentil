package com.sentinel.detector.scanner

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.sentinel.detector.domain.classifier.RiskClassifier
import com.sentinel.detector.domain.model.BluetoothDeviceFinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class BluetoothScanUiState(
    val isScanning: Boolean = false,
    val progress: Float = 0f,
    val findings: List<BluetoothDeviceFinding> = emptyList(),
    val statusMessage: String = "Ready to scan nearby Bluetooth LE & Classic transmitters.",
    val errorMessage: String? = null,
    val lastScanCompletedAt: Long? = null
)

class BluetoothScannerManager(
    private val context: Context
) {
    private val tag = "SentinelBT"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(BluetoothScanUiState())
    val state: StateFlow<BluetoothScanUiState> = _state.asStateFlow()

    private val isScanningFlag = AtomicBoolean(false)
    private val discoveredMap = ConcurrentHashMap<String, BluetoothDeviceFinding>()
    private var scanTimerJob: Job? = null
    private var activeScanner: BluetoothLeScanner? = null
    private var activeAdapter: BluetoothAdapter? = null
    private var activeCallback: ScanCallback? = null
    private var classicReceiver: BroadcastReceiver? = null

    fun isBluetoothSupported(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)

    fun isBluetoothEnabled(): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter?.isEnabled == true
    }

    @SuppressLint("MissingPermission")
    fun startScan(
        durationSeconds: Int = 12,
        lowLatency: Boolean = true,
        onCompleted: (List<BluetoothDeviceFinding>, Long, Long) -> Unit = { _, _, _ -> }
    ) {
        if (!isScanningFlag.compareAndSet(false, true)) {
            _state.update { it.copy(statusMessage = "Bluetooth scan already in progress.") }
            return
        }

        if (!isBluetoothSupported()) {
            isScanningFlag.set(false)
            _state.update {
                it.copy(
                    isScanning = false,
                    errorMessage = "This device does not report Bluetooth hardware support."
                )
            }
            return
        }

        if (!PermissionHelper.hasPermissions(context, PermissionScope.BLUETOOTH)) {
            isScanningFlag.set(false)
            _state.update {
                it.copy(
                    isScanning = false,
                    errorMessage = "Missing required Bluetooth permissions. Grant permission before scanning."
                )
            }
            return
        }

        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            isScanningFlag.set(false)
            _state.update {
                it.copy(
                    isScanning = false,
                    errorMessage = "Bluetooth adapter is turned off. Enable Bluetooth in system settings and retry."
                )
            }
            return
        }

        val leScanner = adapter.bluetoothLeScanner
        val startedAt = System.currentTimeMillis()
        discoveredMap.clear()
        _state.value = BluetoothScanUiState(
            isScanning = true,
            progress = 0.05f,
            findings = emptyList(),
            statusMessage = "Scanning BLE + Classic Bluetooth (${durationSeconds}s)...",
            errorMessage = null
        )

        activeAdapter = adapter

        // 1. Register Classic BR/EDR Bluetooth discovery receiver
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != BluetoothDevice.ACTION_FOUND) return
                @Suppress("DEPRECATION")
                val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    .let { if (it == Short.MIN_VALUE.toInt()) Int.MIN_VALUE else it }
                if (device != null) {
                    handleClassicDevice(device, rssi)
                }
            }
        }
        classicReceiver = receiver
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(BluetoothDevice.ACTION_FOUND),
                ContextCompat.RECEIVER_EXPORTED
            )
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            adapter.startDiscovery()
        }.onFailure { err ->
            Log.w(tag, "Classic discovery unavailable: ${err.message}")
        }

        // 2. Start BLE Scan if available
        if (leScanner != null) {
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    handleBleScanResult(result)
                }

                override fun onBatchScanResults(results: MutableList<ScanResult>) {
                    results.forEach(::handleBleScanResult)
                }

                override fun onScanFailed(errorCode: Int) {
                    Log.w(tag, "BLE ScanCallback error $errorCode")
                    if (discoveredMap.isEmpty()) {
                        stopScanInternal(
                            statusMessage = "Bluetooth scan failed.",
                            errorMessage = mapScanError(errorCode),
                            onCompleted = null
                        )
                    }
                }
            }

            val settings = ScanSettings.Builder()
                .setScanMode(
                    if (lowLatency) ScanSettings.SCAN_MODE_LOW_LATENCY
                    else ScanSettings.SCAN_MODE_BALANCED
                )
                .build()

            activeScanner = leScanner
            activeCallback = callback

            try {
                leScanner.startScan(emptyList(), settings, callback)
                Log.i(tag, "Started BLE + Classic scan (${durationSeconds}s)")
            } catch (se: SecurityException) {
                stopScanInternal(
                    statusMessage = "Bluetooth permission rejected by OS.",
                    errorMessage = "SecurityException starting BLE scan: ${se.message ?: "permission denied"}",
                    onCompleted = null
                )
                return
            } catch (t: Throwable) {
                stopScanInternal(
                    statusMessage = "Unable to start BLE scan.",
                    errorMessage = t.message ?: "Unexpected Bluetooth scanner error.",
                    onCompleted = null
                )
                return
            }
        }

        val clampedSeconds = durationSeconds.coerceIn(5, 30)
        scanTimerJob?.cancel()
        scanTimerJob = scope.launch {
            val totalSteps = clampedSeconds * 4
            for (step in 1..totalSteps) {
                if (!isScanningFlag.get()) return@launch
                delay(250L)
                _state.update { current ->
                    current.copy(progress = (step.toFloat() / totalSteps).coerceIn(0.05f, 0.99f))
                }
            }
            stopScanInternal(
                statusMessage = "Scan complete. Found ${discoveredMap.size} Bluetooth device(s).",
                errorMessage = null
            ) { list, completedAt ->
                onCompleted(list, startedAt, completedAt)
            }
        }
    }

    fun stopScan(onCompleted: (List<BluetoothDeviceFinding>, Long) -> Unit = { _, _ -> }) {
        if (!isScanningFlag.get()) return
        stopScanInternal(
            statusMessage = "Scan stopped by user. Found ${discoveredMap.size} Bluetooth device(s).",
            errorMessage = null
        ) { list, completedAt ->
            onCompleted(list, completedAt)
        }
    }

    fun clearResults() {
        if (isScanningFlag.get()) return
        discoveredMap.clear()
        _state.update {
            it.copy(
                findings = emptyList(),
                progress = 0f,
                statusMessage = "Cleared previous Bluetooth results.",
                errorMessage = null
            )
        }
    }

    fun release() {
        stopScanInternal(
            statusMessage = "Scanner released.",
            errorMessage = null,
            onCompleted = null
        )
    }

    @SuppressLint("MissingPermission")
    private fun handleClassicDevice(device: BluetoothDevice, rssi: Int) {
        val address = runCatching { device.address }.getOrNull() ?: return
        val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
        val btClass = runCatching { device.bluetoothClass }.getOrNull()
        val (classLabel, isCameraClass) = resolveBluetoothClassInfo(btClass)

        val existing = discoveredMap[address]
        val mergedName = existing?.deviceName ?: name
        val mergedRssi = if (rssi != Int.MIN_VALUE) rssi else (existing?.rssi ?: Int.MIN_VALUE)
        val mergedTransport = if (existing != null && existing.transportType == "BLE") "BLE + Classic" else "Classic BT"

        val classification = RiskClassifier.classifyBluetoothDevice(
            deviceName = mergedName,
            macAddress = address,
            rssi = mergedRssi,
            manufacturerId = existing?.manufacturerId,
            serviceUuids = existing?.serviceUuids.orEmpty(),
            isCameraDeviceClass = isCameraClass,
            deviceClassLabel = classLabel
        )

        val finding = BluetoothDeviceFinding(
            id = address,
            deviceName = mergedName,
            macAddress = address,
            macAvailabilityNote = "Visible (Classic/Dual Bluetooth)",
            rssi = mergedRssi,
            txPower = existing?.txPower,
            estimatedDistanceMeters = RiskClassifier.estimateBleDistanceMeters(mergedRssi, existing?.txPower),
            isConnectable = existing?.isConnectable ?: true,
            transportType = mergedTransport,
            deviceClassLabel = classLabel ?: existing?.deviceClassLabel,
            manufacturerId = existing?.manufacturerId,
            manufacturerName = existing?.manufacturerName ?: RiskClassifier.resolveMacOuiVendor(address),
            manufacturerDataHex = existing?.manufacturerDataHex,
            serviceUuids = existing?.serviceUuids.orEmpty(),
            advertisingFlags = existing?.advertisingFlags,
            riskLevel = classification.riskLevel,
            confidencePercent = classification.confidencePercent,
            classificationSummary = classification.summary,
            evidence = classification.evidence,
            lastSeenMillis = System.currentTimeMillis()
        )
        publishFinding(address, finding)
    }

    @SuppressLint("MissingPermission")
    private fun handleBleScanResult(result: ScanResult) {
        val device = result.device ?: return
        val address = runCatching { device.address }.getOrNull()
        val deviceId = address ?: "anon_${result.hashCode()}"
        val scanRecord = result.scanRecord

        val advertisedName = scanRecord?.deviceName?.takeIf { it.isNotBlank() }
            ?: runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
        val btClass = runCatching { device.bluetoothClass }.getOrNull()
        val (classLabel, isCameraClass) = resolveBluetoothClassInfo(btClass)

        val serviceUuids = scanRecord?.serviceUuids?.map { it.uuid.toString() }.orEmpty()

        var manufacturerId: Int? = null
        var manufacturerDataHex: String? = null
        val mfgData = scanRecord?.manufacturerSpecificData
        if (mfgData != null && mfgData.size() > 0) {
            manufacturerId = mfgData.keyAt(0)
            val bytes = mfgData.valueAt(0)
            manufacturerDataHex = bytes?.joinToString(" ") { "%02X".format(it) }
        }

        val txPower = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            result.txPower != ScanResult.TX_POWER_NOT_PRESENT
        ) {
            result.txPower
        } else {
            scanRecord?.txPowerLevel?.takeIf { it != Int.MIN_VALUE }
        }

        val isConnectable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            result.isConnectable
        } else {
            null
        }

        val existing = discoveredMap[deviceId]
        val finalName = advertisedName ?: existing?.deviceName
        val finalClassLabel = classLabel ?: existing?.deviceClassLabel
        val finalTransport = if (existing?.transportType?.contains("Classic") == true) "BLE + Classic" else "BLE"

        val classification = RiskClassifier.classifyBluetoothDevice(
            deviceName = finalName,
            macAddress = address,
            rssi = result.rssi,
            manufacturerId = manufacturerId,
            serviceUuids = serviceUuids,
            isCameraDeviceClass = isCameraClass,
            deviceClassLabel = finalClassLabel
        )

        val macNote = if (address != null) {
            "Visible (may be randomized by BLE privacy)"
        } else {
            "Unavailable under current OS/permission policy"
        }

        val finding = BluetoothDeviceFinding(
            id = deviceId,
            deviceName = finalName,
            macAddress = address,
            macAvailabilityNote = macNote,
            rssi = result.rssi,
            txPower = txPower,
            estimatedDistanceMeters = RiskClassifier.estimateBleDistanceMeters(result.rssi, txPower),
            isConnectable = isConnectable,
            transportType = finalTransport,
            deviceClassLabel = finalClassLabel,
            manufacturerId = manufacturerId,
            manufacturerName = RiskClassifier.resolveBleVendorName(manufacturerId)
                ?: RiskClassifier.resolveMacOuiVendor(address),
            manufacturerDataHex = manufacturerDataHex,
            serviceUuids = serviceUuids,
            advertisingFlags = scanRecord?.advertiseFlags?.takeIf { it >= 0 },
            riskLevel = classification.riskLevel,
            confidencePercent = classification.confidencePercent,
            classificationSummary = classification.summary,
            evidence = classification.evidence,
            lastSeenMillis = System.currentTimeMillis()
        )
        publishFinding(deviceId, finding)
    }

    private fun publishFinding(key: String, finding: BluetoothDeviceFinding) {
        discoveredMap[key] = finding
        val sorted = discoveredMap.values.sortedWith(
            compareByDescending<BluetoothDeviceFinding> { it.riskLevel.ordinal }
                .thenByDescending { it.confidencePercent }
                .thenByDescending { it.rssi }
        )

        _state.update { current ->
            current.copy(
                findings = sorted,
                statusMessage = "Scanning BLE + Classic... ${sorted.size} device(s) observed"
            )
        }
    }

    private fun resolveBluetoothClassInfo(btClass: BluetoothClass?): Pair<String?, Boolean> {
        if (btClass == null) return null to false
        return when (btClass.deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_CAMCORDER -> "Camcorder" to true
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_CAMERA -> "Video Camera" to true
            BluetoothClass.Device.AUDIO_VIDEO_VCR -> "Video Recorder" to true
            BluetoothClass.Device.COMPUTER_LAPTOP -> "Laptop / Computer" to false
            BluetoothClass.Device.COMPUTER_DESKTOP -> "Desktop Computer" to false
            BluetoothClass.Device.PHONE_SMART -> "Smartphone" to false
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> "Audio Accessory" to false
            BluetoothClass.Device.WEARABLE_WRIST_WATCH -> "Smartwatch" to false
            else -> when (btClass.majorDeviceClass) {
                BluetoothClass.Device.Major.IMAGING -> "Imaging Device" to true
                BluetoothClass.Device.Major.COMPUTER -> "Computer" to false
                BluetoothClass.Device.Major.PHONE -> "Phone" to false
                BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio/Video" to false
                else -> null to false
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScanInternal(
        statusMessage: String,
        errorMessage: String?,
        onCompleted: ((List<BluetoothDeviceFinding>, Long) -> Unit)?
    ) {
        scanTimerJob?.cancel()
        scanTimerJob = null

        val scanner = activeScanner
        val callback = activeCallback
        activeScanner = null
        activeCallback = null

        if (scanner != null && callback != null) {
            runCatching { scanner.stopScan(callback) }
        }

        val adapter = activeAdapter
        activeAdapter = null
        if (adapter != null) {
            runCatching { if (adapter.isDiscovering) adapter.cancelDiscovery() }
        }

        val receiver = classicReceiver
        classicReceiver = null
        if (receiver != null) {
            runCatching { context.unregisterReceiver(receiver) }
        }

        val wasScanning = isScanningFlag.getAndSet(false)
        val completedAt = System.currentTimeMillis()
        val sorted = discoveredMap.values.sortedWith(
            compareByDescending<BluetoothDeviceFinding> { it.riskLevel.ordinal }
                .thenByDescending { it.confidencePercent }
                .thenByDescending { it.rssi }
        )

        _state.update {
            it.copy(
                isScanning = false,
                progress = if (errorMessage == null) 1f else 0f,
                findings = sorted,
                statusMessage = statusMessage,
                errorMessage = errorMessage,
                lastScanCompletedAt = if (errorMessage == null) completedAt else it.lastScanCompletedAt
            )
        }

        if (wasScanning && errorMessage == null) {
            onCompleted?.invoke(sorted, completedAt)
        }
    }

    private fun mapScanError(errorCode: Int): String = when (errorCode) {
        ScanCallback.SCAN_FAILED_ALREADY_STARTED ->
            "BLE scan already started by system (code $errorCode)."
        ScanCallback.SCAN_FAILED_APPLICATION_REGISTRATION_FAILED ->
            "Android failed to register BLE scanner app (code $errorCode). Toggle Bluetooth and retry."
        ScanCallback.SCAN_FAILED_INTERNAL_ERROR ->
            "Internal Bluetooth stack error (code $errorCode)."
        ScanCallback.SCAN_FAILED_FEATURE_UNSUPPORTED ->
            "BLE scanning feature unsupported on this hardware (code $errorCode)."
        else -> "Bluetooth LE scan failed with error code $errorCode."
    }
}
