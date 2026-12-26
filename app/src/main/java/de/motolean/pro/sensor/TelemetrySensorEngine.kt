package de.motolean.pro.sensor

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import de.motolean.pro.math.LeanAngleMath
import de.motolean.pro.math.Vec3
import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.CalibrationData
import de.motolean.pro.model.LiveTelemetry
import de.motolean.pro.model.SensorCapabilities
import de.motolean.pro.model.SensorSourceType
import kotlin.math.abs
import kotlin.math.hypot

class TelemetrySensorEngine(
    private val context: Context,
    private val onTelemetry: (LiveTelemetry) -> Unit
) : SensorEventListener, LocationListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private var rotVectorSensor: Sensor? = null
    private var gyroSensor: Sensor? = null
    private var linearAccelSensor: Sensor? = null
    private var accelSensor: Sensor? = null
    private var activeRotSensorName = "Kein Rotationssensor"

    private var running = false
    private var gpsRunning = false

    private var settings = AppSettings()
    private var calibration = CalibrationData()
    private var basis = buildBasis()

    private fun buildBasis() = LeanAngleMath.buildBikeBasis(
        LeanAngleMath.upVectorFrom(calibration), calibration.mountOrientation,
        calibration.calibratedDisplayRotationDeg, calibration.yawOffsetDeg
    )

    // Reusable matrix buffer (avoids allocations at 50-100 Hz)
    private val rotationMatrix = FloatArray(9)

    // Latest raw vectors
    private var latestUpDev = Vec3(0f, 0.7071f, 0.7071f)
    private var latestGyro = Vec3.ZERO
    private var latestLinAccel = Vec3.ZERO
    private var hasLinearAccel = false
    private var lastAttitudeNs = 0L
    private var lastGyroNs = 0L
    private var lastLinearAccelNs = 0L
    private var steadyTurnWeight = 0f

    // Latest GPS state
    private var speedMs = 0f
    private var gpsAccuracyM = -1f
    private var hasGpsFix = false
    private var latitude = 0.0
    private var longitude = 0.0
    private var altitudeM = 0.0
    private var lastGpsFixNs = 0L
    private var gpsHasSpeed = false
    private var gpsHasAltitude = false

    // Filtered telemetry values
    private var filteredLean = 0f
    private var filteredPitch = 0f
    private var filteredGLat = 0f
    private var filteredGLon = 0f
    private var filterInitialized = false

    // Sampling rate estimation
    private var sampleCounter = 0
    private var lastHzWindowNs = 0L
    private var measuredHz = 0f

    // Calibration sampling buffer
    @Volatile private var capturingCalibration = false
    private val calibrationSamples = ArrayList<Vec3>(80)
    private var calibrationTargetCount = 60
    private var onCalibProgress: ((Float) -> Unit)? = null
    private var onCalibDone: ((Vec3, Float) -> Unit)? = null
    private var onCalibUnstable: (() -> Unit)? = null

    fun detectCapabilities(): SensorCapabilities {
        return SensorCapabilities(
            hasGameRotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null,
            hasRotationVector = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null,
            hasGyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null,
            hasLinearAccel = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) != null,
            hasAccelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
        )
    }

    fun updateConfig(newSettings: AppSettings, newCalibration: CalibrationData) {
        val sourceChanged = newSettings.sensorSource != settings.sensorSource
        val rateChanged = newSettings.sensorRateMode.androidDelayMicros != settings.sensorRateMode.androidDelayMicros
        if (newCalibration != calibration || newSettings.swapLeftRight != settings.swapLeftRight ||
            newSettings.fusionAlgorithm != settings.fusionAlgorithm) filterInitialized = false
        settings = newSettings
        if (calibration != newCalibration) {
            calibration = newCalibration
            basis = buildBasis()
        }
        if (running && (sourceChanged || rateChanged)) {
            unregisterSensors()
            registerSensors()
        }
    }

    fun start(initialSettings: AppSettings, initialCalibration: CalibrationData) {
        settings = initialSettings
        calibration = initialCalibration
        basis = buildBasis()
        if (running) return
        running = true
        filterInitialized = false
        registerSensors()
        startGpsIfPermitted()
    }

    fun stop() {
        if (!running) return
        running = false
        cancelCalibrationCapture()
        unregisterSensors()
        stopGps()
    }

    fun hasRideAttitude(): Boolean = rotVectorSensor != null && hasFreshAttitude()

    fun hasFreshAttitude(): Boolean =
        running && lastAttitudeNs > 0L && SystemClock.elapsedRealtimeNanos() - lastAttitudeNs in 0L..500_000_000L

    private fun isStationary(nowNs: Long): Boolean =
        (!hasGpsFix || !gpsHasSpeed || nowNs - lastGpsFixNs !in 0L..3_000_000_000L || speedMs < 1f) &&
            (gyroSensor == null || (lastGyroNs > 0L && nowNs - lastGyroNs in 0L..250_000_000L && latestGyro.length() < 0.12f))

    fun captureCurrentUpVector(): Vec3? =
        if (hasFreshAttitude() && isStationary(SystemClock.elapsedRealtimeNanos())) latestUpDev else null

    fun startCalibrationCapture(
        sampleCount: Int = 60,
        onProgress: (Float) -> Unit,
        onComplete: (Vec3, Float) -> Unit,
        onUnstable: () -> Unit
    ) {
        synchronized(calibrationSamples) {
            calibrationSamples.clear()
            calibrationTargetCount = sampleCount
            onCalibProgress = onProgress
            onCalibDone = onComplete
            onCalibUnstable = onUnstable
            capturingCalibration = true
        }
    }

    fun cancelCalibrationCapture() {
        synchronized(calibrationSamples) {
            capturingCalibration = false
            calibrationSamples.clear()
            onCalibProgress = null
            onCalibDone = null
            onCalibUnstable = null
        }
    }

    private fun registerSensors() {
        val preferred = when (settings.sensorSource) {
            SensorSourceType.GAME_ROTATION_VECTOR ->
                sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
                    ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            SensorSourceType.ROTATION_VECTOR ->
                sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
                    ?: sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        }
        val delay = settings.sensorRateMode.androidDelayMicros
        rotVectorSensor = preferred?.takeIf { sensorManager.registerListener(this, it, delay) }
        gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            ?.takeIf { sensorManager.registerListener(this, it, delay) }
        linearAccelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            ?.takeIf { sensorManager.registerListener(this, it, delay) }
        hasLinearAccel = linearAccelSensor != null
        accelSensor = if (rotVectorSensor == null || !hasLinearAccel) {
            sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                ?.takeIf { sensorManager.registerListener(this, it, delay) }
        } else null

        activeRotSensorName = when (rotVectorSensor?.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR -> "GAME_ROTATION_VECTOR"
            Sensor.TYPE_ROTATION_VECTOR -> "ROTATION_VECTOR"
            else -> if (accelSensor != null) "ACCELEROMETER (nur Stand)" else "KEIN SENSOR"
        }
    }

    private fun unregisterSensors() {
        sensorManager.unregisterListener(this)
        lastAttitudeNs = 0L
        lastGyroNs = 0L
        lastLinearAccelNs = 0L
        latestGyro = Vec3.ZERO
        latestLinAccel = Vec3.ZERO
        sampleCounter = 0
        lastHzWindowNs = 0L
        measuredHz = 0f
        filterInitialized = false
        steadyTurnWeight = 0f
    }

    @SuppressLint("MissingPermission")
    fun startGpsIfPermitted() {
        if (gpsRunning || !running) return
        try {
            locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    250L,
                    0f,
                    this,
                    Looper.getMainLooper()
                )
            gpsRunning = true
        } catch (_: SecurityException) {
            gpsRunning = false
        } catch (_: Throwable) {
            gpsRunning = false
        }
    }

    fun stopGps() {
        if (gpsRunning) {
            runCatching { locationManager.removeUpdates(this) }
        }
        gpsRunning = false
        hasGpsFix = false
        gpsHasSpeed = false
        gpsHasAltitude = false
        lastGpsFixNs = 0L
        speedMs = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!running || event.values.size < 3) return
        val v = Vec3(event.values[0], event.values[1], event.values[2])
        if (!v.isFinite()) return

        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR -> {
                if (event.sensor != rotVectorSensor) return
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                val rawUp = Vec3(rotationMatrix[6], rotationMatrix[7], rotationMatrix[8])
                if (rawUp.isFinite() && rawUp.length() > 0.5f) onAttitude(rawUp.normalized(), event.timestamp)
            }
            Sensor.TYPE_GYROSCOPE -> {
                latestGyro = v
                lastGyroNs = event.timestamp
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                latestLinAccel = v
                lastLinearAccelNs = event.timestamp
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (rotVectorSensor == null && v.length() in 5f..15f) {
                    onAttitude(v.normalized(), event.timestamp)
                }
                if (!hasLinearAccel && rotVectorSensor != null && hasFreshAttitude()) {
                    latestLinAccel = v - latestUpDev * LeanAngleMath.GRAVITY
                    lastLinearAccelNs = event.timestamp
                }
            }
        }
    }

    private fun onAttitude(up: Vec3, timestampNs: Long) {
        if (timestampNs <= lastAttitudeNs || SystemClock.elapsedRealtimeNanos() - timestampNs !in 0L..500_000_000L) return
        val dt = if (lastAttitudeNs == 0L) 0.02f else (timestampNs - lastAttitudeNs) / 1e9f
        if (dt > 0.5f) {
            filterInitialized = false
            steadyTurnWeight = 0f
        }
        lastAttitudeNs = timestampNs
        latestUpDev = up
        handleCalibrationSampleIfNeeded(up)
        updateFrequency(timestampNs)
        emitTelemetry(timestampNs, dt)
    }

    private fun handleCalibrationSampleIfNeeded(upDev: Vec3) {
        if (!capturingCalibration) return
        if (!isStationary(SystemClock.elapsedRealtimeNanos()) ||
            (calibrationSamples.isNotEmpty() && upDev.dot(calibrationSamples.first()) < 0.999f)) {
            val callback = onCalibUnstable
            cancelCalibrationCapture()
            callback?.invoke()
            return
        }
        calibrationSamples.add(upDev)
        onCalibProgress?.invoke((calibrationSamples.size.toFloat() / calibrationTargetCount).coerceIn(0f, 1f))
        if (calibrationSamples.size >= calibrationTargetCount) {
            val avgUp = LeanAngleMath.averageUnitVectors(calibrationSamples)
            val callback = onCalibDone
            cancelCalibrationCapture()
            callback?.invoke(avgUp, LeanAngleMath.computeMountTiltDeg(avgUp))
        }
    }

    private fun updateFrequency(nowNs: Long) {
        if (lastHzWindowNs == 0L) {
            lastHzWindowNs = nowNs
            return
        }
        sampleCounter++
        val dtNs = nowNs - lastHzWindowNs
        if (dtNs >= 500_000_000L) { // every 0.5 s
            measuredHz = (sampleCounter * 1_000_000_000f) / dtNs.toFloat()
            sampleCounter = 0
            lastHzWindowNs = nowNs
        }
    }

    private fun emitTelemetry(timestampNs: Long, dt: Float) {
        val nowMs = System.currentTimeMillis()
        val nowNs = SystemClock.elapsedRealtimeNanos()
        val freshGps = hasGpsFix && nowNs - lastGpsFixNs in 0L..3_000_000_000L
        val freshSpeed = freshGps && gpsHasSpeed
        val freshGyro = gyroSensor != null && lastGyroNs > 0L &&
            nowNs - lastGyroNs in 0L..250_000_000L
        val freshAcceleration = lastLinearAccelNs > 0L && nowNs - lastLinearAccelNs in 0L..250_000_000L

        val attitude = LeanAngleMath.computeAttitude(latestUpDev, basis)
        val rawLean = attitude.leanDeg + calibration.rollTrimDeg
        val rawPitch = attitude.pitchDeg + calibration.pitchTrimDeg

        val physicsUsable = freshSpeed && freshGyro && rotVectorSensor != null && calibration.isCalibrated
        val centripetalLean = LeanAngleMath.computeCentripetalLeanDeg(speedMs, latestGyro, basis, latestUpDev)
        // Equilibrium estimate is least reliable on turn-in, roll/pitch transients and near vertical.
        val transientRate = (latestGyro - latestUpDev * latestGyro.dot(latestUpDev)).length()
        val targetWeight = if (physicsUsable && abs(attitude.pitchDeg) < 30f) {
            (1f - (transientRate - 0.12f) / 0.5f).coerceIn(0f, 1f)
        } else 0f
        steadyTurnWeight = if (targetWeight < steadyTurnWeight) targetWeight else
            (steadyTurnWeight + dt.coerceIn(0f, 0.1f) * 1.5f).coerceAtMost(targetWeight)
        val (fusedLeanRaw, fusionActive) = LeanAngleMath.fuseLeanAngle(
            sensorLeanDeg = rawLean,
            centripetalLeanDeg = centripetalLean,
            speedMs = if (freshSpeed) speedMs else 0f,
            gpsAccuracyM = gpsAccuracyM,
            hasGpsFix = physicsUsable,
            minSpeedKmh = settings.centripetalMinSpeedKmh,
            algorithm = settings.fusionAlgorithm,
            steadyTurnWeight = steadyTurnWeight
        )

        val signedLean = if (settings.swapLeftRight) -fusedLeanRaw else fusedLeanRaw
        val sensorLeanOut = if (settings.swapLeftRight) -rawLean else rawLean
        val (gLatRaw, gLonRaw) = LeanAngleMath.computeBikeGForces(if (freshAcceleration) latestLinAccel else Vec3.ZERO, basis, latestUpDev)
        val gLatSigned = if (settings.swapLeftRight) -gLatRaw else gLatRaw

        val alpha = LeanAngleMath.timeAdjustedAlpha(settings.filterAlpha, dt)
        val gAlpha = LeanAngleMath.timeAdjustedAlpha(settings.filterAlpha * 0.85f, dt)
        if (!filterInitialized) {
            filteredLean = signedLean
            filteredPitch = rawPitch
            filteredGLat = gLatSigned
            filteredGLon = gLonRaw
            filterInitialized = true
        } else {
            filteredLean += alpha * (signedLean - filteredLean)
            filteredPitch += alpha * (rawPitch - filteredPitch)
            filteredGLat += gAlpha * (gLatSigned - filteredGLat)
            filteredGLon += gAlpha * (gLonRaw - filteredGLon)
        }

        val yawRate = if (freshGyro) LeanAngleMath.computeSignedTurnRateRadSec(latestGyro, basis, latestUpDev) else 0f
        val absLean = abs(filteredLean)
        val alertLevel = when {
            !calibration.isCalibrated || rotVectorSensor == null -> 0
            absLean >= settings.alarmAngleDeg -> 2
            absLean >= settings.warningAngleDeg -> 1
            else -> 0
        }

        onTelemetry(
            LiveTelemetry(
                timestampMs = nowMs,
                leanDeg = filteredLean,
                sensorOnlyLeanDeg = sensorLeanOut,
                centripetalLeanDeg = if (physicsUsable) (if (settings.swapLeftRight) -centripetalLean else centripetalLean) else null,
                pitchDeg = filteredPitch,
                calibDevRollDeg = attitude.leanDeg,
                calibDevPitchDeg = attitude.pitchDeg,
                gLat = filteredGLat,
                gLon = filteredGLon,
                gTotal = hypot(filteredGLat, filteredGLon),
                speedMs = if (freshSpeed) speedMs else 0f,
                gpsAccuracyM = if (freshGps) gpsAccuracyM else -1f,
                hasGpsFix = freshGps,
                latitude = if (freshGps) latitude else 0.0,
                longitude = if (freshGps) longitude else 0.0,
                altitudeM = if (freshGps && gpsHasAltitude) altitudeM else 0.0,
                yawRateRadSec = if (settings.swapLeftRight) -yawRate else yawRate,
                sensorHz = measuredHz,
                mountTiltNowDeg = LeanAngleMath.computeMountTiltDeg(latestUpDev),
                activeSensorName = activeRotSensorName,
                fusionActive = fusionActive,
                alertLevel = alertLevel,
                hasValidAttitude = true,
                hasGpsSpeed = freshSpeed,
                hasGpsAltitude = freshGps && gpsHasAltitude
            )
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onLocationChanged(location: Location) {
        if (!running || !gpsRunning) return
        val ageNs = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
        if (ageNs !in 0L..3_000_000_000L || location.elapsedRealtimeNanos <= lastGpsFixNs) return
        lastGpsFixNs = location.elapsedRealtimeNanos
        hasGpsFix = location.hasAccuracy() && location.accuracy in 0.1f..50f &&
            location.latitude in -90.0..90.0 && location.longitude in -180.0..180.0
        gpsHasSpeed = hasGpsFix && location.hasSpeed() && location.speed.isFinite() && location.speed >= 0f &&
            (!location.hasSpeedAccuracy() || location.speedAccuracyMetersPerSecond in 0f..2.5f)
        speedMs = if (gpsHasSpeed) location.speed else 0f
        gpsAccuracyM = if (hasGpsFix) location.accuracy else -1f
        latitude = if (hasGpsFix) location.latitude else 0.0
        longitude = if (hasGpsFix) location.longitude else 0.0
        gpsHasAltitude = hasGpsFix && location.hasAltitude() && location.altitude.isFinite()
        altitudeM = if (gpsHasAltitude) location.altitude else 0.0
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) {
        hasGpsFix = false
        gpsHasSpeed = false
        gpsHasAltitude = false
        speedMs = 0f
    }
}
