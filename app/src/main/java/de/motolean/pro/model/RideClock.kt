package de.motolean.pro.model

/**
 * Monotonic recording time. The sample timeline preserves real gaps for video
 * synchronization; active duration separately excludes pauses.
 */
class RideClock(private val startElapsedMs: Long) {
    private var pausedAt: Long? = null
    private var totalPausedMs = 0L

    fun sampleTime(nowMs: Long): Long = (nowMs - startElapsedMs).coerceAtLeast(0L)

    fun activeTime(nowMs: Long): Long =
        ((pausedAt ?: nowMs) - startElapsedMs - totalPausedMs).coerceAtLeast(0L)

    fun pause(nowMs: Long) {
        if (pausedAt == null) pausedAt = nowMs
    }

    fun resume(nowMs: Long) {
        pausedAt?.let { totalPausedMs += (nowMs - it).coerceAtLeast(0L) }
        pausedAt = null
    }

    companion object {
        /** Integrate Doppler speed only across adjacent valid, unpaused samples. */
        fun distanceStep(previous: TelemetrySample?, current: TelemetrySample): Double {
            if (previous == null || !previous.speedOk || !current.speedOk) return 0.0
            val dt = current.tMs - previous.tMs
            if (dt !in 1L..1000L) return 0.0
            if (!previous.speedMs.isFinite() || !current.speedMs.isFinite()) return 0.0
            val a = previous.speedMs.coerceAtLeast(0f).let { if (it < 0.5f) 0f else it }
            val b = current.speedMs.coerceAtLeast(0f).let { if (it < 0.5f) 0f else it }
            return (a + b) * 0.5 * dt / 1000.0
        }
    }
}
