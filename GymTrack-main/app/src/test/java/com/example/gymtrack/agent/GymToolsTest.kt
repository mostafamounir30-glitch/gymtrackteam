package com.example.gymtrack.agent

import com.example.gymtrack.data.dao.SessionExerciseWithSets
import com.example.gymtrack.data.dao.SessionWithDetails
import com.example.gymtrack.data.entity.ExerciseEntity
import com.example.gymtrack.data.entity.SessionExerciseEntity
import com.example.gymtrack.data.entity.SessionSetEntity
import com.example.gymtrack.data.entity.UserProfileEntity
import com.example.gymtrack.data.entity.WorkoutSessionEntity
import com.example.gymtrack.data.repository.ExerciseRepository
import com.example.gymtrack.data.repository.UserProfileRepository
import com.example.gymtrack.data.repository.WorkoutSessionRepository
import com.example.gymtrack.workout.Weekday
import com.example.gymtrack.workout.WorkoutDay
import com.example.gymtrack.workout.WorkoutDayDetails
import com.example.gymtrack.workout.WorkoutDayInput
import com.example.gymtrack.workout.WorkoutPlan
import com.example.gymtrack.workout.WorkoutRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever


class GymToolsTest {

    private val now = 1_800_000_000_000L
    private val dayMs = 86_400_000L

    private val profiles = mock<UserProfileRepository>()
    private val workouts = mock<WorkoutRepository>()
    private val exercises = mock<ExerciseRepository>()
    private val sessions = mock<WorkoutSessionRepository>()
    private val openedDays = mutableListOf<Long>()
    private val navigator = AgentNavigator { openedDays += it }

    private val pushDay = WorkoutDay(id = 7, planId = 1, name = "Push Day", weekday = Weekday.MONDAY, orderIndex = 0, exerciseCount = 2)
    private val pushDetails = WorkoutDayDetails(pushDay, "PPL")

    private fun stubDay(details: WorkoutDayDetails? = pushDetails, id: Long = 7) {
        whenever(workouts.observeDay(id)).thenReturn(flowOf(details))
    }

    @Suppress("UNCHECKED_CAST")
    private fun ToolResult.list(key: String) = payload[key] as List<Map<String, Any?>>

    private fun exercise(id: Long, name: String, sets: Int = 3, reps: Int = 10, weight: Double? = null) =
        ExerciseEntity(id = id, workoutDayId = 7, name = name, sets = sets, reps = reps, weightKg = weight)

    // ------------------------------------------------------------------ registry

    @Test
    fun registryContainsEveryToolAndEachSpecIsWellFormed() {
        val registry = gymToolRegistry(profiles, workouts, exercises, sessions, navigator) { now }

        assertEquals(
            setOf(
                "get_user_profile", "list_workout_plans", "get_day_exercises", "get_workout_history",
                "get_progress_statistics", "create_workout_plan", "add_exercise_to_day", "delete_exercise",
                "open_active_workout"
            ),
            registry.names.toSet()
        )
        registry.specs.forEach { spec ->
            assertTrue("${spec.name} needs a description", spec.description.isNotBlank())
            @Suppress("UNCHECKED_CAST")
            val properties = spec.parameters["properties"] as Map<String, *>
            val required = spec.parameters["required"] as? List<*> ?: emptyList<Any>()
            assertTrue("${spec.name}: required must be declared properties", properties.keys.containsAll(required.map { it.toString() }))
        }
    }

    @Test
    fun onlyReadToolsRunWithoutConfirmation() {
        val registry = gymToolRegistry(profiles, workouts, exercises, sessions, navigator) { now }
        fun risk(name: String) = registry.find(name)!!.risk

        listOf("get_user_profile", "list_workout_plans", "get_day_exercises", "get_workout_history",
            "get_progress_statistics", "open_active_workout").forEach { assertEquals(it, ToolRisk.READ_ONLY, risk(it)) }
        assertEquals(ToolRisk.WRITE, risk("create_workout_plan"))
        assertEquals(ToolRisk.WRITE, risk("add_exercise_to_day"))
        assertEquals(ToolRisk.DESTRUCTIVE, risk("delete_exercise"))
    }

    //  get_user_profile

    @Test
    fun profileToolReturnsTheStoredProfile() = runTest {
        whenever(profiles.getProfile()).thenReturn(
            UserProfileEntity(id = 1, name = "Sara", heightCm = 170.0, weightKg = 65.5, trainingDaysPerWeek = 4,
                createdAt = 0, updatedAt = 0, age = 22)
        )

        val result = GetUserProfileTool(profiles).execute(emptyMap())

        assertTrue(result.success)
        assertEquals("Sara", result.payload["name"])
        assertEquals(4, result.payload["training_days_per_week"])
        assertEquals(22, result.payload["age"])
    }

    @Test
    fun profileToolReportsAMissingProfile() = runTest {
        whenever(profiles.getProfile()).thenReturn(null)

        val result = GetUserProfileTool(profiles).execute(emptyMap())

        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("profile"))
    }

    // list_workout_plans

    @Test
    fun listPlansReturnsIdsAndDays() = runTest {
        whenever(workouts.observePlans()).thenReturn(flowOf(listOf(WorkoutPlan(1, "PPL", 0, listOf(pushDay)))))

        val result = ListWorkoutPlansTool(workouts).execute(emptyMap())

        assertEquals(1, result.payload["plan_count"])
        val plan = result.list("plans").single()
        assertEquals(1L, plan["plan_id"])
        @Suppress("UNCHECKED_CAST")
        val day = (plan["days"] as List<Map<String, Any?>>).single()
        assertEquals(7L, day["day_id"])
        assertEquals("MONDAY", day["weekday"])
        assertEquals(2, day["exercise_count"])
    }

    @Test
    fun listPlansWithNoPlansReturnsAnEmptyList() = runTest {
        whenever(workouts.observePlans()).thenReturn(flowOf(emptyList()))

        val result = ListWorkoutPlansTool(workouts).execute(emptyMap())

        assertTrue(result.success)
        assertEquals(0, result.payload["plan_count"])
    }

    // get_day_exercises

    @Test
    fun dayExercisesToolReturnsPlannedExercises() = runTest {
        stubDay()
        whenever(exercises.getExercises(7L)).thenReturn(listOf(exercise(11, "Squat", 5, 5, 100.0), exercise(12, "Lunge")))

        val result = GetDayExercisesTool(workouts, exercises).execute(mapOf("day_id" to 7))

        assertEquals("Push Day", result.payload["day_name"])
        val list = result.list("exercises")
        assertEquals(listOf("Squat", "Lunge"), list.map { it["name"] })
        assertEquals(11L, list[0]["exercise_id"])
        assertEquals(100.0, list[0]["weight_kg"])
        assertNull(list[1]["weight_kg"])
    }

    @Test
    fun dayExercisesToolRejectsAnUnknownDay() = runTest {
        stubDay(details = null, id = 99)

        val result = GetDayExercisesTool(workouts, exercises).execute(mapOf("day_id" to 99))

        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("99"))
    }

    @Test
    fun dayExercisesToolRequiresADayId() {
        assertThrows(ToolArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { GetDayExercisesTool(workouts, exercises).describe(emptyMap()) }
        }
    }

    //  get_workout_history

    private fun finishedSession(id: Long, startedAgoDays: Int, sets: List<SessionSetEntity>) = SessionWithDetails(
        session = WorkoutSessionEntity(
            id = id, workoutDayId = 7, dayName = "Push Day", planName = "PPL",
            startTime = now - startedAgoDays * dayMs, endTime = now - startedAgoDays * dayMs + 3_600_000, durationSeconds = 3_600
        ),
        exercises = listOf(
            SessionExerciseWithSets(SessionExerciseEntity(id = id * 10, sessionId = id, exerciseId = 11, exerciseName = "Squat"), sets)
        )
    )

    private fun set(n: Int, reps: Int, kg: Double?, done: Boolean) =
        SessionSetEntity(sessionExerciseId = 0, setNumber = n, reps = reps, weightKg = kg, isCompleted = done)

    @Test
    fun historyToolListsOnlyFinishedSessionsNewestFirstAndRespectsTheLimit() = runTest {
        val unfinished = SessionWithDetails(
            WorkoutSessionEntity(id = 3, workoutDayId = 7, dayName = "Pull Day", planName = "PPL", startTime = now), emptyList()
        )
        whenever(sessions.observeAllSessionDetails()).thenReturn(
            flowOf(
                listOf(
                    finishedSession(1, 5, emptyList()),
                    unfinished,
                    finishedSession(2, 1, listOf(set(1, 5, 100.0, true), set(2, 5, 110.0, true), set(3, 5, 120.0, false)))
                )
            )
        )

        val all = GetWorkoutHistoryTool(sessions).execute(emptyMap())
        assertEquals(listOf(2L, 1L), all.list("sessions").map { it["session_id"] })

        val limited = GetWorkoutHistoryTool(sessions).execute(mapOf("limit" to 1))
        val newest = limited.list("sessions").single()
        assertEquals(60L, newest["duration_minutes"])
        @Suppress("UNCHECKED_CAST")
        val squat = (newest["exercises"] as List<Map<String, Any?>>).single()
        assertEquals(2, squat["completed_sets"])      // the unchecked 120 kg set is not counted
        assertEquals(110.0, squat["best_weight_kg"])
        assertEquals(10, squat["total_reps"])
    }

    @Test
    fun historyToolRejectsAnAbsurdLimit() {
        assertThrows(ToolArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { GetWorkoutHistoryTool(sessions).describe(mapOf("limit" to 500)) }
        }
    }

    // get_progress_statistics

    @Test
    fun statisticsToolReusesTheAppsStatisticsCalculation() = runTest {
        whenever(sessions.observeAllSessionDetails()).thenReturn(
            flowOf(
                listOf(
                    finishedSession(1, 1, listOf(set(1, 10, 50.0, true))),    // 500 kg volume, yesterday
                    finishedSession(2, 20, listOf(set(1, 10, 60.0, true)))    // 20 days ago
                )
            )
        )
        val tool = GetProgressStatisticsTool(sessions) { now }

        val week = tool.execute(mapOf("range" to "7_days"))
        val month = tool.execute(mapOf("range" to "30_days"))

        assertEquals(1, week.payload["sessions"])
        assertEquals(500.0, week.payload["total_volume_kg"])
        assertEquals(2, month.payload["sessions"])
        assertEquals(1_100.0, month.payload["total_volume_kg"])
        assertEquals(60.0, month.payload["best_lift_kg"])
    }

    @Test
    fun statisticsToolRejectsAnUnknownRange() {
        val tool = GetProgressStatisticsTool(sessions) { now }
        val error = assertThrows(ToolArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { tool.describe(mapOf("range" to "forever")) }
        }
        assertTrue(error.message!!.contains("7_days"))
    }

    //  open_active_workout

    @Test
    fun openWorkoutAsksTheNavigatorAndChangesNoData() = runTest {
        stubDay()

        val result = OpenActiveWorkoutTool(workouts, navigator).execute(mapOf("day_id" to 7))

        assertTrue(result.success)
        assertEquals(listOf(7L), openedDays)
    }

    @Test
    fun openWorkoutDoesNothingForAnUnknownDay() = runTest {
        stubDay(details = null, id = 8)

        val result = OpenActiveWorkoutTool(workouts, navigator).execute(mapOf("day_id" to 8))

        assertFalse(result.success)
        assertTrue(openedDays.isEmpty())
    }

    //  add_exercise_to_day

    private val addArgs = mapOf("day_id" to 7, "name" to " Bench Press ", "sets" to 4, "reps" to 8, "weight_kg" to 60.0)

    @Test
    fun addExerciseDescribesTheChangeWithNamesNotIds() = runTest {
        stubDay()

        val text = AddExerciseToDayTool(workouts, exercises).describe(addArgs)

        assertTrue(text, text.contains("Bench Press 4x8 @ 60 kg"))
        assertTrue(text, text.contains("Push Day"))
    }

    @Test
    fun addExerciseWritesThroughTheExistingRepository() = runTest {
        stubDay()
        whenever(exercises.getExercises(7L)).thenReturn(listOf(exercise(1, "Squat")))
        whenever(exercises.addExercise(any(), any(), any(), any(), anyOrNull(), anyOrNull())).thenReturn(55L)

        val result = AddExerciseToDayTool(workouts, exercises).execute(addArgs)

        assertTrue(result.success)
        assertEquals(55L, result.payload["exercise_id"])
        verify(exercises).addExercise(7L, "Bench Press", 4, 8, 60.0, null)
    }

    @Test
    fun addExerciseRefusesADuplicateNameOnTheSameDay() = runTest {
        stubDay()
        whenever(exercises.getExercises(7L)).thenReturn(listOf(exercise(1, "bench press")))

        val result = AddExerciseToDayTool(workouts, exercises).execute(addArgs)

        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("already"))
        verify(exercises, never()).addExercise(any(), any(), any(), any(), anyOrNull(), anyOrNull())
    }

    @Test
    fun addExerciseValidatesEveryArgumentBeforeAskingTheUser() = runTest {
        stubDay()
        val tool = AddExerciseToDayTool(workouts, exercises)
        val bad = listOf(
            addArgs + ("sets" to 0),
            addArgs + ("sets" to 11),
            addArgs + ("reps" to 1_000),
            addArgs + ("weight_kg" to -5.0),
            addArgs + ("name" to "x".repeat(41)),
            addArgs + ("name" to "  "),
            addArgs - "reps"
        )
        bad.forEach { args ->
            assertThrows(args.toString(), ToolArgumentException::class.java) {
                kotlinx.coroutines.runBlocking { tool.describe(args) }
            }
        }
    }

    @Test
    fun addExerciseToAMissingDayFailsBeforeConfirmation() = runTest {
        stubDay(details = null, id = 7)

        val error = assertThrows(ToolArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { AddExerciseToDayTool(workouts, exercises).describe(addArgs) }
        }

        assertTrue(error.message!!.contains("No training day"))
    }

    // delete_exercise

    @Test
    fun deleteExerciseNamesTheExerciseInTheConfirmationAndDeletesIt() = runTest {
        whenever(exercises.getExercise(11L)).thenReturn(exercise(11, "Squat", 5, 5))
        val tool = DeleteExerciseTool(exercises)

        assertTrue(tool.describe(mapOf("exercise_id" to 11)).contains("Squat"))
        val result = tool.execute(mapOf("exercise_id" to 11))

        assertTrue(result.success)
        verify(exercises).deleteExercise(11L)
    }

    @Test
    fun deleteExerciseNeverDeletesAnUnknownId() = runTest {
        whenever(exercises.getExercise(404L)).thenReturn(null)

        val result = DeleteExerciseTool(exercises).execute(mapOf("exercise_id" to 404))

        assertFalse(result.success)
        verify(exercises, never()).deleteExercise(any())
    }

    //  create_workout_plan

    private val planArgs: Map<String, Any?> = mapOf(
        "name" to "PPL",
        "days" to listOf(
            mapOf(
                "name" to "Push", "weekday" to "monday",
                "exercises" to listOf(mapOf("name" to "Bench Press", "sets" to 4, "reps" to 8, "weight_kg" to 60.0))
            ),
            mapOf("name" to "Pull", "weekday" to "WEDNESDAY")
        )
    )

    private fun stubCreatedPlan() = runTest {
        whenever(workouts.createPlan(any(), any())).thenReturn(9L)
        whenever(workouts.getPlan(9L)).thenReturn(
            WorkoutPlan(
                9, "PPL", 0,
                listOf(
                    WorkoutDay(21, 9, "Push", Weekday.MONDAY, 0),
                    WorkoutDay(22, 9, "Pull", Weekday.WEDNESDAY, 1)
                )
            )
        )
    }

    @Test
    fun createPlanDescribesThePlanForConfirmation() = runTest {
        val text = CreateWorkoutPlanTool(workouts, exercises).describe(planArgs)

        assertTrue(text, text.contains("PPL"))
        assertTrue(text, text.contains("Monday: Push"))
        assertTrue(text, text.contains("Bench Press 4x8 @ 60 kg"))
        assertTrue(text, text.contains("Wednesday: Pull"))
    }

    @Test
    fun createPlanSavesThePlanAndItsExercisesThroughTheRepositories() = runTest {
        stubCreatedPlan()
        whenever(exercises.addExercise(any(), any(), any(), any(), anyOrNull(), anyOrNull())).thenReturn(1L)

        val result = CreateWorkoutPlanTool(workouts, exercises).execute(planArgs)

        assertTrue(result.success)
        assertEquals(9L, result.payload["plan_id"])
        verify(workouts).createPlan(
            "PPL",
            listOf(WorkoutDayInput(name = "Push", weekday = Weekday.MONDAY), WorkoutDayInput(name = "Pull", weekday = Weekday.WEDNESDAY))
        )
        // The exercise goes to the NEW day id (21), not to a guessed one.
        verify(exercises).addExercise(21L, "Bench Press", 4, 8, 60.0, null)
        verify(exercises, never()).addExercise(eq(22L), any(), any(), any(), anyOrNull(), anyOrNull())
        @Suppress("UNCHECKED_CAST")
        val days = result.payload["days"] as List<Map<String, Any?>>
        assertEquals(listOf(21L, 22L), days.map { it["day_id"] })
    }

    @Test
    fun createPlanReportsPartialFailureWithThePlanId() = runTest {
        stubCreatedPlan()
        whenever(exercises.addExercise(any(), any(), any(), any(), anyOrNull(), anyOrNull()))
            .thenThrow(IllegalStateException("disk full"))

        val result = CreateWorkoutPlanTool(workouts, exercises).execute(planArgs)

        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("plan_id 9"))
        assertTrue(result.errorMessage!!.contains("disk full"))
    }

    @Test
    fun createPlanUsesTheAppsOwnValidationRules() {
        val tool = CreateWorkoutPlanTool(workouts, exercises)
        fun day(name: String, weekday: String) = mapOf("name" to name, "weekday" to weekday)
        val invalid = listOf(
            // duplicate weekday
            mapOf("name" to "P", "days" to listOf(day("A", "MONDAY"), day("B", "monday"))),
            // unknown weekday
            mapOf("name" to "P", "days" to listOf(day("A", "FUNDAY"))),
            // blank plan name
            mapOf("name" to " ", "days" to listOf(day("A", "MONDAY"))),
            // plan name longer than 40
            mapOf("name" to "x".repeat(41), "days" to listOf(day("A", "MONDAY"))),
            // no days / more than 7 days
            mapOf("name" to "P", "days" to emptyList<Any>()),
            mapOf("name" to "P", "days" to Weekday.entries.map { day("D", it.name) } + day("extra", "MONDAY")),
            // too many exercises in a day
            mapOf(
                "name" to "P",
                "days" to listOf(
                    mapOf("name" to "A", "weekday" to "MONDAY",
                        "exercises" to List(11) { mapOf("name" to "E$it", "sets" to 3, "reps" to 10) })
                )
            ),
            // bad exercise inside a day
            mapOf(
                "name" to "P",
                "days" to listOf(mapOf("name" to "A", "weekday" to "MONDAY", "exercises" to listOf(mapOf("name" to "E", "sets" to 99, "reps" to 1))))
            )
        )
        invalid.forEach { args ->
            assertThrows(args.toString(), ToolArgumentException::class.java) {
                kotlinx.coroutines.runBlocking { tool.describe(args) }
            }
        }
    }
}
