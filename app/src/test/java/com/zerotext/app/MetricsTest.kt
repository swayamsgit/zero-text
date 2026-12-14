package com.zerotext.app

import com.zerotext.app.metrics.DetectionMetrics
import com.zerotext.app.metrics.LatencyMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetricsTest {

    @Test
    fun `no labels means no rate, not a zero`() {
        val metrics = DetectionMetrics()
        assertNull(metrics.overall().falseNegativeRate)
    }

    @Test
    fun `a missed failure counts as a false negative`() {
        val metrics = DetectionMetrics()
        metrics.labelFailure("seat_conductors", true)
        metrics.observeFailure("seat_conductors", false)
        val counts = metrics.overall()
        assertEquals(1, counts.labelled)
        assertEquals(1, counts.missed)
        assertEquals(1f, counts.falseNegativeRate!!, 0.001f)
    }

    @Test
    fun `a caught failure and a miss give the expected rate`() {
        val metrics = DetectionMetrics()
        repeat(3) {
            metrics.labelFailure("seat_conductors", true)
            metrics.observeFailure("seat_conductors", true)
        }
        metrics.labelFailure("seat_conductors", true)
        metrics.observeFailure("seat_conductors", false)
        val counts = metrics.overall()
        assertEquals(4, counts.labelled)
        assertEquals(3, counts.caught)
        assertEquals(1, counts.missed)
        assertEquals(0.25f, counts.falseNegativeRate!!, 0.001f)
    }

    @Test
    fun `a report without a label is ignored`() {
        val metrics = DetectionMetrics()
        metrics.observeFailure("seat_conductors", true)
        assertEquals(0, metrics.overall().labelled)
    }

    @Test
    fun `an unlabelled correct silence is not a false alarm`() {
        val metrics = DetectionMetrics()
        metrics.labelFailure("strip_cores", false)
        metrics.observeFailure("strip_cores", false)
        val counts = metrics.overall()
        assertEquals(1, counts.correctSilence)
        assertEquals(0, counts.falseAlarms)
    }

    @Test
    fun `latency meter reports percentiles of the recorded window`() {
        val meter = LatencyMeter(10)
        listOf(100L, 200L, 300L, 400L, 500L).forEach { meter.record(it) }
        assertEquals(5, meter.count())
        assertEquals(300L, meter.p50())
        assertEquals(500L, meter.p95())
        assertEquals(500L, meter.last())
    }

    @Test
    fun `latency meter ignores nonsense samples`() {
        val meter = LatencyMeter(4)
        meter.record(0)
        meter.record(-5)
        assertEquals(0, meter.count())
        assertNull(meter.p50())
    }
}
