package com.zerotext.app.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * A short two-tone cue that plays immediately before anything the on-device voice says.
 *
 * Its job is honesty: when the live session has not come up, the learner should know within a
 * second that this is the offline voice rather than a bad connection to the good one. A tone is
 * the one signal that carries without any text and without any chrome on screen.
 */
class ToneCue(private val scope: CoroutineScope) {

    fun play() {
        scope.launch(Dispatchers.Default) {
            runCatching { render() }.onFailure { Log.w(TAG, "cue failed", it) }
        }
    }

    private fun render() {
        val first = tone(880.0, 70)
        val gap = ByteArray(SAMPLE_RATE / 40 * 2)
        val second = tone(1320.0, 70)
        val pcm = first + gap + second

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep(260)
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun tone(frequency: Double, millis: Int): ByteArray {
        val samples = SAMPLE_RATE * millis / 1000
        val out = ByteArray(samples * 2)
        for (i in 0 until samples) {
            val envelope = 1.0 - (i.toDouble() / samples)
            val value = (sin(2 * PI * frequency * i / SAMPLE_RATE) * envelope * 0.22 * Short.MAX_VALUE).toInt()
            out[i * 2] = (value and 0xFF).toByte()
            out[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return out
    }

    companion object {
        private const val TAG = "ToneCue"
        private const val SAMPLE_RATE = 24_000
    }
}
