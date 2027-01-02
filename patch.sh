#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

PROJECT_DIR="/storage/emulated/0/Download/anu-dashboard-widget"
SRC_DIR="$PROJECT_DIR/app/src/main/java/com/anu/dashboardwidget"
BACKUP_DIR="$HOME/anu_audit_backup_$(date +%Y%m%d_%H%M%S)"

if [ ! -d "$SRC_DIR" ]; then
    echo "ERROR: Project source directory not found at: $SRC_DIR"
    exit 1
fi

mkdir -p "$BACKUP_DIR"
backup_file() {
    local rel="$1"
    mkdir -p "$BACKUP_DIR/$(dirname "$rel")"
    cp -p "$SRC_DIR/$rel" "$BACKUP_DIR/$rel"
}

echo "Backing up modified files to: $BACKUP_DIR"
for f in \
    "DashboardWidgetApp.kt" \
    "data/DashboardSnapshotStore.kt" \
    "data/NotificationSnoozeStore.kt" \
    "data/WeatherRepository.kt" \
    "service/NotificationHub.kt" \
    "service/NotificationMediaSessionManager.kt" \
    "service/DashboardNotificationListenerService.kt" \
    "widget/WeatherRefreshJobService.kt" \
    "widget/DashboardWidgetUpdater.kt"
do
    backup_file "$f"
done

# ---------------------------------------------------------------------------
# 1. DashboardWidgetApp.kt — evict listener appLabelCache on locale change
# ---------------------------------------------------------------------------
cat << 'EOF' > "$SRC_DIR/DashboardWidgetApp.kt"
package com.anu.dashboardwidget

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.AppIconCacheStore
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.widget.DashboardWidgetPreviewBuilder
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.launch

class DashboardWidgetApp : Application() {

    private var lastNightMode: Int = Configuration.UI_MODE_NIGHT_UNDEFINED
    private var lastLocaleTag: String = ""

    override fun onCreate() {
        super.onCreate()
        val cfg = resources.configuration
        lastNightMode = cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK
        lastLocaleTag = cfg.locales.toLanguageTags()
        DashboardWidgetProvider.updateObservedSystemNightMode(lastNightMode)
        AppCoroutineScopes.io.launch {
            val appCtx = this@DashboardWidgetApp
            runQuietly({ AppLogger.e(TAG, "Failed to load SettingsStore", it) }) {
                SettingsStore.ensureLoaded(appCtx)
            }
            runQuietly({ AppLogger.e(TAG, "Failed to load DashboardSnapshotStore", it) }) {
                DashboardSnapshotStore.ensureLoaded(appCtx)
            }
            runQuietly({ AppLogger.e(TAG, "Failed to load NotificationHistoryStore", it) }) {
                NotificationHistoryStore.ensureLoaded(appCtx)
            }
            runQuietly({ AppLogger.e(TAG, "Failed to load NotificationSnoozeStore", it) }) {
                NotificationSnoozeStore.ensureLoaded(appCtx)
            }
            runQuietly({ AppLogger.e(TAG, "Failed to sync screen state monitor", it) }) {
                DashboardWidgetUpdater.syncScreenStateMonitoring(appCtx)
            }
            runQuietly({ AppLogger.e(TAG, "Failed to update dynamic widget preview", it) }) {
                DashboardWidgetPreviewBuilder.updateDynamicPreview(appCtx)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val currentLocaleTag = newConfig.locales.toLanguageTags()
        val localeChanged = currentLocaleTag != lastLocaleTag
        if (localeChanged) {
            lastLocaleTag = currentLocaleTag
            MainActivity.clearInstalledAppsCache()
            NotificationHub.onLocaleChanged()
        }

        val currentNight = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val nightChanged = currentNight != lastNightMode
        if (nightChanged) {
            lastNightMode = currentNight
            DashboardWidgetProvider.updateObservedSystemNightMode(currentNight)
        }

        if (!nightChanged && !localeChanged) return
        val shouldRedraw = localeChanged || DashboardWidgetUpdater.anyWidgetUsesSystemTheme(this)
        if (shouldRedraw && DashboardWidgetUpdater.hasActiveWidgets(this)) {
            DashboardWidgetUpdater.updateAllWidgets(this, notifyListDataChanged = true)
        }
    }

    companion object {
        private const val TAG = "DashboardWidgetApp"
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            NotificationHub.clearBatchCache()
            MainActivity.clearInstalledAppsCache()
            AppIconCacheStore.clearMemoryCache()
        }
    }
}
EOF
echo "[OK] Updated DashboardWidgetApp.kt"

# ---------------------------------------------------------------------------
# 2. data/DashboardSnapshotStore.kt — prevent cold-start partial overwrite
# ---------------------------------------------------------------------------
cat << 'EOF' > "$SRC_DIR/data/DashboardSnapshotStore.kt"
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
    private const val BACKUP_NAME = "dashboard_snapshot.json.bak"
    private const val TEMP_NAME = "dashboard_snapshot.json.tmp"
    private const val MAX_SNAPSHOT_FILE_BYTES = 4L * 1024L * 1024L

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
                payload = AppJson.encodeToString(snap),
                backupFile = File(appCtx.filesDir, BACKUP_NAME)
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
            val primary = File(appCtx.filesDir, FILE_NAME)
            val backup = File(appCtx.filesDir, BACKUP_NAME)
            val primaryCandidate = if (primary.exists() && primary.length() <= MAX_SNAPSHOT_FILE_BYTES) primary else null
            val backupCandidate = if (backup.exists() && backup.length() <= MAX_SNAPSHOT_FILE_BYTES) backup else null
            val parsed = when {
                primaryCandidate != null -> AtomicJsonFileStore.readParsedWithBackup(
                    primaryFile = primaryCandidate,
                    backupFile = backupCandidate,
                    onPrimaryError = { AppLogger.w(TAG, "Primary snapshot unreadable, trying backup", it) },
                    onBackupError = { AppLogger.w(TAG, "Backup snapshot unreadable", it) }
                ) { raw -> AppJson.decodeFromString<CachedDashboardSnapshot>(raw) }
                backupCandidate != null -> AtomicJsonFileStore.readParsedWithBackup(
                    primaryFile = backupCandidate,
                    onPrimaryError = { AppLogger.w(TAG, "Backup snapshot unreadable", it) }
                ) { raw -> AppJson.decodeFromString<CachedDashboardSnapshot>(raw) }
                else -> null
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
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            _weatherState.value = state
            if (state is WeatherUiState.Loaded) {
                diskWriter.enqueue(
                    appCtx to CachedDashboardSnapshot(weather = state.snapshot, events = _events.value),
                    debounceMs = 200L
                )
            }
        }
    }

    fun setEvents(context: Context, events: List<UpcomingCalendarEvent>) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            _events.value = events
            diskWriter.enqueue(
                appCtx to CachedDashboardSnapshot(weather = currentWeatherSnapshot(), events = events),
                debounceMs = 200L
            )
        }
    }
}
EOF
echo "[OK] Updated data/DashboardSnapshotStore.kt"

# ---------------------------------------------------------------------------
# 3. data/NotificationSnoozeStore.kt — zero-allocation fast path when empty
# ---------------------------------------------------------------------------
cat << 'EOF' > "$SRC_DIR/data/NotificationSnoozeStore.kt"
package com.anu.dashboardwidget.data

import android.content.Context
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.CoalescingDiskWriter
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.SnoozedNotificationEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

object NotificationSnoozeStore {
    private const val TAG = "NotificationSnoozeStore"
    private const val PREFS_NAME = "dashboard_snoozed_notifs"
    private const val KEY_JSON = "entries_json"

    private val lock = Any()
    @Volatile
    private var loaded = false

    private val _entries = MutableStateFlow<List<SnoozedNotificationEntry>>(emptyList())
    val entriesFlow: StateFlow<List<SnoozedNotificationEntry>> = _entries.asStateFlow()

    private val writer = CoalescingDiskWriter<Pair<Context, List<SnoozedNotificationEntry>>>(
        onWrite = { (appCtx, list) ->
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_JSON, AppJson.encodeToString(list))
                .commit()
        },
        onError = { err -> AppLogger.e(TAG, "Failed to persist snoozed notifications", err) }
    )

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (loaded) return
            val raw = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_JSON, null)
            val now = System.currentTimeMillis()
            val decoded = if (raw != null) {
                runCatching {
                    AppJson.decodeFromString<List<SnoozedNotificationEntry>>(raw)
                }.onFailure { err ->
                    AppLogger.w(TAG, "Failed to decode snoozed notifications", err)
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val parsed = decoded.filter { it.key.isNotBlank() && it.wakeAtMillis > now }
            _entries.value = parsed
            loaded = true
            if (parsed.size != decoded.size) {
                writer.enqueue(appCtx to parsed)
            }
        }
    }

    fun recordSnooze(item: ActiveNotificationItem, minutes: Int, context: Context) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        val wakeAt = System.currentTimeMillis() + minutes.coerceAtLeast(1).toLong() * 60_000L
        val entry = SnoozedNotificationEntry(
            key = item.key,
            packageName = item.packageName,
            appName = item.appName,
            title = item.title,
            text = item.text,
            wakeAtMillis = wakeAt
        )
        synchronized(lock) {
            val next = _entries.value.filterNot { it.key == item.key } + entry
            _entries.value = next
            writer.enqueue(appCtx to next)
        }
        AppIconCacheStore.ensureCachedAsync(appCtx, listOf(item.packageName))
    }

    fun removeKey(key: String, context: Context) {
        if (loaded && _entries.value.isEmpty()) return
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            val next = _entries.value.filterNot { it.key == key }
            if (next.size != _entries.value.size) {
                _entries.value = next
                writer.enqueue(appCtx to next)
            }
        }
    }

    fun pruneExpiredOrReappeared(activeKeys: Set<String>, context: Context) {
        if (loaded && _entries.value.isEmpty()) return
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        if (_entries.value.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val current = _entries.value
            val next = current.filterNot { it.wakeAtMillis <= now || it.key in activeKeys }
            if (next.size != current.size) {
                _entries.value = next
                writer.enqueue(appCtx to next)
            }
        }
    }

    fun pruneExpired(context: Context) {
        pruneExpiredOrReappeared(emptySet(), context)
    }
}
EOF
echo "[OK] Updated data/NotificationSnoozeStore.kt"

# ---------------------------------------------------------------------------
# 4. service/NotificationMediaSessionManager.kt — screen-off short-circuit
# ---------------------------------------------------------------------------
cat << 'EOF' > "$SRC_DIR/service/NotificationMediaSessionManager.kt"
package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import com.anu.dashboardwidget.core.ScreenStateMonitor
import com.anu.dashboardwidget.core.SharedMainHandler
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.model.MediaProgressInfo
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private data class ActiveMediaSessionHandle(
    val token: MediaSession.Token,
    val controller: MediaController,
    val callback: MediaController.Callback
)

internal class NotificationMediaSessionManager(
    private val appContext: Context,
    private val isActive: () -> Boolean,
    private val currentEpoch: () -> Long,
    private val onSessionUpdate: (sbnKey: String, delayMs: Long) -> Unit
) {
    private val sessions = ConcurrentHashMap<String, ActiveMediaSessionHandle>()

    fun sessionActivity(key: String): PendingIntent? =
        runCatching { sessions[key]?.controller?.sessionActivity }.getOrNull()

    fun metadata(key: String): MediaMetadata? =
        runCatching { sessions[key]?.controller?.metadata }.getOrNull()

    fun performTransport(key: String, command: MediaTransportCommand): Boolean {
        val handle = sessions[key] ?: return false
        return runCatching {
            val controls = handle.controller.transportControls
            when (command) {
                MediaTransportCommand.PREVIOUS -> controls.skipToPrevious()
                MediaTransportCommand.NEXT -> controls.skipToNext()
                MediaTransportCommand.PLAY_PAUSE -> {
                    val state = handle.controller.playbackState?.state
                    if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
                        controls.pause()
                    } else {
                        controls.play()
                    }
                }
            }
            onSessionUpdate(key, 150L)
            true
        }.getOrDefault(false)
    }

    fun extractMediaProgress(sbnKey: String, extras: Bundle?): MediaProgressInfo? {
        val token = NotificationContentExtractor.getMediaTokenFromBundle(extras)
        if (token != null) {
            val handle = ensureHandle(sbnKey, token)
            if (handle != null) {
                val duration = runCatching {
                    handle.controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                }.getOrDefault(0L).coerceAtLeast(0L)
                val pb = runCatching { handle.controller.playbackState }.getOrNull()
                if (pb != null) {
                    val isPlaying = pb.state == PlaybackState.STATE_PLAYING || pb.state == PlaybackState.STATE_BUFFERING
                    val hasDuration = duration > 0L && pb.position >= 0L
                    val speed = if (hasDuration && pb.state == PlaybackState.STATE_PLAYING) {
                        pb.playbackSpeed.takeIf { it > 0f } ?: 1f
                    } else {
                        0f
                    }
                    val updateTime = pb.lastPositionUpdateTime.takeIf { it > 0L } ?: SystemClock.elapsedRealtime()
                    return MediaProgressInfo(
                        positionMs = if (hasDuration) pb.position.coerceIn(0L, duration) else 0L,
                        durationMs = if (hasDuration) duration else 0L,
                        playbackSpeed = speed,
                        updateTimeElapsedMs = updateTime,
                        isPlaying = isPlaying,
                        isTimeBased = hasDuration,
                        hasMediaController = true,
                        supportedActions = pb.actions
                    )
                }
                return MediaProgressInfo(
                    positionMs = 0L,
                    durationMs = duration,
                    isPlaying = false,
                    isTimeBased = duration > 0L,
                    hasMediaController = true
                )
            }
        }
        if (extras != null) {
            val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
            val maxVal = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
            val progVal = extras.getInt(Notification.EXTRA_PROGRESS, -1)
            if (!indeterminate && maxVal > 0 && progVal in 0..maxVal) {
                return MediaProgressInfo(
                    positionMs = progVal.toLong(),
                    durationMs = maxVal.toLong(),
                    isPlaying = false,
                    isTimeBased = false,
                    hasMediaController = false
                )
            }
        }
        return null
    }

    fun hasSignificantChange(old: MediaProgressInfo?, new: MediaProgressInfo?): Boolean {
        if (old == null || new == null) return old != new
        if (old.isPlaying != new.isPlaying ||
            old.durationMs != new.durationMs ||
            old.isTimeBased != new.isTimeBased ||
            old.hasMediaController != new.hasMediaController ||
            old.supportedActions != new.supportedActions
        ) {
            return true
        }
        if (!new.isTimeBased) return old.positionMs != new.positionMs
        return abs(new.positionMs - old.positionMs) >= MEDIA_POSITION_REDRAW_THRESHOLD_MS
    }

    fun retainOnly(activeMediaKeys: Set<String>) {
        sessions.keys.toList().forEach { key ->
            if (key !in activeMediaKeys) unregister(key)
        }
    }

    fun unregister(key: String) {
        sessions.remove(key)?.let { handle ->
            runQuietly { handle.controller.unregisterCallback(handle.callback) }
        }
    }

    fun clearAll() {
        sessions.keys.toList().forEach { unregister(it) }
    }

    private fun ensureHandle(sbnKey: String, token: MediaSession.Token): ActiveMediaSessionHandle? {
        val epochAtStart = currentEpoch()
        if (!isActive()) return null
        val existing = sessions[sbnKey]
        if (existing != null && existing.token == token) return existing
        if (existing != null) {
            sessions.remove(sbnKey, existing)
            runQuietly { existing.controller.unregisterCallback(existing.callback) }
        }
        return runCatching {
            val controller = MediaController(appContext, token)
            val callback = object : MediaController.Callback() {
                private var lastState: Int = PlaybackState.STATE_NONE
                private var lastPosMs: Long = Long.MIN_VALUE
                private var lastDispatchedElapsedMs: Long = 0L

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (!isActive()) return
                    if (!ScreenStateMonitor.isScreenOn(appContext)) {
                        onSessionUpdate(sbnKey, MEDIA_UPDATE_DEBOUNCE_MS)
                        return
                    }
                    val now = SystemClock.elapsedRealtime()
                    val newState = state?.state ?: PlaybackState.STATE_NONE
                    val newPos = state?.position ?: 0L
                    val stateChanged = newState != lastState
                    val posJumped = lastPosMs != Long.MIN_VALUE && abs(newPos - lastPosMs) >= MEDIA_POSITION_REDRAW_THRESHOLD_MS
                    val intervalElapsed = (now - lastDispatchedElapsedMs) >= MEDIA_POSITION_REDRAW_THRESHOLD_MS
                    if (stateChanged || posJumped || intervalElapsed) {
                        lastState = newState
                        lastPosMs = newPos
                        lastDispatchedElapsedMs = now
                        onSessionUpdate(sbnKey, MEDIA_UPDATE_DEBOUNCE_MS)
                    }
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    if (isActive()) onSessionUpdate(sbnKey, 150L)
                }

                override fun onSessionDestroyed() {
                    unregister(sbnKey)
                    if (isActive()) onSessionUpdate(sbnKey, 150L)
                }
            }
            controller.registerCallback(callback, SharedMainHandler)
            val created = ActiveMediaSessionHandle(token, controller, callback)
            val prev = sessions.put(sbnKey, created)
            if (prev != null && prev !== created) {
                runQuietly { prev.controller.unregisterCallback(prev.callback) }
            }
            if (!isActive() || currentEpoch() != epochAtStart) {
                if (sessions.remove(sbnKey, created)) {
                    runQuietly { controller.unregisterCallback(callback) }
                }
                return@runCatching null
            }
            created
        }.getOrNull()
    }

    companion object {
        internal const val MEDIA_UPDATE_DEBOUNCE_MS = 400L
        internal const val MEDIA_POSITION_REDRAW_THRESHOLD_MS = 10_000L
    }
}
EOF
echo "[OK] Updated service/NotificationMediaSessionManager.kt"

# ---------------------------------------------------------------------------
# 5. widget/WeatherRefreshJobService.kt — re-arm jobs AFTER jobFinished()
# ---------------------------------------------------------------------------
cat << 'EOF' > "$SRC_DIR/widget/WeatherRefreshJobService.kt"
package com.anu.dashboardwidget.widget

import android.app.job.JobParameters
import android.app.job.JobService
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.SharedMainHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class WeatherRefreshJobService : JobService() {

    private class RunningJob(
        val job: Job,
        val stoppedBySystem: AtomicBoolean = AtomicBoolean(false)
    )

    private val activeJobs = ConcurrentHashMap<Int, RunningJob>()

    override fun onStartJob(params: JobParameters?): Boolean {
        if (params == null) return false
        val appCtx = applicationContext
        val jobId = params.jobId
        activeJobs.remove(jobId)?.let { prev ->
            prev.stoppedBySystem.set(true)
            prev.job.cancel()
        }

        val stoppedBySystem = AtomicBoolean(false)
        lateinit var running: RunningJob
        val job = AppCoroutineScopes.io.launch(start = CoroutineStart.LAZY) {
            try {
                when (jobId) {
                    DashboardWidgetUpdater.CALENDAR_OBSERVER_JOB_ID -> {
                        DashboardWidgetUpdater.refreshCalendarOnlySuspended(
                            context = appCtx,
                            forceWidgetRedraw = false,
                            requireActiveWidgets = true,
                            rescheduleJobs = false
                        )
                    }
                    DashboardWidgetUpdater.CALENDAR_BOUNDARY_JOB_ID -> {
                        DashboardWidgetUpdater.refreshCalendarOnlySuspended(
                            context = appCtx,
                            forceWidgetRedraw = true,
                            requireActiveWidgets = true,
                            rescheduleJobs = false
                        )
                    }
                    DashboardWidgetUpdater.WEATHER_RETRY_JOB_ID -> {
                        DashboardWidgetUpdater.refreshWeatherOnlySuspended(
                            context = appCtx,
                            forceWeather = true,
                            forceWidgetRedraw = false,
                            requireActiveWidgets = true
                        )
                    }
                    DashboardWidgetUpdater.RULE_WINDOW_JOB_ID -> {
                        DashboardWidgetUpdater.onRuleWindowBoundaryTriggered(
                            context = appCtx,
                            rescheduleBoundary = false
                        )
                    }
                    else -> {
                        DashboardWidgetUpdater.refreshWeatherOnlySuspended(
                            context = appCtx,
                            forceWeather = false,
                            forceWidgetRedraw = false,
                            requireActiveWidgets = true
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Background job $jobId failed", t)
            } finally {
                activeJobs.remove(jobId, running)
                if (!stoppedBySystem.get()) {
                    jobFinished(params, false)
                    if (jobId == DashboardWidgetUpdater.CALENDAR_OBSERVER_JOB_ID ||
                        jobId == DashboardWidgetUpdater.CALENDAR_BOUNDARY_JOB_ID ||
                        jobId == DashboardWidgetUpdater.RULE_WINDOW_JOB_ID
                    ) {
                        SharedMainHandler.post {
                            DashboardWidgetUpdater.onJobCompleted(appCtx, jobId)
                        }
                    }
                }
            }
        }
        running = RunningJob(job, stoppedBySystem)
        activeJobs[jobId] = running
        job.start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        val jobId = params?.jobId ?: return false
        val running = activeJobs.remove(jobId) ?: return false
        running.stoppedBySystem.set(true)
        val wasRunning = running.job.isActive
        running.job.cancel()
        return wasRunning
    }

    override fun onDestroy() {
        activeJobs.values.forEach {
            it.stoppedBySystem.set(true)
            it.job.cancel()
        }
        activeJobs.clear()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WeatherRefreshJob"
    }
}
EOF
echo "[OK] Updated widget/WeatherRefreshJobService.kt"

# ---------------------------------------------------------------------------
# 6. widget/DashboardWidgetUpdater.kt — widget ID cache + safe job re-arming
# ---------------------------------------------------------------------------
cat << 'EOF' > "$SRC_DIR/widget/DashboardWidgetUpdater.kt"
package com.anu.dashboardwidget.widget

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.CalendarContract
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.ScreenStateMonitor
import com.anu.dashboardwidget.core.SerializedIoQueue
import com.anu.dashboardwidget.core.SharedMainHandler
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.data.WeatherRepository
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.model.WidgetProfile
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.NotificationHub
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

object DashboardWidgetUpdater {
    private const val TAG = "WidgetUpdater"
    internal const val WEATHER_JOB_ID = 4201
    internal const val CALENDAR_OBSERVER_JOB_ID = 4202
    internal const val CALENDAR_BOUNDARY_JOB_ID = 4203
    internal const val WEATHER_RETRY_JOB_ID = 4204
    internal const val RULE_WINDOW_JOB_ID = 4205
    private const val DEBOUNCE_MS = 140L
    private const val PREVIEW_DEBOUNCE_MS = 1_000L
    private const val MIN_BOUNDARY_DELAY_MS = 5_000L
    private const val WEATHER_RETRY_MIN_DELAY_MS = 15_000L

    private val widgetUpdateQueue = SerializedIoQueue()
    private val debounceScheduled = AtomicBoolean(false)
    private val pendingWidgetRedraw = AtomicBoolean(false)
    private val pendingCalendarRefresh = AtomicBoolean(false)
    private val pendingWeatherRefresh = AtomicBoolean(false)
    private val pendingWeatherForce = AtomicBoolean(false)
    private val pendingRuleWindowRefresh = AtomicBoolean(false)

    @Volatile
    private var appCtxForDebounce: Context? = null
    @Volatile
    private var lastScheduledIntervalMs: Long = -1L
    @Volatile
    private var lastRenderedDateEpochDay: Long = -1L
    @Volatile
    private var lastScheduledBoundaryMs: Long = -1L
    @Volatile
    private var lastScheduledRuleBoundaryMs: Long = -1L
    @Volatile
    private var cachedHasWidgets: Boolean? = null
    @Volatile
    private var cachedWidgetIds: IntArray? = null

    private val debouncedNotifRefresh = Runnable {
        debounceScheduled.set(false)
        val ctx = appCtxForDebounce ?: return@Runnable
        if (!ScreenStateMonitor.isScreenOn(ctx)) {
            pendingWidgetRedraw.set(true)
            return@Runnable
        }
        widgetUpdateQueue.execute {
            updateAllWidgetsImmediate(ctx, notifyListDataChanged = true)
        }
    }

    private val debouncedPreviewRefresh = Runnable {
        val ctx = appCtxForDebounce ?: return@Runnable
        widgetUpdateQueue.execute {
            DashboardWidgetPreviewBuilder.updateDynamicPreview(ctx)
        }
    }

    private fun scheduleDynamicPreviewUpdate(appCtx: Context) {
        appCtxForDebounce = appCtx
        SharedMainHandler.removeCallbacks(debouncedPreviewRefresh)
        SharedMainHandler.postDelayed(debouncedPreviewRefresh, PREVIEW_DEBOUNCE_MS)
    }

    fun getWidgetIds(context: Context, forceQuery: Boolean = false): IntArray {
        if (!forceQuery) {
            cachedWidgetIds?.let { return it.copyOf() }
        }
        val appCtx = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appCtx)
        val ids = mgr.getAppWidgetIds(ComponentName(appCtx, DashboardWidgetProvider::class.java))
        cachedWidgetIds = ids.copyOf()
        cachedHasWidgets = ids.isNotEmpty()
        return ids
    }

    fun hasActiveWidgets(context: Context, forceQuery: Boolean = false): Boolean {
        if (!forceQuery) {
            cachedHasWidgets?.let { return it }
        }
        return getWidgetIds(context.applicationContext, forceQuery = forceQuery).isNotEmpty()
    }

    fun anyWidgetShowsWeather(context: Context): Boolean {
        val appCtx = context.applicationContext
        val persisted = SettingsStore.ensureLoaded(appCtx)
        return persisted.anyWidgetShowsWeather(getWidgetIds(appCtx))
    }

    fun anyWidgetShowsCalendar(context: Context): Boolean {
        val appCtx = context.applicationContext
        val persisted = SettingsStore.ensureLoaded(appCtx)
        return persisted.anyWidgetShowsCalendar(getWidgetIds(appCtx))
    }

    fun anyWidgetShowsNotifications(context: Context): Boolean {
        val appCtx = context.applicationContext
        val ids = getWidgetIds(appCtx)
        if (ids.isEmpty()) return false
        return SettingsStore.ensureLoaded(appCtx).anyWidgetShowsNotifications(ids)
    }

    fun anyWidgetUsesSystemTheme(context: Context): Boolean {
        val appCtx = context.applicationContext
        val persisted = SettingsStore.ensureLoaded(appCtx)
        val ids = getWidgetIds(appCtx)
        if (ids.isEmpty()) return persisted.settings.themeMode == WidgetThemeMode.SYSTEM
        return ids.any { persisted.effectiveSettings(it).themeMode == WidgetThemeMode.SYSTEM }
    }

    fun explicitlyIncludedPackages(context: Context): Set<String> {
        val appCtx = context.applicationContext
        val ids = getWidgetIds(appCtx)
        if (ids.isEmpty()) return emptySet()
        return SettingsStore.ensureLoaded(appCtx).explicitlyIncludedPackages(ids)
    }

    fun onWidgetsDeleted(context: Context, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val appCtx = context.applicationContext
        SettingsStore.removeWidgetProfiles(appCtx, appWidgetIds)
        NotificationHub.clearBatchCache()
        val remaining = getWidgetIds(appCtx, forceQuery = true)
        if (remaining.isEmpty()) {
            onWidgetPresenceChanged(appCtx, hasWidgets = false)
            cancelPeriodicRefresh(appCtx)
        } else {
            schedulePeriodicRefresh(appCtx)
            NotificationHub.refresh()
        }
    }

    fun onWidgetProfileUpdated(
        context: Context,
        appWidgetId: Int,
        prev: WidgetProfile,
        next: WidgetProfile
    ) {
        val appCtx = context.applicationContext
        NotificationHub.clearBatchCache()
        val base = SettingsStore.ensureLoaded(appCtx).settings
        val prevEff = prev.resolveSettings(base)
        val nextEff = next.resolveSettings(base)

        val sectionsChanged = prevEff.showWeatherSection != nextEff.showWeatherSection ||
            prevEff.showCalendarSection != nextEff.showCalendarSection ||
            prevEff.showNotificationsSection != nextEff.showNotificationsSection
        if (sectionsChanged) {
            schedulePeriodicRefresh(appCtx)
        }

        val needsNotifResync = prevEff.showNotificationsSection != nextEff.showNotificationsSection ||
            prev.packageFilterMode != next.packageFilterMode ||
            prev.packageFilter != next.packageFilter
        if (needsNotifResync) {
            NotificationHub.refresh()
        }

        val needsDataReload = (!prevEff.showWeatherSection && nextEff.showWeatherSection) ||
            (!prevEff.showCalendarSection && nextEff.showCalendarSection)
        if (needsDataReload) {
            refreshWeatherAndCalendarAsync(
                context = appCtx,
                forceWeather = false,
                forceWidgetRedraw = true,
                allowWhenScreenOff = true
            )
        }

        if (appWidgetId > 0) {
            widgetUpdateQueue.execute {
                val mgr = AppWidgetManager.getInstance(appCtx)
                DashboardWidgetProvider.updateSingleWidget(appCtx, mgr, appWidgetId)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    @Suppress("DEPRECATION")
                    mgr.notifyAppWidgetViewDataChanged(intArrayOf(appWidgetId), R.id.widget_notifications_list)
                }
            }
        }
    }

    fun syncScreenStateMonitoring(context: Context) {
        val appCtx = context.applicationContext
        if (hasActiveWidgets(appCtx, forceQuery = true)) {
            ScreenStateMonitor.register(
                context = appCtx,
                onScreenOn = { onScreenTurnedOn(appCtx) },
                onScreenOff = { onScreenTurnedOff() }
            )
        } else {
            ScreenStateMonitor.unregister(appCtx)
        }
    }

    fun onWidgetPresenceChanged(context: Context, hasWidgets: Boolean) {
        val appCtx = context.applicationContext
        val prev = cachedHasWidgets
        if (hasWidgets) {
            getWidgetIds(appCtx, forceQuery = true)
            ScreenStateMonitor.register(
                context = appCtx,
                onScreenOn = { onScreenTurnedOn(appCtx) },
                onScreenOff = { onScreenTurnedOff() }
            )
            if (prev == false || (prev == null && NotificationHub.notifications.value.isEmpty())) {
                NotificationHub.refresh()
            }
        } else {
            cachedWidgetIds = IntArray(0)
            cachedHasWidgets = false
            ScreenStateMonitor.unregister(appCtx)
            if (prev != false) {
                clearDeferredFlags()
                NotificationHub.onWidgetsDisabled()
            }
        }
    }

    fun onScreenTurnedOff() {
        if (debounceScheduled.getAndSet(false)) {
            SharedMainHandler.removeCallbacks(debouncedNotifRefresh)
            pendingWidgetRedraw.set(true)
        }
    }

    fun onScreenTurnedOn(context: Context) {
        val appCtx = context.applicationContext
        val activeIds = getWidgetIds(appCtx, forceQuery = true)
        if (activeIds.isEmpty()) {
            clearDeferredFlags()
            return
        }
        val persistedState = SettingsStore.ensureLoaded(appCtx)
        val settings = persistedState.settings
        DashboardSnapshotStore.ensureLoaded(appCtx)
        val todayEpochDay = LocalDate.now().toEpochDay()
        val dateRolledOver = lastRenderedDateEpochDay != -1L && todayEpochDay != lastRenderedDateEpochDay

        val anyCal = persistedState.anyWidgetShowsCalendar(activeIds)
        val anyWeather = persistedState.anyWidgetShowsWeather(activeIds)
        val anyNotif = persistedState.anyWidgetShowsNotifications(activeIds)
        val needCal = (pendingCalendarRefresh.getAndSet(false) || dateRolledOver) && anyCal
        val cachedWeather = DashboardSnapshotStore.currentWeatherSnapshot()
        val staleWeatherMs = settings.weatherUpdateIntervalMinutes.toLong() * 60_000L
        val weatherIsStale = cachedWeather == null || (System.currentTimeMillis() - cachedWeather.fetchedAtMillis) >= staleWeatherMs
        val wantsWeather = (pendingWeatherRefresh.getAndSet(false) || weatherIsStale) && anyWeather
        val canFetchWeather = wantsWeather && WeatherRepository.isNetworkAvailable(appCtx)
        if (wantsWeather && !canFetchWeather) {
            pendingWeatherRefresh.set(true)
            scheduleWeatherRetryIfOffline(appCtx)
        }
        val needWeather = canFetchWeather
        val needWeatherForce = if (canFetchWeather) pendingWeatherForce.getAndSet(false) else false
        val needRuleWindow = pendingRuleWindowRefresh.getAndSet(false) && anyNotif
        val notifHydrating = if (needRuleWindow) {
            NotificationHub.refresh()
            scheduleRuleWindowBoundary(appCtx)
            true
        } else {
            NotificationHub.onScreenTurnedOn()
        }
        val needRedraw = pendingWidgetRedraw.getAndSet(false) || dateRolledOver

        if (needCal || needWeather) {
            if (needRedraw && !notifHydrating && !needCal) {
                updateAllWidgets(appCtx, notifyListDataChanged = true)
            }
            AppCoroutineScopes.io.launch {
                when {
                    needCal && needWeather -> {
                        refreshWeatherAndCalendarSuspended(
                            context = appCtx,
                            forceWeather = needWeatherForce,
                            forceWidgetRedraw = needRedraw && !notifHydrating,
                            requireActiveWidgets = true,
                            includeCalendar = true,
                            allowWhenScreenOff = true
                        )
                    }
                    needCal -> {
                        refreshCalendarOnlySuspended(
                            context = appCtx,
                            forceWidgetRedraw = needRedraw && !notifHydrating,
                            requireActiveWidgets = true,
                            allowWhenScreenOff = true
                        )
                    }
                    else -> {
                        refreshWeatherOnlySuspended(
                            context = appCtx,
                            forceWeather = needWeatherForce,
                            forceWidgetRedraw = false,
                            requireActiveWidgets = true,
                            allowWhenScreenOff = true
                        )
                    }
                }
            }
        } else if (needRedraw && !notifHydrating) {
            updateAllWidgets(appCtx, notifyListDataChanged = true)
        }
    }

    fun requestNotificationsRefresh(context: Context) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx)) return
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingWidgetRedraw.set(true)
            if (debounceScheduled.getAndSet(false)) {
                SharedMainHandler.removeCallbacks(debouncedNotifRefresh)
            }
            return
        }
        appCtxForDebounce = appCtx
        SharedMainHandler.removeCallbacks(debouncedNotifRefresh)
        debounceScheduled.set(true)
        SharedMainHandler.postDelayed(debouncedNotifRefresh, DEBOUNCE_MS)
    }

    fun onSettingsUpdated(
        context: Context,
        prev: DashboardSettings,
        next: DashboardSettings,
        debounceWidgetRedraw: Boolean = true
    ) {
        val appCtx = context.applicationContext
        val hasWidgets = hasActiveWidgets(appCtx)
        val needsWeatherForce = prev.useFahrenheit != next.useFahrenheit ||
            prev.weatherProvider != next.weatherProvider ||
            prev.manualLocation != next.manualLocation ||
            prev.googleWeatherApiKey != next.googleWeatherApiKey ||
            prev.openWeatherApiKey != next.openWeatherApiKey
        val needsDataReload = (!prev.showWeatherSection && next.showWeatherSection) ||
            (!prev.showCalendarSection && next.showCalendarSection) ||
            (next.showCalendarSection && next.calendarEventCount > prev.calendarEventCount)
        val needsJobReschedule = prev.showWeatherSection != next.showWeatherSection ||
            prev.showCalendarSection != next.showCalendarSection ||
            prev.showNotificationsSection != next.showNotificationsSection ||
            prev.notificationRulesEnabled != next.notificationRulesEnabled ||
            prev.weatherUpdateIntervalMinutes != next.weatherUpdateIntervalMinutes
        val needsNotifResync = prev.hideOngoingNotifications != next.hideOngoingNotifications ||
            prev.showNotificationsSection != next.showNotificationsSection ||
            prev.showNotificationActionIcons != next.showNotificationActionIcons ||
            prev.showCustomContentViews != next.showCustomContentViews ||
            prev.notificationRulesEnabled != next.notificationRulesEnabled ||
            prev.notificationHistoryEnabled != next.notificationHistoryEnabled

        NotificationHub.clearBatchCache()
        if (needsJobReschedule) schedulePeriodicRefresh(appCtx)
        if (prev.notificationHistoryRetentionDays != next.notificationHistoryRetentionDays) {
            NotificationHistoryStore.pruneOlderThanDays(appCtx, next.notificationHistoryRetentionDays)
        }
        if (needsNotifResync) NotificationHub.refresh()
        if (needsWeatherForce) {
            refreshWeatherAndCalendarAsync(
                context = appCtx,
                forceWeather = true,
                forceWidgetRedraw = hasWidgets,
                allowWhenScreenOff = true
            )
        } else if (needsDataReload && hasWidgets) {
            refreshWeatherAndCalendarAsync(
                context = appCtx,
                forceWeather = false,
                forceWidgetRedraw = true,
                allowWhenScreenOff = true
            )
        }

        scheduleDynamicPreviewUpdate(appCtx)

        if (!hasWidgets) return
        if (debounceWidgetRedraw) {
            requestNotificationsRefresh(appCtx)
        } else {
            updateAllWidgets(appCtx, notifyListDataChanged = true)
        }
    }

    fun updateWidgetsAsync(context: Context, appWidgetIds: IntArray, notifyListDataChanged: Boolean = true) {
        if (appWidgetIds.isEmpty()) return
        val appCtx = context.applicationContext
        val idsCopy = appWidgetIds.distinct().toIntArray()
        widgetUpdateQueue.execute {
            updateWidgetsImmediate(appCtx, idsCopy, notifyListDataChanged)
        }
    }

    suspend fun updateWidgetsSuspended(context: Context, appWidgetIds: IntArray, notifyListDataChanged: Boolean = true) {
        if (appWidgetIds.isEmpty()) return
        val appCtx = context.applicationContext
        val idsCopy = appWidgetIds.distinct().toIntArray()
        widgetUpdateQueue.executeAndAwait {
            updateWidgetsImmediate(appCtx, idsCopy, notifyListDataChanged)
        }
    }

    private fun updateWidgetsImmediate(appCtx: Context, ids: IntArray, notifyListDataChanged: Boolean) {
        val currentCached = cachedWidgetIds
        if (currentCached == null || ids.any { it !in currentCached }) {
            getWidgetIds(appCtx, forceQuery = true)
        }
        val mgr = AppWidgetManager.getInstance(appCtx)
        ids.forEach { id ->
            DashboardWidgetProvider.updateSingleWidget(appCtx, mgr, id)
        }
        if (notifyListDataChanged && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_notifications_list)
        }
    }

    fun updateAllWidgets(context: Context, notifyListDataChanged: Boolean = true) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx)) return
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingWidgetRedraw.set(true)
            return
        }
        widgetUpdateQueue.execute {
            updateAllWidgetsImmediate(appCtx, notifyListDataChanged)
        }
    }

    private suspend fun updateAllWidgetsSuspended(appCtx: Context, notifyListDataChanged: Boolean = true) {
        if (!hasActiveWidgets(appCtx)) return
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingWidgetRedraw.set(true)
            return
        }
        widgetUpdateQueue.executeAndAwait {
            updateAllWidgetsImmediate(appCtx, notifyListDataChanged)
        }
    }

    private fun updateAllWidgetsImmediate(appCtx: Context, notifyListDataChanged: Boolean) {
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingWidgetRedraw.set(true)
            return
        }
        val mgr = AppWidgetManager.getInstance(appCtx)
        val ids = getWidgetIds(appCtx, forceQuery = true)
        if (ids.isEmpty()) return
        pendingWidgetRedraw.set(false)
        lastRenderedDateEpochDay = LocalDate.now().toEpochDay()
        ids.forEach { id ->
            DashboardWidgetProvider.updateSingleWidget(appCtx, mgr, id)
        }
        if (notifyListDataChanged && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_notifications_list)
        }
    }

    suspend fun refreshCalendarOnlySuspended(
        context: Context,
        forceWidgetRedraw: Boolean = false,
        requireActiveWidgets: Boolean = true,
        allowWhenScreenOff: Boolean = false,
        rescheduleJobs: Boolean = true
    ) {
        val appCtx = context.applicationContext
        if (requireActiveWidgets && !hasActiveWidgets(appCtx, forceQuery = true)) {
            cancelPeriodicRefresh(appCtx)
            return
        }
        val settings = SettingsStore.ensureLoaded(appCtx).settings
        if (!anyWidgetShowsCalendar(appCtx)) {
            cancelCalendarJobs(appCtx)
            return
        }
        if (!allowWhenScreenOff && !ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingCalendarRefresh.set(true)
            if (forceWidgetRedraw) pendingWidgetRedraw.set(true)
            return
        }
        DashboardSnapshotStore.ensureLoaded(appCtx)

        val todayEpochDay = LocalDate.now().toEpochDay()
        var needsRedraw = forceWidgetRedraw || (todayEpochDay != lastRenderedDateEpochDay)

        val prevEvents = DashboardSnapshotStore.events.value
        val events = CalendarRepository.loadUpcomingEvents(appCtx, limit = settings.calendarEventCount)
        if (events != prevEvents) {
            DashboardSnapshotStore.setEvents(appCtx, events)
            needsRedraw = true
        }

        if (rescheduleJobs) {
            scheduleCalendarObserverJob(appCtx, settings)
            scheduleCalendarBoundaryJob(appCtx, settings, events)
        }

        if (needsRedraw) {
            updateAllWidgetsSuspended(appCtx, notifyListDataChanged = true)
        }
    }

    suspend fun refreshWeatherOnlySuspended(
        context: Context,
        forceWeather: Boolean = false,
        forceWidgetRedraw: Boolean = false,
        requireActiveWidgets: Boolean = true,
        allowWhenScreenOff: Boolean = false
    ) {
        val appCtx = context.applicationContext
        if (requireActiveWidgets && !hasActiveWidgets(appCtx, forceQuery = true)) {
            cancelPeriodicRefresh(appCtx)
            return
        }
        val settings = SettingsStore.ensureLoaded(appCtx).settings
        if (!anyWidgetShowsWeather(appCtx)) {
            cancelWeatherJobs(appCtx)
            return
        }
        if (!allowWhenScreenOff && !ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingWeatherRefresh.set(true)
            if (forceWeather) pendingWeatherForce.set(true)
            if (forceWidgetRedraw) pendingWidgetRedraw.set(true)
            return
        }
        DashboardSnapshotStore.ensureLoaded(appCtx)

        val prev = DashboardSnapshotStore.currentWeatherSnapshot()
        val staleMs = settings.weatherUpdateIntervalMinutes.toLong() * 60_000L
        val isStale = prev == null || (System.currentTimeMillis() - prev.fetchedAtMillis) >= staleMs
        var needsRedraw = forceWidgetRedraw

        if (forceWeather || isStale) {
            val state = WeatherRepository.fetchCurrentWeather(appCtx, settings)
            needsRedraw = true
            handleWeatherRetryScheduling(appCtx, state)
        }
        if (needsRedraw && hasActiveWidgets(appCtx)) {
            updateAllWidgetsSuspended(appCtx, notifyListDataChanged = true)
        }
    }

    suspend fun refreshWeatherAndCalendarSuspended(
        context: Context,
        forceWeather: Boolean = false,
        forceWidgetRedraw: Boolean = true,
        requireActiveWidgets: Boolean = false,
        includeCalendar: Boolean = true,
        allowWhenScreenOff: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val activeIds = getWidgetIds(appCtx, forceQuery = requireActiveWidgets)
        val hasWidgets = activeIds.isNotEmpty()
        if (requireActiveWidgets && !hasWidgets) {
            cancelPeriodicRefresh(appCtx)
            return
        }
        val persisted = SettingsStore.ensureLoaded(appCtx)
        val settings = persisted.settings
        val wantsCalendar = if (hasWidgets) persisted.anyWidgetShowsCalendar(activeIds) else settings.showCalendarSection
        val wantsWeather = if (hasWidgets) persisted.anyWidgetShowsWeather(activeIds) else settings.showWeatherSection
        if (requireActiveWidgets && !allowWhenScreenOff && !ScreenStateMonitor.isScreenOn(appCtx)) {
            if (includeCalendar && wantsCalendar) pendingCalendarRefresh.set(true)
            if (wantsWeather) {
                pendingWeatherRefresh.set(true)
                if (forceWeather) pendingWeatherForce.set(true)
            }
            if (forceWidgetRedraw) pendingWidgetRedraw.set(true)
            return
        }
        DashboardSnapshotStore.ensureLoaded(appCtx)

        val todayEpochDay = LocalDate.now().toEpochDay()
        var needsRedraw = forceWidgetRedraw || (hasWidgets && todayEpochDay != lastRenderedDateEpochDay)

        if (includeCalendar && wantsCalendar) {
            val prevEvents = DashboardSnapshotStore.events.value
            val events = CalendarRepository.loadUpcomingEvents(appCtx, limit = settings.calendarEventCount)
            if (events != prevEvents) {
                DashboardSnapshotStore.setEvents(appCtx, events)
                needsRedraw = true
            }
            if (hasWidgets) {
                scheduleCalendarObserverJob(appCtx, settings)
                scheduleCalendarBoundaryJob(appCtx, settings, events)
            }
        }

        if (wantsWeather) {
            val prev = DashboardSnapshotStore.currentWeatherSnapshot()
            val staleMs = settings.weatherUpdateIntervalMinutes.toLong() * 60_000L
            val isStale = prev == null || (System.currentTimeMillis() - prev.fetchedAtMillis) >= staleMs
            if (forceWeather || isStale) {
                val state = WeatherRepository.fetchCurrentWeather(appCtx, settings)
                needsRedraw = true
                if (hasWidgets) {
                    handleWeatherRetryScheduling(appCtx, state)
                }
            }
        }
        if (needsRedraw && hasWidgets) {
            updateAllWidgetsSuspended(appCtx, notifyListDataChanged = true)
        }
    }

    fun refreshWeatherAndCalendarAsync(
        context: Context,
        forceWeather: Boolean = false,
        forceWidgetRedraw: Boolean = true,
        requireActiveWidgets: Boolean = false,
        includeCalendar: Boolean = true,
        allowWhenScreenOff: Boolean = false
    ) {
        val appCtx = context.applicationContext
        AppCoroutineScopes.io.launch {
            refreshWeatherAndCalendarSuspended(
                context = appCtx,
                forceWeather = forceWeather,
                forceWidgetRedraw = forceWidgetRedraw,
                requireActiveWidgets = requireActiveWidgets,
                includeCalendar = includeCalendar,
                allowWhenScreenOff = allowWhenScreenOff
            )
        }
    }

    fun schedulePeriodicRefresh(context: Context) {
        val appCtx = context.applicationContext
        val ids = getWidgetIds(appCtx, forceQuery = true)
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        val persisted = SettingsStore.ensureLoaded(appCtx)
        val settings = persisted.settings

        if (ids.isEmpty()) {
            cancelPeriodicRefresh(appCtx)
            return
        }

        // 1. Weather periodic job — ONLY when at least one widget shows Weather
        if (persisted.anyWidgetShowsWeather(ids)) {
            val intervalMs = (settings.weatherUpdateIntervalMinutes.coerceAtLeast(15).toLong()) * 60_000L
            val existing = scheduler.getPendingJob(WEATHER_JOB_ID)
            val flexMs = (intervalMs / 5L).coerceIn(5L * 60_000L, intervalMs)
            if (existing == null || lastScheduledIntervalMs != intervalMs || existing.intervalMillis != intervalMs) {
                val info = JobInfo.Builder(
                    WEATHER_JOB_ID,
                    ComponentName(appCtx, WeatherRefreshJobService::class.java)
                )
                    .setPeriodic(intervalMs, flexMs)
                    .setPersisted(true)
                    .setRequiresBatteryNotLow(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build()
                val result = scheduler.schedule(info)
                if (result == JobScheduler.RESULT_SUCCESS) {
                    lastScheduledIntervalMs = intervalMs
                }
                AppLogger.d(TAG, "Scheduled periodic weather refresh (${settings.weatherUpdateIntervalMinutes}m): result=$result")
            }
        } else {
            cancelWeatherJobs(appCtx)
        }

        // 2. Event-driven Calendar observer + exact event/midnight boundary job
        if (persisted.anyWidgetShowsCalendar(ids)) {
            scheduleCalendarObserverJob(appCtx, settings)
            scheduleCalendarBoundaryJob(appCtx, settings, DashboardSnapshotStore.events.value)
        } else {
            cancelCalendarJobs(appCtx)
        }

        // 3. Event-driven Notification Rule time-window boundary job (zero polling)
        scheduleRuleWindowBoundary(appCtx)
    }

    internal fun onJobCompleted(context: Context, jobId: Int) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx)) return
        val settings = SettingsStore.ensureLoaded(appCtx).settings
        when (jobId) {
            CALENDAR_OBSERVER_JOB_ID -> {
                scheduleCalendarObserverJob(appCtx, settings, force = true)
                scheduleCalendarBoundaryJob(appCtx, settings, DashboardSnapshotStore.events.value, force = false)
            }
            CALENDAR_BOUNDARY_JOB_ID -> {
                scheduleCalendarObserverJob(appCtx, settings, force = false)
                scheduleCalendarBoundaryJob(appCtx, settings, DashboardSnapshotStore.events.value, force = true)
            }
            RULE_WINDOW_JOB_ID -> {
                scheduleRuleWindowBoundary(appCtx, force = true)
            }
        }
    }

    fun scheduleRuleWindowBoundary(context: Context, force: Boolean = false) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        val persisted = SettingsStore.ensureLoaded(appCtx)
        if (!anyWidgetShowsNotifications(appCtx) || !persisted.settings.notificationRulesEnabled) {
            cancelRuleWindowJob(appCtx)
            return
        }
        val nowMs = System.currentTimeMillis()
        val targetMs = NotificationRuleEngine.computeNextTimeWindowBoundaryMillis(persisted.notificationRules, nowMs)
        if (targetMs == null) {
            cancelRuleWindowJob(appCtx)
            return
        }
        val existing = scheduler.getPendingJob(RULE_WINDOW_JOB_ID)
        if (!force && existing != null && abs(lastScheduledRuleBoundaryMs - targetMs) < 5_000L) return

        val delayMs = (targetMs - nowMs).coerceAtLeast(MIN_BOUNDARY_DELAY_MS)
        val info = JobInfo.Builder(
            RULE_WINDOW_JOB_ID,
            ComponentName(appCtx, WeatherRefreshJobService::class.java)
        )
            .setMinimumLatency(delayMs)
            .setOverrideDeadline(delayMs + 60_000L)
            .build()
        if (scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS) {
            lastScheduledRuleBoundaryMs = targetMs
        }
    }

    fun onRuleWindowBoundaryTriggered(context: Context, rescheduleBoundary: Boolean = true) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx, forceQuery = true)) {
            cancelPeriodicRefresh(appCtx)
            return
        }
        if (!anyWidgetShowsNotifications(appCtx)) {
            cancelRuleWindowJob(appCtx)
            return
        }
        if (rescheduleBoundary) {
            scheduleRuleWindowBoundary(appCtx)
        }
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingRuleWindowRefresh.set(true)
            pendingWidgetRedraw.set(true)
            return
        }
        NotificationHub.refresh()
    }

    internal fun scheduleCalendarObserverJob(
        context: Context,
        settings: DashboardSettings,
        force: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        if (!hasActiveWidgets(appCtx) || !anyWidgetShowsCalendar(appCtx) || !CalendarRepository.hasCalendarPermission(appCtx)) {
            scheduler.cancel(CALENDAR_OBSERVER_JOB_ID)
            return
        }
        if (!force && scheduler.getPendingJob(CALENDAR_OBSERVER_JOB_ID) != null) return
        val info = JobInfo.Builder(
            CALENDAR_OBSERVER_JOB_ID,
            ComponentName(appCtx, WeatherRefreshJobService::class.java)
        )
            .addTriggerContentUri(
                JobInfo.TriggerContentUri(
                    CalendarContract.CONTENT_URI,
                    JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
                )
            )
            .setTriggerContentUpdateDelay(1_500L)
            .setTriggerContentMaxDelay(10_000L)
            .build()
        scheduler.schedule(info)
    }

    private fun scheduleCalendarBoundaryJob(
        context: Context,
        settings: DashboardSettings,
        events: List<UpcomingCalendarEvent>,
        force: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        if (!hasActiveWidgets(appCtx) || !anyWidgetShowsCalendar(appCtx)) {
            scheduler.cancel(CALENDAR_BOUNDARY_JOB_ID)
            lastScheduledBoundaryMs = -1L
            return
        }
        val nowMs = System.currentTimeMillis()
        val targetMs = CalendarRepository.computeNextBoundaryMillis(events, nowMs)
        val existing = scheduler.getPendingJob(CALENDAR_BOUNDARY_JOB_ID)
        if (!force && existing != null && abs(lastScheduledBoundaryMs - targetMs) < 5_000L) return

        val delayMs = (targetMs - nowMs).coerceAtLeast(MIN_BOUNDARY_DELAY_MS)
        val info = JobInfo.Builder(
            CALENDAR_BOUNDARY_JOB_ID,
            ComponentName(appCtx, WeatherRefreshJobService::class.java)
        )
            .setMinimumLatency(delayMs)
            .setOverrideDeadline(delayMs + 60_000L)
            .build()
        if (scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS) {
            lastScheduledBoundaryMs = targetMs
        }
    }

    private fun scheduleWeatherRetryIfOffline(context: Context) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(WEATHER_RETRY_JOB_ID) != null) return
        val info = JobInfo.Builder(
            WEATHER_RETRY_JOB_ID,
            ComponentName(appCtx, WeatherRefreshJobService::class.java)
        )
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(WEATHER_RETRY_MIN_DELAY_MS)
            .build()
        scheduler.schedule(info)
    }

    private fun handleWeatherRetryScheduling(context: Context, state: WeatherUiState) {
        val scheduler = context.applicationContext.getSystemService(JobScheduler::class.java) ?: return
        if (state is WeatherUiState.Loaded) {
            scheduler.cancel(WEATHER_RETRY_JOB_ID)
            return
        }
        if (state is WeatherUiState.Error && !WeatherRepository.isNetworkAvailable(context)) {
            scheduleWeatherRetryIfOffline(context)
        }
    }

    private fun cancelWeatherJobs(context: Context) {
        lastScheduledIntervalMs = -1L
        context.applicationContext.getSystemService(JobScheduler::class.java)?.let { s ->
            s.cancel(WEATHER_JOB_ID)
            s.cancel(WEATHER_RETRY_JOB_ID)
        }
    }

    private fun cancelCalendarJobs(context: Context) {
        lastScheduledBoundaryMs = -1L
        context.applicationContext.getSystemService(JobScheduler::class.java)?.let { s ->
            s.cancel(CALENDAR_OBSERVER_JOB_ID)
            s.cancel(CALENDAR_BOUNDARY_JOB_ID)
        }
    }

    private fun cancelRuleWindowJob(context: Context) {
        lastScheduledRuleBoundaryMs = -1L
        context.applicationContext.getSystemService(JobScheduler::class.java)?.cancel(RULE_WINDOW_JOB_ID)
    }

    private fun clearDeferredFlags() {
        debounceScheduled.set(false)
        pendingWidgetRedraw.set(false)
        pendingCalendarRefresh.set(false)
        pendingWeatherRefresh.set(false)
        pendingWeatherForce.set(false)
        pendingRuleWindowRefresh.set(false)
    }

    fun cancelPeriodicRefresh(context: Context) {
        ScreenStateMonitor.unregister(context)
        SharedMainHandler.removeCallbacks(debouncedNotifRefresh)
        SharedMainHandler.removeCallbacks(debouncedPreviewRefresh)
        appCtxForDebounce = null
        clearDeferredFlags()
        cancelWeatherJobs(context)
        cancelCalendarJobs(context)
        cancelRuleWindowJob(context)
    }
}
EOF
echo "[OK] Updated widget/DashboardWidgetUpdater.kt"

# ---------------------------------------------------------------------------
# 7. Targeted idempotent updates via awk (no python/git dependency)
# ---------------------------------------------------------------------------

# 7a. service/NotificationHub.kt — add onLocaleChanged()
HUB_FILE="$SRC_DIR/service/NotificationHub.kt"
if ! grep -q "fun onLocaleChanged" "$HUB_FILE"; then
    awk '
    /internal fun onScreenTurnedOn\(\): Boolean =/ {
        print "    internal fun onLocaleChanged() {"
        print "        activeService?.evictAppLabelCache()"
        print "    }"
        print ""
    }
    { print }
    ' "$HUB_FILE" > "$HUB_FILE.tmp" && mv "$HUB_FILE.tmp" "$HUB_FILE"
fi
grep -q "fun onLocaleChanged" "$HUB_FILE" && echo "[OK] Updated service/NotificationHub.kt"

# 7b. data/WeatherRepository.kt — ensureLoaded before snapshot read + apply() for geo cache
WEATHER_FILE="$SRC_DIR/data/WeatherRepository.kt"
if ! grep -q "DashboardSnapshotStore.ensureLoaded(appCtx)" "$WEATHER_FILE"; then
    awk '
    /val previous = DashboardSnapshotStore\.currentWeatherSnapshot\(\)/ {
        print "            DashboardSnapshotStore.ensureLoaded(appCtx)"
    }
    { print }
    ' "$WEATHER_FILE" > "$WEATHER_FILE.tmp" && mv "$WEATHER_FILE.tmp" "$WEATHER_FILE"
fi
awk '
/\.putString\(KEY_QUERY, query\.lowercase\(Locale\.ROOT\)\)/ { in_geo=1 }
in_geo && /\.commit\(\)/ { sub(/\.commit\(\)/, ".apply()"); in_geo=0 }
{ print }
' "$WEATHER_FILE" > "$WEATHER_FILE.tmp" && mv "$WEATHER_FILE.tmp" "$WEATHER_FILE"
grep -q "DashboardSnapshotStore.ensureLoaded(appCtx)" "$WEATHER_FILE" && echo "[OK] Updated data/WeatherRepository.kt"

# 7c. service/DashboardNotificationListenerService.kt — locale cache eviction,
#     epoch-based disconnect cleanup (no Service ref capture), trim pruning
LISTENER_FILE="$SRC_DIR/service/DashboardNotificationListenerService.kt"

if ! grep -q "fun evictAppLabelCache" "$LISTENER_FILE"; then
    awk '
    /private fun evictCaches\(\)/ {
        print "    internal fun evictAppLabelCache() {"
        print "        synchronized(cacheLock) {"
        print "            appLabelCache.evictAll()"
        print "        }"
        print "    }"
        print ""
    }
    { print }
    ' "$LISTENER_FILE" > "$LISTENER_FILE.tmp" && mv "$LISTENER_FILE.tmp" "$LISTENER_FILE"
fi

if ! grep -q "val disconnectEpoch = connectionEpoch.get()" "$LISTENER_FILE"; then
    awk '
    /override fun onListenerConnected\(\)/ { in_conn=1 }
    in_conn && /isConnected = true/ {
        print
        print "        connectionEpoch.incrementAndGet()"
        in_conn=0
        next
    }
    /override fun onListenerDisconnected\(\)/ { in_disc=1 }
    in_disc && /val metaToClear = activeMetaByKey/ {
        print "        val disconnectEpoch = connectionEpoch.get()"
        print "        val epochRef = connectionEpoch"
    }
    in_disc && /if \(!isConnected\)/ {
        sub(/if \(!isConnected\)/, "if (epochRef.get() == disconnectEpoch)")
        in_disc=0
    }
    /override fun onTrimMemory\(level: Int\)/ { in_trim=1 }
    in_trim && /evictCaches\(\)/ {
        print
        print "            pruneExpiredPendingCancels()"
        print "            val now = System.currentTimeMillis()"
        print "            processedFingerprints.entries.removeIf { now >= it.value }"
        in_trim=0
        next
    }
    { print }
    ' "$LISTENER_FILE" > "$LISTENER_FILE.tmp" && mv "$LISTENER_FILE.tmp" "$LISTENER_FILE"
fi
grep -q "fun evictAppLabelCache" "$LISTENER_FILE" && echo "[OK] Updated service/DashboardNotificationListenerService.kt"

echo ""
echo "All audit fixes applied cleanly!"
echo "Backup saved to: $BACKUP_DIR"
