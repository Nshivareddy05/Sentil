package com.sentinel.detector

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sentinel.detector.scanner.BluetoothScannerManager
import com.sentinel.detector.scanner.CameraInspectionManager
import com.sentinel.detector.scanner.PermissionHelper
import com.sentinel.detector.scanner.PermissionScope
import com.sentinel.detector.scanner.WifiNetworkScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScannerErrorHandlingInstrumentedTest {

    @Test
    fun bluetoothScannerHandlesLiveOrDeniedStateAndPreventsDuplicateScans() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scanner = BluetoothScannerManager(context)
        val ready = scanner.isBluetoothSupported() &&
            scanner.isBluetoothEnabled() &&
            PermissionHelper.hasPermissions(context, PermissionScope.BLUETOOTH)

        scanner.startScan(durationSeconds = 5)
        val firstState = scanner.state.value
        if (ready) {
            assertTrue(firstState.isScanning)
            // Duplicate startScan must not crash or overwrite scan
            scanner.startScan(durationSeconds = 5)
            assertEquals("Bluetooth scan already in progress.", scanner.state.value.statusMessage)
            scanner.stopScan()
            assertFalse(scanner.state.value.isScanning)
        } else {
            assertFalse(firstState.isScanning)
            assertNotNull(firstState.errorMessage)
        }
        scanner.release()
    }

    @Test
    fun wifiScannerHandlesLiveOrDeniedStateAndPreventsDuplicateScans() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scanner = WifiNetworkScanner(context)
        val hasPerm = PermissionHelper.canRunBasicWifiDiscovery(context)

        scanner.startScan()
        val firstState = scanner.state.value
        if (hasPerm && firstState.errorMessage == null) {
            assertTrue(firstState.isScanning)
            scanner.startScan()
            assertEquals("Wi-Fi scan already in progress.", scanner.state.value.statusMessage)
            scanner.stopScan()
        } else {
            assertFalse(firstState.isScanning)
            assertNotNull(firstState.errorMessage)
        }
        scanner.release()
    }

    @Test
    fun cameraInspectionManagerEnumeratesCapabilitiesWithoutCrash() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = CameraInspectionManager(context)
        val cameras = manager.inspectCameraCapabilities()
        assertTrue(cameras.isNotEmpty() || !context.packageManager.hasSystemFeature("android.hardware.camera.any"))
        manager.stopCamera()
    }
}
