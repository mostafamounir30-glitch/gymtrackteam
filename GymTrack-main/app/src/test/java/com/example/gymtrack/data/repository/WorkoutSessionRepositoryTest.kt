
package com.example.gymtrack.data.repository

import com.example.gymtrack.data.dao.SessionExerciseDraft
import com.example.gymtrack.data.dao.SessionWithDetails
import com.example.gymtrack.data.dao.WorkoutSessionDao
import com.example.gymtrack.data.entity.SessionExerciseEntity
import com.example.gymtrack.data.entity.SessionSetEntity
import com.example.gymtrack.data.entity.WorkoutSessionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

class WorkoutSessionRepositoryTest {

    private fun createSession(
        id: Long = 1L,
        startTime: Long = 10000L
    ) = WorkoutSessionEntity(
        id = id,
        workoutDayId = 5L,
        dayName = "Chest",
        planName = "Strength",
        startTime = startTime
    )

    private fun createExercise(
        id: Long = 1L,
        sessionId: Long = 1L
    ) = SessionExerciseEntity(
        id = id,
        sessionId = sessionId,
        exerciseId = 10L,
        exerciseName = "Bench Press",
        orderIndex = 0
    )

    private fun createSet(
        id: Long = 1L,
        exerciseId: Long = 1L
    ) = SessionSetEntity(
        id = id,
        sessionExerciseId = exerciseId,
        setNumber = 1,
        reps = 10,
        weightKg = 40.0,
        isCompleted = true,
        completedAt = 50000L
    )

    @Test
    fun startSession_savesCorrectData() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.insertSession(any())).thenReturn(1L)

        val repository = WorkoutSessionRepository(dao) { 10000L }

        val result = repository.startSession(
            dayId = 5L,
            dayName = "Chest",
            planName = "My Plan"
        )

        val captor = argumentCaptor<WorkoutSessionEntity>()
        verify(dao).insertSession(captor.capture())

        assertEquals(1L, result)
        assertEquals(5L, captor.firstValue.workoutDayId)
        assertEquals("Chest", captor.firstValue.dayName)
        assertEquals("My Plan", captor.firstValue.planName)
        assertEquals(10000L, captor.firstValue.startTime)
        assertNull(captor.firstValue.runningSinceMillis)
    }

    @Test
    fun startRunningSession_startsTimerImmediately() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.insertSession(any())).thenReturn(2L)

        val repository = WorkoutSessionRepository(dao) { 20000L }

        repository.startSession(
            dayId = 3L,
            dayName = "Back",
            planName = "Strength",
            startRunning = true
        )

        val captor = argumentCaptor<WorkoutSessionEntity>()
        verify(dao).insertSession(captor.capture())

        assertEquals(20000L, captor.firstValue.runningSinceMillis)
    }

    @Test
    fun startSession_allowsNullDayId() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.insertSession(any())).thenReturn(3L)

        val repository = WorkoutSessionRepository(dao) { 30000L }

        repository.startSession(
            dayId = null,
            dayName = "Custom",
            planName = "Personal"
        )

        val captor = argumentCaptor<WorkoutSessionEntity>()
        verify(dao).insertSession(captor.capture())

        assertNull(captor.firstValue.workoutDayId)
    }

    @Test
    fun getUnfinishedSessionForDay_returnsDaoResult() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val session = createSession()

        whenever(dao.getUnfinishedSessionForDay(5L))
            .thenReturn(session)

        val repository = WorkoutSessionRepository(dao)

        assertEquals(session, repository.getUnfinishedSessionForDay(5L))
        verify(dao).getUnfinishedSessionForDay(5L)
    }

    @Test
    fun getUnfinishedSessionForDay_returnsNullWhenMissing() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.getUnfinishedSessionForDay(5L)).thenReturn(null)

        val repository = WorkoutSessionRepository(dao)

        assertNull(repository.getUnfinishedSessionForDay(5L))
    }

    @Test
    fun getSessionDetails_returnsDaoResult() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val details = SessionWithDetails(createSession(), emptyList())

        whenever(dao.getSessionWithDetails(1L)).thenReturn(details)

        val repository = WorkoutSessionRepository(dao)

        assertEquals(details, repository.getSessionDetails(1L))
        verify(dao).getSessionWithDetails(1L)
    }

    @Test
    fun getSessionDetails_returnsNullWhenMissing() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.getSessionWithDetails(1L)).thenReturn(null)

        val repository = WorkoutSessionRepository(dao)

        assertNull(repository.getSessionDetails(1L))
    }

    @Test
    fun saveTimerState_updatesDao() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val repository = WorkoutSessionRepository(dao)

        repository.saveTimerState(1L, 50000L, 60000L)

        verify(dao).updateTimerState(1L, 50000L, 60000L)
    }

    @Test
    fun saveTimerState_allowsPausedTimer() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val repository = WorkoutSessionRepository(dao)

        repository.saveTimerState(1L, 50000L, null)

        verify(dao).updateTimerState(1L, 50000L, null)
    }

    @Test
    fun addExercisesWithSets_delegatesToDao() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val repository = WorkoutSessionRepository(dao)

        val draft = SessionExerciseDraft(
            exercise = createExercise(),
            sets = listOf(createSet())
        )

        repository.addExercisesWithSets(1L, listOf(draft))

        verify(dao).addExercisesWithSets(1L, listOf(draft))
    }

    @Test
    fun addExerciseWithSets_savesCorrectExercise() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.insertExerciseWithSets(any(), any())).thenReturn(7L)

        val repository = WorkoutSessionRepository(dao)

        val result = repository.addExerciseWithSets(
            sessionId = 3L,
            exerciseId = 12L,
            exerciseName = "Squat",
            orderIndex = 2,
            sets = listOf(createSet())
        )

        val captor = argumentCaptor<SessionExerciseEntity>()
        verify(dao).insertExerciseWithSets(captor.capture(), any())

        assertEquals(7L, result)
        assertEquals(3L, captor.firstValue.sessionId)
        assertEquals(12L, captor.firstValue.exerciseId)
        assertEquals("Squat", captor.firstValue.exerciseName)
        assertEquals(2, captor.firstValue.orderIndex)
    }

    @Test
    fun addExerciseWithSets_allowsNullExerciseId() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.insertExerciseWithSets(any(), any())).thenReturn(8L)

        val repository = WorkoutSessionRepository(dao)

        repository.addExerciseWithSets(
            3L, null, "Custom Exercise", 0, emptyList()
        )

        val captor = argumentCaptor<SessionExerciseEntity>()
        verify(dao).insertExerciseWithSets(captor.capture(), any())

        assertNull(captor.firstValue.exerciseId)
    }

    @Test
    fun getSets_returnsDaoResult() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val sets = listOf(createSet(), createSet(2L, 1L))

        whenever(dao.getSets(1L)).thenReturn(sets)

        val repository = WorkoutSessionRepository(dao)

        assertEquals(sets, repository.getSets(1L))
    }

    @Test
    fun updateSets_updatesDao() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val repository = WorkoutSessionRepository(dao)
        val sets = listOf(createSet(), createSet(2L))

        repository.updateSets(sets)

        verify(dao).updateSets(sets)
    }

    @Test
    fun deleteSet_deletesCorrectSet() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val repository = WorkoutSessionRepository(dao)

        repository.deleteSet(5L)

        verify(dao).deleteSet(5L)
    }

    @Test
    fun removeExerciseFromSession_deletesCorrectExercise() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val repository = WorkoutSessionRepository(dao)

        repository.removeExerciseFromSession(4L)

        verify(dao).deleteSessionExercise(4L)
    }

    @Test
    fun finishSessionWithDuration_savesCorrectDuration() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val repository = WorkoutSessionRepository(dao) { 30000L }

        repository.finishSessionWithDuration(7L, 65000L)

        verify(dao).markFinished(
            sessionId = 7L,
            endTime = 30000L,
            durationSeconds = 65L,
            accumulatedMillis = 65000L
        )
    }

    @Test
    fun finishSessionWithDuration_negativeDurationBecomesZero() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val repository = WorkoutSessionRepository(dao) { 40000L }

        repository.finishSessionWithDuration(8L, -5000L)

        verify(dao).markFinished(
            sessionId = 8L,
            endTime = 40000L,
            durationSeconds = 0L,
            accumulatedMillis = 0L
        )
    }

    @Test
    fun addExerciseToSession_savesCorrectData() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.insertSessionExercise(any())).thenReturn(9L)

        val repository = WorkoutSessionRepository(dao)

        val result = repository.addExerciseToSession(
            sessionId = 3L,
            exerciseId = 15L,
            exerciseName = "Deadlift",
            orderIndex = 4
        )

        val captor = argumentCaptor<SessionExerciseEntity>()
        verify(dao).insertSessionExercise(captor.capture())

        assertEquals(9L, result)
        assertEquals(3L, captor.firstValue.sessionId)
        assertEquals(15L, captor.firstValue.exerciseId)
        assertEquals("Deadlift", captor.firstValue.exerciseName)
        assertEquals(4, captor.firstValue.orderIndex)
    }

    @Test
    fun logSet_completedSet_savesCorrectData() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.insertSet(any())).thenReturn(10L)

        val repository = WorkoutSessionRepository(dao) { 60000L }

        val result = repository.logSet(
            sessionExerciseId = 3L,
            setNumber = 2,
            reps = 12,
            weightKg = 25.0,
            completed = true
        )

        val captor = argumentCaptor<SessionSetEntity>()
        verify(dao).insertSet(captor.capture())

        assertEquals(10L, result)
        assertEquals(3L, captor.firstValue.sessionExerciseId)
        assertEquals(2, captor.firstValue.setNumber)
        assertEquals(12, captor.firstValue.reps)
        assertEquals(25.0, captor.firstValue.weightKg!!, 0.001)
        assertTrue(captor.firstValue.isCompleted)
        assertEquals(60000L, captor.firstValue.completedAt)
    }

    @Test
    fun logSet_incompleteSet_hasNoCompletionTime() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.insertSet(any())).thenReturn(11L)

        val repository = WorkoutSessionRepository(dao) { 70000L }

        repository.logSet(
            sessionExerciseId = 4L,
            setNumber = 1,
            reps = 8,
            weightKg = 15.0,
            completed = false
        )

        val captor = argumentCaptor<SessionSetEntity>()
        verify(dao).insertSet(captor.capture())

        assertFalse(captor.firstValue.isCompleted)
        assertNull(captor.firstValue.completedAt)
    }

    @Test
    fun logSet_allowsNullWeight() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.insertSet(any())).thenReturn(12L)

        val repository = WorkoutSessionRepository(dao)

        repository.logSet(1L, 1, 10, null)

        val captor = argumentCaptor<SessionSetEntity>()
        verify(dao).insertSet(captor.capture())

        assertNull(captor.firstValue.weightKg)
    }

    @Test
    fun updateSet_updatesDao() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val repository = WorkoutSessionRepository(dao)
        val set = createSet()

        repository.updateSet(set)

        verify(dao).updateSet(set)
    }

    @Test
    fun finishSession_updatesSessionWithDuration() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val session = createSession(startTime = 10000L)

        whenever(dao.getSession(1L)).thenReturn(session)

        val repository = WorkoutSessionRepository(dao) { 75000L }

        repository.finishSession(1L)

        val captor = argumentCaptor<WorkoutSessionEntity>()
        verify(dao).updateSession(captor.capture())

        assertEquals(75000L, captor.firstValue.endTime)
        assertEquals(65L, captor.firstValue.durationSeconds)
    }

    @Test
    fun finishSession_missingSessionDoesNothing() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.getSession(9L)).thenReturn(null)

        val repository = WorkoutSessionRepository(dao) { 50000L }

        repository.finishSession(9L)

        verify(dao).getSession(9L)
        verifyNoMoreInteractions(dao)
    }

    @Test
    fun finishSession_negativeDurationBecomesZero() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val session = createSession(startTime = 50000L)

        whenever(dao.getSession(1L)).thenReturn(session)

        val repository = WorkoutSessionRepository(dao) { 30000L }

        repository.finishSession(1L)

        val captor = argumentCaptor<WorkoutSessionEntity>()
        verify(dao).updateSession(captor.capture())

        assertEquals(0L, captor.firstValue.durationSeconds)
    }

    @Test
    fun saveCompletedSession_delegatesToDao() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.insertSessionWithDetails(any(), any())).thenReturn(20L)

        val repository = WorkoutSessionRepository(dao)
        val session = createSession()
        val drafts = listOf(
            SessionExerciseDraft(createExercise(), listOf(createSet()))
        )

        val result = repository.saveCompletedSession(session, drafts)

        assertEquals(20L, result)
        verify(dao).insertSessionWithDetails(session, drafts)
    }

    @Test
    fun deleteSession_deletesCorrectSession() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val repository = WorkoutSessionRepository(dao)

        repository.deleteSession(15L)

        verify(dao).deleteSession(15L)
    }

    @Test
    fun observeAllSessions_emitsDaoData() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val sessions = listOf(createSession())

        whenever(dao.observeAllSessions()).thenReturn(flowOf(sessions))

        val repository = WorkoutSessionRepository(dao)

        assertEquals(sessions, repository.observeAllSessions().first())
    }

    @Test
    fun observeSessionsForDay_emitsDaoData() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val sessions = listOf(createSession())

        whenever(dao.observeSessionsForDay(5L)).thenReturn(flowOf(sessions))

        val repository = WorkoutSessionRepository(dao)

        assertEquals(sessions, repository.observeSessionsForDay(5L).first())
    }

    @Test
    fun observeSessionDetails_emitsDaoData() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val details = SessionWithDetails(createSession(), emptyList())

        whenever(dao.observeSessionWithDetails(1L))
            .thenReturn(flowOf(details))

        val repository = WorkoutSessionRepository(dao)

        assertEquals(details, repository.observeSessionDetails(1L).first())
    }

    @Test
    fun observeAllSessionDetails_emitsDaoData() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val details = listOf(SessionWithDetails(createSession(), emptyList()))

        whenever(dao.observeAllSessionsWithDetails())
            .thenReturn(flowOf(details))

        val repository = WorkoutSessionRepository(dao)

        assertEquals(details, repository.observeAllSessionDetails().first())
    }

    @Test
    fun observeLastFinishedSession_emitsDaoData() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val session = createSession()

        whenever(dao.observeLastFinishedSession()).thenReturn(flowOf(session))

        val repository = WorkoutSessionRepository(dao)

        assertEquals(session, repository.observeLastFinishedSession().first())
    }

    @Test
    fun observeFinishedSessionCount_emitsDaoData() = runTest {
        val dao = mock<WorkoutSessionDao>()
        whenever(dao.observeFinishedSessionCount()).thenReturn(flowOf(5))

        val repository = WorkoutSessionRepository(dao)

        assertEquals(5, repository.observeFinishedSessionCount().first())
    }

    @Test
    fun observeFinishedSessionsBetween_emitsDaoData() = runTest {
        val dao = mock<WorkoutSessionDao>()
        val sessions = listOf(createSession())

        whenever(dao.observeFinishedSessionsBetween(100L, 200L))
            .thenReturn(flowOf(sessions))

        val repository = WorkoutSessionRepository(dao)

        assertEquals(
            sessions,
            repository.observeFinishedSessionsBetween(100L, 200L).first()
        )
    }
}
