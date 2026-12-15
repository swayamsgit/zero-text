package com.zerotext.app

import com.zerotext.app.voice.QuestionLedger
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionLedgerTest {

    @Test
    fun `the same question twice in a row is held back`() {
        val ledger = QuestionLedger(repeatWindowMs = 45_000)
        val question = "Which line decides the result?"
        assertTrue(ledger.shouldSpeak(question, 1_000))
        ledger.remember(question, 1_000)
        assertFalse("a machine stuck on a loop is what this prevents", ledger.shouldSpeak(question, 12_000))
    }

    @Test
    fun `whitespace and case do not make it a different question`() {
        val ledger = QuestionLedger()
        ledger.remember("Which  line decides the RESULT?", 1_000)
        assertFalse(ledger.shouldSpeak("which line decides the result?", 2_000))
    }

    @Test
    fun `a different question is always spoken`() {
        val ledger = QuestionLedger()
        ledger.remember("Which line decides the result?", 1_000)
        assertTrue(ledger.shouldSpeak("What would this return if the list were empty?", 2_000))
    }

    @Test
    fun `the same question is allowed again once the window has passed`() {
        val ledger = QuestionLedger(repeatWindowMs = 45_000)
        val question = "Which line decides the result?"
        ledger.remember(question, 1_000)
        assertTrue(ledger.shouldSpeak(question, 47_000))
    }

    @Test
    fun `an empty question is never spoken`() {
        assertFalse(QuestionLedger().shouldSpeak("   ", 1_000))
    }
}
