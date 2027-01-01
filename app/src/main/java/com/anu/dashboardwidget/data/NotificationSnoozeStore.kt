package com.anu.dashboardwidget.data

import android.content.Context
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.core.CoalescingDiskWriter
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.SnoozedNotificationEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

object NotificationSnoozeStore {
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
                .apply()
        }
    )

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (loaded) return
            val raw = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_JSON, null)
            val now = System.currentTimeMillis()
            val parsed = if (raw != null) {
                runCatching {
                    AppJson.decodeFromString<List<SnoozedNotificationEntry>>(raw)
                        .filter { it.key.isNotBlank() && it.wakeAtMillis > now }
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            _entries.value = parsed
            loaded = true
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
        HistoryAppIconCache.cacheForPackageAsync(appCtx, item.packageName, item.appIconBitmap)
    }

    fun removeKey(key: String, context: Context) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        var updated: List<SnoozedNotificationEntry>? = null
        synchronized(lock) {
            val next = _entries.value.filterNot { it.key == key }
            if (next.size != _entries.value.size) {
                _entries.value = next
                writer.enqueue(appCtx to next)
                updated = next
            }
        }
        updated?.let { pruneUnusedIcons(appCtx, it) }
    }

    fun pruneExpiredOrReappeared(activeKeys: Set<String>, context: Context) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        val now = System.currentTimeMillis()
        var updated: List<SnoozedNotificationEntry>? = null
        synchronized(lock) {
            val current = _entries.value
            val next = current.filterNot { it.wakeAtMillis <= now || it.key in activeKeys }
            if (next.size != current.size) {
                _entries.value = next
                writer.enqueue(appCtx to next)
                updated = next
            }
        }
        updated?.let { pruneUnusedIcons(appCtx, it) }
    }

    private fun pruneUnusedIcons(appCtx: Context, retainedSnoozed: List<SnoozedNotificationEntry>) {
        val activePkgs = HashSet<String>(retainedSnoozed.size + 16)
        retainedSnoozed.forEach { if (it.packageName.isNotBlank()) activePkgs.add(it.packageName) }
        NotificationHistoryStore.entries.value.forEach { if (it.packageName.isNotBlank()) activePkgs.add(it.packageName) }
        HistoryAppIconCache.pruneUnusedIconsAsync(appCtx, activePkgs)
    }

    fun pruneExpired(context: Context) {
        pruneExpiredOrReappeared(emptySet(), context)
    }
}
