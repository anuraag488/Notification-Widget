package com.anu.dashboardwidget.data

import android.content.Context
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.AtomicJsonFileStore
import com.anu.dashboardwidget.core.CoalescingDiskWriter
import com.anu.dashboardwidget.model.DashboardPersistedState
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID

object SettingsStore {
    private const val TAG = "SettingsStore"
    private const val FILE_NAME = "dashboard_settings.json"
    private const val BACKUP_NAME = "dashboard_settings.json.bak"
    private const val TEMP_NAME = "dashboard_settings.json.tmp"

    private val lock = Any()
    @Volatile
    private var loaded = false

    private val _state = MutableStateFlow(DashboardPersistedState())
    val stateFlow: StateFlow<DashboardPersistedState> = _state.asStateFlow()

    private val writer = CoalescingDiskWriter<Pair<Context, DashboardPersistedState>>(
        onWrite = { (appCtx, state) ->
            val payload = AppJson.encodeToString(state)
            AtomicJsonFileStore.writeAtomicUtf8(
                targetFile = File(appCtx.filesDir, FILE_NAME),
                tempFile = File(appCtx.filesDir, TEMP_NAME),
                payload = payload,
                backupFile = File(appCtx.filesDir, BACKUP_NAME)
            )
        },
        onError = { err -> AppLogger.e(TAG, "Failed to persist dashboard settings", err) }
    )

    fun ensureLoaded(context: Context): DashboardPersistedState {
        if (loaded) return _state.value
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (loaded) return _state.value
            val parsed = AtomicJsonFileStore.readParsedWithBackup(
                primaryFile = File(appCtx.filesDir, FILE_NAME),
                backupFile = File(appCtx.filesDir, BACKUP_NAME),
                onPrimaryError = { AppLogger.w(TAG, "Primary settings corrupted; trying backup", it) },
                onBackupError = { AppLogger.w(TAG, "Backup settings unreadable; using defaults", it) }
            ) { raw ->
                val decoded = AppJson.decodeFromString<DashboardPersistedState>(raw)
                decoded.copy(
                    settings = decoded.settings.sanitized(),
                    notificationRules = decoded.notificationRules.take(200)
                )
            } ?: DashboardPersistedState()
            _state.value = parsed
            loaded = true
            return parsed
        }
    }

    fun updateSettings(
        context: Context,
        transform: DashboardSettings.() -> DashboardSettings
    ): Pair<DashboardSettings, DashboardSettings> {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            val prev = _state.value.settings
            val next = prev.transform().sanitized()
            val updated = _state.value.copy(settings = next)
            _state.value = updated
            writer.enqueue(appCtx to updated, debounceMs = 150L)
            return prev to next
        }
    }

    fun updateAndNotify(
        context: Context,
        debounceWidgetRedraw: Boolean = true,
        transform: DashboardSettings.() -> DashboardSettings
    ) {
        val appCtx = context.applicationContext
        val (prev, next) = updateSettings(appCtx, transform)
        DashboardWidgetUpdater.onSettingsUpdated(
            context = appCtx,
            prev = prev,
            next = next,
            debounceWidgetRedraw = debounceWidgetRedraw
        )
    }

    fun upsertRule(context: Context, rule: NotificationRule) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            val clean = rule.copy(
                id = rule.id.ifBlank { UUID.randomUUID().toString() },
                name = rule.name.trim().ifBlank { "Rule" }
            )
            val existing = _state.value.notificationRules.toMutableList()
            val idx = existing.indexOfFirst { it.id == clean.id }
            if (idx >= 0) existing[idx] = clean else existing.add(0, clean)
            val next = _state.value.copy(notificationRules = existing.take(200))
            _state.value = next
            writer.enqueue(appCtx to next, debounceMs = 100L)
        }
    }

    fun toggleRule(context: Context, ruleId: String, enabled: Boolean) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            val nextRules = _state.value.notificationRules.map {
                if (it.id == ruleId) it.copy(enabled = enabled) else it
            }
            val next = _state.value.copy(notificationRules = nextRules)
            _state.value = next
            writer.enqueue(appCtx to next, debounceMs = 100L)
        }
    }

    fun deleteRule(context: Context, ruleId: String) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            val nextRules = _state.value.notificationRules.filterNot { it.id == ruleId }
            val next = _state.value.copy(notificationRules = nextRules)
            _state.value = next
            writer.enqueue(appCtx to next, debounceMs = 100L)
        }
    }

    fun replaceAll(context: Context, state: DashboardPersistedState) {
        val appCtx = context.applicationContext
        val clean = DashboardPersistedState(
            settings = state.settings.sanitized(),
            notificationRules = state.notificationRules
                .map { r ->
                    r.copy(
                        id = r.id.ifBlank { UUID.randomUUID().toString() },
                        name = r.name.trim().ifBlank { "Rule" }
                    )
                }
                .distinctBy { it.id }
                .take(200)
        )
        synchronized(lock) {
            loaded = true
            _state.value = clean
            writer.enqueue(appCtx to clean, debounceMs = 0L)
        }
    }
}
