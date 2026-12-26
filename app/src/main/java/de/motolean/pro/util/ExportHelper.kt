package de.motolean.pro.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import de.motolean.pro.model.ExportFormat
import de.motolean.pro.model.RideRecord
import de.motolean.pro.model.SpeedUnit
import de.motolean.pro.analysis.VideoTelemetry
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

object ExportHelper {

    private const val GRAVITY_MS2 = 9.80665f
    private const val CACHE_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L

    /** Remove locally cached share files; copies already sent to another app are not affected. */
    fun deleteCachedExports(context: Context, rideId: String? = null) {
        val safeId = rideId?.replace(Regex("[^A-Za-z0-9_-]"), "_")?.take(12)
        File(context.cacheDir, "exports").listFiles()?.forEach { file ->
            if (file.isFile && (safeId == null || file.name.contains("_${safeId}_"))) file.delete()
        }
    }

    fun expireCachedExports(context: Context, now: Long = System.currentTimeMillis()) {
        File(context.cacheDir, "exports").listFiles()?.forEach { file ->
            if (file.isFile && now - file.lastModified() > CACHE_RETENTION_MS) file.delete()
        }
    }

    fun prepareShare(context: Context, record: RideRecord, format: ExportFormat): Intent? =
        prepareFile(context, record, format.fileSuffix, format.extension, format.mimeType, format.label) { out ->
            when (format) {
                ExportFormat.CSV -> writeCsv(out, record)
                ExportFormat.TELEMETRY_OVERLAY -> writeOverlayCsv(out, record)
                ExportFormat.GPX -> writeGpx(out, record)
                ExportFormat.JSON -> writeJson(out, record)
            }
        }

    fun prepareSrtShare(context: Context, record: RideRecord, offsetMs: Long, videoDurationMs: Long, unit: SpeedUnit): Intent? =
        prepareFile(context, record, "_Video", "srt", "application/x-subrip", "Video-Telemetrie SRT") { out ->
            require(VideoTelemetry.writeSrt(out, record.samples, offsetMs, videoDurationMs, unit) > 0) { "Keine zeitliche Überlappung." }
        }

    private fun prepareFile(context: Context, record: RideRecord, suffix: String, extension: String,
                            mimeType: String, label: String, write: (Appendable) -> Unit): Intent? = runCatching {
        expireCachedExports(context)
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = record.summary.name.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        val id = record.summary.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(12)
        val file = File.createTempFile("MotoLean_${safeName}_${id}${suffix}_", ".$extension", exportDir)
        try {
            file.bufferedWriter(Charsets.UTF_8).use { write(it) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "MotoLean Pro: ${record.summary.name}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(sendIntent, "Tour exportieren ($label)").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }.getOrNull()

    internal fun buildCsv(record: RideRecord): String = buildString { writeCsv(this, record) }

    private fun writeCsv(sb: Appendable, record: RideRecord) {
        sb.append("t_ms,lean_deg,pitch_deg,speed_kmh,g_lat,g_lon,latitude,longitude,altitude_m,gps_fix\n")
        for (s in record.samples) {
            val gps = validPosition(s)
            sb.append(String.format(Locale.US, "%d,%.2f,%.2f,%s,%.3f,%.3f,%s,%s,%s,%d\n",
                s.tMs, clean(s.leanDeg), clean(s.pitchDeg),
                if (s.speedOk) String.format(Locale.US, "%.2f", clean(s.speedMs * 3.6f)) else "",
                clean(s.gLat), clean(s.gLon),
                if (gps) String.format(Locale.US, "%.6f", s.lat) else "",
                if (gps) String.format(Locale.US, "%.6f", s.lon) else "",
                if (gps && s.altitudeOk && s.alt.isFinite()) String.format(Locale.US, "%.1f", s.alt) else "",
                if (gps) 1 else 0
            ))
        }
    }

    /**
     * Erzeugt eine direkt in Telemetry Overlay (goprotelemetryextractor.com) importierbare CSV-Datei
     * für Video-Overlays über DJI Osmo Action, GoPro oder Insta360 Aufnahmen.
     *
     * Verwendet die offiziellen Stream-Header (Komma-getrennt, Dezimalpunkt, UTC-Millisekunden):
     * - utc (ms)          -> automatische Zeitsynchronisation mit Kamerauhr
     * - lat/lon/alt/speed -> GPS-Karte & Tacho (speed in m/s; bei fehlendem GPS-Fix leer)
     * - bank (deg)        -> Schräglage / Lean Angle (negativ = links, positiv = rechts)
     * - pitch angle (deg) -> Pitch / Wheelie / Bremsnicken
     * - accel x/y (m/s²)  -> Quer- & Längsbeschleunigung (plus g_lat/g_lon als Extra-Streams)
     */
    internal fun buildTelemetryOverlayCsv(record: RideRecord): String = buildString { writeOverlayCsv(this, record) }

    private fun writeOverlayCsv(sb: Appendable, record: RideRecord) {
        sb.append(
            "utc (ms),lat (deg),lon (deg),alt (m),speed (m/s)," +
                "bank (deg),pitch angle (deg),accel x (m/s²),accel y (m/s²)," +
                "g_lat (G),g_lon (G)\n"
        )
        var lastUtcMs = Long.MIN_VALUE
        val ordered = orderedSamples(record)
        for (s in ordered) {
            val utcMs = record.summary.startedAtMs + s.tMs
            if (utcMs == lastUtcMs) continue
            lastUtcMs = utcMs

            val hasValidGps = validPosition(s)
            val latStr = if (hasValidGps) String.format(Locale.US, "%.6f", clean(s.lat)) else ""
            val lonStr = if (hasValidGps) String.format(Locale.US, "%.6f", clean(s.lon)) else ""
            val altStr = if (hasValidGps && s.altitudeOk && s.alt.isFinite()) String.format(Locale.US, "%.1f", clean(s.alt)) else ""
            val speedStr = if (s.speedOk && s.speedMs.isFinite()) {
                String.format(Locale.US, "%.3f", clean(s.speedMs.coerceAtLeast(0f)))
            } else {
                ""
            }

            val gLat = clean(s.gLat)
            val gLon = clean(s.gLon)
            sb.append(
                String.format(
                    Locale.US,
                    "%d,%s,%s,%s,%s,%.2f,%.2f,%.3f,%.3f,%.3f,%.3f\n",
                    utcMs,
                    latStr,
                    lonStr,
                    altStr,
                    speedStr,
                    clean(s.leanDeg),
                    clean(s.pitchDeg),
                    clean(gLat * GRAVITY_MS2),
                    clean(gLon * GRAVITY_MS2),
                    gLat,
                    gLon
                )
            )
        }
    }

    internal fun buildGpx(record: RideRecord): String = buildString { writeGpx(this, record) }

    private fun writeGpx(sb: Appendable, record: RideRecord) {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"MotoLean Pro Android\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("  <trk>\n    <name>${escapeXml(record.summary.name)}</name>\n")
        var segmentOpen = false
        var lastTime: Long? = null
        for (s in orderedSamples(record)) {
            if (!validPosition(s) || (lastTime != null && s.tMs - lastTime!! > 1000L)) {
                if (segmentOpen) sb.append("    </trkseg>\n")
                segmentOpen = false
            }
            if (!validPosition(s)) { lastTime = null; continue }
            if (lastTime == s.tMs) continue
            if (!segmentOpen) {
                sb.append("    <trkseg>\n")
                segmentOpen = true
            }
            val ts = if (record.summary.hasAbsoluteTime) "<time>${iso.format(Date(record.summary.startedAtMs + s.tMs))}</time>" else ""
            val elevation = if (s.altitudeOk && s.alt.isFinite())
                String.format(Locale.US, "<ele>%.1f</ele>", s.alt) else ""
            val speed = if (s.speedOk) String.format(Locale.US, " speed=%.1f", clean(s.speedMs * 3.6f)) else ""
            sb.append(String.format(Locale.US,
                "      <trkpt lat=\"%.6f\" lon=\"%.6f\">%s%s<desc>lean=%.1f%s</desc></trkpt>\n",
                s.lat, s.lon, elevation, ts, clean(s.leanDeg), speed))
            lastTime = s.tMs
        }
        if (segmentOpen) sb.append("    </trkseg>\n")
        sb.append("  </trk>\n</gpx>\n")
    }

    private fun writeJson(out: Appendable, record: RideRecord) {
        val sum = record.summary
        val root = JSONObject()
            .put("app", "MotoLean Pro")
            .put("name", sum.name)
            .put("startedAtMs", if (sum.hasAbsoluteTime) sum.startedAtMs else JSONObject.NULL)
            .put("durationMs", sum.durationMs)
            .put("distanceMeters", sum.distanceMeters)
            .put("maxLeftDeg", sum.maxLeftDeg.toDouble())
            .put("maxRightDeg", sum.maxRightDeg.toDouble())
            .put("avgCornerLeanDeg", sum.avgCornerLeanDeg.toDouble())
            .put("leftCorners", sum.leftCorners)
            .put("rightCorners", sum.rightCorners)
            .put("maxSpeedKmh", (sum.maxSpeedMs * 3.6f).toDouble())
            .put("isSample", sum.isSample)
            .put("cornerThresholdDeg", sum.cornerThresholdDeg.toDouble())
        out.append(root.toString().dropLast(1)).append(",\"samples\":[")
        record.samples.forEachIndexed { index, s ->
            if (index > 0) out.append(',')
            out.append(
                JSONObject()
                    .put("tMs", s.tMs)
                    .put("leanDeg", clean(s.leanDeg).toDouble())
                    .put("pitchDeg", clean(s.pitchDeg).toDouble())
                    .put("speedKmh", if (s.speedOk) clean(s.speedMs * 3.6f).toDouble() else JSONObject.NULL)
                    .put("gLat", clean(s.gLat).toDouble())
                    .put("gLon", clean(s.gLon).toDouble())
                    .put("lat", if (validPosition(s)) s.lat else JSONObject.NULL)
                    .put("lon", if (validPosition(s)) s.lon else JSONObject.NULL)
                    .put("altM", if (validPosition(s) && s.altitudeOk && s.alt.isFinite()) s.alt else JSONObject.NULL)
                    .put("gpsOk", validPosition(s))
                    .put("speedOk", s.speedOk)
                    .put("altitudeOk", validPosition(s) && s.altitudeOk)
                    .toString()
            )
        }
        out.append("]}")
    }

    private fun orderedSamples(record: RideRecord): List<de.motolean.pro.model.TelemetrySample> =
        if ((1 until record.samples.size).any { record.samples[it - 1].tMs > record.samples[it].tMs })
            record.samples.sortedBy { it.tMs } else record.samples

    private fun validPosition(s: de.motolean.pro.model.TelemetrySample): Boolean =
        s.gpsOk && s.lat in -90.0..90.0 && s.lon in -180.0..180.0

    private fun clean(v: Float): Float = if (!v.isFinite() || abs(v) < 1e-6f) 0f else v

    private fun clean(v: Double): Double = if (!v.isFinite() || abs(v) < 1e-12) 0.0 else v

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
