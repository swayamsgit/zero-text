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
    private val onToolCall: (LiveFunctionCall) -> Unit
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
    private var reconnectJob: Job? = null
    private var activeStepLine: String = ""
    private var running = false
    private var lastMicAt: Long = 0L

    fun start() {
        if (running) return
        running = true
        if (!AppConfig.hasApiKey) {
            startFallback("no API key in this build")
            return
        }
        connect()
    }

    private fun connect() {
        _state.value = _state.value.copy(mode = Mode.CONNECTING, detail = "opening live session")
        val config = LiveConfig(
            apiKey = AppConfig.apiKey,
            model = AppConfig.liveModel,
            systemInstruction = procedure.systemInstruction,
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
                if (lastMicAt > 0L) roundTrip.record(System.currentTimeMillis() - lastMicAt)
                playback.write(event.pcm)
            }
            is LiveEvent.Interrupted -> playback.flush()
            is LiveEvent.ToolCall -> event.calls.forEach(onToolCall)
            is LiveEvent.ResumptionHandle -> {
                resumptionHandle = event.handle
                _state.value = _state.value.copy(resumable = true)
            }
            is LiveEvent.GoAway -> {
                Log.i(TAG, "server goAway in " + event.millisLeft + "ms, reconnecting")
                scheduleReconnect(maxOf(0L, event.millisLeft - 1_500L), "server rotating the session")
            }
            is LiveEvent.Closed -> {
                if (running) scheduleReconnect(null, "socket closed (" + event.code + ")")
            }
            is LiveEvent.Failed -> {
                if (running) scheduleReconnect(null, "socket failed: " + event.message)
            }
            is LiveEvent.Usage -> Unit
        }
    }

    private fun scheduleReconnect(delayMs: Long?, reason: String) {
        if (reconnectJob?.isActive == true) return
        val attempt = attemptCount.incrementAndGet()
        if (attempt > AppConfig.RECONNECT_MAX_ATTEMPTS) {
            startFallback(reason + ", gave up after " + attempt + " attempts")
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

    private fun startFallback(reason: String) {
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
        tts.speak(FALLBACK_LINE)
    }

    /** Speak a question. In LIVE the model says it in its own voice; in FALLBACK the phone does. */
    fun ask(text: String) {
        val current = client
        if (_state.value.mode == Mode.LIVE && current != null) {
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

    val isLive: Boolean get() = _state.value.mode == Mode.LIVE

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
    }
}
