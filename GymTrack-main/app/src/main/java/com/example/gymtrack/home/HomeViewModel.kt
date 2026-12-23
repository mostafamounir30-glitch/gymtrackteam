package com.example.gymtrack.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gymtrack.data.entity.UserProfileEntity
import com.example.gymtrack.data.entity.WorkoutSessionEntity
import com.example.gymtrack.data.repository.UserProfileRepository
import com.example.gymtrack.data.repository.WorkoutSessionRepository
import com.example.gymtrack.workout.WorkoutRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * State of the Home screen, all of it from Room: profile, sessions and (when [workouts] is given)
 * the training days of the user's plans. [workouts] is optional so ProfileScreen can keep using
 * this ViewModel without it.
 */
class HomeViewModel(
    profiles: UserProfileRepository,
    sessions: WorkoutSessionRepository,
    workouts: WorkoutRepository? = null,
    clock: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val now = clock()

    val profile: StateFlow<UserProfileEntity?> = profiles.observeProfile()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val completedSessions: StateFlow<Int> = sessions.observeFinishedSessionCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val lastWorkout: StateFlow<WorkoutSessionEntity?> = sessions.observeLastFinishedSession()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Finished workouts in the current week (Saturday 00:00 to next Saturday). */
    private val weekStart = HomeStats.startOfWeekMillis(now)
    val weeklySessions: StateFlow<Int> = sessions
        .observeFinishedSessionsBetween(weekStart, HomeStats.endOfWeekMillis(weekStart))
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Every planned day, the next one to train first. */
    val upcomingDays: StateFlow<List<HomeDay>> = (workouts?.observePlans() ?: flowOf(emptyList()))
        .map { plans -> HomeStats.upcomingDays(plans, HomeStats.todayOf(now)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}
