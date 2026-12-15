package com.zerotext.app.vision

import android.graphics.Bitmap

/**
 * Downscales a frame to a tiny greyscale buffer. Comparing those buffers is how the app knows
 * the code is still moving, and it costs almost nothing per frame.
 */
object LumaSampler {

    const val WIDTH = 64
    const val HEIGHT = 36

    /**
     * The same small buffer, taken from one rectangle of the frame instead of all of it.
     * Judging stillness on the code area rather than the whole picture is what lets a single
     * typed character show up: the same 64 by 36 cells now cover the screen, not the room.
     */
    fun sampleRect(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int): ByteArray {
        val safeLeft = left.coerceIn(0, bitmap.width - 1)
        val safeTop = top.coerceIn(0, bitmap.height - 1)
        val safeRight = right.coerceIn(safeLeft + 1, bitmap.width)
        val safeBottom = bottom.coerceIn(safeTop + 1, bitmap.height)
        val crop = Bitmap.createBitmap(bitmap, safeLeft, safeTop, safeRight - safeLeft, safeBottom - safeTop)
        return try {
            sample(crop)
        } finally {
            if (crop !== bitmap) crop.recycle()
        }
    }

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
