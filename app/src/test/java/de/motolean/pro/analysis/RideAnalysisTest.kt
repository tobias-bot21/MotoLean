package de.motolean.pro.analysis

import de.motolean.pro.model.CornerCounter
import de.motolean.pro.model.SpeedUnit
import de.motolean.pro.model.TelemetrySample
import org.junit.Assert.*
import org.junit.Test

class RideAnalysisTest {
    private fun sample(time: Long, lean: Float = 0f, lat: Double = 48.0, lon: Double = 8.0, fix: Boolean = true) =
        TelemetrySample(time, lean, 0f, 20f, 0.4f, 0.1f, lat, lon, 700.0, fix)

    @Test fun cornerDetailsMatchHysteresisAndPeak() {
        val samples = listOf(0f, -16f, -32f, -10f, 0f, 19f, 27f, 0f)
            .mapIndexed { i, lean -> sample(i * 100L, lean) }
        val corners = RideAnalysis.corners(samples, 15f)
        val count = CornerCounter(15f)
        samples.forEach { count.add(it.leanDeg, it.tMs) }
        assertEquals(count.leftCount + count.rightCount, corners.size)
        assertEquals(2, corners[0].peakIndex)
        assertEquals(200L, corners[0].durationMs)
        assertFalse(corners[0].right)
        assertTrue(corners[1].right)
    }

    @Test fun gapSeparatesCornersAndActiveDuration() {
        val samples = listOf(sample(0, 20f), sample(100, 25f), sample(3000, 24f), sample(3100, 18f))
        assertEquals(2, RideAnalysis.corners(samples, 15f).size)
        assertEquals(200L, RideAnalysis.activeDuration(samples))
    }

    @Test fun routeSkipsInvalidGpsAndNeverBridgesGap() {
        val samples = listOf(sample(0), sample(100, lat = 48.00001),
            sample(200, fix = false, lat = 0.0, lon = 0.0),
            sample(300, lat = 48.00002), sample(400, lat = 48.00003))
        val g = requireNotNull(RideAnalysis.route(samples))
        assertEquals(listOf(0, 1, 3, 4), g.points.map { it.sampleIndex })
        assertEquals(listOf(false, true, false, true), g.points.map { it.connect })
        assertTrue(g.heightM < 5.0)
    }

    @Test fun routeAcrossDateLineIsContinuous() {
        val samples = listOf(sample(0, lat = 0.0, lon = 179.9999), sample(500L, lat = 0.0, lon = -179.9999))
        val route = requireNotNull(RideAnalysis.route(samples))
        assertTrue(route.widthM in 10.0..30.0)
        assertTrue(route.points.last().connect)
    }

    @Test fun routeNoGpsReturnsNull() {
        assertNull(RideAnalysis.route(listOf(sample(0, fix = false))))
    }

    @Test fun mapDownsamplingPreservesExtremeLeanAndEndpoints() {
        val samples = (0..1000).map { i ->
            sample(i * 100L, if (i == 513) -57f else 0f, lat = 48.0 + i * 0.000001)
        }
        val route = requireNotNull(RideAnalysis.route(samples, 32))
        assertTrue(route.points.any { it.sampleIndex == 513 && it.leanDeg == -57f })
        assertEquals(0, route.points.first().sampleIndex)
        assertEquals(1000, route.points.last().sampleIndex)
        assertTrue(route.points.size <= 130)
    }

    @Test fun videoClockPreservesRecordingGaps() {
        val samples = listOf(sample(0), sample(500, 20f), sample(4000, -30f), sample(4500))
        assertEquals(20f, VideoTelemetry.sampleAtVideo(samples, 0, 500)!!.leanDeg, 0f)
        assertNull(VideoTelemetry.sampleAtVideo(samples, 1000, 500))
        assertNull(VideoTelemetry.sampleAtVideo(samples, 0, -1000))
        assertEquals(-30f, VideoTelemetry.sampleAtVideo(samples, 3500, 500)!!.leanDeg, 0f)
    }

    @Test fun subtitlesUseVideoClockNotUtcAndSkipGaps() {
        val samples = (0..10).map { sample(it * 100L, 20f) } + (40..50).map { sample(it * 100L, -30f) }
        val out = StringBuilder()
        val count = VideoTelemetry.writeSrt(out, samples, 0, 5000, SpeedUnit.KMH)
        val srt = out.toString()
        assertEquals(2, count)
        assertTrue(srt.contains("00:00:00,000 --> 00:00:01,000"))
        assertTrue(srt.contains("00:00:04,000 --> 00:00:05,000"))
        assertFalse(srt.contains("00:00:02,000 -->"))
        assertTrue(srt.contains("72 km/h"))
    }

    @Test fun subtitleOffsetAdjustsTimelineAndNoOverlapHasNoCues() {
        val samples = (0..20).map { sample(it * 100L, 20f) }
        val out = StringBuilder()
        assertEquals(1, VideoTelemetry.writeSrt(out, samples, 1000, 1000, SpeedUnit.KMH))
        assertTrue(out.toString().contains("00:00:00,000 --> 00:00:01,000"))
        assertEquals(0, VideoTelemetry.writeSrt(StringBuilder(), samples, 10000, 2000, SpeedUnit.KMH))
    }
}
