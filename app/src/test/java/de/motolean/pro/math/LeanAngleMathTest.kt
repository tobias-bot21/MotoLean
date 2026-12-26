package de.motolean.pro.math

import de.motolean.pro.model.FusionAlgorithm
import de.motolean.pro.model.MountOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class LeanAngleMathTest {

    private fun rotateAroundAxis(v: Vec3, axisUnit: Vec3, deg: Float): Vec3 {
        val rad = Math.toRadians(deg.toDouble()).toFloat()
        val c = cos(rad)
        val s = sin(rad)
        return v * c + axisUnit.cross(v) * s + axisUnit * (axisUnit.dot(v) * (1f - c))
    }

    @Test
    fun tiltedQuadLockPortrait_uprightZero() {
        // Phone mounted portrait on fork stem, tilted 50° back toward rider
        val tiltRad = Math.toRadians(50.0)
        val calUp = Vec3(0f, cos(tiltRad).toFloat(), sin(tiltRad).toFloat()).normalized()
        val basis = LeanAngleMath.buildBikeBasis(calUp, MountOrientation.PORTRAIT)

        val result = LeanAngleMath.computeAttitude(calUp, basis)
        assertEquals(0f, result.leanDeg, 0.05f)
        assertEquals(0f, result.pitchDeg, 0.05f)
        assertEquals(50f, LeanAngleMath.computeMountTiltDeg(calUp), 0.2f)
    }

    @Test
    fun tiltedQuadLockPortrait_leanRight35Degrees() {
        val tiltRad = Math.toRadians(45.0)
        val calUp = Vec3(0f, cos(tiltRad).toFloat(), sin(tiltRad).toFloat()).normalized()
        val basis = LeanAngleMath.buildBikeBasis(calUp, MountOrientation.PORTRAIT)

        // When bike leans RIGHT by +35°, world UP tilts LEFT (-35° around forward axis) in bike frame
        val worldUpWhileLeaningRight = rotateAroundAxis(basis.up, basis.forward, -35f)
        val result = LeanAngleMath.computeAttitude(worldUpWhileLeaningRight, basis)

        assertEquals(35f, result.leanDeg, 0.1f)
        assertEquals(0f, result.pitchDeg, 0.1f)
    }

    @Test
    fun tiltedQuadLockPortrait_leanLeft42Degrees() {
        val tiltRad = Math.toRadians(35.0)
        val calUp = Vec3(0f, cos(tiltRad).toFloat(), sin(tiltRad).toFloat()).normalized()
        val basis = LeanAngleMath.buildBikeBasis(calUp, MountOrientation.PORTRAIT)

        // When bike leans LEFT by -42°, world UP rotates +42° around forward axis in bike frame
        val worldUpWhileLeaningLeft = rotateAroundAxis(basis.up, basis.forward, 42f)
        val result = LeanAngleMath.computeAttitude(worldUpWhileLeaningLeft, basis)

        assertEquals(-42f, result.leanDeg, 0.1f)
    }

    @Test
    fun leanAngle_isInvariantToWheeliePitch() {
        val calUp = Vec3(0f, 0.7071068f, 0.7071068f).normalized()
        val basis = LeanAngleMath.buildBikeBasis(calUp, MountOrientation.PORTRAIT)

        // Heading-relative pitch then roll about the longitudinal body axis.
        val pitched = rotateAroundAxis(basis.up, basis.right, -15f)
        val leanedAndPitched = rotateAroundAxis(pitched, basis.forward, -30f)
        val result = LeanAngleMath.computeAttitude(leanedAndPitched, basis)

        assertEquals(30f, result.leanDeg, 0.5f)
        assertEquals(15f, result.pitchDeg, 0.1f)

        // Stoppie / hard braking (-10° nose down => world UP rotates +10° around right axis)
        val stoppieUp = rotateAroundAxis(basis.up, basis.right, 10f)
        val stoppieRes = LeanAngleMath.computeAttitude(stoppieUp, basis)
        assertEquals(-10f, stoppieRes.pitchDeg, 0.1f)
    }

    @Test
    fun landscapeLeftMount_readsLeanProperly() {
        // Landscape left: top points left, screen angled 45° back toward rider
        val calUp = Vec3(0.7071068f, 0f, 0.7071068f).normalized()
        val basis = LeanAngleMath.buildBikeBasis(calUp, MountOrientation.LANDSCAPE_LEFT)

        val leanedRight25 = rotateAroundAxis(basis.up, basis.forward, -25f)
        val result = LeanAngleMath.computeAttitude(leanedRight25, basis)
        assertEquals(25f, result.leanDeg, 0.2f)
    }

    @Test
    fun centripetalGpsFormula_matchesPhysics() {
        // Bike at 20 m/s (72 km/h) turning RIGHT with yaw rate 0.5 rad/s (r = 40 m)
        // tan(phi) = v * omega / g = 10 / 9.80665 => ~45.56°
        val calUp = Vec3(0f, 1f, 0f)
        val basis = LeanAngleMath.buildBikeBasis(calUp, MountOrientation.PORTRAIT)
        // Right turn -> angular velocity vector points DOWN (-up)
        val gyro = basis.up * -0.5f
        val leanDeg = LeanAngleMath.computeCentripetalLeanDeg(20f, gyro, basis)

        assertEquals(45.56f, leanDeg, 0.3f)
    }

    @Test
    fun fusionBlendsSmoothlyOnlyAboveSpeedThreshold() {
        val (slowLean, slowActive) = LeanAngleMath.fuseLeanAngle(
            sensorLeanDeg = 12f,
            centripetalLeanDeg = 35f,
            speedMs = 2f,
            gpsAccuracyM = 4f,
            hasGpsFix = true,
            minSpeedKmh = 15f,
            algorithm = FusionAlgorithm.COMPLEMENTARY_GPS
        )
        assertEquals(12f, slowLean, 0.01f)
        assertTrue(!slowActive)

        val (fastLean, fastActive) = LeanAngleMath.fuseLeanAngle(
            sensorLeanDeg = 20f,
            centripetalLeanDeg = 40f,
            speedMs = 25f,
            gpsAccuracyM = 4f,
            hasGpsFix = true,
            minSpeedKmh = 15f,
            algorithm = FusionAlgorithm.COMPLEMENTARY_GPS
        )
        assertTrue(fastActive)
        assertTrue(fastLean > 25f && fastLean < 40f)
    }

    @Test
    fun purePitchAndRollDoNotBecomeGpsTurns() {
        val basis = LeanAngleMath.buildBikeBasis(Vec3(0f, 1f, 0f), MountOrientation.PORTRAIT)
        assertEquals(0f, LeanAngleMath.computeCentripetalLeanDeg(25f, basis.right * 0.8f, basis), 0.001f)
        val tilted = rotateAroundAxis(basis.up, basis.right, -30f)
        assertEquals(0f, LeanAngleMath.computeSignedTurnRateRadSec(basis.forward * 0.6f, basis, tilted), 0.001f)
    }

    @Test
    fun yawRateWithLeanAndPitchUsesCurrentVertical() {
        val basis = LeanAngleMath.buildBikeBasis(Vec3(0f, 1f, 0f), MountOrientation.PORTRAIT)
        val pitched = rotateAroundAxis(basis.up, basis.right, -20f)
        val currentUp = rotateAroundAxis(pitched, basis.forward, -45f)
        assertEquals(0.5f, LeanAngleMath.computeSignedTurnRateRadSec(currentUp * -0.5f, basis, currentUp), 0.001f)
        assertEquals(-0.5f, LeanAngleMath.computeSignedTurnRateRadSec(currentUp * 0.5f, basis, currentUp), 0.001f)
    }

    @Test
    fun horizontalGIsNotReducedBy45DegreeLean() {
        val basis = LeanAngleMath.buildBikeBasis(Vec3(0f, 1f, 0f), MountOrientation.PORTRAIT)
        val currentUp = rotateAroundAxis(basis.up, basis.forward, -45f)
        val right = basis.forward.cross(currentUp).normalized()
        val accel = right * LeanAngleMath.GRAVITY + basis.forward * (-0.4f * LeanAngleMath.GRAVITY)
        val (gLat, gLon) = LeanAngleMath.computeBikeGForces(accel, basis, currentUp)
        assertEquals(1f, gLat, 0.001f)
        assertEquals(-0.4f, gLon, 0.001f)
    }

    @Test
    fun dampingIsConsistentAcrossSampleRates() {
        val alpha50 = LeanAngleMath.timeAdjustedAlpha(0.22f, 0.02f)
        val alpha100 = LeanAngleMath.timeAdjustedAlpha(0.22f, 0.01f)
        assertEquals(alpha50, 1f - (1f - alpha100) * (1f - alpha100), 0.0001f)
    }

    @Test
    fun fusionRejectsMissingGpsAndTransientMotion() {
        val (missing, activeMissing) = LeanAngleMath.fuseLeanAngle(20f, 40f, 25f, 4f, false, 15f, FusionAlgorithm.CENTRIPETAL_GPS)
        assertEquals(20f, missing, 0.01f)
        assertTrue(!activeMissing)
        val (transient, activeTransient) = LeanAngleMath.fuseLeanAngle(20f, 40f, 25f, 4f, true, 15f, FusionAlgorithm.CENTRIPETAL_GPS, 0f)
        assertEquals(20f, transient, 0.01f)
        assertTrue(!activeTransient)
    }

    @Test
    fun autoRotationSupportsUpsideDownPortrait() {
        val basis = LeanAngleMath.buildBikeBasis(Vec3(0f, -1f, 0f), MountOrientation.AUTO, 180)
        assertEquals(-1f, basis.right.x, 0.001f)
        assertEquals(0f, LeanAngleMath.computeAttitude(basis.up, basis).leanDeg, 0.001f)
    }
}
