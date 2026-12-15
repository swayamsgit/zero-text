package com.zerotext.app.voice

/**
 * Turns a written question into something worth hearing.
 *
 * A phone reading a string announces "line underscore count equals equals zero". A tutor says
 * "line count equals zero" and pauses. This does the small amount of cleaning that makes the
 * offline voice sound spoken rather than printed, and splits the question so the engine can
 * breathe between sentences.
 *
 * Pure functions, so the wording rules are tested off device.
 */
object TutorSpeech {

    private val OPERATOR_WORDS = listOf(
        "==" to " equals ",
        "!=" to " is not equal to ",
        "<=" to " less than or equal to ",
        ">=" to " greater than or equal to ",
        "->" to " gives ",
        "=>" to " gives ",
        "&&" to " and ",
        "||" to " or ",
        "%" to " percent ",
        "~" to " about "
    )

    /** Cleaned for speaking: no markdown, no punctuation read aloud, operators as words. */
    fun normalize(raw: String): String {
        // Markdown first: a doubled asterisk is emphasis, not exponentiation. Reading it as
        // "to the power of" was exactly the printed-not-spoken problem this function exists for.
        var text = raw
            .replace("```", " ")
            .replace("`", "")
            .replace("**", "")
            .replace("__", "")
            .replace("#", " ")
            .replace("*", "")
        for ((symbol, words) in OPERATOR_WORDS) {
            text = text.replace(symbol, words)
        }
        text = text
            .replace("_", " ")
            .replace("<", "")
            .replace(">", "")
            .replace("\n", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (text.isEmpty()) return text
        val last = text.last()
        if (last != '.' && last != '!' && last != '?' && last != ':') text += "."
        return text
    }

    /**
     * One sentence per entry, so each can be spoken on its own with a breath between.
     * Questions keep their question mark, which is what makes the engine lift its pitch.
     */
    fun sentences(normalized: String): List<String> {
        if (normalized.isBlank()) return emptyList()
        val out = ArrayList<String>(2)
        val current = StringBuilder()
        for (character in normalized) {
            current.append(character)
            if (character == '.' || character == '!' || character == '?') {
                val sentence = current.toString().trim()
                if (sentence.any { it.isLetterOrDigit() }) out += sentence
                current.setLength(0)
            }
        }
        val rest = current.toString().trim()
        if (rest.any { it.isLetterOrDigit() }) out += rest
        return out
    }

    /** Normalise and split in one step, which is what the speaker actually wants. */
    fun forSpeech(raw: String): List<String> = sentences(normalize(raw))
}
