package com.zerotext.app.procedure

/** Everything that can move the procedure forward. Pure Kotlin: unit-testable off device. */
sealed interface CoachEvent {
    /** What the vision layer saw on the current frame. */
    data class VisionReport(
        val stepId: String,
        val satisfied: Boolean,
        val failures: List<FailureMode>,
        val confidence: Float = 0f
    ) : CoachEvent

    /** Nothing has happened for a while: ask a follow-up question. */
    data object Nudge : CoachEvent

    /** Debug only: force the machine forward. */
    data class ManualAdvance(val reason: String) : CoachEvent

    data object Reset : CoachEvent
}

/** What the app should do in response. */
sealed interface CoachEffect {
    data class Ask(val text: String, val stepId: String, val kind: AskKind) : CoachEffect
    data class Warn(val mode: FailureMode, val text: String, val stepId: String) : CoachEffect
    data class Advanced(val fromIndex: Int, val toIndex: Int, val stepId: String) : CoachEffect
    data class Completed(val stepId: String) : CoachEffect
}

enum class AskKind { OPENING, PROBE, REPEAT }

data class CoachState(
    val stepIndex: Int = 0,
    val stepId: String = "",
    val consecutiveSatisfied: Int = 0,
    val completed: Boolean = false,
    val failureStreak: Map<FailureMode, Int> = emptyMap(),
    val probeIndex: Int = 0,
    val warningsIssued: Int = 0,
    val reportsSeen: Int = 0
)

/**
 * The five-step procedure as a deterministic machine.
 *
 * Rules:
 *  - it only ever moves forward;
 *  - a step completes after [ProcedureStep.requiredConsecutiveObservations] consecutive
 *    reports that agree the step is done AND report no failures, so a single lucky frame
 *    cannot skip a step;
 *  - a failure must be reported twice in a row before the learner hears about it, so a
 *    single bad frame does not interrupt them;
 *  - the same failure stops being re-warned after [MAX_WARNINGS_PER_STEP], so the learner
 *    is not nagged while they are fixing it.
 */
class ProcedureStateMachine(private val definition: ProcedureDefinition) {

    private val lock = Any()
    private var state = CoachState(stepId = definition.steps.firstOrNull()?.id ?: "")
    private val warnedThisStep = HashSet<FailureMode>()

    fun state(): CoachState = synchronized(lock) { state }

    fun currentStep(): ProcedureStep? = definition.stepAt(state().stepIndex)

    /** Called once when the session opens: asks the first question. */
    fun start(): List<CoachEffect> = synchronized(lock) {
        val step = definition.stepAt(state.stepIndex) ?: return emptyList()
        listOf(CoachEffect.Ask(step.question, step.id, AskKind.OPENING))
    }

    fun onEvent(event: CoachEvent): List<CoachEffect> = synchronized(lock) {
        when (event) {
            is CoachEvent.Reset -> resetLocked()
            is CoachEvent.Nudge -> nudgeLocked()
            is CoachEvent.ManualAdvance -> advanceLocked(event.reason)
            is CoachEvent.VisionReport -> reportLocked(event)
        }
    }

    private fun resetLocked(): List<CoachEffect> {
        state = CoachState(stepId = definition.steps.firstOrNull()?.id ?: "")
        warnedThisStep.clear()
        val step = definition.stepAt(0) ?: return emptyList()
        return listOf(CoachEffect.Ask(step.question, step.id, AskKind.OPENING))
    }

    private fun reportLocked(report: CoachEvent.VisionReport): List<CoachEffect> {
        if (state.completed) return emptyList()
        val step = definition.stepAt(state.stepIndex) ?: return emptyList()
        if (report.stepId != step.id) {
            // Stale or off-step report: ignore rather than advance on the wrong evidence.
            return emptyList()
        }
        state = state.copy(reportsSeen = state.reportsSeen + 1)

        val effects = ArrayList<CoachEffect>(2)
        val failures = report.failures.filter { step.failures.contains(it) }.toSet()
        val streaks = HashMap<FailureMode, Int>()
        for (mode in step.failures) {
            val previous = state.failureStreak[mode] ?: 0
            val next = if (failures.contains(mode)) previous + 1 else 0
            if (next > 0) streaks[mode] = next
        }
        state = state.copy(failureStreak = streaks)

        if (failures.isEmpty() && report.satisfied) {
            val streak = state.consecutiveSatisfied + 1
            if (streak >= step.requiredConsecutiveObservations) {
                return advanceLocked("vision:${step.successSignal.name}")
            }
            state = state.copy(consecutiveSatisfied = streak)
            return emptyList()
        }

        state = state.copy(consecutiveSatisfied = 0)
        if (failures.isNotEmpty()) {
            val loudest = failures.maxByOrNull { streaks[it] ?: 0 } ?: return emptyList()
            val streak = streaks[loudest] ?: 0
            if (streak >= FAILURE_WARN_THRESHOLD &&
                warnedThisStep.size < MAX_WARNINGS_PER_STEP &&
                warnedThisStep.add(loudest)
            ) {
                state = state.copy(warningsIssued = state.warningsIssued + 1)
                effects += CoachEffect.Warn(loudest, loudest.question, step.id)
            }
        }
        return effects
    }

    private fun nudgeLocked(): List<CoachEffect> {
        if (state.completed) return emptyList()
        val step = definition.stepAt(state.stepIndex) ?: return emptyList()
        val probes = step.probes
        if (probes.isEmpty()) {
            return listOf(CoachEffect.Ask(step.question, step.id, AskKind.REPEAT))
        }
        val index = state.probeIndex % probes.size
        state = state.copy(probeIndex = index + 1)
        return listOf(CoachEffect.Ask(probes[index], step.id, AskKind.PROBE))
    }

    private fun advanceLocked(reason: String): List<CoachEffect> {
        val from = definition.stepAt(state.stepIndex) ?: return emptyList()
        val nextIndex = state.stepIndex + 1
        warnedThisStep.clear()
        if (nextIndex >= definition.totalSteps) {
            state = state.copy(
                completed = true,
                consecutiveSatisfied = 0,
                failureStreak = emptyMap()
            )
            return listOf(CoachEffect.Completed(from.id))
        }
        val next = definition.stepAt(nextIndex)!!
        state = state.copy(
            stepIndex = nextIndex,
            stepId = next.id,
            consecutiveSatisfied = 0,
            failureStreak = emptyMap(),
            probeIndex = 0,
            warningsIssued = 0
        )
        return listOf(
            CoachEffect.Advanced(state.stepIndex - 1, state.stepIndex, next.id),
            CoachEffect.Ask(next.question, next.id, AskKind.OPENING)
        )
    }

    companion object {
        const val FAILURE_WARN_THRESHOLD = 2
        const val MAX_WARNINGS_PER_STEP = 3
    }
}
