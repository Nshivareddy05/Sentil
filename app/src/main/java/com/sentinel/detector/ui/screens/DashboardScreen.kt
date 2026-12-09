package com.sentinel.detector.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sentinel.detector.domain.classifier.SignalGraphState
import com.sentinel.detector.domain.model.HardwareStatus
import com.sentinel.detector.domain.model.RiskLevel
import com.sentinel.detector.domain.model.UnifiedFinding
import com.sentinel.detector.scanner.MagnetometerState
import com.sentinel.detector.ui.components.EvidenceExpandableSection
import com.sentinel.detector.ui.components.LiveDetectionGraphCard
import com.sentinel.detector.ui.components.RiskBadge
import com.sentinel.detector.ui.components.SentinelCard
import com.sentinel.detector.ui.components.TransparentInfoBox
import com.sentinel.detector.ui.components.formatTimestamp
import com.sentinel.detector.ui.theme.CyberBlue
import com.sentinel.detector.ui.theme.CyberCyan
import com.sentinel.detector.ui.theme.ObsidianBg
import com.sentinel.detector.ui.theme.RiskHighBg
import com.sentinel.detector.ui.theme.RiskHighCrimson
import com.sentinel.detector.ui.theme.RiskLowBg
import com.sentinel.detector.ui.theme.RiskLowGreen
import com.sentinel.detector.ui.theme.RiskMediumAmber
import com.sentinel.detector.ui.theme.RiskMediumBg
import com.sentinel.detector.ui.theme.SlateBorder
import com.sentinel.detector.ui.theme.SlateSurfaceElevated
import com.sentinel.detector.ui.theme.TextMuted
import com.sentinel.detector.ui.theme.TextPrimary
import com.sentinel.detector.ui.theme.TextSecondary

@Composable
fun DashboardScreen(
    hardwareStatus: HardwareStatus,
    graphState: SignalGraphState,
    magnetometerState: MagnetometerState,
    beepEnabled: Boolean,
    isQuickScanRunning: Boolean,
    findings: List<UnifiedFinding>,
    selectedFilter: RiskLevel?,
    onSelectFilter: (RiskLevel?) -> Unit,
    onToggleBeep: () -> Unit,
    onResetSweepBaseline: () -> Unit,
    onQuickScanNearby: () -> Unit,
    onNavigateBluetooth: () -> Unit,
    onNavigateWifi: () -> Unit,
    onNavigateLens: () -> Unit,
    onNavigateInfrared: () -> Unit,
    onNavigateHistory: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigatePrivacy: () -> Unit
) {
    val highCount = findings.count { it.riskLevel == RiskLevel.HIGH }
    val medCount = findings.count { it.riskLevel == RiskLevel.MEDIUM }
    val lowCount = findings.count { it.riskLevel == RiskLevel.LOW }

    val filtered = if (selectedFilter == null) {
        findings
    } else {
        findings.filter { it.riskLevel == selectedFilter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            LiveDetectionGraphCard(
                graphState = graphState,
                beepEnabled = beepEnabled,
                onToggleBeep = onToggleBeep
            )
        }

        if (magnetometerState.isAvailable) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Live Sweep Sensor: ${String.format("%.0f", magnetometerState.magnitudeUt)} µT (Δ +${String.format("%.0f", magnetometerState.deltaUt)} µT)",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = TextSecondary
                    )
                    Surface(
                        color = SlateSurfaceElevated,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, SlateBorder),
                        modifier = Modifier.clickable(onClick = onResetSweepBaseline)
                    ) {
                        Text(
                            text = "Zero",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyberCyan,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onNavigateLens,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RiskMediumAmber,
                        contentColor = ObsidianBg
                    )
                ) {
                    Text(
                        text = "Lens Camera Check",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                OutlinedButton(
                    onClick = onQuickScanNearby,
                    enabled = !isQuickScanRunning,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CyberCyan)
                ) {
                    Text(
                        text = if (isQuickScanRunning) "Scanning..." else "Scan Wi-Fi + BT",
                        color = CyberCyan,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RiskMetricTile("HIGH", highCount, RiskHighCrimson, RiskHighBg, Modifier.weight(1f))
                RiskMetricTile("MEDIUM", medCount, RiskMediumAmber, RiskMediumBg, Modifier.weight(1f))
                RiskMetricTile("LOW", lowCount, RiskLowGreen, RiskLowBg, Modifier.weight(1f))
            }
        }

        item {
            Text(
                text = "ALL DETECTORS",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
            Spacer(modifier = Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionCard(
                        title = "Bluetooth",
                        subtitle = if (hardwareStatus.isBluetoothEnabled) "Ready" else "Turn BT ON",
                        icon = Icons.AutoMirrored.Filled.BluetoothSearching,
                        accent = CyberCyan,
                        onClick = onNavigateBluetooth,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionCard(
                        title = "Wi-Fi",
                        subtitle = hardwareStatus.wifiSummary.ssid ?: "AP & LAN scan",
                        icon = Icons.Default.WifiFind,
                        accent = CyberBlue,
                        onClick = onNavigateWifi,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionCard(
                        title = "Lens + Flash",
                        subtitle = "Camera + live graph",
                        icon = Icons.Default.CameraAlt,
                        accent = RiskMediumAmber,
                        onClick = onNavigateLens,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionCard(
                        title = "Infrared",
                        subtitle = "IR light check",
                        icon = Icons.Default.RemoveRedEye,
                        accent = RiskLowGreen,
                        onClick = onNavigateInfrared,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmallUtilityPill("History", Icons.Default.History, onNavigateHistory, Modifier.weight(1f))
                SmallUtilityPill("Settings", Icons.Default.Settings, onNavigateSettings, Modifier.weight(1f))
                SmallUtilityPill("Privacy", Icons.Default.Lock, onNavigatePrivacy, Modifier.weight(1f))
            }
        }

        item {
            Text(
                text = "RESULTS (${filtered.size})",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedFilter == null,
                        onClick = { onSelectFilter(null) },
                        label = { Text("All (${findings.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyberCyan.copy(alpha = 0.18f),
                            selectedLabelColor = CyberCyan
                        )
                    )
                }
                RiskLevel.entries.reversed().forEach { level ->
                    val count = findings.count { it.riskLevel == level }
                    item {
                        FilterChip(
                            selected = selectedFilter == level,
                            onClick = { onSelectFilter(if (selectedFilter == level) null else level) },
                            label = { Text("${level.label} ($count)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyberCyan.copy(alpha = 0.18f),
                                selectedLabelColor = CyberCyan
                            )
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                TransparentInfoBox(
                    title = "Move Phone or Start a Check",
                    body = "Move your phone near electronics to watch live EM field changes on the graph, tap Lens Camera Check for flashlight + optical reflection detection, or tap Scan Wi-Fi + BT."
                )
            }
        } else {
            items(filtered, key = { it.id }) { finding ->
                SentinelCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${finding.source.displayName.uppercase()} • ${formatTimestamp(finding.timestampMillis)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyberCyan
                                )
                                Text(
                                    text = finding.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = finding.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                            RiskBadge(finding.riskLevel, finding.confidencePercent)
                        }

                        Text(
                            text = finding.classificationSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )

                        EvidenceExpandableSection(
                            evidence = finding.evidence,
                            metadata = finding.technicalMetadata
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RiskMetricTile(
    label: String,
    count: Int,
    fg: Color,
    bg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = fg
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg
            )
        }
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        color = SlateSurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = accent,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SmallUtilityPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        color = SlateSurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = CyberCyan,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = TextPrimary
            )
        }
    }
}
