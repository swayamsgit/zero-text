package com.zerotext.app.target

import com.zerotext.app.scene.Vec

/**
 * Where the code sits in the camera frame, as a pixel rectangle.
 *
 * Stability is judged on a small buffer, and a character typed into an editor is small: on a
 * buffer that covers the whole frame it can land inside a single pixel, which is why typing went
 * unnoticed. Sampling just the screen's code area gives the same small buffer far more detail per
 * character, so a keystroke actually shows up.
 *
 * Pure geometry, tested off device.
 */
object CodeRegion {

    /** A region smaller than this share of the frame is too small to judge stillness on. */
    const val MIN_AREA_FRACTION = 0.02f

    data class Rect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
    }

    /**
     * Bounding box of the reported screen corners, in pixels, clamped to the frame.
     * @return null when there is no usable region, so the caller falls back to the whole frame.
     */
    fun rectFor(corners: List<Vec>, frameWidth: Int, frameHeight: Int): Rect? {
        if (corners.size != 4 || frameWidth <= 0 || frameHeight <= 0) return null
        val xs = corners.map { it.x * frameWidth }
        val ys = corners.map { it.y * frameHeight }
        val left = xs.min().toInt().coerceIn(0, frameWidth - 1)
        val right = xs.max().toInt().coerceIn(left + 1, frameWidth)
        val top = ys.min().toInt().coerceIn(0, frameHeight - 1)
        val bottom = ys.max().toInt().coerceIn(top + 1, frameHeight)
        val share = (right - left).toFloat() * (bottom - top) / (frameWidth.toFloat() * frameHeight)
        if (share < MIN_AREA_FRACTION) return null
        return Rect(left, top, right, bottom)
    }
}
