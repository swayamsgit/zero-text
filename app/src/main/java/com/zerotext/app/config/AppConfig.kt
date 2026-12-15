package com.zerotext.app.config

import android.content.Context
import com.zerotext.app.BuildConfig

/**
 * Single place for every tunable constant. The API key comes from local.properties
 * (git-ignored) at build time and is never stored in the repository.
 */
object AppConfig {

    // --- Gemini Live (verified against ai.google.dev/gemini-api/docs/live) ---
    const val WS_ENDPOINT =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

    // Every provider key comes from local.properties at build time. Nothing else in the
    // app knows a key exists; see docs/MODEL_ROUTING.md for which slot each one fills.
    private const val PREFS = "zerotext_prefs"
    private const val KEY_RUNTIME_API = "runtime_api_key"
    private const val KEY_INTRO_SEEN = "intro_demo_seen"

    val apiKey: String get() = BuildConfig.GEMINI_API_KEY.trim()

    /**
     * The key actually used: one pasted at runtime beats one baked in at build time, so a phone can
     * be given a key without a rebuild, and without the key ever touching the repository.
     */
    fun resolveApiKey(context: Context): String {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_RUNTIME_API, null)
        return stored?.trim().takeUnless { it.isNullOrEmpty() } ?: apiKey
    }

    fun storeRuntimeApiKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_RUNTIME_API, key.trim()).apply()
    }

    fun clearRuntimeApiKey(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_RUNTIME_API).apply()
    }

    fun hasSeenIntroDemo(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_INTRO_SEEN, false)

    fun markIntroDemoSeen(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_INTRO_SEEN, true).apply()
    }

    fun resetIntroDemo(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_INTRO_SEEN).apply()
    }
    val gnaniApiKey: String get() = BuildConfig.GNANI_API_KEY.trim()
    val featherlessApiKey: String get() = BuildConfig.FEATHERLESS_API_KEY.trim()
    val liveModel: String get() = BuildConfig.GEMINI_LIVE_MODEL
    val hasApiKey: Boolean get() = apiKey.isNotEmpty()
    val hasGnaniKey: Boolean get() = gnaniApiKey.isNotEmpty()
    val hasFeatherlessKey: Boolean get() = featherlessApiKey.isNotEmpty()

    /** Which speech slot will actually serve this build, in the documented order. */
    val speechProvider: String
        get() = when {
            hasApiKey -> "gemini-live"
            hasGnaniKey -> "gnani"
            else -> "device-tts"
        }

    // Live API audio contract: input 16 kHz PCM16 LE, output 24 kHz PCM16 LE.
    const val CAPTURE_SAMPLE_RATE = 16_000
    const val PLAYBACK_SAMPLE_RATE = 24_000
    const val CAPTURE_CHUNK_MS = 100

    // Live API accepts images at most 1 FPS.
    const val VISION_FRAME_INTERVAL_MS = 1_000L
    const val VISION_JPEG_QUALITY = 60
    const val VISION_MAX_EDGE_PX = 768

    // Reconnect policy for the duplex session.
    const val RECONNECT_BASE_DELAY_MS = 600L
    const val RECONNECT_MAX_ATTEMPTS = 5

    // How long a drawn diagram stays on screen after the model asks for it.
    const val SCENE_DEFAULT_TTL_MS = 5_000L
}
