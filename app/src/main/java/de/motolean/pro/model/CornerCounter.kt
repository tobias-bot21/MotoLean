package de.motolean.pro.model

/** Signed hysteresis with neutral-band reset and gap handling. */
class CornerCounter(private val enterThreshold: Float) {
    private val exitThreshold = (enterThreshold * 0.55f).coerceAtLeast(5f)
    private var side = 0
    private var lastTime: Long? = null
    var leftCount = 0
        private set
    var rightCount = 0
        private set

    fun add(lean: Float, tMs: Long) {
        lastTime?.let { if (tMs - it !in 1L..1000L) side = 0 }
        lastTime = tMs
        if (!lean.isFinite()) { side = 0; return }
        if (side == -1 && lean > -exitThreshold || side == 1 && lean < exitThreshold) side = 0
        if (side == 0) {
            if (lean <= -enterThreshold) { leftCount++; side = -1 }
            else if (lean >= enterThreshold) { rightCount++; side = 1 }
        }
    }
}
