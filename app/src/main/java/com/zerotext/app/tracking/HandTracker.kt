package com.zerotext.app.tracking

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.io.Closeable

/**
 * Thin wrapper over MediaPipe Tasks Hand Landmarker in LIVE_STREAM mode.
 * One instance per camera session; call [close] when the session ends.
 */
class HandTracker(
    context: Context,
    private val onFrame: (HandFrame) -> Unit,
    private val onError: (String) -> Unit
) : Closeable {

    private val landmarker: HandLandmarker
    @Volatile private var lastTimestampMs = 0L
    @Volatile private var closed = false

    init {
        val base = BaseOptions.builder()
            .setModelAssetPath(MODEL_ASSET)
            .build()
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(base)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(MAX_HANDS)
            .setMinHandDetectionConfidence(0.5f)
            .setMinHandPresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .setResultListener(::handleResult)
            .setErrorListener { error ->
                Log.w(TAG, "landmarker error", error)
                onError(error.message ?: "landmarker error")
            }
            .build()
        landmarker = HandLandmarker.createFromOptions(context, options)
    }

    /**
     * Submit an upright frame. Timestamps must strictly increase for LIVE_STREAM,
     * so a frame that arrives out of order is dropped rather than crashing the graph.
     */
    fun submit(bitmap: Bitmap, timestampMs: Long) {
        if (closed) return
        val ts = if (timestampMs <= lastTimestampMs) lastTimestampMs + 1 else timestampMs
        lastTimestampMs = ts
        val image: MPImage = BitmapImageBuilder(bitmap).build()
        try {
            landmarker.detectAsync(image, ts)
        } catch (t: Throwable) {
            Log.w(TAG, "detectAsync failed", t)
        }
    }

    private fun handleResult(result: HandLandmarkerResult, input: MPImage) {
        val hands = ArrayList<Hand>(result.landmarks().size)
        val handedness = result.handednesses()
        result.landmarks().forEachIndexed { index, points ->
            val category = handedness.getOrNull(index)?.firstOrNull()
            val mapped = points.map { Landmark(it.x(), it.y(), it.z()) }
            hands += Hand(
                handedness = category?.categoryName() ?: "Unknown",
                score = category?.score() ?: 0f,
                landmarks = mapped
            )
        }
        val width = input.width
        val height = input.height
        onFrame(HandFrame(hands, System.currentTimeMillis(), width, height))
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { landmarker.close() }
    }

    companion object {
        private const val TAG = "HandTracker"
        private const val MODEL_ASSET = "hand_landmarker.task"
        private const val MAX_HANDS = 2
    }
}
