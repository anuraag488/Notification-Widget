package com.anu.dashboardwidget.data

import android.content.Context
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.AtomicJsonFileStore
import com.anu.dashboardwidget.core.CoalescingDiskWriter
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.SnoozedNotificationEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.File

object NotificationSnoozeStore {
    private const val TAG = "NotificationSnoozeStore"
    private const val FILE_NAME = "snoozed_notifications.json"
    private const val TEMP_NAME = "snoozed_notifications.json.tmp"
    private const val BACKUP_NAME = "snoozed_notifications.json.bak"

    private val lock = Any()
    @Volatile
    private var loaded = false

    private val _entries = MutableStateFlow<List<SnoozedNotificationEntry>>(emptyList())
    val entriesFlow: StateFlow<List<SnoozedNotificationEntry>> = _entries.asStateFlow()

    private val writer = CoalescingDiskWriter<Pair<Context, List<SnoozedNotificationEntry>>>(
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
        onError = { err -> AppLogger.e(TAG, "Failed to persist snoozed notifications", err) }
    )

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (loaded) return
            val now = System.currentTimeMillis()
            val decoded = AtomicJsonFileStore.readParsedWithBackup(
                primaryFile = File(appCtx.filesDir, FILE_NAME),
                backupFile = File(appCtx.filesDir, BACKUP_NAME),
                onPrimaryError = { AppLogger.w(TAG, "Primary snooze file unreadable; trying backup", it) },
                onBackupError = { AppLogger.w(TAG, "Backup snooze file unreadable; starting empty", it) }
            ) { raw ->
                AppJson.decodeFromString<List<SnoozedNotificationEntry>>(raw)
            }.orEmpty()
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
