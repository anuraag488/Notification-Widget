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
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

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
            val retentionDays = SettingsStore.ensureLoaded(appCtx).settings.notificationHistoryRetentionDays
                .coerceIn(DashboardDefaults.MIN_HISTORY_RETENTION_DAYS, DashboardDefaults.MAX_HISTORY_RETENTION_DAYS)
            val cutoffMs = System.currentTimeMillis() - retentionDays.toLong() * DAY_MILLIS
            val rawParsed = if (file.exists() && file.length() <= 8L * 1024L * 1024L) {
                runCatching {
                    AppJson.decodeFromString<List<NotificationHistoryEntry>>(file.readText(Charsets.UTF_8))
                        .filter { it.packageName.isNotBlank() }
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val parsed = rawParsed
                .filter { it.postTime >= cutoffMs }
                .sortedByDescending { it.postTime }
                .take(DashboardDefaults.MAX_HISTORY_HARD_CAP)
            _entries.value = parsed
            loaded = true
            if (parsed.size != rawParsed.size) {
                diskWriter.enqueue(appCtx to parsed)
            }
            HistoryAppIconCache.warmInstalledIconsAsync(appCtx, parsed.map { it.packageName })
            if (parsed.size != rawParsed.size) {
                pruneUnusedIcons(appCtx, parsed)
            }
        }
    }

    fun syncActiveNotifications(
        context: Context,
        activeItems: List<ActiveNotificationItem>,
        enabled: Boolean,
        retentionDays: Int = DashboardDefaults.DEFAULT_HISTORY_RETENTION_DAYS,
        allActiveKeys: Set<String> = activeItems.mapTo(HashSet()) { it.key },
        ruleMatchesByKey: Map<String, Pair<String, String>> = emptyMap(),
        dismissedItems: List<ActiveNotificationItem> = emptyList()
    ) {
        if (!enabled) return
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        val clampedDays = retentionDays.coerceIn(
            DashboardDefaults.MIN_HISTORY_RETENTION_DAYS,
            DashboardDefaults.MAX_HISTORY_RETENTION_DAYS
        )
        val nowMs = System.currentTimeMillis()
        val cutoffMs = nowMs - clampedDays.toLong() * DAY_MILLIS

        val iconsToCache = LinkedHashMap<String, android.graphics.Bitmap?>()
        var prunedSnapshot: List<NotificationHistoryEntry>? = null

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
                if (item.postTime < cutoffMs) return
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
                if (item.packageName.isNotBlank() && (!iconsToCache.containsKey(item.packageName) || item.appIconBitmap != null)) {
                    iconsToCache[item.packageName] = item.appIconBitmap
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
            val retained = current.filter { it.postTime >= cutoffMs }
            if (retained.size != current.size || retained.size > DashboardDefaults.MAX_HISTORY_HARD_CAP) {
                changed = true
            }

            if (changed) {
                val sorted = retained
                    .sortedByDescending { it.postTime }
                    .take(DashboardDefaults.MAX_HISTORY_HARD_CAP)
                _entries.value = sorted
                diskWriter.enqueue(appCtx to sorted, debounceMs = 1_200L)
                if (retained.size != current.size || retained.size > DashboardDefaults.MAX_HISTORY_HARD_CAP) {
                    prunedSnapshot = sorted
                }
            }
        }

        iconsToCache.forEach { (pkg, bmp) ->
            HistoryAppIconCache.cacheForPackageAsync(appCtx, pkg, bmp)
        }
        prunedSnapshot?.let { pruneUnusedIcons(appCtx, it) }
    }

    fun deleteEntry(context: Context, entryId: String) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        var updated: List<NotificationHistoryEntry>? = null
        synchronized(lock) {
            val next = _entries.value.filterNot { it.id == entryId }
            if (next.size != _entries.value.size) {
                _entries.value = next
                diskWriter.enqueue(appCtx to next)
                updated = next
            }
        }
        updated?.let { pruneUnusedIcons(appCtx, it) }
    }

    fun pruneOlderThanDays(context: Context, retentionDays: Int) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        val clampedDays = retentionDays.coerceIn(
            DashboardDefaults.MIN_HISTORY_RETENTION_DAYS,
            DashboardDefaults.MAX_HISTORY_RETENTION_DAYS
        )
        val cutoffMs = System.currentTimeMillis() - clampedDays.toLong() * DAY_MILLIS
        var updated: List<NotificationHistoryEntry>? = null
        synchronized(lock) {
            val current = _entries.value
            val pruned = current.filter { it.postTime >= cutoffMs }
            if (pruned.size != current.size) {
                _entries.value = pruned
                diskWriter.enqueue(appCtx to pruned)
                updated = pruned
            }
        }
        updated?.let { pruneUnusedIcons(appCtx, it) }
    }

    fun clearAll(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            loaded = true
            _entries.value = emptyList()
            diskWriter.enqueue(appCtx to emptyList())
        }
        pruneUnusedIcons(appCtx, emptyList())
    }

    private fun pruneUnusedIcons(appCtx: Context, retainedHistory: List<NotificationHistoryEntry>) {
        val activePkgs = HashSet<String>(retainedHistory.size + 8)
        retainedHistory.forEach { if (it.packageName.isNotBlank()) activePkgs.add(it.packageName) }
        NotificationSnoozeStore.entriesFlow.value.forEach { if (it.packageName.isNotBlank()) activePkgs.add(it.packageName) }
        HistoryAppIconCache.pruneUnusedIconsAsync(appCtx, activePkgs)
    }
}
