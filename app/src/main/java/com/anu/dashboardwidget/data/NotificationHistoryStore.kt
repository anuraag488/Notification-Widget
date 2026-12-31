package com.anu.dashboardwidget.data

import android.app.Notification
import android.content.Context
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.AtomicJsonFileStore
import com.anu.dashboardwidget.core.CoalescingDiskWriter
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.NotificationHistoryEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID

private data class HistoryDedupKey(
    val notificationKey: String,
    val postTime: Long,
    val title: String,
    val text: String
)

object NotificationHistoryStore {
    private const val TAG = "NotificationHistory"
    private const val FILE_NAME = "notification_history.json"
    private const val TEMP_NAME = "notification_history.json.tmp"

    private val lock = Any()
    @Volatile
    private var loaded = false

    private val _entries = MutableStateFlow<List<NotificationHistoryEntry>>(emptyList())
    val entries: StateFlow<List<NotificationHistoryEntry>> = _entries.asStateFlow()

    private val diskWriter = CoalescingDiskWriter<Pair<Context, List<NotificationHistoryEntry>>>(
        onWrite = { (appCtx, list) ->
            AtomicJsonFileStore.writeAtomicUtf8(
                targetFile = File(appCtx.filesDir, FILE_NAME),
                tempFile = File(appCtx.filesDir, TEMP_NAME),
                payload = AppJson.encodeToString(list)
            )
        },
        onError = { err -> AppLogger.e(TAG, "Failed to save notification history", err) }
    )

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (loaded) return
            val file = File(appCtx.filesDir, FILE_NAME)
            val parsed = if (file.exists() && file.length() <= 8L * 1024L * 1024L) {
                runCatching {
                    AppJson.decodeFromString<List<NotificationHistoryEntry>>(file.readText(Charsets.UTF_8))
                        .filter { it.packageName.isNotBlank() }
                        .sortedByDescending { it.postTime }
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            _entries.value = parsed
            loaded = true
        }
    }

    fun syncActiveNotifications(
        context: Context,
        activeItems: List<ActiveNotificationItem>,
        enabled: Boolean,
        maxEntries: Int = DashboardDefaults.DEFAULT_HISTORY_LIMIT,
        allActiveKeys: Set<String> = activeItems.mapTo(HashSet()) { it.key },
        ruleMatchesByKey: Map<String, Pair<String, String>> = emptyMap(),
        dismissedItems: List<ActiveNotificationItem> = emptyList()
    ) {
        if (!enabled) return
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        val clamped = maxEntries.coerceIn(DashboardDefaults.MIN_HISTORY_LIMIT, DashboardDefaults.MAX_HISTORY_LIMIT)
        val nowMs = System.currentTimeMillis()

        synchronized(lock) {
            val current = _entries.value.toMutableList()
            var changed = false

            for (i in current.indices) {
                val e = current[i]
                if (!e.dismissed && e.notificationKey !in allActiveKeys) {
                    current[i] = e.copy(dismissed = true, dismissedAtMillis = nowMs)
                    changed = true
                }
            }

            val indexByKey = HashMap<HistoryDedupKey, Int>(current.size * 2 + 16)
            val indexByPostTitle = HashMap<Triple<String, Long, String>, Int>(current.size * 2 + 16)
            for (i in current.indices) {
                val e = current[i]
                indexByKey.putIfAbsent(HistoryDedupKey(e.notificationKey, e.postTime, e.title, e.text), i)
                indexByPostTitle.putIfAbsent(Triple(e.notificationKey, e.postTime, e.title), i)
            }

            fun upsert(item: ActiveNotificationItem, markDismissed: Boolean) {
                if (item.isMedia || item.progress != null || item.category == Notification.CATEGORY_PROGRESS) return
                val cleanTitle = item.title.trim()
                val cleanText = item.text.trim()
                if (cleanTitle.isEmpty() && cleanText.isEmpty()) return
                val key = HistoryDedupKey(item.key, item.postTime, cleanTitle, cleanText)
                val ruleMatch = ruleMatchesByKey[item.key]
                val idx = indexByKey[key] ?: if (cleanText.isEmpty() && item.bigPictureBitmap != null) {
                    indexByPostTitle[Triple(item.key, item.postTime, cleanTitle)]
                } else {
                    null
                }
                if (idx == null) {
                    current.add(
                        NotificationHistoryEntry(
                            id = UUID.randomUUID().toString(),
                            notificationKey = item.key,
                            packageName = item.packageName,
                            appName = item.appName.ifBlank { item.packageName },
                            title = cleanTitle,
                            text = cleanText,
                            postTime = item.postTime,
                            dismissed = markDismissed,
                            dismissedAtMillis = if (markDismissed) nowMs else null,
                            matchedRuleName = ruleMatch?.first,
                            matchedRuleActions = ruleMatch?.second
                        )
                    )
                    indexByKey[key] = current.lastIndex
                    indexByPostTitle.putIfAbsent(Triple(item.key, item.postTime, cleanTitle), current.lastIndex)
                    changed = true
                } else {
                    val old = current[idx]
                    if (old.dismissed != markDismissed ||
                        (ruleMatch != null && (old.matchedRuleName != ruleMatch.first || old.matchedRuleActions != ruleMatch.second))
                    ) {
                        current[idx] = old.copy(
                            dismissed = markDismissed,
                            dismissedAtMillis = if (markDismissed) (old.dismissedAtMillis ?: nowMs) else null,
                            matchedRuleName = ruleMatch?.first ?: old.matchedRuleName,
                            matchedRuleActions = ruleMatch?.second ?: old.matchedRuleActions
                        )
                        changed = true
                    }
                }
            }

            activeItems.forEach { upsert(it, false) }
            dismissedItems.forEach { upsert(it, true) }
            if (current.size > clamped) changed = true

            if (changed) {
                val sorted = current.sortedByDescending { it.postTime }.take(clamped)
                _entries.value = sorted
                diskWriter.enqueue(appCtx to sorted, debounceMs = 1_200L)
            }
        }
    }

    fun deleteEntry(context: Context, entryId: String) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        synchronized(lock) {
            val next = _entries.value.filterNot { it.id == entryId }
            if (next.size != _entries.value.size) {
                _entries.value = next
                diskWriter.enqueue(appCtx to next)
            }
        }
    }

    fun trimToLimit(context: Context, maxEntries: Int) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        val clamped = maxEntries.coerceIn(DashboardDefaults.MIN_HISTORY_LIMIT, DashboardDefaults.MAX_HISTORY_LIMIT)
        synchronized(lock) {
            val current = _entries.value
            if (current.size > clamped) {
                val trimmed = current.take(clamped)
                _entries.value = trimmed
                diskWriter.enqueue(appCtx to trimmed)
            }
        }
    }

    fun clearAll(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            loaded = true
            _entries.value = emptyList()
            diskWriter.enqueue(appCtx to emptyList())
        }
    }

    fun replaceAll(context: Context, entries: List<NotificationHistoryEntry>) {
        val appCtx = context.applicationContext
        val clean = entries
            .filter { it.packageName.isNotBlank() }
            .distinctBy { it.id }
            .sortedByDescending { it.postTime }
            .take(DashboardDefaults.MAX_HISTORY_LIMIT)
        synchronized(lock) {
            loaded = true
            _entries.value = clean
            diskWriter.enqueue(appCtx to clean, debounceMs = 0L)
        }
    }
}
