package com.zerotext.app

import com.zerotext.app.scene.Vec
import com.zerotext.app.vision.QuadLuma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuadLumaTest {

    private val width = 64
    private val height = 36

    private fun frame(outside: Int, inside: Int): ByteArray {
        val buffer = ByteArray(width * height) { outside.toByte() }
        for (row in (height * 3) / 10 until (height * 7) / 10) {
            for (col in (width * 3) / 10 until (width * 7) / 10) {
                buffer[row * width + col] = inside.toByte()
            }
        }
        return buffer
    }

    private val screen = listOf(
        Vec(0.3f, 0.3f),
        Vec(0.7f, 0.3f),
        Vec(0.7f, 0.7f),
        Vec(0.3f, 0.7f)
    )

    @Test
    fun `a bright editor in a dark room reads bright inside the screen`() {
        // The case that broke the ink choice: the room is almost black, the paper is near white.
        val buffer = frame(outside = 12, inside = 232)
        var wholeTotal = 0L
        for (value in buffer) wholeTotal += (value.toInt() and 0xFF)
        val whole = (wholeTotal.toFloat() / buffer.size) / 255f

        val inside = QuadLuma.meanInside(buffer, width, height, screen)

        assertTrue("whole frame should read dark, was " + whole, whole < 0.35f)
        assertTrue("paper should read bright, was " + inside, inside > 0.85f)
    }

    @Test
    fun `a screen entirely out of frame gives no samples instead of a wrong number`() {
        val buffer = frame(outside = 200, inside = 200)
        val offFrame = listOf(
            Vec(-0.9f, -0.8f),
            Vec(-0.5f, -0.8f),
            Vec(-0.5f, -0.4f),
            Vec(-0.9f, -0.4f)
        )
        assertEquals(QuadLuma.NO_SAMPLES, QuadLuma.meanInside(buffer, width, height, offFrame), 0.0001f)
    }

    @Test
    fun `a quad that covers the whole frame matches the whole frame average`() {
        val buffer = frame(outside = 40, inside = 200)
        val full = listOf(Vec(0f, 0f), Vec(1f, 0f), Vec(1f, 1f), Vec(0f, 1f))
        var wholeTotal = 0L
        for (value in buffer) wholeTotal += (value.toInt() and 0xFF)
        val whole = (wholeTotal.toFloat() / buffer.size) / 255f
        assertEquals(whole, QuadLuma.meanInside(buffer, width, height, full), 0.01f)
    }

    @Test
    fun `a skewed quad from an angled laptop still samples the paper`() {
        // Top edge shorter than the bottom edge: a screen seen from a desk angle.
        val buffer = frame(outside = 10, inside = 230)
        val angled = listOf(
            Vec(0.36f, 0.3f),
            Vec(0.64f, 0.3f),
            Vec(0.70f, 0.7f),
            Vec(0.30f, 0.7f)
        )
        val inside = QuadLuma.meanInside(buffer, width, height, angled)
        assertTrue("angled screen should still read bright, was " + inside, inside > 0.8f)
    }
}
