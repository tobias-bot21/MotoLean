package de.motolean.pro.math

import de.motolean.pro.model.CalibrationData
import de.motolean.pro.model.FusionAlgorithm
import de.motolean.pro.model.MountOrientation
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Gimbal-lock-free 3D frame math specifically designed for a motorcycle smartphone mount
 * centered on the fork stem / triple clamp (Quad Lock Mitte).
 *
 * Conventions (right-handed bike frame):
 *  - Right   (r): out the right handlebar grip
 *  - Forward (f): straight ahead through the windscreen
 *  - Up      (u): vertically up through the rider's head when bike is upright
 *  Verification: r × f = u, u × r = f.
 *
 * Sign conventions:
 *  - Lean angle:  + = RIGHT turn / lean right,  - = LEFT turn / lean left
 *  - Pitch angle: + = nose UP (wheelie/uphill), - = nose DOWN (braking/stoppie)
 *  - G-Force:     +gLat = right lateral force,  +gLon = acceleration, -gLon = braking
 */
object LeanAngleMath {

    const val GRAVITY = 9.80665f
    private const val RAD_TO_DEG = (180.0 / Math.PI).toFloat()
    private const val DEG_TO_RAD = (Math.PI / 180.0).toFloat()

    data class BikeBasis(
        val right: Vec3,
        val forward: Vec3,
        val up: Vec3
    )

    data class AttitudeResult(
        val leanDeg: Float,
        val pitchDeg: Float
    )

    /**
     * Extracts world UP vector expressed in Android device coordinates from a
     * row-major 3x3 rotation matrix returned by SensorManager.getRotationMatrixFromVector().
     * Since R maps Device -> World, R^T maps World -> Device, so R^T * (0,0,1) is row 2.
     */
    fun worldUpInDeviceFrame(rotMatrix3x3: FloatArray): Vec3 {
        require(rotMatrix3x3.size >= 9) { "Rotation matrix needs at least 9 elements." }
        return Vec3(rotMatrix3x3[6], rotMatrix3x3[7], rotMatrix3x3[8]).normalized()
    }

    /**
     * Builds the orthonormal motorcycle coordinate basis (right, forward, up)
     * in the smartphone's device coordinate frame, invariant to mounting pitch tilt
     * toward the rider and supporting Portrait / Landscape / Yaw offset.
     */
    fun buildBikeBasis(
        calibratedUp: Vec3,
        mountOrientation: MountOrientation,
        displayRotationDeg: Int = 0,
        yawOffsetDeg: Float = 0f
    ): BikeBasis {
        val up = calibratedUp.normalized()

        val resolvedOrientation = if (mountOrientation == MountOrientation.AUTO) {
            when (displayRotationDeg) {
                90 -> MountOrientation.LANDSCAPE_LEFT
                270 -> MountOrientation.LANDSCAPE_RIGHT
                else -> MountOrientation.PORTRAIT
            }
        } else {
            mountOrientation
        }

        // Approximate phone axis pointing toward the motorcycle's right side
        val rawRightHint = when (resolvedOrientation) {
            MountOrientation.PORTRAIT, MountOrientation.AUTO -> Vec3(1f, 0f, 0f)
            // ROTATION_90: top of phone points left, bottom points right -> right = -Y
            MountOrientation.LANDSCAPE_LEFT -> Vec3(0f, -1f, 0f)
            // ROTATION_270: top of phone points right -> right = +Y
            MountOrientation.LANDSCAPE_RIGHT -> Vec3(0f, 1f, 0f)
        }

        // Project right hint perpendicular to up (Gram-Schmidt)
        var right = rawRightHint - up * rawRightHint.dot(up)
        if (right.length() < 0.15f) {
            // Extreme degenerate fallback if phone is literally sideways-vertical
            val fallbackHint = Vec3(0f, 0f, -1f)
            right = fallbackHint - up * fallbackHint.dot(up)
        }
        right = right.normalized()

        // Forward = up × right (check flat: (0,0,1) × (1,0,0) = (0,1,0); upright: (0,1,0) × (1,0,0) = (0,0,-1))
        var forward = up.cross(right).normalized()

        // Apply optional Quad-Lock head yaw twist correction around calibrated up axis
        if (abs(yawOffsetDeg) > 0.01f) {
            val rad = yawOffsetDeg * DEG_TO_RAD
            val c = cos(rad)
            val s = sin(rad)
            // Rotate right vector around up by rad (Rodrigues simplified since right ⟂ up)
            val rotRight = (right * c + forward * s).normalized()
            val rotForward = up.cross(rotRight).normalized()
            right = rotRight
            forward = rotForward
        }

        return BikeBasis(right = right, forward = forward, up = up)
    }

    /**
     * Computes motorcycle lean (roll) and pitch relative to the calibrated upright basis.
     * Uses hypot(u, f) for roll denominator so wheelies/hills do not artificially inflate lean angle.
     */
    fun computeAttitude(currentUpDev: Vec3, basis: BikeBasis): AttitudeResult {
        val uDev = currentUpDev.normalized()
        val ur = uDev.dot(basis.right)
        val uf = uDev.dot(basis.forward)
        val uu = uDev.dot(basis.up)

        // When leaning RIGHT by +phi, world UP moves LEFT in bike frame -> ur = -sin(phi)
        val rollDenom = hypot(uu.toDouble(), uf.toDouble()).toFloat()
        val signedRollDenom = if (uu >= 0f) rollDenom else -rollDenom
        val leanDeg = atan2(-ur, signedRollDenom) * RAD_TO_DEG

        // When pitching NOSE UP (wheelie) by +theta, world UP tilts FORWARD in bike frame -> uf = +sin(theta)
        val pitchDenom = hypot(uu.toDouble(), ur.toDouble()).toFloat()
        val signedPitchDenom = if (uu >= 0f) pitchDenom else -pitchDenom
        val pitchDeg = atan2(uf, signedPitchDenom) * RAD_TO_DEG

        return AttitudeResult(
            leanDeg = leanDeg.coerceIn(-89f, 89f),
            pitchDeg = pitchDeg.coerceIn(-89f, 89f)
        )
    }

    /**
     * Computes motorcycle lean angle purely from forward speed v (m/s) and gyroscope angular
     * velocity vector (rad/s) in device coordinates. Immune to accelerometer centrifugal bias
     * in long sweeping corners.
     */
    fun computeCentripetalLeanDeg(
        speedMs: Float,
        gyroDevRadSec: Vec3,
        basis: BikeBasis
    ): Float {
        if (speedMs < 1.0f) return 0f
        val omegaUp = gyroDevRadSec.dot(basis.up)
        val omegaRight = gyroDevRadSec.dot(basis.right)
        // Total turn rate magnitude around horizontal turn axis (projected into bike u-r plane)
        val omegaMag = sqrt(omegaUp * omegaUp + omegaRight * omegaRight)
        // Turning RIGHT creates negative angular velocity around +up (right-hand rule)
        val signedOmegaRight = if (omegaUp <= 0f) omegaMag else -omegaMag
        // Deadband tiny gyro jitter below 0.015 rad/s (~0.8 deg/s)
        val cleanOmega = if (abs(signedOmegaRight) < 0.012f) 0f else signedOmegaRight
        val leanRad = atan2(speedMs * cleanOmega, GRAVITY)
        return (leanRad * RAD_TO_DEG).coerceIn(-70f, 70f)
    }

    /**
     * Returns signed turn rate (rad/s) around world vertical axis (+ = turning RIGHT).
     */
    fun computeSignedTurnRateRadSec(gyroDevRadSec: Vec3, basis: BikeBasis): Float {
        val omegaUp = gyroDevRadSec.dot(basis.up)
        val omegaRight = gyroDevRadSec.dot(basis.right)
        val omegaMag = sqrt(omegaUp * omegaUp + omegaRight * omegaRight)
        return if (omegaUp <= 0f) omegaMag else -omegaMag
    }

    /**
     * Blends sensor-vector lean with GPS-compensated centripetal lean depending on algorithm
     * mode, speed threshold, and GPS accuracy.
     */
    fun fuseLeanAngle(
        sensorLeanDeg: Float,
        centripetalLeanDeg: Float,
        speedMs: Float,
        gpsAccuracyM: Float,
        hasGpsFix: Boolean,
        minSpeedKmh: Float,
        algorithm: FusionAlgorithm
    ): Pair<Float, Boolean> {
        val speedKmh = speedMs * 3.6f
        val gpsUsable = hasGpsFix && gpsAccuracyM in 0.1f..22f && speedKmh >= minSpeedKmh
        if (!gpsUsable || algorithm == FusionAlgorithm.SENSOR_ONLY) {
            return sensorLeanDeg to false
        }
        // Smooth ramp-in over 10 km/h above threshold to prevent sudden jumps
        val speedFactor = ((speedKmh - minSpeedKmh) / 12f).coerceIn(0f, 1f)
        val accPenalty = if (gpsAccuracyM <= 8f) 1f else (1f - (gpsAccuracyM - 8f) / 20f).coerceIn(0.35f, 1f)
        val maxWeight = when (algorithm) {
            FusionAlgorithm.COMPLEMENTARY_GPS -> 0.58f
            FusionAlgorithm.CENTRIPETAL_GPS -> 0.94f
            FusionAlgorithm.SENSOR_ONLY -> 0f
        }
        val weight = (maxWeight * speedFactor * accPenalty).coerceIn(0f, 0.95f)
        val fused = sensorLeanDeg * (1f - weight) + centripetalLeanDeg * weight
        return fused to (weight > 0.05f)
    }

    /**
     * Computes tilt of the smartphone back toward the rider (0° = perfectly upright portrait,
     * 90° = lying flat on tank).
     */
    fun computeMountTiltDeg(upDev: Vec3): Float {
        val u = upDev.normalized()
        // Angle between screen normal (+Z) and world UP indicates how flat the phone sits
        val fromVertical = atan2(abs(u.z), hypot(u.x.toDouble(), u.y.toDouble()).toFloat()) * RAD_TO_DEG
        return fromVertical.coerceIn(0f, 90f)
    }

    /**
     * Converts linear acceleration vector (m/s², gravity removed) in device frame
     * to lateral (right +) and longitudinal (forward +) G-force components.
     */
    fun computeBikeGForces(linearAccelDev: Vec3, basis: BikeBasis): Pair<Float, Float> {
        val gLat = linearAccelDev.dot(basis.right) / GRAVITY
        val gLon = linearAccelDev.dot(basis.forward) / GRAVITY
        return gLat.coerceIn(-2.5f, 2.5f) to gLon.coerceIn(-2.5f, 2.5f)
    }

    /**
     * Averages a list of device-frame UP vectors and returns a normalized unit vector.
     */
    fun averageUnitVectors(samples: List<Vec3>): Vec3 {
        if (samples.isEmpty()) return Vec3(0f, 0.7071068f, 0.7071068f)
        var sx = 0f
        var sy = 0f
        var sz = 0f
        for (v in samples) {
            val n = v.normalized()
            sx += n.x
            sy += n.y
            sz += n.z
        }
        return Vec3(sx, sy, sz).normalized()
    }

    /**
     * Creates a default calibration vector from current CalibrationData.
     */
    fun upVectorFrom(cal: CalibrationData): Vec3 =
        Vec3(cal.upX, cal.upY, cal.upZ).normalized()
}
