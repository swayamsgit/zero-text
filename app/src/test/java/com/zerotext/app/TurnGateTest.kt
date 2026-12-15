package com.zerotext.app

import com.zerotext.app.voice.TurnGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnGateTest {

    @Test
    fun `one turn is heard per question asked`() {
        val gate = TurnGate()
        gate.onAsked()
        assertTrue(gate.onAudioChunk())
        assertTrue(gate.onAudioChunk())
        gate.onTurnComplete()
        assertFalse(gate.onAudioChunk())
        gate.onTurnComplete()
    }

    @Test
    fun `the learner speaking opens the gate again`() {
        val gate = TurnGate()
        gate.onAsked()
        gate.onAudioChunk()
        gate.onTurnComplete()
        assertFalse(gate.onAudioChunk())
        gate.onVoiceActivity()
        assertTrue(gate.onAudioChunk())
    }

    @Test
    fun `three tool replies cannot produce three spoken turns`() {
        val gate = TurnGate()
        gate.onAsked()
        assertTrue(gate.onAudioChunk())
        gate.onTurnComplete()
        assertFalse(gate.onAudioChunk())
        gate.onTurnComplete()
        assertFalse(gate.onAudioChunk())
    }

    @Test
    fun `an interruption closes the turn cleanly`() {
        val gate = TurnGate()
        gate.onAsked()
        assertTrue(gate.onAudioChunk())
        gate.onInterrupted()
        assertFalse(gate.isPlayingTurn())
        assertFalse(gate.onAudioChunk())
    }

    @Test
    fun `chunks inside one allowed turn all play`() {
        val gate = TurnGate()
        gate.onAsked()
        repeat(20) { assertTrue(gate.onAudioChunk()) }
    }

    @Test
    fun `playing is true only while a turn the learner can hear is running`() {
        val gate = TurnGate()
        gate.onAsked()
        assertTrue(gate.onAudioChunk())
        assertTrue("the tutor is speaking, so the app must not interrupt it", gate.isPlaying)
        gate.onTurnComplete()
        assertFalse("finished speaking", gate.isPlaying)

        // A dropped turn is never reported as playing.
        assertFalse(gate.onAudioChunk())
        assertFalse(gate.isPlaying)
    }
}
