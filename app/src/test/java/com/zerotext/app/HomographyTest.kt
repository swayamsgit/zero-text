package com.zerotext.app

import com.zerotext.app.target.Homography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomographyTest {

    @Test
    fun `an axis aligned square maps straight through`() {
        val map = Homography.fromUnitSquare(floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f))
        assertNotNull(map)
        assertEquals(0f, map!!.map(0f, 0f).x, 0.01f)
        assertEquals(50f, map.map(0.5f, 0.5f).x, 0.01f)
        assertEquals(50f, map.map(0.5f, 0.5f).y, 0.01f)
        assertEquals(100f, map.map(1f, 1f).x, 0.01f)
    }

    @Test
    fun `a shifted parallelogram maps corners exactly`() {
        val map = Homography.fromUnitSquare(floatArrayOf(10f, 20f, 110f, 20f, 110f, 120f, 10f, 120f))
        assertNotNull(map)
        val quarter = map!!.map(0.25f, 0.75f)
        assertEquals(35f, quarter.x, 0.01f)
        assertEquals(95f, quarter.y, 0.01f)
    }

    @Test
    fun `a trapezoid keeps its corners and stays centred`() {
        // A screen seen slightly from the left: the right edge is shorter in the image.
        val map = Homography.fromUnitSquare(floatArrayOf(0f, 0f, 100f, 0f, 80f, 100f, 20f, 100f))
        assertNotNull(map)
        assertEquals(0f, map!!.map(0f, 0f).x, 0.01f)
        assertEquals(100f, map.map(1f, 0f).x, 0.01f)
        assertEquals(80f, map.map(1f, 1f).x, 0.01f)
        assertEquals(20f, map.map(0f, 1f).x, 0.01f)
        val centre = map.map(0.5f, 0.5f)
        assertEquals(50f, centre.x, 0.5f)
        // The narrow edge is the far edge, so equal steps in v compress towards it:
        // the middle of the unit square sits below the middle of the image, at 62.5.
        assertEquals(62.5f, centre.y, 0.5f)
    }

    @Test
    fun `a degenerate quad is rejected rather than guessed`() {
        assertNull(Homography.fromUnitSquare(floatArrayOf(5f, 5f, 5f, 5f, 5f, 5f, 5f, 5f)))
        assertNull(Homography.fromUnitSquare(floatArrayOf(0f, 0f, 100f, 0f, 100f, 0f, 0f, 0f)))
        assertNull(Homography.fromUnitSquare(floatArrayOf(0f, 0f, 1f, 1f)))
    }

    @Test
    fun `a tiny sliver is rejected`() {
        // Wide but only a few pixels tall: not a screen, and the maths would be unstable.
        assertNull(Homography.fromUnitSquare(floatArrayOf(0f, 50f, 200f, 50f, 200f, 52f, 0f, 52f)))
    }

    @Test
    fun `mapping is monotonic across the quad`() {
        val map = Homography.fromUnitSquare(floatArrayOf(20f, 40f, 480f, 10f, 460f, 300f, 40f, 320f))!!
        var previousX = -1f
        for (i in 0..10) {
            val x = map.map(i / 10f, 0.5f).x
            assertTrue("x should increase with u", x > previousX)
            previousX = x
        }
    }
}
