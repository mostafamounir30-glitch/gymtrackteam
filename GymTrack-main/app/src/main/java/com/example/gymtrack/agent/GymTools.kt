package com.example.gymtrack.agent

import com.example.gymtrack.activeworkout.presentation.MAX_EXERCISE_NAME_LENGTH
import com.example.gymtrack.activeworkout.presentation.MAX_SETS_PER_EXERCISE
import com.example.gymtrack.data.repository.ExerciseRepository
import com.example.gymtrack.data.repository.UserProfileRepository
import com.example.gymtrack.data.repository.WorkoutSessionRepository
import com.example.gymtrack.statistics.StatisticsRange
import com.example.gymtrack.statistics.calculateWorkoutStatistics
import com.example.gymtrack.workout.DayFormInput
import com.example.gymtrack.workout.Weekday
import com.example.gymtrack.workout.WorkoutDayInput
import com.example.gymtrack.workout.WorkoutPlanValidator
import com.example.gymtrack.workout.WorkoutRepository
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


fun interface AgentNavigator {
    fun openActiveWorkout(dayId: Long)
}

fun gymToolRegistry(
    profiles: UserProfileRepository,
    workouts: WorkoutRepository,
    exercises: ExerciseRepository,
    sessions: WorkoutSessionRepository,
    navigator: AgentNavigator,
    clock: () -> Long = { System.currentTimeMillis() }
): ToolRegistry = ToolRegistry(
    listOf(
        GetUserProfileTool(profiles),
        ListWorkoutPlansTool(workouts),
        GetDayExercisesTool(workouts, exercises),
        GetWorkoutHistoryTool(sessions),
        GetProgressStatisticsTool(sessions, clock),
        CreateWorkoutPlanTool(workouts, exercises),
        AddExerciseToDayTool(workouts, exercises),
        DeleteExerciseTool(exercises),
        OpenActiveWorkoutTool(workouts, navigator)
    )
)

private const val MAX_NOTES_LENGTH = 200
private const val MAX_REPS = 999
private const val MAX_WEIGHT_KG = 9_999.99
private const val MAX_EXERCISES_PER_DAY = 10

private fun formatDate(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(millis))

private fun parseWeekday(raw: String?): Weekday? =
    raw?.trim()?.uppercase(Locale.US)?.let { Weekday.fromName(it) }

private fun weekdayList() = Weekday.entries.joinToString { it.name }

// READ-ONLY TOOLS

class GetUserProfileTool(private val profiles: UserProfileRepository) : AgentTool {
    override val risk = ToolRisk.READ_ONLY
    override val spec = ToolSpec(
        name = "get_user_profile",
        description = "Returns the user's profile: name, age, height, weight and planned training days per week.",
        parameters = Schema.obj()
    )

    override suspend fun execute(args: JsonMap): ToolResult {
        val p = profiles.getProfile() ?: return ToolResult.error("The user has not created a profile yet.")
        return ToolResult.ok(
            mapOf(
                "name" to p.name.clip(60),
                "age" to p.age,
                "height_cm" to p.heightCm,
                "weight_kg" to p.weightKg,
                "training_days_per_week" to p.trainingDaysPerWeek
            )
        )
    }
}

class ListWorkoutPlansTool(private val workouts: WorkoutRepository) : AgentTool {
    override val risk = ToolRisk.READ_ONLY
    override val spec = ToolSpec(
        name = "list_workout_plans",
        description = "Lists all workout plans with their training days (day_id, name, weekday, number of planned exercises). " +
            "Use it to find plan_id and day_id values.",
        parameters = Schema.obj()
    )

    override suspend fun execute(args: JsonMap): ToolResult {
        val plans = workouts.observePlans().first()
        return ToolResult.ok(
            mapOf(
                "plan_count" to plans.size,
                "plans" to plans.map { plan ->
                    mapOf(
                        "plan_id" to plan.id,
                        "name" to plan.name.clip(60),
                        "days" to plan.days.map { d ->
                            mapOf(
                                "day_id" to d.id,
                                "name" to d.name.clip(60),
                                "weekday" to d.weekday.name,
                                "exercise_count" to d.exerciseCount
                            )
                        }
                    )
                }
            )
        )
    }
}

class GetDayExercisesTool(
    private val workouts: WorkoutRepository,
    private val exercises: ExerciseRepository
) : AgentTool {
    override val risk = ToolRisk.READ_ONLY
    override val spec = ToolSpec(
        name = "get_day_exercises",
        description = "Returns the planned exercises (exercise_id, name, sets, reps, weight_kg, notes) of one training day.",
        parameters = Schema.obj(
            mapOf("day_id" to Schema.integer("Id of the training day, from list_workout_plans.")),
            required = listOf("day_id")
        )
    )

    override suspend fun describe(args: JsonMap) = "Read exercises of day ${args.requireLong("day_id")}"

    override suspend fun execute(args: JsonMap): ToolResult {
        val dayId = args.requireLong("day_id")
        val day = workouts.observeDay(dayId).first()
            ?: return ToolResult.error("No training day with day_id $dayId exists.")
        val list = exercises.getExercises(dayId)
        return ToolResult.ok(
            mapOf(
                "day_id" to dayId,
                "day_name" to day.day.name.clip(60),
                "plan_name" to day.planName.clip(60),
                "weekday" to day.day.weekday.name,
                "exercises" to list.map {
                    mapOf(
                        "exercise_id" to it.id,
                        "name" to it.name.clip(60),
                        "sets" to it.sets,
                        "reps" to it.reps,
                        "weight_kg" to it.weightKg,
                        "notes" to it.notes?.clip(MAX_NOTES_LENGTH)
                    )
                }
            )
        )
    }
}

class GetWorkoutHistoryTool(private val sessions: WorkoutSessionRepository) : AgentTool {
    override val risk = ToolRisk.READ_ONLY
    override val spec = ToolSpec(
        name = "get_workout_history",
        description = "Returns the most recent FINISHED workout sessions (newest first) with exercises and completed sets.",
        parameters = Schema.obj(
            mapOf("limit" to Schema.integer("How many sessions to return, 1-10. Default 5."))
        )
    )

    override suspend fun describe(args: JsonMap) = "Read last ${args.optionalInt("limit", 1..10, 5)} workouts"

    override suspend fun execute(args: JsonMap): ToolResult {
        val limit = args.optionalInt("limit", 1..10, 5)
        val finished = sessions.observeAllSessionDetails().first()
            .filter { it.session.endTime != null }
            .sortedByDescending { it.session.startTime }
            .take(limit)
        return ToolResult.ok(
            mapOf(
                "sessions" to finished.map { s ->
                    mapOf(
                        "session_id" to s.session.id,
                        "day_name" to s.session.dayName.clip(60),
                        "plan_name" to s.session.planName.clip(60),
                        "started_at" to formatDate(s.session.startTime),
                        "duration_minutes" to s.session.durationSeconds / 60,
                        "exercises" to s.exercises.map { e ->
                            val done = e.sets.filter { it.isCompleted }
                            mapOf(
                                "name" to e.exercise.exerciseName.clip(60),
                                "completed_sets" to done.size,
                                "best_weight_kg" to done.mapNotNull { it.weightKg }.maxOrNull(),
                                "total_reps" to done.sumOf { it.reps }
                            )
                        }
                    )
                }
            )
        )
    }
}

class GetProgressStatisticsTool(
    private val sessions: WorkoutSessionRepository,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : AgentTool {
    override val risk = ToolRisk.READ_ONLY
    override val spec = ToolSpec(
        name = "get_progress_statistics",
        description = "Returns training statistics (sessions, sets, reps, volume, duration, top exercises, best lift) for a time range.",
        parameters = Schema.obj(
            mapOf("range" to Schema.string("Time range.", enum = RANGES.keys.toList())),
            required = listOf("range")
        )
    )

    override suspend fun describe(args: JsonMap): String {
        range(args)
        return "Read progress statistics"
    }

    private fun range(args: JsonMap): StatisticsRange {
        val raw = args.requireString("range", 20)
        return RANGES[raw] ?: throw ToolArgumentException("'range' must be one of ${RANGES.keys.joinToString()}.")
    }

    override suspend fun execute(args: JsonMap): ToolResult {
        val range = range(args)
        val stats = calculateWorkoutStatistics(sessions.observeAllSessionDetails().first(), range, clock())
        return ToolResult.ok(
            mapOf(
                "range" to args["range"],
                "sessions" to stats.sessions,
                "total_exercises" to stats.totalExercises,
                "total_sets" to stats.totalSets,
                "total_reps" to stats.totalReps,
                "total_volume_kg" to stats.totalVolumeKg,
                "total_duration_minutes" to stats.totalDurationMinutes,
                "average_duration_minutes" to stats.averageDurationMinutes,
                "best_lift_kg" to stats.bestLiftKg,
                "top_exercises" to stats.topExercises.map { mapOf("name" to it.first.clip(60), "times" to it.second) },
                "last_session" to stats.lastSessionAt?.let { formatDate(it) }
            )
        )
    }

    companion object {
        val RANGES = linkedMapOf(
            "7_days" to StatisticsRange.DAYS_7,
            "30_days" to StatisticsRange.DAYS_30,
            "3_months" to StatisticsRange.MONTHS_3,
            "all_time" to StatisticsRange.ALL
        )
    }
}

class OpenActiveWorkoutTool(
    private val workouts: WorkoutRepository,
    private val navigator: AgentNavigator
) : AgentTool {
    override val risk = ToolRisk.READ_ONLY
    override val spec = ToolSpec(
        name = "open_active_workout",
        description = "Opens the Active Workout screen of a training day so the user can start it. It does not start the timer.",
        parameters = Schema.obj(
            mapOf("day_id" to Schema.integer("Id of the training day, from list_workout_plans.")),
            required = listOf("day_id")
        )
    )

    override suspend fun describe(args: JsonMap) = "Open workout screen for day ${args.requireLong("day_id")}"

    override suspend fun execute(args: JsonMap): ToolResult {
        val dayId = args.requireLong("day_id")
        val day = workouts.observeDay(dayId).first()
            ?: return ToolResult.error("No training day with day_id $dayId exists.")
        navigator.openActiveWorkout(dayId)
        return ToolResult.ok(
            mapOf("opened_day" to day.day.name.clip(60), "note" to "Screen opened. The user must press Start there.")
        )
    }
}

//  WRITE tools need confirmation

private data class ExerciseInput(
    val name: String,
    val sets: Int,
    val reps: Int,
    val weightKg: Double?,
    val notes: String?
)

private fun parseExercise(args: JsonMap): ExerciseInput = ExerciseInput(
    name = args.requireString("name", MAX_EXERCISE_NAME_LENGTH),
    sets = args.requireInt("sets", 1..MAX_SETS_PER_EXERCISE),
    reps = args.requireInt("reps", 1..MAX_REPS),
    weightKg = args.optionalDouble("weight_kg", 0.0, MAX_WEIGHT_KG),
    notes = args.optionalString("notes", MAX_NOTES_LENGTH)
)

private fun ExerciseInput.summary() =
    "$name ${sets}x$reps" + (weightKg?.let { " @ ${if (it % 1.0 == 0.0) it.toLong() else it} kg" } ?: "")

private val exerciseProperties = mapOf(
    "name" to Schema.string("Exercise name, e.g. Bench Press (max $MAX_EXERCISE_NAME_LENGTH characters)."),
    "sets" to Schema.integer("Number of sets, 1-$MAX_SETS_PER_EXERCISE."),
    "reps" to Schema.integer("Target repetitions per set, 1-$MAX_REPS."),
    "weight_kg" to Schema.number("Optional target weight in kilograms."),
    "notes" to Schema.string("Optional note.")
)

class CreateWorkoutPlanTool(
    private val workouts: WorkoutRepository,
    private val exercises: ExerciseRepository
) : AgentTool {
    override val risk = ToolRisk.WRITE
    override val spec = ToolSpec(
        name = "create_workout_plan",
        description = "Creates a new workout plan with 1-7 training days (unique weekdays) and, optionally, planned exercises for each day. " +
            "Returns the new plan_id and day_ids.",
        parameters = Schema.obj(
            mapOf(
                "name" to Schema.string("Plan name, max ${WorkoutPlanValidator.MAX_PLAN_NAME_LENGTH} characters."),
                "days" to Schema.array(
                    Schema.obj(
                        mapOf(
                            "name" to Schema.string("Day name, e.g. Push Day (max ${WorkoutPlanValidator.MAX_DAY_NAME_LENGTH} characters)."),
                            "weekday" to Schema.string("Weekday of this day. Must be unique within the plan.", Weekday.entries.map { it.name }),
                            "exercises" to Schema.array(
                                Schema.obj(exerciseProperties, required = listOf("name", "sets", "reps")),
                                "Optional planned exercises for this day (max $MAX_EXERCISES_PER_DAY)."
                            )
                        ),
                        required = listOf("name", "weekday")
                    ),
                    "Training days of the plan."
                )
            ),
            required = listOf("name", "days")
        )
    )

    private class DayDraft(val name: String, val weekday: Weekday, val exercises: List<ExerciseInput>)
    private class PlanDraft(val name: String, val days: List<DayDraft>)

    private fun parse(args: JsonMap): PlanDraft {
        val name = args.requireString("name", 200)
        val days = args.requireObjectList("days", WorkoutPlanValidator.MAX_DAYS).map { d ->
            val weekday = parseWeekday(d.requireString("weekday", 20))
                ?: throw ToolArgumentException("'weekday' must be one of ${weekdayList()}.")
            DayDraft(
                name = d.requireString("name", 200),
                weekday = weekday,
                exercises = d.optionalObjectList("exercises", MAX_EXERCISES_PER_DAY).map(::parseExercise)
            )
        }
        // Reuse the app's own validation rules (same rules as the "create plan" screen).
        val validation = WorkoutPlanValidator.validate(name, days.map { DayFormInput(it.name, it.weekday) })
        val errors = listOfNotNull(validation.planNameError, validation.daysError) +
            validation.dayErrors.flatMap { listOfNotNull(it.nameError, it.weekdayError) }
        if (errors.isNotEmpty()) throw ToolArgumentException(errors.joinToString(" "))
        return PlanDraft(name, days)
    }

    override suspend fun describe(args: JsonMap): String {
        val plan = parse(args)
        val days = plan.days.joinToString("\n") { d ->
            "• ${d.weekday.displayName}: ${d.name}" +
                if (d.exercises.isEmpty()) "" else " (" + d.exercises.joinToString { it.summary() } + ")"
        }
        return "Create workout plan \"${plan.name}\":\n$days"
    }

    override suspend fun execute(args: JsonMap): ToolResult {
        val plan = parse(args)
        val planId = workouts.createPlan(plan.name, plan.days.map { WorkoutDayInput(name = it.name, weekday = it.weekday) })
        val created = workouts.getPlan(planId)
            ?: return ToolResult.error("The plan was saved (plan_id $planId) but could not be read back.")

        // createPlan stores the days in the order they were given.
        val createdDays = created.days.sortedBy { it.orderIndex }
        try {
            plan.days.forEachIndexed { index, draft ->
                val dayId = createdDays[index].id
                draft.exercises.forEach {
                    exercises.addExercise(dayId, it.name, it.sets, it.reps, it.weightKg, it.notes)
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return ToolResult.error(
                "The plan was created (plan_id $planId) but adding its exercises failed: ${e.message ?: "unknown error"}"
            )
        }
        return ToolResult.ok(
            mapOf(
                "plan_id" to planId,
                "name" to created.name.clip(60),
                "days" to createdDays.mapIndexed { i, d ->
                    mapOf("day_id" to d.id, "name" to d.name.clip(60), "weekday" to d.weekday.name,
                        "exercises_added" to plan.days[i].exercises.size)
                }
            )
        )
    }
}

class AddExerciseToDayTool(
    private val workouts: WorkoutRepository,
    private val exercises: ExerciseRepository
) : AgentTool {
    override val risk = ToolRisk.WRITE
    override val spec = ToolSpec(
        name = "add_exercise_to_day",
        description = "Adds one planned exercise to an existing training day. Returns the new exercise_id.",
        parameters = Schema.obj(
            mapOf("day_id" to Schema.integer("Id of the training day, from list_workout_plans.")) + exerciseProperties,
            required = listOf("day_id", "name", "sets", "reps")
        )
    )

    override suspend fun describe(args: JsonMap): String {
        val dayId = args.requireLong("day_id")
        val input = parseExercise(args)
        val day = workouts.observeDay(dayId).first()
            ?: throw ToolArgumentException("No training day with day_id $dayId exists.")
        return "Add ${input.summary()} to \"${day.day.name}\" (${day.day.weekday.displayName}, plan \"${day.planName}\")"
    }

    override suspend fun execute(args: JsonMap): ToolResult {
        val dayId = args.requireLong("day_id")
        val input = parseExercise(args)
        workouts.observeDay(dayId).first() ?: return ToolResult.error("No training day with day_id $dayId exists.")
        if (exercises.getExercises(dayId).any { it.name.equals(input.name, ignoreCase = true) }) {
            return ToolResult.error("\"${input.name}\" is already planned on this day.")
        }
        val id = exercises.addExercise(dayId, input.name, input.sets, input.reps, input.weightKg, input.notes)
        return ToolResult.ok(mapOf("exercise_id" to id, "added" to input.summary()))
    }
}

class DeleteExerciseTool(private val exercises: ExerciseRepository) : AgentTool {
    override val risk = ToolRisk.DESTRUCTIVE
    override val spec = ToolSpec(
        name = "delete_exercise",
        description = "Permanently deletes one planned exercise from a training day (past workout history is kept).",
        parameters = Schema.obj(
            mapOf("exercise_id" to Schema.integer("Id of the exercise, from get_day_exercises.")),
            required = listOf("exercise_id")
        )
    )

    override suspend fun describe(args: JsonMap): String {
        val id = args.requireLong("exercise_id")
        val exercise = exercises.getExercise(id) ?: throw ToolArgumentException("No exercise with exercise_id $id exists.")
        return "Delete planned exercise \"${exercise.name}\" (${exercise.sets}x${exercise.reps})"
    }

    override suspend fun execute(args: JsonMap): ToolResult {
        val id = args.requireLong("exercise_id")
        val exercise = exercises.getExercise(id) ?: return ToolResult.error("No exercise with exercise_id $id exists.")
        exercises.deleteExercise(id)
        return ToolResult.ok(mapOf("deleted" to exercise.name.clip(60)))
    }
}
