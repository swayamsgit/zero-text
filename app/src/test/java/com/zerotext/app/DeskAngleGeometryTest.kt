package com.zerotext.app

import com.zerotext.app.scene.ViewGeometry
import com.zerotext.app.scene.Vec
import com.zerotext.app.target.ScreenTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The demo case: a phone propped at a desk angle, looking at a laptop that is not square to it.
 * The screen is trapezoidal in the frame, sometimes half out of frame, and the marks still have
 * to land on the right line.
 */
class DeskAngleGeometryTest {

    private val view = ViewGeometry(1000f, 1000f, 1000, 1000)

    /** Top edge narrower than the bottom: a laptop seen from above and to the side. */
    private fun angledTarget(): ScreenTarget = ScreenTarget(
        corners = listOf(
            Vec(0.30f, 0.25f),
            Vec(0.70f, 0.25f),
            Vec(0.85f, 0.80f),
            Vec(0.15f, 0.80f)
        ),
        confidence = 0.9f,
        codeTop = 0.15f,
        codeBottom = 0.85f,
        lineCount = 20,
        imageWidth = 1000,
        imageHeight = 1000
    )

    @Test
    fun `the four corners of an angled screen map to the four corners of the photo`() {
        val target = angledTarget()
        val corners = listOf(
            0f to 0f,
            1f to 0f,
            1f to 1f,
            0f to 1f
        )
        for ((index, uv) in corners.withIndex()) {
            val mapped = target.toView(uv.first, uv.second, view)
            assertNotNull("corner " + index + " should map", mapped)
            assertEquals("corner " + index + " x", target.corners[index].x * 1000f, mapped!!.x, 0.6f)
            assertEquals("corner " + index + " y", target.corners[index].y * 1000f, mapped.y, 0.6f)
        }
    }

    @Test
    fun `the middle of an angled screen is the middle of the photo, not the average of the corners`() {
        val mapped = angledTarget().toView(0.5f, 0.5f, view)!!
        // The quad is symmetric left to right, so the centre column is the centre of the frame.
        assertEquals(500f, mapped.x, 1f)
        // Perspective pulls the centre line away from the arithmetic mean of the corner heights.
        val meanY = (0.25f + 0.25f + 0.80f + 0.80f) / 4f * 1000f
        assertTrue("centre y should sit above the flat average, was " + mapped.y, mapped.y < meanY)
        assertTrue("and below the top edge", mapped.y > 250f)
    }

    @Test
    fun `a line halfway down an angled screen is as wide as the screen is there`() {
        val target = angledTarget()
        val left = target.toView(0f, 0.5f, view)!!
        val right = target.toView(1f, 0.5f, view)!!
        val width = right.x - left.x
        val topWidth = 0.40f * 1000f
        val bottomWidth = 0.70f * 1000f
        assertTrue("halfway width " + width + " should be wider than the top edge", width > topWidth)
        assertTrue("halfway width " + width + " should be narrower than the bottom edge", width < bottomWidth)
    }

    @Test
    fun `lines go down the screen in order when the screen is at an angle`() {
        val target = angledTarget()
        var previous = -1f
        for (line in 0 until target.lineCount) {
            val point = target.toView(0.5f, target.lineV(line), view)!!
            assertTrue("line " + line + " should be below line " + (line - 1), point.y > previous)
            previous = point.y
        }
    }

    @Test
    fun `a screen half out of frame still places marks on the visible part`() {
        // The left edge of the laptop is off the left side of the camera frame.
        val target = ScreenTarget(
            corners = listOf(
                Vec(-0.15f, 0.10f),
                Vec(0.85f, 0.15f),
                Vec(0.90f, 0.90f),
                Vec(-0.10f, 0.85f)
            ),
            confidence = 0.9f,
            codeTop = 0.15f,
            codeBottom = 0.85f,
            lineCount = 20,
            imageWidth = 1000,
            imageHeight = 1000
        )
        assertTrue(target.valid)
        val middle = target.toView(0.5f, 0.5f, view)
        assertNotNull(middle)
        assertTrue("the middle of the visible screen should be on screen, was " + middle, middle!!.x in 0f..1000f)
        assertTrue(middle.y in 0f..1000f)
        // The far left of the screen is genuinely off frame, so a mark there is off frame too.
        val left = target.toView(0.02f, 0.5f, view)!!
        assertTrue("the off-frame edge stays off frame rather than jumping to the centre", left.x < 200f)
    }

    @Test
    fun `a screen seen almost edge on is refused instead of drawn somewhere random`() {
        val sliver = ScreenTarget(
            corners = listOf(
                Vec(0.10f, 0.50f),
                Vec(0.90f, 0.50f),
                Vec(0.90f, 0.512f),
                Vec(0.10f, 0.512f)
            ),
            confidence = 0.9f,
            imageWidth = 1000,
            imageHeight = 1000
        )
        // Either the quad is refused, or the point is finite. It must never be NaN or infinite.
        val mapped = sliver.toView(0.5f, 0.5f, view)
        if (mapped != null) {
            assertTrue(mapped.x.isFinite() && mapped.y.isFinite())
        }
    }
}
