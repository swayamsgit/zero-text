package com.zerotext.app

import com.zerotext.app.scene.AnchorRef
import com.zerotext.app.scene.SceneGraphParser
import com.zerotext.app.scene.SceneShape
import com.zerotext.app.tracking.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneGraphParserTest {

    @Test
    fun `parses an arrow anchored to two tracked points`() {
        val json = """
            {"ttl_ms":4000,"shapes":[{"kind":"arrow","from":{"landmark":4},"to":{"landmark":8},"color":"#FF5252","width_dp":3}]}
        """.trimIndent()
        val result = SceneGraphParser.parse(json, "seat_conductors")
        val graph = result.graph
        assertNotNull(graph)
        assertEquals(1, graph!!.shapes.size)
        assertEquals(4000L, graph.ttlMillis)
        assertEquals("seat_conductors", graph.stepId)
        val arrow = graph.shapes.first() as SceneShape.Arrow
        assertEquals(4, (arrow.from as AnchorRef.HandPoint).landmark)
        assertEquals(8, (arrow.to as AnchorRef.HandPoint).landmark)
        assertEquals("#FF5252", arrow.style.colorHex)
    }

    @Test
    fun `parses a ring with a hand side`() {
        val json = """{"shapes":[{"kind":"ring","at":{"landmark":8,"hand":"left"},"radius_dp":40}]}"""
        val graph = SceneGraphParser.parse(json).graph
        val ring = graph!!.shapes.first() as SceneShape.Ring
        assertEquals(Side.LEFT, (ring.at as AnchorRef.HandPoint).side)
        assertEquals(40f, ring.radiusDp, 0.01f)
    }

    @Test
    fun `text fields are counted and never rendered`() {
        val json = """
            {"shapes":[{"kind":"ring","at":{"landmark":8},"label":"live terminal","text":"put it here"}]}
        """.trimIndent()
        val result = SceneGraphParser.parse(json)
        assertEquals(2, result.droppedTextFields)
        assertNotNull(result.graph)
        assertEquals(1, result.graph!!.shapes.size)
    }

    @Test
    fun `rejects a landmark outside the hand model`() {
        val json = """{"shapes":[{"kind":"ring","at":{"landmark":99}}]}"""
        val result = SceneGraphParser.parse(json)
        assertNull(result.graph)
        assertEquals(1, result.droppedShapes)
    }

    @Test
    fun `rejects an arrow with a missing endpoint`() {
        val json = """{"shapes":[{"kind":"arrow","from":{"landmark":4}}]}"""
        assertNull(SceneGraphParser.parse(json).graph)
    }

    @Test
    fun `accepts a screen anchored point`() {
        val json = """{"shapes":[{"kind":"ring","at":{"x":0.5,"y":0.25}}]}"""
        val graph = SceneGraphParser.parse(json).graph
        val ring = graph!!.shapes.first() as SceneShape.Ring
        assertTrue(ring.at is AnchorRef.ScreenPoint)
    }

    @Test
    fun `clamps the time to live`() {
        val tiny = SceneGraphParser.parse("""{"ttl_ms":1,"shapes":[{"kind":"ring","at":{"landmark":8}}]}""")
        val huge = SceneGraphParser.parse("""{"ttl_ms":999999,"shapes":[{"kind":"ring","at":{"landmark":8}}]}""")
        assertEquals(800L, tiny.graph!!.ttlMillis)
        assertEquals(15_000L, huge.graph!!.ttlMillis)
    }

    @Test
    fun `falls back to the accent colour on a bad hex`() {
        val graph = SceneGraphParser.parse(
            """{"shapes":[{"kind":"ring","at":{"landmark":8},"color":"red"}]}"""
        ).graph
        assertEquals("#00E5FF", graph!!.shapes.first().style.colorHex)
    }

    @Test
    fun `tool axis uses the two given landmarks`() {
        val json = """
            {"shapes":[{"kind":"tool_axis","from":{"landmark":4},"to":{"landmark":8},"extend":1.5}]}
        """.trimIndent()
        val graph = SceneGraphParser.parse(json).graph
        val line = graph!!.shapes.first() as SceneShape.ToolLine
        assertEquals(4, line.axis.from)
        assertEquals(8, line.axis.to)
        assertEquals(1.5f, line.axis.extend, 0.01f)
    }


    @Test
    fun `an underline is anchored in screen coordinates`() {
        val json = """
            {"shapes":[{"kind":"stroke","from":{"u":0.06,"v":0.42},"to":{"u":0.92,"v":0.42},"color":"#FF5252"}]}
        """.trimIndent()
        val graph = SceneGraphParser.parse(json, "check_flow").graph
        val stroke = graph!!.shapes.first() as SceneShape.Stroke
        val from = stroke.from as AnchorRef.ScreenPlane
        val to = stroke.to as AnchorRef.ScreenPlane
        assertEquals(0.06f, from.u, 0.0001f)
        assertEquals(0.42f, from.v, 0.0001f)
        assertEquals(0.92f, to.u, 0.0001f)
    }

    @Test
    fun `screen plane anchors are clamped to a sane range`() {
        val graph = SceneGraphParser.parse(
            """{"shapes":[{"kind":"ring","at":{"u":5.0,"v":-3.0}}]}"""
        ).graph
        val at = graph!!.shapes.first() as SceneShape.Ring
        val anchor = at.at as AnchorRef.ScreenPlane
        assertEquals(1.1f, anchor.u, 0.0001f)
        assertEquals(-0.1f, anchor.v, 0.0001f)
    }

    @Test
    fun `a stroke shape carrying a single u v point degrades to a short underline`() {
        val result = SceneGraphParser.parse(
            """{"shapes":[{"kind":"stroke","color":"#FF0000","u":0.5,"v":0.5}]}"""
        )
        assertEquals(0, result.droppedShapes)
        val stroke = result.graph!!.shapes.first() as SceneShape.Stroke
        val from = stroke.from as AnchorRef.ScreenPlane
        val to = stroke.to as AnchorRef.ScreenPlane
        assertEquals(0.5f, from.u, 0.0001f)
        assertEquals(0.5f, from.v, 0.0001f)
        assertEquals(0.68f, to.u, 0.0001f)
        assertEquals(0.5f, to.v, 0.0001f)
    }

    @Test
    fun `a ring with one point and no radius still lands where the model meant`() {
        val result = SceneGraphParser.parse(
            """{"shapes":[{"kind":"ring","u":0.31,"v":0.62}]}"""
        )
        val ring = result.graph!!.shapes.first() as SceneShape.Ring
        val at = ring.at as AnchorRef.ScreenPlane
        assertEquals(0.31f, at.u, 0.0001f)
        assertEquals(0.62f, at.v, 0.0001f)
    }

    @Test
    fun `garbage input is reported, not thrown`() {
        val result = SceneGraphParser.parse("not json at all")
        assertNull(result.graph)
        assertNotNull(result.error)
    }
}
