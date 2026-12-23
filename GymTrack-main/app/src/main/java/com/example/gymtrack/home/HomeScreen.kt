//final version
package com.example.gymtrack.home



import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

import com.example.gymtrack.data.GymTrackData
import com.example.gymtrack.data.entity.UserProfileEntity

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Person


private val Dark = Color(0xFF101010)
private val CardColor = Color(0xFF202020)
private val Orange = Color(0xFFFF8A00)
private val White = Color.White
private val Gray = Color(0xFFAAAAAA)
private val Green = Color(0xFF4CAF50)

// Home Screen

@Composable
fun HomeScreen(
    onOpenCoach: (() -> Unit)? = null,
    onOpenWorkouts: (() -> Unit)? = null,
    onOpenDay: ((dayId: Long) -> Unit)? = null,
    onOpenSession: ((sessionId: Long) -> Unit)? = null
) {
    val appContext = LocalContext.current.applicationContext

    val viewModel: HomeViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    profiles = GymTrackData.profiles(appContext),
                    sessions = GymTrackData.sessions(appContext),
                    workouts = GymTrackData.workouts(appContext)
                )
            }
        }
    )

    val upcomingDays by viewModel.upcomingDays.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val completedSessions by viewModel.completedSessions.collectAsStateWithLifecycle()
    val weeklySessions by viewModel.weeklySessions.collectAsStateWithLifecycle()
    val lastWorkout by viewModel.lastWorkout.collectAsStateWithLifecycle()

    // The shared navigation bar is owned by AppNavHost.
    // This screen only displays Home content to prevent duplicate bars.
    HomeTab(
        profile = profile,
        completedSessions = completedSessions,
        weeklySessions = weeklySessions,
        lastWorkout = lastWorkout,
        upcomingDays = upcomingDays,
        onOpenCoach = onOpenCoach,
        onOpenWorkouts = onOpenWorkouts,
        onOpenDay = onOpenDay,
        onOpenSession = onOpenSession,
        modifier = Modifier
            .fillMaxSize()
            .background(Dark)
    )
}

// Bottom Navigation Bar

@Composable
fun BottomNavigationBar(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit
) {

    val items = listOf(
        Triple("Home", Icons.Default.Home, 0),
        Triple("Workouts", Icons.Default.FitnessCenter, 1),
        Triple("Progress", Icons.Default.ShowChart, 2),
        Triple("Profile", Icons.Default.Person, 3)
    )

    NavigationBar(
        containerColor = CardColor,
        contentColor = Orange
    ) {

        items.forEach { item ->

            NavigationBarItem(
                selected = selectedTab == item.third,

                onClick = {
                    onTabSelected(item.third)
                },

                icon = {
                    Icon(
                        imageVector = item.second,
                        contentDescription = item.first
                    )
                },

                label = {
                    Text(item.first)
                },

                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Orange,
                    selectedTextColor = Orange,
                    unselectedIconColor = Gray,
                    unselectedTextColor = Gray,
                    indicatorColor = Color(0xFF383027)
                )
            )
        }
    }
}

// Home Tab

@Composable
fun HomeTab(
    profile: UserProfileEntity?,
    completedSessions: Int = 0,
    weeklySessions: Int = 0,
    lastWorkout: com.example.gymtrack.data.entity.WorkoutSessionEntity? = null,
    upcomingDays: List<HomeDay> = emptyList(),
    onOpenCoach: (() -> Unit)? = null,
    onOpenWorkouts: (() -> Unit)? = null,
    onOpenDay: ((dayId: Long) -> Unit)? = null,
    onOpenSession: ((sessionId: Long) -> Unit)? = null,
    modifier: Modifier = Modifier
) {

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Dark)
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {

        Text(
            text = if (profile != null)
                "Welcome Back, ${firstName(profile.name)}"
            else
                "Welcome Back",
            color = White,
            fontSize = 25.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Ready for your next workout?",
            color = Gray,
            fontSize = 15.sp
        )

        if (profile != null) {

            Spacer(modifier = Modifier.height(28.dp))

            SectionTitle(title = "Your Profile")

            Spacer(modifier = Modifier.height(12.dp))

            ProfileStats(profile)
        }

        Spacer(modifier = Modifier.height(28.dp))

        SectionTitle(title = "Your Activity")

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            StatCard(
                title = "Weekly Workouts",
                // e.g. "2/3": workouts done this week / training days from the profile
                value = HomeStats.weeklyLabel(weeklySessions, profile?.trainingDaysPerWeek),
                modifier = Modifier.weight(1f)
            )

            StatCard(
                title = "Total Sessions",
                value = completedSessions.toString(),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) {
                SectionTitle(title = "Next Workouts")
            }
            if (onOpenWorkouts != null && upcomingDays.isNotEmpty()) {
                TextButton(onClick = onOpenWorkouts) {
                    Text("See all", color = Orange)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (upcomingDays.isEmpty()) {
            Text(
                text = "You have no workout plan yet.",
                color = Gray,
                fontSize = 14.sp
            )
            if (onOpenWorkouts != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onOpenWorkouts,
                    colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Dark)
                ) {
                    Text("Create a plan")
                }
            }
        } else {
            // The next 3 training days; tapping one opens its Day Details screen.
            upcomingDays.take(3).forEach { day ->
                Box(
                    modifier = if (onOpenDay != null) {
                        Modifier.clickable { onOpenDay(day.dayId) }
                    } else {
                        Modifier
                    }
                ) {
                    WorkoutCard(
                        title = day.name,
                        subtitle = "${HomeStats.dayLabel(day.daysUntil, day.weekday)} • ${day.planName} • " +
                            HomeStats.exercisesLabel(day.exerciseCount)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        SectionTitle(title = "Last Workout")

        Spacer(modifier = Modifier.height(12.dp))

        if (lastWorkout != null) {
            // Tapping the card opens that workout's summary.
            Box(
                modifier = if (onOpenSession != null) {
                    Modifier.clickable { onOpenSession(lastWorkout.id) }
                } else {
                    Modifier
                }
            ) {
                InfoCard(
                    title = lastWorkout.dayName,
                    subtitle = "${lastWorkout.durationSeconds / 60} Minutes • ${lastWorkout.planName}"
                )
            }
        } else {
            Text("No completed workouts yet.", color = Gray, fontSize = 14.sp)
        }

        if (onOpenCoach != null) {
            Spacer(modifier = Modifier.height(28.dp))

            SectionTitle(title = "AI Coach")

            Spacer(modifier = Modifier.height(12.dp))

            val context = androidx.compose.ui.platform.LocalContext.current

            androidx.compose.foundation.layout.Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f).clickable(onClick = onOpenCoach)) {
                    WorkoutCard(
                        title = "GymTrack Coach",
                        subtitle = "Ask about your plans and progress, or let the AI create and edit plans"
                    )
                }
                androidx.compose.material3.Button(
                    onClick = {
                        context.startActivity(
                            android.content.Intent(
                                context,
                                com.example.gymtrack.flutterbridge.GymFlutterActivity::class.java
                            )
                        )
                    },
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    androidx.compose.material3.Text("Get Started")
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

// Section Title

@Composable
fun SectionTitle(title: String) {

    Text(
        text = title,
        color = White,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold
    )
}

// Statistics Card

@Composable
fun StatCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = CardColor
        )
    ) {

        Column(
            modifier = Modifier.padding(16.dp)
        ) {

            Text(
                text = title,
                color = Gray,
                fontSize = 13.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = value,
                color = Orange,
                fontSize = 27.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// Workout Card

@Composable
fun WorkoutCard(
    title: String,
    subtitle: String
) {

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = CardColor
        )
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),

            verticalAlignment = Alignment.CenterVertically
        ) {

            Column(
                modifier = Modifier.weight(1f)
            ) {

                Text(
                    text = title,
                    color = White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(5.dp))

                Text(
                    text = subtitle,
                    color = Gray,
                    fontSize = 13.sp
                )
            }

            Text(
                text = "›",
                color = Orange,
                fontSize = 28.sp
            )
        }
    }
}

// Last Workout Card

@Composable
fun InfoCard(
    title: String,
    subtitle: String
) {

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = CardColor
        )
    ) {

        Column(
            modifier = Modifier.padding(16.dp)
        ) {

            Text(
                text = title,
                color = Green,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = subtitle,
                color = Gray,
                fontSize = 14.sp
            )
        }
    }
}

// Profile Statistics

@Composable
fun ProfileStats(profile: UserProfileEntity) {

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            StatCard(
                title = "Weight",
                value = profile.weightKg?.let {
                    "${formatNumber(it)} kg"
                } ?: "—",
                modifier = Modifier.weight(1f)
            )

            StatCard(
                title = "Height",
                value = profile.heightCm?.let {
                    "${formatNumber(it)} cm"
                } ?: "—",
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            StatCard(
                title = "Age",
                value = profile.age?.let {
                    "$it years"
                } ?: "—",
                modifier = Modifier.weight(1f)
            )

            StatCard(
                title = "Days / Week",
                value = profile.trainingDaysPerWeek.toString(),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// Temporary Pages

@Composable
fun PlaceholderTab(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Dark),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {

        Text(
            text = title,
            color = Orange,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = subtitle,
            color = Gray,
            fontSize = 15.sp
        )
    }
}

// Helper Functions

private fun firstName(name: String): String =
    name.trim().substringBefore(' ')

private fun formatNumber(value: Double): String =
    if (value % 1.0 == 0.0)
        value.toInt().toString()
    else
        value.toString()


/** Profile tab backed by the same Room profile created during onboarding. */
@Composable
fun ProfileScreen() {
    val context = LocalContext.current.applicationContext
    val viewModel: HomeViewModel = viewModel(
        factory = viewModelFactory {
            initializer { HomeViewModel(GymTrackData.profiles(context), GymTrackData.sessions(context)) }
        }
    )
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier.fillMaxSize().background(Dark).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Your Profile", color = White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        if (profile == null) {
            Text("No profile has been saved yet.", color = Gray)
        } else {
            Text(profile!!.name, color = Orange, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            ProfileStats(profile!!)
        }
    }
}
