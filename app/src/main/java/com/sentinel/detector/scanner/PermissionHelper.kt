package com.sentinel.detector.scanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

enum class PermissionScope(val title: String) {
    BLUETOOTH("Bluetooth LE Scanning"),
    WIFI("Wi-Fi & Local Network Discovery"),
    CAMERA("Camera & Flashlight Inspection")
}

data class PermissionRationale(
    val scope: PermissionScope,
    val permissions: List<String>,
    val title: String,
    val explanation: String,
    val privacyGuarantee: String
)

object PermissionHelper {

    fun requiredPermissionsFor(
        scope: PermissionScope,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): List<String> = when (scope) {
        PermissionScope.BLUETOOTH -> {
            if (sdkInt >= Build.VERSION_CODES.S) {
                listOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
                )
            } else {
                listOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        PermissionScope.WIFI -> {
            if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                listOf(
                    Manifest.permission.NEARBY_WIFI_DEVICES,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            } else {
                listOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        PermissionScope.CAMERA -> listOf(Manifest.permission.CAMERA)
    }

    fun hasPermissions(
        context: Context,
        scope: PermissionScope,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): Boolean {
        return requiredPermissionsFor(scope, sdkInt).all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * For Wi-Fi on Android 13+, local subnet discovery can still proceed even if fine location
     * was declined, provided NEARBY_WIFI_DEVICES is granted (SSID simply stays redacted).
     */
    fun canRunBasicWifiDiscovery(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): Boolean {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun rationaleFor(
        scope: PermissionScope,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): PermissionRationale {
        val perms = requiredPermissionsFor(scope, sdkInt)
        return when (scope) {
            PermissionScope.BLUETOOTH -> PermissionRationale(
                scope = scope,
                permissions = perms,
                title = "Bluetooth Scan Permission Required",
                explanation = if (sdkInt >= Build.VERSION_CODES.S) {
                    "Android 12+ requires Nearby Devices (BLUETOOTH_SCAN and BLUETOOTH_CONNECT) to discover nearby Bluetooth Low Energy transmitters and read their advertised names. Sentinel declares neverForLocation so BLE scanning does not request GPS location."
                } else {
                    "On Android 8–11, Android's Bluetooth LE API requires Fine Location permission because BLE beacons can theoretically be used to infer physical location."
                },
                privacyGuarantee = "Sentinel never records GPS coordinates, never tracks your location, and processes all BLE scan records strictly in memory/local storage."
            )
            PermissionScope.WIFI -> PermissionRationale(
                scope = scope,
                permissions = perms,
                title = "Wi-Fi & Nearby Device Permission",
                explanation = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                    "Android 13+ uses NEARBY_WIFI_DEVICES (plus Fine Location if you want the current Wi-Fi network name/SSID shown) to inspect your active local subnet, mDNS services, and SSDP announcements."
                } else {
                    "Android requires Fine Location permission to read your current Wi-Fi network SSID and inspect local network parameters."
                },
                privacyGuarantee = "Sentinel only inspects your current local subnet using permitted APIs. Zero scan data is ever uploaded off your device."
            )
            PermissionScope.CAMERA -> PermissionRationale(
                scope = scope,
                permissions = perms,
                title = "Camera Permission for Optical & IR Inspection",
                explanation = "Sentinel uses Camera2 to render a live preview, control the flashlight torch during guided lens checks, and analyze luminance hotspots locally on-device.",
                privacyGuarantee = "Sentinel never saves photos, never records video, and never transmits camera frames."
            )
        }
    }
}
