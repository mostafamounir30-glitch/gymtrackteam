package com.example.gymtrack.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.gymtrack.agent.ToolRisk

private val Dark = Color(0xFF101010)
private val CardColor = Color(0xFF202020)
private val Orange = Color(0xFFFF8A00)
private val Gray = Color(0xFFAAAAAA)
private val ErrorRed = Color(0xFFE57373)

private val suggestions = listOf(
    "What is in my workout plans?",
    "How did my last workouts go?",
    "Create a 3-day push/pull/legs plan",
    "Show my progress this month"
)

/** Entry point used by the navigation graph. */
@Composable
fun AgentRoute(onOpenWorkout: (dayId: Long) -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val viewModel: AgentViewModel = viewModel(
        factory = viewModelFactory { initializer { AgentViewModel.create(appContext) } }
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // The agent's open_active_workout tool only sends an event; navigation stays in the nav graph.
    LaunchedEffect(viewModel) {
        viewModel.openWorkoutRequests.collect { dayId -> onOpenWorkout(dayId) }
    }

    AgentScreen(
        state = state,
        onSend = viewModel::onSend,
        onStop = viewModel::onStop,
        onNewChat = viewModel::onNewChat,
        onConfirm = viewModel::onConfirmation
    )
}

@Composable
fun AgentScreen(
    state: AgentUiState,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onNewChat: () -> Unit,
    onConfirm: (Boolean) -> Unit
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(state.items.size) {
        if (state.items.isNotEmpty()) listState.animateScrollToItem(state.items.lastIndex)
    }

    Column(modifier = Modifier.fillMaxSize().background(Dark)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("GymTrack Coach", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("AI assistant that can use your workout data", color = Gray, fontSize = 13.sp)
            }
            IconButton(onClick = onNewChat, enabled = !state.isRunning) {
                Icon(Icons.Default.Delete, contentDescription = "New chat", tint = Gray)
            }
        }

        if (!state.isConfigured) {
            Text(
                "AI is not configured. Add GEMINI_API_KEY (or AGENT_PROXY_URL) to local.properties and rebuild.",
                color = ErrorRed,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.items.isEmpty()) {
                EmptyState(enabled = state.isConfigured, onPick = onSend)
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.items, key = { it.id }) { ChatBubble(it) }
                }
            }
        }

        if (state.isRunning) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(color = Orange, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(state.status ?: "Working…", color = Gray, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onStop) { Text("Stop", color = Orange) }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(AgentViewModel.MAX_INPUT_LENGTH) },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask your coach…", color = Gray) },
                enabled = state.isConfigured && !state.isRunning,
                maxLines = 3,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    disabledTextColor = Gray,
                    focusedBorderColor = Orange,
                    unfocusedBorderColor = Color(0xFF3A3A3A),
                    cursorColor = Orange
                )
            )
            IconButton(
                onClick = {
                    onSend(input)
                    input = ""
                },
                enabled = input.isNotBlank() && state.isConfigured && !state.isRunning
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (input.isNotBlank() && !state.isRunning) Orange else Gray
                )
            }
        }
    }

    // Risk-based confirmation: the agent loop is suspended until the user decides.
    state.pendingAction?.let { action ->
        val destructive = action.risk == ToolRisk.DESTRUCTIVE
        AlertDialog(
            onDismissRequest = { onConfirm(false) },
            containerColor = CardColor,
            title = {
                Text(if (destructive) "Delete?" else "Allow this change?", color = Color.White)
            },
            text = { Text(action.description, color = Color.White) },
            confirmButton = {
                TextButton(onClick = { onConfirm(true) }) {
                    Text(if (destructive) "Delete" else "Allow", color = if (destructive) ErrorRed else Orange)
                }
            },
            dismissButton = {
                TextButton(onClick = { onConfirm(false) }) { Text("Cancel", color = Gray) }
            }
        )
    }
}

@Composable
private fun EmptyState(enabled: Boolean, onPick: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Try asking:", color = Gray, fontSize = 14.sp, modifier = Modifier.padding(bottom = 12.dp))
        suggestions.forEach { suggestion ->
            Box(
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .fillMaxWidth()
                    .background(CardColor, RoundedCornerShape(16.dp))
                    .clickable(enabled = enabled) { onPick(suggestion) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(suggestion, color = if (enabled) Color.White else Gray)
            }
        }
    }
}

@Composable
private fun ChatBubble(item: ChatItem) {
    val isUser = item.role == ChatRole.USER
    val background = when (item.role) {
        ChatRole.USER -> Orange
        ChatRole.ASSISTANT -> CardColor
        ChatRole.TOOL -> Color(0xFF181818)
        ChatRole.ERROR -> Color(0xFF3A1F1F)
    }
    val textColor = when (item.role) {
        ChatRole.USER -> Color.Black
        ChatRole.TOOL -> Gray
        ChatRole.ERROR -> ErrorRed
        ChatRole.ASSISTANT -> Color.White
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Text(
            text = item.text,
            color = textColor,
            fontSize = if (item.role == ChatRole.TOOL) 12.sp else 15.sp,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .background(background, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}
