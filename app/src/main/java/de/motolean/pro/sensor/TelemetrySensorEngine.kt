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
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.view.Surface
import android.view.WindowManager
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
    private var lastRegisteredSource: SensorSourceType? = null
    private var lastRegisteredRate: Int = -1

    private var settings = AppSettings()
    private var calibration = CalibrationData()

    // Reusable matrix buffer (avoids allocations at 50-100 Hz)
    private val rotationMatrix = FloatArray(9)

    // Latest raw vectors
    private var latestUpDev = Vec3(0f, 0.7071f, 0.7071f)
    private var latestGyro = Vec3.ZERO
    private var latestLinAccel = Vec3.ZERO
    private var hasLinearAccel = false

    // Latest GPS state
    private var speedMs = 0f
    private var gpsAccuracyM = -1f
    private var hasGpsFix = false
    private var latitude = 0.0
    private var longitude = 0.0
    private var altitudeM = 0.0
    private var lastGpsFixMs = 0L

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
        settings = newSettings
        calibration = newCalibration
        if (running && (sourceChanged || rateChanged)) {
            unregisterSensors()
            registerSensors()
        }
    }

    fun start(initialSettings: AppSettings, initialCalibration: CalibrationData) {
        settings = initialSettings
        calibration = initialCalibration
        if (running) return
        running = true
        filterInitialized = false
        registerSensors()
        startGpsIfPermitted()
    }

    fun stop() {
        if (!running) return
        running = false
        unregisterSensors()
        stopGps()
    }

    fun captureCurrentUpVector(): Vec3 = latestUpDev.normalized()

    fun startCalibrationCapture(
        sampleCount: Int = 60,
        onProgress: (Float) -> Unit,
        onComplete: (Vec3, Float) -> Unit
    ) {
        synchronized(calibrationSamples) {
            calibrationSamples.clear()
            calibrationTargetCount = sampleCount
            onCalibProgress = onProgress
            onCalibDone = onComplete
            capturingCalibration = true
        }
    }

    fun cancelCalibrationCapture() {
        synchronized(calibrationSamples) {
            capturingCalibration = false
            calibrationSamples.clear()
            onCalibProgress = null
            onCalibDone = null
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
        rotVectorSensor = preferred
        gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        linearAccelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        hasLinearAccel = linearAccelSensor != null

        activeRotSensorName = when (preferred?.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR -> "GAME_ROTATION_VECTOR"
            Sensor.TYPE_ROTATION_VECTOR -> "ROTATION_VECTOR"
            else -> if (accelSensor != null) "ACCELEROMETER (Fallback)" else "KEIN SENSOR"
        }

        val delay = settings.sensorRateMode.androidDelayMicros
        lastRegisteredSource = settings.sensorSource
        lastRegisteredRate = delay

        preferred?.let { sensorManager.registerListener(this, it, delay) }
        gyroSensor?.let { sensorManager.registerListener(this, it, delay) }
        if (linearAccelSensor != null) {
            sensorManager.registerListener(this, linearAccelSensor, delay)
        } else {
            accelSensor?.let { sensorManager.registerListener(this, it, delay) }
        }
        if (preferred == null && accelSensor != null) {
            sensorManager.registerListener(this, accelSensor, delay)
        }
    }

    private fun unregisterSensors() {
        sensorManager.unregisterListener(this)
    }

    @SuppressLint("MissingPermission")
    fun startGpsIfPermitted() {
        if (gpsRunning || !running) return
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    250L,
                    0f,
                    this,
                    Looper.getMainLooper()
                )
                gpsRunning = true
            }
        } catch (_: SecurityException) {
            gpsRunning = false
        } catch (_: Throwable) {
            gpsRunning = false
        }
    }

    private fun stopGps() {
        if (!gpsRunning) return
        try {
            locationManager.removeUpdates(this)
        } catch (_: Throwable) {
        } finally {
            gpsRunning = false
        }
    }

    @Suppress("DEPRECATION")
    private fun getDisplayRotationDeg(): Int {
        return try {
            val rotation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.rotation ?: Surface.ROTATION_0
            } else {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                wm.defaultDisplay.rotation
            }
            when (rotation) {
                Surface.ROTATION_90 -> 90
                Surface.ROTATION_180 -> 180
                Surface.ROTATION_270 -> 270
                else -> 0
            }
        } catch (_: Throwable) {
            0
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR,
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                latestUpDev = LeanAngleMath.worldUpInDeviceFrame(rotationMatrix)
                handleCalibrationSampleIfNeeded(latestUpDev)
                updateFrequency(event.timestamp)
                emitTelemetry()
            }

            Sensor.TYPE_GYROSCOPE -> {
                latestGyro = Vec3(event.values[0], event.values[1], event.values[2])
            }

            Sensor.TYPE_LINEAR_ACCELERATION -> {
                latestLinAccel = Vec3(event.values[0], event.values[1], event.values[2])
            }

            Sensor.TYPE_ACCELEROMETER -> {
                if (rotVectorSensor == null) {
                    latestUpDev = Vec3(event.values[0], event.values[1], event.values[2]).normalized()
                    handleCalibrationSampleIfNeeded(latestUpDev)
                    updateFrequency(event.timestamp)
                    emitTelemetry()
                }
                if (!hasLinearAccel) {
                    // Approximate linear acceleration by subtracting gravity estimate
                    val gVec = latestUpDev * LeanAngleMath.GRAVITY
                    latestLinAccel = Vec3(
                        event.values[0] - gVec.x,
                        event.values[1] - gVec.y,
                        event.values[2] - gVec.z
                    )
                }
            }
        }
    }

    private fun handleCalibrationSampleIfNeeded(upDev: Vec3) {
        if (!capturingCalibration) return
        val progress: Float
        var finishedResult: Pair<Vec3, Float>? = null
        var progressCb: ((Float) -> Unit)?
        var doneCb: ((Vec3, Float) -> Unit)?
        synchronized(calibrationSamples) {
            if (!capturingCalibration) return
            calibrationSamples.add(upDev)
            progress = (calibrationSamples.size.toFloat() / calibrationTargetCount).coerceIn(0f, 1f)
            progressCb = onCalibProgress
            doneCb = onCalibDone
            if (calibrationSamples.size >= calibrationTargetCount) {
                val avgUp = LeanAngleMath.averageUnitVectors(calibrationSamples)
                val tilt = LeanAngleMath.computeMountTiltDeg(avgUp)
                capturingCalibration = false
                calibrationSamples.clear()
                onCalibProgress = null
                onCalibDone = null
                finishedResult = avgUp to tilt
            }
        }
        progressCb?.invoke(progress)
        finishedResult?.let { (avgUp, tilt) -> doneCb?.invoke(avgUp, tilt) }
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

    private fun emitTelemetry() {
        val nowMs = System.currentTimeMillis()
        val freshGps = hasGpsFix && (nowMs - lastGpsFixMs < 5_000L)

        val calUp = LeanAngleMath.upVectorFrom(calibration)
        val basis = LeanAngleMath.buildBikeBasis(
            calibratedUp = calUp,
            mountOrientation = calibration.mountOrientation,
            displayRotationDeg = getDisplayRotationDeg(),
            yawOffsetDeg = calibration.yawOffsetDeg
        )

        val attitude = LeanAngleMath.computeAttitude(latestUpDev, basis)
        val rawLean = attitude.leanDeg + calibration.rollTrimDeg
        val rawPitch = attitude.pitchDeg + calibration.pitchTrimDeg

        val centripetalLean = LeanAngleMath.computeCentripetalLeanDeg(speedMs, latestGyro, basis) + calibration.rollTrimDeg
        val (fusedLeanRaw, fusionActive) = LeanAngleMath.fuseLeanAngle(
            sensorLeanDeg = rawLean,
            centripetalLeanDeg = centripetalLean,
            speedMs = if (freshGps) speedMs else 0f,
            gpsAccuracyM = gpsAccuracyM,
            hasGpsFix = freshGps,
            minSpeedKmh = settings.centripetalMinSpeedKmh,
            algorithm = settings.fusionAlgorithm
        )

        val signedLean = if (settings.swapLeftRight) -fusedLeanRaw else fusedLeanRaw
        val sensorLeanOut = if (settings.swapLeftRight) -rawLean else rawLean
        val (gLatRaw, gLonRaw) = LeanAngleMath.computeBikeGForces(latestLinAccel, basis)
        val gLatSigned = if (settings.swapLeftRight) -gLatRaw else gLatRaw

        val alpha = settings.filterAlpha.coerceIn(0.05f, 0.8f)
        if (!filterInitialized) {
            filteredLean = signedLean
            filteredPitch = rawPitch
            filteredGLat = gLatSigned
            filteredGLon = gLonRaw
            filterInitialized = true
        } else {
            filteredLean += alpha * (signedLean - filteredLean)
            filteredPitch += alpha * (rawPitch - filteredPitch)
            filteredGLat += (alpha * 0.85f).coerceIn(0.05f, 0.6f) * (gLatSigned - filteredGLat)
            filteredGLon += (alpha * 0.85f).coerceIn(0.05f, 0.6f) * (gLonRaw - filteredGLon)
        }

        val yawRate = LeanAngleMath.computeSignedTurnRateRadSec(latestGyro, basis)
        val absLean = abs(filteredLean)
        val alertLevel = when {
            absLean >= settings.alarmAngleDeg -> 2
            absLean >= settings.warningAngleDeg -> 1
            else -> 0
        }

        onTelemetry(
            LiveTelemetry(
                timestampMs = nowMs,
                leanDeg = filteredLean,
                sensorOnlyLeanDeg = sensorLeanOut,
                centripetalLeanDeg = if (freshGps) centripetalLean else null,
                pitchDeg = filteredPitch,
                calibDevRollDeg = attitude.leanDeg,
                calibDevPitchDeg = attitude.pitchDeg,
                gLat = filteredGLat,
                gLon = filteredGLon,
                gTotal = hypot(filteredGLat, filteredGLon),
                speedMs = if (freshGps) speedMs else 0f,
                gpsAccuracyM = if (freshGps) gpsAccuracyM else -1f,
                hasGpsFix = freshGps,
                latitude = latitude,
                longitude = longitude,
                altitudeM = altitudeM,
                yawRateRadSec = yawRate,
                sensorHz = measuredHz,
                mountTiltNowDeg = LeanAngleMath.computeMountTiltDeg(latestUpDev),
                activeSensorName = activeRotSensorName,
                fusionActive = fusionActive,
                alertLevel = alertLevel
            )
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onLocationChanged(location: Location) {
        hasGpsFix = true
        lastGpsFixMs = System.currentTimeMillis()
        speedMs = if (location.hasSpeed()) location.speed.coerceAtLeast(0f) else 0f
        gpsAccuracyM = if (location.hasAccuracy()) location.accuracy else -1f
        latitude = location.latitude
        longitude = location.longitude
        altitudeM = if (location.hasAltitude()) location.altitude else altitudeM
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) {
        hasGpsFix = false
        speedMs = 0f
    }
}
