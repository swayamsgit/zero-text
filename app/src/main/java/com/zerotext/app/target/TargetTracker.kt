package com.zerotext.app.target

import com.zerotext.app.scene.Vec

/**
 * Holds the best current view of the screen target.
 *
 * Corner observations arrive at whatever rate the model can produce them, which is much
 * slower than the camera. Between observations the last quad is reused, and each new
 * observation is blended in rather than snapped to, so the overlay glides with the camera
 * instead of jittering on every model reply. A target older than [maxAgeMs] is reported as
 * stale, which is what makes the app stop drawing rather than draw in the wrong place.
 */
class TargetTracker(
    private val smoothing: Float = 0.4f,
    // Matches the interruption policy's freshness window. Reports arrive every 2.5 s or so, and a
    // 3 s limit made the overlay blink out between them.
    private val maxAgeMs: Long = 6_000L
) {

    @Volatile private var target: ScreenTarget? = null
    @Volatile private var observedAtMs: Long = 0L

    fun observe(observation: ScreenTarget, nowMs: Long): ScreenTarget? {
        if (!observation.valid) return target
        val previous = target
        val blended = if (previous != null && previous.valid) {
            val corners = ArrayList<Vec>(4)
            for (i in 0 until 4) {
                val before = previous.corners[i]
                val after = observation.corners[i]
                corners += Vec(
                    before.x + (after.x - before.x) * smoothing,
                    before.y + (after.y - before.y) * smoothing
                )
            }
            observation.copy(corners = corners)
        } else {
            observation
        }
        target = blended
        observedAtMs = nowMs
        return blended
    }

    fun current(nowMs: Long): ScreenTarget? {
        val current = target ?: return null
        if (nowMs - observedAtMs > maxAgeMs) return null
        return current.copy(observedAtMs = observedAtMs)
    }

    fun ageMs(nowMs: Long): Long = if (target == null) Long.MAX_VALUE else nowMs - observedAtMs

    fun hasTarget(nowMs: Long): Boolean = current(nowMs) != null

    fun clear() {
        target = null
        observedAtMs = 0L
    }
}
