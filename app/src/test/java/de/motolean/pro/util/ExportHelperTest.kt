package de.motolean.pro.util

import de.motolean.pro.model.RideRecord
import de.motolean.pro.model.RideSummary
import de.motolean.pro.model.TelemetrySample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ExportHelperTest {

    private fun sampleRecord(samples: List<TelemetrySample>): RideRecord {
        val summary = RideSummary(
            id = "test-1",
            name = "Schwarzwald Test",
            startedAtMs = 1_760_000_000_000L,
            durationMs = 2_000L,
            distanceMeters = 50.0,
            maxLeftDeg = 32.5f,
            maxRightDeg = 41.2f,
            avgCornerLeanDeg = 28.0f,
            leftCorners = 1,
            rightCorners = 1,
            maxSpeedMs = 25.0f,
            avgSpeedMs = 20.0f,
            maxAccelG = 0.45f,
            maxBrakeG = 0.65f,
            maxLatG = 0.88f,
            maxWheelieDeg = 6.5f
        )
        return RideRecord(summary = summary, samples = samples)
    }

    @Test
    fun telemetryOverlayCsv_usesExactHeadersAndUsDecimalFormat() {
        val prevLocale = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            val rec = sampleRecord(
                listOf(
                    TelemetrySample(
                        tMs = 1_000L,
                        leanDeg = 35.25f,
                        pitchDeg = 4.5f,
                        speedMs = 20.0f,
                        gLat = 0.70f,
                        gLon = -0.30f,
                        lat = 47.982123,
                        lon = 8.765432,
                        alt = 712.4,
                        gpsOk = true
                    ),
                    // Out-of-order timestamp to verify ascending sorting
                    TelemetrySample(
                        tMs = 0L,
                        leanDeg = -22.5f,
                        pitchDeg = -1.25f,
                        speedMs = 15.0f,
                        gLat = -0.40f,
                        gLon = 0.20f,
                        lat = 47.982000,
                        lon = 8.765000,
                        alt = 710.0,
                        gpsOk = true
                    )
                )
            )

            val lines = ExportHelper.buildTelemetryOverlayCsv(rec).trimEnd('\n').lines()
            assertEquals(3, lines.size)
            assertEquals(
                "utc (ms),lat (deg),lon (deg),alt (m),speed (m/s),bank (deg),pitch angle (deg),accel x (m/s²),accel y (m/s²),g_lat (G),g_lon (G)",
                lines[0]
            )

            val first = lines[1].split(",")
            assertEquals(11, first.size)
            assertEquals("1760000000000", first[0])
            assertEquals("47.982000", first[1])
            assertEquals("8.765000", first[2])
            assertEquals("710.0", first[3])
            assertEquals("15.000", first[4]) // speed must remain in m/s, NOT km/h
            assertEquals("-22.50", first[5]) // bank (deg)
            assertEquals("-1.25", first[6])  // pitch angle (deg)
            assertEquals("-3.923", first[7]) // -0.40 * 9.80665
            assertEquals("1.961", first[8])  // 0.20 * 9.80665
            assertEquals("-0.400", first[9])
            assertEquals("0.200", first[10])

            val second = lines[2].split(",")
            assertEquals("1760000001000", second[0])
            assertEquals("20.000", second[4])
            assertEquals("35.25", second[5])
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun telemetryOverlayCsv_leavesGpsColumnsBlankWithoutFix_andDeduplicatesTimestamps() {
        val rec = sampleRecord(
            listOf(
                TelemetrySample(
                    tMs = 500L,
                    leanDeg = Float.NaN,
                    pitchDeg = -0.0f,
                    speedMs = 12.0f,
                    gLat = 0.0f,
                    gLon = 0.0f,
                    lat = 0.0,
                    lon = 0.0,
                    alt = 0.0,
                    gpsOk = false
                ),
                // Duplicate timestamp must be skipped
                TelemetrySample(
                    tMs = 500L,
                    leanDeg = 10.0f,
                    pitchDeg = 0.0f,
                    speedMs = 12.0f,
                    gLat = 0.1f,
                    gLon = 0.0f,
                    lat = 48.0,
                    lon = 8.0,
                    alt = 700.0,
                    gpsOk = true
                )
            )
        )

        val lines = ExportHelper.buildTelemetryOverlayCsv(rec).trimEnd('\n').lines()
        assertEquals(2, lines.size)
        val cols = lines[1].split(",")
        assertEquals(11, cols.size)
        assertEquals("", cols[1]) // lat empty when gpsOk == false
        assertEquals("", cols[2]) // lon empty
        assertEquals("", cols[3]) // alt empty
        assertEquals("", cols[4]) // speed empty
        assertEquals("0.00", cols[5]) // NaN cleaned to 0.00
        assertEquals("0.00", cols[6]) // -0.0f cleaned to 0.00
        assertFalse(lines[1].contains("NaN"))
        assertTrue(lines[1].startsWith("1760000000500,,,,"))
    }

    @Test
    fun standardCsv_retainsKmhFormat() {
        val rec = sampleRecord(
            listOf(
                TelemetrySample(
                    tMs = 0L,
                    leanDeg = 30.0f,
                    pitchDeg = 2.0f,
                    speedMs = 10.0f,
                    gLat = 0.5f,
                    gLon = 0.1f,
                    lat = 48.0,
                    lon = 8.8,
                    alt = 700.0,
                    gpsOk = true
                )
            )
        )
        val lines = ExportHelper.buildCsv(rec).trimEnd('\n').lines()
        assertEquals("t_ms,lean_deg,pitch_deg,speed_kmh,g_lat,g_lon,latitude,longitude,altitude_m,gps_fix", lines[0])
        assertTrue(lines[1].startsWith("0,30.00,2.00,36.00,"))
    }

    @Test
    fun missingGpsAndAltitudeAreNeverExportedAsValidCoordinates() {
        val a = TelemetrySample(0, 0f, 0f, 0f, 0f, 0f, 48.0, 8.0, 0.0, true, false, false)
        val noFix = a.copy(tMs = 100, gpsOk = false)
        val b = a.copy(tMs = 5_000)
        val rec = sampleRecord(listOf(a, noFix, b))
        val csv = ExportHelper.buildCsv(rec).lines()
        assertTrue(csv[2].endsWith(",,,,0"))
        val gpx = ExportHelper.buildGpx(rec)
        assertEquals(2, Regex("<trkseg>").findAll(gpx).count())
        assertEquals(2, Regex("<trkpt ").findAll(gpx).count())
        assertFalse(gpx.contains("<ele>"))
        assertTrue(gpx.contains(".000Z"))
    }
}
