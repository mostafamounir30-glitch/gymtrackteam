package com.example.gymtrack.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Where the LLM request goes.
 *
 * - DIRECT mode: [apiKey] is sent to Google (fine for a course demo, NOT secure: any key inside an APK can be extracted).
 * - PROXY mode: [proxyUrl] points to our own backend ("backend-proxy/"), which holds the key. The app sends no key.
 *
 * The values come from BuildConfig, which is filled from local.properties / environment variables,
 * so no secret is ever written in the source code.
 */
data class GeminiConfig(
    val apiKey: String = "",
    val model: String = DEFAULT_MODEL,
    val proxyUrl: String = "",
    val baseUrl: String = BASE_URL
) {
    val usesProxy: Boolean get() = proxyUrl.isNotBlank()
    val isConfigured: Boolean get() = usesProxy || apiKey.isNotBlank()

    val endpoint: String
        get() = if (usesProxy) proxyUrl.trim() else "${baseUrl.trimEnd('/')}/models/${model.trim()}:generateContent"

    companion object {
        const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        const val DEFAULT_MODEL = "gemini-2.5-flash"
    }
}

/**
 * [LlmClient] for the Gemini `generateContent` REST API, using OkHttp3 (as in Lab 07),
 * with native function calling: the tool list is sent as `functionDeclarations` and the model
 * answers with `functionCall` parts. Tool results go back as `functionResponse` parts.
 */
class GeminiLlmClient(
    private val config: GeminiConfig,
    private val http: OkHttpClient = OkHttpClient(),
    private val temperature: Double = 0.2
) : LlmClient {

    override suspend fun generate(
        systemPrompt: String,
        history: List<AgentMessage>,
        tools: List<ToolSpec>
    ): LlmResponse {
        if (!config.isConfigured) {
            throw LlmException(
                LlmErrorKind.NOT_CONFIGURED,
                "The AI assistant is not configured. Add GEMINI_API_KEY (or AGENT_PROXY_URL) to local.properties and rebuild the app."
            )
        }
        val body = buildRequest(systemPrompt, history, tools).toString()

        val request = try {
            Request.Builder()
                .url(config.endpoint)
                .post(body.toRequestBody(JSON))
                .apply { if (!config.usesProxy) header("x-goog-api-key", config.apiKey.trim()) }
                .build()
        } catch (e: IllegalArgumentException) {
            throw LlmException(LlmErrorKind.NOT_CONFIGURED, "The configured AI endpoint is not a valid URL.", e)
        }

        val (code, text) = try {
            http.newCall(request).await().use { response ->
                response.code to withContext(Dispatchers.IO) { response.body?.string().orEmpty() }
            }
        } catch (e: SocketTimeoutException) {
            throw LlmException(LlmErrorKind.TIMEOUT, "The AI service took too long to answer. Please try again.", e)
        } catch (e: IOException) {
            throw LlmException(LlmErrorKind.NETWORK, "Can't reach the AI service. Check your internet connection.", e)
        }

        if (code !in 200..299) throw httpError(code, text)
        return parseResponse(text)
    }

    // ------------------------------------------------------------------ request

    internal fun buildRequest(systemPrompt: String, history: List<AgentMessage>, tools: List<ToolSpec>): JSONObject {
        val contents = JSONArray()
        history.forEach { contents.put(toContent(it)) }

        return JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("contents", contents)
            if (tools.isNotEmpty()) {
                put("tools", JSONArray().put(JSONObject().put("functionDeclarations", JSONArray().apply {
                    tools.forEach { put(toDeclaration(it)) }
                })))
                put(
                    "toolConfig",
                    JSONObject().put("functionCallingConfig", JSONObject().put("mode", "AUTO"))
                )
            }
            put("generationConfig", JSONObject().put("temperature", temperature))
        }
    }

    private fun toDeclaration(spec: ToolSpec): JSONObject = JSONObject().apply {
        put("name", spec.name)
        put("description", spec.description)
        // Gemini rejects an object schema without properties, so tools without parameters omit it.
        val properties = spec.parameters["properties"] as? Map<*, *>
        if (!properties.isNullOrEmpty()) put("parameters", toGeminiSchema(spec.parameters))
    }

    @Suppress("UNCHECKED_CAST")
    private fun toGeminiSchema(schema: JsonMap): JSONObject {
        val out = JSONObject()
        for ((key, value) in schema) {
            when (key) {
                // Gemini's schema enum is written in capitals (STRING, OBJECT, ...).
                "type" -> out.put(key, value.toString().uppercase())
                "properties" -> out.put(key, JSONObject().also { props ->
                    (value as Map<*, *>).forEach { (name, sub) ->
                        props.put(name.toString(), toGeminiSchema(sub as JsonMap))
                    }
                })
                "items" -> out.put(key, toGeminiSchema(value as JsonMap))
                else -> out.put(key, toJson(value))
            }
        }
        return out
    }

    private fun toContent(message: AgentMessage): JSONObject = when (message) {
        is AgentMessage.User -> content("user", JSONArray().put(JSONObject().put("text", message.text)))

        is AgentMessage.Model ->
            if (message.raw != null) {
                // Replay exactly what the model produced (keeps thought signatures intact).
                JSONObject(message.raw).also { if (!it.has("role")) it.put("role", "model") }
            } else {
                val parts = JSONArray()
                if (message.text.isNotBlank()) parts.put(JSONObject().put("text", message.text))
                message.toolCalls.forEach { call ->
                    val fc = JSONObject().put("name", call.name).put("args", toJson(call.args))
                    call.id?.let { fc.put("id", it) }
                    parts.put(JSONObject().put("functionCall", fc))
                }
                if (parts.length() == 0) parts.put(JSONObject().put("text", " "))
                content("model", parts)
            }

        // All results of one model turn go into ONE user message, in the order of the calls.
        is AgentMessage.ToolResults -> content("user", JSONArray().apply {
            message.results.forEach { (call, result) ->
                val fr = JSONObject().put("name", call.name).put("response", toResponseJson(result))
                call.id?.let { fr.put("id", it) }
                put(JSONObject().put("functionResponse", fr))
            }
        })
    }

    private fun toResponseJson(result: ToolResult): JSONObject =
        if (result.success) {
            JSONObject().put("success", true).put("result", toJson(result.payload))
        } else {
            JSONObject().put("success", false).put("error", result.errorMessage ?: "failed")
        }

    private fun content(role: String, parts: JSONArray) = JSONObject().put("role", role).put("parts", parts)

    // ------------------------------------------------------------------ response

    internal fun parseResponse(body: String): LlmResponse {
        val root = try {
            JSONObject(body)
        } catch (e: JSONException) {
            throw LlmException(LlmErrorKind.BAD_RESPONSE, "The AI service sent an unreadable answer.", e)
        }

        root.optJSONObject("promptFeedback")?.optString("blockReason")?.takeIf { it.isNotEmpty() }?.let {
            throw LlmException(LlmErrorKind.BLOCKED, "The request was blocked by the AI safety filter ($it).")
        }

        val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
            ?: throw LlmException(LlmErrorKind.BAD_RESPONSE, "The AI service returned no answer.")
        val content = candidate.optJSONObject("content")
        val parts = content?.optJSONArray("parts")

        if (parts == null || parts.length() == 0) {
            val reason = candidate.optString("finishReason")
            if (reason == "SAFETY" || reason == "PROHIBITED_CONTENT" || reason == "BLOCKLIST") {
                throw LlmException(LlmErrorKind.BLOCKED, "The answer was blocked by the AI safety filter.")
            }
            throw LlmException(LlmErrorKind.BAD_RESPONSE, "The AI service returned an empty answer.")
        }

        val text = StringBuilder()
        val calls = mutableListOf<ToolCall>()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val fc = part.optJSONObject("functionCall")
            if (fc != null) {
                @Suppress("UNCHECKED_CAST")
                val args = fromJson(fc.optJSONObject("args") ?: JSONObject()) as? Map<String, Any?> ?: emptyMap()
                calls += ToolCall(fc.optString("name"), args, fc.optString("id").takeIf { it.isNotEmpty() })
            } else if (!part.optBoolean("thought", false) && part.has("text")) {
                // "thought" parts are the model's private reasoning summary, not an answer.
                text.append(part.optString("text"))
            }
        }
        return LlmResponse(text.toString().trim(), calls, content.toString())
    }

    private fun httpError(code: Int, body: String): LlmException {
        // Only a short, key-free description of the error is shown to the user.
        val detail = try {
            JSONObject(body).optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }?.take(160)
        } catch (e: JSONException) {
            null
        }
        val suffix = detail?.let { " ($it)" }.orEmpty()
        return when (code) {
            401, 403 -> LlmException(LlmErrorKind.AUTH, "The AI key was rejected (HTTP $code). Check GEMINI_API_KEY.")
            429 -> LlmException(LlmErrorKind.RATE_LIMITED, "The AI service is busy or the quota is used up (HTTP 429). Try again soon.")
            in 500..599 -> LlmException(LlmErrorKind.SERVER, "The AI service has a problem right now (HTTP $code). Try again soon.")
            else -> LlmException(LlmErrorKind.BAD_REQUEST, "The AI service refused the request (HTTP $code)$suffix.")
        }
    }

    // ------------------------------------------------------------------ JSON helpers

    private fun toJson(value: Any?): Any = when (value) {
        null -> JSONObject.NULL
        is Map<*, *> -> JSONObject().also { o -> value.forEach { (k, v) -> o.put(k.toString(), toJson(v)) } }
        is Iterable<*> -> JSONArray().also { a -> value.forEach { a.put(toJson(it)) } }
        is Number, is Boolean, is String -> value
        else -> value.toString()
    }

    private fun fromJson(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        is JSONObject -> LinkedHashMap<String, Any?>().also { m -> value.keys().forEach { k -> m[k] = fromJson(value.get(k)) } }
        is JSONArray -> (0 until value.length()).map { fromJson(value.get(it)) }
        else -> value
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

/** Suspends until the OkHttp call finishes; cancelling the coroutine cancels the HTTP call. */
private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) continuation.resume(response) else response.close()
        }
    })
}
