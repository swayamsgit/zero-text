package com.zerotext.app

import com.zerotext.app.scene.Annotation
import com.zerotext.app.scene.AnnotationComposer
import com.zerotext.app.scene.AnnotationSet
import com.zerotext.app.scene.MarkKind
import com.zerotext.app.scene.Vec
import com.zerotext.app.target.CodeRegion
import com.zerotext.app.target.ScreenQuad
import com.zerotext.app.target.ScreenTarget
import com.zerotext.app.target.TargetTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pieces in the order they run on a phone, joined up: a reported screen is accepted, the code
 * area is found inside it, a defect becomes marks, and those marks land inside the code block.
 *
 * Each piece has its own tests; this one is here to catch the mistakes that live between them,
 * which is what a demo fails on.
 */
class PipelineTest {

    private fun deskAngleScreen(): ScreenTarget = ScreenTarget(
        corners = listOf(
            Vec(0.28f, 0.22f),
            Vec(0.72f, 0.26f),
            Vec(0.88f, 0.82f),
            Vec(0.14f, 0.78f)
        ),
        confidence = 0.82f,
        codeTop = 0.18f,
        codeBottom = 0.88f,
        lineCount = 24,
        imageWidth = 1080,
        imageHeight = 1920
    )

    @Test
    fun `a reported screen is accepted, tracked and gives a code region`() {
        val screen = deskAngleScreen()
        assertTrue("a desk-angle screen is a plausible screen", ScreenQuad.isPlausible(screen.corners))

        val tracker = TargetTracker()
        val tracked = tracker.observe(screen, 1_000L)
        assertNotNull(tracked)
        assertNotNull("the tracked screen should still be current a second later", tracker.current(2_000L))

        val region = CodeRegion.rectFor(tracked!!.corners, 1080, 1920)
        assertNotNull("the code area should be a usable rectangle", region)
        assertTrue(region!!.width > 0 && region.height > 0)
    }

    @Test
    fun `a defect becomes marks that sit inside the code block`() {
        val screen = deskAngleScreen()
        val marks = AnnotationComposer.forDefect(
            screen, 5, "logic_error", "digitValue", 3, 1_000L, null
        )
        assertTrue("there should be marks to draw", marks.isNotEmpty())

        val top = screen.codeTop - 0.02f
        val bottom = screen.codeBottom + 0.02f
        for (mark in marks) {
            val v = mark.anchor.v
            assertTrue(mark.kind.name + " at v=" + v + " is outside the code block", v in top..bottom)
        }

        val patch = marks.firstOrNull { it.kind == MarkKind.PATCH }
        assertNotNull("a corrected token means a patch", patch)
        assertEquals("the patch belongs on the line that is wrong", screen.lineV(5), patch!!.anchor.v, 0.02f)
        assertEquals("digitValue", patch!!.token)

        val connector = marks.firstOrNull { it.kind == MarkKind.CONNECTOR }
        if (connector != null) {
            assertEquals(
                "the connector should end on the line it depends on",
                screen.lineV(3),
                connector.to!!.v,
                0.02f
            )
        }
    }

    @Test
    fun `line numbers stay inside the code block at every line`() {
        val screen = deskAngleScreen()
        for (line in 0 until screen.lineCount) {
            val v = screen.lineV(line)
            assertTrue("line " + line + " at v=" + v, v >= screen.codeTop && v <= screen.codeBottom)
        }
    }

    @Test
    fun `the marks enter the screen and can be cleared again`() {
        val screen = deskAngleScreen()
        val set = AnnotationSet()
        set.submit(
            AnnotationComposer.forDefect(screen, 5, "logic_error", "digitValue", 3, 1_000L, null),
            1_000L
        )
        var now = 1_000L
        var live: List<Annotation> = emptyList()
        repeat(12) { now += 200L; live = set.tick(now) }

        assertTrue("the language should be on screen", live.isNotEmpty())
        assertTrue("never more than four marks at once", live.size <= 4)
        assertEquals(1, live.count { it.kind == MarkKind.PATCH })

        set.submit(emptyList(), now)
        repeat(20) { now += 200L; set.tick(now) }
        assertEquals(0, set.live().size)
    }
}
