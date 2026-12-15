package com.zerotext.app

import com.zerotext.app.target.FrameStability
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameStabilityTest {

    private val width = 64
    private val height = 36

    private fun dark(): ByteArray = ByteArray(width * height) { 20 }

    @Test
    fun `typing a character counts as movement even though the mean difference is tiny`() {
        // Twelve pixels out of 2304 change a lot. This is a character appearing in the editor.
        val before = dark()
        val after = dark()
        for (i in 100 until 112) after[i] = 90

        val mean = FrameStability.meanAbsDiff(before, after)
        val fraction = FrameStability.changedFraction(before, after)

        assertTrue("mean difference is too small to notice on its own, was " + mean, mean < 0.012f)
        assertTrue("changed-pixel share should notice it, was " + fraction, fraction > 0.0015f)

        val stability = FrameStability()
        stability.observe(before, 1_000L)
        assertTrue("a typed character must count as still working", stability.observe(after, 1_100L))
        assertTrue(stability.lastChangeAtMs() == 1_100L)
    }

    @Test
    fun `sensor noise on a still frame does not count as movement`() {
        val before = dark()
        val after = ByteArray(before.size) { i -> ((before[i].toInt() + 3).toByte()) }
        val stability = FrameStability()
        stability.observe(before, 1_000L)
        assertFalse("small uniform noise is not typing", stability.observe(after, 1_100L))
        // The first frame only seeds the comparison, so no change time is ever recorded here.
        assertTrue("no movement should be recorded, was " + stability.lastChangeAtMs(),
            stability.lastChangeAtMs() == 0L)
    }

    @Test
    fun `an identical frame is not movement`() {
        val before = dark()
        val stability = FrameStability()
        stability.observe(before, 1_000L)
        assertFalse(stability.observe(before.copyOf(), 1_100L))
    }
}
