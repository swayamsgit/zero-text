package com.zerotext.app.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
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
        // The best voice this phone has for the language, preferring quality over a network call
        // so the offline case still sounds like a person rather than a default robot.
        runCatching { bestVoice(tts, locale) }.getOrNull()?.let { voice ->
            runCatching { tts.voice = voice }
        }
        tts.setSpeechRate(0.92f)
        tts.setPitch(1.0f)
        ready.set(true)
    }

    /**
     * Speaks the question one sentence at a time with a short breath between, which is what makes
     * a tutor sound like it is thinking rather than reading a line off a screen.
     */
    fun speak(text: String) {
        val tts = engine ?: return
        if (!ready.get()) return
        val parts = TutorSpeech.forSpeech(text)
        if (parts.isEmpty()) return
        runCatching {
            for ((index, part) in parts.withIndex()) {
                val queue = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                tts.speak(part, queue, null, "zerotext-" + System.currentTimeMillis() + "-" + index)
                if (index < parts.lastIndex) {
                    tts.playSilentUtterance(SENTENCE_PAUSE_MS, TextToSpeech.QUEUE_ADD, null)
                }
            }
        }
    }

    private fun bestVoice(tts: TextToSpeech, locale: Locale): Voice? =
        tts.voices
            ?.filter { it.locale.language.equals(locale.language, ignoreCase = true) }
            ?.sortedWith(
                compareByDescending<Voice> { it.quality }
                    .thenBy { if (it.isNetworkConnectionRequired) 1 else 0 }
            )
            ?.firstOrNull()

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
        /** A breath between sentences, short enough to stay one thought. */
        private const val SENTENCE_PAUSE_MS = 260L
    }
}
