package com.zerotext.app.config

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
    val apiKey: String get() = BuildConfig.GEMINI_API_KEY.trim()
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
