package com.zerotext.app.target

import com.zerotext.app.scene.ViewGeometry
import com.zerotext.app.scene.ScreenTargetLike
import com.zerotext.app.scene.Vec

/**
 * The thing the overlay is glued to: the four corners of the laptop screen, in normalised
 * image coordinates, plus the code region inside that screen.
 *
 * @param corners clockwise from the top-left of the screen as the user sees it, normalised to
 *                the camera frame.
 * @param codeTop where the code block starts inside the screen, 0..1 down the screen.
 * @param codeBottom where the code block ends inside the screen, 0..1 down the screen.
 * @param lineCount how many lines the model can see in that block.
 */
data class ScreenTarget(
    val corners: List<Vec>,
    val confidence: Float = 0f,
    val codeTop: Float = 0.12f,
    val codeBottom: Float = 0.92f,
    override val lineCount: Int = 40,
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    /** True when the code area is dark, so marks are drawn in paper instead of ink. */
    val darkSurface: Boolean = true,
    val observedAtMs: Long = 0L
) : ScreenTargetLike {
    val valid: Boolean
        get() = corners.size == 4 && confidence >= MIN_CONFIDENCE

    /** Maps screen-plane coordinates (u across, v down, both 0..1) to view pixels. */
    fun toView(u: Float, v: Float, geometry: ViewGeometry): Vec? {
        if (!valid || !geometry.usable) return null
        val quad = FloatArray(8)
        for (i in 0 until 4) {
            val point = geometry.imageToView(corners[i].x, corners[i].y)
            quad[i * 2] = point.x
            quad[i * 2 + 1] = point.y
        }
        val homography = Homography.fromUnitSquare(quad) ?: return null
        val mapped = homography.map(u.coerceIn(-0.2f, 1.2f), v.coerceIn(-0.2f, 1.2f))
        return Vec(mapped.x, mapped.y)
    }

    /** Vertical position of a code line, as a fraction down the screen. */
    override fun lineV(lineIndex: Int): Float {
        val count = lineCount.coerceAtLeast(1)
        val clamped = lineIndex.coerceIn(0, count - 1)
        val fraction = (clamped + 0.5f) / count
        return codeTop + (codeBottom - codeTop) * fraction
    }

    /**
     * Position from a fraction inside the code block (0 at the top line, 1 at the bottom), for
     * models that can point at the line rather than count it. Clamped to the block, so a bad
     * number lands at an edge instead of in the toolbar.
     */
    fun lineVFromFraction(fraction: Float): Float {
        val clamped = fraction.coerceIn(0f, 1f)
        return codeTop + (codeBottom - codeTop) * clamped
    }

    /** Convenience: the two ends of an underline under a line. */
    fun underline(lineIndex: Int, startU: Float = 0.06f, endU: Float = 0.9f): Pair<Vec, Vec>? {
        if (!valid) return null
        val v = lineV(lineIndex)
        return Vec(startU, v) to Vec(endU, v)
    }

    companion object {
        const val MIN_CONFIDENCE = 0.35f
    }
}
