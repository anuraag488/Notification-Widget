package com.anu.dashboardwidget.data

import android.content.Context
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.AtomicJsonFileStore
import com.anu.dashboardwidget.core.CoalescingDiskWriter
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
    private const val TAG = "DashboardSnapshotStore"
    private const val FILE_NAME = "dashboard_snapshot.json"
    private const val TEMP_NAME = "dashboard_snapshot.json.tmp"

    @Volatile
    private var loaded = false
    private val lock = Any()

    private val _weatherState = MutableStateFlow<WeatherUiState>(WeatherUiState.Idle)
    val weatherState: StateFlow<WeatherUiState> = _weatherState.asStateFlow()

    private val _events = MutableStateFlow<List<UpcomingCalendarEvent>>(emptyList())
    val events: StateFlow<List<UpcomingCalendarEvent>> = _events.asStateFlow()

    private val diskWriter = CoalescingDiskWriter<Pair<Context, CachedDashboardSnapshot>>(
        onWrite = { (appCtx, snap) ->
            AtomicJsonFileStore.writeAtomicUtf8(
                targetFile = File(appCtx.filesDir, FILE_NAME),
                tempFile = File(appCtx.filesDir, TEMP_NAME),
                payload = AppJson.encodeToString(snap)
            )
        },
        onError = { err -> AppLogger.w(TAG, "Failed to persist dashboard snapshot", err) }
    )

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
            diskWriter.enqueue(
                context.applicationContext to CachedDashboardSnapshot(weather = state.snapshot, events = _events.value),
                debounceMs = 200L
            )
        }
    }

    fun setEvents(context: Context, events: List<UpcomingCalendarEvent>) {
        _events.value = events
        diskWriter.enqueue(
            context.applicationContext to CachedDashboardSnapshot(weather = currentWeatherSnapshot(), events = events),
            debounceMs = 200L
        )
    }
}
