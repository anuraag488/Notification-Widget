package com.anu.dashboardwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.RemoteViews
import com.anu.dashboardwidget.DirectReplyActivity
import com.anu.dashboardwidget.ForecastActivity
import com.anu.dashboardwidget.MainActivity
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.NotificationHub

class DashboardWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        DashboardWidgetUpdater.schedulePeriodicRefresh(context)
        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(context, forceWeather = false)
    }

    override fun onDisabled(context: Context) {
        DashboardWidgetUpdater.cancelPeriodicRefresh(context)
        super.onDisabled(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        SettingsStore.ensureLoaded(context)
        DashboardSnapshotStore.ensureLoaded(context)
        appWidgetIds.forEach { id -> updateSingleWidget(context, appWidgetManager, id) }
        appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_notifications_list)
        DashboardWidgetUpdater.schedulePeriodicRefresh(context)
        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(context, forceWeather = false)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateSingleWidget(context, appWidgetManager, appWidgetId)
        appWidgetManager.notifyAppWidgetViewDataChanged(intArrayOf(appWidgetId), R.id.widget_notifications_list)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED -> {
                DashboardWidgetUpdater.schedulePeriodicRefresh(context)
                DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(context, forceWeather = false)
            }
            ACTION_REFRESH -> {
                NotificationHub.refresh()
                DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(context, forceWeather = true)
            }
            ACTION_OPEN_FORECAST -> {
                DashboardSnapshotStore.ensureLoaded(context)
                val target = if (DashboardSnapshotStore.currentWeatherSnapshot() != null) {
                    ForecastActivity.createIntent(context)
                } else {
                    MainActivity.createTabIntent(context, MainActivity.TAB_WEATHER)
                }
                runQuietly { context.startActivity(target) }
            }
            ACTION_OPEN_WEATHER_SETTINGS -> {
                runQuietly { context.startActivity(MainActivity.createTabIntent(context, MainActivity.TAB_WEATHER)) }
            }
            ACTION_OPEN_SETTINGS -> {
                runQuietly { context.startActivity(MainActivity.createTabIntent(context, MainActivity.TAB_WIDGET)) }
            }
            ACTION_OPEN_HISTORY -> {
                runQuietly { context.startActivity(MainActivity.createTabIntent(context, MainActivity.TAB_HISTORY)) }
            }
            ACTION_OPEN_OVERVIEW -> {
                runQuietly { context.startActivity(MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW)) }
            }
            ACTION_DISMISS_NOTIFICATION -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                if (!key.isNullOrBlank()) NotificationHub.dismiss(key)
            }
            ACTION_SNOOZE_NOTIFICATION -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                if (!key.isNullOrBlank()) {
                    val mins = SettingsStore.ensureLoaded(context).settings.defaultSnoozeMinutes
                    NotificationHub.snooze(context, key, mins)
                }
            }
            ACTION_CLEAR_ALL -> {
                NotificationHub.clearAllClearable()
            }
            ACTION_OPEN_NOTIFICATION -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                if (!key.isNullOrBlank()) NotificationHub.openNotification(context, key)
            }
            ACTION_TRIGGER_NOTIF_ACTION -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                val idx = intent.getIntExtra(EXTRA_ACTION_INDEX, -1)
                if (!key.isNullOrBlank() && idx >= 0) {
                    val item = NotificationHub.findNotificationByKey(key)
                    val action = item?.actions?.getOrNull(idx)
                    if (action != null && action.hasRemoteInput) {
                        val replyIntent = DirectReplyActivity.createIntent(context, key, idx)
                        runQuietly { context.startActivity(replyIntent) }
                    } else {
                        NotificationHub.triggerAction(context, key, idx)
                    }
                }
            }
            ACTION_OPEN_EVENT -> {
                val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L)
                val begin = intent.getLongExtra(EXTRA_EVENT_BEGIN, 0L)
                val end = intent.getLongExtra(EXTRA_EVENT_END, 0L)
                if (eventId >= 0L) {
                    runQuietly { context.startActivity(CalendarRepository.buildOpenEventIntent(eventId, begin, end)) }
                } else {
                    runQuietly { context.startActivity(CalendarRepository.buildOpenCalendarIntent()) }
                }
            }
            ACTION_OPEN_CALENDAR -> {
                runQuietly { context.startActivity(CalendarRepository.buildOpenCalendarIntent()) }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.anu.dashboardwidget.ACTION_REFRESH"
        const val ACTION_DISMISS_NOTIFICATION = "com.anu.dashboardwidget.ACTION_DISMISS_NOTIFICATION"
        const val ACTION_SNOOZE_NOTIFICATION = "com.anu.dashboardwidget.ACTION_SNOOZE_NOTIFICATION"
        const val ACTION_CLEAR_ALL = "com.anu.dashboardwidget.ACTION_CLEAR_ALL"
        const val ACTION_OPEN_NOTIFICATION = "com.anu.dashboardwidget.ACTION_OPEN_NOTIFICATION"
        const val ACTION_TRIGGER_NOTIF_ACTION = "com.anu.dashboardwidget.ACTION_TRIGGER_NOTIF_ACTION"
        const val ACTION_OPEN_EVENT = "com.anu.dashboardwidget.ACTION_OPEN_EVENT"
        const val ACTION_OPEN_CALENDAR = "com.anu.dashboardwidget.ACTION_OPEN_CALENDAR"
        const val ACTION_OPEN_FORECAST = "com.anu.dashboardwidget.ACTION_OPEN_FORECAST"
        const val ACTION_OPEN_WEATHER_SETTINGS = "com.anu.dashboardwidget.ACTION_OPEN_WEATHER_SETTINGS"
        const val ACTION_OPEN_SETTINGS = "com.anu.dashboardwidget.ACTION_OPEN_SETTINGS"
        const val ACTION_OPEN_HISTORY = "com.anu.dashboardwidget.ACTION_OPEN_HISTORY"
        const val ACTION_OPEN_OVERVIEW = "com.anu.dashboardwidget.ACTION_OPEN_OVERVIEW"

        const val EXTRA_NOTIF_KEY = "extra_notif_key"
        const val EXTRA_ACTION_INDEX = "extra_action_index"
        const val EXTRA_EVENT_ID = "extra_event_id"
        const val EXTRA_EVENT_BEGIN = "extra_event_begin"
        const val EXTRA_EVENT_END = "extra_event_end"

        fun resolveIsLight(context: Context, mode: WidgetThemeMode): Boolean = when (mode) {
            WidgetThemeMode.LIGHT -> true
            WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> false
            WidgetThemeMode.SYSTEM -> {
                val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                night != Configuration.UI_MODE_NIGHT_YES
            }
        }

        fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val persisted = SettingsStore.ensureLoaded(context)
            val settings = persisted.settings
            DashboardSnapshotStore.ensureLoaded(context)
            NotificationSnoozeStore.ensureLoaded(context)

            val views = RemoteViews(context.packageName, R.layout.widget_dashboard)
            val isLight = resolveIsLight(context, settings.themeMode)
            val density = context.resources.displayMetrics.density

            val baseBgRgb = when {
                isLight -> 0xF4F7FC
                settings.themeMode == WidgetThemeMode.AMOLED -> 0x000000
                else -> 0x141822
            }
            val bgAlpha = ((settings.backgroundOpacityPercent.coerceIn(0, 100) / 100f) * 255f).toInt()
            val bgColor = (bgAlpha shl 24) or baseBgRgb
            val borderColor = if (isLight) 0x330F172A else 0x2EFFFFFF

            val bgBmp = WeatherIconRenderer.renderWidgetBackground(
                widthPx = 320,
                heightPx = 320,
                fillColorArgb = bgColor,
                borderColorArgb = borderColor,
                cornerRadiusPx = settings.cornerRadiusDp * density * 0.9f,
                showBorder = settings.showWidgetBorder,
                borderWidthPx = 1.2f * density
            )
            views.setImageViewBitmap(R.id.widget_bg_image, bgBmp)

            val svcIntent = Intent(context, DashboardWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_notifications_list, svcIntent)

            val templateIntent = Intent(context, DashboardWidgetProvider::class.java)
            val templateFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val templatePi = PendingIntent.getBroadcast(context, 900 + appWidgetId, templateIntent, templateFlags)
            views.setPendingIntentTemplate(R.id.widget_notifications_list, templatePi)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
