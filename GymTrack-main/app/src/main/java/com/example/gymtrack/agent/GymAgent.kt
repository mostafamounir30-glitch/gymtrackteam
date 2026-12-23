package com.example.gymtrack.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Limits of one agent run (the "Stop Rule" of the agent loop). */
data class AgentLoopConfig(
    /** Maximum number of LLM calls per user message. */
    val maxSteps: Int = 8,
    /** Tool calls beyond this number inside a single model answer are refused. */
    val maxToolCallsPerStep: Int = 5,
    /** Retries for transient LLM failures (network, timeout, 429, 5xx). */
    val maxLlmRetries: Int = 1,
    val retryDelayMs: Long = 1_500,
    /** Older turns are dropped when the conversation gets longer than this. */
    val maxHistoryMessages: Int = 40,
    /** Unknown / repeated tool calls tolerated in one run before it is aborted. */
    val maxRejectedCalls: Int = 3
)

/** How a run ended. [message] is always safe to show to the user. */
sealed interface AgentOutcome {
    val message: String

    data class Answer(override val message: String) : AgentOutcome
    data class StepLimitReached(override val message: String) : AgentOutcome
    data class RepeatedToolCalls(override val message: String) : AgentOutcome
    data class Failed(override val message: String, val kind: LlmErrorKind) : AgentOutcome
}

/** Live feedback for the UI while the loop runs. Everything has a safe default. */
interface AgentCallbacks {
    fun onThinking(step: Int) {}
    fun onToolStart(call: ToolCall, description: String) {}
    fun onToolResult(call: ToolCall, result: ToolResult) {}

    /** Asks the user to approve a risky action. The default is to DECLINE (secure by default). */
    suspend fun confirm(action: PendingAction): Boolean = false

    object Default : AgentCallbacks
}

/**
 * The AI Agent: LLM + Tools + Loop + Memory.
 *
 * ```
 * user message -> memory
 * repeat (at most maxSteps):
 *     model = LLM(system prompt, memory, tool list)
 *     no tool requested -> final answer, STOP
 *     for every requested tool:
 *         unknown / repeated?  -> error result
 *         risky?               -> ask the user
 *         execute through the existing repositories
 *     tool results -> memory
 * step limit reached -> STOP
 * ```
 * The model only *requests* tools. This class decides whether and how they run.
 */
class GymAgent(
    private val llm: LlmClient,
    private val tools: ToolRegistry,
    private val systemPrompt: () -> String,
    private val config: AgentLoopConfig = AgentLoopConfig(),
    private val pause: suspend (Long) -> Unit = { delay(it) }
) {
    private val history = mutableListOf<AgentMessage>()
    private val runLock = Mutex()

    /** Snapshot of the conversation memory (user, model and tool-result messages). */
    val conversation: List<AgentMessage> get() = history.toList()

    /** Forgets the conversation. Ignored while a run is in progress. */
    fun reset() {
        if (!runLock.isLocked) history.clear()
    }

    suspend fun run(
        userText: String,
        callbacks: AgentCallbacks = AgentCallbacks.Default
    ): AgentOutcome = runLock.withLock { runLocked(userText.trim(), callbacks) }

    private suspend fun runLocked(userText: String, callbacks: AgentCallbacks): AgentOutcome {
        require(userText.isNotEmpty()) { "The message must not be blank." }

        trimHistory()
        history += AgentMessage.User(userText)
        val guard = CallGuard()

        try {
            for (step in 1..config.maxSteps) {
                callbacks.onThinking(step)
                val response = callLlm()
                history += AgentMessage.Model(response.text, response.toolCalls, response.raw)

                // STOP RULE 1: the model asked for no tool -> this is the final answer.
                if (response.toolCalls.isEmpty()) {
                    return AgentOutcome.Answer(response.text.ifBlank { EMPTY_ANSWER })
                }

                val results = mutableListOf<Pair<ToolCall, ToolResult>>()
                try {
                    response.toolCalls.forEachIndexed { index, call ->
                        val result = if (index >= config.maxToolCallsPerStep) {
                            callbacks.onToolStart(call, call.name)
                            ToolResult.error(
                                "Too many tool calls at once (max ${config.maxToolCallsPerStep}). Request fewer."
                            ).also { callbacks.onToolResult(call, it) }
                        } else {
                            executeCall(call, callbacks, guard)
                        }
                        results += call to result
                    }
                } catch (e: CancellationException) {
                    // Keep the memory valid: every requested call needs a result.
                    response.toolCalls.drop(results.size).forEach {
                        results += it to ToolResult.error("Cancelled by the user before it ran.")
                    }
                    history += AgentMessage.ToolResults(results)
                    throw e
                }
                history += AgentMessage.ToolResults(results)

                // STOP RULE 2: the model keeps making useless calls.
                if (guard.rejected >= config.maxRejectedCalls) {
                    return end(AgentOutcome.RepeatedToolCalls(REPEATED_MESSAGE))
                }
            }
            // STOP RULE 3: step limit.
            return end(AgentOutcome.StepLimitReached(stepLimitMessage()))
        } catch (e: LlmException) {
            return end(AgentOutcome.Failed(e.message ?: "The assistant is not available right now.", e.kind))
        } catch (e: CancellationException) {
            repairMemory("(The user stopped this request.)")
            throw e
        }
    }

    // ---------------------------------------------------------------- LLM call

    private suspend fun callLlm(): LlmResponse {
        var attempt = 0
        while (true) {
            try {
                return llm.generate(systemPrompt(), history.toList(), tools.specs)
            } catch (e: LlmException) {
                if (!e.retryable || attempt >= config.maxLlmRetries) throw e
                attempt++
                pause(config.retryDelayMs * attempt)
            }
        }
    }

    // ---------------------------------------------------------------- tool execution

    private suspend fun executeCall(call: ToolCall, callbacks: AgentCallbacks, guard: CallGuard): ToolResult {
        fun finish(result: ToolResult): ToolResult {
            callbacks.onToolResult(call, result)
            return result
        }

        // 1. Allow-list: the model can only use tools that exist.
        val tool = tools.find(call.name)
        if (tool == null) {
            guard.rejected++
            callbacks.onToolStart(call, call.name)
            return finish(ToolResult.error("Unknown tool '${call.name}'. Available tools: ${tools.names.joinToString()}."))
        }

        // 2. Protection against repeated identical calls.
        val signature = call.name + canonicalJson(call.args)
        if (guard.isDuplicate(signature, tool.risk)) {
            guard.rejected++
            callbacks.onToolStart(call, call.name)
            return finish(
                ToolResult.error(
                    "This exact call was already made in this request. Do not repeat it; use the earlier result or answer the user."
                )
            )
        }
        guard.remember(signature, tool.risk)

        // 3. Validate arguments (also gives the text shown in the confirmation dialog).
        val description = try {
            tool.describe(call.args)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            callbacks.onToolStart(call, call.name)
            return finish(ToolResult.error(e.message ?: "Invalid arguments."))
        }
        callbacks.onToolStart(call, description)

        // 4. Risk-based confirmation.
        if (tool.risk.requiresConfirmation) {
            val approved = callbacks.confirm(PendingAction(call.name, description, tool.risk))
            if (!approved) {
                return finish(ToolResult.error("The user declined this action. It was NOT performed. Do not retry it."))
            }
        }

        // 5. Execute through the existing repositories. Failures become an error result for the model.
        val result = try {
            tool.execute(call.args)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ToolResult.error(e.message?.takeIf { it.isNotBlank() } ?: "The action failed.")
        }
        if (result.success && tool.risk != ToolRisk.READ_ONLY) guard.dataChanged()
        return finish(result)
    }

    /** Tracks the calls of ONE run. */
    private class CallGuard {
        private val reads = mutableSetOf<String>()
        private val writes = mutableSetOf<String>()
        var rejected = 0

        fun isDuplicate(signature: String, risk: ToolRisk) =
            signature in (if (risk == ToolRisk.READ_ONLY) reads else writes)

        fun remember(signature: String, risk: ToolRisk) {
            (if (risk == ToolRisk.READ_ONLY) reads else writes).add(signature)
        }

        /** After a successful change, reading the same data again is legitimate (it is different now). */
        fun dataChanged() = reads.clear()
    }

    // ---------------------------------------------------------------- memory management

    private fun end(outcome: AgentOutcome): AgentOutcome {
        repairMemory(outcome.message)
        return outcome
    }

    /**
     * Leaves the memory in a state the LLM API accepts for the next message:
     * a dangling user message is removed; tool results are closed with a model message.
     */
    private fun repairMemory(note: String) {
        when (val last = history.lastOrNull()) {
            is AgentMessage.User -> history.removeAt(history.lastIndex)
            is AgentMessage.ToolResults -> history += AgentMessage.Model(note)
            is AgentMessage.Model -> if (last.toolCalls.isNotEmpty()) {
                history += AgentMessage.ToolResults(
                    last.toolCalls.map { it to ToolResult.error("Not executed.") }
                )
                history += AgentMessage.Model(note)
            }
            null -> Unit
        }
    }

    /** Drops the oldest turns (never the middle of a turn) when the memory is too long. */
    private fun trimHistory() {
        if (history.size <= config.maxHistoryMessages) return
        val earliest = history.size - config.maxHistoryMessages
        val cut = (earliest until history.size).firstOrNull { history[it] is AgentMessage.User } ?: return
        repeat(cut) { history.removeAt(0) }
    }

    private fun stepLimitMessage() =
        "I stopped after ${config.maxSteps} steps without finishing. Please try a smaller or more specific request."

    companion object {
        const val EMPTY_ANSWER = "I couldn't come up with an answer. Please try rephrasing."
        const val REPEATED_MESSAGE =
            "I stopped because I kept requesting actions that were unknown or already done. Please rephrase your request."
    }
}
