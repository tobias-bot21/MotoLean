package de.motolean.pro.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import de.motolean.pro.model.ExportFormat
import de.motolean.pro.model.RideRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

object ExportHelper {

    private const val GRAVITY_MS2 = 9.80665f

    fun shareRide(context: Context, record: RideRecord, format: ExportFormat): Boolean {
        return runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = record.summary.name
                .replace(Regex("[^A-Za-z0-9_-]"), "_")
                .take(40)
            val file = File(exportDir, "MotoLean_${safeName}${format.fileSuffix}.${format.extension}")
            val content = when (format) {
                ExportFormat.CSV -> buildCsv(record)
                ExportFormat.TELEMETRY_OVERLAY -> buildTelemetryOverlayCsv(record)
                ExportFormat.GPX -> buildGpx(record)
                ExportFormat.JSON -> buildJson(record)
            }
            file.writeText(content, Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = format.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "MotoLean Pro Export (${format.shortLabel}): ${record.summary.name}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Tour exportieren (${format.label})")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    internal fun buildCsv(record: RideRecord): String {
        val sb = StringBuilder()
        sb.append("t_ms,lean_deg,pitch_deg,speed_kmh,g_lat,g_lon,latitude,longitude,altitude_m,gps_fix\n")
        for (s in record.samples) {
            sb.append(
                String.format(
                    Locale.US,
                    "%d,%.2f,%.2f,%.2f,%.3f,%.3f,%.6f,%.6f,%.1f,%d\n",
                    s.tMs,
                    clean(s.leanDeg),
                    clean(s.pitchDeg),
                    clean(s.speedMs * 3.6f),
                    clean(s.gLat),
                    clean(s.gLon),
                    clean(s.lat),
                    clean(s.lon),
                    clean(s.alt),
                    if (s.gpsOk) 1 else 0
                )
            )
        }
        return sb.toString()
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
    internal fun buildTelemetryOverlayCsv(record: RideRecord): String {
        val sb = StringBuilder()
        sb.append(
            "utc (ms),lat (deg),lon (deg),alt (m),speed (m/s)," +
                "bank (deg),pitch angle (deg),accel x (m/s²),accel y (m/s²)," +
                "g_lat (G),g_lon (G)\n"
        )
        var lastUtcMs = Long.MIN_VALUE
        val ordered = record.samples.sortedBy { it.tMs }
        for (s in ordered) {
            val utcMs = record.summary.startedAtMs + s.tMs
            if (utcMs == lastUtcMs) continue
            lastUtcMs = utcMs

            val hasValidGps = s.gpsOk && s.lat.isFinite() && s.lon.isFinite()
            val latStr = if (hasValidGps) String.format(Locale.US, "%.6f", clean(s.lat)) else ""
            val lonStr = if (hasValidGps) String.format(Locale.US, "%.6f", clean(s.lon)) else ""
            val altStr = if (hasValidGps && s.alt.isFinite()) String.format(Locale.US, "%.1f", clean(s.alt)) else ""
            val speedStr = if (hasValidGps && s.speedMs.isFinite()) {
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
        return sb.toString()
    }

    private fun buildGpx(record: RideRecord): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"MotoLean Pro Android\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("  <trk>\n")
        sb.append("    <name>${escapeXml(record.summary.name)}</name>\n")
        sb.append("    <trkseg>\n")
        for (s in record.samples) {
            if (!s.gpsOk) continue
            val ts = iso.format(Date(record.summary.startedAtMs + s.tMs))
            sb.append(
                String.format(
                    Locale.US,
                    "      <trkpt lat=\"%.6f\" lon=\"%.6f\"><ele>%.1f</ele><time>%s</time><desc>lean=%.1f speed=%.1f</desc></trkpt>\n",
                    clean(s.lat),
                    clean(s.lon),
                    clean(s.alt),
                    ts,
                    clean(s.leanDeg),
                    clean(s.speedMs * 3.6f)
                )
            )
        }
        sb.append("    </trkseg>\n")
        sb.append("  </trk>\n")
        sb.append("</gpx>\n")
        return sb.toString()
    }

    private fun buildJson(record: RideRecord): String {
        val sum = record.summary
        val root = JSONObject()
            .put("app", "MotoLean Pro")
            .put("name", sum.name)
            .put("startedAtMs", sum.startedAtMs)
            .put("durationMs", sum.durationMs)
            .put("distanceMeters", sum.distanceMeters)
            .put("maxLeftDeg", sum.maxLeftDeg.toDouble())
            .put("maxRightDeg", sum.maxRightDeg.toDouble())
            .put("avgCornerLeanDeg", sum.avgCornerLeanDeg.toDouble())
            .put("leftCorners", sum.leftCorners)
            .put("rightCorners", sum.rightCorners)
            .put("maxSpeedKmh", (sum.maxSpeedMs * 3.6f).toDouble())
        val arr = JSONArray()
        for (s in record.samples) {
            arr.put(
                JSONObject()
                    .put("tMs", s.tMs)
                    .put("leanDeg", clean(s.leanDeg).toDouble())
                    .put("pitchDeg", clean(s.pitchDeg).toDouble())
                    .put("speedKmh", clean(s.speedMs * 3.6f).toDouble())
                    .put("gLat", clean(s.gLat).toDouble())
                    .put("gLon", clean(s.gLon).toDouble())
                    .put("lat", clean(s.lat))
                    .put("lon", clean(s.lon))
                    .put("altM", clean(s.alt))
                    .put("gpsOk", s.gpsOk)
            )
        }
        root.put("samples", arr)
        return root.toString(2)
    }

    private fun clean(v: Float): Float = if (!v.isFinite() || abs(v) < 1e-6f) 0f else v

    private fun clean(v: Double): Double = if (!v.isFinite() || abs(v) < 1e-12) 0.0 else v

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
