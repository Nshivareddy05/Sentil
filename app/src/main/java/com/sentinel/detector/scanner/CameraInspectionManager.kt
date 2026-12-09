package com.sentinel.detector.scanner

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.TextureView
import com.sentinel.detector.domain.classifier.RiskClassifier
import com.sentinel.detector.domain.model.CameraCapabilityInfo
import com.sentinel.detector.domain.model.CameraInspectionFinding
import com.sentinel.detector.domain.model.HotspotRegion
import com.sentinel.detector.domain.model.ScanSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

data class CameraInspectionUiState(
    val isCameraActive: Boolean = false,
    val selectedCameraId: String? = null,
    val availableCameras: List<CameraCapabilityInfo> = emptyList(),
    val torchEnabled: Boolean = false,
    val hasFlash: Boolean = false,
    val zoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val lowExposureEnabled: Boolean = false,
    val hotspots: List<HotspotRegion> = emptyList(),
    val peakLuminance: Int = 0,
    val meanLuminance: Int = 0,
    val previewAspectRatio: Float = 3f / 4f,
    val statusMessage: String = "Camera preview idle.",
    val errorMessage: String? = null
)

class CameraInspectionManager(
    private val context: Context
) {
    private val tag = "SentinelCamera2"
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    private val _state = MutableStateFlow(CameraInspectionUiState())
    val state: StateFlow<CameraInspectionUiState> = _state.asStateFlow()

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var previewBuilder: CaptureRequest.Builder? = null

    private var activeArraySize: Rect? = null
    private var maxDigitalZoom: Float = 1f
    private var minExposureCompensation: Int = 0

    private var activeSensitivity: Float = 0.65f
    private var activeIsInfrared: Boolean = false
    private var currentSensorOrientation: Int = 90
    private var currentIsFrontCamera: Boolean = false
    private val isOpeningOrOpen = AtomicBoolean(false)
    private val lastAnalyzedMillis = AtomicLong(0L)

    fun inspectCameraCapabilities(): List<CameraCapabilityInfo> {
        val manager = cameraManager ?: return emptyList()
        return runCatching {
            manager.cameraIdList.map { id ->
                val chars = manager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                val facingLabel = when (facing) {
                    CameraCharacteristics.LENS_FACING_BACK -> "Rear"
                    CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                    CameraCharacteristics.LENS_FACING_EXTERNAL -> "External"
                    else -> "Unknown"
                }
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val hwLevel = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                    else -> "UNKNOWN"
                }

                val capsInts = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList().orEmpty()
                val capNames = capsInts.map { cap ->
                    when (cap) {
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE -> "Standard RGB"
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR -> "Manual Sensor"
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW -> "RAW"
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT -> "Depth"
                        else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                            cap == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME
                        ) {
                            "Monochrome"
                        } else {
                            "Cap($cap)"
                        }
                    }
                }

                val maxIso = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.upper
                val isMonochrome = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    capsInts.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME)

                val likelyHasIrFilter = !isMonochrome
                val irNote = when {
                    isMonochrome -> "Monochrome sensor detected — may pass stronger near-IR light."
                    facing == CameraCharacteristics.LENS_FACING_FRONT ->
                        "Front camera — often has a lighter IR-cut filter than the rear camera on many phones; test with a TV remote to verify."
                    else ->
                        "Rear camera — typically has a strong IR-cut filter that blocks 850nm/940nm IR."
                }

                CameraCapabilityInfo(
                    cameraId = id,
                    lensFacingLabel = facingLabel,
                    hasFlash = hasFlash,
                    hardwareLevelLabel = hwLevel,
                    capabilities = capNames,
                    maxIso = maxIso,
                    likelyHasIrFilter = likelyHasIrFilter,
                    irFilterNote = irNote
                )
            }
        }.getOrDefault(emptyList()).also { list ->
            _state.update { it.copy(availableCameras = list) }
        }
    }

    fun updateAnalysisSettings(sensitivity: Float, isInfrared: Boolean) {
        activeSensitivity = sensitivity.coerceIn(0.1f, 1f)
        activeIsInfrared = isInfrared
    }

    @SuppressLint("MissingPermission")
    fun startCamera(
        textureView: TextureView,
        preferredCameraId: String? = null,
        isInfraredMode: Boolean,
        sensitivity: Float,
        startWithTorch: Boolean = false
    ) {
        activeIsInfrared = isInfraredMode
        activeSensitivity = sensitivity.coerceIn(0.1f, 1f)

        val cameras = _state.value.availableCameras.ifEmpty { inspectCameraCapabilities() }
        _state.update { it.copy(availableCameras = cameras) }

        if (cameras.isEmpty() || cameraManager == null) {
            _state.update {
                it.copy(errorMessage = "No Camera2 devices reported by Android hardware.")
            }
            return
        }

        if (!PermissionHelper.hasPermissions(context, PermissionScope.CAMERA)) {
            _state.update {
                it.copy(errorMessage = "Camera permission is required for live optical/IR inspection.")
            }
            return
        }

        val targetCamera = cameras.firstOrNull { it.cameraId == preferredCameraId }
            ?: if (isInfraredMode) {
                cameras.firstOrNull { it.capabilities.contains("Monochrome") }
                    ?: cameras.firstOrNull { it.lensFacingLabel == "Front" }
                    ?: cameras.first()
            } else {
                cameras.firstOrNull { it.lensFacingLabel == "Rear" && it.hasFlash }
                    ?: cameras.firstOrNull { it.lensFacingLabel == "Rear" }
                    ?: cameras.first()
            }

        if (!isOpeningOrOpen.compareAndSet(false, true)) {
            stopCamera()
            isOpeningOrOpen.set(true)
        }

        val surfaceTexture = textureView.surfaceTexture
        if (surfaceTexture == null) {
            isOpeningOrOpen.set(false)
            _state.update { it.copy(statusMessage = "Waiting for preview surface...") }
            return
        }

        startBackgroundThread()

        try {
            val chars = cameraManager.getCameraCharacteristics(targetCamera.cameraId)
            currentSensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            currentIsFrontCamera =
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT

            activeArraySize = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            maxDigitalZoom = (chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f)
                .coerceIn(1f, 4f)
            val aeRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            minExposureCompensation = if (aeRange != null && aeRange.lower < 0) {
                (aeRange.lower / 2).coerceAtLeast(aeRange.lower)
            } else {
                0
            }

            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val previewSize = choosePreviewSize(
                map?.getOutputSizes(SurfaceTexture::class.java) ?: arrayOf(Size(1280, 960))
            )
            surfaceTexture.setDefaultBufferSize(previewSize.width, previewSize.height)
            val pSurface = Surface(surfaceTexture)
            previewSurface = pSurface

            val analysisSize = chooseAnalysisSize(
                map?.getOutputSizes(ImageFormat.YUV_420_888) ?: arrayOf(Size(640, 480))
            )

            val reader = ImageReader.newInstance(
                analysisSize.width,
                analysisSize.height,
                ImageFormat.YUV_420_888,
                2
            ).apply {
                setOnImageAvailableListener({ r ->
                    val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                    try {
                        val now = System.currentTimeMillis()
                        if (now - lastAnalyzedMillis.get() >= 100L) {
                            lastAnalyzedMillis.set(now)
                            val yPlane = image.planes[0]
                            val buffer = yPlane.buffer
                            val bytes = ByteArray(buffer.remaining())
                            buffer.get(bytes)

                            val result = FrameAnalyzer.analyzeLuminancePlane(
                                yBytes = bytes,
                                width = image.width,
                                height = image.height,
                                rowStride = yPlane.rowStride,
                                pixelStride = yPlane.pixelStride,
                                sensitivity = activeSensitivity,
                                isInfraredMode = activeIsInfrared,
                                sensorOrientation = currentSensorOrientation,
                                mirrorHorizontal = currentIsFrontCamera
                            )
                            _state.update {
                                it.copy(
                                    hotspots = result.hotspots,
                                    peakLuminance = result.peakLuminance,
                                    meanLuminance = result.meanLuminance
                                )
                            }
                        }
                    } finally {
                        image.close()
                    }
                }, backgroundHandler)
            }
            imageReader = reader

            val initialTorch = startWithTorch && targetCamera.hasFlash && !isInfraredMode
            val aspect = if (currentSensorOrientation % 180 == 90) {
                previewSize.height.toFloat() / previewSize.width.toFloat()
            } else {
                previewSize.width.toFloat() / previewSize.height.toFloat()
            }

            _state.update {
                it.copy(
                    selectedCameraId = targetCamera.cameraId,
                    hasFlash = targetCamera.hasFlash,
                    torchEnabled = initialTorch,
                    zoomRatio = 1f,
                    maxZoomRatio = maxDigitalZoom,
                    lowExposureEnabled = false,
                    previewAspectRatio = aspect.coerceIn(0.55f, 1.5f),
                    errorMessage = null,
                    statusMessage = "Opening Camera ${targetCamera.cameraId} (${targetCamera.lensFacingLabel})..."
                )
            }

            Log.i(tag, "Opening Camera2 id=${targetCamera.cameraId} facing=${targetCamera.lensFacingLabel} analysis=${analysisSize.width}x${analysisSize.height}")

            cameraManager.openCamera(
                targetCamera.cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        cameraDevice = device
                        createCaptureSession(device, pSurface, reader.surface, initialTorch)
                    }

                    override fun onDisconnected(device: CameraDevice) {
                        device.close()
                        cameraDevice = null
                        isOpeningOrOpen.set(false)
                        _state.update {
                            it.copy(isCameraActive = false, statusMessage = "Camera disconnected.")
                        }
                    }

                    override fun onError(device: CameraDevice, error: Int) {
                        device.close()
                        cameraDevice = null
                        isOpeningOrOpen.set(false)
                        _state.update {
                            it.copy(
                                isCameraActive = false,
                                errorMessage = "Camera2 error code $error. Close other camera apps and retry."
                            )
                        }
                    }
                },
                backgroundHandler
            )
        } catch (se: SecurityException) {
            isOpeningOrOpen.set(false)
            _state.update { it.copy(errorMessage = "Camera permission denied: ${se.message}") }
        } catch (cae: CameraAccessException) {
            isOpeningOrOpen.set(false)
            _state.update { it.copy(errorMessage = "Camera access failed: ${cae.message}") }
        } catch (t: Throwable) {
            isOpeningOrOpen.set(false)
            _state.update { it.copy(errorMessage = "Camera initialization error: ${t.message}") }
        }
    }

    private fun createCaptureSession(
        device: CameraDevice,
        pSurface: Surface,
        analysisSurface: Surface,
        torchOn: Boolean
    ) {
        try {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(pSurface)
                addTarget(analysisSurface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                set(
                    CaptureRequest.FLASH_MODE,
                    if (torchOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
                )
            }
            previewBuilder = builder

            @Suppress("DEPRECATION")
            device.createCaptureSession(
                listOf(pSurface, analysisSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice == null) return
                        captureSession = session
                        runCatching {
                            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
                            _state.update {
                                it.copy(
                                    isCameraActive = true,
                                    statusMessage = "Live Camera2 analysis active",
                                    errorMessage = null
                                )
                            }
                        }.onFailure { err ->
                            _state.update {
                                it.copy(errorMessage = "Preview stream failed: ${err.message}")
                            }
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        _state.update {
                            it.copy(
                                isCameraActive = false,
                                errorMessage = "Failed to configure Camera2 capture session."
                            )
                        }
                    }
                },
                backgroundHandler
            )
        } catch (t: Throwable) {
            _state.update {
                it.copy(errorMessage = "Capture session error: ${t.message}")
            }
        }
    }

    fun setTorchEnabled(enabled: Boolean) {
        val current = _state.value
        if (!current.hasFlash) {
            _state.update { it.copy(torchEnabled = false, statusMessage = "Selected camera has no flash LED.") }
            return
        }
        applyRepeatingRequestUpdate { builder ->
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (enabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
            _state.update { it.copy(torchEnabled = enabled) }
        }
    }

    fun setZoomRatio(ratio: Float) {
        val clamped = ratio.coerceIn(1f, maxDigitalZoom)
        val sensorRect = activeArraySize ?: return
        applyRepeatingRequestUpdate { builder ->
            if (clamped <= 1.02f) {
                builder.set(CaptureRequest.SCALER_CROP_REGION, sensorRect)
            } else {
                val centerX = sensorRect.centerX()
                val centerY = sensorRect.centerY()
                val halfW = ((sensorRect.width() / clamped) / 2f).roundToInt()
                val halfH = ((sensorRect.height() / clamped) / 2f).roundToInt()
                builder.set(
                    CaptureRequest.SCALER_CROP_REGION,
                    Rect(centerX - halfW, centerY - halfH, centerX + halfW, centerY + halfH)
                )
            }
            _state.update { it.copy(zoomRatio = clamped) }
        }
    }

    fun setLowExposureEnabled(enabled: Boolean) {
        applyRepeatingRequestUpdate { builder ->
            builder.set(
                CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                if (enabled) minExposureCompensation else 0
            )
            _state.update { it.copy(lowExposureEnabled = enabled) }
        }
    }

    private fun applyRepeatingRequestUpdate(mutate: (CaptureRequest.Builder) -> Unit) {
        val session = captureSession ?: return
        val builder = previewBuilder ?: return
        runCatching {
            mutate(builder)
            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
        }.onFailure { err ->
            _state.update { it.copy(errorMessage = "Camera2 parameter update failed: ${err.message}") }
        }
    }

    fun captureInspectionSnapshot(isInfraredMode: Boolean): CameraInspectionFinding {
        val current = _state.value
        val cameraInfo = current.availableCameras.firstOrNull { it.cameraId == current.selectedCameraId }
        val classification = if (isInfraredMode) {
            RiskClassifier.classifyInfraredInspection(
                hotspotCount = current.hotspots.size,
                peakLuminance = current.peakLuminance,
                likelyHasIrFilter = cameraInfo?.likelyHasIrFilter ?: true
            )
        } else {
            RiskClassifier.classifyOpticalInspection(
                hotspotCount = current.hotspots.size,
                peakLuminance = current.peakLuminance,
                torchEnabled = current.torchEnabled
            )
        }

        val note = if (isInfraredMode) {
            cameraInfo?.irFilterNote ?: "IR sensitivity varies across phone camera sensors."
        } else {
            "Optical reflections are cues for close physical inspection, never standalone proof."
        }

        return CameraInspectionFinding(
            id = UUID.randomUUID().toString().take(8),
            source = if (isInfraredMode) ScanSource.INFRARED_INSPECTION else ScanSource.LENS_INSPECTION,
            cameraId = cameraInfo?.cameraId ?: "unknown",
            lensFacingLabel = cameraInfo?.lensFacingLabel ?: "Unknown",
            torchEnabled = current.torchEnabled,
            hotspotCount = current.hotspots.size,
            peakLuminance = current.peakLuminance,
            riskLevel = classification.riskLevel,
            confidencePercent = classification.confidencePercent,
            classificationSummary = classification.summary,
            evidence = classification.evidence,
            notes = note,
            timestampMillis = System.currentTimeMillis()
        )
    }

    fun stopCamera() {
        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.close() }
        captureSession = null
        previewBuilder = null

        runCatching { cameraDevice?.close() }
        cameraDevice = null

        runCatching { imageReader?.close() }
        imageReader = null

        runCatching { previewSurface?.release() }
        previewSurface = null

        stopBackgroundThread()
        isOpeningOrOpen.set(false)
        _state.update {
            it.copy(
                isCameraActive = false,
                torchEnabled = false,
                zoomRatio = 1f,
                lowExposureEnabled = false,
                hotspots = emptyList(),
                statusMessage = "Camera released."
            )
        }
    }

    private fun startBackgroundThread() {
        if (backgroundThread != null) return
        backgroundThread = HandlerThread("SentinelCamera2Thread").also {
            it.start()
            backgroundHandler = Handler(it.looper)
        }
    }

    private fun stopBackgroundThread() {
        val thread = backgroundThread
        backgroundThread = null
        backgroundHandler = null
        if (thread != null) {
            runCatching {
                thread.quitSafely()
                thread.join(400L)
            }
        }
    }

    private fun choosePreviewSize(sizes: Array<Size>): Size {
        return sizes
            .filter { it.width in 640..1920 && it.height in 480..1440 }
            .minByOrNull { kotlin.math.abs((it.width.toFloat() / it.height) - (4f / 3f)) }
            ?: sizes.firstOrNull()
            ?: Size(1280, 960)
    }

    private fun chooseAnalysisSize(sizes: Array<Size>): Size {
        return sizes
            .filter { it.width in 320..640 && it.height in 240..480 }
            .maxByOrNull { it.width * it.height }
            ?: sizes.minByOrNull { it.width * it.height }
            ?: Size(640, 480)
    }
}
