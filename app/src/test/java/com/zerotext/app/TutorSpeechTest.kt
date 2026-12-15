package com.zerotext.app

import com.zerotext.app.voice.TutorSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorSpeechTest {

    @Test
    fun `operators are spoken as words, not symbols`() {
        val spoken = TutorSpeech.normalize("Is line_count == 0 && total != 5?")
        assertFalse("no code symbols should survive: " + spoken, spoken.contains("=="))
        assertFalse(spoken.contains("&&"))
        assertFalse(spoken.contains("_"))
        assertTrue(spoken, spoken.contains("equals"))
        assertTrue(spoken, spoken.contains("is not equal to"))
        assertTrue(spoken, spoken.contains(" and "))
    }

    @Test
    fun `markdown is stripped before speaking`() {
        val spoken = TutorSpeech.normalize("**Which line** is the one that decides `result`?")
        assertFalse(spoken.contains("*"))
        assertFalse(spoken.contains("`"))
        assertTrue(spoken, spoken.startsWith("Which line"))
    }

    @Test
    fun `a question keeps its question mark and gains a stop when it has none`() {
        assertTrue(TutorSpeech.normalize("Which line decides the result").endsWith("."))
        assertTrue(TutorSpeech.normalize("Which line decides the result?").endsWith("?"))
    }

    @Test
    fun `a long question is split so the voice can breathe`() {
        val parts = TutorSpeech.forSpeech(
            "Before you change a single character, what is this block supposed to produce? Look at the return."
        )
        assertEquals(2, parts.size)
        assertTrue(parts[0].endsWith("?"))
    }

    @Test
    fun `empty input speaks nothing`() {
        assertTrue(TutorSpeech.forSpeech("   ").isEmpty())
    }
}
