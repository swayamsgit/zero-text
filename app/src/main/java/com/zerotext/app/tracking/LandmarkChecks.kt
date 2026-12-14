package com.zerotext.app.tracking

/**
 * What hand landmarks can honestly tell you. They give grip shape, steadiness and where
 * the fingers are, which is enough to anchor a drawing to the tool and to know the hand is
 * present and still. They cannot tell you which terminal a core is screwed into: that is
 * the vision model's job. Keeping the two separate stops the app from claiming more than
 * the tracking can see.
 */
object LandmarkChecks {

    /** Pinch distance between thumb tip and index tip, in normalised frame units. */
    fun pinchDistance(hand: Hand): Float = hand.distance(Hand.THUMB_TIP, Hand.INDEX_TIP)

    /** Distance across the palm, used to normalise the pinch so it does not depend on hand size. */
    fun palmSpan(hand: Hand): Float = hand.distance(Hand.WRIST, Hand.MIDDLE_MCP)

    fun pinchRatio(hand: Hand): Float {
        val span = palmSpan(hand)
        return if (span <= 1e-4f) Float.NaN else pinchDistance(hand) / span
    }

    /** True when the fingers are closed around something rather than spread open. */
    fun looksGripping(hand: Hand): Boolean {
        val ratio = pinchRatio(hand)
        return !ratio.isNaN() && ratio < 0.45f
    }

    /** Mean movement of the wrist between two frames, in normalised units. */
    fun wristJitter(previous: HandFrame?, current: HandFrame): Float {
        val before = previous?.primary()?.at(Hand.WRIST) ?: return Float.NaN
        val after = current.primary()?.at(Hand.WRIST) ?: return Float.NaN
        val dx = after.x - before.x
        val dy = after.y - before.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    fun describe(frame: HandFrame?): String {
        val hand = frame?.primary() ?: return "no hand"
        return "pinch=" + "%.3f".format(pinchDistance(hand)) +
            " palm=" + "%.3f".format(palmSpan(hand)) +
            " grip=" + looksGripping(hand)
    }
}
