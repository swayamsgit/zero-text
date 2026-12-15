package com.zerotext.app.voice

import android.util.Log
import okhttp3.OkHttpClient
import okio.ByteString
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class LiveConfig(
    val apiKey: String,
    val model: String,
    val systemInstruction: String,
    val toolDeclarationsJson: String,
    val languageCode: String = "en-IN",
    val voiceName: String = "Aoede"
)

data class LiveFunctionCall(val id: String, val name: String, val argsJson: String)

sealed interface LiveEvent {
    data object SetupComplete : LiveEvent
    data class Audio(val pcm: ByteArray) : LiveEvent
    data object Interrupted : LiveEvent
    data class ToolCall(val calls: List<LiveFunctionCall>) : LiveEvent
    data class ResumptionHandle(val handle: String) : LiveEvent
    data class GoAway(val millisLeft: Long) : LiveEvent
    data class Closed(val code: Int, val reason: String) : LiveEvent
    data class Failed(val message: String) : LiveEvent
    data class Usage(val promptTokens: Int, val responseTokens: Int) : LiveEvent
    data object TurnComplete : LiveEvent
    data object VoiceActivity : LiveEvent
}

/**
 * One Gemini Live (BidiGenerateContent) WebSocket connection.
 *
 * Contract, from ai.google.dev/gemini-api/docs/live:
 *  - endpoint /ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent
 *  - first frame is setup, then wait for setupComplete before sending anything else
 *  - audio in: raw PCM16 LE at 16 kHz, base64 inside realtimeInput.mediaChunks
 *  - audio out: raw PCM16 LE at 24 kHz inside serverContent.modelTurn.parts[].inlineData
 *  - images: JPEG at most 1 FPS, same mediaChunks field
 *
 * Reconnect, backoff, resumption handles and the TTS fallback live in [VoiceSession];
 * this class is exactly one connection so failures stay easy to reason about.
 */
class GeminiLiveClient(private val config: LiveConfig) {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var ready = false
    @Volatile private var closed = false

    val isReady: Boolean get() = ready

    fun connect(resumptionHandle: String?, onEvent: (LiveEvent) -> Unit) {
        closed = false
        ready = false
        val url = (ENDPOINT + "?key=" + config.apiKey).toHttpUrl()
        val request = Request.Builder().url(url).build()
        val listener = object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                webSocket = ws
                ws.send(setupMessage(resumptionHandle))
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleServerMessage(text, onEvent)
            }

            /**
             * The Live API sends its JSON in binary WebSocket frames, not text frames. Without this
             * override the session opens, the setup is accepted, and then nothing is ever heard.
             */
            override fun onMessage(ws: WebSocket, bytes: ByteString) {
                handleServerMessage(bytes.utf8(), onEvent)
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(1000, null)
                ready = false
                if (!closed) onEvent(LiveEvent.Closed(code, reason))
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                ready = false
                val detail = buildString {
                    append(t.message ?: t.javaClass.simpleName)
                    if (response != null) append(" (http ${response.code})")
                }
                Log.w(TAG, "socket failure: $detail")
                if (!closed) onEvent(LiveEvent.Failed(detail))
            }
        }
        runCatching { httpClient.newWebSocket(request, listener) }
            .onFailure { onEvent(LiveEvent.Failed(it.message ?: "could not open socket")) }
    }

    fun sendAudio(pcm16: ByteArray) {
        if (!ready) return
        webSocket?.send(LiveProtocol.audioChunk(pcm16))
    }

    fun sendFrameJpeg(jpeg: ByteArray) {
        if (!ready) return
        webSocket?.send(LiveProtocol.imageChunk(jpeg))
    }

    /** A text turn from the app: used to hand the state machine's question to the model. */
    fun sendText(text: String) {
        if (!ready) return
        webSocket?.send(LiveProtocol.textTurn(text))
    }

    fun sendToolResponse(callId: String, name: String, resultJson: String) {
        if (!ready) return
        webSocket?.send(LiveProtocol.toolResponse(callId, name, resultJson))
    }

    /** Answers every call from one toolCall message in a single frame. */
    fun sendToolResponses(calls: List<Triple<String, String, String>>) {
        if (!ready || calls.isEmpty()) return
        webSocket?.send(LiveProtocol.toolResponses(calls))
    }

    fun close() {
        closed = true
        ready = false
        runCatching { webSocket?.close(1000, "client closing") }
        webSocket = null
        runCatching { httpClient.dispatcher.executorService.shutdown() }
    }

    private fun setupMessage(resumptionHandle: String?): String = LiveProtocol.setupFrame(
        model = config.model,
        systemInstruction = config.systemInstruction,
        toolDeclarationsJson = config.toolDeclarationsJson,
        languageCode = config.languageCode,
        voiceName = config.voiceName,
        resumptionHandle = resumptionHandle
    )

    private fun handleServerMessage(text: String, onEvent: (LiveEvent) -> Unit) {
        for (event in LiveProtocol.parse(text)) {
            if (event is LiveEvent.SetupComplete) ready = true
            onEvent(event)
        }
    }

    companion object {
        private const val TAG = "GeminiLiveClient"
        const val ENDPOINT =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    }
}
