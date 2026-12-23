package com.example.gymtrack.home

import com.example.gymtrack.workout.Weekday
import com.example.gymtrack.workout.WorkoutPlan
import java.util.Calendar
import java.util.TimeZone

/** A training day as shown on Home: "Push · Today · PPL · 5 Exercises". */
data class HomeDay(
    val dayId: Long,
    val name: String,
    val planName: String,
    val weekday: Weekday,
    val exerciseCount: Int,
    /** 0 = today, 1 = tomorrow, … */
    val daysUntil: Int
)

/**
 * Pure calculations behind the Home screen (no Android, no Room), so they can be unit-tested with
 * plain JUnit. The app's week starts on Saturday, the same order as [Weekday].
 */
object HomeStats {

    fun weekdayOf(calendarDayOfWeek: Int): Weekday = when (calendarDayOfWeek) {
        Calendar.SATURDAY -> Weekday.SATURDAY
        Calendar.SUNDAY -> Weekday.SUNDAY
        Calendar.MONDAY -> Weekday.MONDAY
        Calendar.TUESDAY -> Weekday.TUESDAY
        Calendar.WEDNESDAY -> Weekday.WEDNESDAY
        Calendar.THURSDAY -> Weekday.THURSDAY
        Calendar.FRIDAY -> Weekday.FRIDAY
        else -> throw IllegalArgumentException("Not a Calendar day: $calendarDayOfWeek")
    }

    fun todayOf(nowMillis: Long, zone: TimeZone = TimeZone.getDefault()): Weekday =
        weekdayOf(Calendar.getInstance(zone).apply { timeInMillis = nowMillis }.get(Calendar.DAY_OF_WEEK))

    /** Midnight of the Saturday that starts the week containing [nowMillis]. */
    fun startOfWeekMillis(nowMillis: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val calendar = Calendar.getInstance(zone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        calendar.add(Calendar.DAY_OF_MONTH, -weekdayOf(calendar.get(Calendar.DAY_OF_WEEK)).ordinal)
        return calendar.timeInMillis
    }

    fun endOfWeekMillis(startOfWeek: Long, zone: TimeZone = TimeZone.getDefault()): Long =
        Calendar.getInstance(zone).apply {
            timeInMillis = startOfWeek
            add(Calendar.DAY_OF_MONTH, 7)
        }.timeInMillis

    /** All days of all plans, the next one to train first (today, then tomorrow, …). */
    fun upcomingDays(plans: List<WorkoutPlan>, today: Weekday): List<HomeDay> =
        plans.flatMap { plan ->
            plan.days.map { day ->
                HomeDay(
                    dayId = day.id,
                    name = day.name,
                    planName = plan.name,
                    weekday = day.weekday,
                    exerciseCount = day.exerciseCount,
                    daysUntil = (day.weekday.ordinal - today.ordinal + 7) % 7
                )
            }
        }.sortedWith(compareBy({ it.daysUntil }, { it.planName }, { it.name }))

    /** "2/3" on the Weekly Workouts card, or just "2" when there is no target. */
    fun weeklyLabel(doneThisWeek: Int, targetPerWeek: Int?): String {
        val target = targetPerWeek?.takeIf { it > 0 } ?: return doneThisWeek.toString()
        return "$doneThisWeek/$target"
    }

    fun dayLabel(daysUntil: Int, weekday: Weekday): String = when (daysUntil) {
        0 -> "Today"
        1 -> "Tomorrow"
        else -> weekday.displayName
    }

    fun exercisesLabel(count: Int): String = if (count == 1) "1 Exercise" else "$count Exercises"
}
