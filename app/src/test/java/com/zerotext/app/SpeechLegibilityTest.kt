package com.zerotext.app

import com.zerotext.app.procedure.CodeReviewProcedure
import com.zerotext.app.procedure.FailureMode
import com.zerotext.app.procedure.PlugTopProcedure
import com.zerotext.app.voice.TutorSpeech
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every question the app can speak has to survive being spoken.
 *
 * The offline voice is a phone reading a string, so a question that carries a symbol, a bracket
 * or an arrow gets read out character by character. This walks the real questions from both
 * procedures through the same cleaner the speaker uses and refuses anything unreadable.
 */
class SpeechLegibilityTest {

    // Letters, digits, and the punctuation a speech engine treats as a pause.
    private val allowed = Regex("^[\\p{L}\\p{N} .,?!:'\\-]+$")

    private fun spokenQuestions(): List<Pair<String, String>> {
        val questions = ArrayList<Pair<String, String>>()
        for (procedure in listOf(CodeReviewProcedure(), PlugTopProcedure())) {
            for (step in procedure.steps) {
                questions += procedure.id + "/" + step.id to step.question
                for (probe in step.probes) questions += procedure.id + "/" + step.id + " probe" to probe
            }
        }
        for (mode in FailureMode.entries) {
            questions += "failure/" + mode.id to mode.question
        }
        return questions
    }

    @Test
    fun `every question spoken aloud is plain enough to read out`() {
        val questions = spokenQuestions()
        assertTrue("there should be questions to check", questions.size > 10)
        for ((label, question) in questions) {
            for (part in TutorSpeech.forSpeech(question)) {
                assertTrue(
                    label + " speaks as \"" + part + "\", which still carries symbols",
                    allowed.matches(part)
                )
                assertTrue(label + " should end with a terminal mark", part.last() in ".?!")
            }
        }
    }
}
