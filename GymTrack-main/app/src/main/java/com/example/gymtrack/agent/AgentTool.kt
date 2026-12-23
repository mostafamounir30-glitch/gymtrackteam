package com.example.gymtrack.agent


 // How dangerous a tool is,  the agent loop uses it for risk based confirmation:

enum class ToolRisk(val requiresConfirmation: Boolean) {
    READ_ONLY(false),
    WRITE(true),
    DESTRUCTIVE(true)
}

data class PendingAction(
    val toolName: String,
    val description: String,
    val risk: ToolRisk
)


interface AgentTool {
    val spec: ToolSpec
    val risk: ToolRisk

    suspend fun describe(args: JsonMap): String = spec.name
    suspend fun execute(args: JsonMap): ToolResult
}

class ToolRegistry(tools: List<AgentTool>) {
    private val byName: Map<String, AgentTool>

    init {
        val names = tools.map { it.spec.name }
        require(names.toSet().size == names.size) { "Duplicate tool names: $names" }
        byName = tools.associateBy { it.spec.name }
    }

    val specs: List<ToolSpec> get() = byName.values.map { it.spec }
    val names: List<String> get() = byName.keys.toList()

    fun find(name: String): AgentTool? = byName[name]
}
