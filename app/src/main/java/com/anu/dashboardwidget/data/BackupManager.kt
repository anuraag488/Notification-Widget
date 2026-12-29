package com.anu.dashboardwidget.data

import android.content.Context
import android.net.Uri
import com.anu.dashboardwidget.model.DashboardPersistedState
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.NotificationHistoryEntry
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Serializable
data class DashboardBackupPayload(
    val version: Int = 1,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val settings: DashboardSettings = DashboardSettings(),
    val notificationRules: List<NotificationRule> = emptyList(),
    val historyEntries: List<NotificationHistoryEntry> = emptyList()
)

data class BackupSummary(
    val rulesCount: Int,
    val historyCount: Int
)

object BackupManager {
    private const val MAX_BACKUP_BYTES = 4 * 1024 * 1024

    private val backupJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
        isLenient = true
    }

    fun suggestedFileName(): String {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US))
        return "dashboard-widget-backup-$stamp.json"
    }

    suspend fun exportToUri(context: Context, uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        val result = runCatching {
            val appCtx = context.applicationContext
            val persisted = SettingsStore.ensureLoaded(appCtx)
            NotificationHistoryStore.ensureLoaded(appCtx)
            val history = NotificationHistoryStore.entries.value
            val payload = DashboardBackupPayload(
                version = 1,
                exportedAtMillis = System.currentTimeMillis(),
                settings = persisted.settings.sanitized(),
                notificationRules = persisted.notificationRules,
                historyEntries = history
            )
            val bytes = backupJson.encodeToString(payload).toByteArray(Charsets.UTF_8)
            val out = appCtx.contentResolver.openOutputStream(uri, "wt")
                ?: error("Could not open backup file for writing")
            out.use {
                it.write(bytes)
                it.flush()
            }
            BackupSummary(
                rulesCount = payload.notificationRules.size,
                historyCount = payload.historyEntries.size
            )
        }
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        result
    }

    suspend fun restoreFromUri(context: Context, uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        val result = runCatching {
            val appCtx = context.applicationContext
            val input = appCtx.contentResolver.openInputStream(uri)
                ?: error("Could not open backup file for reading")
            val rawBytes = input.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = stream.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_BACKUP_BYTES) error("Backup file is too large")
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            val rawText = rawBytes.toString(Charsets.UTF_8)
            val payload = backupJson.decodeFromString<DashboardBackupPayload>(rawText)

            val restoredState = DashboardPersistedState(
                settings = payload.settings.sanitized(),
                notificationRules = payload.notificationRules
            )
            SettingsStore.replaceAll(appCtx, restoredState)
            NotificationHistoryStore.replaceAll(appCtx, payload.historyEntries)

            NotificationHub.refresh()
            DashboardWidgetUpdater.schedulePeriodicRefresh(appCtx)
            DashboardWidgetUpdater.updateAllWidgets(appCtx, notifyListDataChanged = true)

            BackupSummary(
                rulesCount = restoredState.notificationRules.size,
                historyCount = NotificationHistoryStore.entries.value.size
            )
        }
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        result
    }
}
