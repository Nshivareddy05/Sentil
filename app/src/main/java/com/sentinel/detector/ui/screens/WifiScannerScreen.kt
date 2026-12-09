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
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.sentinel.detector.scanner.WifiScanUiState
import com.sentinel.detector.ui.components.ActionButtonRow
import com.sentinel.detector.ui.components.EvidenceExpandableSection
import com.sentinel.detector.ui.components.RiskBadge
import com.sentinel.detector.ui.components.ScanStatusBanner
import com.sentinel.detector.ui.components.SentinelCard
import com.sentinel.detector.ui.components.TransparentInfoBox
import com.sentinel.detector.ui.theme.CyberBlue
import com.sentinel.detector.ui.theme.ObsidianBg
import com.sentinel.detector.ui.theme.SlateBorder
import com.sentinel.detector.ui.theme.TextMuted
import com.sentinel.detector.ui.theme.TextPrimary
import com.sentinel.detector.ui.theme.TextSecondary

@Composable
fun WifiScannerScreen(
    state: WifiScanUiState,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onClearResults: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SentinelCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "WI-FI RADIO & NETWORK STATUS",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyberBlue
                    )
                    val summary = state.networkSummary
                    if (summary.isConnectedToWifi) {
                        Text(
                            text = "Connected SSID: ${summary.ssid ?: "Hidden / Location permission restricted"}",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "IP: ${summary.localIp ?: "Unknown"}  •  Subnet: ${summary.subnetCidr ?: "Unknown"}  •  GW: ${summary.gatewayIp ?: "Unknown"}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = TextSecondary
                        )
                    } else {
                        Text(
                            text = "Not joined to a router — Nearby AP Scan Active",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Scanning nearby Wi-Fi Access Points / standalone camera SoftAP hotspots works even without joining a network. Join a Wi-Fi network to also inspect LAN IP hosts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        item {
            ScanStatusBanner(
                isScanning = state.isScanning,
                progress = state.progress,
                statusMessage = state.statusMessage,
                errorMessage = state.errorMessage,
                accentColor = CyberBlue
            )
        }

        item {
            ActionButtonRow(
                primaryLabel = if (state.isScanning) "Stop Scan" else "Scan Wi-Fi APs & LAN",
                onPrimaryClick = if (state.isScanning) onStopScan else onStartScan,
                secondaryLabel = "Clear",
                onSecondaryClick = onClearResults,
                secondaryEnabled = !state.isScanning && state.findings.isNotEmpty()
            )
        }

        item {
            TransparentInfoBox(
                title = "Scope & Safety Guarantees",
                body = "Scans nearby 802.11 Wi-Fi hotspots (including standalone camera SoftAPs) and, when connected, inspects your active LAN subnet via mDNS/NSD, SSDP, and safe port checks (554/8000/8899/etc.). Devices on isolated guest VLANs or cellular cannot be discovered. Zero login attempts or exploits.",
                icon = Icons.Default.WifiFind,
                tint = CyberBlue
            )
        }

        if (state.findings.isEmpty()) {
            item {
                SentinelCard {
                    Text(
                        text = if (state.isScanning) {
                            "Scanning nearby Wi-Fi access points and local network services..."
                        } else {
                            "No Wi-Fi access points or LAN hosts scanned yet. Tap Scan Wi-Fi APs & LAN above."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        } else {
            items(state.findings, key = { it.id }) { host ->
                val metadata = buildList {
                    if (host.isSoftApCandidate) {
                        add("Mode" to "Nearby Wi-Fi AP / SoftAP")
                        host.rssiDbm?.let { add("Signal" to "$it dBm") }
                        host.frequencyMhz?.let { add("Frequency" to "$it MHz") }
                    } else {
                        add("IP Address" to host.ipAddress)
                    }
                    host.hostname?.let { add("SSID / Hostname" to it) }
                    add("MAC / BSSID" to (host.macAddress ?: "Unavailable"))
                    add("MAC Policy" to host.macAvailabilityNote)
                    host.vendorHint?.let { add("Vendor OUI" to it) }
                    if (host.discoveryMethods.isNotEmpty()) {
                        add("Discovery" to host.discoveryMethods.joinToString(", "))
                    }
                    if (host.openPorts.isNotEmpty()) {
                        add("Open Ports" to host.openPorts.joinToString(", "))
                    }
                    if (host.serviceNames.isNotEmpty()) {
                        add("Services" to host.serviceNames.joinToString("\n"))
                    }
                }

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
                                    text = host.hostname ?: host.ipAddress,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                val sub = if (host.isSoftApCandidate) {
                                    "${host.macAddress ?: "BSSID N/A"} • ${host.rssiDbm ?: 0} dBm • ${host.frequencyMhz ?: 0} MHz"
                                } else {
                                    "${host.ipAddress} • ${host.macAddress ?: "MAC restricted on Android 10+"}"
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = TextSecondary
                                )
                            }
                            RiskBadge(host.riskLevel, host.confidencePercent)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TagChip(if (host.isSoftApCandidate) "Wi-Fi AP" else "LAN Host")
                            if (host.openPorts.isNotEmpty()) {
                                TagChip("Ports: ${host.openPorts.joinToString(",")}")
                            }
                            host.vendorHint?.let { TagChip(it.substringBefore(" (")) }
                        }

                        Text(
                            text = host.classificationSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        EvidenceExpandableSection(
                            evidence = host.evidence,
                            metadata = metadata
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TagChip(text: String) {
    Surface(
        color = ObsidianBg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}
