package com.zerotext.app.vision

import com.zerotext.app.scene.Vec

/**
 * Brightness of the screen itself, not of the room around it.
 *
 * The whole-frame average answers the wrong question. A bright editor on a desk in a dark room
 * averages dark, so the overlay would pick pale ink and draw white on white paper. What matters
 * is the paper, so this samples the pixels inside the screen quad and ignores everything else.
 *
 * Pure functions over a luma buffer, so the rule can be tested off device with synthetic frames.
 */
object QuadLuma {

    /** Returned when no pixel of the buffer falls inside the quad. */
    const val NO_SAMPLES = -1f

    /** Mean brightness 0..1 of the pixels inside [quad], or [NO_SAMPLES] when nothing lands inside. */
    fun meanInside(luma: ByteArray, width: Int, height: Int, quad: List<Vec>): Float {
        if (width <= 0 || height <= 0) return NO_SAMPLES
        if (luma.size < width * height) return NO_SAMPLES
        if (quad.size != 4) return NO_SAMPLES
        val xs = FloatArray(4) { quad[it].x * width }
        val ys = FloatArray(4) { quad[it].y * height }
        var total = 0L
        var count = 0
        for (row in 0 until height) {
            val cy = row + 0.5f
            val rowStart = row * width
            for (col in 0 until width) {
                if (!inside(col + 0.5f, cy, xs, ys)) continue
                total += (luma[rowStart + col].toInt() and 0xFF)
                count++
            }
        }
        if (count == 0) return NO_SAMPLES
        return (total.toFloat() / count) / 255f
    }

    /** Convex-quad containment: the point sits on the same side of all four edges. */
    private fun inside(x: Float, y: Float, xs: FloatArray, ys: FloatArray): Boolean {
        var positive = false
        var negative = false
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val cross = (xs[j] - xs[i]) * (y - ys[i]) - (ys[j] - ys[i]) * (x - xs[i])
            if (cross > 0f) positive = true
            if (cross < 0f) negative = true
            if (positive && negative) return false
        }
        return true
    }
}
