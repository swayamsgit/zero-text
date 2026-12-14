package com.zerotext.app.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Plays the model's speech: raw PCM16 LE at 24 kHz, streamed as it arrives.
 * [flush] is what makes barge-in work: the model says it was interrupted, and the
 * queued audio for the previous turn is dropped instead of finishing out loud.
 */
class AudioPlayback {

    private val ready = AtomicBoolean(false)
    @Volatile private var track: AudioTrack? = null

    fun start(): Boolean {
        if (ready.get()) return true
        val minBuffer = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return false
        val created = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuffer * 2, 8192))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (t: Throwable) {
            Log.w(TAG, "could not create AudioTrack", t)
            return false
        }
        track = created
        created.play()
        ready.set(true)
        return true
    }

    fun write(pcm: ByteArray) {
        val current = track ?: return
        if (!ready.get()) return
        runCatching { current.write(pcm, 0, pcm.size) }
    }

    fun flush() {
        val current = track ?: return
        runCatching {
            current.pause()
            current.flush()
            current.play()
        }
    }

    fun stop() {
        ready.set(false)
        val current = track ?: return
        track = null
        runCatching { current.pause() }
        runCatching { current.flush() }
        runCatching { current.release() }
    }

    companion object {
        private const val TAG = "AudioPlayback"
        const val SAMPLE_RATE = 24_000
        const val STREAM_TYPE = AudioManager.STREAM_MUSIC
    }
}
