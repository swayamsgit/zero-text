package com.zerotext.app.target

/**
 * Decides whether what the camera sees has stopped moving.
 *
 * Typing changes a handful of pixels at a time, so a frame-to-frame mean difference above a
 * small threshold means "still working". The tracker holds the last change time, and the
 * interruption policy reads it. Deliberately simple and dependency-free so it can be tested
 * off device with synthetic frames.
 */
class FrameStability(
    private val threshold: Float = 0.012f,
    private val initialChangeAtMs: Long = 0L
) {

    private var previous: ByteArray? = null
    private var lastChangeAtMs: Long = initialChangeAtMs

    /** @return true when this frame differs enough from the last one to count as a change. */
    fun observe(luma: ByteArray, nowMs: Long): Boolean {
        val before = previous
        previous = luma.copyOf()
        if (before == null || before.size != luma.size) return false
        val difference = meanAbsDiff(before, luma)
        if (difference > threshold) {
            lastChangeAtMs = nowMs
            return true
        }
        return false
    }

    fun lastChangeAtMs(): Long = lastChangeAtMs

    fun reset(nowMs: Long) {
        previous = null
        lastChangeAtMs = nowMs
    }

    companion object {
        /** Mean absolute difference of two same-sized luma buffers, in 0..1. */
        fun meanAbsDiff(a: ByteArray, b: ByteArray): Float {
            if (a.isEmpty() || a.size != b.size) return 0f
            var total = 0L
            for (i in a.indices) {
                total += kotlin.math.abs(a[i].toInt() - b[i].toInt())
            }
            return (total.toFloat() / a.size) / 255f
        }
    }
}
