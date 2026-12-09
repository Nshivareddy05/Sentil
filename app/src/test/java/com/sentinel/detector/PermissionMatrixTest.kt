package com.sentinel.detector

import android.Manifest
import android.os.Build
import com.sentinel.detector.scanner.PermissionHelper
import com.sentinel.detector.scanner.PermissionScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionMatrixTest {

    @Test
    fun `bluetooth permissions on android 12 plus use nearby devices`() {
        val perms = PermissionHelper.requiredPermissionsFor(
            PermissionScope.BLUETOOTH,
            sdkInt = Build.VERSION_CODES.S
        )
        assertEquals(
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT),
            perms
        )
    }

    @Test
    fun `bluetooth permissions on android 11 and below use fine location`() {
        val perms = PermissionHelper.requiredPermissionsFor(
            PermissionScope.BLUETOOTH,
            sdkInt = Build.VERSION_CODES.R
        )
        assertEquals(listOf(Manifest.permission.ACCESS_FINE_LOCATION), perms)
    }

    @Test
    fun `wifi permissions on android 13 plus include nearby wifi devices`() {
        val perms = PermissionHelper.requiredPermissionsFor(
            PermissionScope.WIFI,
            sdkInt = Build.VERSION_CODES.TIRAMISU
        )
        assertTrue(perms.contains(Manifest.permission.NEARBY_WIFI_DEVICES))
        assertTrue(perms.contains(Manifest.permission.ACCESS_FINE_LOCATION))
    }

    @Test
    fun `camera scope always requests camera permission`() {
        val perms = PermissionHelper.requiredPermissionsFor(
            PermissionScope.CAMERA,
            sdkInt = Build.VERSION_CODES.O
        )
        assertEquals(listOf(Manifest.permission.CAMERA), perms)
    }
}
