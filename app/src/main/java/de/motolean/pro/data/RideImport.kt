package de.motolean.pro.data

import android.util.JsonReader
import android.util.JsonToken
import de.motolean.pro.analysis.RideAnalysis
import de.motolean.pro.model.TelemetrySample
import java.io.BufferedReader
import java.io.Reader

data class ImportedRide(
    val name: String,
    val startedAtMs: Long?,
    val durationMs: Long?,
    val distanceM: Double?,
    val thresholdDeg: Float?,
    val isSample: Boolean,
    val samples: List<TelemetrySample>
)

object RideImport {
    private const val MAX_SAMPLES = 1_000_000
    private const val MAX_TIME_MS = 31_536_000_000L // one year of elapsed time

    fun read(reader: BufferedReader, fileName: String): ImportedRide {
        reader.mark(8192)
        var first = reader.read()
        while (first >= 0 && (first.toChar().isWhitespace() || first == 0xfeff)) first = reader.read()
        reader.reset()
        return if (first == '{'.code) readJson(reader, fileName) else readCsv(reader, fileName)
    }

    /** MotoLean's regular CSV or the UTC Telemetry Overlay CSV; no fabricated GPS or lean data. */
    fun readCsv(reader: BufferedReader, fileName: String): ImportedRide {
        val headers = reader.readLine()?.removePrefix("\uFEFF")?.split(',')?.map { it.trim() }
            ?: throw IllegalArgumentException("Datei ist leer.")
        require(headers.size <= 64 && headers.distinct().size == headers.size) { "CSV-Kopf ungültig." }
        val overlay = "utc (ms)" in headers
        val timeKey = if (overlay) "utc (ms)" else "t_ms"
        val leanKey = if (overlay) "bank (deg)" else "lean_deg"
        require(timeKey in headers && leanKey in headers) { "Nur MotoLean-CSV oder Telemetry-Overlay-CSV unterstützt." }
        val index = headers.withIndex().associate { it.value to it.index }
        var absoluteStart: Long? = null
        val samples = ArrayList<TelemetrySample>()
        var lineNumber = 1
        while (true) {
            val line = reader.readLine() ?: break
            lineNumber++
            if (line.isBlank()) continue
            require(line.length <= 8192) { "CSV-Zeile zu lang." }
            require(samples.size < MAX_SAMPLES) { "Datei enthält mehr als 1 Million Messpunkte." }
            val col = line.split(',')
            require(col.size == headers.size) { "CSV-Zeile ${lineNumber}: Spalten fehlen." }
            fun raw(key: String) = index[key]?.let { col[it].trim() }
            fun number(key: String) = raw(key)?.toDoubleOrNull()?.takeIf { it.isFinite() }
            val t = raw(timeKey)?.toLongOrNull()
                ?: throw IllegalArgumentException("CSV-Zeile ${lineNumber}: Zeitstempel ungültig.")
            if (overlay) require(t in 0L..253_402_300_799_999L) { "UTC-Zeitstempel ungültig." }
            if (overlay && absoluteStart == null) absoluteStart = t
            val relative = if (overlay) t - (absoluteStart ?: t) else t
            val lean = number(leanKey) ?: throw IllegalArgumentException("CSV-Zeile ${lineNumber}: Schräglage fehlt.")
            val lat = number(if (overlay) "lat (deg)" else "latitude")
            val lon = number(if (overlay) "lon (deg)" else "longitude")
            val speed = number(if (overlay) "speed (m/s)" else "speed_kmh")?.let { if (overlay) it else it / 3.6 }
            val alt = number(if (overlay) "alt (m)" else "altitude_m")
            val pitch = number(if (overlay) "pitch angle (deg)" else "pitch_deg") ?: 0.0
            val gLat = number(if (overlay) "g_lat (G)" else "g_lat") ?: (number("accel x (m/s²)")?.div(9.80665)) ?: 0.0
            val gLon = number(if (overlay) "g_lon (G)" else "g_lon") ?: (number("accel y (m/s²)")?.div(9.80665)) ?: 0.0
            val gps = if (overlay) lat != null && lon != null else raw("gps_fix") == "1"
            samples.add(sample(relative, lean, pitch, speed, gLat, gLon, lat, lon, alt, gps))
        }
        val name = fileName.substringBeforeLast('.').take(80).ifBlank { "CSV-Import" }
        return finish(name, absoluteStart, null, null, null, looksDemo(name), samples)
    }

    private fun readJson(reader: Reader, fileName: String): ImportedRide {
        val samples = ArrayList<TelemetrySample>()
        var name = fileName.substringBeforeLast('.').take(80)
        var started: Long? = null
        var duration: Long? = null
        var distance: Double? = null
        var threshold: Float? = null
        var demo = false
        JsonReader(reader).use { r ->
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "name" -> name = r.nextString().take(80)
                    "startedAtMs" -> started = if (r.peek() == JsonToken.NULL) { r.nextNull(); null } else r.nextLong().takeIf { it > 0 }
                    "durationMs" -> duration = r.nextLong().takeIf { it >= 0 }
                    "distanceMeters" -> distance = r.nextDouble().takeIf { it.isFinite() && it >= 0 }
                    "cornerThresholdDeg" -> threshold = r.nextDouble().toFloat().takeIf { it in 8f..60f }
                    "isSample" -> demo = r.nextBoolean()
                    "samples" -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            require(samples.size < MAX_SAMPLES) { "Datei enthält mehr als 1 Million Messpunkte." }
                            var t: Long? = null; var lean: Double? = null; var pitch = 0.0
                            var speed: Double? = null; var gLat = 0.0; var gLon = 0.0
                            var lat: Double? = null; var lon: Double? = null; var alt: Double? = null
                            var gps = false; var speedOk: Boolean? = null; var altitudeOk: Boolean? = null
                            fun nullableNumber(): Double? = if (r.peek() == JsonToken.NULL) { r.nextNull(); null } else r.nextDouble()
                            r.beginObject()
                            while (r.hasNext()) {
                                when (r.nextName()) {
                                    "tMs" -> t = r.nextLong()
                                    "leanDeg" -> lean = nullableNumber()
                                    "pitchDeg" -> pitch = nullableNumber() ?: 0.0
                                    "speedKmh" -> speed = nullableNumber()?.div(3.6)
                                    "gLat" -> gLat = nullableNumber() ?: 0.0
                                    "gLon" -> gLon = nullableNumber() ?: 0.0
                                    "lat" -> lat = nullableNumber()
                                    "lon" -> lon = nullableNumber()
                                    "altM" -> alt = nullableNumber()
                                    "gpsOk" -> gps = r.nextBoolean()
                                    "speedOk" -> speedOk = r.nextBoolean()
                                    "altitudeOk" -> altitudeOk = r.nextBoolean()
                                    else -> r.skipValue()
                                }
                            }
                            r.endObject()
                            samples.add(sample(requireNotNull(t) { "JSON: Zeitstempel fehlt." },
                                requireNotNull(lean) { "JSON: Schräglage fehlt." }, pitch,
                                speed.takeIf { speedOk != false }, gLat, gLon, lat, lon,
                                alt.takeIf { altitudeOk != false }, gps))
                        }
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
        return finish(name, started, duration, distance, threshold, demo || looksDemo(name), samples)
    }

    private fun sample(t: Long, lean: Double, pitch: Double, speed: Double?, gLat: Double, gLon: Double,
                       lat: Double?, lon: Double?, alt: Double?, gps: Boolean): TelemetrySample {
        require(t in 0L..MAX_TIME_MS && lean.isFinite() && lean in -180.0..180.0 &&
            pitch.isFinite() && pitch in -180.0..180.0 && gLat in -30.0..30.0 && gLon in -30.0..30.0) {
            "Messwert außerhalb des unterstützten Datenbereichs."
        }
        val validGps = gps && lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0
        val validSpeed = speed != null && speed in 0.0..200.0
        val validAlt = validGps && alt != null && alt.isFinite()
        return TelemetrySample(t, lean.toFloat(), pitch.toFloat(),
            if (validSpeed) speed!!.toFloat() else 0f, gLat.toFloat(), gLon.toFloat(),
            if (validGps) lat!! else 0.0, if (validGps) lon!! else 0.0,
            if (validAlt) alt!! else 0.0, validGps, validSpeed, validAlt)
    }

    private fun finish(name: String, start: Long?, duration: Long?, distance: Double?, threshold: Float?,
                       demo: Boolean, samples: List<TelemetrySample>): ImportedRide {
        require(samples.size >= 2) { "Keine vollständige MotoLean-Fahrt gefunden." }
        val ordered = if ((1 until samples.size).any { samples[it - 1].tMs > samples[it].tMs })
            samples.sortedBy { it.tMs } else samples
        val unique = ArrayList<TelemetrySample>(ordered.size)
        for (s in ordered) if (unique.lastOrNull()?.tMs != s.tMs) unique.add(s)
        require(unique.size >= 2) { "Mindestens zwei unterschiedliche Messzeitpunkte nötig." }
        val span = unique.last().tMs - unique.first().tMs
        return ImportedRide(name.ifBlank { "Import" }, start, duration?.takeIf { it <= span + 1000 },
            distance, threshold, demo, unique)
    }

    private fun looksDemo(name: String): Boolean = name.contains("demo", ignoreCase = true) ||
        name.contains("beispiel", ignoreCase = true)
}
