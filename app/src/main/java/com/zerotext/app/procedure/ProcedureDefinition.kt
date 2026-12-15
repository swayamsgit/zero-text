package com.zerotext.app.procedure

/**
 * THE SEAM.
 *
 * Everything procedure-specific lives behind this interface. The camera, tracker,
 * renderer, voice session, state machine and metrics know nothing about plugs,
 * tools or wire. To support a new procedure, implement this interface and hand it
 * to [com.zerotext.app.session.CoachEngine] instead of [PlugTopProcedure].
 *
 * Rules the rest of the app relies on:
 *  - [steps] is a fixed, ordered list. The state machine only moves forward.
 *  - Every step has a spoken [ProcedureStep.question]. Questions are asked out loud;
 *    nothing is rendered as text.
 *  - Every step names the failures that belong to it. The vision layer reports those
 *    failures by [FailureMode.id].
 *  - [systemInstruction] is the only text the Live model ever sees about the task.
 *    It must forbid the model from stating steps, and forbid text output entirely.
 */
interface ProcedureDefinition {

    val id: String

    /** Internal label. Never rendered on the live surface; debug and logs only. */
    val displayName: String

    val steps: List<ProcedureStep>

    /** BCP-47 tag for on-device TTS fallback, e.g. "en-IN". */
    val spokenLanguage: String

    /**
     * BCP-47 tag the live voice loop speaks in. The demo speaks Hindi and English, so this is
     * hi-IN while the scripted questions stay English for the TTS fallback to read correctly.
     */
    val liveSpeechLanguage: String get() = "hi-IN"

    /**
     * Setup prompt for the Gemini Live session. It contains [SPEECH_PLACEHOLDER] where the spoken
     * language rule belongs; the instruction is never allowed to hard-code a language, because the
     * voice config and the instruction then disagree and the model picks one at random.
     */
    val systemInstruction: String

    /** The one sentence that tells the model which language to speak, derived from the config. */
    fun speechInstruction(): String {
        val name = when {
            liveSpeechLanguage.startsWith("hi") ->
                "Hindi and English, the way people actually speak in India: Hindi sentences with English technical words left in English"
            liveSpeechLanguage.startsWith("en") -> "English"
            else -> liveSpeechLanguage
        }
        return "One question at a time, under twenty words, spoken in " + name + "."
    }

    /** The instruction with the language rule filled in. This is what the socket receives. */
    fun resolvedSystemInstruction(): String =
        systemInstruction.replace(SPEECH_PLACEHOLDER, speechInstruction())

    /** Function declarations the model may call, as a JSON array string. */
    val toolDeclarationsJson: String

    /**
     * True when the overlay is anchored to a screen seen through the camera rather than to
     * hand landmarks. When true, speech is gated by the interruption policy.
     */
    val requiresScreenTarget: Boolean get() = false

    val totalSteps: Int get() = steps.size

    companion object {
        const val SPEECH_PLACEHOLDER = "{{SPEECH}}"
    }

    fun stepAt(index: Int): ProcedureStep? = steps.getOrNull(index)

    fun stepById(stepId: String): ProcedureStep? = steps.firstOrNull { it.id == stepId }

    fun failuresFor(index: Int): List<FailureMode> = steps.getOrNull(index)?.failures ?: emptyList()
}

/**
 * @param id stable machine id, sent to the model and back.
 * @param internalTitle debug/log label only.
 * @param question the opening question spoken when this step begins.
 * @param probes follow-up questions used when the learner stalls.
 * @param successSignal what the vision layer must report before the state machine advances.
 * @param failures mistakes that belong to this step.
 */
data class ProcedureStep(
    val id: String,
    val internalTitle: String,
    val question: String,
    val probes: List<String>,
    val successSignal: SuccessSignal,
    val failures: List<FailureMode>,
    val requiredConsecutiveObservations: Int = 3
)

/**
 * @param name machine name the vision layer echoes back.
 * @param description what the model is told to look for.
 */
data class SuccessSignal(
    val name: String,
    val description: String
)
