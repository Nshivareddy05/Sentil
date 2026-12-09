package com.sentinel.detector

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sentinel.detector.scanner.PermissionScope
import com.sentinel.detector.ui.SentinelViewModel
import com.sentinel.detector.ui.components.PermissionRationaleDialog
import com.sentinel.detector.ui.screens.BluetoothScannerScreen
import com.sentinel.detector.ui.screens.DashboardScreen
import com.sentinel.detector.ui.screens.HistoryScreen
import com.sentinel.detector.ui.screens.InfraredInspectionScreen
import com.sentinel.detector.ui.screens.LensInspectionScreen
import com.sentinel.detector.ui.screens.PrivacyScreen
import com.sentinel.detector.ui.screens.SettingsScreen
import com.sentinel.detector.ui.screens.WifiScannerScreen
import com.sentinel.detector.ui.theme.CyberCyan
import com.sentinel.detector.ui.theme.ObsidianBg
import com.sentinel.detector.ui.theme.SentinelTheme
import com.sentinel.detector.ui.theme.SlateSurface
import com.sentinel.detector.ui.theme.TextMuted
import com.sentinel.detector.ui.theme.TextPrimary
import com.sentinel.detector.ui.theme.TextSecondary

private enum class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    DASHBOARD("dashboard", "Home", Icons.Default.Shield),
    BLUETOOTH("bluetooth", "BLE", Icons.AutoMirrored.Filled.BluetoothSearching),
    WIFI("wifi", "Wi-Fi", Icons.Default.WifiFind),
    LENS("lens", "Lens", Icons.Default.CameraAlt),
    INFRARED("infrared", "IR", Icons.Default.RemoveRedEye)
}

private object UtilityRoute {
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val PRIVACY = "privacy"
}

class MainActivity : ComponentActivity() {
    private val viewModel: SentinelViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            SentinelTheme {
                SentinelApp(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshHardwareStatus()
        viewModel.startMagnetometer()
    }

    override fun onPause() {
        super.onPause()
        viewModel.stopMagnetometer()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SentinelApp(viewModel: SentinelViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: TopTab.DASHBOARD.route

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val hardwareStatus by viewModel.hardwareStatus.collectAsStateWithLifecycle()
    val bluetoothState by viewModel.bluetoothState.collectAsStateWithLifecycle()
    val wifiState by viewModel.wifiState.collectAsStateWithLifecycle()
    val cameraState by viewModel.cameraState.collectAsStateWithLifecycle()
    val magnetometerState by viewModel.magnetometerState.collectAsStateWithLifecycle()
    val signalGraph by viewModel.signalGraph.collectAsStateWithLifecycle()
    val unifiedFindings by viewModel.unifiedFindings.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedRiskFilter.collectAsStateWithLifecycle()
    val pendingRationale by viewModel.pendingRationale.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.onPermissionResult(results)
    }

    pendingRationale?.let { rationale ->
        PermissionRationaleDialog(
            rationale = rationale,
            onConfirmRequest = {
                val perms = viewModel.onPermissionDialogConfirmed()
                if (perms.isNotEmpty()) {
                    permissionLauncher.launch(perms.toTypedArray())
                }
            },
            onDismiss = { viewModel.dismissRationale() }
        )
    }

    val isUtilityScreen = currentRoute in listOf(
        UtilityRoute.HISTORY,
        UtilityRoute.SETTINGS,
        UtilityRoute.PRIVACY
    )

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SlateSurface,
                    titleContentColor = TextPrimary
                ),
                navigationIcon = {
                    if (isUtilityScreen) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = CyberCyan
                            )
                        }
                    }
                },
                title = {
                    Column {
                        Text(
                            text = when (currentRoute) {
                                UtilityRoute.HISTORY -> "Scan History"
                                UtilityRoute.SETTINGS -> "Settings"
                                UtilityRoute.PRIVACY -> "Privacy & Permissions"
                                else -> "SENTINEL"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        if (!isUtilityScreen) {
                            Text(
                                text = "LOCAL SENSOR & NETWORK AUDIT",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyberCyan
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { navController.navigate(UtilityRoute.HISTORY) { launchSingleTop = true } }) {
                        Icon(Icons.Default.History, contentDescription = "History", tint = TextSecondary)
                    }
                    IconButton(onClick = { navController.navigate(UtilityRoute.SETTINGS) { launchSingleTop = true } }) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = TextSecondary)
                    }
                    IconButton(onClick = { navController.navigate(UtilityRoute.PRIVACY) { launchSingleTop = true } }) {
                        Icon(Icons.Default.Lock, contentDescription = "Privacy", tint = TextSecondary)
                    }
                }
            )
        },
        bottomBar = {
            if (!isUtilityScreen) {
                NavigationBar(containerColor = SlateSurface) {
                    TopTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTopTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = CyberCyan,
                                selectedTextColor = CyberCyan,
                                indicatorColor = CyberCyan.copy(alpha = 0.16f),
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopTab.DASHBOARD.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(TopTab.DASHBOARD.route) {
                DashboardScreen(
                    hardwareStatus = hardwareStatus,
                    graphState = signalGraph,
                    magnetometerState = magnetometerState,
                    beepEnabled = settings.enableBeepAlerts,
                    isQuickScanRunning = bluetoothState.isScanning || wifiState.isScanning,
                    findings = unifiedFindings,
                    selectedFilter = selectedFilter,
                    onSelectFilter = viewModel::setRiskFilter,
                    onToggleBeep = viewModel::toggleBeepAlerts,
                    onResetSweepBaseline = viewModel::resetMagnetometerBaseline,
                    onQuickScanNearby = viewModel::startQuickWirelessScan,
                    onNavigateBluetooth = { navigateTopTab(TopTab.BLUETOOTH.route) },
                    onNavigateWifi = { navigateTopTab(TopTab.WIFI.route) },
                    onNavigateLens = { navigateTopTab(TopTab.LENS.route) },
                    onNavigateInfrared = { navigateTopTab(TopTab.INFRARED.route) },
                    onNavigateHistory = { navController.navigate(UtilityRoute.HISTORY) },
                    onNavigateSettings = { navController.navigate(UtilityRoute.SETTINGS) },
                    onNavigatePrivacy = { navController.navigate(UtilityRoute.PRIVACY) }
                )
            }
            composable(TopTab.BLUETOOTH.route) {
                BluetoothScannerScreen(
                    state = bluetoothState,
                    scanDurationSeconds = settings.bleScanDurationSeconds,
                    onStartScan = viewModel::startBluetoothScan,
                    onStopScan = viewModel::stopBluetoothScan,
                    onClearResults = viewModel::clearBluetoothResults
                )
            }
            composable(TopTab.WIFI.route) {
                WifiScannerScreen(
                    state = wifiState,
                    onStartScan = viewModel::startWifiScan,
                    onStopScan = viewModel::stopWifiScan,
                    onClearResults = viewModel::clearWifiResults
                )
            }
            composable(TopTab.LENS.route) {
                LensInspectionScreen(
                    cameraState = cameraState,
                    magnetometerState = magnetometerState,
                    graphState = signalGraph,
                    beepEnabled = settings.enableBeepAlerts,
                    onToggleBeep = viewModel::toggleBeepAlerts,
                    sensitivity = settings.lensSensitivity,
                    keepScreenAwake = settings.keepScreenAwakeDuringCamera,
                    onRequestCameraPermission = { onGranted ->
                        viewModel.requestScopeAction(PermissionScope.CAMERA, onGranted)
                    },
                    onStartPreview = { tv, camId, isIr, torch ->
                        viewModel.startCameraPreview(tv, camId, isIr, torch)
                    },
                    onStopCamera = viewModel::stopCamera,
                    onToggleTorch = viewModel::setTorchEnabled,
                    onSetZoom = viewModel::setZoomRatio,
                    onToggleLowExposure = viewModel::setLowExposureEnabled,
                    onStartMagnetometer = viewModel::startMagnetometer,
                    onStopMagnetometer = viewModel::stopMagnetometer,
                    onResetMagnetometer = viewModel::resetMagnetometerBaseline,
                    onSensitivityChange = viewModel::updateLensSensitivity,
                    onSaveSnapshot = { viewModel.captureInspectionSnapshot(isInfraredMode = false) }
                )
            }
            composable(TopTab.INFRARED.route) {
                InfraredInspectionScreen(
                    cameraState = cameraState,
                    graphState = signalGraph,
                    beepEnabled = settings.enableBeepAlerts,
                    onToggleBeep = viewModel::toggleBeepAlerts,
                    sensitivity = settings.infraredSensitivity,
                    keepScreenAwake = settings.keepScreenAwakeDuringCamera,
                    onRequestCameraPermission = { onGranted ->
                        viewModel.requestScopeAction(PermissionScope.CAMERA, onGranted)
                    },
                    onStartPreview = { tv, camId, isIr, torch ->
                        viewModel.startCameraPreview(tv, camId, isIr, torch)
                    },
                    onStopCamera = viewModel::stopCamera,
                    onSetZoom = viewModel::setZoomRatio,
                    onToggleLowExposure = viewModel::setLowExposureEnabled,
                    onSensitivityChange = viewModel::updateInfraredSensitivity,
                    onSaveSnapshot = { viewModel.captureInspectionSnapshot(isInfraredMode = true) }
                )
            }
            composable(UtilityRoute.HISTORY) {
                HistoryScreen(
                    sessions = history,
                    onDeleteSession = viewModel::deleteHistorySession,
                    onClearAll = viewModel::clearAllHistory
                )
            }
            composable(UtilityRoute.SETTINGS) {
                SettingsScreen(
                    settings = settings,
                    onUpdateSettings = viewModel::updateSettings,
                    onOpenPrivacy = { navController.navigate(UtilityRoute.PRIVACY) }
                )
            }
            composable(UtilityRoute.PRIVACY) {
                PrivacyScreen()
            }
        }
    }
}
