package com.zerotext.app.metrics

/** Rolling latency window, so the debug screen can show p50 and p95 without keeping history. */
class LatencyMeter(private val windowSize: Int = 64) {

    private val samples = ArrayDeque<Long>()

    @Synchronized
    fun record(millis: Long) {
        if (millis <= 0L) return
        samples.addLast(millis)
        while (samples.size > windowSize) samples.removeFirst()
    }

    @Synchronized
    fun last(): Long? = samples.lastOrNull()

    @Synchronized
    fun count(): Int = samples.size

    @Synchronized
    fun p50(): Long? = percentile(0.50)

    @Synchronized
    fun p95(): Long? = percentile(0.95)

    @Synchronized
    fun clear() = samples.clear()

    private fun percentile(fraction: Double): Long? {
        if (samples.isEmpty()) return null
        val sorted = samples.sorted()
        val index = kotlin.math.ceil((sorted.size - 1) * fraction).toInt().coerceIn(0, sorted.size - 1)
        return sorted[index]
    }
}
