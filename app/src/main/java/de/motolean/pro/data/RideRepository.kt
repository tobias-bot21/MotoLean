package de.motolean.pro.data

import android.content.Context
import android.util.AtomicFile
import android.util.JsonReader
import de.motolean.pro.analysis.RideAnalysis
import de.motolean.pro.model.RideClock
import de.motolean.pro.model.CornerCounter
import de.motolean.pro.model.RideRecord
import de.motolean.pro.model.RideSummary
import de.motolean.pro.model.TelemetrySample
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.io.Writer
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Persists rides cleanly as compact JSON files in internal app storage (zero KSP/Room overhead).
 * Index file stores lightweight summaries for instant Stats loading; full samples live per ride.
 */
class RideRepository(context: Context) {

    private val ridesDir = File(context.filesDir, "rides").apply { mkdirs() }
    private val indexFile = File(ridesDir, "index.json")

    @Synchronized
    fun listSummaries(): List<RideSummary> {
        val known = runCatching {
            val arr = JSONArray(String(AtomicFile(indexFile).readFully(), Charsets.UTF_8))
            (0 until arr.length()).map { i -> parseSummary(arr.getJSONObject(i)) }
        }.getOrDefault(emptyList()).associateBy { it.id }.toMutableMap()
        // A crash between atomic ride and atomic index writes can leave a ride unindexed.
        ridesDir.listFiles()?.filter { it.extension == "json" && it != indexFile }?.forEach { file ->
            if (file.nameWithoutExtension !in known || file.lastModified() > indexFile.lastModified()) {
                runCatching {
                    val summary = readEmbeddedSummary(file)
                    if (summary != null) known[summary.id] = summary
                }
            }
        }
        return known.values.sortedByDescending { it.startedAtMs }
    }

    @Synchronized
    fun loadRide(id: String): RideRecord? {
        val summary = listSummaries().firstOrNull { it.id == id } ?: return null
        val file = File(ridesDir, "$id.json")
        if (!file.exists()) return RideRecord(summary, emptyList())
        val samples = runCatching {
            val items = ArrayList<TelemetrySample>()
            JsonReader(file.bufferedReader()).use { reader ->
                reader.beginObject()
                while (reader.hasNext()) {
                    if (reader.nextName() != "samples") { reader.skipValue(); continue }
                    reader.beginArray()
                    while (reader.hasNext()) {
                        reader.beginArray()
                        val time = reader.nextLong()
                        val lean = reader.nextDouble().toFloat()
                        val pitch = reader.nextDouble().toFloat()
                        val speed = reader.nextDouble().toFloat()
                        val gLat = reader.nextDouble().toFloat()
                        val gLon = reader.nextDouble().toFloat()
                        val lat = reader.nextDouble()
                        val lon = reader.nextDouble()
                        val alt = reader.nextDouble()
                        val gps = reader.nextInt() == 1
                        val speedOk = if (reader.hasNext()) reader.nextInt() == 1 else gps
                        val altitudeOk = if (reader.hasNext()) reader.nextInt() == 1 else gps
                        while (reader.hasNext()) reader.skipValue()
                        reader.endArray()
                        if (time >= 0 && lean.isFinite() && pitch.isFinite() && speed.isFinite() && gLat.isFinite() && gLon.isFinite())
                            items.add(TelemetrySample(time, lean, pitch, speed, gLat, gLon, lat, lon, alt, gps, speedOk, altitudeOk))
                    }
                    reader.endArray()
                }
                reader.endObject()
            }
            if ((1 until items.size).any { items[it - 1].tMs > items[it].tMs }) items.sortedBy { it.tMs } else items
        }.getOrDefault(emptyList())
        return RideRecord(summary, samples)
    }

    private fun readEmbeddedSummary(file: File): RideSummary? {
        JsonReader(file.bufferedReader()).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "summary" -> {
                        val obj = JSONObject()
                        reader.beginObject()
                        while (reader.hasNext()) {
                            val key = reader.nextName()
                            when (reader.peek()) {
                                android.util.JsonToken.STRING -> obj.put(key, reader.nextString())
                                android.util.JsonToken.NUMBER -> {
                                    val number = reader.nextString()
                                    obj.put(key, number.toLongOrNull() ?: number.toDouble())
                                }
                                android.util.JsonToken.BOOLEAN -> obj.put(key, reader.nextBoolean())
                                android.util.JsonToken.BEGIN_ARRAY -> {
                                    val arr = JSONArray()
                                    reader.beginArray()
                                    while (reader.hasNext()) arr.put(reader.nextInt())
                                    reader.endArray()
                                    obj.put(key, arr)
                                }
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                        return parseSummary(obj)
                    }
                    "samples" -> return null // legacy file: index is still the authoritative source
                    else -> reader.skipValue()
                }
            }
        }
        return null
    }

    private fun writeAtomically(file: File, write: (Writer) -> Unit) {
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try {
            val writer = OutputStreamWriter(out, Charsets.UTF_8).buffered()
            write(writer)
            writer.flush()
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            throw e
        }
    }

    @Synchronized
    fun saveRide(summary: RideSummary, samples: List<TelemetrySample>) {
        val current = listSummaries().filterNot { it.id == summary.id }.toMutableList()
        // Stream rows instead of allocating another full in-memory JSON array.
        writeAtomically(File(ridesDir, "${summary.id}.json")) { writer ->
            writer.write("{\"id\":")
            writer.write(JSONObject.quote(summary.id))
            writer.write(",\"summary\":")
            writer.write(serializeSummary(summary).toString())
            writer.write(",\"samples\":[")
            samples.forEachIndexed { index, s ->
                if (index > 0) writer.write(",")
                writer.write(JSONArray()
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
                    .put(if (s.speedOk) 1 else 0)
                    .put(if (s.altitudeOk) 1 else 0)
                    .toString())
            }
            writer.write("]}")
        }
        current.add(0, summary)
        writeIndex(current)
    }

    @Synchronized
    fun deleteRide(id: String) {
        val remaining = listSummaries().filterNot { it.id == id }
        AtomicFile(File(ridesDir, "$id.json")).delete()
        writeIndex(remaining)
    }

    @Synchronized
    fun deleteAllRides() {
        ridesDir.listFiles()?.forEach { it.delete() }
    }

    private fun writeIndex(list: List<RideSummary>) {
        val arr = JSONArray()
        for (s in list) arr.put(serializeSummary(s))
        writeAtomically(indexFile) { it.write(arr.toString()) }
    }

    fun buildSummaryFromSamples(
        id: String = UUID.randomUUID().toString(),
        name: String,
        startedAtMs: Long,
        distanceMeters: Double,
        samples: List<TelemetrySample>,
        cornerThresholdDeg: Float,
        isSample: Boolean = false,
        activeDurationMs: Long? = null,
        hasAbsoluteTime: Boolean = true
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
                isSample = isSample,
                cornerThresholdDeg = cornerThresholdDeg,
                hasAbsoluteTime = hasAbsoluteTime
            )
        }

        val durationMs = activeDurationMs ?: (samples.last().tMs - samples.first().tMs).coerceAtLeast(0L)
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

        val corners = CornerCounter(cornerThresholdDeg)
        for (s in samples) {
            val l = s.leanDeg
            corners.add(l, s.tMs)
            if (l < 0f) {
                val al = -l
                if (al > maxLeft) maxLeft = al
                leftBins[binIndex(al)]++
            } else {
                if (l > maxRight) maxRight = l
                rightBins[binIndex(l)]++
            }

            if (abs(l) >= cornerThresholdDeg) {
                cornerLeanSum += abs(l)
                cornerSampleCount++
            }
            if (s.speedOk && s.speedMs > maxSpeed) maxSpeed = s.speedMs
            if (s.speedOk && s.speedMs > 0.5f) {
                speedSum += s.speedMs
                speedCount++
            }
            if (s.gLon > maxAccelG) maxAccelG = s.gLon
            if (-s.gLon > maxBrakeG) maxBrakeG = -s.gLon
            val absGLat = abs(s.gLat)
            if (absGLat > maxLatG) maxLatG = absGLat
            if (s.pitchDeg > maxWheelie) maxWheelie = s.pitchDeg
        }

        return RideSummary(
            id = id,
            name = name,
            startedAtMs = startedAtMs,
            durationMs = durationMs,
            distanceMeters = distanceMeters,
            maxLeftDeg = maxLeft,
            maxRightDeg = maxRight,
            avgCornerLeanDeg = if (cornerSampleCount > 0) (cornerLeanSum / cornerSampleCount).toFloat() else 0f,
            leftCorners = corners.leftCount,
            rightCorners = corners.rightCount,
            maxSpeedMs = maxSpeed,
            avgSpeedMs = if (speedCount > 0) (speedSum / speedCount).toFloat() else 0f,
            maxAccelG = maxAccelG,
            maxBrakeG = maxBrakeG,
            maxLatG = maxLatG,
            maxWheelieDeg = maxWheelie,
            isSample = isSample,
            leftBins = leftBins.toList(),
            rightBins = rightBins.toList(),
            cornerThresholdDeg = cornerThresholdDeg,
            hasAbsoluteTime = hasAbsoluteTime
        )
    }

    fun saveImportedRide(data: ImportedRide, preferredThreshold: Float): RideRecord {
        var distance = 0.0
        for (i in 1 until data.samples.size) distance += RideClock.distanceStep(data.samples[i - 1], data.samples[i])
        val summary = buildSummaryFromSamples(
            name = "Import • " + data.name + if (data.startedAtMs == null) " (ohne UTC)" else "",
            startedAtMs = data.startedAtMs ?: System.currentTimeMillis(),
            distanceMeters = data.distanceM ?: distance,
            samples = data.samples,
            cornerThresholdDeg = data.thresholdDeg ?: preferredThreshold,
            isSample = data.isSample,
            activeDurationMs = data.durationMs ?: RideAnalysis.activeDuration(data.samples),
            hasAbsoluteTime = data.startedAtMs != null
        )
        saveRide(summary, data.samples)
        return RideRecord(summary, data.samples)
    }

    fun createSampleRide(variant: Int = 0): RideRecord {
        val samples = ArrayList<TelemetrySample>(600)
        var lat = 47.9820 + variant * 0.012
        var lon = 8.7650 + variant * 0.018
        var heading = 0.65
        var dist = 0.0
        val startMs = System.currentTimeMillis() - 1000L * 60 * 60 * (20 + variant * 24)

        for (i in 0 until 600) {
            val tMs = i * 200L
            val sec = tMs / 1000.0
            val lean = (when {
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
            } + (sin(sec * 7.4) * 0.45).toFloat()) * if (variant == 0) 1f else 0.73f

            val speedKmh = ((78f + 26f * cos(sec * 0.25) - abs(lean) * 0.35f).toFloat() * if (variant == 0) 1f else 0.84f).coerceIn(40f, 128f)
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
            id = if (variant == 0) "sample_hegau_pass" else "sample_hegau_flow",
            name = if (variant == 0) "Demo • Passkurven" else "Demo • Landstraße",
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
        .put("cornerThresholdDeg", s.cornerThresholdDeg.toDouble())
        .put("hasAbsoluteTime", s.hasAbsoluteTime)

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
            isSample = o.optBoolean("isSample", false) || o.optString("name", "").startsWith("Demo-Fahrt"),
            leftBins = readBins("leftBins"),
            rightBins = readBins("rightBins"),
            cornerThresholdDeg = o.optDouble("cornerThresholdDeg", 15.0).toFloat().coerceIn(8f, 60f),
            hasAbsoluteTime = o.optBoolean("hasAbsoluteTime", true)
        )
    }

    private fun round1(v: Double): Double = if (v.isFinite()) kotlin.math.round(v * 10.0) / 10.0 else 0.0
    private fun round2(v: Float): Double = if (v.isFinite()) kotlin.math.round(v * 100.0) / 100.0 else 0.0
}
