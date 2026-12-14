package com.zerotext.app.target

/**
 * Projective map from the unit square to a quadrilateral: the maths that lets a drawing
 * stay glued to a laptop screen as the camera moves.
 *
 * Corner order is fixed and matches how a screen is reported: index 0 is the top-left of
 * the screen as the user sees it, then clockwise (top-right, bottom-right, bottom-left).
 * Because the quad is what is actually seen, the map absorbs perspective, so a line that is
 * trapezoidal on the camera image still lands as a straight line in screen coordinates.
 */
class Homography private constructor(
    private val a11: Float,
    private val a12: Float,
    private val a13: Float,
    private val a21: Float,
    private val a22: Float,
    private val a23: Float,
    private val a31: Float,
    private val a32: Float
) {

    /** Maps unit-square coordinates (u, v) to view pixels. */
    fun map(u: Float, v: Float): Vec2 {
        val denominator = a13 * u + a23 * v + 1f
        if (kotlin.math.abs(denominator) < 1e-6f) return Vec2(0f, 0f)
        val x = (a11 * u + a21 * v + a31) / denominator
        val y = (a12 * u + a22 * v + a32) / denominator
        return Vec2(x, y)
    }

    companion object {
        /**
         * @param quad eight floats: x0,y0, x1,y1, x2,y2, x3,y3 in view pixels, clockwise from top-left.
         * @return null when the quad is degenerate (a line, a point, or a mirrored sliver), because
         *         drawing from a degenerate map would put the overlay in a random place.
         */
        fun fromUnitSquare(quad: FloatArray): Homography? {
            if (quad.size != 8) return null
            val x0 = quad[0]; val y0 = quad[1]
            val x1 = quad[2]; val y1 = quad[3]
            val x2 = quad[4]; val y2 = quad[5]
            val x3 = quad[6]; val y3 = quad[7]

            if (!looksLikeQuad(x0, y0, x1, y1, x2, y2, x3, y3)) return null

            val dx1 = x1 - x2
            val dx2 = x3 - x2
            val dx3 = x0 - x1 + x2 - x3
            val dy1 = y1 - y2
            val dy2 = y3 - y2
            val dy3 = y0 - y1 + y2 - y3

            if (kotlin.math.abs(dx3) < 1e-5f && kotlin.math.abs(dy3) < 1e-5f) {
                // Parallelogram: the map is affine and the projective terms vanish.
                return Homography(
                    a11 = x1 - x0,
                    a12 = y1 - y0,
                    a13 = 0f,
                    a21 = x2 - x1,
                    a22 = y2 - y1,
                    a23 = 0f,
                    a31 = x0,
                    a32 = y0
                )
            }

            val denominator = dx1 * dy2 - dx2 * dy1
            if (kotlin.math.abs(denominator) < 1e-5f) return null

            val g = (dx3 * dy2 - dx2 * dy3) / denominator
            val h = (dx1 * dy3 - dx3 * dy1) / denominator

            return Homography(
                a11 = x1 - x0 + g * x1,
                a12 = y1 - y0 + g * y1,
                a13 = g,
                a21 = x3 - x0 + h * x3,
                a22 = y3 - y0 + h * y3,
                a23 = h,
                a31 = x0,
                a32 = y0
            )
        }

        /** Rejects quads that cannot be a screen seen from the front-ish. */
        private fun looksLikeQuad(
            x0: Float, y0: Float, x1: Float, y1: Float,
            x2: Float, y2: Float, x3: Float, y3: Float
        ): Boolean {
            val area = kotlin.math.abs(
                (x0 * y1 - x1 * y0) + (x1 * y2 - x2 * y1) +
                    (x2 * y3 - x3 * y2) + (x3 * y0 - x0 * y3)
            ) / 2f
            if (area < MIN_AREA_PX) return false
            // Opposite corners must be far apart: a collapsed quad is not a screen.
            val diagonalA = kotlin.math.hypot(x2 - x0, y2 - y0)
            val diagonalB = kotlin.math.hypot(x3 - x1, y3 - y1)
            return diagonalA > MIN_DIAGONAL_PX && diagonalB > MIN_DIAGONAL_PX
        }

        private const val MIN_AREA_PX = 4_000f
        private const val MIN_DIAGONAL_PX = 120f
    }
}

data class Vec2(val x: Float, val y: Float)
