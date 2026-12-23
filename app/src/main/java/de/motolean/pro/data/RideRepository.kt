package de.motolean.pro.data

import android.content.Context
import de.motolean.pro.model.RideRecord
import de.motolean.pro.model.RideSummary
import de.motolean.pro.model.TelemetrySample
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/**
 * Persists rides cleanly as compact JSON files in internal app storage (zero KSP/Room overhead).
 * Index file stores lightweight summaries for instant Stats loading; full samples live per ride.
 */
class RideRepository(context: Context) {

    private val ridesDir = File(context.filesDir, "rides").apply { mkdirs() }
    private val indexFile = File(ridesDir, "index.json")

    fun listSummaries(): List<RideSummary> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            (0 until arr.length()).map { i -> parseSummary(arr.getJSONObject(i)) }
                .sortedByDescending { it.startedAtMs }
        }.getOrDefault(emptyList())
    }

    fun loadRide(id: String): RideRecord? {
        val summary = listSummaries().firstOrNull { it.id == id } ?: return null
        val file = File(ridesDir, "$id.json")
        if (!file.exists()) return RideRecord(summary, emptyList())
        val samples = runCatching {
            val obj = JSONObject(file.readText())
            val arr = obj.getJSONArray("samples")
            ArrayList<TelemetrySample>(arr.length()).apply {
                for (i in 0 until arr.length()) {
                    val s = arr.getJSONArray(i)
                    add(
                        TelemetrySample(
                            tMs = s.getLong(0),
                            leanDeg = s.getDouble(1).toFloat(),
                            pitchDeg = s.getDouble(2).toFloat(),
                            speedMs = s.getDouble(3).toFloat(),
                            gLat = s.getDouble(4).toFloat(),
                            gLon = s.getDouble(5).toFloat(),
                            lat = s.getDouble(6),
                            lon = s.getDouble(7),
                            alt = s.getDouble(8),
                            gpsOk = s.getInt(9) == 1
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
        return RideRecord(summary, samples)
    }

    fun saveRide(summary: RideSummary, samples: List<TelemetrySample>) {
        val sampleArray = JSONArray()
        for (s in samples) {
            sampleArray.put(
                JSONArray()
                    .put(s.tMs)
                    .put(round2(s.leanDeg))
                    .put(round2(s.pitchDeg))
                    .put(round2(s.speedMs))
                    .put(round2(s.gLat))
                    .put(round2(s.gLon))
                    .put(s.lat)
                    .put(s.lon)
                    .put(round1(s.alt))
                    .put(if (s.gpsOk) 1 else 0)
            )
        }
        val payload = JSONObject().put("id", summary.id).put("samples", sampleArray)
        File(ridesDir, "${summary.id}.json").writeText(payload.toString())

        val current = listSummaries().filterNot { it.id == summary.id }.toMutableList()
        current.add(0, summary)
        writeIndex(current)
    }

    fun deleteRide(id: String) {
        File(ridesDir, "$id.json").delete()
        val remaining = listSummaries().filterNot { it.id == id }
        writeIndex(remaining)
    }

    fun deleteAllRides() {
        ridesDir.listFiles()?.forEach { it.delete() }
    }

    private fun writeIndex(list: List<RideSummary>) {
        val arr = JSONArray()
        for (s in list) {
            arr.put(serializeSummary(s))
        }
        indexFile.writeText(arr.toString())
    }

    fun buildSummaryFromSamples(
        id: String = UUID.randomUUID().toString(),
        name: String,
        startedAtMs: Long,
        distanceMeters: Double,
        samples: List<TelemetrySample>,
        cornerThresholdDeg: Float,
        isSample: Boolean = false
    ): RideSummary {
        if (samples.isEmpty()) {
            return RideSummary(
                id = id,
                name = name,
                startedAtMs = startedAtMs,
                durationMs = 0L,
                distanceMeters = distanceMeters,
                maxLeftDeg = 0f,
                maxRightDeg = 0f,
                avgCornerLeanDeg = 0f,
                leftCorners = 0,
                rightCorners = 0,
                maxSpeedMs = 0f,
                avgSpeedMs = 0f,
                maxAccelG = 0f,
                maxBrakeG = 0f,
                maxLatG = 0f,
                maxWheelieDeg = 0f,
                isSample = isSample
            )
        }

        val durationMs = (samples.last().tMs - samples.first().tMs).coerceAtLeast(0L)
        var maxLeft = 0f
        var maxRight = 0f
        var maxSpeed = 0f
        var speedSum = 0.0
        var speedCount = 0
        var maxAccelG = 0f
        var maxBrakeG = 0f
        var maxLatG = 0f
        var maxWheelie = 0f
        var cornerLeanSum = 0.0
        var cornerSampleCount = 0

        val leftBins = IntArray(6)
        val rightBins = IntArray(6)

        var inLeftCorner = false
        var inRightCorner = false
        var leftCorners = 0
        var rightCorners = 0
        val enterThr = cornerThresholdDeg
        val exitThr = (cornerThresholdDeg * 0.55f).coerceAtLeast(5f)

        for (s in samples) {
            val l = s.leanDeg
            if (l < 0f) {
                val al = -l
                if (al > maxLeft) maxLeft = al
                leftBins[binIndex(al)]++
                if (!inLeftCorner && al >= enterThr) {
                    inLeftCorner = true
                    inRightCorner = false
                    leftCorners++
                } else if (inLeftCorner && al < exitThr) {
                    inLeftCorner = false
                }
            } else {
                if (l > maxRight) maxRight = l
                rightBins[binIndex(l)]++
                if (!inRightCorner && l >= enterThr) {
                    inRightCorner = true
                    inLeftCorner = false
                    rightCorners++
                } else if (inRightCorner && l < exitThr) {
                    inRightCorner = false
                }
            }

            if (abs(l) >= cornerThresholdDeg) {
                cornerLeanSum += abs(l)
                cornerSampleCount++
            }
            if (s.speedMs > maxSpeed) maxSpeed = s.speedMs
            if (s.speedMs > 0.5f) {
                speedSum += s.speedMs
                speedCount++
            }
            if (s.gLon > maxAccelG) maxAccelG = s.gLon
            if (-s.gLon > maxBrakeG) maxBrakeG = -s.gLon
            val absGLat = abs(s.gLat)
            if (absGLat > maxLatG) maxLatG = absGLat
            if (s.pitchDeg > maxWheelie) maxWheelie = s.pitchDeg
        }

        var computedDist = distanceMeters
        if (computedDist < 1.0 && samples.size > 1) {
            for (i in 1 until samples.size) {
                val a = samples[i - 1]
                val b = samples[i]
                if (a.gpsOk && b.gpsOk) {
                    computedDist += haversineMeters(a.lat, a.lon, b.lat, b.lon)
                } else {
                    val dt = (b.tMs - a.tMs) / 1000.0
                    if (dt in 0.0..5.0) computedDist += ((a.speedMs + b.speedMs) * 0.5) * dt
                }
            }
        }

        return RideSummary(
            id = id,
            name = name,
            startedAtMs = startedAtMs,
            durationMs = durationMs,
            distanceMeters = computedDist,
            maxLeftDeg = maxLeft,
            maxRightDeg = maxRight,
            avgCornerLeanDeg = if (cornerSampleCount > 0) (cornerLeanSum / cornerSampleCount).toFloat() else 0f,
            leftCorners = leftCorners,
            rightCorners = rightCorners,
            maxSpeedMs = maxSpeed,
            avgSpeedMs = if (speedCount > 0) (speedSum / speedCount).toFloat() else 0f,
            maxAccelG = maxAccelG,
            maxBrakeG = maxBrakeG,
            maxLatG = maxLatG,
            maxWheelieDeg = maxWheelie,
            isSample = isSample,
            leftBins = leftBins.toList(),
            rightBins = rightBins.toList()
        )
    }

    fun createSampleRide(): RideRecord {
        val samples = ArrayList<TelemetrySample>(600)
        var lat = 47.9820
        var lon = 8.7650
        var heading = 0.65
        var dist = 0.0
        val startMs = System.currentTimeMillis() - 1000L * 60 * 60 * 20

        for (i in 0 until 600) {
            val tMs = i * 200L
            val sec = tMs / 1000.0
            val lean = when {
                sec < 8 -> 0f
                sec < 15 -> (39f * sin((sec - 8) / 7.0 * PI)).toFloat()
                sec < 18 -> 0f
                sec < 24 -> (-44.5f * sin((sec - 18) / 6.0 * PI)).toFloat()
                sec < 28 -> (31f * sin((sec - 24) / 4.0 * PI)).toFloat()
                sec < 34 -> (-27f * sin((sec - 28) / 6.0 * PI)).toFloat()
                sec < 41 -> 0f
                sec < 47 -> (48.2f * sin((sec - 41) / 6.0 * PI)).toFloat()
                sec < 51 -> 0f
                sec < 58 -> (-46.8f * sin((sec - 51) / 7.0 * PI)).toFloat()
                sec < 65 -> 0f
                sec < 73 -> (34f * sin((sec - 65) / 8.0 * PI)).toFloat()
                sec < 79 -> (-41f * sin((sec - 73) / 6.0 * PI)).toFloat()
                sec < 86 -> (43.5f * sin((sec - 79) / 7.0 * PI)).toFloat()
                sec < 94 -> 0f
                sec < 101 -> (-51.2f * sin((sec - 94) / 7.0 * PI)).toFloat()
                sec < 107 -> (36f * sin((sec - 101) / 6.0 * PI)).toFloat()
                sec < 114 -> (-29f * sin((sec - 107) / 7.0 * PI)).toFloat()
                else -> 0f
            } + (sin(sec * 7.4) * 0.45).toFloat()

            val speedKmh = (78f + 26f * cos(sec * 0.25) - abs(lean) * 0.35f).toFloat().coerceIn(52f, 128f)
            val speedMs = speedKmh / 3.6f
            val gLat = tan(Math.toRadians(lean.toDouble())).toFloat().coerceIn(-1.35f, 1.35f)
            val gLon = when {
                sec in 38.0..41.0 || sec in 91.0..94.0 -> -0.84f
                sec in 0.0..6.0 || sec in 61.0..65.0 -> 0.56f
                else -> (sin(sec * 0.9) * 0.22).toFloat()
            }
            val pitch = (gLon * 10.5f).coerceIn(-10f, 12f)
            val yawRate = if (speedMs > 2f) gLat * 9.81f / speedMs else 0f
            heading += yawRate * 0.2
            val stepM = speedMs * 0.2
            dist += stepM
            lat += (stepM * cos(heading)) / 111_320.0
            lon += (stepM * sin(heading)) / (111_320.0 * cos(Math.toRadians(lat)))

            samples.add(
                TelemetrySample(
                    tMs = tMs,
                    leanDeg = lean,
                    pitchDeg = pitch,
                    speedMs = speedMs,
                    gLat = gLat,
                    gLon = gLon,
                    lat = lat,
                    lon = lon,
                    alt = 710.0 + sin(sec * 0.07) * 55.0,
                    gpsOk = true
                )
            )
        }

        val summary = buildSummaryFromSamples(
            id = "sample_hegau_pass",
            name = "Beispieltour • Passkurven",
            startedAtMs = startMs,
            distanceMeters = dist,
            samples = samples,
            cornerThresholdDeg = 15f,
            isSample = true
        )
        saveRide(summary, samples)
        return RideRecord(summary, samples)
    }

    private fun binIndex(absLeanDeg: Float): Int = when {
        absLeanDeg < 10f -> 0
        absLeanDeg < 20f -> 1
        absLeanDeg < 30f -> 2
        absLeanDeg < 40f -> 3
        absLeanDeg < 50f -> 4
        else -> 5
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(max(0.0, 1 - a)))
        return r * c
    }

    private fun serializeSummary(s: RideSummary): JSONObject = JSONObject()
        .put("id", s.id)
        .put("name", s.name)
        .put("startedAtMs", s.startedAtMs)
        .put("durationMs", s.durationMs)
        .put("distanceMeters", s.distanceMeters)
        .put("maxLeftDeg", s.maxLeftDeg.toDouble())
        .put("maxRightDeg", s.maxRightDeg.toDouble())
        .put("avgCornerLeanDeg", s.avgCornerLeanDeg.toDouble())
        .put("leftCorners", s.leftCorners)
        .put("rightCorners", s.rightCorners)
        .put("maxSpeedMs", s.maxSpeedMs.toDouble())
        .put("avgSpeedMs", s.avgSpeedMs.toDouble())
        .put("maxAccelG", s.maxAccelG.toDouble())
        .put("maxBrakeG", s.maxBrakeG.toDouble())
        .put("maxLatG", s.maxLatG.toDouble())
        .put("maxWheelieDeg", s.maxWheelieDeg.toDouble())
        .put("isSample", s.isSample)
        .put("leftBins", JSONArray(s.leftBins))
        .put("rightBins", JSONArray(s.rightBins))

    private fun parseSummary(o: JSONObject): RideSummary {
        fun readBins(key: String): List<Int> {
            val arr = o.optJSONArray(key) ?: return List(6) { 0 }
            return List(6) { i -> arr.optInt(i, 0) }
        }
        return RideSummary(
            id = o.getString("id"),
            name = o.optString("name", "Fahrt"),
            startedAtMs = o.optLong("startedAtMs", 0L),
            durationMs = o.optLong("durationMs", 0L),
            distanceMeters = o.optDouble("distanceMeters", 0.0),
            maxLeftDeg = o.optDouble("maxLeftDeg", 0.0).toFloat(),
            maxRightDeg = o.optDouble("maxRightDeg", 0.0).toFloat(),
            avgCornerLeanDeg = o.optDouble("avgCornerLeanDeg", 0.0).toFloat(),
            leftCorners = o.optInt("leftCorners", 0),
            rightCorners = o.optInt("rightCorners", 0),
            maxSpeedMs = o.optDouble("maxSpeedMs", 0.0).toFloat(),
            avgSpeedMs = o.optDouble("avgSpeedMs", 0.0).toFloat(),
            maxAccelG = o.optDouble("maxAccelG", 0.0).toFloat(),
            maxBrakeG = o.optDouble("maxBrakeG", 0.0).toFloat(),
            maxLatG = o.optDouble("maxLatG", 0.0).toFloat(),
            maxWheelieDeg = o.optDouble("maxWheelieDeg", 0.0).toFloat(),
            isSample = o.optBoolean("isSample", false),
            leftBins = readBins("leftBins"),
            rightBins = readBins("rightBins")
        )
    }

    private fun round1(v: Double): Double = kotlin.math.round(v * 10.0) / 10.0
    private fun round2(v: Float): Double = kotlin.math.round(v * 100.0) / 100.0
}
