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
