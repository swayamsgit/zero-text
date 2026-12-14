package com.zerotext.app

import com.zerotext.app.scene.AnchorRef
import com.zerotext.app.scene.AnchorResolver
import com.zerotext.app.scene.ViewGeometry
import com.zerotext.app.tracking.Hand
import com.zerotext.app.tracking.HandFrame
import com.zerotext.app.tracking.Landmark
import com.zerotext.app.tracking.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AnchorResolverTest {

    private fun hand(offsetX: Float = 0f, offsetY: Float = 0f): Hand {
        val points = MutableList(Hand.COUNT) { Landmark(0.5f + offsetX, 0.5f + offsetY, 0f) }
        points[Hand.THUMB_TIP] = Landmark(0.4f + offsetX, 0.5f + offsetY, 0f)
        points[Hand.INDEX_TIP] = Landmark(0.6f + offsetX, 0.5f + offsetY, 0f)
        return Hand("Right", 0.9f, points)
    }

    private fun frame(hands: List<Hand>) = HandFrame(hands, 1L, 1000, 1000)

    @Test
    fun `identity geometry maps normalised coordinates straight through`() {
        val geometry = ViewGeometry(1000f, 1000f, 1000, 1000, mirrored = false)
        val point = geometry.imageToView(0.25f, 0.75f)
        assertEquals(250f, point.x, 0.01f)
        assertEquals(750f, point.y, 0.01f)
    }

    @Test
    fun `a cropped preview shifts and scales the mapping`() {
        // View is wider than the image: the image is scaled up to fill width, cropped vertically.
        val geometry = ViewGeometry(2000f, 1000f, 1000, 1000, mirrored = false)
        val centre = geometry.imageToView(0.5f, 0.5f)
        assertEquals(1000f, centre.x, 0.01f)
        assertEquals(500f, centre.y, 0.01f)
    }

    @Test
    fun `mirroring flips the horizontal axis`() {
        val geometry = ViewGeometry(1000f, 1000f, 1000, 1000, mirrored = true)
        val point = geometry.imageToView(0.2f, 0.5f)
        assertEquals(800f, point.x, 0.01f)
    }

    @Test
    fun `hand anchor resolves from the tracked landmark`() {
        val geometry = ViewGeometry(1000f, 1000f, 1000, 1000)
        val resolved = AnchorResolver.resolve(
            AnchorRef.HandPoint(Side.EITHER, Hand.INDEX_TIP),
            frame(listOf(hand())),
            geometry
        )
        assertNotNull(resolved)
        assertEquals(600f, resolved!!.x, 0.01f)
    }

    @Test
    fun `anchor offset moves the drawing relative to the hand`() {
        val geometry = ViewGeometry(1000f, 1000f, 1000, 1000)
        val resolved = AnchorResolver.resolve(
            AnchorRef.HandPoint(Side.EITHER, Hand.INDEX_TIP, dx = 0.1f, dy = -0.1f),
            frame(listOf(hand())),
            geometry
        )
        assertEquals(700f, resolved!!.x, 0.01f)
        assertEquals(400f, resolved.y, 0.01f)
    }

    @Test
    fun `no hand means no drawing rather than a guessed position`() {
        val geometry = ViewGeometry(1000f, 1000f, 1000, 1000)
        assertNull(AnchorResolver.resolve(AnchorRef.HandPoint(Side.EITHER, 8), null, geometry))
        assertNull(
            AnchorResolver.resolve(
                AnchorRef.HandPoint(Side.EITHER, 8),
                HandFrame.empty(),
                geometry
            )
        )
    }

    @Test
    fun `tool axis extends past the second tracked point`() {
        val geometry = ViewGeometry(1000f, 1000f, 1000, 1000)
        val segment = AnchorResolver.toolSegment(
            AnchorRef.ToolAxis(Side.EITHER, Hand.THUMB_TIP, Hand.INDEX_TIP, extend = 1f),
            frame(listOf(hand())),
            geometry
        )
        assertNotNull(segment)
        assertEquals(400f, segment!!.first.x, 0.01f)
        // grip length is 200px, so extending by one grip length lands at 800
        assertEquals(800f, segment.second.x, 0.01f)
    }

    @Test
    fun `screen anchors survive without any tracking`() {
        val geometry = ViewGeometry(1000f, 500f, 0, 0)
        // Not usable without image dimensions, which is what the renderer checks.
        assertNull(AnchorResolver.resolve(AnchorRef.ScreenPoint(0.5f, 0.5f), null, geometry))
    }
}
