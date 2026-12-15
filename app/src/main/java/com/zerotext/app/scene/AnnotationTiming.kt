package com.zerotext.app.scene

/**
 * How a mark arrives and leaves, as plain numbers so it can be tested off device.
 *
 * A mark blooms in over [ENTER_MS] and fades out over [GHOST_MS] once it is no longer wanted.
 * Both take an age in milliseconds measured on the same clock the mark was stamped with; mixing
 * clocks here is what makes marks invisible, so the maths is kept where a test can see it.
 */
object AnnotationTiming {

    const val ENTER_MS = 280f
    const val GHOST_MS = 240f

    /** 0 when the mark has just been stamped, 1 once it has finished arriving. */
    fun enterFactor(ageMs: Float): Float {
        if (ageMs <= 0f) return 0f
        val x = (ageMs / ENTER_MS).coerceIn(0f, 1f)
        val p = 1f - x
        return 1f - p * p * p
    }

    /** 1 while the mark is live, falling to 0 [GHOST_MS] after it was dropped. */
    fun fadeFactor(ageSinceLeftMs: Float): Float {
        if (ageSinceLeftMs <= 0f) return 1f
        return (1f - ageSinceLeftMs / GHOST_MS).coerceIn(0f, 1f)
    }
}
