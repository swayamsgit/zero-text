package com.zerotext.app.voice

import android.content.Context
import android.util.Log
import com.zerotext.app.config.AppConfig
import com.zerotext.app.metrics.LatencyMeter
import com.zerotext.app.procedure.ProcedureDefinition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * The duplex voice path, with its failure modes made explicit.
 *
 * Modes:
 *  - CONNECTING: socket opening, setup sent, waiting for setupComplete.
 *  - LIVE: mic streaming in, model audio streaming out, tool calls routed to the coach.
 *  - FALLBACK: the Live session could not be held open (no key, repeated failures, or the
 *    server rotating the session). Questions are spoken by on-device TTS instead, so the
 *    learner is never left in silence.
 *  - ERROR: unrecoverable and the fallback could not start either.
 *
 * Reconnects use capped exponential backoff plus the resumption handle the server hands
 * out, so a dropped socket continues the conversation instead of restarting it.
 */
class VoiceSession(
    private val context: Context,
    private val scope: CoroutineScope,
    private val procedure: ProcedureDefinition,
    private val onToolCalls: (List<LiveFunctionCall>) -> Unit
) {

    enum class Mode { IDLE, CONNECTING, LIVE, FALLBACK, ERROR }

    data class State(
        val mode: Mode = Mode.IDLE,
        val detail: String = "",
        val attempts: Int = 0,
        val micLive: Boolean = false,
        val resumable: Boolean = false
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    val roundTrip = LatencyMeter(48)

    private val capture = AudioCapture(scope) { chunk -> onMicChunk(chunk) }
    private val playback = AudioPlayback()
    private val tts = TtsFallback(context, procedure.spokenLanguage)
    private val toneCue = ToneCue(scope)
    private var client: GeminiLiveClient? = null
    private var resumptionHandle: String? = null
    private val attemptCount = AtomicInteger(0)
    private val totalReconnects = AtomicInteger(0)
    private var liveSinceAt = 0L
    private val turnGate = TurnGate()
    private var reconnectJob: Job? = null
    private var activeStepLine: String = ""
    private var running = false
    private var lastMicAt: Long = 0L

    fun start() {
        if (running) return
        running = true
        if (AppConfig.resolveApiKey(context).isEmpty()) {
            // Nothing was lost: there was never a link. Announcing "I lost the voice link" on a
            // fresh install is the first thing a new learner would hear, and it is not true.
            startFallback("no key yet, so the phone's own voice asks the questions", speakNotice = false)
            return
        }
        connect()
    }

    private fun connect() {
        _state.value = _state.value.copy(mode = Mode.CONNECTING, detail = "opening live session")
        val config = LiveConfig(
            apiKey = AppConfig.resolveApiKey(context),
            model = AppConfig.liveModel,
            systemInstruction = procedure.resolvedSystemInstruction(),
            toolDeclarationsJson = procedure.toolDeclarationsJson,
            languageCode = procedure.liveSpeechLanguage
        )
        val created = GeminiLiveClient(config)
        client = created
        created.connect(resumptionHandle, ::handleEvent)
    }

    private fun handleEvent(event: LiveEvent) {
        when (event) {
            is LiveEvent.SetupComplete -> {
                val now = System.currentTimeMillis()
                // Only a session that actually held for a while clears the budget, so a server that
                // accepts the setup and then immediately drops us cannot reconnect forever.
                if (liveSinceAt > 0L && now - liveSinceAt >= STABLE_SESSION_MS) {
                    totalReconnects.set(0)
                }
                liveSinceAt = now
                attemptCount.set(0)
                playback.start()
                capture.start()
                _state.value = State(
                    mode = Mode.LIVE,
                    detail = "live",
                    attempts = 0,
                    micLive = true,
                    resumable = !resumptionHandle.isNullOrBlank()
                )
                if (activeStepLine.isNotEmpty()) client?.sendText(activeStepLine)
            }
            is LiveEvent.Audio -> {
                if (turnGate.onAudioChunk()) {
                    if (lastMicAt > 0L) roundTrip.record(System.currentTimeMillis() - lastMicAt)
                    playback.write(event.pcm)
                }
            }
            is LiveEvent.TurnComplete -> turnGate.onTurnComplete()
            is LiveEvent.VoiceActivity -> turnGate.onVoiceActivity()
            is LiveEvent.Interrupted -> {
                playback.flush()
                turnGate.onInterrupted()
            }
            is LiveEvent.ToolCall -> onToolCalls(event.calls)
            is LiveEvent.ResumptionHandle -> {
                resumptionHandle = event.handle
                _state.value = _state.value.copy(resumable = true)
            }
            is LiveEvent.GoAway -> {
                Log.i(TAG, "server goAway in " + event.millisLeft + "ms, reconnecting")
                scheduleReconnect(maxOf(0L, event.millisLeft - 1_500L), "server rotating the session")
            }
            is LiveEvent.Closed -> {
                if (running && isKeyRejection(event.reason)) {
                    // A key with a typo will never work, and retrying it five times only makes him
                    // wait for the fallback. Go straight to the phone's voice and say what happened.
                    startFallback("the key was rejected, so the live voice cannot start")
                } else if (running) {
                    scheduleReconnect(null, "socket closed (" + event.code + ")")
                }
            }
            is LiveEvent.Failed -> {
                if (running) scheduleReconnect(null, "socket failed: " + event.message)
            }
            is LiveEvent.Usage -> Unit
        }
    }

    /** True when the server closed us because the API key itself is not acceptable. */
    private fun isKeyRejection(reason: String): Boolean {
        val text = reason.lowercase()
        return text.contains("api key") || text.contains("api_key") || text.contains("unauthenticated")
    }

    private fun scheduleReconnect(delayMs: Long?, reason: String) {
        if (reconnectJob?.isActive == true) return
        val attempt = attemptCount.incrementAndGet()
        if (attempt > AppConfig.RECONNECT_MAX_ATTEMPTS) {
            startFallback(reason + ", gave up after " + attempt + " attempts")
            return
        }
        val total = totalReconnects.incrementAndGet()
        if (total > MAX_TOTAL_RECONNECTS) {
            startFallback(reason + ", " + total + " reconnects this session, the link is not holding")
            return
        }
        val wait = delayMs ?: (AppConfig.RECONNECT_BASE_DELAY_MS * (1L shl (attempt - 1)))
        _state.value = _state.value.copy(
            mode = Mode.CONNECTING,
            detail = reason + ", retry " + attempt + " in " + wait + "ms",
            attempts = attempt
        )
        reconnectJob = scope.launch {
            delay(wait)
            runCatching { client?.close() }
            playback.stop()
            capture.stop()
            if (running) connect()
        }
    }

    private fun startFallback(reason: String, speakNotice: Boolean = true) {
        Log.w(TAG, "falling back to on-device speech: " + reason)
        runCatching { client?.close() }
        client = null
        capture.stop()
        playback.stop()
        _state.value = State(
            mode = Mode.FALLBACK,
            detail = reason,
            attempts = attemptCount.get(),
            micLive = false,
            resumable = false
        )
        if (speakNotice) tts.speak(FALLBACK_LINE)
    }

    /** Speak a question. In LIVE the model says it in its own voice; in FALLBACK the phone does. */
    fun ask(text: String) {
        val current = client
        if (_state.value.mode == Mode.LIVE && current != null) {
            turnGate.onAsked()
            current.sendText("Ask the learner this and nothing else: " + text)
        } else {
            // The cue is what makes the offline voice unmistakable: two tones, then the question.
            toneCue.play()
            tts.speak(text)
        }
    }

    /** Speak something outside the question flow. */
    fun speak(text: String) {
        tts.speak(text)
    }

    /** Tell the model which step the tracker is on. Called on every step change. */
    fun noteStep(stepId: String, successDescription: String) {
        activeStepLine = "The app's tracker is now on step " + stepId +
            ". What counts as done: " + successDescription + ". Ask about that step only."
        if (_state.value.mode == Mode.LIVE) client?.sendText(activeStepLine)
    }

    /**
     * Ask the model for something without speaking to the learner: a fresh screen reading, or a
     * fresh look at the code. This is what keeps the lock alive when the model goes quiet.
     */
    fun prompt(text: String) {
        if (_state.value.mode == Mode.LIVE) client?.sendText(text)
    }

    fun requestScreenReading() {
        prompt("Report the screen corners now with report_screen, and the code block bounds and line count.")
    }

    fun requestReview(phaseId: String) {
        prompt(
            "Look at the visible code now. The current pass is " + phaseId +
                ". Call report_line_defect with phase " + phaseId +
                ", the line that is wrong and the defect, or satisfied true if that pass looks clean."
        )
    }

    fun sendFrame(jpeg: ByteArray) {
        if (_state.value.mode == Mode.LIVE) client?.sendFrameJpeg(jpeg)
    }

    fun answerToolCall(call: LiveFunctionCall, resultJson: String) {
        client?.sendToolResponse(call.id, call.name, resultJson)
    }

    /** Answer a whole batch at once, so the model does not speak once per call. */
    fun answerToolCalls(calls: List<Pair<LiveFunctionCall, String>>) {
        val batched = calls.map { Triple(it.first.id, it.first.name, it.second) }
        client?.sendToolResponses(batched)
    }

    val isLive: Boolean get() = _state.value.mode == Mode.LIVE

    /** True while the tutor is actually speaking, which is not a moment to interrupt it. */
    val isSpeaking: Boolean get() = _state.value.mode == Mode.LIVE && turnGate.isPlaying

    fun stop() {
        running = false
        reconnectJob?.cancel()
        capture.stop()
        playback.stop()
        runCatching { client?.close() }
        client = null
        tts.stop()
        _state.value = State(Mode.IDLE, "stopped")
    }

    /** Release the TTS engine too. Only safe when the session will not start again. */
    fun release() {
        stop()
        tts.shutdown()
    }

    private fun onMicChunk(chunk: ByteArray) {
        lastMicAt = System.currentTimeMillis()
        client?.sendAudio(chunk)
    }

    companion object {
        private const val TAG = "VoiceSession"
        const val FALLBACK_LINE = "I lost the voice link, so I will ask through the phone speaker instead."
        private const val MAX_TOTAL_RECONNECTS = 8
        private const val STABLE_SESSION_MS = 60_000L
    }
}
