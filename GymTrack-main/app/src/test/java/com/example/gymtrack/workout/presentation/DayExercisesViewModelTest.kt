package com.example.gymtrack.workout.presentation

import com.example.gymtrack.data.entity.ExerciseEntity
import com.example.gymtrack.data.repository.ExerciseRepository
import com.example.gymtrack.workout.DayExercisesViewModel
import com.example.gymtrack.workout.ExerciseDraft
import com.example.gymtrack.workout.exerciseSummary
import com.example.gymtrack.workout.testutil.MainDispatcherRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class DayExercisesViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val dayId = 7L
    private val repository = mock<ExerciseRepository>()
    private val stored = MutableStateFlow<List<ExerciseEntity>>(emptyList())

    private fun exercise(id: Long, name: String, sets: Int = 3, reps: Int = 10, weight: Double? = null) =
        ExerciseEntity(id = id, workoutDayId = dayId, name = name, sets = sets, reps = reps, weightKg = weight)

    private fun viewModel(): DayExercisesViewModel {
        whenever(repository.observeExercises(dayId)).thenReturn(stored)
        return DayExercisesViewModel(repository, dayId)
    }

    @Test
    fun showsTheExercisesOfTheDayFromTheRepository() {
        stored.value = listOf(exercise(1, "Squat"), exercise(2, "Bench Press"))

        val vm = viewModel()

        assertEquals(listOf("Squat", "Bench Press"), vm.uiState.value.exercises.map { it.name })
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun updatesWhenTheStoredExercisesChange() {
        val vm = viewModel()
        assertTrue(vm.uiState.value.exercises.isEmpty())

        stored.value = listOf(exercise(1, "Deadlift"))

        assertEquals(1, vm.uiState.value.exercises.size)
    }

    @Test
    fun addExerciseSavesThroughTheRepository() = runTest {
        whenever(repository.addExercise(any(), any(), any(), any(), anyOrNull(), anyOrNull())).thenReturn(5L)
        val vm = viewModel()

        val error = vm.addExercise(ExerciseDraft("Squat", sets = 3, reps = 10, weightKg = 60.0))

        assertNull(error)
        verify(repository).addExercise(eq(dayId), eq("Squat"), eq(3), eq(10), eq(60.0), anyOrNull())
    }

    @Test
    fun duplicateNameOnTheSameDayIsRejectedWithoutSaving() = runTest {
        stored.value = listOf(exercise(1, "Squat"))
        val vm = viewModel()

        val error = vm.addExercise(ExerciseDraft("squat", 3, 10, null))

        assertNotNull(error)
        assertTrue(error!!.contains("already planned"))
        verify(repository, never()).addExercise(any(), any(), any(), any(), anyOrNull(), anyOrNull())
    }

    @Test
    fun failedSaveShowsAMessage() = runTest {
        whenever(repository.addExercise(any(), any(), any(), any(), anyOrNull(), anyOrNull()))
            .thenThrow(RuntimeException("db is locked"))
        val vm = viewModel()

        vm.addExercise(ExerciseDraft("Squat", 3, 10, null))

        assertNotNull(vm.uiState.value.message)
        assertFalse(vm.uiState.value.message!!.contains("db is locked"))
    }

    @Test
    fun deleteExerciseCallsTheRepository() = runTest {
        stored.value = listOf(exercise(1, "Squat"))
        val vm = viewModel()

        vm.deleteExercise(1L)

        verify(repository).deleteExercise(1L)
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun failedDeleteShowsAMessageThatCanBeDismissed() = runTest {
        whenever(repository.deleteExercise(any())).thenThrow(RuntimeException("boom"))
        val vm = viewModel()

        vm.deleteExercise(1L)
        assertNotNull(vm.uiState.value.message)

        vm.clearMessage()
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun summaryShowsWeightOnlyWhenItWasEntered() {
        assertEquals("3 sets x 10 reps", exerciseSummary(exercise(1, "A")))
        assertEquals("4 sets x 8 reps • 60 kg", exerciseSummary(exercise(1, "A", 4, 8, 60.0)))
        assertEquals("3 sets x 12 reps • 22.5 kg", exerciseSummary(exercise(1, "A", 3, 12, 22.5)))
    }
}
