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
    private val initialChangeAtMs: Long = 0L,
    /** Share of pixels that must change a lot before the frame counts as moving. */
    private val pixelFractionThreshold: Float = 0.0015f,
    /** How much a single pixel must change, in levels out of 255, to count as changed. */
    private val pixelLevel: Int = 10
) {

    private var previous: ByteArray? = null
    private var lastChangeAtMs: Long = initialChangeAtMs

    /** @return true when this frame differs enough from the last one to count as a change. */
    fun observe(luma: ByteArray, nowMs: Long): Boolean {
        val before = previous
        previous = luma.copyOf()
        if (before == null || before.size != luma.size) return false
        // Two signals, because typing and camera drift look nothing alike. A mean difference
        // catches the whole picture shifting; a typed character moves a handful of pixels a lot
        // and barely moves the mean at all, which is why the app used to speak while he typed.
        val difference = meanAbsDiff(before, luma)
        val moved = difference > threshold ||
            changedFraction(before, luma, pixelLevel) > pixelFractionThreshold
        if (moved) {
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
        /** Share of pixels that changed by more than [level] levels, in 0..1. */
        fun changedFraction(a: ByteArray, b: ByteArray, level: Int = 10): Float {
            if (a.isEmpty() || a.size != b.size) return 0f
            var changed = 0
            for (i in a.indices) {
                if (kotlin.math.abs(a[i].toInt() - b[i].toInt()) > level) changed++
            }
            return changed.toFloat() / a.size
        }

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
