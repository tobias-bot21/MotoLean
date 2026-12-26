package de.motolean.pro.ui.state

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.motolean.pro.data.PreferencesRepository
import de.motolean.pro.data.RideRepository
import de.motolean.pro.data.RideImport
import de.motolean.pro.math.LeanAngleMath
import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.AppTab
import de.motolean.pro.model.CalibrationData
import de.motolean.pro.model.CalibrationUiState
import de.motolean.pro.model.ExportFormat
import de.motolean.pro.model.LiveTelemetry
import de.motolean.pro.model.MountOrientation
import de.motolean.pro.model.RecordingState
import de.motolean.pro.model.RideClock
import de.motolean.pro.model.RideRecord
import de.motolean.pro.model.RideSummary
import de.motolean.pro.model.SensorCapabilities
import de.motolean.pro.model.TelemetrySample
import de.motolean.pro.sensor.DemoSimulator
import de.motolean.pro.sensor.TelemetrySensorEngine
import de.motolean.pro.service.TelemetryForegroundService
import de.motolean.pro.util.AlertManager
import de.motolean.pro.util.ExportHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application)
    private val rideRepo = RideRepository(application)
    private val alertManager = AlertManager(application)
    private val demoSimulator = DemoSimulator()

    private val _selectedTab = MutableStateFlow(AppTab.COCKPIT)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _settings = MutableStateFlow(prefsRepo.loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _calibration = MutableStateFlow(prefsRepo.loadCalibration())
    val calibration: StateFlow<CalibrationData> = _calibration.asStateFlow()

    private val _calibrationUi = MutableStateFlow(CalibrationUiState())
    val calibrationUi: StateFlow<CalibrationUiState> = _calibrationUi.asStateFlow()

    private val _telemetry = MutableStateFlow(LiveTelemetry())
    val telemetry: StateFlow<LiveTelemetry> = _telemetry.asStateFlow()

    private val _sparklineLean = MutableStateFlow<List<Float>>(emptyList())
    val sparklineLean: StateFlow<List<Float>> = _sparklineLean.asStateFlow()

    private val _kammTrail = MutableStateFlow<List<Pair<Float, Float>>>(emptyList())
    val kammTrail: StateFlow<List<Pair<Float, Float>>> = _kammTrail.asStateFlow()

    private val _recording = MutableStateFlow(RecordingState())
    val recording: StateFlow<RecordingState> = _recording.asStateFlow()

    private val _rideSummaries = MutableStateFlow<List<RideSummary>>(emptyList())
    val rideSummaries: StateFlow<List<RideSummary>> = _rideSummaries.asStateFlow()

    private val _rideBusy = MutableStateFlow(false)
    val rideBusy: StateFlow<Boolean> = _rideBusy.asStateFlow()

    private val _selectedRide = MutableStateFlow<RideRecord?>(null)
    val selectedRide: StateFlow<RideRecord?> = _selectedRide.asStateFlow()

    private val _capabilities = MutableStateFlow(SensorCapabilities())
    val capabilities: StateFlow<SensorCapabilities> = _capabilities.asStateFlow()

    private val _fullscreenCockpit = MutableStateFlow(false)
    val fullscreenCockpit: StateFlow<Boolean> = _fullscreenCockpit.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _hasLocationPermission = MutableStateFlow(checkLocationPermission())
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission.asStateFlow()

    // Session peak trackers
    private var peakLeft = 0f
    private var peakRight = 0f
    private var peakAccelG = 0f
    private var peakBrakeG = 0f
    private var peakLatG = 0f
    private var peakPitchUp = 0f
    private var peakPitchDown = 0f

    // Sparkline & Kamm ring buffers
    private val sparkBuffer = ArrayDeque<Float>(100)
    private val kammBuffer = ArrayDeque<Pair<Float, Float>>(60)
    private var lastUiHistoryPushMs = 0L

    // Recording buffer
    private val recordedSamples = ArrayList<TelemetrySample>(4096)
    private var recStartEpochMs = 0L
    private var recAccumulatedDistanceM = 0.0
    private var nextRecSampleMs = 0L
    private var previousDistanceSample: TelemetrySample? = null
    private var rideClock: RideClock? = null
    private var recordingId = ""
    private var recordingIsDemo = false
    private var displayRotationDeg = 0
    private var activityVisible = false
    private var foregroundReady = false
    private var checkpointJob: Job? = null
    private var saveJob: Job? = null
    private var detailJob: Job? = null
    private var lastUiPublishMs = 0L
    private var recPeakLeft = 0f
    private var recPeakRight = 0f
    private var recTimerJob: Job? = null
    private var demoJob: Job? = null
    private var calibJob: Job? = null

    private val sensorEngine = TelemetrySensorEngine(application) { sample ->
        if (!_settings.value.demoModeEnabled) {
            processIncomingTelemetry(sample)
        }
    }

    init {
        _capabilities.value = sensorEngine.detectCapabilities()
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                rideRepo.listSummaries()
            }
            _rideSummaries.value = loaded
            if (_selectedTab.value == AppTab.STATS && _selectedRide.value == null) {
                loaded.firstOrNull()?.let { loadRideDetail(it.id) }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                if (!settings.value.demoModeEnabled && !sensorEngine.hasFreshAttitude() && _telemetry.value.hasValidAttitude) {
                    _telemetry.value = LiveTelemetry(activeSensorName = "Keine aktuellen Sensordaten")
                    previousDistanceSample = null
                }
                delay(500L)
            }
        }
    }

    fun setDisplayRotation(degrees: Int) { displayRotationDeg = degrees }

    fun refreshLocationPermission() = onLocationPermissionResult(checkLocationPermission())

    fun onActivityVisibilityChanged(visible: Boolean) {
        activityVisible = visible
        if (visible) {
            refreshDataSource()
        } else {
            if (_calibrationUi.value.isSampling || _calibrationUi.value.isCountingDown) cancelCalibration()
            if (_recording.value.isRecording && !_recording.value.isPaused && !foregroundReady) {
                pauseRecording()
                showToast("Fahrt pausiert: Hintergrundaufzeichnung benötigt GPS und Benachrichtigungen.")
            }
            if (!_recording.value.isRecording || _recording.value.isPaused) {
                sensorEngine.stop()
                stopDemoLoop()
                _telemetry.value = LiveTelemetry()
            }
        }
    }

    fun onForegroundServiceReady() {
        if (_recording.value.isRecording && !_recording.value.isPaused) {
            foregroundReady = true
        } else TelemetryForegroundService.stop(getApplication())
    }

    fun onForegroundServiceStopped() {
        if (foregroundReady) onForegroundServiceFailure()
    }

    fun onForegroundServiceFailure() {
        foregroundReady = false
        if (!activityVisible && _recording.value.isRecording) {
            pauseRecording()
            sensorEngine.stop()
        }
        showToast("Hintergrunddienst nicht verfügbar. Aufzeichnung nur bei geöffneter App.")
    }

    fun selectTab(tab: AppTab) {
        if (_selectedTab.value == tab) return
        if (_calibrationUi.value.isSampling || _calibrationUi.value.isCountingDown) cancelCalibration()
        _selectedTab.value = tab
        if (tab == AppTab.STATS && !_rideBusy.value && _selectedRide.value == null) {
            _rideSummaries.value.firstOrNull()?.let { loadRideDetail(it.id) }
        }
        refreshDataSource()
    }

    fun toggleFullscreenCockpit() {
        _fullscreenCockpit.value = !_fullscreenCockpit.value
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _hasLocationPermission.value = granted
        if (granted && !_settings.value.demoModeEnabled) {
            sensorEngine.startGpsIfPermitted()
        } else if (!granted) {
            sensorEngine.stopGps()
            if (foregroundReady) {
                stopForegroundRecording()
                if (!activityVisible && _recording.value.isRecording) pauseRecording()
            }
        }
    }

    private fun checkLocationPermission(): Boolean {
        val ctx = getApplication<Application>()
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun visibleLiveScreen(): Boolean = activityVisible &&
        (_selectedTab.value == AppTab.COCKPIT || _selectedTab.value == AppTab.CALIBRATION)

    /** No GNSS or high-rate sensor callbacks while reviewing a saved ride, unless logging. */
    private fun refreshDataSource() {
        val active = _recording.value.isRecording && !_recording.value.isPaused && (activityVisible || foregroundReady)
        if (visibleLiveScreen() || active) startDataSource()
        else {
            sensorEngine.stop()
            stopDemoLoop()
            _telemetry.value = LiveTelemetry()
        }
    }

    private fun startDataSource() {
        if (_settings.value.demoModeEnabled) {
            sensorEngine.stop()
            startDemoLoop()
        } else {
            stopDemoLoop()
            sensorEngine.start(_settings.value, _calibration.value)
        }
    }

    private fun startDemoLoop() {
        if (demoJob?.isActive == true) return
        demoSimulator.reset()
        demoJob = viewModelScope.launch {
            var lastMs = SystemClock.elapsedRealtime()
            while (isActive && _settings.value.demoModeEnabled) {
                val now = SystemClock.elapsedRealtime()
                val dt = ((now - lastMs).coerceIn(10L, 100L)) / 1000.0
                lastMs = now
                val sample = demoSimulator.step(dt, _settings.value)
                processIncomingTelemetry(sample)
                delay(25L) // ~40 Hz smooth demo telemetry
            }
        }
    }

    private fun stopDemoLoop() {
        demoJob?.cancel()
        demoJob = null
    }

    private fun processIncomingTelemetry(raw: LiveTelemetry) {
        val nowMs = SystemClock.elapsedRealtime()
        val liveUi = visibleLiveScreen()
        val cockpitUi = activityVisible && _selectedTab.value == AppTab.COCKPIT
        val measuring = _settings.value.demoModeEnabled || (_calibration.value.isCalibrated && sensorEngine.hasRideAttitude())
        if (!measuring) {
            // Diagnostics/calibration still receive the sensor estimate, but it is not logged as riding data.
            if (liveUi && nowMs - lastUiPublishMs >= 33L) {
                lastUiPublishMs = nowMs
                _telemetry.value = raw.copy(alertLevel = 0)
            }
            return
        }
        // Update session peaks
        if (raw.leanDeg < 0f && -raw.leanDeg > peakLeft) peakLeft = -raw.leanDeg
        if (raw.leanDeg > 0f && raw.leanDeg > peakRight) peakRight = raw.leanDeg
        if (raw.gLon > peakAccelG) peakAccelG = raw.gLon
        if (-raw.gLon > peakBrakeG) peakBrakeG = -raw.gLon
        if (abs(raw.gLat) > peakLatG) peakLatG = abs(raw.gLat)
        if (raw.pitchDeg > peakPitchUp) peakPitchUp = raw.pitchDeg
        if (raw.pitchDeg < peakPitchDown) peakPitchDown = raw.pitchDeg

        val enriched = if (liveUi && nowMs - lastUiPublishMs >= 33L) raw.copy(
            peakLeftDeg = peakLeft,
            peakRightDeg = peakRight,
            peakAccelG = peakAccelG,
            peakBrakeG = peakBrakeG,
            peakLatG = peakLatG,
            peakPitchUpDeg = peakPitchUp,
            peakPitchDownDeg = peakPitchDown
        ) else raw
        if (liveUi && nowMs - lastUiPublishMs >= 33L) {
            lastUiPublishMs = nowMs
            _telemetry.value = enriched
        }
        if (cockpitUi && nowMs - lastUiHistoryPushMs >= 50L) {
            lastUiHistoryPushMs = nowMs
            sparkBuffer.addLast(enriched.leanDeg)
            while (sparkBuffer.size > 90) sparkBuffer.removeFirst()
            _sparklineLean.value = sparkBuffer.toList()

            kammBuffer.addLast(enriched.gLat to enriched.gLon)
            while (kammBuffer.size > 48) kammBuffer.removeFirst()
            _kammTrail.value = kammBuffer.toList()
        }

        // Alerts only on Cockpit tab and when not calibrating
        if (cockpitUi && enriched.alertLevel > 0 && !_calibrationUi.value.isSampling && !_calibrationUi.value.isCountingDown) {
            val s = _settings.value
            if (_selectedTab.value == AppTab.COCKPIT && (s.audioAlertEnabled || s.hapticAlertEnabled)) {
                alertManager.triggerLeanAlert(enriched.alertLevel, s.audioAlertEnabled, s.hapticAlertEnabled)
            }
        }

        // Recording sample capture
        val rec = _recording.value
        if (rec.isRecording && !rec.isPaused) {
            val minIntervalMs = (1000L / _settings.value.loggingRateHz.coerceIn(5, 20))
            if (nextRecSampleMs == 0L || nowMs >= nextRecSampleMs) {
                nextRecSampleMs = if (nextRecSampleMs == 0L || nowMs - nextRecSampleMs >= minIntervalMs)
                    nowMs + minIntervalMs else nextRecSampleMs + minIntervalMs
                val tRel = rideClock?.sampleTime(nowMs) ?: return
                if (enriched.leanDeg < 0f && -enriched.leanDeg > recPeakLeft) recPeakLeft = -enriched.leanDeg
                if (enriched.leanDeg > 0f && enriched.leanDeg > recPeakRight) recPeakRight = enriched.leanDeg

                val sample = TelemetrySample(
                    tMs = tRel,
                    leanDeg = enriched.leanDeg,
                    pitchDeg = enriched.pitchDeg,
                    speedMs = enriched.speedMs,
                    gLat = enriched.gLat,
                    gLon = enriched.gLon,
                    lat = enriched.latitude,
                    lon = enriched.longitude,
                    alt = enriched.altitudeM,
                    gpsOk = enriched.hasGpsFix,
                    speedOk = enriched.hasGpsSpeed,
                    altitudeOk = enriched.hasGpsAltitude
                )
                recAccumulatedDistanceM += RideClock.distanceStep(previousDistanceSample, sample)
                previousDistanceSample = sample
                recordedSamples.add(sample)
            }
        }
    }

    fun resetPeaks() {
        peakLeft = 0f
        peakRight = 0f
        peakAccelG = 0f
        peakBrakeG = 0f
        peakLatG = 0f
        peakPitchUp = 0f
        peakPitchDown = 0f
        _telemetry.value = _telemetry.value.copy(
            peakLeftDeg = 0f,
            peakRightDeg = 0f,
            peakAccelG = 0f,
            peakBrakeG = 0f,
            peakLatG = 0f,
            peakPitchUpDeg = 0f,
            peakPitchDownDeg = 0f
        )
        alertManager.triggerShortTick()
        showToast("Peak-Werte zurückgesetzt")
    }

    fun quickZeroNow() {
        if (_settings.value.demoModeEnabled) {
            showToast("Im Demo-Modus nicht nötig – für echte Kalibrierung Demo ausschalten")
            return
        }
        if (_recording.value.isRecording || _calibrationUi.value.isSampling || _calibrationUi.value.isCountingDown) {
            showToast("Kalibrierung nur außerhalb einer Aufzeichnung.")
            return
        }
        val up = sensorEngine.captureCurrentUpVector()
        if (up == null) {
            showToast("Keine stabilen Sensordaten – Motorrad im Stand ruhig halten.")
            return
        }
        val tilt = LeanAngleMath.computeMountTiltDeg(up)
        val updated = _calibration.value.copy(
            isCalibrated = true,
            upX = up.x,
            upY = up.y,
            upZ = up.z,
            mountTiltDeg = tilt,
            calibratedAtMillis = System.currentTimeMillis(),
            calibratedDisplayRotationDeg = displayRotationDeg
        )
        applyCalibration(updated)
        resetPeaks()
        alertManager.triggerCalibrationSuccess()
        showToast("Schnell-Nullpunkt gesetzt (${String.format(Locale.GERMAN, "%.0f°", tilt)} Neigung)")
    }

    fun startCountdownCalibration() {
        if (_settings.value.demoModeEnabled) {
            _calibrationUi.value = CalibrationUiState(lastMessage = "Demo-Modus aktiv – schalte Demo aus, um den echten Quad-Lock-Sensor zu kalibrieren.")
            return
        }
        if (_recording.value.isRecording) {
            showToast("Kalibrierung nur außerhalb einer Aufzeichnung.")
            return
        }
        calibJob?.cancel()
        sensorEngine.cancelCalibrationCapture()
        calibJob = viewModelScope.launch {
            for (sec in 3 downTo 1) {
                _calibrationUi.value = CalibrationUiState(
                    isCountingDown = true,
                    countdownValue = sec,
                    lastMessage = "Motorrad senkrecht halten..."
                )
                alertManager.triggerShortTick()
                delay(1000L)
            }
            _calibrationUi.value = CalibrationUiState(
                isSampling = true,
                sampleProgress = 0f,
                lastMessage = "Messe 60 Sensor-Samples..."
            )
            sensorEngine.startCalibrationCapture(
                sampleCount = 60,
                onProgress = { p ->
                    _calibrationUi.value = _calibrationUi.value.copy(sampleProgress = p)
                },
                onComplete = { avgUp, tilt ->
                    val updated = _calibration.value.copy(
                        isCalibrated = true,
                        upX = avgUp.x,
                        upY = avgUp.y,
                        upZ = avgUp.z,
                        mountTiltDeg = tilt,
                        calibratedAtMillis = System.currentTimeMillis(),
                        calibratedDisplayRotationDeg = displayRotationDeg
                    )
                    applyCalibration(updated)
                    alertManager.triggerCalibrationSuccess()
                    _calibrationUi.value = CalibrationUiState(
                        lastMessage = "Erfolgreich kalibriert! Montagewinkel: ${String.format(Locale.GERMAN, "%.1f°", tilt)} Richtung Fahrer."
                    )
                    resetPeaks()
                },
                onUnstable = {
                    _calibrationUi.value = CalibrationUiState(lastMessage = "Bewegung erkannt. Motorrad ruhig halten und erneut kalibrieren.")
                }
            )
            delay(10_000L)
            if (_calibrationUi.value.isSampling) {
                sensorEngine.cancelCalibrationCapture()
                _calibrationUi.value = CalibrationUiState(lastMessage = "Zeitüberschreitung: keine stabilen Sensordaten erhalten.")
            }
        }
    }

    fun cancelCalibration() {
        calibJob?.cancel()
        sensorEngine.cancelCalibrationCapture()
        _calibrationUi.value = CalibrationUiState(lastMessage = "Kalibrierung abgebrochen.")
    }

    fun updateCalibration(transform: (CalibrationData) -> CalibrationData) {
        if (_recording.value.isRecording) {
            showToast("Kalibrierung nur außerhalb einer Aufzeichnung.")
            return
        }
        val previous = _calibration.value
        val updated = transform(previous)
        applyCalibration(if (updated.mountOrientation != previous.mountOrientation)
            updated.copy(isCalibrated = false, calibratedDisplayRotationDeg = displayRotationDeg)
        else updated)
    }

    fun resetCalibrationDefaults() {
        if (_recording.value.isRecording) {
            showToast("Kalibrierung nur außerhalb einer Aufzeichnung.")
            return
        }
        applyCalibration(
            CalibrationData(
                isCalibrated = false,
                upX = 0f,
                upY = 0.7071068f,
                upZ = 0.7071068f,
                mountTiltDeg = 45f,
                mountOrientation = MountOrientation.PORTRAIT,
                rollTrimDeg = 0f,
                pitchTrimDeg = 0f,
                yawOffsetDeg = 0f,
                calibratedAtMillis = 0L
            )
        )
        showToast("Kalibrierung auf Standard zurückgesetzt")
    }

    private fun applyCalibration(cal: CalibrationData) {
        _calibration.value = cal
        prefsRepo.saveCalibration(cal)
        sensorEngine.updateConfig(_settings.value, cal)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val old = _settings.value
        val updated = transform(old).let { s ->
            // Keep alarm >= warning + 1 deg
            if (s.alarmAngleDeg < s.warningAngleDeg + 1f) {
                s.copy(alarmAngleDeg = (s.warningAngleDeg + 2f).coerceAtMost(65f))
            } else s
        }
        if (_recording.value.isRecording && (
            old.demoModeEnabled != updated.demoModeEnabled || old.swapLeftRight != updated.swapLeftRight ||
            old.sensorSource != updated.sensorSource || old.fusionAlgorithm != updated.fusionAlgorithm ||
            old.loggingRateHz != updated.loggingRateHz || old.sensorRateMode != updated.sensorRateMode ||
            old.cornerThresholdDeg != updated.cornerThresholdDeg || old.filterAlpha != updated.filterAlpha ||
            old.centripetalMinSpeedKmh != updated.centripetalMinSpeedKmh)) {
            showToast("Messeinstellungen können erst nach dem Speichern der Fahrt geändert werden.")
            return
        }
        _settings.value = updated
        prefsRepo.saveSettings(updated)

        if (old.demoModeEnabled != updated.demoModeEnabled) {
            if (_calibrationUi.value.isSampling || _calibrationUi.value.isCountingDown) cancelCalibration()
            _telemetry.value = LiveTelemetry()
            resetPeaks()
            sparkBuffer.clear()
            kammBuffer.clear()
            _sparklineLean.value = emptyList()
            _kammTrail.value = emptyList()
            refreshDataSource()
        } else {
            sensorEngine.updateConfig(updated, _calibration.value)
        }
    }

    fun startRecording() {
        if (_recording.value.isRecording || saveJob?.isActive == true) return
        if (_calibrationUi.value.isSampling || _calibrationUi.value.isCountingDown) {
            showToast("Bitte erst die Kalibrierung abschließen.")
            return
        }
        if (!_settings.value.demoModeEnabled && (!_calibration.value.isCalibrated || !sensorEngine.hasRideAttitude())) {
            showToast("Zuerst im Stand kalibrieren und auf einen aktiven 3D-Rotationssensor warten.")
            return
        }
        if (_settings.value.autoResetPeaksOnStart) resetPeaks()

        recordedSamples.clear()
        recStartEpochMs = System.currentTimeMillis()
        rideClock = RideClock(SystemClock.elapsedRealtime())
        recordingId = UUID.randomUUID().toString()
        recordingIsDemo = _settings.value.demoModeEnabled
        recAccumulatedDistanceM = 0.0
        nextRecSampleMs = 0L
        previousDistanceSample = null
        recPeakLeft = 0f
        recPeakRight = 0f

        val labelFmt = SimpleDateFormat("dd.MM. HH:mm", Locale.GERMAN)
        val rideName = (if (recordingIsDemo) "Demo-Fahrt • " else "Fahrt • ") +
            labelFmt.format(Date(recStartEpochMs))
        _recording.value = RecordingState(isRecording = true, currentRideName = rideName)
        startForegroundRecording()
        recTimerJob?.cancel()
        recTimerJob = viewModelScope.launch {
            while (isActive && _recording.value.isRecording) {
                _recording.value = _recording.value.copy(
                    elapsedMs = rideClock?.activeTime(SystemClock.elapsedRealtime()) ?: 0L,
                    distanceMeters = recAccumulatedDistanceM,
                    sampleCount = recordedSamples.size,
                    activePeakLeft = recPeakLeft,
                    activePeakRight = recPeakRight
                )
                delay(250L)
            }
        }

        // Periodic atomic checkpoints: the last completed one survives process death.
        checkpointJob = viewModelScope.launch {
            var lastCheckpointCount = 0
            while (isActive && _recording.value.isRecording) {
                delay(60_000L)
                if (recordedSamples.size >= 3 && recordedSamples.size != lastCheckpointCount) {
                    val snapshot = recordedSamples.toList()
                    try {
                        val summary = currentSummary(snapshot)
                        withContext(Dispatchers.IO) { rideRepo.saveRide(summary, snapshot) }
                        lastCheckpointCount = snapshot.size
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { showToast("Zwischenspeichern fehlgeschlagen.") }
                }
            }
        }
        alertManager.triggerShortTick()
        showToast(if (!recordingIsDemo && !backgroundRecordingAllowed())
            "Aufzeichnung gestartet – beim App-Wechsel wird pausiert."
        else "Aufzeichnung gestartet")
    }

    private fun backgroundRecordingAllowed(): Boolean =
        checkLocationPermission() && NotificationManagerCompat.from(getApplication<Application>()).areNotificationsEnabled()

    private fun startForegroundRecording() {
        foregroundReady = false
        if (!recordingIsDemo && backgroundRecordingAllowed()) {
            if (!TelemetryForegroundService.start(getApplication(), _recording.value.currentRideName)) {
                onForegroundServiceFailure()
            }
        }
    }

    private fun stopForegroundRecording() {
        foregroundReady = false
        TelemetryForegroundService.stop(getApplication())
    }

    private fun pauseRecording() {
        val cur = _recording.value
        if (!cur.isRecording || cur.isPaused) return
        val now = SystemClock.elapsedRealtime()
        rideClock?.pause(now)
        previousDistanceSample = null
        _recording.value = cur.copy(
            isPaused = true,
            elapsedMs = rideClock?.activeTime(now) ?: cur.elapsedMs
        )
        stopForegroundRecording()
        refreshDataSource()
    }

    fun pauseFromNotification() {
        pauseRecording()
    }

    fun togglePauseRecording() {
        val cur = _recording.value
        if (!cur.isRecording || saveJob?.isActive == true) return
        if (cur.isPaused) {
            rideClock?.resume(SystemClock.elapsedRealtime())
            nextRecSampleMs = 0L
            previousDistanceSample = null
            _recording.value = cur.copy(isPaused = false)
            refreshDataSource()
            startForegroundRecording()
        } else pauseRecording()
        alertManager.triggerShortTick()
    }

    private suspend fun currentSummary(snapshot: List<TelemetrySample>): RideSummary {
        val id = recordingId
        val name = _recording.value.currentRideName
        val start = recStartEpochMs
        val distance = recAccumulatedDistanceM
        val threshold = _settings.value.cornerThresholdDeg
        val isDemo = recordingIsDemo
        val duration = rideClock?.activeTime(SystemClock.elapsedRealtime())
        return withContext(Dispatchers.Default) {
            rideRepo.buildSummaryFromSamples(
                id = id, name = name, startedAtMs = start, distanceMeters = distance,
                samples = snapshot, cornerThresholdDeg = threshold, isSample = isDemo,
                activeDurationMs = duration
            )
        }
    }

    fun stopAndSaveRecording() {
        if (!_recording.value.isRecording || saveJob?.isActive == true) return
        pauseRecording()
        val snapshot = recordedSamples.toList()
        saveJob = viewModelScope.launch {
            checkpointJob?.cancelAndJoin()
            if (snapshot.size < 3) {
                _recording.value = RecordingState()
                recTimerJob?.cancel()
                refreshDataSource()
                showToast("Aufzeichnung zu kurz – nicht gespeichert")
                return@launch
            }
            try {
                val summary = currentSummary(snapshot)
                val list = withContext(Dispatchers.IO) {
                    rideRepo.saveRide(summary, snapshot)
                    rideRepo.listSummaries()
                }
                recTimerJob?.cancel()
                _recording.value = RecordingState()
                refreshDataSource()
                recordedSamples.clear()
                _rideSummaries.value = list
                detailJob?.cancel()
                _selectedRide.value = RideRecord(summary, snapshot)
                alertManager.triggerCalibrationSuccess()
                showToast("Fahrt gespeichert (${snapshot.size} Messpunkte)")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {
                showToast("Speichern fehlgeschlagen – Fahrt bleibt pausiert. Bitte erneut speichern.")
            }
        }
    }

    fun loadRideDetail(id: String) {
        if (_rideBusy.value || _selectedRide.value?.summary?.id == id) return
        detailJob?.cancel()
        _selectedRide.value = null
        detailJob = viewModelScope.launch {
            val rec = withContext(Dispatchers.IO) { rideRepo.loadRide(id) }
            _selectedRide.value = rec
            if (rec == null) showToast("Tour nicht gefunden.")
        }
    }

    fun loadSampleRide() {
        if (_rideBusy.value) return
        detailJob?.cancel()
        _rideBusy.value = true
        viewModelScope.launch {
            try {
                val (sample, list) = withContext(Dispatchers.IO) {
                    rideRepo.createSampleRide(1)
                    val first = rideRepo.createSampleRide(0)
                    first to rideRepo.listSummaries()
                }
                _rideSummaries.value = list
                _selectedRide.value = sample
                showToast("Zwei Beispieltouren geladen (Demo)")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { showToast("Beispieltouren konnten nicht geladen werden.") }
            finally { _rideBusy.value = false }
        }
    }

    fun importRide(uri: Uri) {
        if (_rideBusy.value) return
        detailJob?.cancel()
        _rideBusy.value = true
        val threshold = _settings.value.cornerThresholdDeg
        viewModelScope.launch {
            try {
                val (record, list) = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: "MotoLean-Import"
                    val data = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        RideImport.read(it, name)
                    } ?: throw IllegalArgumentException("Datei konnte nicht geöffnet werden.")
                    val rec = rideRepo.saveImportedRide(data, threshold)
                    rec to rideRepo.listSummaries()
                }
                _rideSummaries.value = list
                _selectedRide.value = record
                showToast("Importiert: ${record.samples.size} Messpunkte")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { showToast("Import fehlgeschlagen: ${e.message?.take(100) ?: "Ungültige Datei"}") }
            finally { _rideBusy.value = false }
        }
    }

    fun deleteRide(id: String) {
        if (_rideBusy.value) { showToast("Bitte den laufenden Import oder Export abwarten."); return }
        if (_recording.value.isRecording && id == recordingId) {
            showToast("Aktive Fahrt kann nicht gelöscht werden.")
            return
        }
        detailJob?.cancel()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                rideRepo.deleteRide(id)
                ExportHelper.deleteCachedExports(getApplication(), id)
            }
            val list = withContext(Dispatchers.IO) { rideRepo.listSummaries() }
            _rideSummaries.value = list
            if (_selectedRide.value?.summary?.id == id) {
                _selectedRide.value = list.firstOrNull()?.let { first ->
                    withContext(Dispatchers.IO) { rideRepo.loadRide(first.id) }
                }
            }
            showToast("Fahrt gelöscht")
        }
    }

    fun deleteAllRides() {
        if (_rideBusy.value) { showToast("Bitte den laufenden Import oder Export abwarten."); return }
        if (_recording.value.isRecording) {
            showToast("Zuerst die aktuelle Fahrt speichern.")
            return
        }
        detailJob?.cancel()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                rideRepo.deleteAllRides()
                ExportHelper.deleteCachedExports(getApplication())
            }
            _rideSummaries.value = emptyList()
            _selectedRide.value = null
            showToast("Alle Fahrten gelöscht")
        }
    }

    fun exportSelectedRide(format: ExportFormat) {
        val rec = _selectedRide.value ?: return
        if (format == ExportFormat.TELEMETRY_OVERLAY && !rec.summary.hasAbsoluteTime) {
            showToast("CSV-Import ohne UTC-Zeitbasis. Verwende Video-SRT mit manuellem Offset.")
            return
        }
        exportRide { ExportHelper.prepareShare(getApplication(), rec, format) }
    }

    fun exportVideoSrt(offsetMs: Long, durationMs: Long) {
        val rec = _selectedRide.value ?: return
        val unit = _settings.value.speedUnit
        exportRide { ExportHelper.prepareSrtShare(getApplication(), rec, offsetMs, durationMs, unit) }
    }

    private fun exportRide(prepare: () -> android.content.Intent?) {
        if (_rideBusy.value || _selectedRide.value?.samples.isNullOrEmpty()) return
        _rideBusy.value = true
        viewModelScope.launch {
            try {
                val intent = withContext(Dispatchers.IO) { prepare() }
                if (intent == null || !activityVisible ||
                    runCatching { getApplication<Application>().startActivity(intent) }.isFailure) {
                    showToast("Export fehlgeschlagen oder App nicht im Vordergrund.")
                }
            } finally { _rideBusy.value = false }
        }
    }

    override fun onCleared() {
        super.onCleared()
        recTimerJob?.cancel()
        checkpointJob?.cancel()
        demoJob?.cancel()
        calibJob?.cancel()
        sensorEngine.stop()
        TelemetryForegroundService.stop(getApplication())
        alertManager.release()
    }
}
