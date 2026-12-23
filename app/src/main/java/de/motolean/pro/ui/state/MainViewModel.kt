package de.motolean.pro.ui.state

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.motolean.pro.data.PreferencesRepository
import de.motolean.pro.data.RideRepository
import de.motolean.pro.math.LeanAngleMath
import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.AppTab
import de.motolean.pro.model.CalibrationData
import de.motolean.pro.model.CalibrationUiState
import de.motolean.pro.model.ExportFormat
import de.motolean.pro.model.LiveTelemetry
import de.motolean.pro.model.MountOrientation
import de.motolean.pro.model.RecordingState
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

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
    private var lastRecSampleMs = 0L
    private var lastRecLat = 0.0
    private var lastRecLon = 0.0
    private var hasLastRecPos = false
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
            loaded.firstOrNull()?.let { first ->
                loadRideDetail(first.id)
            }
        }
        startDataSource()
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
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
        }
    }

    private fun checkLocationPermission(): Boolean {
        val ctx = getApplication<Application>()
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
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
            var lastMs = System.currentTimeMillis()
            while (isActive && _settings.value.demoModeEnabled) {
                val now = System.currentTimeMillis()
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
        // Update session peaks
        if (raw.leanDeg < 0f && -raw.leanDeg > peakLeft) peakLeft = -raw.leanDeg
        if (raw.leanDeg > 0f && raw.leanDeg > peakRight) peakRight = raw.leanDeg
        if (raw.gLon > peakAccelG) peakAccelG = raw.gLon
        if (-raw.gLon > peakBrakeG) peakBrakeG = -raw.gLon
        if (abs(raw.gLat) > peakLatG) peakLatG = abs(raw.gLat)
        if (raw.pitchDeg > peakPitchUp) peakPitchUp = raw.pitchDeg
        if (raw.pitchDeg < peakPitchDown) peakPitchDown = raw.pitchDeg

        val enriched = raw.copy(
            peakLeftDeg = peakLeft,
            peakRightDeg = peakRight,
            peakAccelG = peakAccelG,
            peakBrakeG = peakBrakeG,
            peakLatG = peakLatG,
            peakPitchUpDeg = peakPitchUp,
            peakPitchDownDeg = peakPitchDown
        )
        _telemetry.value = enriched

        val nowMs = raw.timestampMs
        if (nowMs - lastUiHistoryPushMs >= 50L) {
            lastUiHistoryPushMs = nowMs
            sparkBuffer.addLast(enriched.leanDeg)
            while (sparkBuffer.size > 90) sparkBuffer.removeFirst()
            _sparklineLean.value = sparkBuffer.toList()

            kammBuffer.addLast(enriched.gLat to enriched.gLon)
            while (kammBuffer.size > 48) kammBuffer.removeFirst()
            _kammTrail.value = kammBuffer.toList()
        }

        // Alerts only on Cockpit tab and when not calibrating
        if (enriched.alertLevel > 0 && !_calibrationUi.value.isSampling && !_calibrationUi.value.isCountingDown) {
            val s = _settings.value
            if (_selectedTab.value == AppTab.COCKPIT && (s.audioAlertEnabled || s.hapticAlertEnabled)) {
                alertManager.triggerLeanAlert(enriched.alertLevel, s.audioAlertEnabled, s.hapticAlertEnabled)
            }
        }

        // Recording sample capture
        val rec = _recording.value
        if (rec.isRecording && !rec.isPaused) {
            val minIntervalMs = (1000L / _settings.value.loggingRateHz.coerceIn(5, 20))
            if (nowMs - lastRecSampleMs >= minIntervalMs) {
                lastRecSampleMs = nowMs
                val tRel = (nowMs - recStartEpochMs).coerceAtLeast(0L)
                if (enriched.leanDeg < 0f && -enriched.leanDeg > recPeakLeft) recPeakLeft = -enriched.leanDeg
                if (enriched.leanDeg > 0f && enriched.leanDeg > recPeakRight) recPeakRight = enriched.leanDeg

                if (enriched.hasGpsFix) {
                    if (hasLastRecPos) {
                        val step = haversineMeters(lastRecLat, lastRecLon, enriched.latitude, enriched.longitude)
                        if (step in 0.5..150.0) recAccumulatedDistanceM += step
                    }
                    lastRecLat = enriched.latitude
                    lastRecLon = enriched.longitude
                    hasLastRecPos = true
                }

                synchronized(recordedSamples) {
                    recordedSamples.add(
                        TelemetrySample(
                            tMs = tRel,
                            leanDeg = enriched.leanDeg,
                            pitchDeg = enriched.pitchDeg,
                            speedMs = enriched.speedMs,
                            gLat = enriched.gLat,
                            gLon = enriched.gLon,
                            lat = enriched.latitude,
                            lon = enriched.longitude,
                            alt = enriched.altitudeM,
                            gpsOk = enriched.hasGpsFix
                        )
                    )
                }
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
        val up = sensorEngine.captureCurrentUpVector()
        val tilt = LeanAngleMath.computeMountTiltDeg(up)
        val updated = _calibration.value.copy(
            isCalibrated = true,
            upX = up.x,
            upY = up.y,
            upZ = up.z,
            mountTiltDeg = tilt,
            calibratedAtMillis = System.currentTimeMillis()
        )
        applyCalibration(updated)
        alertManager.triggerCalibrationSuccess()
        showToast("Schnell-Nullpunkt gesetzt (${String.format(Locale.GERMAN, "%.0f°", tilt)} Neigung)")
    }

    fun startCountdownCalibration() {
        if (_settings.value.demoModeEnabled) {
            _calibrationUi.value = CalibrationUiState(lastMessage = "Demo-Modus aktiv – schalte Demo aus, um den echten Quad-Lock-Sensor zu kalibrieren.")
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
                delay(900L)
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
                        calibratedAtMillis = System.currentTimeMillis()
                    )
                    applyCalibration(updated)
                    alertManager.triggerCalibrationSuccess()
                    _calibrationUi.value = CalibrationUiState(
                        lastMessage = "Erfolgreich kalibriert! Montagewinkel: ${String.format(Locale.GERMAN, "%.1f°", tilt)} Richtung Fahrer."
                    )
                    resetPeaks()
                }
            )
        }
    }

    fun cancelCalibration() {
        calibJob?.cancel()
        sensorEngine.cancelCalibrationCapture()
        _calibrationUi.value = CalibrationUiState(lastMessage = "Kalibrierung abgebrochen.")
    }

    fun updateCalibration(transform: (CalibrationData) -> CalibrationData) {
        applyCalibration(transform(_calibration.value))
    }

    fun resetCalibrationDefaults() {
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
        _settings.value = updated
        prefsRepo.saveSettings(updated)

        if (old.demoModeEnabled != updated.demoModeEnabled) {
            resetPeaks()
            sparkBuffer.clear()
            kammBuffer.clear()
            _sparklineLean.value = emptyList()
            _kammTrail.value = emptyList()
            startDataSource()
        } else {
            sensorEngine.updateConfig(updated, _calibration.value)
        }
    }

    fun startRecording() {
        if (_recording.value.isRecording) return
        if (_settings.value.autoResetPeaksOnStart) resetPeaks()

        synchronized(recordedSamples) { recordedSamples.clear() }
        recStartEpochMs = System.currentTimeMillis()
        recAccumulatedDistanceM = 0.0
        lastRecSampleMs = 0L
        hasLastRecPos = false
        recPeakLeft = 0f
        recPeakRight = 0f

        val labelFmt = SimpleDateFormat("dd.MM. HH:mm", Locale.GERMAN)
        val rideName = (if (_settings.value.demoModeEnabled) "Demo-Fahrt • " else "Fahrt • ") +
            labelFmt.format(Date(recStartEpochMs))

        _recording.value = RecordingState(
            isRecording = true,
            isPaused = false,
            elapsedMs = 0L,
            distanceMeters = 0.0,
            sampleCount = 0,
            activePeakLeft = 0f,
            activePeakRight = 0f,
            currentRideName = rideName
        )

        if (checkLocationPermission()) {
            TelemetryForegroundService.start(getApplication(), rideName)
        }

        recTimerJob?.cancel()
        recTimerJob = viewModelScope.launch {
            while (isActive && _recording.value.isRecording) {
                val count = synchronized(recordedSamples) { recordedSamples.size }
                _recording.value = _recording.value.copy(
                    elapsedMs = if (!_recording.value.isPaused) (System.currentTimeMillis() - recStartEpochMs).coerceAtLeast(0L) else _recording.value.elapsedMs,
                    distanceMeters = recAccumulatedDistanceM,
                    sampleCount = count,
                    activePeakLeft = recPeakLeft,
                    activePeakRight = recPeakRight
                )
                delay(250L)
            }
        }
        alertManager.triggerShortTick()
        showToast("Aufzeichnung gestartet")
    }

    fun togglePauseRecording() {
        val cur = _recording.value
        if (!cur.isRecording) return
        _recording.value = cur.copy(isPaused = !cur.isPaused)
        alertManager.triggerShortTick()
    }

    fun stopAndSaveRecording() {
        val cur = _recording.value
        if (!cur.isRecording) return
        recTimerJob?.cancel()
        TelemetryForegroundService.stop(getApplication())

        val snapshot = synchronized(recordedSamples) { recordedSamples.toList() }
        val distSnapshot = recAccumulatedDistanceM
        val name = cur.currentRideName
        val startMs = recStartEpochMs
        val cornerThr = _settings.value.cornerThresholdDeg

        _recording.value = RecordingState()

        if (snapshot.size < 3) {
            showToast("Aufzeichnung zu kurz – nicht gespeichert")
            return
        }

        viewModelScope.launch {
            val savedSummary = withContext(Dispatchers.IO) {
                val summary = rideRepo.buildSummaryFromSamples(
                    name = name,
                    startedAtMs = startMs,
                    distanceMeters = distSnapshot,
                    samples = snapshot,
                    cornerThresholdDeg = cornerThr
                )
                rideRepo.saveRide(summary, snapshot)
                summary
            }
            val list = withContext(Dispatchers.IO) { rideRepo.listSummaries() }
            _rideSummaries.value = list
            _selectedRide.value = RideRecord(savedSummary, snapshot)
            alertManager.triggerCalibrationSuccess()
            showToast("Fahrt gespeichert (${snapshot.size} Messpunkte)")
        }
    }

    fun loadRideDetail(id: String) {
        viewModelScope.launch {
            val rec = withContext(Dispatchers.IO) { rideRepo.loadRide(id) }
            _selectedRide.value = rec
        }
    }

    fun loadSampleRide() {
        viewModelScope.launch {
            val sample = withContext(Dispatchers.IO) { rideRepo.createSampleRide() }
            val list = withContext(Dispatchers.IO) { rideRepo.listSummaries() }
            _rideSummaries.value = list
            _selectedRide.value = sample
            showToast("Beispieltour geladen")
        }
    }

    fun deleteRide(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { rideRepo.deleteRide(id) }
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
        viewModelScope.launch {
            withContext(Dispatchers.IO) { rideRepo.deleteAllRides() }
            _rideSummaries.value = emptyList()
            _selectedRide.value = null
            showToast("Alle Fahrten gelöscht")
        }
    }

    fun exportSelectedRide(format: ExportFormat) {
        val rec = _selectedRide.value
        if (rec == null || rec.samples.isEmpty()) {
            showToast("Keine Tourdaten zum Exportieren ausgewählt")
            return
        }
        val ok = ExportHelper.shareRide(getApplication(), rec, format)
        if (!ok) showToast("Export fehlgeschlagen")
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * kotlin.math.atan2(sqrt(a), sqrt(max(0.0, 1 - a)))
        return r * c
    }

    override fun onCleared() {
        super.onCleared()
        recTimerJob?.cancel()
        demoJob?.cancel()
        calibJob?.cancel()
        sensorEngine.stop()
        TelemetryForegroundService.stop(getApplication())
        alertManager.release()
    }
}
