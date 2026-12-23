package com.example.gymtrack.agent

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class GeminiLlmClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(
        apiKey: String = "test-key",
        proxy: Boolean = false,
        http: OkHttpClient = OkHttpClient()
    ): GeminiLlmClient {
        val base = server.url("/v1beta").toString()
        return GeminiLlmClient(
            GeminiConfig(
                apiKey = apiKey,
                proxyUrl = if (proxy) server.url("/generate").toString() else "",
                baseUrl = base
            ),
            http
        )
    }

    private val tools = listOf(
        ToolSpec(
            "get_day_exercises", "Reads a day",
            Schema.obj(mapOf("day_id" to Schema.integer("Day id")), required = listOf("day_id"))
        ),
        ToolSpec("list_workout_plans", "Lists plans", Schema.obj())
    )

    private fun textAnswer(text: String) =
        """{"candidates":[{"content":{"role":"model","parts":[{"text":"$text"}]},"finishReason":"STOP"}]}"""

    private suspend fun errorOf(block: suspend () -> Unit): LlmException {
        try {
            block()
        } catch (e: LlmException) {
            return e
        }
        fail("Expected an LlmException")
        throw AssertionError()
    }

    // - request format

    @Test
    fun sendsSystemPromptHistoryAndToolDeclarations() = runTest {
        server.enqueue(MockResponse().setBody(textAnswer("hi")))
        val history = listOf(
            AgentMessage.User("show my plans"),
            AgentMessage.Model("", listOf(ToolCall("list_workout_plans", emptyMap(), "c1"))),
            AgentMessage.ToolResults(
                listOf(ToolCall("list_workout_plans", emptyMap(), "c1") to ToolResult.ok(mapOf("plan_count" to 2)))
            ),
            AgentMessage.User("thanks")
        )

        client().generate("BE A COACH", history, tools)

        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("POST", request.method)
        assertEquals("/v1beta/models/gemini-2.5-flash:generateContent", request.path)
        assertEquals("test-key", request.getHeader("x-goog-api-key"))

        val body = JSONObject(request.body.readUtf8())
        assertEquals(
            "BE A COACH",
            body.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text")
        )

        val contents = body.getJSONArray("contents")
        assertEquals(4, contents.length())
        assertEquals("user", contents.getJSONObject(0).getString("role"))
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        val call = contents.getJSONObject(1).getJSONArray("parts").getJSONObject(0).getJSONObject("functionCall")
        assertEquals("list_workout_plans", call.getString("name"))

        // Tool results go back to the model as a functionResponse inside a user message.
        val resultMessage = contents.getJSONObject(2)
        assertEquals("user", resultMessage.getString("role"))
        val response = resultMessage.getJSONArray("parts").getJSONObject(0).getJSONObject("functionResponse")
        assertEquals("list_workout_plans", response.getString("name"))
        assertTrue(response.getJSONObject("response").getBoolean("success"))
        assertEquals(2, response.getJSONObject("response").getJSONObject("result").getInt("plan_count"))

        val declarations = body.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations")
        assertEquals(2, declarations.length())
        val schema = declarations.getJSONObject(0).getJSONObject("parameters")
        assertEquals("OBJECT", schema.getString("type"))
        assertEquals("INTEGER", schema.getJSONObject("properties").getJSONObject("day_id").getString("type"))
        // A tool without parameters must not send an empty object schema (Gemini rejects it).
        assertFalse(declarations.getJSONObject(1).has("parameters"))
    }

    @Test
    fun toolErrorResultIsSentWithSuccessFalse() = runTest {
        server.enqueue(MockResponse().setBody(textAnswer("ok")))
        val failedCall = ToolCall("get_day_exercises", mapOf("day_id" to 99))
        val history = listOf(
            AgentMessage.User("x"),
            AgentMessage.Model("", listOf(failedCall)),
            AgentMessage.ToolResults(listOf(failedCall to ToolResult.error("No training day with day_id 99 exists.")))
        )

        client().generate("S", history, tools)

        val body = JSONObject(server.takeRequest().body.readUtf8())
        val response = body.getJSONArray("contents").getJSONObject(2).getJSONArray("parts").getJSONObject(0)
            .getJSONObject("functionResponse").getJSONObject("response")
        assertFalse(response.getBoolean("success"))
        assertEquals("No training day with day_id 99 exists.", response.getString("error"))
    }

    @Test
    fun replaysTheRawModelContentUnchanged() = runTest {
        server.enqueue(MockResponse().setBody(textAnswer("ok")))
        val raw = """{"role":"model","parts":[{"functionCall":{"name":"list_workout_plans","args":{}},"thoughtSignature":"abc"}]}"""
        val history = listOf(
            AgentMessage.User("x"),
            AgentMessage.Model("", listOf(ToolCall("list_workout_plans")), raw),
            AgentMessage.ToolResults(listOf(ToolCall("list_workout_plans") to ToolResult.ok()))
        )

        client().generate("S", history, tools)

        val body = JSONObject(server.takeRequest().body.readUtf8())
        val part = body.getJSONArray("contents").getJSONObject(1).getJSONArray("parts").getJSONObject(0)
        assertEquals("abc", part.getString("thoughtSignature"))
    }

    @Test
    fun proxyModeSendsNoApiKey() = runTest {
        server.enqueue(MockResponse().setBody(textAnswer("hi")))

        client(apiKey = "", proxy = true).generate("S", listOf(AgentMessage.User("hi")), tools)

        val request = server.takeRequest()
        assertEquals("/generate", request.path)
        assertNull(request.getHeader("x-goog-api-key"))
    }

    //  response parsing

    @Test
    fun parsesPlainTextAnswer() = runTest {
        server.enqueue(MockResponse().setBody(textAnswer("You trained 3 times.")))

        val response = client().generate("S", listOf(AgentMessage.User("hi")), tools)

        assertEquals("You trained 3 times.", response.text)
        assertTrue(response.toolCalls.isEmpty())
    }

    @Test
    fun parsesFunctionCallsWithTypedArguments() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"candidates":[{"content":{"role":"model","parts":[
                    {"text":"Let me check."},
                    {"functionCall":{"name":"get_day_exercises","args":{"day_id":7,"note":"a","flags":[1,2]}}},
                    {"functionCall":{"id":"x1","name":"list_workout_plans","args":{}}}
                ]}}]}"""
            )
        )

        val response = client().generate("S", listOf(AgentMessage.User("hi")), tools)

        assertEquals("Let me check.", response.text)
        assertEquals(2, response.toolCalls.size)
        val first = response.toolCalls[0]
        assertEquals("get_day_exercises", first.name)
        assertEquals(7, (first.args["day_id"] as Number).toInt())
        assertEquals("a", first.args["note"])
        assertEquals(listOf(1, 2), (first.args["flags"] as List<*>).map { (it as Number).toInt() })
        assertEquals("x1", response.toolCalls[1].id)
        assertTrue(response.raw!!.contains("functionCall"))
    }

    @Test
    fun ignoresThoughtParts() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"candidates":[{"content":{"parts":[{"thought":true,"text":"private reasoning"},{"text":"Answer"}]}}]}"""
            )
        )

        val response = client().generate("S", listOf(AgentMessage.User("hi")), tools)

        assertEquals("Answer", response.text)
    }

    @Test
    fun unreadableJsonIsABadResponse() = runTest {
        server.enqueue(MockResponse().setBody("<html>not json</html>"))

        val e = errorOf { client().generate("S", listOf(AgentMessage.User("hi")), tools) }

        assertEquals(LlmErrorKind.BAD_RESPONSE, e.kind)
    }

    @Test
    fun emptyCandidatesAreABadResponse() = runTest {
        server.enqueue(MockResponse().setBody("""{"candidates":[]}"""))

        val e = errorOf { client().generate("S", listOf(AgentMessage.User("hi")), tools) }

        assertEquals(LlmErrorKind.BAD_RESPONSE, e.kind)
    }

    @Test
    fun safetyBlockedPromptIsReported() = runTest {
        server.enqueue(MockResponse().setBody("""{"promptFeedback":{"blockReason":"SAFETY"}}"""))

        val e = errorOf { client().generate("S", listOf(AgentMessage.User("hi")), tools) }

        assertEquals(LlmErrorKind.BLOCKED, e.kind)
        assertFalse(e.retryable)
    }

    @Test
    fun safetyFinishWithoutContentIsReported() = runTest {
        server.enqueue(MockResponse().setBody("""{"candidates":[{"finishReason":"SAFETY"}]}"""))

        val e = errorOf { client().generate("S", listOf(AgentMessage.User("hi")), tools) }

        assertEquals(LlmErrorKind.BLOCKED, e.kind)
    }

    //  errors

    @Test
    fun mapsHttpStatusCodesToErrorKinds() = runTest {
        val expected = listOf(
            401 to LlmErrorKind.AUTH,
            403 to LlmErrorKind.AUTH,
            429 to LlmErrorKind.RATE_LIMITED,
            500 to LlmErrorKind.SERVER,
            503 to LlmErrorKind.SERVER,
            400 to LlmErrorKind.BAD_REQUEST
        )
        for ((code, kind) in expected) {
            server.enqueue(MockResponse().setResponseCode(code).setBody("""{"error":{"message":"boom"}}"""))
            val e = errorOf { client().generate("S", listOf(AgentMessage.User("hi")), tools) }
            assertEquals("HTTP $code", kind, e.kind)
        }
    }

    @Test
    fun retryableFlagMatchesTheKind() {
        assertTrue(LlmErrorKind.NETWORK.retryable)
        assertTrue(LlmErrorKind.TIMEOUT.retryable)
        assertTrue(LlmErrorKind.RATE_LIMITED.retryable)
        assertTrue(LlmErrorKind.SERVER.retryable)
        assertFalse(LlmErrorKind.AUTH.retryable)
        assertFalse(LlmErrorKind.BAD_REQUEST.retryable)
        assertFalse(LlmErrorKind.NOT_CONFIGURED.retryable)
    }

    @Test
    fun errorMessagesNeverContainTheApiKey() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"message":"bad"}}"""))

        val e = errorOf { client(apiKey = "SECRET-KEY-123").generate("S", listOf(AgentMessage.User("hi")), tools) }

        assertFalse(e.message!!.contains("SECRET-KEY-123"))
    }

    @Test
    fun droppedConnectionIsANetworkError() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val e = errorOf { client().generate("S", listOf(AgentMessage.User("hi")), tools) }

        assertEquals(LlmErrorKind.NETWORK, e.kind)
        assertTrue(e.retryable)
    }

    @Test
    fun slowServerIsATimeout() = runTest {
        server.enqueue(MockResponse().setBody(textAnswer("late")).setBodyDelay(3, TimeUnit.SECONDS))
        val fast = OkHttpClient.Builder().readTimeout(200, TimeUnit.MILLISECONDS).build()

        val e = errorOf { client(http = fast).generate("S", listOf(AgentMessage.User("hi")), tools) }

        assertEquals(LlmErrorKind.TIMEOUT, e.kind)
    }

    @Test
    fun missingConfigurationFailsWithoutAnyRequest() = runTest {
        val unconfigured = GeminiLlmClient(GeminiConfig(apiKey = "", proxyUrl = ""))

        val e = errorOf { unconfigured.generate("S", listOf(AgentMessage.User("hi")), tools) }

        assertEquals(LlmErrorKind.NOT_CONFIGURED, e.kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun invalidProxyUrlIsNotConfigured() = runTest {
        val broken = GeminiLlmClient(GeminiConfig(proxyUrl = "not a url"))

        val e = errorOf { broken.generate("S", listOf(AgentMessage.User("hi")), tools) }

        assertEquals(LlmErrorKind.NOT_CONFIGURED, e.kind)
    }

    @Test
    fun configChoosesProxyOverDirectKey() {
        val direct = GeminiConfig(apiKey = "k")
        val proxied = GeminiConfig(apiKey = "k", proxyUrl = "http://10.0.2.2:8787/generate")

        assertTrue(direct.isConfigured)
        assertFalse(direct.usesProxy)
        assertTrue(direct.endpoint.endsWith("/models/${GeminiConfig.DEFAULT_MODEL}:generateContent"))
        assertTrue(proxied.usesProxy)
        assertEquals("http://10.0.2.2:8787/generate", proxied.endpoint)
        assertFalse(GeminiConfig().isConfigured)
    }
}
