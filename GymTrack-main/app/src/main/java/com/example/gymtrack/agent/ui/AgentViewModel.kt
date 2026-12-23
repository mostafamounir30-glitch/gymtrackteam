package com.example.gymtrack.agent.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gymtrack.agent.AgentCallbacks
import com.example.gymtrack.agent.AgentModule
import com.example.gymtrack.agent.AgentOutcome
import com.example.gymtrack.agent.GymAgent
import com.example.gymtrack.agent.PendingAction
import com.example.gymtrack.agent.ToolCall
import com.example.gymtrack.agent.ToolResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ChatRole { USER, ASSISTANT, TOOL, ERROR }

data class ChatItem(val id: Long, val role: ChatRole, val text: String)

data class AgentUiState(
    val items: List<ChatItem> = emptyList(),
    val isRunning: Boolean = false,
    /** "Thinking…" / "Working… (step 2)" while a run is active. */
    val status: String? = null,
    /** Set while the agent waits for the user to approve a risky action. */
    val pendingAction: PendingAction? = null,
    val isConfigured: Boolean = true
)

/**
 * State holder of the Coach screen. It owns one [GymAgent] (= the conversation memory),
 * shows the agent's progress and relays the user's approval of risky actions.
 */
class AgentViewModel(
    private val agent: GymAgent,
    /** Days the agent asked to open (from the open_active_workout tool). */
    val openWorkoutRequests: Flow<Long> = emptyFlow(),
    isConfigured: Boolean = true
) : ViewModel() {

    private val _uiState = MutableStateFlow(AgentUiState(isConfigured = isConfigured))
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    private var runJob: Job? = null
    private var pendingConfirmation: CompletableDeferred<Boolean>? = null
    private var nextId = 0L
    private var lastToolItemId: Long? = null
    private var lastToolDescription: String = ""

    fun onSend(text: String) {
        val clean = text.trim().take(MAX_INPUT_LENGTH)
        val state = _uiState.value
        if (clean.isEmpty() || state.isRunning || !state.isConfigured) return

        addItem(ChatRole.USER, clean)
        _uiState.update { it.copy(isRunning = true, status = "Thinking…") }

        runJob = viewModelScope.launch {
            try {
                val outcome = agent.run(clean, callbacks)
                addItem(if (outcome is AgentOutcome.Answer) ChatRole.ASSISTANT else ChatRole.ERROR, outcome.message)
            } catch (e: CancellationException) {
                addItem(ChatRole.ERROR, "Stopped.")
                throw e
            } catch (e: Exception) {
                addItem(ChatRole.ERROR, "Something went wrong. Please try again.")
            } finally {
                _uiState.update { it.copy(isRunning = false, status = null, pendingAction = null) }
            }
        }
    }

    /** The user pressed Allow (true) or Cancel (false) in the confirmation dialog. */
    fun onConfirmation(approved: Boolean) {
        pendingConfirmation?.complete(approved)
    }

    fun onStop() {
        runJob?.cancel()
    }

    fun onNewChat() {
        if (_uiState.value.isRunning) return
        agent.reset()
        lastToolItemId = null
        _uiState.update { it.copy(items = emptyList()) }
    }

    private val callbacks = object : AgentCallbacks {
        override fun onThinking(step: Int) {
            _uiState.update { it.copy(status = if (step == 1) "Thinking…" else "Working… (step $step)") }
        }

        override fun onToolStart(call: ToolCall, description: String) {
            lastToolDescription = description
            lastToolItemId = addItem(ChatRole.TOOL, "⏳ $description")
        }

        override fun onToolResult(call: ToolCall, result: ToolResult) {
            val id = lastToolItemId ?: return
            val text = if (result.success) {
                "✅ $lastToolDescription"
            } else {
                "⚠️ $lastToolDescription\n${result.errorMessage.orEmpty()}"
            }
            _uiState.update { state ->
                state.copy(items = state.items.map { if (it.id == id) it.copy(text = text) else it })
            }
        }

        override suspend fun confirm(action: PendingAction): Boolean {
            val deferred = CompletableDeferred<Boolean>()
            pendingConfirmation = deferred
            _uiState.update { it.copy(pendingAction = action, status = "Waiting for your approval…") }
            try {
                return deferred.await()
            } finally {
                pendingConfirmation = null
                _uiState.update { it.copy(pendingAction = null) }
            }
        }
    }

    private fun addItem(role: ChatRole, text: String): Long {
        val id = nextId++
        _uiState.update { it.copy(items = it.items + ChatItem(id, role, text)) }
        return id
    }

    companion object {
        const val MAX_INPUT_LENGTH = 500

        /** Production wiring (needs Android + Room). Unit tests build the ViewModel directly. */
        fun create(context: Context): AgentViewModel {
            val requests = AgentModule.WorkoutRequests()
            return AgentViewModel(
                agent = AgentModule.createAgent(context, requests),
                openWorkoutRequests = requests.events,
                isConfigured = AgentModule.config().isConfigured
            )
        }
    }
}
