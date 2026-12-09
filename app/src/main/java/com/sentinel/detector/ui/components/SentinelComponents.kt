package com.sentinel.detector.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sentinel.detector.domain.model.DetectionEvidence
import com.sentinel.detector.domain.model.RiskLevel
import com.sentinel.detector.scanner.PermissionRationale
import com.sentinel.detector.ui.theme.CyberCyan
import com.sentinel.detector.ui.theme.ObsidianBg
import com.sentinel.detector.ui.theme.RiskHighBg
import com.sentinel.detector.ui.theme.RiskHighCrimson
import com.sentinel.detector.ui.theme.RiskLowBg
import com.sentinel.detector.ui.theme.RiskLowGreen
import com.sentinel.detector.ui.theme.RiskMediumAmber
import com.sentinel.detector.ui.theme.RiskMediumBg
import com.sentinel.detector.ui.theme.SlateBorder
import com.sentinel.detector.ui.theme.SlateSurface
import com.sentinel.detector.ui.theme.SlateSurfaceElevated
import com.sentinel.detector.ui.theme.TextMuted
import com.sentinel.detector.ui.theme.TextPrimary
import com.sentinel.detector.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun riskColors(risk: RiskLevel): Pair<Color, Color> = when (risk) {
    RiskLevel.LOW -> RiskLowGreen to RiskLowBg
    RiskLevel.MEDIUM -> RiskMediumAmber to RiskMediumBg
    RiskLevel.HIGH -> RiskHighCrimson to RiskHighBg
}

@Composable
fun RiskBadge(riskLevel: RiskLevel, confidencePercent: Int? = null) {
    val (fg, bg) = riskColors(riskLevel)
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.55f))
    ) {
        val text = if (confidencePercent != null) {
            "${riskLevel.label.uppercase()} • $confidencePercent%"
        } else {
            riskLevel.label.uppercase()
        }
        Text(
            text = text,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SentinelCard(
    modifier: Modifier = Modifier,
    borderColor: Color = SlateBorder,
    containerColor: Color = SlateSurface,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
fun ScanStatusBanner(
    isScanning: Boolean,
    progress: Float,
    statusMessage: String,
    errorMessage: String?,
    accentColor: Color = CyberCyan
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    SentinelCard(
        borderColor = when {
            errorMessage != null -> RiskHighCrimson.copy(alpha = 0.7f)
            isScanning -> accentColor.copy(alpha = 0.7f)
            else -> SlateBorder
        },
        containerColor = SlateSurfaceElevated
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .alpha(if (isScanning) pulseAlpha else 1f)
                        .background(
                            when {
                                errorMessage != null -> RiskHighCrimson
                                isScanning -> accentColor
                                else -> RiskLowGreen
                            }
                        )
                )
                Text(
                    text = if (isScanning) "ACTIVE SCAN" else "STATUS",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (errorMessage != null) RiskHighCrimson else accentColor
                )
            }

            Text(
                text = errorMessage ?: statusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = if (errorMessage != null) RiskHighCrimson else TextPrimary
            )

            if (isScanning || progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = accentColor,
                    trackColor = SlateBorder
                )
            }
        }
    }
}

@Composable
fun TransparentInfoBox(
    title: String,
    body: String,
    icon: ImageVector = Icons.Default.Info,
    tint: Color = CyberCyan
) {
    Surface(
        color = tint.copy(alpha = 0.08f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = tint
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
fun EvidenceExpandableSection(
    evidence: List<DetectionEvidence>,
    metadata: List<Pair<String, String>> = emptyList(),
    defaultExpanded: Boolean = false
) {
    var expanded by remember { mutableStateOf(defaultExpanded) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (expanded) "Hide technical details & rationale" else "Inspect evidence & technical metadata",
                style = MaterialTheme.typography.labelMedium,
                color = CyberCyan
            )
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = CyberCyan,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                if (evidence.isEmpty()) {
                    Text(
                        text = "No camera-specific heuristic indicators matched. Classified as Low (unknown device).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    evidence.forEach { item ->
                        Surface(
                            color = ObsidianBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, SlateBorder)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "${item.category.displayName} • ${item.ruleId}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyberCyan
                                )
                                Text(
                                    text = item.summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = item.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }

                if (metadata.isNotEmpty()) {
                    Surface(
                        color = ObsidianBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SlateBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            metadata.forEach { (k, v) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = k,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = v,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PermissionRationaleDialog(
    rationale: PermissionRationale,
    onConfirmRequest: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        icon = {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = CyberCyan
            )
        },
        title = {
            Text(text = rationale.title, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = rationale.explanation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                Surface(
                    color = RiskLowBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, RiskLowGreen.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = rationale.privacyGuarantee,
                        style = MaterialTheme.typography.bodySmall,
                        color = RiskLowGreen,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Text(
                    text = "Android permissions requested: ${rationale.permissions.joinToString { it.substringAfterLast('.') }}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmRequest,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyberCyan,
                    contentColor = ObsidianBg
                )
            ) {
                Text("Continue & Grant")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ActionButtonRow(
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    primaryEnabled: Boolean = true,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    secondaryEnabled: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            onClick = onPrimaryClick,
            enabled = primaryEnabled,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = CyberCyan,
                contentColor = ObsidianBg
            )
        ) {
            Text(primaryLabel, fontWeight = FontWeight.SemiBold)
        }
        if (secondaryLabel != null && onSecondaryClick != null) {
            OutlinedButton(
                onClick = onSecondaryClick,
                enabled = secondaryEnabled,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SlateBorder)
            ) {
                Text(secondaryLabel, color = TextPrimary)
            }
        }
    }
}

fun formatTimestamp(millis: Long): String {
    val formatter = SimpleDateFormat("MMM dd, HH:mm:ss", Locale.getDefault())
    return formatter.format(Date(millis))
}

@Composable
fun LiveDetectionGraphCard(
    graphState: com.sentinel.detector.domain.classifier.SignalGraphState,
    beepEnabled: Boolean,
    onToggleBeep: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = when (graphState.currentRisk) {
        RiskLevel.HIGH -> RiskHighCrimson
        RiskLevel.MEDIUM -> RiskMediumAmber
        RiskLevel.LOW -> RiskLowGreen
    }

    SentinelCard(
        modifier = modifier,
        borderColor = activeColor.copy(alpha = 0.55f),
        containerColor = SlateSurfaceElevated
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LIVE SIGNAL GRAPH",
                        style = MaterialTheme.typography.labelMedium,
                        color = activeColor
                    )
                    Text(
                        text = graphState.latestAlertLabel?.let { "Alert: $it" }
                            ?: "Calm — no camera-type indicators",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }

                Surface(
                    color = if (beepEnabled) activeColor.copy(alpha = 0.16f) else ObsidianBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (beepEnabled) activeColor else SlateBorder),
                    modifier = Modifier.clickable(onClick = onToggleBeep)
                ) {
                    Text(
                        text = if (beepEnabled) "Beep: ON" else "Beep: OFF",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (beepEnabled) activeColor else TextMuted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianBg)
            ) {
                androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val padY = 12f
                    val usableH = (h - padY * 2f).coerceAtLeast(1f)

                    // Threshold guide lines (30% Medium, 65% High)
                    val medY = h - padY - (0.30f * usableH)
                    val highY = h - padY - (0.65f * usableH)
                    drawLine(
                        color = RiskMediumAmber.copy(alpha = 0.25f),
                        start = androidx.compose.ui.geometry.Offset(0f, medY),
                        end = androidx.compose.ui.geometry.Offset(w, medY),
                        strokeWidth = 2f
                    )
                    drawLine(
                        color = RiskHighCrimson.copy(alpha = 0.25f),
                        start = androidx.compose.ui.geometry.Offset(0f, highY),
                        end = androidx.compose.ui.geometry.Offset(w, highY),
                        strokeWidth = 2f
                    )

                    val pts = graphState.points
                    if (pts.isNotEmpty()) {
                        val maxSlots = 39f
                        val stepX = w / maxSlots
                        val startOffset = (maxSlots - (pts.size - 1).coerceAtLeast(0)) * stepX

                        val path = androidx.compose.ui.graphics.Path()
                        val fillPath = androidx.compose.ui.graphics.Path()

                        pts.forEachIndexed { idx, p ->
                            val x = startOffset + idx * stepX
                            val y = h - padY - ((p.levelPercent / 100f) * usableH)
                            if (idx == 0) {
                                path.moveTo(x, y)
                                fillPath.moveTo(x, h)
                                fillPath.lineTo(x, y)
                            } else {
                                path.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        val lastX = startOffset + (pts.size - 1) * stepX
                        fillPath.lineTo(lastX, h)
                        fillPath.close()

                        drawPath(
                            path = fillPath,
                            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                colors = listOf(
                                    activeColor.copy(alpha = 0.35f),
                                    activeColor.copy(alpha = 0.02f)
                                )
                            )
                        )
                        drawPath(
                            path = path,
                            color = activeColor,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f)
                        )

                        pts.forEachIndexed { idx, p ->
                            if (p.riskLevel != RiskLevel.LOW) {
                                val x = startOffset + idx * stepX
                                val y = h - padY - ((p.levelPercent / 100f) * usableH)
                                val dotColor = if (p.riskLevel == RiskLevel.HIGH) RiskHighCrimson else RiskMediumAmber
                                drawCircle(
                                    color = dotColor,
                                    radius = 7f,
                                    center = androidx.compose.ui.geometry.Offset(x, y)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "${graphState.currentPercent}% • Alerts: ${graphState.totalSpikes}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                )
            }

            Text(
                text = "Green = calm • Amber spike = suspicious / lens glint • Red spike = multiple camera indicators",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}
