package de.motolean.pro.analysis

import de.motolean.pro.model.TelemetrySample
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

data class CornerDetail(
    val startIndex: Int,
    val endIndex: Int,
    val peakIndex: Int,
    val right: Boolean,
    val meanLeanDeg: Float,
    val maxLateralG: Float,
    val durationMs: Long
)

data class RoutePoint(val sampleIndex: Int, val eastM: Double, val northM: Double, val leanDeg: Float, val connect: Boolean)
data class RouteGeometry(val points: List<RoutePoint>, val minEast: Double, val maxEast: Double, val minNorth: Double, val maxNorth: Double) {
    val widthM: Double get() = (maxEast - minEast).coerceAtLeast(1.0)
    val heightM: Double get() = (maxNorth - minNorth).coerceAtLeast(1.0)
}

/** Pure data analysis, independent of Android and the rendering layers. */
object RideAnalysis {
    const val GAP_MS = 1000L
    private const val EARTH_RADIUS_M = 6_371_008.8
    private const val DEG_RAD = PI / 180.0

    fun validPosition(s: TelemetrySample): Boolean =
        s.gpsOk && s.lat in -90.0..90.0 && s.lon in -180.0..180.0

    /** Same signed hysteresis as the recording statistics. Split across missing time. */
    fun corners(samples: List<TelemetrySample>, thresholdDeg: Float): List<CornerDetail> {
        val enter = thresholdDeg.coerceIn(8f, 60f)
        val exit = (enter * 0.55f).coerceAtLeast(5f)
        val result = ArrayList<CornerDetail>()
        var side = 0
        var start = 0
        var end = 0
        var peak = 0
        var sum = 0.0
        var count = 0
        var maxG = 0f
        fun finish() {
            if (side == 0) return
            result.add(CornerDetail(start, end, peak, side > 0, (sum / count.coerceAtLeast(1)).toFloat(), maxG,
                (samples[end].tMs - samples[start].tMs).coerceAtLeast(0L)))
            side = 0
        }
        samples.forEachIndexed { index, s ->
            val gap = index > 0 && s.tMs - samples[index - 1].tMs !in 1L..GAP_MS
            val lean = s.leanDeg
            if (gap || !lean.isFinite() || (side > 0 && lean < exit) || (side < 0 && lean > -exit)) finish()
            if (!lean.isFinite()) return@forEachIndexed
            if (side == 0) {
                if (lean >= enter || lean <= -enter) {
                    side = if (lean > 0) 1 else -1
                    start = index
                    peak = index
                    sum = 0.0
                    count = 0
                    maxG = 0f
                } else return@forEachIndexed
            }
            end = index
            if (abs(lean) > abs(samples[peak].leanDeg)) peak = index
            sum += abs(lean)
            count++
            if (s.gLat.isFinite()) maxG = max(maxG, abs(s.gLat))
        }
        finish()
        return result
    }

    /**
     * Local metric north-up projection for motorcycle-distance routes (not a road map).
     * Longitude is unwrapped while walking the trace, so crossing ±180° is continuous.
     * Each bucket preserves its extrema and end points; segments never cross GPS gaps.
     */
    fun route(samples: List<TelemetrySample>, targetPoints: Int = 2400): RouteGeometry? {
        val first = samples.firstOrNull(::validPosition) ?: return null
        val scale = EARTH_RADIUS_M * DEG_RAD
        val eastScale = scale * cos(first.lat * DEG_RAD).coerceAtLeast(0.000001)
        val stride = (samples.size / targetPoints.coerceAtLeast(16)).coerceAtLeast(1)
        val result = ArrayList<RoutePoint>()
        val bucket = ArrayList<RoutePoint>(stride.coerceAtMost(1024))
        var previous: RoutePoint? = null
        var prevTime = 0L
        var lastLon = first.lon
        var unwrappedLon = 0.0
        var minE = Double.POSITIVE_INFINITY
        var maxE = Double.NEGATIVE_INFINITY
        var minN = Double.POSITIVE_INFINITY
        var maxN = Double.NEGATIVE_INFINITY

        fun flush() {
            if (bucket.isEmpty()) return
            val low = bucket.indices.minByOrNull { bucket[it].leanDeg } ?: 0
            val high = bucket.indices.maxByOrNull { bucket[it].leanDeg } ?: 0
            listOf(0, low, high, bucket.lastIndex).distinct().sorted().forEach { result.add(bucket[it]) }
            bucket.clear()
        }

        samples.forEachIndexed { index, s ->
            if (!validPosition(s)) {
                flush()
                previous = null
                return@forEachIndexed
            }
            var deltaLon = s.lon - lastLon
            if (deltaLon > 180.0) deltaLon -= 360.0
            if (deltaLon < -180.0) deltaLon += 360.0
            unwrappedLon += deltaLon
            lastLon = s.lon
            val e = unwrappedLon * eastScale
            val n = (s.lat - first.lat) * scale
            val prev = previous
            val dt = s.tMs - prevTime
            val connect = prev != null && dt in 1L..GAP_MS &&
                hypot(e - prev.eastM, n - prev.northM) <= max(100.0, dt * 0.12)
            if (!connect) flush()
            val point = RoutePoint(index, e, n, s.leanDeg.takeIf { it.isFinite() } ?: 0f, connect)
            bucket.add(point)
            if (bucket.size >= stride) flush()
            previous = point
            prevTime = s.tMs
            minE = min(minE, e); maxE = max(maxE, e); minN = min(minN, n); maxN = max(maxN, n)
        }
        flush()
        return if (result.isEmpty()) null else RouteGeometry(result, minE, maxE, minN, maxN)
    }

    /** Return a nearest actual sample, but never invent data across an intentional gap. */
    fun sampleAt(samples: List<TelemetrySample>, timeMs: Long): TelemetrySample? {
        if (samples.isEmpty() || timeMs < samples.first().tMs || timeMs > samples.last().tMs) return null
        val found = samples.binarySearchBy(timeMs) { it.tMs }
        if (found >= 0) return samples[found]
        val next = -found - 1
        val a = samples[next - 1]
        val b = samples[next]
        if (b.tMs - a.tMs > GAP_MS) return null
        return if (timeMs - a.tMs <= b.tMs - timeMs) a else b
    }

    fun activeDuration(samples: List<TelemetrySample>): Long {
        var total = 0L
        for (i in 1 until samples.size) {
            val dt = samples[i].tMs - samples[i - 1].tMs
            if (dt in 1L..GAP_MS) total += dt
        }
        return total
    }

    fun speedOrNull(s: TelemetrySample): Float? = s.speedMs.takeIf { s.speedOk && it.isFinite() && it >= 0f }
}
