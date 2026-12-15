package com.zerotext.app.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Microphone capture at the rate the Live API expects: 16 kHz mono PCM16.
 * Frames are handed to [onChunk] on a background coroutine and dropped if capture fails.
 */
class AudioCapture(
    private val scope: CoroutineScope,
    private val onChunk: (ByteArray) -> Unit
) {

    private val running = AtomicBoolean(false)
    @Volatile private var record: AudioRecord? = null
    private var echoCanceller: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running.get()) return true
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            Log.w(TAG, "invalid min buffer size: $minBuffer")
            return false
        }
        val bufferSize = maxOf(minBuffer * 2, CHUNK_BYTES * 4)
        // Voice communication first: it is the source the platform builds its echo canceller
        // around, and the tutor is playing out of the same phone's speaker while the microphone is
        // open. Without that, the model hears its own question come back and answers itself.
        val created = createRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, bufferSize)
            ?: createRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, bufferSize)
            ?: return false
        record = created
        enableAudioEffects(created.audioSessionId)
        running.set(true)
        created.startRecording()

        scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(CHUNK_BYTES)
            while (isActive && running.get()) {
                val read = try {
                    created.read(buffer, 0, buffer.size)
                } catch (t: Throwable) {
                    Log.w(TAG, "read failed", t)
                    -1
                }
                if (read > 0) {
                    onChunk(buffer.copyOf(read))
                } else if (read < 0) {
                    break
                }
            }
        }
        return true
    }

    private fun createRecord(source: Int, bufferSize: Int): AudioRecord? {
        val created = try {
            AudioRecord(
                source,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
        } catch (t: Throwable) {
            Log.w(TAG, "could not create AudioRecord for source " + source, t)
            return null
        }
        if (created.state != AudioRecord.STATE_INITIALIZED) {
            created.release()
            return null
        }
        return created
    }

    /** Both effects are optional: a phone without them still records, it just hears itself more. */
    private fun enableAudioEffects(sessionId: Int) {
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceller = runCatching {
                AcousticEchoCanceler.create(sessionId)?.also { it.enabled = true }
            }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = runCatching {
                NoiseSuppressor.create(sessionId)?.also { it.enabled = true }
            }.getOrNull()
        }
        Log.i(TAG, "echo canceller " + (echoCanceller?.enabled == true) +
            ", noise suppressor " + (noiseSuppressor?.enabled == true))
    }

    fun stop() {
        running.set(false)
        runCatching { echoCanceller?.release() }
        echoCanceller = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        val current = record ?: return
        record = null
        runCatching { current.stop() }
        runCatching { current.release() }
    }

    companion object {
        private const val TAG = "AudioCapture"
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_MS = 100
        private const val CHUNK_BYTES = SAMPLE_RATE * CHUNK_MS / 1000 * 2
    }
}
