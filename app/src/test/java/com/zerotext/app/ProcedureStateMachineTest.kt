package com.zerotext.app

import com.zerotext.app.procedure.AskKind
import com.zerotext.app.procedure.CoachEffect
import com.zerotext.app.procedure.CoachEvent
import com.zerotext.app.procedure.FailureMode
import com.zerotext.app.procedure.PlugTopProcedure
import com.zerotext.app.procedure.ProcedureStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcedureStateMachineTest {

    private val procedure = PlugTopProcedure()

    private fun machine() = ProcedureStateMachine(procedure)

    @Test
    fun `start asks the first question`() {
        val effects = machine().start()
        assertEquals(1, effects.size)
        val ask = effects.first() as CoachEffect.Ask
        assertEquals("strip_sheath", ask.stepId)
        assertEquals(AskKind.OPENING, ask.kind)
    }

    @Test
    fun `procedure has five ordered steps`() {
        assertEquals(5, procedure.totalSteps)
        assertEquals(
            listOf("strip_sheath", "strip_cores", "seat_conductors", "clamp_grip", "close_and_check"),
            procedure.steps.map { it.id }
        )
    }

    @Test
    fun `a single good frame does not advance the step`() {
        val machine = machine()
        machine.start()
        val effects = machine.onEvent(
            CoachEvent.VisionReport("strip_sheath", satisfied = true, failures = emptyList())
        )
        assertTrue(effects.isEmpty())
        assertEquals(0, machine.state().stepIndex)
        assertEquals(1, machine.state().consecutiveSatisfied)
    }

    @Test
    fun `enough consecutive good frames advance and ask the next question`() {
        val machine = machine()
        machine.start()
        var effects: List<CoachEffect> = emptyList()
        repeat(3) {
            effects = machine.onEvent(
                CoachEvent.VisionReport("strip_sheath", satisfied = true, failures = emptyList())
            )
        }
        assertEquals(1, machine.state().stepIndex)
        assertEquals("strip_cores", machine.state().stepId)
        assertTrue(effects.any { it is CoachEffect.Advanced })
        val ask = effects.filterIsInstance<CoachEffect.Ask>().first()
        assertEquals("strip_cores", ask.stepId)
    }

    @Test
    fun `a failure resets the satisfaction streak`() {
        val machine = machine()
        machine.start()
        machine.onEvent(CoachEvent.VisionReport("strip_sheath", true, emptyList()))
        machine.onEvent(CoachEvent.VisionReport("strip_sheath", true, emptyList()))
        machine.onEvent(
            CoachEvent.VisionReport("strip_sheath", false, listOf(FailureMode.NICKED_CONDUCTOR))
        )
        assertEquals(0, machine.state().consecutiveSatisfied)
        assertEquals(0, machine.state().stepIndex)
    }

    @Test
    fun `a failure is only spoken once it has been seen twice`() {
        val machine = machine()
        machine.start()
        val first = machine.onEvent(
            CoachEvent.VisionReport("strip_sheath", false, listOf(FailureMode.NICKED_CONDUCTOR))
        )
        assertTrue(first.none { it is CoachEffect.Warn })
        val second = machine.onEvent(
            CoachEvent.VisionReport("strip_sheath", false, listOf(FailureMode.NICKED_CONDUCTOR))
        )
        val warn = second.filterIsInstance<CoachEffect.Warn>().first()
        assertEquals(FailureMode.NICKED_CONDUCTOR, warn.mode)
        assertTrue(warn.text.isNotBlank())
    }

    @Test
    fun `the same failure is not re-warned on every frame`() {
        val machine = machine()
        machine.start()
        repeat(6) {
            machine.onEvent(
                CoachEvent.VisionReport("strip_sheath", false, listOf(FailureMode.NICKED_CONDUCTOR))
            )
        }
        assertEquals(1, machine.state().warningsIssued)
    }

    @Test
    fun `failures from another step are ignored`() {
        val machine = machine()
        machine.start()
        val effects = machine.onEvent(
            CoachEvent.VisionReport("strip_sheath", false, listOf(FailureMode.GRIP_NOT_CLAMPING))
        )
        assertTrue(effects.isEmpty())
    }

    @Test
    fun `reports for a different step never advance the machine`() {
        val machine = machine()
        machine.start()
        repeat(5) {
            machine.onEvent(CoachEvent.VisionReport("clamp_grip", true, emptyList()))
        }
        assertEquals(0, machine.state().stepIndex)
    }

    @Test
    fun `walking all five steps completes the procedure`() {
        val machine = machine()
        machine.start()
        var completed = false
        for (step in procedure.steps) {
            repeat(step.requiredConsecutiveObservations) {
                val effects = machine.onEvent(CoachEvent.VisionReport(step.id, true, emptyList()))
                if (effects.any { it is CoachEffect.Completed }) completed = true
            }
        }
        assertTrue(completed)
        assertTrue(machine.state().completed)
    }

    @Test
    fun `nudges rotate through the probes of the current step`() {
        val machine = machine()
        machine.start()
        val first = machine.onEvent(CoachEvent.Nudge).filterIsInstance<CoachEffect.Ask>().first()
        val second = machine.onEvent(CoachEvent.Nudge).filterIsInstance<CoachEffect.Ask>().first()
        assertEquals(AskKind.PROBE, first.kind)
        assertEquals(AskKind.PROBE, second.kind)
        assertTrue(first.text != second.text)
    }

    @Test
    fun `reset returns to the first step and asks again`() {
        val machine = machine()
        machine.start()
        repeat(3) { machine.onEvent(CoachEvent.VisionReport("strip_sheath", true, emptyList())) }
        assertEquals(1, machine.state().stepIndex)
        val effects = machine.onEvent(CoachEvent.Reset)
        assertEquals(0, machine.state().stepIndex)
        assertFalse(machine.state().completed)
        assertEquals("strip_sheath", (effects.first() as CoachEffect.Ask).stepId)
    }

    @Test
    fun `every step has a spoken question and at least one probe`() {
        for (step in procedure.steps) {
            assertTrue(step.question.isNotBlank())
            assertTrue(step.probes.isNotEmpty())
            assertTrue(step.successSignal.description.isNotBlank())
        }
    }
}
