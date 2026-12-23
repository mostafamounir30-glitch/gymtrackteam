package com.example.gymtrack.agent

/**
 * the file of data types
 * depend on only [GeminiLlmClient] converts them to or from JSON
 */

typealias JsonMap = Map<String, Any?>

// descibe of tje tool
data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: JsonMap
)


data class ToolCall(
    val name: String,
    val args: JsonMap = emptyMap(),
    val id: String? = null
)

data class ToolResult(val success: Boolean, val payload: JsonMap) {
    val errorMessage: String? get() = if (success) null else payload["error"] as? String

    companion object {
        fun ok(payload: JsonMap = emptyMap()) = ToolResult(true, payload)
        fun error(message: String) = ToolResult(false, mapOf("error" to message))
    }
}

// Conversation memory
sealed interface AgentMessage {
    data class User(val text: String) : AgentMessage

    data class Model(
        val text: String,
        val toolCalls: List<ToolCall> = emptyList(),
        val raw: String? = null
    ) : AgentMessage

    data class ToolResults(val results: List<Pair<ToolCall, ToolResult>>) : AgentMessage
}

data class LlmResponse(
    val text: String,
    val toolCalls: List<ToolCall> = emptyList(),
    val raw: String? = null
)

interface LlmClient {
    suspend fun generate(
        systemPrompt: String,
        history: List<AgentMessage>,
        tools: List<ToolSpec>
    ): LlmResponse
}

enum class LlmErrorKind(val retryable: Boolean) {
    NOT_CONFIGURED(false),
    NETWORK(true),
    TIMEOUT(true),
    AUTH(false),
    RATE_LIMITED(true),
    SERVER(true),
    BAD_REQUEST(false),
    BLOCKED(false),
    BAD_RESPONSE(false)
}

class LlmException(
    val kind: LlmErrorKind,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause) {
    val retryable: Boolean get() = kind.retryable
}
