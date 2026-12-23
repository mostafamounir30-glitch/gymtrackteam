
package com.example.gymtrack.navigation

import android.content.Intent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.gymtrack.GymSetupApp
import com.example.gymtrack.agent.ui.AgentRoute
import com.example.gymtrack.activeworkout.ActiveWorkoutRoutes
import com.example.gymtrack.activeworkout.activeWorkoutNavGraph
import com.example.gymtrack.flutterbridge.GymFlutterActivity
import com.example.gymtrack.home.BottomNavigationBar
import com.example.gymtrack.home.HomeScreen
import com.example.gymtrack.statistics.WorkoutStatisticsRoute
import com.example.gymtrack.workout.DayExercisesSection
import com.example.gymtrack.workout.WorkoutRoutes
import com.example.gymtrack.workout.workoutNavGraph

object AppRoutes {
    const val SETUP = "setup"
    const val HOME = "home"
    const val STATISTICS = "statistics"
    const val PROFILE = "profile"
    const val COACH = "coach"
}

@Composable
fun AppNavHost() {

    val navController = rememberNavController()

    // الحصول على Context لفتح Flutter Activity
    val context = LocalContext.current

    val backStackEntry = navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry.value?.destination?.route

    // إخفاء Bottom Bar أثناء الإعداد والتمرين
    val showBottomBar = currentRoute != null && currentRoute !in setOf(
        AppRoutes.SETUP,
        ActiveWorkoutRoutes.ACTIVE_WORKOUT,
        ActiveWorkoutRoutes.WORKOUT_SUMMARY
    )

    val selectedTab = when (currentRoute) {
        AppRoutes.HOME, AppRoutes.COACH -> 0
        AppRoutes.STATISTICS -> 2
        AppRoutes.PROFILE -> 3
        else -> 1
    }

    Scaffold(
        containerColor = Color(0xFF101010),

        // زر فتح تطبيق Flutter
        floatingActionButton = {
            if (currentRoute == AppRoutes.HOME) {
                FloatingActionButton(
                    onClick = {
                        val intent = Intent(
                            context,
                            GymFlutterActivity::class.java
                        )
                        context.startActivity(intent)
                    }
                ) {
                    Text("Flutter")
                }
            }
        },

        bottomBar = {
            if (showBottomBar) {
                BottomNavigationBar(
                    selectedTab = selectedTab,
                    onTabSelected = { tab ->

                        val destination = when (tab) {
                            0 -> AppRoutes.HOME
                            1 -> WorkoutRoutes.PLANS
                            2 -> AppRoutes.STATISTICS
                            else -> AppRoutes.PROFILE
                        }

                        if (currentRoute != destination) {
                            navController.navigate(destination) {
                                launchSingleTop = true
                                restoreState = true

                                popUpTo(AppRoutes.HOME) {
                                    saveState = true
                                }
                            }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->

        NavHost(
            navController = navController,
            startDestination = AppRoutes.SETUP,
            modifier = Modifier.padding(innerPadding)
        ) {

            // Setup
            composable(AppRoutes.SETUP) {
                GymSetupApp(
                    onFinished = {
                        navController.navigate(AppRoutes.HOME) {
                            popUpTo(AppRoutes.SETUP) {
                                inclusive = true
                            }
                        }
                    }
                )
            }

            // Home
            composable(AppRoutes.HOME) {
                HomeScreen(
                    onOpenCoach = {
                        navController.navigate(AppRoutes.COACH)
                    },
                    onOpenWorkouts = {
                        navController.navigate(WorkoutRoutes.PLANS) {
                            launchSingleTop = true
                            restoreState = true
                            popUpTo(AppRoutes.HOME) {
                                saveState = true
                            }
                        }
                    },
                    onOpenDay = { dayId ->
                        navController.navigate(
                            WorkoutRoutes.dayDetails(dayId)
                        )
                    },
                    onOpenSession = { sessionId ->
                        navController.navigate(
                            ActiveWorkoutRoutes.workoutSummary(sessionId)
                        )
                    }
                )
            }

            // AI Coach
            composable(AppRoutes.COACH) {
                AgentRoute(
                    onOpenWorkout = { dayId ->
                        navController.navigate(
                            ActiveWorkoutRoutes.activeWorkout(dayId)
                        )
                    }
                )
            }

            // Statistics
            composable(AppRoutes.STATISTICS) {
                WorkoutStatisticsRoute()
            }

            // Profile
            composable(AppRoutes.PROFILE) {
                com.example.gymtrack.home.ProfileScreen()
            }

            // Workout Schedule
            workoutNavGraph(
                navController = navController,
                exerciseContent = { dayId ->
                    DayExercisesSection(dayId)
                },
                onStartWorkout = { dayId ->
                    navController.navigate(
                        ActiveWorkoutRoutes.activeWorkout(dayId)
                    )
                }
            )

            // Active Workout
            activeWorkoutNavGraph(
                navController = navController,
                onSummaryDone = {
                    navController.popBackStack(
                        AppRoutes.HOME,
                        inclusive = false
                    )
                }
            )
        }
    }
}
