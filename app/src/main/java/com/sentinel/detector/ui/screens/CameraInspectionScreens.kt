package com.sentinel.detector.ui.screens

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sentinel.detector.domain.classifier.SignalGraphState
import com.sentinel.detector.domain.model.HotspotRegion
import com.sentinel.detector.scanner.CameraInspectionUiState
import com.sentinel.detector.scanner.MagnetometerState
import com.sentinel.detector.scanner.PermissionHelper
import com.sentinel.detector.scanner.PermissionScope
import com.sentinel.detector.ui.components.LiveDetectionGraphCard
import com.sentinel.detector.ui.components.SentinelCard
import com.sentinel.detector.ui.components.TransparentInfoBox
import com.sentinel.detector.ui.theme.CyberCyan
import com.sentinel.detector.ui.theme.ObsidianBg
import com.sentinel.detector.ui.theme.RiskHighCrimson
import com.sentinel.detector.ui.theme.RiskLowGreen
import com.sentinel.detector.ui.theme.RiskMediumAmber
import com.sentinel.detector.ui.theme.SlateBorder
import com.sentinel.detector.ui.theme.TextMuted
import com.sentinel.detector.ui.theme.TextPrimary
import com.sentinel.detector.ui.theme.TextSecondary

@Composable
fun LensInspectionScreen(
    cameraState: CameraInspectionUiState,
    magnetometerState: MagnetometerState,
    graphState: SignalGraphState,
    beepEnabled: Boolean,
    onToggleBeep: () -> Unit,
    sensitivity: Float,
    keepScreenAwake: Boolean,
    onRequestCameraPermission: (() -> Unit) -> Unit,
    onStartPreview: (TextureView, String?, Boolean, Boolean) -> Unit,
    onStopCamera: () -> Unit,
    onToggleTorch: (Boolean) -> Unit,
    onSetZoom: (Float) -> Unit,
    onToggleLowExposure: (Boolean) -> Unit,
    onStartMagnetometer: () -> Unit,
    onStopMagnetometer: () -> Unit,
    onResetMagnetometer: () -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onSaveSnapshot: () -> Unit
) {
    var snapshotSavedBanner by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onStartMagnetometer()
        onDispose { onStopMagnetometer() }
    }

    CameraInspectionScaffold(
        isInfraredMode = false,
        cameraState = cameraState,
        graphState = graphState,
        beepEnabled = beepEnabled,
        onToggleBeep = onToggleBeep,
        sensitivity = sensitivity,
        keepScreenAwake = keepScreenAwake,
        accentColor = RiskMediumAmber,
        onRequestCameraPermission = onRequestCameraPermission,
        onStartPreview = onStartPreview,
        onStopCamera = onStopCamera,
        onSetZoom = onSetZoom,
        onToggleLowExposure = onToggleLowExposure,
        onSensitivityChange = onSensitivityChange,
        onSaveSnapshot = {
            onSaveSnapshot()
            snapshotSavedBanner = true
        },
        controlsExtra = {
            if (cameraState.hasFlash) {
                OutlinedButton(
                    onClick = { onToggleTorch(!cameraState.torchEnabled) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (cameraState.torchEnabled) RiskMediumAmber else SlateBorder
                    )
                ) {
                    Icon(
                        imageVector = if (cameraState.torchEnabled) Icons.Default.FlashlightOn else Icons.Default.FlashOff,
                        contentDescription = null,
                        tint = if (cameraState.torchEnabled) RiskMediumAmber else TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (cameraState.torchEnabled) " Flash ON" else " Flash OFF",
                        color = if (cameraState.torchEnabled) RiskMediumAmber else TextPrimary
                    )
                }
            }
        },
        guidanceContent = {
            if (snapshotSavedBanner) {
                TransparentInfoBox(
                    title = "Snapshot Recorded Locally",
                    body = "Saved current lens inspection summary (${cameraState.hotspots.size} candidate region(s)) to Dashboard & History.",
                    tint = RiskLowGreen
                )
            }

            if (magnetometerState.isAvailable) {
                SentinelCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "MAGNETIC ANOMALY (µT)",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyberCyan
                            )
                            TextButton(onClick = onResetMagnetometer) {
                                Text("Zero", color = CyberCyan)
                            }
                        }
                        val spike = magnetometerState.deltaUt >= 25f
                        Text(
                            text = "${String.format("%.1f", magnetometerState.magnitudeUt)} µT  •  Δ +${String.format("%.1f", magnetometerState.deltaUt)} µT",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                            color = if (spike) RiskHighCrimson else TextPrimary
                        )
                    }
                }
            }

            SentinelCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "HOW TO SPOT SMALL WEBCAM & PINHOLE LENSES",
                        style = MaterialTheme.typography.labelMedium,
                        color = RiskMediumAmber
                    )
                    ChecklistLine("1. Keep Flash ON, tap 2x or 3x zoom, and try Low EV to cut background glare.")
                    ChecklistLine("2. Hold the phone 20–40 cm from dark bezels (laptop webcam, clock, charger, vent) and tilt gently so the flashlight reflects back off the tiny glass lens.")
                    ChecklistLine("3. Amber target circles + graph spikes + beep mark compact lens reflections.")
                }
            }

            TransparentInfoBox(
                title = "Optical Reflection Is Not Proof",
                body = "Glass, mirrors, polished metal, screw heads, and glossy plastic naturally create reflections. A reflection alone never proves a hidden camera exists.",
                icon = Icons.Default.Warning,
                tint = RiskMediumAmber
            )
        }
    )
}

@Composable
fun InfraredInspectionScreen(
    cameraState: CameraInspectionUiState,
    graphState: SignalGraphState,
    beepEnabled: Boolean,
    onToggleBeep: () -> Unit,
    sensitivity: Float,
    keepScreenAwake: Boolean,
    onRequestCameraPermission: (() -> Unit) -> Unit,
    onStartPreview: (TextureView, String?, Boolean, Boolean) -> Unit,
    onStopCamera: () -> Unit,
    onSetZoom: (Float) -> Unit,
    onToggleLowExposure: (Boolean) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onSaveSnapshot: () -> Unit
) {
    var snapshotSavedBanner by remember { mutableStateOf(false) }
    val activeCamera = cameraState.availableCameras.firstOrNull {
        it.cameraId == cameraState.selectedCameraId
    }

    CameraInspectionScaffold(
        isInfraredMode = true,
        cameraState = cameraState,
        graphState = graphState,
        beepEnabled = beepEnabled,
        onToggleBeep = onToggleBeep,
        sensitivity = sensitivity,
        keepScreenAwake = keepScreenAwake,
        accentColor = RiskLowGreen,
        onRequestCameraPermission = onRequestCameraPermission,
        onStartPreview = onStartPreview,
        onStopCamera = onStopCamera,
        onSetZoom = onSetZoom,
        onToggleLowExposure = onToggleLowExposure,
        onSensitivityChange = onSensitivityChange,
        onSaveSnapshot = {
            onSaveSnapshot()
            snapshotSavedBanner = true
        },
        controlsExtra = {},
        guidanceContent = {
            if (snapshotSavedBanner) {
                TransparentInfoBox(
                    title = "IR Inspection Snapshot Recorded",
                    body = "Saved current IR check (${cameraState.hotspots.size} candidate spot(s)) to Dashboard & History.",
                    tint = RiskLowGreen
                )
            }

            if (activeCamera != null) {
                SentinelCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "CAMERA2 SENSOR (ID ${activeCamera.cameraId})",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyberCyan
                        )
                        Text(
                            text = "Lens: ${activeCamera.lensFacingLabel}  •  Level: ${activeCamera.hardwareLevelLabel}  •  Max ISO: ${activeCamera.maxIso ?: "N/A"}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = TextPrimary
                        )
                        Text(
                            text = activeCamera.irFilterNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = RiskLowGreen
                        )
                    }
                }
            }

            TransparentInfoBox(
                title = "Hardware Limitations & False Positives",
                body = "Most rear smartphone cameras filter 850nm/940nm night-vision IR LEDs, and standard laptop webcams do not emit IR unless equipped with Windows Hello IR. Switch to the Front camera chip above and press a TV remote button toward it in darkness to test your phone's IR sensitivity.",
                icon = Icons.Default.RemoveRedEye,
                tint = RiskMediumAmber
            )
        }
    )
}

@Composable
private fun CameraInspectionScaffold(
    isInfraredMode: Boolean,
    cameraState: CameraInspectionUiState,
    graphState: SignalGraphState,
    beepEnabled: Boolean,
    onToggleBeep: () -> Unit,
    sensitivity: Float,
    keepScreenAwake: Boolean,
    accentColor: Color,
    onRequestCameraPermission: (() -> Unit) -> Unit,
    onStartPreview: (TextureView, String?, Boolean, Boolean) -> Unit,
    onStopCamera: () -> Unit,
    onSetZoom: (Float) -> Unit,
    onToggleLowExposure: (Boolean) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onSaveSnapshot: () -> Unit,
    controlsExtra: @Composable () -> Unit,
    guidanceContent: @Composable () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current

    var hasPermission by remember {
        mutableStateOf(PermissionHelper.hasPermissions(context, PermissionScope.CAMERA))
    }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var preferredCameraId by remember(isInfraredMode) { mutableStateOf<String?>(null) }

    DisposableEffect(keepScreenAwake) {
        val previous = view.keepScreenOn
        view.keepScreenOn = keepScreenAwake
        onDispose { view.keepScreenOn = previous }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    hasPermission = PermissionHelper.hasPermissions(context, PermissionScope.CAMERA)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    onStopCamera()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onStopCamera()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isInfraredMode && cameraState.availableCameras.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(cameraState.availableCameras) { cam ->
                        val selected = (preferredCameraId ?: cameraState.selectedCameraId) == cam.cameraId
                        FilterChip(
                            selected = selected,
                            onClick = {
                                preferredCameraId = cam.cameraId
                                textureViewRef?.let { tv ->
                                    if (tv.isAvailable && hasPermission) {
                                        onStartPreview(tv, cam.cameraId, true, false)
                                    }
                                }
                            },
                            label = { Text("Cam ${cam.cameraId}: ${cam.lensFacingLabel}") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accentColor.copy(alpha = 0.2f),
                                selectedLabelColor = accentColor
                            )
                        )
                    }
                }
            }
        }

        item {
            if (!hasPermission) {
                SentinelCard {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = "Camera Permission Needed",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Grant Camera permission to view live optical/IR detection and graph spikes. No photos or videos are ever saved.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Button(
                            onClick = {
                                onRequestCameraPermission {
                                    hasPermission = PermissionHelper.hasPermissions(context, PermissionScope.CAMERA)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = ObsidianBg
                            )
                        ) {
                            Text("Enable Camera Preview", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                // Compact viewfinder so BOTH camera feed AND live graph fit on one screen without scrolling
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianBg)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(
                                        surface: SurfaceTexture,
                                        width: Int,
                                        height: Int
                                    ) {
                                        onStartPreview(
                                            this@apply,
                                            preferredCameraId,
                                            isInfraredMode,
                                            !isInfraredMode
                                        )
                                    }

                                    override fun onSurfaceTextureSizeChanged(
                                        surface: SurfaceTexture,
                                        width: Int,
                                        height: Int
                                    ) = Unit

                                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                        onStopCamera()
                                        return true
                                    }

                                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                                }
                                textureViewRef = this
                            }
                        },
                        update = { tv ->
                            textureViewRef = tv
                        }
                    )

                    HotspotOverlayCanvas(
                        hotspots = cameraState.hotspots,
                        ringColor = accentColor,
                        modifier = Modifier.fillMaxSize()
                    )

                    Surface(
                        color = ObsidianBg.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, SlateBorder),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = if (cameraState.errorMessage != null) {
                                cameraState.errorMessage
                            } else {
                                "Spots: ${cameraState.hotspots.size}  •  Peak: ${cameraState.peakLuminance}  •  ${String.format("%.1fx", cameraState.zoomRatio)}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (cameraState.errorMessage != null) MaterialTheme.colorScheme.error else TextPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        if (hasPermission) {
            item {
                LiveDetectionGraphCard(
                    graphState = graphState,
                    beepEnabled = beepEnabled,
                    onToggleBeep = onToggleBeep
                )
            }

            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val zoomSteps = listOf(1f, 2f, 3f, 4f).filter { it <= cameraState.maxZoomRatio + 0.05f }
                    items(zoomSteps) { z ->
                        val active = kotlin.math.abs(cameraState.zoomRatio - z) < 0.25f
                        FilterChip(
                            selected = active,
                            onClick = { onSetZoom(z) },
                            label = { Text("${z.toInt()}x") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyberCyan.copy(alpha = 0.2f),
                                selectedLabelColor = CyberCyan
                            )
                        )
                    }
                    item {
                        FilterChip(
                            selected = cameraState.lowExposureEnabled,
                            onClick = { onToggleLowExposure(!cameraState.lowExposureEnabled) },
                            label = { Text(if (cameraState.lowExposureEnabled) "Low EV ON" else "Low EV") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accentColor.copy(alpha = 0.2f),
                                selectedLabelColor = accentColor
                            )
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    controlsExtra()
                    Button(
                        onClick = onSaveSnapshot,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyberCyan,
                            contentColor = ObsidianBg
                        )
                    ) {
                        Text("Log Snapshot", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            item {
                SentinelCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Highlight Sensitivity",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "${(sensitivity * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = accentColor
                            )
                        }
                        Slider(
                            value = sensitivity,
                            onValueChange = onSensitivityChange,
                            valueRange = 0.1f..1.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = accentColor,
                                activeTrackColor = accentColor
                            )
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                guidanceContent()
            }
        }
    }
}

@Composable
private fun HotspotOverlayCanvas(
    hotspots: List<HotspotRegion>,
    ringColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        hotspots.forEach { spot ->
            val cx = spot.normalizedX * size.width
            val cy = spot.normalizedY * size.height
            val radius = (spot.normalizedRadius * size.minDimension).coerceAtLeast(18f)
            drawCircle(
                color = ringColor,
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = 4f)
            )
            drawCircle(
                color = ringColor.copy(alpha = 0.18f),
                radius = radius,
                center = Offset(cx, cy)
            )
        }
    }
}

@Composable
private fun ChecklistLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary
    )
}
