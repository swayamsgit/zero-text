package com.zerotext.app

import com.zerotext.app.scene.Vec
import com.zerotext.app.target.ScreenQuad
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenQuadTest {

    private val full = listOf(Vec(0.1f, 0.1f), Vec(0.9f, 0.1f), Vec(0.9f, 0.9f), Vec(0.1f, 0.9f))

    @Test
    fun `a normal screen is accepted`() {
        assertTrue(ScreenQuad.isPlausible(full))
    }

    @Test
    fun `a screen half out of frame is still a screen`() {
        val halfOff = listOf(
            Vec(-0.25f, 0.1f), Vec(0.7f, 0.1f), Vec(0.7f, 0.9f), Vec(-0.25f, 0.9f)
        )
        assertTrue(ScreenQuad.isPlausible(halfOff))
    }

    @Test
    fun `a laptop far across the desk is still accepted`() {
        // Phone propped at the back of the desk: the screen is a small part of the frame.
        val far = listOf(
            Vec(0.40f, 0.30f), Vec(0.58f, 0.30f), Vec(0.58f, 0.48f), Vec(0.40f, 0.48f)
        )
        assertTrue("area was " + ScreenQuad.area(far), ScreenQuad.isPlausible(far))
    }

    @Test
    fun `a hairline across the frame is refused`() {
        val sliver = listOf(
            Vec(0.1f, 0.5f), Vec(0.9f, 0.5f), Vec(0.9f, 0.506f), Vec(0.1f, 0.506f)
        )
        assertFalse(ScreenQuad.isPlausible(sliver))
    }

    @Test
    fun `corners crossed over into a bowtie are refused`() {
        val bowtie = listOf(Vec(0.1f, 0.1f), Vec(0.9f, 0.9f), Vec(0.9f, 0.1f), Vec(0.1f, 0.9f))
        assertFalse(ScreenQuad.isPlausible(bowtie))
    }

    @Test
    fun `a screen entirely outside the picture is refused`() {
        val offFrame = listOf(
            Vec(-2.0f, -2.0f), Vec(-1.0f, -2.0f), Vec(-1.0f, -1.0f), Vec(-2.0f, -1.0f)
        )
        assertFalse(ScreenQuad.isPlausible(offFrame))
    }

    @Test
    fun `three corners is not a screen`() {
        assertFalse(ScreenQuad.isPlausible(full.take(3)))
    }

    @Test
    fun `area of the full screen is the share of the frame it covers`() {
        val area = ScreenQuad.area(full)
        assertTrue("area was " + area, kotlin.math.abs(area - 0.64f) < 0.01f)
    }
}
