package com.example.gymtrack.agent

import com.example.gymtrack.agent.ui.AgentViewModel
import com.example.gymtrack.agent.ui.ChatRole
import com.example.gymtrack.workout.testutil.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AgentViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private fun viewModel(
        llm: LlmClient,
        vararg tools: AgentTool,
        configured: Boolean = true
    ) = AgentViewModel(
        agent = GymAgent(llm, ToolRegistry(tools.toList()), { "SYSTEM" }),
        isConfigured = configured
    )

    private fun AgentViewModel.roles() = uiState.value.items.map { it.role }

    @Test
    fun showsUserMessageAndFinalAnswer() {
        val vm = viewModel(ScriptedLlm(say("Hello!")))

        vm.onSend("  hi  ")

        val items = vm.uiState.value.items
        assertEquals(listOf(ChatRole.USER, ChatRole.ASSISTANT), items.map { it.role })
        assertEquals("hi", items[0].text)
        assertEquals("Hello!", items[1].text)
        assertFalse(vm.uiState.value.isRunning)
        assertNull(vm.uiState.value.status)
    }

    @Test
    fun ignoresBlankInput() {
        val llm = ScriptedLlm(say("x"))
        val vm = viewModel(llm)

        vm.onSend("   ")

        assertTrue(vm.uiState.value.items.isEmpty())
        assertEquals(0, llm.callCount)
    }

    @Test
    fun doesNothingWhenTheAgentIsNotConfigured() {
        val llm = ScriptedLlm(say("x"))
        val vm = viewModel(llm, configured = false)

        vm.onSend("hello")

        assertTrue(vm.uiState.value.items.isEmpty())
        assertEquals(0, llm.callCount)
        assertFalse(vm.uiState.value.isConfigured)
    }

    @Test
    fun limitsTheLengthOfTheUserMessage() {
        val llm = ScriptedLlm(say("ok"))
        val vm = viewModel(llm)

        vm.onSend("a".repeat(AgentViewModel.MAX_INPUT_LENGTH + 100))

        assertEquals(AgentViewModel.MAX_INPUT_LENGTH, vm.uiState.value.items.first().text.length)
    }

    @Test
    fun readToolRunsWithoutAskingAndShowsProgress() {
        val tool = FakeTool("list_workout_plans", ToolRisk.READ_ONLY, "List plans")
        val vm = viewModel(ScriptedLlm(callTools(call("list_workout_plans")), say("You have 2 plans.")), tool)

        vm.onSend("my plans?")

        assertEquals(1, tool.executed.size)
        assertEquals(listOf(ChatRole.USER, ChatRole.TOOL, ChatRole.ASSISTANT), vm.roles())
        assertEquals("✅ List plans", vm.uiState.value.items[1].text)
        assertNull(vm.uiState.value.pendingAction)
    }

    @Test
    fun writeToolWaitsForApprovalAndRunsAfterAllow() {
        val tool = FakeTool("add_exercise_to_day", ToolRisk.WRITE, "Add Squat 3x10")
        val vm = viewModel(ScriptedLlm(callTools(call("add_exercise_to_day")), say("Added.")), tool)

        vm.onSend("add squats")

        // The run is suspended at the confirmation dialog: nothing was executed yet.
        val pending = vm.uiState.value.pendingAction
        assertNotNull(pending)
        assertEquals("Add Squat 3x10", pending!!.description)
        assertEquals(ToolRisk.WRITE, pending.risk)
        assertTrue(vm.uiState.value.isRunning)
        assertTrue(tool.executed.isEmpty())

        vm.onConfirmation(true)

        assertEquals(1, tool.executed.size)
        assertNull(vm.uiState.value.pendingAction)
        assertFalse(vm.uiState.value.isRunning)
        assertEquals("Added.", vm.uiState.value.items.last().text)
        assertTrue(vm.uiState.value.items.any { it.text == "✅ Add Squat 3x10" })
    }

    @Test
    fun declinedActionIsNotExecuted() {
        val tool = FakeTool("delete_exercise", ToolRisk.DESTRUCTIVE, "Delete Squat")
        val vm = viewModel(ScriptedLlm(callTools(call("delete_exercise")), say("OK, I did not delete it.")), tool)

        vm.onSend("delete squat")
        assertEquals(ToolRisk.DESTRUCTIVE, vm.uiState.value.pendingAction?.risk)
        vm.onConfirmation(false)

        assertTrue(tool.executed.isEmpty())
        val toolItem = vm.uiState.value.items.first { it.role == ChatRole.TOOL }
        assertTrue(toolItem.text.startsWith("⚠️ Delete Squat"))
        assertTrue(toolItem.text.contains("declined"))
        assertEquals(ChatRole.ASSISTANT, vm.uiState.value.items.last().role)
    }

    @Test
    fun failedRunShowsAnErrorBubble() {
        val vm = viewModel(ScriptedLlm(LlmException(LlmErrorKind.AUTH, "The AI key was rejected (HTTP 403).")))

        vm.onSend("hi")

        val last = vm.uiState.value.items.last()
        assertEquals(ChatRole.ERROR, last.role)
        assertEquals("The AI key was rejected (HTTP 403).", last.text)
        assertFalse(vm.uiState.value.isRunning)
    }

    @Test
    fun stopCancelsARunThatIsWaitingForTheModel() {
        val never = CompletableDeferred<LlmResponse>()
        val hanging = object : LlmClient {
            override suspend fun generate(systemPrompt: String, history: List<AgentMessage>, tools: List<ToolSpec>) =
                never.await()
        }
        val vm = viewModel(hanging)

        vm.onSend("hi")
        assertTrue(vm.uiState.value.isRunning)
        vm.onStop()

        assertFalse(vm.uiState.value.isRunning)
        assertEquals("Stopped.", vm.uiState.value.items.last().text)
    }

    @Test
    fun newChatClearsScreenAndAgentMemory() {
        val vm = viewModel(ScriptedLlm(say("one")))
        vm.onSend("first")

        vm.onNewChat()

        assertTrue(vm.uiState.value.items.isEmpty())
    }

    @Test
    fun newChatIsIgnoredWhileARunIsActive() {
        val never = CompletableDeferred<LlmResponse>()
        val hanging = object : LlmClient {
            override suspend fun generate(systemPrompt: String, history: List<AgentMessage>, tools: List<ToolSpec>) =
                never.await()
        }
        val vm = viewModel(hanging)
        vm.onSend("hi")

        vm.onNewChat()

        assertEquals(1, vm.uiState.value.items.size)
        vm.onStop()
    }
}
