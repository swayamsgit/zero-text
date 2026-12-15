package com.zerotext.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * CameraX preview plus the analysis stream that feeds hand tracking and the
 * (throttled) vision path. The analyser never blocks the camera: it drops frames
 * while a conversion is in flight and only hands out frames the caller asked for.
 */
class CameraSession(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val previewView: PreviewView,
    private val onFrame: (bitmap: Bitmap, rotationDegrees: Int, timestampMs: Long) -> Unit
) {

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    @Volatile private var provider: ProcessCameraProvider? = null
    @Volatile private var running = false

    fun start(useFrontCamera: Boolean = false) {
        if (running) return
        running = true
        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        previewView.scaleType = PreviewView.ScaleType.FILL_CENTER

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                bind(future.get(), useFrontCamera)
            } catch (t: Throwable) {
                Log.e(TAG, "camera bind failed", t)
                running = false
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun bind(cameraProvider: ProcessCameraProvider, useFrontCamera: Boolean) {
        provider = cameraProvider

        // One aspect ratio for the preview and for the frames the overlay is measured against.
        // If the preview picks its own default (often 4:3) while analysis runs at 16:9, the two are
        // cropped differently by the same fill-the-view rule and every mark lands off its line.
        val resolution = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(1280, 720),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val preview = Preview.Builder()
            .setResolutionSelector(resolution)
            .build()
            .also { it.setSurfaceProvider(previewView.surfaceProvider) }

        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolution)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()

        analysis.setAnalyzer(executor) { proxy -> analyse(proxy) }

        val selector = if (useFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        try {
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
        } catch (t: Throwable) {
            Log.e(TAG, "use case binding failed", t)
        }
    }

    private fun analyse(proxy: ImageProxy) {
        if (!busy.compareAndSet(false, true)) {
            proxy.close()
            return
        }
        try {
            val rotation = proxy.imageInfo.rotationDegrees
            val timestamp = proxy.imageInfo.timestamp / 1_000_000L
            val raw = ImageProxyConverter.toBitmap(proxy)
            if (raw != null) {
                val upright = ImageProxyConverter.rotate(raw, rotation)
                onFrame(upright, 0, timestamp)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "frame conversion failed", t)
        } finally {
            busy.set(false)
            proxy.close()
        }
    }

    fun stop() {
        running = false
        runCatching { provider?.unbindAll() }
        provider = null
        executor.shutdown()
    }

    companion object {
        private const val TAG = "CameraSession"
    }
}
