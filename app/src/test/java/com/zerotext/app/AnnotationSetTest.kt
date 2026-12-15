package com.zerotext.app

import com.zerotext.app.scene.AnchorRef
import com.zerotext.app.scene.Annotation
import com.zerotext.app.scene.AnnotationComposer
import com.zerotext.app.scene.AnnotationSet
import com.zerotext.app.scene.MarkKind
import com.zerotext.app.scene.ScreenTargetLike
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnotationSetTest {

    private fun mark(kind: MarkKind, id: String = kind.name, at: Long = 0L) = Annotation(
        id = id,
        kind = kind,
        anchor = AnchorRef.ScreenPlane(0.3f, 0.4f),
        createdAtMs = at
    )

    private fun allFive(at: Long = 0L) = listOf(
        mark(MarkKind.CONNECTOR, at = at),
        mark(MarkKind.BRACKET, at = at),
        mark(MarkKind.RULE, at = at),
        mark(MarkKind.POINTER, at = at),
        mark(MarkKind.PATCH, at = at)
    )

    private fun drain(set: AnnotationSet, from: Long = 0L, steps: Int = 8): List<Annotation> {
        var live = set.live()
        for (i in 0 until steps) {
            live = set.tick(from + i * 200L)
        }
        return live
    }

    @Test
    fun `the loudest mark enters first`() {
        val set = AnnotationSet()
        set.submit(allFive(), 0L)
        val first = set.tick(0L)
        assertEquals(1, first.size)
        assertEquals(MarkKind.PATCH, first.first().kind)
    }

    @Test
    fun `four marks live at once and the quietest queued one is dropped`() {
        val set = AnnotationSet()
        set.submit(allFive(), 0L)
        val live = drain(set)
        assertEquals(4, live.size)
        assertTrue("the connector is the one that gives way", live.none { it.kind == MarkKind.CONNECTOR })
    }

    @Test
    fun `marks enter in the documented order`() {
        val set = AnnotationSet()
        set.submit(allFive(), 0L)
        val order = ArrayList<MarkKind>()
        for (i in 0 until 6) {
            val before = set.live().map { it.kind }
            set.tick(i * 200L)
            val after = set.live().map { it.kind }
            after.firstOrNull { it !in before }?.let { order += it }
        }
        assertEquals(
            listOf(MarkKind.PATCH, MarkKind.POINTER, MarkKind.RULE, MarkKind.BRACKET),
            order
        )
    }

    @Test
    fun `a new patch replaces the old one and the old patch leaves last`() {
        val set = AnnotationSet()
        set.submit(listOf(mark(MarkKind.PATCH, "patch:1")), 0L)
        drain(set, 0L, 2)
        assertEquals("patch:1", set.live().first().id)

        set.submit(listOf(mark(MarkKind.PATCH, "patch:2", at = 500L)), 500L)
        drain(set, 500L, 3)
        val ids = set.live().map { it.id }
        assertTrue(ids.contains("patch:2"))
        assertTrue(ids.contains("patch:1").not())
    }

    @Test
    fun `only one patch can be live`() {
        val set = AnnotationSet()
        set.submit(
            listOf(
                mark(MarkKind.PATCH, "patch:a"),
                mark(MarkKind.PATCH, "patch:b", at = 1L)
            ),
            0L
        )
        val live = drain(set)
        assertEquals(1, live.count { it.kind == MarkKind.PATCH })
    }

    @Test
    fun `a clean report empties the screen through the normal exit path`() {
        val set = AnnotationSet()
        set.submit(allFive(), 0L)
        val live = drain(set, steps = 8)
        assertTrue("marks should be on screen first", live.isNotEmpty())

        // This is what CoachEngine does when the model reports the pass clean: submit nothing.
        set.submit(emptyList(), 2_000L)
        val after = drain(set, from = 2_000L, steps = 20)

        assertEquals(0, after.size)
        assertEquals(0, set.pendingCount())
    }

    @Test
    fun `clearing removes everything`() {
        val set = AnnotationSet()
        set.submit(allFive(), 0L)
        drain(set)
        set.clear()
        assertEquals(0, set.liveCount())
        assertEquals(0, set.pendingCount())
    }

    @Test
    fun `composer builds the five marks for a defect with a token and a related line`() {
        val target = object : ScreenTargetLike {
            override fun lineV(lineIndex: Int): Float = 0.2f + lineIndex * 0.02f
        }
        val marks = AnnotationComposer.forDefect(target, 12, "logic_error", "digitValue", 9, 1_000L)
        assertEquals(5, marks.size)
        assertEquals(MarkKind.PATCH, marks.first().kind)
        assertEquals("digitValue", marks.first().token)
        val connector = marks.first { it.kind == MarkKind.CONNECTOR }
        assertEquals(target.lineV(12), connector.anchor.v, 0.0001f)
        assertEquals(target.lineV(9), connector.to!!.v, 0.0001f)
    }

    @Test
    fun `composer skips the patch when there is no corrected token`() {
        val target = object : ScreenTargetLike {
            override fun lineV(lineIndex: Int): Float = 0.5f
        }
        val marks = AnnotationComposer.forDefect(target, 3, "off_by_one", null, null, 0L)
        assertTrue(marks.none { it.kind == MarkKind.PATCH })
        assertTrue(marks.any { it.kind == MarkKind.POINTER })
        assertTrue(marks.any { it.kind == MarkKind.RULE })
        assertTrue(marks.any { it.kind == MarkKind.BRACKET })
    }
}
