package com.zerotext.app.vision

import android.graphics.Bitmap

/**
 * Downscales a frame to a tiny greyscale buffer. Comparing those buffers is how the app knows
 * the code is still moving, and it costs almost nothing per frame.
 */
object LumaSampler {

    const val WIDTH = 64
    const val HEIGHT = 36

    fun sample(bitmap: Bitmap): ByteArray {
        val scaled = Bitmap.createScaledBitmap(bitmap, WIDTH, HEIGHT, true)
        val pixels = IntArray(WIDTH * HEIGHT)
        scaled.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        if (scaled !== bitmap) scaled.recycle()
        val luma = ByteArray(pixels.size)
        for (i in pixels.indices) {
            val pixel = pixels[i]
            val red = (pixel shr 16) and 0xFF
            val green = (pixel shr 8) and 0xFF
            val blue = pixel and 0xFF
            luma[i] = ((red * 77 + green * 150 + blue * 29) shr 8).toByte()
        }
        return luma
    }
}
