package com.zerotext.app.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The honest fallback: when the Live session cannot be established, the questions the
 * state machine already knows are spoken by the phone's own TTS engine. Nothing is
 * rendered, so the product still holds its no-text promise with no network at all.
 */
class TtsFallback(context: Context, private val languageTag: String) : TextToSpeech.OnInitListener {

    private val ready = AtomicBoolean(false)
    private var engine: TextToSpeech? = TextToSpeech(context.applicationContext, this)

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.w(TAG, "TTS init failed: $status")
            return
        }
        val tts = engine ?: return
        val locale = runCatching { Locale.forLanguageTag(languageTag) }.getOrDefault(Locale.US)
        val result = tts.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.US)
        }
        tts.setSpeechRate(0.94f)
        tts.setPitch(1.0f)
        ready.set(true)
    }

    fun speak(text: String) {
        val tts = engine ?: return
        if (!ready.get()) return
        runCatching {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "zerotext-" + System.currentTimeMillis())
        }
    }

    fun stop() {
        runCatching { engine?.stop() }
    }

    fun shutdown() {
        ready.set(false)
        runCatching { engine?.stop() }
        runCatching { engine?.shutdown() }
        engine = null
    }

    companion object {
        private const val TAG = "TtsFallback"
    }
}
