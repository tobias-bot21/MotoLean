package de.motolean.pro

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.content.res.Configuration
import android.view.Surface
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.motolean.pro.model.AppTab
import de.motolean.pro.model.OrientationLock
import de.motolean.pro.ui.screens.CalibrationScreen
import de.motolean.pro.ui.screens.CockpitScreen
import de.motolean.pro.ui.screens.SettingsScreen
import de.motolean.pro.ui.screens.StatsScreen
import de.motolean.pro.ui.state.MainViewModel
import de.motolean.pro.ui.theme.MotoLeanTheme
import de.motolean.pro.ui.theme.SportRed
import de.motolean.pro.ui.theme.SurfaceCarbon
import de.motolean.pro.ui.theme.TextMuted
import de.motolean.pro.ui.theme.TextPrimary

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel get() = (application as MotoLeanApp).telemetryModel

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        viewModel.onLocationPermissionResult(fine)
    }

    private val rideImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importRide(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val permissionPrefs = getSharedPreferences("runtime_permission_prompt", MODE_PRIVATE)
        if (!permissionPrefs.getBoolean("asked", false)) {
            permissionPrefs.edit().putBoolean("asked", true).apply()
            requestRuntimePermissionsIfNeeded()
        }

        setContent {
            val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val calibration by viewModel.calibration.collectAsStateWithLifecycle()
            val summaries by viewModel.rideSummaries.collectAsStateWithLifecycle()
            val selectedRide by viewModel.selectedRide.collectAsStateWithLifecycle()
            val rideBusy by viewModel.rideBusy.collectAsStateWithLifecycle()
            val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
            val fullscreen by viewModel.fullscreenCockpit.collectAsStateWithLifecycle()
            val toastMsg by viewModel.toastMessage.collectAsStateWithLifecycle()
            val hasLocation by viewModel.hasLocationPermission.collectAsStateWithLifecycle()

            LaunchedEffect(settings.keepScreenOn, selectedTab) {
                if (settings.keepScreenOn && (selectedTab == AppTab.COCKPIT || selectedTab == AppTab.CALIBRATION)) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LaunchedEffect(settings.orientationLock) {
                requestedOrientation = when (settings.orientationLock) {
                    OrientationLock.FREE -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    OrientationLock.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    OrientationLock.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }

            LaunchedEffect(toastMsg) {
                toastMsg?.let { msg ->
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    viewModel.clearToast()
                }
            }

            MotoLeanTheme(highContrastSunlight = settings.highContrastSunlight) {
                val showBottomBar = !(fullscreen && selectedTab == AppTab.COCKPIT)
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        if (showBottomBar) {
                            NavigationBar(
                                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                                containerColor = SurfaceCarbon,
                                tonalElevation = 0.dp
                            ) {
                                val items = listOf(
                                    Triple(AppTab.COCKPIT, "Cockpit", Icons.Rounded.Speed),
                                    Triple(AppTab.STATS, "Touren", Icons.Rounded.BarChart),
                                    Triple(AppTab.CALIBRATION, "Kalibrieren", Icons.Rounded.Tune),
                                    Triple(AppTab.SETTINGS, "Settings", Icons.Rounded.Settings)
                                )
                                items.forEach { (tab, label, icon) ->
                                    NavigationBarItem(
                                        selected = selectedTab == tab,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = { Icon(icon, contentDescription = label) },
                                        label = {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = TextPrimary,
                                            selectedTextColor = SportRed,
                                            indicatorColor = SportRed.copy(alpha = 0.22f),
                                            unselectedIconColor = TextMuted,
                                            unselectedTextColor = TextMuted
                                        )
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (selectedTab) {
                            AppTab.COCKPIT -> {
                                val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
                                val sparkline by viewModel.sparklineLean.collectAsStateWithLifecycle()
                                val kammTrail by viewModel.kammTrail.collectAsStateWithLifecycle()
                                val recording by viewModel.recording.collectAsStateWithLifecycle()
                                CockpitScreen(
                                telemetry = telemetry,
                                settings = settings,
                                calibration = calibration,
                                recording = recording,
                                sparkline = sparkline,
                                kammTrail = kammTrail,
                                fullscreen = fullscreen,
                                onToggleFullscreen = viewModel::toggleFullscreenCockpit,
                                onQuickZero = viewModel::quickZeroNow,
                                onResetPeaks = viewModel::resetPeaks,
                                onStartRecording = viewModel::startRecording,
                                onTogglePause = viewModel::togglePauseRecording,
                                onStopRecording = viewModel::stopAndSaveRecording,
                                onToggleDemo = {
                                    viewModel.updateSettings { it.copy(demoModeEnabled = !it.demoModeEnabled) }
                                },
                                onRequestPermission = ::requestRuntimePermissionsIfNeeded,
                                hasLocationPermission = hasLocation
                                )
                            }

                            AppTab.STATS -> StatsScreen(
                                summaries = summaries,
                                selectedRide = selectedRide,
                                settings = settings,
                                onSelectRide = viewModel::loadRideDetail,
                                onLoadSample = viewModel::loadSampleRide,
                                onDeleteRide = viewModel::deleteRide,
                                onExportRide = viewModel::exportSelectedRide,
                                onImport = { rideImportLauncher.launch(arrayOf("*/*")) },
                                onExportSrt = viewModel::exportVideoSrt,
                                busy = rideBusy
                            )

                            AppTab.CALIBRATION -> {
                                val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
                                val calibrationUi by viewModel.calibrationUi.collectAsStateWithLifecycle()
                                CalibrationScreen(
                                telemetry = telemetry,
                                calibration = calibration,
                                uiState = calibrationUi,
                                capabilities = capabilities,
                                hasLocationPermission = hasLocation,
                                demoMode = settings.demoModeEnabled,
                                onStartCountdown = viewModel::startCountdownCalibration,
                                onCancelCalibration = viewModel::cancelCalibration,
                                onUpdateCalibration = viewModel::updateCalibration,
                                onResetDefaults = viewModel::resetCalibrationDefaults,
                                onDisableDemo = {
                                    viewModel.updateSettings { it.copy(demoModeEnabled = false) }
                                },
                                onRequestPermission = ::requestRuntimePermissionsIfNeeded
                                )
                            }

                            AppTab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                capabilities = capabilities,
                                rideCount = summaries.size,
                                onUpdateSettings = viewModel::updateSettings,
                                onDeleteAllRides = viewModel::deleteAllRides,
                                onShowToast = viewModel::showToast
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        updateMountDisplayRotation()
        viewModel.onActivityVisibilityChanged(true)
    }

    override fun onResume() {
        super.onResume()
        updateMountDisplayRotation()
        viewModel.refreshLocationPermission()
    }

    override fun onStop() {
        viewModel.onActivityVisibilityChanged(false)
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateMountDisplayRotation()
    }

    private fun updateMountDisplayRotation() {
        @Suppress("DEPRECATION")
        val rotation = windowManager.defaultDisplay.rotation
        viewModel.setDisplayRotation(when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        })
    }

    private fun requestRuntimePermissionsIfNeeded() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        val request = if (Manifest.permission.ACCESS_FINE_LOCATION in missing) (missing + Manifest.permission.ACCESS_COARSE_LOCATION).distinct() else missing
        if (request.isNotEmpty()) permissionLauncher.launch(request.toTypedArray())
        else viewModel.refreshLocationPermission()
    }
}
