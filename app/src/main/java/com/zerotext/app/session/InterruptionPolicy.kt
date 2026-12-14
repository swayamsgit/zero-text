package com.zerotext.app.session

/**
 * When speaking helps and when it interrupts.
 *
 * The rule the product promises: stay quiet while the person is typing, speak when the code
 * has stopped moving and something is actually wrong. Four things must all be true before a
 * question is spoken, and each has its own reason so the debug screen can say why the app
 * chose silence.
 */
class InterruptionPolicy(
    val staticWindowMs: Long = 2_500L,
    val cooldownMs: Long = 12_000L,
    val maxTargetAgeMs: Long = 3_000L
) {

    data class Input(
        val nowMs: Long,
        val lastCodeChangeAtMs: Long,
        val defectPresent: Boolean,
        val targetPresent: Boolean,
        val targetAgeMs: Long,
        val lastSpokeAtMs: Long,
        val sessionActive: Boolean
    )

    enum class Decision { SPEAK, STAY_QUIET }

    data class Verdict(val decision: Decision, val reason: String) {
        val shouldSpeak: Boolean get() = decision == Decision.SPEAK
    }

    fun evaluate(input: Input): Verdict {
        if (!input.sessionActive) return Verdict(Decision.STAY_QUIET, "session idle")
        if (!input.targetPresent) return Verdict(Decision.STAY_QUIET, "screen not found")
        if (input.targetAgeMs > maxTargetAgeMs) return Verdict(Decision.STAY_QUIET, "screen reading is stale")
        if (!input.defectPresent) return Verdict(Decision.STAY_QUIET, "nothing to point at")
        val sinceChange = input.nowMs - input.lastCodeChangeAtMs
        if (sinceChange < staticWindowMs) {
            return Verdict(Decision.STAY_QUIET, "code still moving (" + sinceChange + "ms)")
        }
        val sinceSpoke = input.nowMs - input.lastSpokeAtMs
        if (sinceSpoke < cooldownMs) {
            return Verdict(Decision.STAY_QUIET, "just spoke (" + sinceSpoke + "ms ago)")
        }
        return Verdict(Decision.SPEAK, "still for " + sinceChange + "ms with a defect on screen")
    }
}
