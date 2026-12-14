package com.zerotext.app.metrics

/**
 * False-negative accounting for the failure detector.
 *
 * A false negative is the expensive one: the learner made a mistake, the app stayed quiet.
 * Ground truth has to come from outside the detector, so a labelled run works like this:
 *   1. the operator labels the current frame ("failure present" / "not present") from the
 *      debug screen, or from a bench-test checklist;
 *   2. the detector reports what it saw for the same step;
 *   3. [labelFailure] and [observeFailure] pair the two and the rate falls out.
 * Until labels exist the rate is null, not zero. The README says the same thing.
 */
class DetectionMetrics {

    data class Counts(
        var labelled: Int = 0,
        var caught: Int = 0,
        var missed: Int = 0,
        var falseAlarms: Int = 0,
        var correctSilence: Int = 0
    ) {
        val falseNegativeRate: Float?
            get() {
                val denominator = caught + missed
                return if (denominator == 0) null else missed.toFloat() / denominator
            }

        val falsePositiveRate: Float?
            get() {
                val denominator = falseAlarms + correctSilence
                return if (denominator == 0) null else falseAlarms.toFloat() / denominator
            }
    }

    private val byStep = LinkedHashMap<String, Counts>()
    private val pendingLabel = HashMap<String, Boolean>()
    private val lock = Any()

    /** Ground truth for the current frame of [stepId]. */
    fun labelFailure(stepId: String, present: Boolean) = synchronized(lock) {
        pendingLabel[stepId] = present
    }

    /** What the detector reported for [stepId]. Paired with the pending label, if any. */
    fun observeFailure(stepId: String, reported: Boolean) = synchronized(lock) {
        val truth = pendingLabel.remove(stepId) ?: return@synchronized
        val counts = byStep.getOrPut(stepId) { Counts() }
        counts.labelled++
        when {
            truth && reported -> counts.caught++
            truth && !reported -> counts.missed++
            !truth && reported -> counts.falseAlarms++
            else -> counts.correctSilence++
        }
    }

    fun countsFor(stepId: String): Counts = synchronized(lock) { byStep[stepId] ?: Counts() }

    fun summary(): Map<String, Counts> = synchronized(lock) { LinkedHashMap(byStep) }

    fun overall(): Counts = synchronized(lock) {
        val total = Counts()
        for (counts in byStep.values) {
            total.labelled += counts.labelled
            total.caught += counts.caught
            total.missed += counts.missed
            total.falseAlarms += counts.falseAlarms
            total.correctSilence += counts.correctSilence
        }
        total
    }

    fun reset() = synchronized(lock) {
        byStep.clear()
        pendingLabel.clear()
    }
}
