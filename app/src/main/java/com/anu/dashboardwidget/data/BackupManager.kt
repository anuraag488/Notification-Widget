package com.anu.dashboardwidget.data

import android.content.Context
import android.net.Uri
import com.anu.dashboardwidget.model.DashboardPersistedState
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.WidgetProfile
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.widget.DashboardWidgetPreviewBuilder
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.anu.dashboardwidget.core.AppJson
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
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
    internal const val CURRENT_BACKUP_VERSION = 1
    private const val MAX_BACKUP_BYTES = 4 * 1024 * 1024

    private val backupJson = Json(AppJson) {
        prettyPrint = true
    }

    internal fun parseAndValidateBackupJson(rawText: String): DashboardBackupPayload {
        val root = backupJson.parseToJsonElement(rawText) as? JsonObject
            ?: throw IllegalArgumentException("Backup file must contain a JSON object")
        val hasKnownKey = root.containsKey("version") ||
            root.containsKey("settings") ||
            root.containsKey("notificationRules") ||
            root.containsKey("widgetProfiles")
        if (!hasKnownKey) {
            throw IllegalArgumentException("Unrecognized backup file format")
        }
        root["version"]?.let { versionElem ->
            val parsedVersion = (versionElem as? JsonPrimitive)?.intOrNull
                ?: throw IllegalArgumentException("Invalid backup version field")
            if (parsedVersion !in 1..CURRENT_BACKUP_VERSION) {
                throw IllegalArgumentException("Unsupported backup version: $parsedVersion")
            }
        }
        val payload = backupJson.decodeFromJsonElement<DashboardBackupPayload>(root)
        if (payload.version !in 1..CURRENT_BACKUP_VERSION) {
            throw IllegalArgumentException("Unsupported backup version: ${payload.version}")
        }
        return payload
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
            val payload = parseAndValidateBackupJson(rawText)

            val prevSettings = SettingsStore.ensureLoaded(appCtx).settings
            val nextSettings = payload.settings.sanitized()
            val restoredState = DashboardPersistedState(
                settings = nextSettings,
                notificationRules = payload.notificationRules,
                widgetProfiles = payload.widgetProfiles
            )
            SettingsStore.replaceAll(appCtx, restoredState)

            NotificationHub.clearBatchCache()
            DashboardWidgetProvider.clearRenderedWidgetStates()
            if (nextSettings.notificationHistoryRetentionDays < prevSettings.notificationHistoryRetentionDays) {
                NotificationHistoryStore.pruneOlderThanDays(appCtx, nextSettings.notificationHistoryRetentionDays)
            }
            NotificationHub.refresh()
            DashboardWidgetUpdater.schedulePeriodicRefresh(appCtx)
            DashboardWidgetPreviewBuilder.updateDynamicPreview(appCtx)

            val weatherChanged = prevSettings.weatherProvider != nextSettings.weatherProvider ||
                prevSettings.manualLocation != nextSettings.manualLocation ||
                prevSettings.useFahrenheit != nextSettings.useFahrenheit ||
                prevSettings.googleWeatherApiKey != nextSettings.googleWeatherApiKey ||
                prevSettings.openWeatherApiKey != nextSettings.openWeatherApiKey
            val calendarChanged = nextSettings.calendarEventCount > prevSettings.calendarEventCount ||
                (!prevSettings.showCalendarSection && nextSettings.showCalendarSection)
            if (weatherChanged || calendarChanged) {
                DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(
                    context = appCtx,
                    forceWeather = weatherChanged,
                    forceWidgetRedraw = true,
                    allowWhenScreenOff = true
                )
            } else {
                DashboardWidgetUpdater.updateAllWidgets(appCtx, notifyListDataChanged = true)
            }

            BackupSummary(
                rulesCount = restoredState.notificationRules.size
            )
        }
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        result
    }
}
