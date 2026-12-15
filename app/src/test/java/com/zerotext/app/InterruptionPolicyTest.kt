package com.zerotext.app

import com.zerotext.app.session.InterruptionPolicy
import com.zerotext.app.target.FrameStability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterruptionPolicyTest {

    private val policy = InterruptionPolicy(staticWindowMs = 2_500, cooldownMs = 12_000, maxTargetAgeMs = 6_000)

    private fun input(
        nowMs: Long = 100_000,
        lastCodeChangeAtMs: Long = 90_000,
        defectPresent: Boolean = true,
        targetPresent: Boolean = true,
        targetAgeMs: Long = 200,
        lastSpokeAtMs: Long = 0,
        sessionActive: Boolean = true
    ) = InterruptionPolicy.Input(
        nowMs, lastCodeChangeAtMs, defectPresent, targetPresent, targetAgeMs, lastSpokeAtMs, sessionActive
    )

    @Test
    fun `speaks when the code is still and something is wrong`() {
        val verdict = policy.evaluate(input())
        assertTrue(verdict.shouldSpeak)
    }

    @Test
    fun `stays quiet while the code is still moving`() {
        val verdict = policy.evaluate(input(lastCodeChangeAtMs = 99_500))
        assertFalse(verdict.shouldSpeak)
        assertTrue(verdict.reason.contains("moving"))
    }

    @Test
    fun `stays quiet when nothing is wrong`() {
        assertFalse(policy.evaluate(input(defectPresent = false)).shouldSpeak)
    }

    @Test
    fun `stays quiet when the screen is not in frame`() {
        assertFalse(policy.evaluate(input(targetPresent = false)).shouldSpeak)
    }

    @Test
    fun `stays quiet when the screen reading is stale`() {
        assertFalse(policy.evaluate(input(targetAgeMs = 7_000)).shouldSpeak)
    }

    @Test
    fun `a reading from the previous report cycle still counts as fresh`() {
        // Screen reports arrive every 2.5 s and the model takes a moment, so 4 s old is normal.
        val verdict = policy.evaluate(input(targetAgeMs = 4_000))
        assertTrue(verdict.reason, verdict.shouldSpeak)
    }

    @Test
    fun `respects the cooldown after speaking`() {
        assertFalse(policy.evaluate(input(lastSpokeAtMs = 95_000)).shouldSpeak)
        assertTrue(policy.evaluate(input(lastSpokeAtMs = 80_000)).shouldSpeak)
    }

    @Test
    fun `stays quiet when the session is idle`() {
        assertFalse(policy.evaluate(input(sessionActive = false)).shouldSpeak)
    }

    @Test
    fun `typing is detected as movement and then as stillness`() {
        val stability = FrameStability(threshold = 0.01f, initialChangeAtMs = 1_000)
        val still = ByteArray(64) { 100 }
        stability.observe(still, 1_000)
        stability.observe(still, 1_100)
        assertEquals(1_000L, stability.lastChangeAtMs())

        val typed = ByteArray(64) { if (it % 4 == 0) 40 else 100 }
        stability.observe(typed, 2_000)
        assertEquals(2_000L, stability.lastChangeAtMs())

        stability.observe(typed, 2_400)
        assertEquals(2_000L, stability.lastChangeAtMs())

        val verdict = policy.evaluate(
            input(nowMs = 20_000, lastCodeChangeAtMs = stability.lastChangeAtMs())
        )
        assertTrue(verdict.shouldSpeak)
    }

    @Test
    fun `frame difference is zero for identical buffers`() {
        val buffer = ByteArray(16) { 7 }
        assertEquals(0f, FrameStability.meanAbsDiff(buffer, buffer.copyOf()), 0.0001f)
    }

    @Test
    fun `the floor alone holds a question that arrives too soon`() {
        val policy = InterruptionPolicy(staticWindowMs = 2_500, cooldownMs = 12_000, maxTargetAgeMs = 3_000)
        val tooSoon = policy.cooldownHolds(nowMs = 20_000, lastSpokeAtMs = 11_000)
        assertFalse(tooSoon.shouldSpeak)
        assertTrue(tooSoon.reason, tooSoon.reason.contains("floor"))

        val allowed = policy.cooldownHolds(nowMs = 23_500, lastSpokeAtMs = 11_000)
        assertTrue(allowed.shouldSpeak)
    }
}
