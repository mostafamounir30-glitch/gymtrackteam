package com.example.gymtrack.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.gymtrack.activeworkout.presentation.MAX_EXERCISE_NAME_LENGTH
import com.example.gymtrack.activeworkout.presentation.MAX_SETS_PER_EXERCISE
import com.example.gymtrack.data.GymTrackData
import com.example.gymtrack.data.entity.ExerciseEntity
import com.example.gymtrack.data.repository.ExerciseRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------------------------
// "Planned exercises of a training day": list + add + delete on the Day Details screen.
// It uses the EXISTING ExerciseRepository (the same one the Active Workout screen reads when a
// workout starts) and plugs into the existing `exerciseContent` hook of workoutNavGraph.
// ---------------------------------------------------------------------------------------------

private const val MAX_REPS = 999
private const val MAX_WEIGHT_KG = 9_999.99

/** A validated exercise ready to be saved. */
data class ExerciseDraft(
    val name: String,
    val sets: Int,
    val reps: Int,
    val weightKg: Double?
)

data class ExerciseFormErrors(
    val name: String? = null,
    val sets: String? = null,
    val reps: String? = null,
    val weight: String? = null
) {
    val hasErrors: Boolean get() = name != null || sets != null || reps != null || weight != null
}

data class ExerciseFormResult(val draft: ExerciseDraft?, val errors: ExerciseFormErrors)

/** Validation of the "Add exercise" form. Same limits as the rest of the app (and the AI agent). */
object ExerciseFormValidator {

    fun validate(name: String, sets: String, reps: String, weight: String): ExerciseFormResult {
        val cleanName = name.trim()
        val nameError = when {
            cleanName.isEmpty() -> "Enter an exercise name"
            cleanName.length > MAX_EXERCISE_NAME_LENGTH -> "At most $MAX_EXERCISE_NAME_LENGTH characters"
            else -> null
        }

        val setsValue = sets.trim().toIntOrNull()
        val setsError = if (setsValue == null || setsValue !in 1..MAX_SETS_PER_EXERCISE) {
            "Enter 1 to $MAX_SETS_PER_EXERCISE sets"
        } else null

        val repsValue = reps.trim().toIntOrNull()
        val repsError = if (repsValue == null || repsValue !in 1..MAX_REPS) "Enter 1 to $MAX_REPS reps" else null

        // Weight is optional. Both "62.5" and "62,5" are accepted.
        val weightText = weight.trim().replace(',', '.')
        var weightValue: Double? = null
        var weightError: String? = null
        if (weightText.isNotEmpty()) {
            val parsed = weightText.toDoubleOrNull()
            if (parsed == null || parsed.isNaN() || parsed.isInfinite() || parsed < 0.0 || parsed > MAX_WEIGHT_KG) {
                weightError = "Enter 0 to $MAX_WEIGHT_KG kg"
            } else {
                weightValue = parsed
            }
        }

        val errors = ExerciseFormErrors(nameError, setsError, repsError, weightError)
        if (errors.hasErrors) return ExerciseFormResult(null, errors)
        return ExerciseFormResult(ExerciseDraft(cleanName, setsValue!!, repsValue!!, weightValue), errors)
    }
}

data class DayExercisesUiState(
    val exercises: List<ExerciseEntity> = emptyList(),
    val isLoading: Boolean = true,
    /** Problem of the last delete / failed save, shown under the list. */
    val message: String? = null
)

class DayExercisesViewModel(
    private val repository: ExerciseRepository,
    private val dayId: Long
) : ViewModel() {

    private val _uiState = MutableStateFlow(DayExercisesUiState())
    val uiState: StateFlow<DayExercisesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeExercises(dayId).collect { list ->
                _uiState.update { it.copy(exercises = list, isLoading = false) }
            }
        }
    }

    /**
     * Saves the exercise. Returns an error text right away when it must not be saved
     * (the dialog shows it), or null when the save was started.
     */
    fun addExercise(draft: ExerciseDraft): String? {
        if (_uiState.value.exercises.any { it.name.equals(draft.name, ignoreCase = true) }) {
            return "\"${draft.name}\" is already planned on this day."
        }
        viewModelScope.launch {
            try {
                repository.addExercise(dayId, draft.name, draft.sets, draft.reps, draft.weightKg, null)
                _uiState.update { it.copy(message = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(message = "Could not save the exercise. Please try again.") }
            }
        }
        return null
    }

    fun deleteExercise(exerciseId: Long) {
        viewModelScope.launch {
            try {
                repository.deleteExercise(exerciseId)
                _uiState.update { it.copy(message = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(message = "Could not delete the exercise. Please try again.") }
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}

/** Entry point for the navigation graph: `exerciseContent = { dayId -> DayExercisesSection(dayId) }`. */
@Composable
fun DayExercisesSection(dayId: Long) {
    val appContext = LocalContext.current.applicationContext
    val viewModel: DayExercisesViewModel = viewModel(
        key = "day_exercises_$dayId",
        factory = viewModelFactory {
            initializer { DayExercisesViewModel(GymTrackData.exercises(appContext), dayId) }
        }
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    DayExercisesContent(
        state = state,
        onAdd = viewModel::addExercise,
        onDelete = viewModel::deleteExercise,
        onDismissMessage = viewModel::clearMessage
    )
}

@Composable
fun DayExercisesContent(
    state: DayExercisesUiState,
    onAdd: (ExerciseDraft) -> String?,
    onDelete: (Long) -> Unit,
    onDismissMessage: () -> Unit
) {
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ExerciseEntity?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.exercises.isEmpty() && !state.isLoading) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = WorkoutColors.Card)
            ) {
                Text(
                    text = "No exercises added to this day yet.",
                    color = WorkoutColors.TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(20.dp)
                )
            }
        }

        state.exercises.forEach { exercise ->
            ExerciseRow(exercise = exercise, onDeleteClick = { pendingDelete = exercise })
        }

        state.message?.let {
            ErrorText(text = it)
            TextButton(onClick = onDismissMessage) { Text("Dismiss", color = WorkoutColors.TextPrimary) }
        }

        Spacer(modifier = Modifier.height(2.dp))
        OrangeButton(
            text = "Add Exercise",
            onClick = { showAddDialog = true },
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (showAddDialog) {
        AddPlannedExerciseDialog(
            onDismiss = { showAddDialog = false },
            onSubmit = { draft ->
                val error = onAdd(draft)
                if (error == null) showAddDialog = false
                error
            }
        )
    }

    pendingDelete?.let { exercise ->
        DeleteConfirmationDialog(
            title = "Delete exercise?",
            message = "\"${exercise.name}\" will be removed from this day. Past workout history is kept.",
            onConfirm = {
                onDelete(exercise.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }
}

@Composable
private fun ExerciseRow(exercise: ExerciseEntity, onDeleteClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = WorkoutColors.Card)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = exercise.name,
                    color = WorkoutColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = exerciseSummary(exercise),
                    color = WorkoutColors.TextSecondary,
                    fontSize = 13.sp
                )
            }
            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete ${exercise.name}",
                    tint = WorkoutColors.Error
                )
            }
        }
    }
}

/** "3 sets x 10 reps • 60 kg" (weight only when it was entered). */
internal fun exerciseSummary(exercise: ExerciseEntity): String {
    val base = "${exercise.sets} sets x ${exercise.reps} reps"
    val weight = exercise.weightKg ?: return base
    val text = if (weight % 1.0 == 0.0) weight.toLong().toString() else weight.toString()
    return "$base • $text kg"
}

@Composable
private fun AddPlannedExerciseDialog(
    onDismiss: () -> Unit,
    onSubmit: (ExerciseDraft) -> String?
) {
    var name by rememberSaveable { mutableStateOf("") }
    var sets by rememberSaveable { mutableStateOf("3") }
    var reps by rememberSaveable { mutableStateOf("10") }
    var weight by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var saveError by rememberSaveable { mutableStateOf<String?>(null) }

    val result = ExerciseFormValidator.validate(name, sets, reps, weight)
    val errors = result.errors

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WorkoutColors.Card,
        title = { Text("Add Exercise", color = WorkoutColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(MAX_EXERCISE_NAME_LENGTH)
                        saveError = null
                    },
                    label = { Text("Exercise name") },
                    singleLine = true,
                    isError = submitted && errors.name != null,
                    supportingText = { if (submitted && errors.name != null) Text(errors.name) },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    ),
                    colors = workoutTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = sets,
                        onValueChange = { sets = it.filter(Char::isDigit).take(2) },
                        label = { Text("Sets") },
                        singleLine = true,
                        isError = submitted && errors.sets != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        colors = workoutTextFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = reps,
                        onValueChange = { reps = it.filter(Char::isDigit).take(3) },
                        label = { Text("Reps") },
                        singleLine = true,
                        isError = submitted && errors.reps != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        colors = workoutTextFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = weight,
                    onValueChange = { weight = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(7) },
                    label = { Text("Weight in kg (optional)") },
                    singleLine = true,
                    isError = submitted && errors.weight != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    colors = workoutTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (submitted) {
                    (errors.sets ?: errors.reps ?: errors.weight)?.let { ErrorText(text = it) }
                }
                saveError?.let { ErrorText(text = it) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                submitted = true
                val draft = result.draft
                if (draft != null) saveError = onSubmit(draft)
            }) {
                Text("Add", color = WorkoutColors.Orange, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = WorkoutColors.TextPrimary) }
        }
    )
}
