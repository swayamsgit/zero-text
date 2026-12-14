package com.zerotext.app

import com.zerotext.app.scene.ViewGeometry
import com.zerotext.app.scene.Vec
import com.zerotext.app.target.ScreenTarget
import com.zerotext.app.target.TargetTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTargetTest {

    private fun target(confidence: Float = 0.9f, lineCount: Int = 4) = ScreenTarget(
        corners = listOf(
            Vec(0f, 0f), Vec(1f, 0f), Vec(1f, 1f), Vec(0f, 1f)
        ),
        confidence = confidence,
        codeTop = 0.2f,
        codeBottom = 0.8f,
        lineCount = lineCount,
        imageWidth = 1000,
        imageHeight = 1000
    )

    @Test
    fun `line positions spread evenly through the code block`() {
        val target = target()
        assertEquals(0.275f, target.lineV(0), 0.001f)
        assertEquals(0.725f, target.lineV(3), 0.001f)
    }

    @Test
    fun `line index is clamped to the visible block`() {
        val target = target()
        assertEquals(target.lineV(0), target.lineV(-5), 0.001f)
        assertEquals(target.lineV(3), target.lineV(99), 0.001f)
    }

    @Test
    fun `screen coordinates map into the view`() {
        val geometry = ViewGeometry(1000f, 1000f, 1000, 1000)
        val point = target().toView(0.5f, 0.5f, geometry)
        assertNotNull(point)
        assertEquals(500f, point!!.x, 0.5f)
        assertEquals(500f, point.y, 0.5f)
    }

    @Test
    fun `a low confidence screen is not used`() {
        val low = target(confidence = 0.1f)
        assertFalse(low.valid)
        assertNull(low.toView(0.5f, 0.5f, ViewGeometry(1000f, 1000f, 1000, 1000)))
    }

    @Test
    fun `an underline has two ends on the same line`() {
        val ends = target().underline(2)
        assertNotNull(ends)
        assertEquals(ends!!.first.y, ends.second.y, 0.0001f)
        assertTrue(ends.second.x > ends.first.x)
    }

    @Test
    fun `tracker holds the last target between observations`() {
        val tracker = TargetTracker(smoothing = 0.5f, maxAgeMs = 2_000)
        tracker.observe(target(), 1_000)
        assertNotNull(tracker.current(1_500))
        assertNull(tracker.current(5_000))
    }

    @Test
    fun `tracker blends a new observation instead of snapping`() {
        val tracker = TargetTracker(smoothing = 0.5f, maxAgeMs = 10_000)
        tracker.observe(target(), 1_000)
        val moved = ScreenTarget(
            corners = listOf(Vec(0.2f, 0f), Vec(1f, 0f), Vec(1f, 1f), Vec(0.2f, 1f)),
            confidence = 0.9f
        )
        val blended = tracker.observe(moved, 1_200)
        assertNotNull(blended)
        assertEquals(0.1f, blended!!.corners[0].x, 0.001f)
    }

    @Test
    fun `tracker ignores an invalid observation`() {
        val tracker = TargetTracker()
        tracker.observe(target(), 1_000)
        tracker.observe(target(confidence = 0f), 1_100)
        assertNotNull(tracker.current(1_200))
    }
}
