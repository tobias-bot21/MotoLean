package de.motolean.pro.analysis

import de.motolean.pro.model.TelemetrySample
import de.motolean.pro.model.SpeedUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

object VideoTelemetry {
    /** Positive offset means the video began after the ride began. */
    fun sampleAtVideo(samples: List<TelemetrySample>, videoMs: Long, offsetMs: Long): TelemetrySample? =
        RideAnalysis.sampleAt(samples, videoMs + offsetMs)

    fun leanLabel(sample: TelemetrySample): String =
        String.format(Locale.US, "%s %.1f°", if (sample.leanDeg < 0f) "L" else if (sample.leanDeg > 0f) "R" else "–", abs(sample.leanDeg))

    /** Subtitles are editor-friendly text; video is never uploaded or modified. */
    fun writeSrt(out: Appendable, samples: List<TelemetrySample>, offsetMs: Long, videoDurationMs: Long, unit: SpeedUnit): Int {
        if (samples.isEmpty()) return 0
        val start = (samples.first().tMs - offsetMs).coerceAtLeast(0L)
        val end = min(videoDurationMs.coerceAtLeast(0L), (samples.last().tMs - offsetMs).coerceAtLeast(0L))
        if (end <= start) return 0
        var cue = 1
        // At most a one-second interval; merge time gaps by emitting no cue.
        var time = start
        while (time < end) {
            val next = (time + 1000L).coerceAtMost(end)
            val s = sampleAtVideo(samples, time + (next - time) / 2L, offsetMs)
            if (s != null) {
                val speed = RideAnalysis.speedOrNull(s)?.let {
                    String.format(Locale.US, "%.0f %s", it * unit.factorFromMs, unit.label)
                } ?: "GPS –"
                out.append(cue++.toString()).append('\n')
                out.append(srtTime(time)).append(" --> ").append(srtTime(next)).append('\n')
                out.append("MotoLean | ").append(leanLabel(s)).append(" | ").append(speed).append('\n')
                out.append(String.format(Locale.US, "G %.2f", hypot(s.gLat, s.gLon))).append("\n\n")
            }
            time = next
        }
        return cue - 1
    }

    private fun srtTime(ms: Long): String = String.format(Locale.US, "%02d:%02d:%02d,%03d",
        ms / 3_600_000, (ms / 60_000) % 60, (ms / 1000) % 60, ms % 1000)
}
