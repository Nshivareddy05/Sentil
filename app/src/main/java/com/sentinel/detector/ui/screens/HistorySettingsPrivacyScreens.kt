package com.sentinel.detector.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sentinel.detector.domain.model.AppSettings
import com.sentinel.detector.domain.model.ScanSession
import com.sentinel.detector.scanner.PermissionHelper
import com.sentinel.detector.scanner.PermissionScope
import com.sentinel.detector.ui.components.SentinelCard
import com.sentinel.detector.ui.components.TransparentInfoBox
import com.sentinel.detector.ui.components.formatTimestamp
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
import com.sentinel.detector.ui.theme.TextMuted
import com.sentinel.detector.ui.theme.TextPrimary
import com.sentinel.detector.ui.theme.TextSecondary

@Composable
fun HistoryScreen(
    sessions: List<ScanSession>,
    onDeleteSession: (String) -> Unit,
    onClearAll: () -> Unit
) {
    var confirmClearAll by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "LOCAL SCAN HISTORY",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyberCyan
                    )
                    Text(
                        text = "${sessions.size} saved session(s)",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                if (sessions.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { confirmClearAll = true },
                        border = BorderStroke(1.dp, RiskHighCrimson.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Clear All", color = RiskHighCrimson)
                    }
                }
            }
        }

        if (sessions.isEmpty()) {
            item {
                TransparentInfoBox(
                    title = "No Saved Scans Yet",
                    body = "Completed Bluetooth, Wi-Fi, and logged Camera inspection snapshots are stored exclusively on your device in local DataStore preferences."
                )
            }
        } else {
            items(sessions, key = { it.id }) { session ->
                SentinelCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${session.source.displayName.uppercase()} • ${formatTimestamp(session.completedAtMillis)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyberCyan
                                )
                                Text(
                                    text = session.summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }
                            IconButton(onClick = { onDeleteSession(session.id) }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete session",
                                    tint = TextMuted
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniCountPill("High: ${session.highRiskCount}", RiskHighCrimson, RiskHighBg)
                            MiniCountPill("Med: ${session.mediumRiskCount}", RiskMediumAmber, RiskMediumBg)
                            MiniCountPill("Low: ${session.lowRiskCount}", RiskLowGreen, RiskLowBg)
                        }

                        if (session.highlights.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                session.highlights.forEach { h ->
                                    Text(
                                        text = "• $h",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = SlateSurface,
            title = { Text("Clear All Scan History?", color = TextPrimary) },
            text = {
                Text(
                    "This permanently erases all saved local scan logs from your device.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearAll = false
                        onClearAll()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RiskHighCrimson)
                ) {
                    Text("Erase History", color = TextPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun MiniCountPill(
    text: String,
    fg: androidx.compose.ui.graphics.Color,
    bg: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenPrivacy: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SentinelCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("BLUETOOTH SCANNER", style = MaterialTheme.typography.labelMedium, color = CyberCyan)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Scan Duration", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text("${settings.bleScanDurationSeconds}s", style = MaterialTheme.typography.labelMedium, color = CyberCyan)
                    }
                    Slider(
                        value = settings.bleScanDurationSeconds.toFloat(),
                        onValueChange = { v ->
                            onUpdateSettings { it.copy(bleScanDurationSeconds = v.toInt().coerceIn(5, 30)) }
                        },
                        valueRange = 5f..30f,
                        steps = 4,
                        colors = SliderDefaults.colors(thumbColor = CyberCyan, activeTrackColor = CyberCyan)
                    )
                    SettingSwitchRow(
                        title = "Low-Latency BLE Scan",
                        subtitle = "Faster advertisement discovery with slightly higher battery use.",
                        checked = settings.bleLowLatencyMode,
                        onCheckedChange = { checked ->
                            onUpdateSettings { it.copy(bleLowLatencyMode = checked) }
                        }
                    )
                }
            }
        }

        item {
            SentinelCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("WI-FI / LAN DISCOVERY", style = MaterialTheme.typography.labelMedium, color = CyberCyan)
                    SettingSwitchRow(
                        title = "Safe Camera-Port Connect Checks",
                        subtitle = "Checks reachability on ports 80, 443, 554, 8000, 8080, 8554, 8899, 37777 without login attempts.",
                        checked = settings.enableActiveWifiPortProbe,
                        onCheckedChange = { checked ->
                            onUpdateSettings { it.copy(enableActiveWifiPortProbe = checked) }
                        }
                    )
                    SettingSwitchRow(
                        title = "mDNS / NSD & SSDP Discovery",
                        subtitle = "Listens for local RTSP/ONVIF/HTTP and UPnP service announcements.",
                        checked = settings.enableMdnsAndSsdp,
                        onCheckedChange = { checked ->
                            onUpdateSettings { it.copy(enableMdnsAndSsdp = checked) }
                        }
                    )
                }
            }
        }

        item {
            SentinelCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("CAMERA INSPECTION", style = MaterialTheme.typography.labelMedium, color = CyberCyan)
                    SettingSwitchRow(
                        title = "Beep Alert on Detection",
                        subtitle = "Plays a short beep when the live graph spikes on a camera indicator or lens glint.",
                        checked = settings.enableBeepAlerts,
                        onCheckedChange = { checked ->
                            onUpdateSettings { it.copy(enableBeepAlerts = checked) }
                        }
                    )
                    SettingSwitchRow(
                        title = "Keep Screen Awake",
                        subtitle = "Prevents display sleep while inspecting mirrors, vents, or dark rooms.",
                        checked = settings.keepScreenAwakeDuringCamera,
                        onCheckedChange = { checked ->
                            onUpdateSettings { it.copy(keepScreenAwakeDuringCamera = checked) }
                        }
                    )
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onOpenPrivacy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.6f))
            ) {
                Text("View Privacy & Permission Transparency", color = CyberCyan, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBg,
                checkedTrackColor = CyberCyan
            )
        )
    }
}

@Composable
fun PrivacyScreen() {
    val context = LocalContext.current
    val bleGranted = PermissionHelper.hasPermissions(context, PermissionScope.BLUETOOTH)
    val wifiGranted = PermissionHelper.canRunBasicWifiDiscovery(context)
    val camGranted = PermissionHelper.hasPermissions(context, PermissionScope.CAMERA)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TransparentInfoBox(
                title = "SENTINEL Privacy Architecture",
                body = "Zero ads • Zero analytics or crash trackers • Zero accounts • Zero cloud uploads • Android cloud backup disabled. All Bluetooth, LAN, and Camera2 analysis happens strictly on your device.",
                icon = Icons.Default.Lock,
                tint = RiskLowGreen
            )
        }

        item {
            SentinelCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("NETWORK & DATA GUARANTEES", style = MaterialTheme.typography.labelMedium, color = CyberCyan)
                    Text(
                        text = "• INTERNET permission is used solely for local LAN socket reachability checks and SSDP multicast on your current Wi-Fi subnet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Text(
                        text = "• No credentials, brute-force requests, HTTP exploits, or external telemetry connections are ever made.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Text(
                        text = "• Camera frames are analyzed transiently in memory (YUV Y-plane luminance) and immediately closed—no photos or videos are saved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        item {
            Text(
                text = "PERMISSION TRANSPARENCY MATRIX",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
        }

        val scopes = listOf(
            Triple(PermissionScope.BLUETOOTH, bleGranted, PermissionHelper.rationaleFor(PermissionScope.BLUETOOTH).explanation),
            Triple(PermissionScope.WIFI, wifiGranted, PermissionHelper.rationaleFor(PermissionScope.WIFI).explanation),
            Triple(PermissionScope.CAMERA, camGranted, PermissionHelper.rationaleFor(PermissionScope.CAMERA).explanation)
        )

        items(scopes) { (scope, granted, explanation) ->
            SentinelCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(scope.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (granted) RiskLowGreen else RiskMediumAmber
                            )
                            Text(
                                text = if (granted) "GRANTED" else "NOT GRANTED",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (granted) RiskLowGreen else RiskMediumAmber
                            )
                        }
                    }
                    Text(
                        text = explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}
