package com.zerotext.app.target

import com.zerotext.app.scene.Vec

/**
 * Whether a set of four corners can actually be a laptop screen.
 *
 * The model reports the corners, and it sometimes reports nonsense: a hairline across the frame, a
 * bowtie with the corners crossed over, or a quad that sits entirely outside the picture. Adopting
 * one of those makes the overlay disappear or land in the wrong place, and the learner reads that
 * as the app being broken. Refusing it keeps the last good screen instead, and the model gets told
 * to try again.
 *
 * Pure geometry on normalised frame coordinates, so the rule is tested off device.
 */
object ScreenQuad {

    /**
     * A screen smaller than this share of the frame is not a screen the learner is reading.
     * Kept low on purpose: the demo case is a phone propped at the far end of a desk, where the
     * laptop can be a fifth of the frame across. A hairline is an order of magnitude below this.
     */
    const val MIN_AREA_FRACTION = 0.03f

    /** Shoelace area of the quad, in frame-fraction units, always positive. */
    fun area(corners: List<Vec>): Float {
        if (corners.size != 4) return 0f
        var sum = 0f
        for (i in 0 until 4) {
            val a = corners[i]
            val b = corners[(i + 1) % 4]
            sum += a.x * b.y - b.x * a.y
        }
        return kotlin.math.abs(sum) / 2f
    }

    /** True when the corners can be a screen the app should hold on to. */
    fun isPlausible(corners: List<Vec>): Boolean {
        if (corners.size != 4) return false
        if (corners.any { !it.x.isFinite() || !it.y.isFinite() }) return false
        if (area(corners) < MIN_AREA_FRACTION) return false
        if (isSelfIntersecting(corners)) return false
        return overlapsFrame(corners)
    }

    /** A quad whose edges cross is a bowtie, not a screen: the order of the corners is wrong. */
    private fun isSelfIntersecting(corners: List<Vec>): Boolean {
        val edges = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0)
        for (i in edges.indices) {
            for (j in i + 1 until edges.size) {
                if (j == i + 1 || (i == 0 && j == 3)) continue
                if (segmentsCross(corners[edges[i].first], corners[edges[i].second],
                        corners[edges[j].first], corners[edges[j].second])) {
                    return true
                }
            }
        }
        return false
    }

    private fun segmentsCross(a: Vec, b: Vec, c: Vec, d: Vec): Boolean {
        fun cross(o: Vec, p: Vec, q: Vec): Float = (p.x - o.x) * (q.y - o.y) - (p.y - o.y) * (q.x - o.x)
        val d1 = cross(c, d, a)
        val d2 = cross(c, d, b)
        val d3 = cross(a, b, c)
        val d4 = cross(a, b, d)
        return ((d1 > 0f && d2 < 0f) || (d1 < 0f && d2 > 0f)) &&
            ((d3 > 0f && d4 < 0f) || (d3 < 0f && d4 > 0f))
    }

    /** At least one corner, or the centre of the quad, has to be somewhere in the picture. */
    private fun overlapsFrame(corners: List<Vec>): Boolean {
        val inside = { v: Vec -> v.x in -0.05f..1.05f && v.y in -0.05f..1.05f }
        if (corners.any(inside)) return true
        val cx = corners.sumOf { it.x.toDouble() }.toFloat() / 4f
        val cy = corners.sumOf { it.y.toDouble() }.toFloat() / 4f
        return cx in 0f..1f && cy in 0f..1f
    }
}
