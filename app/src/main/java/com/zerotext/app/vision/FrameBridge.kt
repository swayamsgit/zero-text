package com.zerotext.app.vision

import android.graphics.Bitmap
import android.util.Log
import java.io.ByteArrayOutputStream

/**
 * Turns camera frames into the JPEG the Live model can see, at most one per second
 * (the API's limit for image input) and downscaled so a mobile uplink keeps up.
 */
class FrameBridge(
    private val maxEdgePx: Int = 768,
    private val quality: Int = 60,
    private val intervalMs: Long = 1_000L
) {

    private var lastSentAtMs = 0L
    private var framesSent = 0L

    fun maybeEncode(bitmap: Bitmap, nowMs: Long = System.currentTimeMillis()): ByteArray? {
        if (nowMs - lastSentAtMs < intervalMs) return null
        lastSentAtMs = nowMs
        val scaled = scale(bitmap)
        val stream = ByteArrayOutputStream()
        val ok = runCatching { scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream) }
            .getOrDefault(false)
        if (scaled !== bitmap) scaled.recycle()
        if (!ok) {
            Log.w(TAG, "jpeg encode failed")
            return null
        }
        framesSent++
        return stream.toByteArray()
    }

    fun framesSent(): Long = framesSent

    fun reset() {
        lastSentAtMs = 0L
        framesSent = 0L
    }

    private fun scale(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxEdgePx) return bitmap
        val ratio = maxEdgePx.toFloat() / longest
        val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    companion object {
        private const val TAG = "FrameBridge"
    }
}
