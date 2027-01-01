package com.anu.dashboardwidget.data

import android.content.Context
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.AtomicJsonFileStore
import com.anu.dashboardwidget.core.CoalescingDiskWriter
import com.anu.dashboardwidget.model.DashboardPersistedState
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.WidgetProfile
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
                    notificationRules = decoded.notificationRules
                        .map { it.sanitized() }
                        .distinctBy { it.id }
                        .take(200),
                    widgetProfiles = sanitizeProfiles(decoded.widgetProfiles)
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
            if (next == prev) return prev to next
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
                id = rule.id.ifBlank { UUID.randomUUID().toString() }
            ).sanitized()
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
            var changed = false
            val nextRules = _state.value.notificationRules.map {
                if (it.id == ruleId && it.enabled != enabled) {
                    changed = true
                    it.copy(enabled = enabled)
                } else {
                    it
                }
            }
            if (!changed) return
            val next = _state.value.copy(notificationRules = nextRules)
            _state.value = next
            writer.enqueue(appCtx to next, debounceMs = 100L)
        }
    }

    fun deleteRule(context: Context, ruleId: String) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            val currentRules = _state.value.notificationRules
            val nextRules = currentRules.filterNot { it.id == ruleId }
            if (nextRules.size == currentRules.size) return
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
                    r.copy(id = r.id.ifBlank { UUID.randomUUID().toString() }).sanitized()
                }
                .distinctBy { it.id }
                .take(200),
            widgetProfiles = sanitizeProfiles(state.widgetProfiles)
        )
        synchronized(lock) {
            loaded = true
            _state.value = clean
            writer.enqueue(appCtx to clean, debounceMs = 0L)
        }
    }

    fun profileFor(context: Context, appWidgetId: Int): WidgetProfile =
        ensureLoaded(context).profileFor(appWidgetId)

    fun effectiveSettings(context: Context, appWidgetId: Int): DashboardSettings =
        ensureLoaded(context).effectiveSettings(appWidgetId)

    fun updateWidgetProfile(
        context: Context,
        appWidgetId: Int,
        transform: WidgetProfile.() -> WidgetProfile
    ): Pair<WidgetProfile, WidgetProfile> {
        if (appWidgetId <= 0) return WidgetProfile() to WidgetProfile()
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            val key = appWidgetId.toString()
            val prev = _state.value.widgetProfiles[key] ?: WidgetProfile()
            val next = prev.transform().sanitized()
            val updatedMap = LinkedHashMap(_state.value.widgetProfiles)
            if (next.isCustomized) {
                updatedMap[key] = next
            } else {
                updatedMap.remove(key)
            }
            val updated = _state.value.copy(widgetProfiles = updatedMap)
            _state.value = updated
            writer.enqueue(appCtx to updated, debounceMs = 100L)
            return prev to next
        }
    }

    fun resetWidgetProfile(context: Context, appWidgetId: Int): WidgetProfile {
        val (prev, _) = updateWidgetProfile(context, appWidgetId) { WidgetProfile() }
        return prev
    }

    fun removeWidgetProfiles(context: Context, appWidgetIds: IntArray): Boolean {
        if (appWidgetIds.isEmpty()) return false
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            val current = _state.value.widgetProfiles
            if (current.isEmpty()) return false
            val updatedMap = LinkedHashMap(current)
            var removedAny = false
            for (id in appWidgetIds) {
                if (updatedMap.remove(id.toString()) != null) {
                    removedAny = true
                }
            }
            if (!removedAny) return false
            val updated = _state.value.copy(widgetProfiles = updatedMap)
            _state.value = updated
            writer.enqueue(appCtx to updated, debounceMs = 0L)
            return true
        }
    }

    private fun sanitizeProfiles(raw: Map<String, WidgetProfile>): Map<String, WidgetProfile> {
        if (raw.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, WidgetProfile>()
        for ((k, v) in raw) {
            val id = k.trim().toIntOrNull() ?: continue
            if (id <= 0) continue
            val clean = v.sanitized()
            if (clean.isCustomized) {
                out[id.toString()] = clean
            }
            if (out.size >= 64) break
        }
        return out
    }
}
