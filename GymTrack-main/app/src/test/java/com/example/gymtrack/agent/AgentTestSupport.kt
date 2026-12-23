package com.example.gymtrack.agent

class ScriptedLlm(private vararg val script: Any) : LlmClient {
    val requests = mutableListOf<List<AgentMessage>>()
    val systemPrompts = mutableListOf<String>()
    val toolNames = mutableListOf<List<String>>()
    val callCount: Int get() = requests.size

    override suspend fun generate(systemPrompt: String, history: List<AgentMessage>, tools: List<ToolSpec>): LlmResponse {
        val step = script.getOrNull(requests.size) ?: error("The LLM was called more often than scripted")
        requests += history
        systemPrompts += systemPrompt
        toolNames += tools.map { it.name }
        when (step) {
            is LlmException -> throw step
            is LlmResponse -> return step
            else -> error("Bad script entry: $step")
        }
    }
}

class FunctionLlm(private val block: (Int) -> LlmResponse) : LlmClient {
    var callCount = 0
        private set

    override suspend fun generate(systemPrompt: String, history: List<AgentMessage>, tools: List<ToolSpec>): LlmResponse =
        block(++callCount)
}

class FakeTool(
    name: String,
    override val risk: ToolRisk = ToolRisk.READ_ONLY,
    private val description: String? = null,
    private val onExecute: suspend (JsonMap) -> ToolResult = { ToolResult.ok(mapOf("done" to true)) }
) : AgentTool {
    override val spec = ToolSpec(name, "fake $name", Schema.obj())
    val executed = mutableListOf<JsonMap>()

    override suspend fun describe(args: JsonMap): String = description ?: spec.name

    override suspend fun execute(args: JsonMap): ToolResult {
        executed += args
        return onExecute(args)
    }
}

fun say(text: String) = LlmResponse(text)

fun callTools(vararg calls: ToolCall) = LlmResponse("", calls.toList())

fun call(name: String, vararg args: Pair<String, Any?>) = ToolCall(name, mapOf(*args))
