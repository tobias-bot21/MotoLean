package de.motolean.pro.model

import org.junit.Assert.assertEquals
import org.junit.Test

class RideTrackingTest {
    @Test
    fun pauseExcludesActiveTimeButPreservesVideoTime() {
        val clock = RideClock(1000L)
        clock.pause(2000L)
        assertEquals(1000L, clock.activeTime(7000L))
        clock.resume(7000L)
        assertEquals(2000L, clock.activeTime(8000L))
        assertEquals(7000L, clock.sampleTime(8000L))
    }

    @Test
    fun distanceDoesNotBridgeMissingFixOrPause() {
        val a = TelemetrySample(100, 0f, 0f, 20f, 0f, 0f, 48.0, 8.0, 700.0, true)
        val b = a.copy(tMs = 200)
        assertEquals(2.0, RideClock.distanceStep(a, b), 0.0001)
        assertEquals(0.0, RideClock.distanceStep(a, b.copy(speedOk = false)), 0.0001)
        assertEquals(0.0, RideClock.distanceStep(a, b.copy(tMs = 10000)), 0.0001)
        assertEquals(0.0, RideClock.distanceStep(null, b), 0.0001)
    }

    @Test
    fun repeatedSameSideCornersAndSignChangesAreCounted() {
        val counter = CornerCounter(15f)
        listOf(-20f, -12f, 0f, -20f, 18f, 12f, 0f, 21f)
            .forEachIndexed { index, lean -> counter.add(lean, index * 100L) }
        assertEquals(2, counter.leftCount)
        assertEquals(2, counter.rightCount)
    }

    @Test
    fun thresholdChatterDoesNotCreateAdditionalCorners() {
        val counter = CornerCounter(15f)
        listOf(16f, 14f, 16f, 10f, 16f).forEachIndexed { index, lean ->
            counter.add(lean, index * 100L)
        }
        assertEquals(1, counter.rightCount)
    }
}
