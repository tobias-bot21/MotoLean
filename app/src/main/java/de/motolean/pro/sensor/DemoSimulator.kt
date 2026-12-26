package de.motolean.pro.sensor

import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.LiveTelemetry
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Generates realistic motorcycle cornering telemetry (S-curves, long sweepers,
 * braking zones, acceleration wheelies, subtle road vibration) so the user can test
 * HUD gauges, charts, recording, alerts and exports without being on the bike.
 */
class DemoSimulator {
    private var t = 0.0
    private var lat = 48.0205
    private var lon = 8.8180
    private var headingRad = 0.35

    fun reset() {
        t = 0.0
        lat = 48.0205
        lon = 8.8180
        headingRad = 0.35
    }

    fun step(dtSec: Double, settings: AppSettings): LiveTelemetry {
        t += dtSec
        val phase = t % 38.0

        // Realistic cornering profile (positive = right, negative = left)
        val rawLean = when {
            phase < 4.5 -> 0f // Straight acceleration out of village
            phase < 10.5 -> { // Medium right sweeper (~36°)
                val p = (phase - 4.5) / 6.0
                (37f * sin(p * PI)).toFloat()
            }
            phase < 12.2 -> 0f // Quick transition
            phase < 16.5 -> { // Fast left hairpin (~49° -> triggers warn/alarm!)
                val p = (phase - 12.2) / 4.3
                (-49.5f * sin(p * PI)).toFloat()
            }
            phase < 19.0 -> { // Flip straight into right chicane (~44°)
                val p = (phase - 16.5) / 2.5
                (44f * sin(p * PI)).toFloat()
            }
            phase < 24.5 -> { // Flowy left (~32°)
                val p = (phase - 19.0) / 5.5
                (-32f * sin(p * PI)).toFloat()
            }
            phase < 27.5 -> 0f // Hard braking zone into tight corner
            phase < 33.0 -> { // Deep right knee-down sweeper (~46°)
                val p = (phase - 27.5) / 5.5
                (46.5f * sin(p * PI)).toFloat()
            }
            else -> 0f // Cool-down straight
        }

        // Micro engine/asphalt chatter
        val ripple = (sin(t * 9.3) * 0.6 + sin(t * 17.1) * 0.35).toFloat()
        val leanDeg = (rawLean + if (abs(rawLean) > 3f) ripple else ripple * 0.3f)
            .let { if (settings.swapLeftRight) -it else it }

        val speedKmh = when {
            phase < 4.5 -> 58f + (phase / 4.5 * 52f).toFloat()
            phase < 10.5 -> 96f + (sin(t * 0.8) * 6f).toFloat()
            phase < 12.2 -> 108f - ((phase - 10.5) / 1.7 * 36f).toFloat()
            phase < 16.5 -> 72f + (sin(t * 1.1) * 5f).toFloat()
            phase < 19.0 -> 84f
            phase < 24.5 -> 104f + (sin(t * 0.7) * 8f).toFloat()
            phase < 27.5 -> 118f - ((phase - 24.5) / 3.0 * 48f).toFloat()
            phase < 33.0 -> 88f + ((phase - 27.5) / 5.5 * 22f).toFloat()
            else -> 110f - ((phase - 33.0) / 5.0 * 45f).toFloat()
        }
        val speedMs = (speedKmh / 3.6f).coerceAtLeast(0f)

        // Physically consistent lateral G = tan(lean)
        val leanRad = Math.toRadians(leanDeg.toDouble())
        val gLat = kotlin.math.tan(leanRad).toFloat().coerceIn(-1.45f, 1.45f)

        // Longitudinal G correlates with braking/acceleration segments
        val gLon = when {
            phase < 3.8 -> 0.52f + (sin(t * 3.0) * 0.06).toFloat()
            phase in 10.5..12.1 -> -0.78f + (sin(t * 4.0) * 0.08).toFloat()
            phase in 24.6..27.4 -> -0.92f + (sin(t * 5.0) * 0.07).toFloat()
            phase in 30.0..33.0 -> 0.44f
            phase in 33.5..37.5 -> -0.35f
            else -> (sin(t * 1.8) * 0.08).toFloat()
        }

        val pitchDeg = (gLon * 11.5f + sin(t * 5.2) * 0.4).toFloat().coerceIn(-14f, 16f)
        val gTotal = hypot(gLat, gLon)

        // Move GPS position realistically along a curvy mountain road
        val yawRate = if (speedMs > 2f) (gLat * 9.81f / speedMs) else 0f
        headingRad += yawRate * dtSec
        val distStep = speedMs * dtSec
        lat += (distStep * cos(headingRad)) / 111_320.0
        lon += (distStep * sin(headingRad)) / (111_320.0 * cos(Math.toRadians(lat)))

        val absLean = abs(leanDeg)
        val alert = when {
            absLean >= settings.alarmAngleDeg -> 2
            absLean >= settings.warningAngleDeg -> 1
            else -> 0
        }

        return LiveTelemetry(
            timestampMs = System.currentTimeMillis(),
            leanDeg = leanDeg,
            sensorOnlyLeanDeg = leanDeg * 0.96f,
            centripetalLeanDeg = leanDeg * 1.01f,
            pitchDeg = pitchDeg,
            calibDevRollDeg = leanDeg,
            calibDevPitchDeg = pitchDeg,
            gLat = gLat,
            gLon = gLon,
            gTotal = gTotal,
            speedMs = speedMs,
            gpsAccuracyM = 3.8f,
            hasGpsFix = true,
            latitude = lat,
            longitude = lon,
            altitudeM = 742.0 + sin(t * 0.15) * 35.0,
            yawRateRadSec = yawRate,
            sensorHz = 50f,
            mountTiltNowDeg = 47f,
            activeSensorName = "DEMO-SIMULATION",
            fusionActive = true,
            alertLevel = alert,
            hasValidAttitude = true
        )
    }
}
