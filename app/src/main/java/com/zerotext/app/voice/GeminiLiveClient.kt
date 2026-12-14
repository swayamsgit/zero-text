package com.zerotext.app.voice

import android.util.Base64
import android.util.Log
import okhttp3.OkHttpClient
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
        val encoded = Base64.encodeToString(pcm16, Base64.NO_WRAP)
        val chunk = JSONObject()
            .put("mimeType", "audio/pcm;rate=16000")
            .put("data", encoded)
        val message = JSONObject().put(
            "realtimeInput",
            JSONObject().put("mediaChunks", JSONArray().put(chunk))
        )
        webSocket?.send(message.toString())
    }

    fun sendFrameJpeg(jpeg: ByteArray) {
        if (!ready) return
        val encoded = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        val chunk = JSONObject()
            .put("mimeType", "image/jpeg")
            .put("data", encoded)
        val message = JSONObject().put(
            "realtimeInput",
            JSONObject().put("mediaChunks", JSONArray().put(chunk))
        )
        webSocket?.send(message.toString())
    }

    /** A text turn from the app: used to hand the state machine's question to the model. */
    fun sendText(text: String) {
        if (!ready) return
        val turn = JSONObject()
            .put("role", "user")
            .put("parts", JSONArray().put(JSONObject().put("text", text)))
        val message = JSONObject().put(
            "clientContent",
            JSONObject()
                .put("turns", JSONArray().put(turn))
                .put("turnComplete", true)
        )
        webSocket?.send(message.toString())
    }

    fun sendToolResponse(callId: String, name: String, resultJson: String) {
        if (!ready) return
        val response = JSONObject()
            .put("id", callId)
            .put("name", name)
            .put("response", JSONObject(resultJson))
        val message = JSONObject().put(
            "toolResponse",
            JSONObject().put("functionResponses", JSONArray().put(response))
        )
        webSocket?.send(message.toString())
    }

    fun close() {
        closed = true
        ready = false
        runCatching { webSocket?.close(1000, "client closing") }
        webSocket = null
        runCatching { httpClient.dispatcher.executorService.shutdown() }
    }

    private fun setupMessage(resumptionHandle: String?): String {
        val generationConfig = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put(
                "speechConfig",
                JSONObject()
                    .put("languageCode", config.languageCode)
                    .put(
                        "voiceConfig",
                        JSONObject().put(
                            "prebuiltVoiceConfig",
                            JSONObject().put("voiceName", config.voiceName)
                        )
                    )
            )

        val tools = runCatching { JSONArray(config.toolDeclarationsJson) }.getOrNull()
        val toolsArray = JSONArray()
        if (tools != null && tools.length() > 0) {
            toolsArray.put(JSONObject().put("functionDeclarations", tools))
        }

        val setup = JSONObject()
            .put("model", if (config.model.startsWith("models/")) config.model else "models/" + config.model)
            .put("generationConfig", generationConfig)
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", config.systemInstruction))
                )
            )
            .put("tools", toolsArray)
            .put("sessionResumption", JSONObject().apply {
                if (!resumptionHandle.isNullOrBlank()) put("handle", resumptionHandle)
            })

        return JSONObject().put("setup", setup).toString()
    }

    private fun handleServerMessage(text: String, onEvent: (LiveEvent) -> Unit) {
        val json = runCatching { JSONObject(text) }.getOrElse {
            Log.w(TAG, "unparseable server message")
            return
        }

        if (json.has("setupComplete")) {
            ready = true
            onEvent(LiveEvent.SetupComplete)
            return
        }

        json.optJSONObject("serverContent")?.let { content ->
            if (content.optBoolean("interrupted", false)) onEvent(LiveEvent.Interrupted)
            val parts = content.optJSONObject("modelTurn")?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                    val data = inline.optString("data")
                    if (data.isNotEmpty()) {
                        val pcm = runCatching { Base64.decode(data, Base64.DEFAULT) }.getOrNull()
                        if (pcm != null) onEvent(LiveEvent.Audio(pcm))
                    }
                }
            }
            return
        }

        json.optJSONObject("toolCall")?.let { toolCall ->
            val calls = ArrayList<LiveFunctionCall>()
            val array = toolCall.optJSONArray("functionCalls")
            if (array != null) {
                for (i in 0 until array.length()) {
                    val call = array.optJSONObject(i) ?: continue
                    val args = call.opt("args")
                    val argsJson = when (args) {
                        is JSONObject -> args.toString()
                        is String -> args
                        else -> "{}"
                    }
                    calls += LiveFunctionCall(
                        id = call.optString("id"),
                        name = call.optString("name"),
                        argsJson = argsJson
                    )
                }
            }
            if (calls.isNotEmpty()) onEvent(LiveEvent.ToolCall(calls))
            return
        }

        json.optJSONObject("sessionResumptionUpdate")?.let { update ->
            if (update.optBoolean("resumable", false)) {
                val handle = update.optString("newHandle")
                if (handle.isNotEmpty()) onEvent(LiveEvent.ResumptionHandle(handle))
            }
            return
        }

        json.optJSONObject("goAway")?.let { goAway ->
            val left = parseDurationMillis(goAway.optString("timeLeft"))
            onEvent(LiveEvent.GoAway(left))
            return
        }

        json.optJSONObject("usageMetadata")?.let { usage ->
            onEvent(
                LiveEvent.Usage(
                    promptTokens = usage.optInt("promptTokenCount", 0),
                    responseTokens = usage.optInt("responseTokenCount", 0)
                )
            )
        }
    }

    /** timeLeft arrives as a protobuf duration string such as "9.5s". */
    private fun parseDurationMillis(raw: String): Long {
        if (raw.isBlank()) return 0L
        val trimmed = raw.trim().removeSuffix("s")
        val seconds = trimmed.toDoubleOrNull() ?: return 0L
        return (seconds * 1000).toLong()
    }

    companion object {
        private const val TAG = "GeminiLiveClient"
        const val ENDPOINT =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    }
}
