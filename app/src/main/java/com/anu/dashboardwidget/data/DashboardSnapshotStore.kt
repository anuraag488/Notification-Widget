package com.anu.dashboardwidget.data

import android.content.Context
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.core.AtomicJsonFileStore
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.model.WeatherUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.File

@Serializable
private data class CachedDashboardSnapshot(
    val weather: WeatherSnapshot? = null,
    val events: List<UpcomingCalendarEvent> = emptyList()
)

object DashboardSnapshotStore {
    private const val FILE_NAME = "dashboard_snapshot.json"
    private const val TEMP_NAME = "dashboard_snapshot.json.tmp"

    @Volatile
    private var loaded = false
    private val lock = Any()

    private val _weatherState = MutableStateFlow<WeatherUiState>(WeatherUiState.Idle)
    val weatherState: StateFlow<WeatherUiState> = _weatherState.asStateFlow()

    private val _events = MutableStateFlow<List<UpcomingCalendarEvent>>(emptyList())
    val events: StateFlow<List<UpcomingCalendarEvent>> = _events.asStateFlow()

    fun currentWeatherSnapshot(): WeatherSnapshot? = when (val ws = _weatherState.value) {
        is WeatherUiState.Loaded -> ws.snapshot
        is WeatherUiState.Loading -> ws.previous
        is WeatherUiState.Error -> ws.previous
        WeatherUiState.Idle -> null
    }

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (loaded) return
            val file = File(appCtx.filesDir, FILE_NAME)
            val parsed = if (file.exists()) {
                runCatching { AppJson.decodeFromString<CachedDashboardSnapshot>(file.readText()) }.getOrNull()
            } else {
                null
            }
            if (parsed != null) {
                if (parsed.weather != null && _weatherState.value is WeatherUiState.Idle) {
                    _weatherState.value = WeatherUiState.Loaded(parsed.weather)
                }
                if (parsed.events.isNotEmpty() && _events.value.isEmpty()) {
                    _events.value = parsed.events
                }
            }
            loaded = true
        }
    }

    fun setWeatherState(context: Context, state: WeatherUiState) {
        _weatherState.value = state
        if (state is WeatherUiState.Loaded) {
            persist(context.applicationContext, state.snapshot, _events.value)
        }
    }

    fun setEvents(context: Context, events: List<UpcomingCalendarEvent>) {
        _events.value = events
        persist(context.applicationContext, currentWeatherSnapshot(), events)
    }

    private fun persist(
        appCtx: Context,
        weather: WeatherSnapshot?,
        events: List<UpcomingCalendarEvent>
    ) {
        val payload = runCatching {
            AppJson.encodeToString(CachedDashboardSnapshot(weather = weather, events = events))
        }.getOrNull() ?: return
        synchronized(lock) {
            runCatching {
                AtomicJsonFileStore.writeAtomicUtf8(
                    targetFile = File(appCtx.filesDir, FILE_NAME),
                    tempFile = File(appCtx.filesDir, TEMP_NAME),
                    payload = payload
                )
            }
        }
    }
}
