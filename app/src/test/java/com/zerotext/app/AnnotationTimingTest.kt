package com.zerotext.app

import com.zerotext.app.scene.AnnotationTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The marks are stamped with wall-clock milliseconds, so the factors have to be measured on the
 * same clock. These are the numbers the renderer uses; a clock mixed up with the frame clock shows
 * up here as a negative age, and a negative age is a mark nobody ever sees.
 */
class AnnotationTimingTest {

    @Test
    fun aFreshMarkIsInvisibleThenArrives() {
        assertEquals(0f, AnnotationTiming.enterFactor(0f), 0.0001f)
        assertEquals(1f, AnnotationTiming.enterFactor(AnnotationTiming.ENTER_MS), 0.0001f)
        assertEquals(1f, AnnotationTiming.enterFactor(5_000f), 0.0001f)
    }

    @Test
    fun arrivingIsMonotonic() {
        var last = -1f
        var age = 0f
        while (age <= AnnotationTiming.ENTER_MS) {
            val f = AnnotationTiming.enterFactor(age)
            assertTrue("enter factor went backwards at " + age, f >= last)
            last = f
            age += 10f
        }
    }

    @Test
    fun aMarkFromTheFutureNeverDraws() {
        // What a frame-clock stamp against a wall-clock age looks like: a huge negative age.
        assertEquals(0f, AnnotationTiming.enterFactor(-1.7e12f), 0.0001f)
    }

    @Test
    fun aGhostFadesOut() {
        assertEquals(1f, AnnotationTiming.fadeFactor(0f), 0.0001f)
        assertEquals(0.5f, AnnotationTiming.fadeFactor(AnnotationTiming.GHOST_MS / 2f), 0.01f)
        assertEquals(0f, AnnotationTiming.fadeFactor(AnnotationTiming.GHOST_MS), 0.0001f)
        assertEquals(0f, AnnotationTiming.fadeFactor(10_000f), 0.0001f)
    }
}
