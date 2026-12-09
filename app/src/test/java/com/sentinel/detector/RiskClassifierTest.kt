package com.sentinel.detector

import com.sentinel.detector.domain.classifier.RiskClassifier
import com.sentinel.detector.domain.model.IndicatorCategory
import com.sentinel.detector.domain.model.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskClassifierTest {

    @Test
    fun `ble unknown generic device is classified as LOW`() {
        val result = RiskClassifier.classifyBluetoothDevice(
            deviceName = "JBL Flip 6",
            macAddress = "11:22:33:44:55:66",
            rssi = -65,
            manufacturerId = 0x004C,
            serviceUuids = emptyList()
        )
        assertEquals(RiskLevel.LOW, result.riskLevel)
        assertTrue(result.evidence.isEmpty())
        assertTrue(result.confidencePercent <= 25)
    }

    @Test
    fun `ble strong rssi alone on unnamed device stays LOW`() {
        val result = RiskClassifier.classifyBluetoothDevice(
            deviceName = null,
            macAddress = "AA:BB:CC:DD:EE:FF",
            rssi = -40,
            manufacturerId = null,
            serviceUuids = emptyList()
        )
        assertEquals(RiskLevel.LOW, result.riskLevel)
        assertTrue(result.evidence.any { it.category == IndicatorCategory.PROXIMITY_ANOMALY })
    }

    @Test
    fun `ble single camera indicator is MEDIUM`() {
        val result = RiskClassifier.classifyBluetoothDevice(
            deviceName = "ESP32-CAM-01",
            macAddress = "12:34:56:78:9A:BC",
            rssi = -60,
            manufacturerId = null,
            serviceUuids = emptyList()
        )
        assertEquals(RiskLevel.MEDIUM, result.riskLevel)
        assertEquals(1, result.evidence.size)
        assertEquals(IndicatorCategory.NAME_PATTERN, result.evidence.first().category)
    }

    @Test
    fun `classic bluetooth camera class escalates to MEDIUM`() {
        val result = RiskClassifier.classifyBluetoothDevice(
            deviceName = "Device-91",
            macAddress = "12:34:56:78:9A:BC",
            rssi = -62,
            manufacturerId = null,
            serviceUuids = emptyList(),
            isCameraDeviceClass = true,
            deviceClassLabel = "Camcorder"
        )
        assertEquals(RiskLevel.MEDIUM, result.riskLevel)
        assertEquals(IndicatorCategory.SERVICE_CHARACTERISTIC, result.evidence.first().category)
    }

    @Test
    fun `ble multiple independent indicators escalate to HIGH but under 100 percent`() {
        val result = RiskClassifier.classifyBluetoothDevice(
            deviceName = "Hidden-IPCam",
            macAddress = "24:0A:C4:11:22:33",
            rssi = -52,
            manufacturerId = 0x02E5,
            serviceUuids = listOf("0000fe95-0000-1000-8000-00805f9b34fb")
        )
        assertEquals(RiskLevel.HIGH, result.riskLevel)
        assertTrue(result.evidence.map { it.category }.distinct().size >= 2)
        assertTrue(result.confidencePercent in 65..95)
    }

    @Test
    fun `wifi standard home router access point is LOW`() {
        val result = RiskClassifier.classifyWifiAccessPoint(
            ssid = "HomeFiber_5G",
            bssid = "D8:47:32:11:22:33",
            rssiDbm = -58,
            capabilities = "[WPA2-PSK-CCMP][ESS]"
        )
        assertEquals(RiskLevel.LOW, result.riskLevel)
    }

    @Test
    fun `wifi softap with camera name and espressif oui is HIGH`() {
        val result = RiskClassifier.classifyWifiAccessPoint(
            ssid = "IPC_482910",
            bssid = "24:0A:C4:11:22:33",
            rssiDbm = -44,
            capabilities = "[ESS]"
        )
        assertEquals(RiskLevel.HIGH, result.riskLevel)
        assertTrue(result.evidence.size >= 2)
    }

    @Test
    fun `wifi unknown host without camera ports or name is LOW`() {
        val result = RiskClassifier.classifyWifiDevice(
            ipAddress = "192.168.1.42",
            hostname = "Pixel-8",
            macAddress = null,
            openPorts = listOf(80),
            serviceNames = emptyList(),
            ssdpServerInfo = null
        )
        assertEquals(RiskLevel.LOW, result.riskLevel)
    }

    @Test
    fun `wifi open rtsp port alone is MEDIUM`() {
        val result = RiskClassifier.classifyWifiDevice(
            ipAddress = "192.168.1.88",
            hostname = null,
            macAddress = null,
            openPorts = listOf(554),
            serviceNames = emptyList(),
            ssdpServerInfo = null
        )
        assertEquals(RiskLevel.MEDIUM, result.riskLevel)
        assertEquals(1, result.evidence.size)
        assertEquals(IndicatorCategory.CAMERA_PORT_OR_PROTOCOL, result.evidence.first().category)
    }

    @Test
    fun `wifi multiple independent camera indicators are HIGH`() {
        val result = RiskClassifier.classifyWifiDevice(
            ipAddress = "192.168.1.120",
            hostname = "hikvision-hallway",
            macAddress = "C0:56:E3:AA:BB:CC",
            openPorts = listOf(80, 554, 8000),
            serviceNames = listOf("_rtsp._tcp.local"),
            ssdpServerInfo = "IPC-Cam"
        )
        assertEquals(RiskLevel.HIGH, result.riskLevel)
        assertTrue(result.evidence.map { it.category }.distinct().size >= 3)
    }

    @Test
    fun `optical glint alone never exceeds MEDIUM`() {
        val result = RiskClassifier.classifyOpticalInspection(
            hotspotCount = 5,
            peakLuminance = 254,
            torchEnabled = true
        )
        assertEquals(RiskLevel.MEDIUM, result.riskLevel)
        assertTrue(result.confidencePercent <= 60)
    }

    @Test
    fun `infrared hotspots alone never exceed MEDIUM`() {
        val result = RiskClassifier.classifyInfraredInspection(
            hotspotCount = 4,
            peakLuminance = 250,
            likelyHasIrFilter = true
        )
        assertEquals(RiskLevel.MEDIUM, result.riskLevel)
        assertTrue(result.evidence.first().detail.contains("IR-cut filter"))
    }

    @Test
    fun `ble distance estimate returns positive meters for valid rssi`() {
        val distance = RiskClassifier.estimateBleDistanceMeters(rssi = -59, txPower = -59)
        assertNotNull(distance)
        assertEquals(1.0, distance!!, 0.05)
    }
}
