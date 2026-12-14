package com.zerotext.app.scene

/**
 * Maps normalised image coordinates (what MediaPipe reports) to view coordinates
 * (what the overlay draws in), for a preview that fills the view and crops the excess.
 */
data class ViewGeometry(
    val viewWidth: Float,
    val viewHeight: Float,
    val imageWidth: Int,
    val imageHeight: Int,
    val mirrored: Boolean = false
) {
    val usable: Boolean
        get() = viewWidth > 0f && viewHeight > 0f && imageWidth > 0 && imageHeight > 0

    fun imageToView(nx: Float, ny: Float): Vec {
        if (!usable) return Vec(0f, 0f)
        val scale = maxOf(viewWidth / imageWidth, viewHeight / imageHeight)
        val scaledWidth = imageWidth * scale
        val scaledHeight = imageHeight * scale
        val offsetX = (viewWidth - scaledWidth) / 2f
        val offsetY = (viewHeight - scaledHeight) / 2f
        val mx = if (mirrored) 1f - nx else nx
        return Vec(mx * scaledWidth + offsetX, ny * scaledHeight + offsetY)
    }
}
