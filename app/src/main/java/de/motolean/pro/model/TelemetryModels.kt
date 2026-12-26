package de.motolean.pro.model

enum class MountOrientation(val label: String, val shortLabel: String) {
    AUTO("Automatisch (bei Kalibrierung)", "Auto"),
    PORTRAIT("Hochformat (Quad-Lock Mitte)", "Hochformat"),
    LANDSCAPE_LEFT("Querformat (Kopf links)", "Quer L"),
    LANDSCAPE_RIGHT("Querformat (Kopf rechts)", "Quer R")
}

enum class SensorSourceType(val label: String, val description: String) {
    GAME_ROTATION_VECTOR(
        "Game Rotation Vector (Empfohlen)",
        "Gyro + Beschleunigung ohne Magnetometer – immun gegen Zündspulen & Stahlrahmen."
    ),
    ROTATION_VECTOR(
        "Rotation Vector (mit Kompass)",
        "Nutzt zusätzlich das Magnetometer für Nord-Referenz. Kann nahe dem Tank/Motor stören."
    )
}

enum class FusionAlgorithm(val label: String, val description: String) {
    COMPLEMENTARY_GPS(
        "Fusion: Sensor + GPS-Zentripetal",
        "Kombinierte 3D-Lagesensorik mit GPS-Kompensation in langen Kurven (gegen Accel-Drift)."
    ),
    SENSOR_ONLY(
        "Nur 3D-Rotation Vector",
        "Ideal für Tests im Stand, langsame Fahrten oder ohne GPS-Signal."
    ),
    CENTRIPETAL_GPS(
        "GPS-Physik (stark gewichtet)",
        "Schätzt Gleichgewichtsschräglage mit Gyro + GPS; bei schnellen Bewegungen überwiegt der Lagesensor."
    )
}

enum class SensorRateMode(val label: String, val androidDelayMicros: Int, val targetHz: Int) {
    FASTEST("Ultra (ca. 100 Hz)", 10_000, 100),
    GAME("Sport (ca. 50 Hz)", 20_000, 50),
    UI("Eco (ca. 20 Hz)", 50_000, 20)
}

enum class CockpitWidgetMode(val label: String) {
    KAMM_CIRCLE("Kamm-Kreis"),
    LIVE_GRAPH("Live-Kurve"),
    COMPACT("Kompakt")
}

enum class SpeedUnit(val label: String, val factorFromMs: Float, val distanceLabel: String, val distanceFactorFromMeters: Double) {
    KMH("km/h", 3.6f, "km", 0.001),
    MPH("mph", 2.23694f, "mi", 0.000621371)
}

enum class OrientationLock(val label: String) {
    FREE("Frei"),
    PORTRAIT("Hochformat"),
    LANDSCAPE("Querformat")
}

enum class ExportFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val shortLabel: String,
    val fileSuffix: String = ""
) {
    CSV("csv", "text/csv", "CSV (Excel)", "CSV"),
    TELEMETRY_OVERLAY(
        extension = "csv",
        mimeType = "text/csv",
        label = "Telemetry Overlay CSV (DJI / Action)",
        shortLabel = "Overlay CSV",
        fileSuffix = "_TelemetryOverlay"
    ),
    GPX("gpx", "application/gpx+xml", "GPX (Route)", "GPX"),
    JSON("json", "application/json", "JSON (Rohdaten)", "JSON")
}

enum class AppTab(val label: String) {
    COCKPIT("Cockpit"),
    STATS("Statistik"),
    CALIBRATION("Kalibrieren"),
    SETTINGS("Settings")
}

data class CalibrationData(
    val isCalibrated: Boolean = false,
    /** World UP unit vector in device frame when bike stands upright. */
    val upX: Float = 0f,
    val upY: Float = 0.7071068f,
    val upZ: Float = 0.7071068f,
    /** Measured mounting tilt toward rider (degrees from vertical). */
    val mountTiltDeg: Float = 45f,
    val mountOrientation: MountOrientation = MountOrientation.PORTRAIT,
    /** Manual fine trim added to lean angle in degrees (-5 .. +5). */
    val rollTrimDeg: Float = 0f,
    /** Manual fine trim added to pitch angle in degrees (-15 .. +15). */
    val pitchTrimDeg: Float = 0f,
    /** Manual yaw correction in degrees if Quad Lock head sits slightly twisted (-45 .. +45). */
    val yawOffsetDeg: Float = 0f,
    val calibratedAtMillis: Long = 0L,
    val calibratedDisplayRotationDeg: Int = 0
)

data class AppSettings(
    val sensorSource: SensorSourceType = SensorSourceType.GAME_ROTATION_VECTOR,
    val fusionAlgorithm: FusionAlgorithm = FusionAlgorithm.COMPLEMENTARY_GPS,
    val sensorRateMode: SensorRateMode = SensorRateMode.GAME,
    /** 0.05 (heavily damped) .. 0.65 (very snappy). */
    val filterAlpha: Float = 0.22f,
    /** Minimum speed in km/h before GPS centripetal compensation activates. */
    val centripetalMinSpeedKmh: Float = 15f,
    /** Lean threshold (deg) counted as a corner for turn count & average lean stats. */
    val cornerThresholdDeg: Float = 15f,
    val maxGaugeAngleDeg: Int = 55,
    val warningAngleDeg: Float = 42f,
    val alarmAngleDeg: Float = 48f,
    val showDecimals: Boolean = false,
    val speedUnit: SpeedUnit = SpeedUnit.KMH,
    val audioAlertEnabled: Boolean = true,
    val hapticAlertEnabled: Boolean = true,
    val keepScreenOn: Boolean = true,
    val highContrastSunlight: Boolean = false,
    val swapLeftRight: Boolean = false,
    val autoResetPeaksOnStart: Boolean = true,
    val cockpitWidgetMode: CockpitWidgetMode = CockpitWidgetMode.KAMM_CIRCLE,
    val orientationLock: OrientationLock = OrientationLock.FREE,
    val loggingRateHz: Int = 10,
    val demoModeEnabled: Boolean = false
)

data class LiveTelemetry(
    val timestampMs: Long = 0L,
    /** Signed lean angle in degrees: negative = LEFT, positive = RIGHT. */
    val leanDeg: Float = 0f,
    /** Raw uncompensated rotation vector lean angle (for diagnostics / calibration). */
    val sensorOnlyLeanDeg: Float = 0f,
    /** Centripetal physics lean angle from GPS speed + gyro yaw rate (if active). */
    val centripetalLeanDeg: Float? = null,
    /** Signed pitch angle in degrees: positive = nose up / wheelie, negative = braking / stoppie. */
    val pitchDeg: Float = 0f,
    /** Raw gravity-relative roll & pitch offset from calibrated upright zero (for bubble level). */
    val calibDevRollDeg: Float = 0f,
    val calibDevPitchDeg: Float = 0f,
    /** Lateral G (positive = right). */
    val gLat: Float = 0f,
    /** Longitudinal G (positive = acceleration, negative = braking). */
    val gLon: Float = 0f,
    val gTotal: Float = 0f,
    val speedMs: Float = 0f,
    val gpsAccuracyM: Float = -1f,
    val hasGpsFix: Boolean = false,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val altitudeM: Double = 0.0,
    val yawRateRadSec: Float = 0f,
    val sensorHz: Float = 0f,
    val mountTiltNowDeg: Float = 0f,
    val activeSensorName: String = "Initialisiere...",
    val fusionActive: Boolean = false,
    val peakLeftDeg: Float = 0f,
    val peakRightDeg: Float = 0f,
    val peakAccelG: Float = 0f,
    val peakBrakeG: Float = 0f,
    val peakLatG: Float = 0f,
    val peakPitchUpDeg: Float = 0f,
    val peakPitchDownDeg: Float = 0f,
    val alertLevel: Int = 0, // 0 = normal, 1 = warning, 2 = alarm
    val hasValidAttitude: Boolean = false,
    val hasGpsSpeed: Boolean = hasGpsFix,
    val hasGpsAltitude: Boolean = hasGpsFix
)

data class TelemetrySample(
    /** Elapsed milliseconds since recording started. */
    val tMs: Long,
    val leanDeg: Float,
    val pitchDeg: Float,
    val speedMs: Float,
    val gLat: Float,
    val gLon: Float,
    val lat: Double,
    val lon: Double,
    val alt: Double,
    val gpsOk: Boolean,
    val speedOk: Boolean = gpsOk,
    val altitudeOk: Boolean = gpsOk
)

data class RideSummary(
    val id: String,
    val name: String,
    val startedAtMs: Long,
    val durationMs: Long,
    val distanceMeters: Double,
    val maxLeftDeg: Float,
    val maxRightDeg: Float,
    val avgCornerLeanDeg: Float,
    val leftCorners: Int,
    val rightCorners: Int,
    val maxSpeedMs: Float,
    val avgSpeedMs: Float,
    val maxAccelG: Float,
    val maxBrakeG: Float,
    val maxLatG: Float,
    val maxWheelieDeg: Float,
    val isSample: Boolean = false,
    /** Distribution bins for left & right: [0-10, 10-20, 20-30, 30-40, 40-50, 50+] */
    val leftBins: List<Int> = List(6) { 0 },
    val rightBins: List<Int> = List(6) { 0 },
    val cornerThresholdDeg: Float = 15f,
    val hasAbsoluteTime: Boolean = true
)

data class RideRecord(
    val summary: RideSummary,
    val samples: List<TelemetrySample>
)

data class SensorCapabilities(
    val hasGameRotationVector: Boolean = false,
    val hasRotationVector: Boolean = false,
    val hasGyroscope: Boolean = false,
    val hasLinearAccel: Boolean = false,
    val hasAccelerometer: Boolean = false
)

data class CalibrationUiState(
    val isCountingDown: Boolean = false,
    val countdownValue: Int = 0,
    val isSampling: Boolean = false,
    val sampleProgress: Float = 0f,
    val lastMessage: String? = null
)

data class RecordingState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedMs: Long = 0L,
    val distanceMeters: Double = 0.0,
    val sampleCount: Int = 0,
    val activePeakLeft: Float = 0f,
    val activePeakRight: Float = 0f,
    val currentRideName: String = ""
)
