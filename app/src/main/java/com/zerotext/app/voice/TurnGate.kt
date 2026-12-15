package com.zerotext.app.voice

/**
 * Decides which model turns are allowed to reach the speaker.
 *
 * The problem it solves, seen in a real session: after the app answers three tool calls, the model
 * speaks once per call, so the learner hears the same question three times. The fix is a budget of
 * one spoken turn per thing that deserves one: the app asking a question, or the learner speaking.
 *
 * Pure Kotlin, so the rule can be tested without a socket or a speaker.
 */
class TurnGate {

    private var inTurn = false
    private var playing = false
    private var allowed = true

    /** The app asked a question, so one turn may be heard. */
    fun onAsked() {
        allowed = true
        // A question starts a new turn, even if a dropped one never closed properly.
        inTurn = false
        playing = false
    }

    /** The learner is speaking, so the model answering is wanted. */
    fun onVoiceActivity() {
        allowed = true
        inTurn = false
        playing = false
    }

    /** True while a turn the learner can actually hear is playing. */
    val isPlaying: Boolean get() = inTurn && playing

    /** @return true when this chunk belongs to a turn that should be heard. */
    fun onAudioChunk(): Boolean {
        if (!inTurn) {
            inTurn = true
            playing = allowed
            allowed = false
        }
        return playing
    }

    fun onTurnComplete() {
        inTurn = false
        playing = false
    }

    fun onInterrupted() {
        inTurn = false
        playing = false
    }

    fun isPlayingTurn(): Boolean = playing
}
