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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.motolean.pro.model.CockpitWidgetMode
import de.motolean.pro.model.ExportFormat
import de.motolean.pro.monetization.*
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel get() = (application as MotoLeanApp).telemetryModel
    private var resumedForStore by mutableStateOf(false)
    private fun safeStore() = canShowStore(viewModel.selectedTab.value, viewModel.recording.value.isRecording, resumedForStore)
    private val store by lazy { StoreController(applicationContext, ::safeStore) }


    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        viewModel.onLocationPermissionResult(fine)
    }

    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // A refusal is respected: recording remains available with the app open.
        viewModel.startRecording()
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

        setContent {
            var showWelcome by rememberSaveable { mutableStateOf(!permissionPrefs.getBoolean("safety_notice_seen", false)) }
            var showGpsDisclosure by rememberSaveable { mutableStateOf(false) }
            var showNotificationDisclosure by rememberSaveable { mutableStateOf(false) }
            var showPro by rememberSaveable { mutableStateOf(false) }
            val membership by store.membership.collectAsStateWithLifecycle()
            // Do not recompose the store shell for every telemetry/recording sample.
            val recordingOpen by remember(viewModel) {
                viewModel.recording.map { it.isRecording }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = viewModel.recording.value.isRecording)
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

            val storeAllowed = canShowStore(selectedTab, recordingOpen, resumedForStore) &&
                !showWelcome && !showGpsDisclosure && !showNotificationDisclosure
            val showBanner = !showPro && canShowBanner(membership, selectedTab, recordingOpen, resumedForStore) && storeAllowed
            LaunchedEffect(selectedTab, recordingOpen) {
                // A new ride or live screen ends the explicit stationary ad session.
                if (recordingOpen || selectedTab == AppTab.COCKPIT || selectedTab == AppTab.CALIBRATION) store.disableAds()
            }
            LaunchedEffect(storeAllowed, membership.unlocked) {
                if (!storeAllowed || membership.unlocked) showPro = false
            }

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
                if (showWelcome) {
                    fun dismissWelcome() {
                        permissionPrefs.edit().putBoolean("safety_notice_seen", true).apply()
                        showWelcome = false
                    }
                    AlertDialog(
                        onDismissRequest = { dismissWelcome() },
                        title = { Text("Sicher starten") },
                        text = { Text("MotoLean dient der nachträglichen Tourenanalyse. Schräglage, G-Kräfte und Warnwerte sind Schätzungen und keine Haftungsgrenze. Nicht während der Fahrt bedienen.\n\nGPS ist optional; du kannst die App ohne Standortfreigabe im Demo-Modus ausprobieren.") },
                        confirmButton = { TextButton(onClick = { dismissWelcome() }) { Text("Verstanden") } },
                        dismissButton = { TextButton(onClick = {
                            viewModel.updateSettings { it.copy(demoModeEnabled = true) }
                            dismissWelcome()
                        }) { Text("Demo testen") } }
                    )
                }
                if (showGpsDisclosure) {
                    AlertDialog(
                        onDismissRequest = { showGpsDisclosure = false },
                        title = { Text("GPS für Tourenanalyse") },
                        text = { Text("MotoLean verwendet den genauen Standort für Strecke, Tempo und GPS-gestützte Schräglagenschätzung. Bei einer von dir gestarteten Aufzeichnung kann der Standort auch bei gesperrtem Bildschirm oder App-Wechsel weiter erfasst werden. Die Daten bleiben auf diesem Gerät, bis du sie selbst exportierst. Ohne GPS bleiben Sensor- und Demo-Funktionen verfügbar.") },
                        confirmButton = { TextButton(onClick = {
                            showGpsDisclosure = false
                            requestLocationPermission()
                        }) { Text("GPS freigeben") } },
                        dismissButton = { TextButton(onClick = { showGpsDisclosure = false }) { Text("Nicht jetzt") } }
                    )
                }
                if (showNotificationDisclosure) {
                    fun continueRecording(requestPermission: Boolean) {
                        showNotificationDisclosure = false
                        permissionPrefs.edit().putBoolean("notification_asked", true).apply()
                        if (requestPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else viewModel.startRecording()
                    }
                    AlertDialog(
                        onDismissRequest = { showNotificationDisclosure = false },
                        title = { Text("Aufzeichnung bei gesperrtem Bildschirm") },
                        text = { Text("Erlaube Benachrichtigungen, damit du eine laufende GPS-Aufzeichnung auch außerhalb der App erkennen und pausieren kannst. Ohne Benachrichtigungen pausiert die Aufzeichnung beim Verlassen der App.") },
                        confirmButton = { TextButton(onClick = { continueRecording(true) }) { Text("Erlauben") } },
                        dismissButton = { TextButton(onClick = { continueRecording(false) }) { Text("Nur in der App") } }
                    )
                }
                if (showPro && storeAllowed && !membership.unlocked) {
                    ProDialog(membership, storeAllowed, { showPro = false }, {
                        if (safeStore()) { showPro = false; store.buy(this@MainActivity) }
                    }, { if (safeStore()) store.restore() })
                }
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
                                settings = if (!membership.allows(ProFeature.KAMM_CIRCLE) && settings.cockpitWidgetMode == CockpitWidgetMode.KAMM_CIRCLE)
                                    settings.copy(cockpitWidgetMode = CockpitWidgetMode.LIVE_GRAPH) else settings,
                                calibration = calibration,
                                recording = recording,
                                sparkline = sparkline,
                                kammTrail = kammTrail,
                                fullscreen = fullscreen,
                                onToggleFullscreen = viewModel::toggleFullscreenCockpit,
                                onQuickZero = viewModel::quickZeroNow,
                                onResetPeaks = viewModel::resetPeaks,
                                onStartRecording = {
                                    if (!settings.demoModeEnabled && hasLocation && calibration.isCalibrated &&
                                        telemetry.hasValidAttitude &&
                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                                        !permissionPrefs.getBoolean("notification_asked", false)) {
                                        showNotificationDisclosure = true
                                    } else viewModel.startRecording()
                                },
                                onTogglePause = viewModel::togglePauseRecording,
                                onStopRecording = viewModel::stopAndSaveRecording,
                                onToggleDemo = {
                                    viewModel.updateSettings { it.copy(demoModeEnabled = !it.demoModeEnabled) }
                                },
                                onRequestPermission = { showGpsDisclosure = true },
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
                                onExportRide = { format ->
                                    if (format != ExportFormat.TELEMETRY_OVERLAY || store.membership.value.allows(ProFeature.ADVANCED_EXPORT))
                                        viewModel.exportSelectedRide(format)
                                    else if (safeStore()) showPro = true
                                },
                                onImport = { rideImportLauncher.launch(arrayOf("*/*")) },
                                onExportSrt = { offset, duration ->
                                    if (store.membership.value.allows(ProFeature.VIDEO)) viewModel.exportVideoSrt(offset, duration)
                                },
                                busy = rideBusy,
                                membership = membership,
                                storeAllowed = storeAllowed,
                                onUpgrade = { if (safeStore()) showPro = true },
                                showBanner = showBanner,
                                banner = { store.Banner() }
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
                                onRequestPermission = { showGpsDisclosure = true }
                                )
                            }

                            AppTab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                capabilities = capabilities,
                                rideCount = summaries.size,
                                onUpdateSettings = viewModel::updateSettings,
                                onDeleteAllRides = viewModel::deleteAllRides,
                                onShowToast = viewModel::showToast,
                                membership = membership,
                                onUpgrade = { if (safeStore()) showPro = true },
                                membershipPanel = {
                                    MembershipCard(membership, storeAllowed,
                                        onUpgrade = { if (safeStore()) showPro = true },
                                        onRestore = { if (safeStore()) store.restore() },
                                        onReset = { if (safeStore()) store.resetPreview() },
                                        onEnableAds = { if (safeStore()) store.enableAds(this@MainActivity) },
                                        onDisableAds = store::disableAds,
                                        onPrivacy = { if (safeStore()) store.privacy(this@MainActivity) })
                                    if (showBanner) store.Banner()
                                }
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
        resumedForStore = true
        store.refresh()
    }

    override fun onPause() {
        resumedForStore = false
        super.onPause()
    }

    override fun onDestroy() {
        store.close()
        super.onDestroy()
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

    private fun requestLocationPermission() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine) permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        else viewModel.refreshLocationPermission()
    }
}
