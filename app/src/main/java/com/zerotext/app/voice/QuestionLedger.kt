package com.zerotext.app.voice

/**
 * Keeps the tutor from saying the same sentence twice.
 *
 * A state machine can re-enter the same step, and a fallback voice has no memory of what it just
 * said, so the same question can be spoken twice in a row. He would hear that as a machine stuck
 * on a loop. This remembers what was actually spoken and refuses an exact repeat inside a short
 * window, then allows it again, because re-asking a question the learner is stuck on is right
 * once some time has passed.
 *
 * Pure, so the rule is tested off device.
 */
class QuestionLedger(private val repeatWindowMs: Long = 45_000L) {

    private var lastText: String = ""
    private var lastAtMs: Long = Long.MIN_VALUE

    /** @return true when this question should be spoken now. */
    fun shouldSpeak(text: String, nowMs: Long): Boolean {
        val spoken = normalise(text)
        if (spoken.isEmpty()) return false
        if (spoken != lastText) return true
        return nowMs - lastAtMs >= repeatWindowMs
    }

    /** Records that the question was spoken, so the next identical one can be held back. */
    fun remember(text: String, nowMs: Long) {
        lastText = normalise(text)
        lastAtMs = nowMs
    }

    fun reset() {
        lastText = ""
        lastAtMs = Long.MIN_VALUE
    }

    private fun normalise(text: String): String = text.trim().lowercase().replace(Regex("\\s+"), " ")
}
