package com.sentinel.detector.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sentinel.detector.domain.model.BluetoothDeviceFinding
import com.sentinel.detector.scanner.BluetoothScanUiState
import com.sentinel.detector.ui.components.ActionButtonRow
import com.sentinel.detector.ui.components.EvidenceExpandableSection
import com.sentinel.detector.ui.components.RiskBadge
import com.sentinel.detector.ui.components.ScanStatusBanner
import com.sentinel.detector.ui.components.SentinelCard
import com.sentinel.detector.ui.components.TransparentInfoBox
import com.sentinel.detector.ui.theme.CyberCyan
import com.sentinel.detector.ui.theme.ObsidianBg
import com.sentinel.detector.ui.theme.SlateBorder
import com.sentinel.detector.ui.theme.SlateSurface
import com.sentinel.detector.ui.theme.TextMuted
import com.sentinel.detector.ui.theme.TextPrimary
import com.sentinel.detector.ui.theme.TextSecondary

@Composable
fun BluetoothScannerScreen(
    state: BluetoothScanUiState,
    scanDurationSeconds: Int,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onClearResults: () -> Unit
) {
    var inspectedDevice by remember { mutableStateOf<BluetoothDeviceFinding?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScanStatusBanner(
                isScanning = state.isScanning,
                progress = state.progress,
                statusMessage = state.statusMessage,
                errorMessage = state.errorMessage
            )
        }

        item {
            ActionButtonRow(
                primaryLabel = if (state.isScanning) "Stop Scan" else "Start Bluetooth Scan (${scanDurationSeconds}s)",
                onPrimaryClick = if (state.isScanning) onStopScan else onStartScan,
                secondaryLabel = "Clear",
                onSecondaryClick = onClearResults,
                secondaryEnabled = !state.isScanning && state.findings.isNotEmpty()
            )
        }

        item {
            TransparentInfoBox(
                title = "BLE + Classic Bluetooth Discovery",
                body = "Scans both Bluetooth Low Energy beacons and Classic BR/EDR devices (including nearby laptops, accessories, and imaging/camera class devices). Built-in laptop webcams only appear if the laptop itself has Bluetooth discoverable/advertising enabled.",
                icon = Icons.AutoMirrored.Filled.BluetoothSearching
            )
        }

        if (state.findings.isEmpty()) {
            item {
                SentinelCard {
                    Text(
                        text = if (state.isScanning) {
                            "Listening for nearby BLE advertisements and Classic Bluetooth inquiries..."
                        } else {
                            "No Bluetooth transmitters recorded yet. Tap Start Bluetooth Scan to inspect nearby radios."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        } else {
            items(state.findings, key = { it.id }) { device ->
                SentinelCard(
                    modifier = Modifier.clickable { inspectedDevice = device }
                ) {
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
                                    text = device.deviceName ?: "Unnamed ${device.transportType} Device",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                val rssiDisplay = if (device.rssi != Int.MIN_VALUE) "${device.rssi} dBm" else "RSSI N/A"
                                Text(
                                    text = "${device.macAddress ?: device.macAvailabilityNote} • $rssiDisplay",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = TextSecondary
                                )
                            }
                            RiskBadge(device.riskLevel, device.confidencePercent)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricChip(device.transportType)
                            device.deviceClassLabel?.let { MetricChip(it) }
                            device.estimatedDistanceMeters?.let { dist ->
                                MetricChip("≈ ${String.format("%.1f", dist)} m")
                            }
                            device.manufacturerName?.let { vendor ->
                                MetricChip(vendor.substringBefore(" ("))
                            }
                        }

                        Text(
                            text = device.classificationSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        Text(
                            text = "Tap card to inspect advertising payload & evidence",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyberCyan
                        )
                    }
                }
            }
        }
    }

    inspectedDevice?.let { device ->
        BluetoothDetailDialog(
            device = device,
            onDismiss = { inspectedDevice = null }
        )
    }
}

@Composable
private fun MetricChip(text: String) {
    Surface(
        color = ObsidianBg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun BluetoothDetailDialog(
    device: BluetoothDeviceFinding,
    onDismiss: () -> Unit
) {
    val metadata = buildList {
        add("Transport" to device.transportType)
        device.deviceClassLabel?.let { add("Device Class" to it) }
        add("Device Name" to (device.deviceName ?: "Not advertised"))
        add("MAC Address" to (device.macAddress ?: "Unavailable"))
        add("MAC Visibility" to device.macAvailabilityNote)
        if (device.rssi != Int.MIN_VALUE) add("RSSI" to "${device.rssi} dBm")
        device.txPower?.let { add("Tx Power" to "$it dBm") }
        device.estimatedDistanceMeters?.let {
            add("Est. Distance" to "~${String.format("%.1f", it)} m (path-loss estimate)")
        }
        device.isConnectable?.let { add("Connectable" to if (it) "Yes" else "No") }
        device.manufacturerId?.let {
            add("Company ID" to "0x${it.toString(16).uppercase().padStart(4, '0')}")
        }
        device.manufacturerName?.let { add("Vendor Hint" to it) }
        device.manufacturerDataHex?.let { add("Mfg Payload Hex" to it) }
        if (device.serviceUuids.isNotEmpty()) {
            add("Service UUIDs" to device.serviceUuids.joinToString("\n"))
        }
        device.advertisingFlags?.let { add("Adv Flags" to "0x${it.toString(16).uppercase()}") }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = device.deviceName ?: "Unnamed ${device.transportType} Device",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                RiskBadge(device.riskLevel, device.confidencePercent)
            }
        },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(
                        text = device.classificationSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium
                    )
                }
                item {
                    EvidenceExpandableSection(
                        evidence = device.evidence,
                        metadata = metadata,
                        defaultExpanded = true
                    )
                }
                item {
                    Text(
                        text = "Note: Bluetooth heuristics alone never confirm a hidden camera. Move around to observe if RSSI strengthens near suspicious objects.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = CyberCyan)
            }
        }
    )
}
