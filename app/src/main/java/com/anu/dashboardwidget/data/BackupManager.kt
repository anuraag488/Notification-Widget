package com.anu.dashboardwidget.data

import android.content.Context
import android.net.Uri
import com.anu.dashboardwidget.model.DashboardPersistedState
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.WidgetProfile
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.anu.dashboardwidget.core.AppJson
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class DashboardBackupPayload(
    @EncodeDefault val version: Int = 1,
    @EncodeDefault val exportedAtMillis: Long = System.currentTimeMillis(),
    val settings: DashboardSettings = DashboardSettings(),
    val notificationRules: List<NotificationRule> = emptyList(),
    val widgetProfiles: Map<String, WidgetProfile> = emptyMap()
)

data class BackupSummary(
    val rulesCount: Int
)

object BackupManager {
    private const val MAX_BACKUP_BYTES = 4 * 1024 * 1024

    private val backupJson = Json(AppJson) {
        prettyPrint = true
    }

    fun suggestedFileName(): String {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US))
        return "dashboard-widget-backup-$stamp.json"
    }

    suspend fun exportToUri(context: Context, uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        val result = runCatching {
            val appCtx = context.applicationContext
            val persisted = SettingsStore.ensureLoaded(appCtx)
            val payload = DashboardBackupPayload(
                version = 1,
                exportedAtMillis = System.currentTimeMillis(),
                settings = persisted.settings.sanitized(),
                notificationRules = persisted.notificationRules,
                widgetProfiles = persisted.widgetProfiles
            )
            val bytes = backupJson.encodeToString(payload).toByteArray(Charsets.UTF_8)
            val out = appCtx.contentResolver.openOutputStream(uri, "wt")
                ?: error("Could not open backup file for writing")
            out.use {
                it.write(bytes)
                it.flush()
            }
            BackupSummary(
                rulesCount = payload.notificationRules.size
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
                notificationRules = payload.notificationRules,
                widgetProfiles = payload.widgetProfiles
            )
            SettingsStore.replaceAll(appCtx, restoredState)

            NotificationHub.refresh()
            DashboardWidgetUpdater.schedulePeriodicRefresh(appCtx)
            DashboardWidgetUpdater.updateAllWidgets(appCtx, notifyListDataChanged = true)

            BackupSummary(
                rulesCount = restoredState.notificationRules.size
            )
        }
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        result
    }
}
