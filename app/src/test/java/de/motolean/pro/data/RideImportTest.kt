package de.motolean.pro.data

import org.junit.Assert.*
import org.junit.Test
import java.io.StringReader

class RideImportTest {
    private val header = "t_ms,lean_deg,pitch_deg,speed_kmh,g_lat,g_lon,latitude,longitude,altitude_m,gps_fix\n"
    @Test fun importsMotoLeanCsvWithoutInventingUtcOrGps() {
        val csv = header + "0,12,1,72,0.2,0.1,48,8,700,1\n" +
            "100,-22,0,,0.4,-0.1,,,,0\n"
        val data = RideImport.readCsv(StringReader(csv).buffered(), "ride.csv")
        assertNull(data.startedAtMs)
        assertEquals(2, data.samples.size)
        assertEquals(20f, data.samples.first().speedMs, 0.001f)
        assertEquals(-22f, data.samples.last().leanDeg, 0f)
        assertFalse(data.samples.last().gpsOk)
        assertFalse(data.samples.last().speedOk)
    }

    @Test fun overlayCsvPreservesUtcAndUnits() {
        val csv = "utc (ms),lat (deg),lon (deg),alt (m),speed (m/s),bank (deg),pitch angle (deg),accel x (m/s²),accel y (m/s²),g_lat (G),g_lon (G)\n" +
            "1760000000000,48,8,700,20,-30,3,1,2,-0.5,0.2\n" +
            "1760000000100,48,8,700,21,30,3,1,2,0.5,0.2\n"
        val data = RideImport.readCsv(StringReader(csv).buffered(), "Demo.csv")
        assertEquals(1760000000000L, requireNotNull(data.startedAtMs))
        assertEquals(100L, data.samples.last().tMs)
        assertEquals(21f, data.samples.last().speedMs, 0f)
        assertTrue(data.isSample)
    }

    @Test fun duplicateTimestampKeepsFirstAndSortsRelativeRows() {
        val csv = header + "200,20,0,36,0,0,,,,0\n" + "0,10,0,36,0,0,,,,0\n" + "200,80,0,36,0,0,,,,0\n"
        val samples = RideImport.readCsv(StringReader(csv).buffered(), "x.csv").samples
        assertEquals(listOf(0L,200L), samples.map { it.tMs })
        assertEquals(20f, samples.last().leanDeg, 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidCsvWithoutLeanIsRejected() {
        RideImport.readCsv(StringReader("t_ms,speed_kmh\n0,30\n100,40").buffered(), "invalid.csv")
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonFiniteLeanIsRejected() {
        RideImport.readCsv(StringReader(header + "0,NaN,0,36,0,0,,,,0\n100,10,0,36,0,0,,,,0\n").buffered(), "x.csv")
    }
}
