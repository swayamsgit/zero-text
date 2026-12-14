package com.zerotext.app.tracking

/** One of the 21 MediaPipe hand landmarks, normalised to the image (0..1). */
data class Landmark(val x: Float, val y: Float, val z: Float)

/** Which physical hand a caller wants to anchor to. */
enum class Side { EITHER, LEFT, RIGHT }

data class Hand(
    val handedness: String,
    val score: Float,
    val landmarks: List<Landmark>
) {
    fun at(index: Int): Landmark? = landmarks.getOrNull(index)

    /** Landmarks are already in upright image space; distance is in normalised units. */
    fun distance(a: Int, b: Int): Float {
        val p = at(a) ?: return Float.NaN
        val q = at(b) ?: return Float.NaN
        val dx = p.x - q.x
        val dy = p.y - q.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    companion object {
        const val COUNT = 21
        const val WRIST = 0
        const val THUMB_TIP = 4
        const val INDEX_MCP = 5
        const val INDEX_PIP = 6
        const val INDEX_TIP = 8
        const val MIDDLE_MCP = 9
        const val MIDDLE_TIP = 12
        const val RING_TIP = 16
        const val PINKY_TIP = 20
    }
}

/**
 * A single tracking result. [imageWidth]/[imageHeight] describe the upright frame the
 * landmarks were computed on, which is what the overlay maths needs to line up.
 */
data class HandFrame(
    val hands: List<Hand>,
    val timestampMs: Long,
    val imageWidth: Int,
    val imageHeight: Int
) {
    val handCount: Int get() = hands.size
    val hasHands: Boolean get() = hands.isNotEmpty()

    fun primary(): Hand? = hands.maxByOrNull { it.score }

    fun hand(side: Side): Hand? = when (side) {
        Side.EITHER -> primary()
        Side.LEFT -> hands.firstOrNull { it.handedness.equals("Left", ignoreCase = true) } ?: primary()
        Side.RIGHT -> hands.firstOrNull { it.handedness.equals("Right", ignoreCase = true) } ?: primary()
    }

    fun isEmpty(): Boolean = hands.isEmpty()

    companion object {
        fun empty(timestampMs: Long = 0L, w: Int = 0, h: Int = 0) = HandFrame(emptyList(), timestampMs, w, h)
    }
}
