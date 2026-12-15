package com.zerotext.app.voice

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * The Gemini Live wire format, on its own, with no Android dependencies.
 *
 * Everything the app sends and everything it understands about what comes back lives here, so the
 * format can be tested on a plain JVM and exercised against a mock server, not only on a phone
 * with a key.
 *
 * Shapes follow ai.google.dev/api/live:
 *  - first frame is `setup`, then nothing until `setupComplete`
 *  - audio in: raw PCM16 LE at 16 kHz, base64, inside realtimeInput.mediaChunks
 *  - images in: JPEG, at most 1 fps, same field
 *  - audio out: raw PCM16 LE at 24 kHz inside serverContent.modelTurn.parts[].inlineData
 */
object LiveProtocol {

    fun setupFrame(
        model: String,
        systemInstruction: String,
        toolDeclarationsJson: String,
        languageCode: String,
        voiceName: String,
        resumptionHandle: String?
    ): String {
        val generationConfig = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put(
                "speechConfig",
                JSONObject()
                    .put("languageCode", languageCode)
                    .put(
                        "voiceConfig",
                        JSONObject().put(
                            "prebuiltVoiceConfig",
                            JSONObject().put("voiceName", voiceName)
                        )
                    )
            )

        val declarations = runCatching { JSONArray(toolDeclarationsJson) }.getOrNull()
        val tools = JSONArray()
        if (declarations != null && declarations.length() > 0) {
            tools.put(JSONObject().put("functionDeclarations", declarations))
        }

        val setup = JSONObject()
            .put("model", if (model.startsWith("models/")) model else "models/" + model)
            .put("generationConfig", generationConfig)
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            )
            .put("tools", tools)
            .put(
                "sessionResumption",
                JSONObject().apply { if (!resumptionHandle.isNullOrBlank()) put("handle", resumptionHandle) }
            )

        return JSONObject().put("setup", setup).toString()
    }

    fun audioChunk(pcm16: ByteArray): String =
        mediaChunk("audio/pcm;rate=16000", Base64.getEncoder().encodeToString(pcm16))

    fun imageChunk(jpeg: ByteArray): String =
        mediaChunk("image/jpeg", Base64.getEncoder().encodeToString(jpeg))

    fun textTurn(text: String): String {
        val turn = JSONObject()
            .put("role", "user")
            .put("parts", JSONArray().put(JSONObject().put("text", text)))
        return JSONObject().put(
            "clientContent",
            JSONObject().put("turns", JSONArray().put(turn)).put("turnComplete", true)
        ).toString()
    }

    fun toolResponse(callId: String, name: String, resultJson: String): String =
        toolResponses(listOf(Triple(callId, name, resultJson)))

    /**
     * One frame for a whole batch of calls. The model was observed speaking once per reply when each
     * call was answered separately, which is three questions where the learner should hear one.
     */
    fun toolResponses(calls: List<Triple<String, String, String>>): String {
        val responses = JSONArray()
        for (call in calls) {
            responses.put(
                JSONObject()
                    .put("id", call.first)
                    .put("name", call.second)
                    .put("response", JSONObject(call.third))
            )
        }
        return JSONObject()
            .put("toolResponse", JSONObject().put("functionResponses", responses))
            .toString()
    }

    private fun mediaChunk(mimeType: String, base64: String): String {
        val chunk = JSONObject().put("mimeType", mimeType).put("data", base64)
        return JSONObject()
            .put("realtimeInput", JSONObject().put("mediaChunks", JSONArray().put(chunk)))
            .toString()
    }

    /** Parses one server frame into zero or more events. Unknown fields are ignored. */
    fun parse(text: String): List<LiveEvent> {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val events = ArrayList<LiveEvent>(2)

        if (json.has("setupComplete")) {
            events += LiveEvent.SetupComplete
        }

        json.optJSONObject("serverContent")?.let { content ->
            if (content.optBoolean("interrupted", false)) events += LiveEvent.Interrupted
            if (content.optBoolean("turnComplete", false)) events += LiveEvent.TurnComplete
            val parts = content.optJSONObject("modelTurn")?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                    val data = inline.optString("data")
                    if (data.isEmpty()) continue
                    val pcm = runCatching { Base64.getDecoder().decode(data) }.getOrNull()
                    if (pcm != null) events += LiveEvent.Audio(pcm)
                }
            }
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
            if (calls.isNotEmpty()) events += LiveEvent.ToolCall(calls)
        }

        json.optJSONObject("sessionResumptionUpdate")?.let { update ->
            if (update.optBoolean("resumable", false)) {
                val handle = update.optString("newHandle")
                if (handle.isNotEmpty()) events += LiveEvent.ResumptionHandle(handle)
            }
        }

        json.optJSONObject("goAway")?.let { goAway ->
            events += LiveEvent.GoAway(parseDurationMillis(goAway.optString("timeLeft")))
        }

        if (json.has("voiceActivity")) events += LiveEvent.VoiceActivity

        json.optJSONObject("usageMetadata")?.let { usage ->
            events += LiveEvent.Usage(
                promptTokens = usage.optInt("promptTokenCount", 0),
                responseTokens = usage.optInt("responseTokenCount", 0)
            )
        }

        return events
    }

    /** timeLeft arrives as a protobuf duration string such as "9.5s". */
    fun parseDurationMillis(raw: String): Long {
        if (raw.isBlank()) return 0L
        val seconds = raw.trim().removeSuffix("s").toDoubleOrNull() ?: return 0L
        return (seconds * 1000).toLong()
    }
}
