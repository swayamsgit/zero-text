package com.zerotext.app

import com.zerotext.app.scene.Vec
import com.zerotext.app.target.CodeRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CodeRegionTest {

    private val corners = listOf(
        Vec(0.2f, 0.1f), Vec(0.8f, 0.1f), Vec(0.8f, 0.7f), Vec(0.2f, 0.7f)
    )

    @Test
    fun `the region is the bounding box of the screen in pixels`() {
        val rect = CodeRegion.rectFor(corners, 1000, 2000)
        assertNotNull(rect)
        assertEquals(200, rect!!.left)
        assertEquals(800, rect.right)
        assertEquals(200, rect.top)
        assertEquals(1400, rect.bottom)
    }

    @Test
    fun `corners outside the frame are clamped to the picture`() {
        val offFrame = listOf(
            Vec(-0.3f, 0.1f), Vec(0.6f, 0.1f), Vec(0.6f, 0.7f), Vec(-0.3f, 0.7f)
        )
        val rect = CodeRegion.rectFor(offFrame, 1000, 2000)!!
        assertEquals(0, rect.left)
        assertEquals(600, rect.right)
    }

    @Test
    fun `a tiny screen gives no region so the caller falls back to the whole frame`() {
        val tiny = listOf(
            Vec(0.50f, 0.50f), Vec(0.55f, 0.50f), Vec(0.55f, 0.52f), Vec(0.50f, 0.52f)
        )
        assertNull(CodeRegion.rectFor(tiny, 1000, 2000))
    }

    @Test
    fun `a degenerate screen gives no region instead of an empty one`() {
        val sliver = listOf(
            Vec(0.2f, 0.5f), Vec(0.2f, 0.5f), Vec(0.2f, 0.5f), Vec(0.2f, 0.5f)
        )
        assertNull(CodeRegion.rectFor(sliver, 1000, 2000))
    }
}
