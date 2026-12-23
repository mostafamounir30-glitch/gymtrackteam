package com.example.gymtrack.agent

import android.content.Context
import com.example.gymtrack.BuildConfig
import com.example.gymtrack.data.GymTrackData
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Wires the agent to the app's existing repositories (same style as GymTrackData / WorkoutModule). */
object AgentModule {

    /** Values come from BuildConfig, which Gradle fills from local.properties or environment variables. */
    fun config() = GeminiConfig(
        apiKey = BuildConfig.GEMINI_API_KEY,
        model = BuildConfig.GEMINI_MODEL.ifBlank { GeminiConfig.DEFAULT_MODEL },
        proxyUrl = BuildConfig.AGENT_PROXY_URL
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    /** Receives "open this workout" requests from the tool and hands them to the screen. */
    class WorkoutRequests : AgentNavigator {
        private val channel = Channel<Long>(Channel.BUFFERED)
        val events: Flow<Long> = channel.receiveAsFlow()
        override fun openActiveWorkout(dayId: Long) {
            channel.trySend(dayId)
        }
    }

    fun createAgent(context: Context, navigator: AgentNavigator): GymAgent {
        val app = context.applicationContext
        val tools = gymToolRegistry(
            profiles = GymTrackData.profiles(app),
            workouts = GymTrackData.workouts(app),
            exercises = GymTrackData.exercises(app),
            sessions = GymTrackData.sessions(app),
            navigator = navigator
        )
        return GymAgent(
            llm = GeminiLlmClient(config(), httpClient),
            tools = tools,
            systemPrompt = { AgentPrompts.systemPrompt() }
        )
    }
}
