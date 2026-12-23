package com.example.gymtrack.flutterbridge

import android.util.Log
import androidx.lifecycle.lifecycleScope
import androidx.room.withTransaction
import com.example.gymtrack.data.GymTrackData
import com.example.gymtrack.home.HomeStats
import com.example.gymtrack.workout.DayFormInput
import com.example.gymtrack.workout.Weekday
import com.example.gymtrack.workout.WorkoutDayInput
import com.example.gymtrack.workout.WorkoutPlanValidator
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Hosts the Flutter screens. They read and write the same Room database as the Kotlin app. */
class GymFlutterActivity : FlutterActivity() {

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "gymtrack/db")
            .setMethodCallHandler { call, result ->
                lifecycleScope.launch {
                    try {
                        when (call.method) {
                            "load" -> result.success(load())
                            "savePlan" -> { savePlan(call); result.success(null) }
                            "saveProfile" -> { saveProfile(call); result.success(null) }
                            else -> result.notImplemented()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("GymFlutter", "${call.method} failed", e)
                        result.error("db_error", e.message, null)
                    }
                }
            }
    }

    private suspend fun load(): Map<String, Any?> {
        val profile = GymTrackData.profiles(this).getProfile()
        val sessions = GymTrackData.sessions(this)
        val exercises = GymTrackData.exercises(this)
        val weekStart = HomeStats.startOfWeekMillis(System.currentTimeMillis())
        val last = sessions.observeLastFinishedSession().first()

        val plans = GymTrackData.workouts(this).observePlans().first().map { plan ->
            mapOf(
                "name" to plan.name,
                "days" to plan.days.map { day ->
                    mapOf(
                        "name" to day.name,
                        "weekday" to day.weekday.shortName,
                        "exercises" to exercises.getExercises(day.id).map {
                            mapOf("name" to it.name, "sets" to it.sets, "reps" to it.reps)
                        }
                    )
                }
            )
        }

        return mapOf(
            "profile" to profile?.let {
                mapOf(
                    "name" to it.name,
                    "age" to it.age,
                    "weightKg" to it.weightKg,
                    "heightCm" to it.heightCm
                )
            },
            "weekly" to sessions.observeFinishedSessionsBetween(
                weekStart, HomeStats.endOfWeekMillis(weekStart)
            ).first().size,
            "total" to sessions.observeFinishedSessionCount().first(),
            "last" to last?.let { "${it.dayName} · ${it.durationSeconds / 60} min" },
            "plans" to plans
        )
    }

    private suspend fun savePlan(call: MethodCall) {
        val name = call.argument<String>("name").orEmpty()
        val days = call.argument<List<Map<String, Any?>>>("days").orEmpty()
        val inputs = days.map { day ->
            DayFormInput(
                day["name"] as String,
                Weekday.entries.firstOrNull { it.shortName == day["weekday"] }
            )
        }
        val check = WorkoutPlanValidator.validate(name, inputs)
        require(check.isValid) {
            check.planNameError
                ?: check.daysError
                ?: check.dayErrors.firstNotNullOfOrNull { it.nameError ?: it.weekdayError }
                ?: "Invalid plan"
        }

        val repository = GymTrackData.workouts(this)
        val exercises = GymTrackData.exercises(this)
        GymTrackData.database(this).withTransaction {
            val planId = repository.createPlan(
                name, inputs.map { WorkoutDayInput(name = it.name, weekday = it.weekday!!) }
            )
            val saved = requireNotNull(repository.getPlan(planId))
            saved.days.sortedBy { it.orderIndex }.zip(days).forEach { (day, source) ->
                @Suppress("UNCHECKED_CAST")
                (source["exercises"] as List<Map<String, Any?>>).forEach {
                    exercises.addExercise(
                        dayId = day.id,
                        name = it["name"] as String,
                        sets = (it["sets"] as Number).toInt().coerceIn(1, 100),
                        reps = (it["reps"] as Number).toInt().coerceIn(1, 1000)
                    )
                }
            }
        }
    }

    private suspend fun saveProfile(call: MethodCall) {
        val repository = GymTrackData.profiles(this)
        repository.saveProfile(
            name = call.argument<String>("name").orEmpty(),
            heightCm = call.argument<Number>("heightCm")?.toDouble(),
            weightKg = call.argument<Number>("weightKg")?.toDouble(),
            trainingDaysPerWeek = repository.getProfile()?.trainingDaysPerWeek ?: 3,
            age = call.argument<Number>("age")?.toInt()
        )
    }
}
