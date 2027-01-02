package com.anu.dashboardwidget.data

import android.content.Context
import com.anu.dashboardwidget.service.NotificationContentExtractor
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.AtomicJsonFileStore
import com.anu.dashboardwidget.core.CoalescingDiskWriter
import com.anu.dashboardwidget.core.runQuietly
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
    private const val BACKUP_NAME = "notification_history.json.bak"
    private const val MAX_HISTORY_FILE_BYTES = 8L * 1024L * 1024L
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    private val lock = Any()
    @Volatile
    private var loaded = false

    private val _entries = MutableStateFlow<List<NotificationHistoryEntry>>(emptyList())
    val entries: StateFlow<List<NotificationHistoryEntry>> = _entries.asStateFlow()

    private val diskWriter = CoalescingDiskWriter<Pair<Context, List<NotificationHistoryEntry>>>(
        onWrite = { (appCtx, list) ->
            val target = File(appCtx.filesDir, FILE_NAME)
            val temp = File(appCtx.filesDir, TEMP_NAME)
            val backup = File(appCtx.filesDir, BACKUP_NAME)
            AtomicJsonFileStore.writeAtomicUtf8(
                targetFile = target,
                tempFile = temp,
                payload = AppJson.encodeToString(list),
                backupFile = if (list.isEmpty()) null else backup
            )
            if (list.isEmpty() && backup.exists()) {
                runQuietly { backup.delete() }
            }
        },
        onError = { err -> AppLogger.e(TAG, "Failed to save notification history", err) }
    )

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (loaded) return
            val file = File(appCtx.filesDir, FILE_NAME)
            val backupFile = File(appCtx.filesDir, BACKUP_NAME)
            val retentionDays = SettingsStore.ensureLoaded(appCtx).settings.notificationHistoryRetentionDays
                .coerceIn(DashboardDefaults.MIN_HISTORY_RETENTION_DAYS, DashboardDefaults.MAX_HISTORY_RETENTION_DAYS)
            val cutoffMs = System.currentTimeMillis() - retentionDays.toLong() * DAY_MILLIS
            val primaryCandidate = if (file.exists() && file.length() <= MAX_HISTORY_FILE_BYTES) file else null
            val backupCandidate = if (backupFile.exists() && backupFile.length() <= MAX_HISTORY_FILE_BYTES) backupFile else null
            val rawParsed = when {
                primaryCandidate != null -> AtomicJsonFileStore.readParsedWithBackup(
                    primaryFile = primaryCandidate,
                    backupFile = backupCandidate,
                    onPrimaryError = { err -> AppLogger.w(TAG, "Primary history file unreadable, trying backup", err) },
                    onBackupError = { err -> AppLogger.w(TAG, "Backup history file unreadable", err) }
                ) { text ->
                    AppJson.decodeFromString<List<NotificationHistoryEntry>>(text)
                        .filter { it.packageName.isNotBlank() }
                }
                backupCandidate != null -> AtomicJsonFileStore.readParsedWithBackup(
                    primaryFile = backupCandidate,
                    onPrimaryError = { err -> AppLogger.w(TAG, "Backup history file unreadable", err) }
                ) { text ->
                    AppJson.decodeFromString<List<NotificationHistoryEntry>>(text)
                        .filter { it.packageName.isNotBlank() }
                }
                else -> null
            } ?: emptyList()
            val parsed = rawParsed
                .filter { it.postTime >= cutoffMs }
                .sortedByDescending { it.postTime }
                .take(DashboardDefaults.MAX_HISTORY_HARD_CAP)
            _entries.value = parsed
            loaded = true
            if (parsed.isNotEmpty()) {
                AppIconCacheStore.ensureCachedAsync(appCtx, parsed.map { it.packageName })
            }
            if (parsed.size != rawParsed.size) {
                diskWriter.enqueue(appCtx to parsed)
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

            var addedNew = false
            if (activeItems.isNotEmpty() || dismissedItems.isNotEmpty()) {
                val indexByKey = HashMap<HistoryDedupKey, Int>(current.size * 2 + 16)
                val indexByPostTitle = HashMap<Triple<String, Long, String>, Int>(current.size * 2 + 16)
                for (i in current.indices) {
                    val e = current[i]
                    indexByKey.putIfAbsent(HistoryDedupKey(e.notificationKey, e.postTime, e.title, e.text), i)
                    indexByPostTitle.putIfAbsent(Triple(e.notificationKey, e.postTime, e.title), i)
                }

                fun upsert(item: ActiveNotificationItem, markDismissed: Boolean) {
                    if (item.postTime < cutoffMs) return
                    if (item.isMedia || NotificationContentExtractor.isDownloadProgressItem(item)) return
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
                        addedNew = true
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
            }

            val retained = current.filter { it.postTime >= cutoffMs }
            if (retained.size != current.size || retained.size > DashboardDefaults.MAX_HISTORY_HARD_CAP) {
                changed = true
            }

            if (changed) {
                val sorted = (if (addedNew) retained.sortedByDescending { it.postTime } else retained)
                    .take(DashboardDefaults.MAX_HISTORY_HARD_CAP)
                _entries.value = sorted
                diskWriter.enqueue(appCtx to sorted, debounceMs = 1_200L)
                val touchedPkgs = (activeItems.asSequence() + dismissedItems.asSequence())
                    .map { it.packageName }
                    .toSet()
                AppIconCacheStore.ensureCachedAsync(appCtx, touchedPkgs)
                if (retained.size != current.size) {
                    pruneUnusedIcons(appCtx, sorted)
                }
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
                pruneUnusedIcons(appCtx, next)
            }
        }
    }

    fun pruneOlderThanDays(context: Context, retentionDays: Int) {
        val appCtx = context.applicationContext
        ensureLoaded(appCtx)
        val clampedDays = retentionDays.coerceIn(
            DashboardDefaults.MIN_HISTORY_RETENTION_DAYS,
            DashboardDefaults.MAX_HISTORY_RETENTION_DAYS
        )
        val cutoffMs = System.currentTimeMillis() - clampedDays.toLong() * DAY_MILLIS
        synchronized(lock) {
            val current = _entries.value
            val pruned = current.filter { it.postTime >= cutoffMs }
            if (pruned.size != current.size) {
                _entries.value = pruned
                diskWriter.enqueue(appCtx to pruned)
                pruneUnusedIcons(appCtx, pruned)
            }
        }
    }

    fun clearAll(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            loaded = true
            _entries.value = emptyList()
            diskWriter.enqueue(appCtx to emptyList())
            pruneUnusedIcons(appCtx, emptyList())
        }
    }

    private fun pruneUnusedIcons(appCtx: Context, historyEntries: List<NotificationHistoryEntry>) {
        val keep = HashSet<String>(historyEntries.size + 8)
        historyEntries.forEach { keep.add(it.packageName) }
        NotificationSnoozeStore.entriesFlow.value.forEach { keep.add(it.packageName) }
        AppIconCacheStore.pruneUnusedAsync(appCtx, keep)
    }
}
