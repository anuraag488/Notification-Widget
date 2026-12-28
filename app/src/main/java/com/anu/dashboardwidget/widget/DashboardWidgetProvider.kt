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
import android.text.format.DateFormat
import android.view.View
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
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.NotificationHub
import java.time.LocalDate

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
            val primaryText = if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
            val secondaryText = if (isLight) 0xFF475569.toInt() else 0xFFB8C4D8.toInt()
            val dividerColor = if (isLight) 0x1F0F172A else 0x26FFFFFF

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
            views.setInt(R.id.widget_divider, "setBackgroundColor", dividerColor)

            views.setInt(R.id.widget_btn_refresh, "setColorFilter", secondaryText)
            views.setInt(R.id.widget_btn_settings, "setColorFilter", secondaryText)
            views.setInt(R.id.widget_btn_history, "setColorFilter", secondaryText)
            views.setInt(R.id.widget_btn_clear_all, "setColorFilter", secondaryText)

            views.setOnClickPendingIntent(
                R.id.widget_btn_refresh,
                broadcastPendingIntent(context, ACTION_REFRESH, 100 + appWidgetId)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_settings,
                activityPendingIntent(context, MainActivity.createTabIntent(context, MainActivity.TAB_WIDGET), 200 + appWidgetId)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_history,
                activityPendingIntent(context, MainActivity.createTabIntent(context, MainActivity.TAB_HISTORY), 300 + appWidgetId)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_clear_all,
                broadcastPendingIntent(context, ACTION_CLEAR_ALL, 400 + appWidgetId)
            )

            // 1. Weather & Date Header
            val showWeather = settings.showWeatherSection
            views.setViewVisibility(R.id.widget_weather_section, if (showWeather) View.VISIBLE else View.GONE)
            if (showWeather) {
                views.setTextViewText(R.id.widget_date_text, CalendarRepository.formatDayMonthDay(LocalDate.now()))
                views.setTextColor(R.id.widget_weather_temp, primaryText)
                views.setTextColor(R.id.widget_date_text, secondaryText)
                views.setTextColor(R.id.widget_weather_subtitle, secondaryText)

                val ws = DashboardSnapshotStore.weatherState.value
                val snap = DashboardSnapshotStore.currentWeatherSnapshot()
                if (snap != null) {
                    views.setTextViewText(R.id.widget_weather_temp, snap.temperatureDisplay)
                    views.setTextViewText(R.id.widget_weather_subtitle, buildWeatherSubtitle(snap, settings))
                    views.setImageViewBitmap(
                        R.id.widget_weather_icon,
                        WeatherIconRenderer.renderWeatherIcon(snap.conditionType, snap.isDaytime, isLight, 96)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_weather_tap_area,
                        activityPendingIntent(context, ForecastActivity.createIntent(context), 500 + appWidgetId)
                    )
                } else {
                    views.setTextViewText(R.id.widget_weather_temp, "--°")
                    val hint = when (ws) {
                        is WeatherUiState.Error -> ws.message
                        is WeatherUiState.Loading -> "Updating weather…"
                        else -> "Tap to configure weather"
                    }
                    views.setTextViewText(R.id.widget_weather_subtitle, hint)
                    views.setImageViewBitmap(
                        R.id.widget_weather_icon,
                        WeatherIconRenderer.renderWeatherIcon("PARTLY_CLOUDY", true, isLight, 96)
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_weather_tap_area,
                        activityPendingIntent(context, MainActivity.createTabIntent(context, MainActivity.TAB_WEATHER), 550 + appWidgetId)
                    )
                }
            }

            // 2. Calendar Section
            val showCalendar = settings.showCalendarSection
            views.setViewVisibility(R.id.widget_calendar_section, if (showCalendar) View.VISIBLE else View.GONE)
            if (showCalendar) {
                val hasPerm = CalendarRepository.hasCalendarPermission(context)
                val events = if (hasPerm) DashboardSnapshotStore.events.value.take(settings.calendarEventCount) else emptyList()
                val is24h = DateFormat.is24HourFormat(context)
                val rowIds = intArrayOf(R.id.widget_cal_row_0, R.id.widget_cal_row_1, R.id.widget_cal_row_2, R.id.widget_cal_row_3)
                val dotIds = intArrayOf(R.id.widget_cal_dot_0, R.id.widget_cal_dot_1, R.id.widget_cal_dot_2, R.id.widget_cal_dot_3)
                val titleIds = intArrayOf(R.id.widget_cal_title_0, R.id.widget_cal_title_1, R.id.widget_cal_title_2, R.id.widget_cal_title_3)
                val timeIds = intArrayOf(R.id.widget_cal_time_0, R.id.widget_cal_time_1, R.id.widget_cal_time_2, R.id.widget_cal_time_3)

                for (i in 0 until 4) {
                    val ev = events.getOrNull(i)
                    if (ev != null) {
                        views.setViewVisibility(rowIds[i], View.VISIBLE)
                        views.setInt(dotIds[i], "setColorFilter", ev.displayColor or (0xFF shl 24))
                        views.setTextViewText(titleIds[i], ev.title)
                        views.setTextColor(titleIds[i], primaryText)
                        views.setTextViewText(timeIds[i], CalendarRepository.formatEventSchedule(ev, is24h))
                        views.setTextColor(timeIds[i], secondaryText)
                        val evIntent = Intent(context, DashboardWidgetProvider::class.java).apply {
                            action = ACTION_OPEN_EVENT
                            putExtra(EXTRA_EVENT_ID, ev.eventId)
                            putExtra(EXTRA_EVENT_BEGIN, ev.beginMillis)
                            putExtra(EXTRA_EVENT_END, ev.endMillis)
                        }
                        views.setOnClickPendingIntent(
                            rowIds[i],
                            PendingIntent.getBroadcast(
                                context,
                                600 + appWidgetId * 10 + i,
                                evIntent,
                                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                            )
                        )
                    } else {
                        views.setViewVisibility(rowIds[i], View.GONE)
                    }
                }

                if (events.isEmpty()) {
                    views.setViewVisibility(R.id.widget_cal_empty, View.VISIBLE)
                    views.setTextColor(R.id.widget_cal_empty, secondaryText)
                    views.setTextViewText(
                        R.id.widget_cal_empty,
                        if (hasPerm) "No upcoming events" else "Tap to allow Calendar access"
                    )
                    views.setOnClickPendingIntent(
                        R.id.widget_cal_empty,
                        if (hasPerm) {
                            broadcastPendingIntent(context, ACTION_OPEN_CALENDAR, 700 + appWidgetId)
                        } else {
                            activityPendingIntent(context, MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW), 700 + appWidgetId)
                        }
                    )
                } else {
                    views.setViewVisibility(R.id.widget_cal_empty, View.GONE)
                }
            }

            val showTopHalf = showWeather || showCalendar
            val showNotifs = settings.showNotificationsSection
            views.setViewVisibility(R.id.widget_divider, if (showTopHalf && showNotifs) View.VISIBLE else View.GONE)

            // 3. Notifications Section
            views.setViewVisibility(R.id.widget_notifications_header, if (showNotifs) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_notifications_body, if (showNotifs) View.VISIBLE else View.GONE)
            if (showNotifs) {
                val hasNotifPerm = NotificationHub.hasNotificationAccess(context)
                val visibleNotifs = NotificationHub.visibleNotificationsForWidget(context)
                val snoozedCount = NotificationSnoozeStore.entriesFlow.value.size
                val hdrTitle = buildString {
                    append("Notifications")
                    if (visibleNotifs.isNotEmpty()) append(" (${visibleNotifs.size})")
                    if (snoozedCount > 0) append(" • $snoozedCount snoozed")
                }
                views.setTextViewText(R.id.widget_notifications_title, hdrTitle)
                views.setTextColor(R.id.widget_notifications_title, secondaryText)
                views.setViewVisibility(
                    R.id.widget_btn_clear_all,
                    if (visibleNotifs.any { it.isClearable && !it.isOngoing && !it.isMedia }) View.VISIBLE else View.GONE
                )

                val svcIntent = Intent(context, DashboardWidgetService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
                }
                @Suppress("DEPRECATION")
                views.setRemoteAdapter(R.id.widget_notifications_list, svcIntent)
                views.setEmptyView(R.id.widget_notifications_list, R.id.widget_notifications_empty)

                views.setTextColor(R.id.widget_notifications_empty, secondaryText)
                views.setTextViewText(
                    R.id.widget_notifications_empty,
                    if (hasNotifPerm) "All caught up" else "Tap to enable Notification access"
                )
                if (!hasNotifPerm) {
                    views.setOnClickPendingIntent(
                        R.id.widget_notifications_empty,
                        activityPendingIntent(context, MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW), 800 + appWidgetId)
                    )
                }

                val templateIntent = Intent(context, DashboardWidgetProvider::class.java)
                val templateFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val templatePi = PendingIntent.getBroadcast(context, 900 + appWidgetId, templateIntent, templateFlags)
                views.setPendingIntentTemplate(R.id.widget_notifications_list, templatePi)
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun buildWeatherSubtitle(snap: WeatherSnapshot, settings: DashboardSettings): String {
            val parts = mutableListOf<String>()
            parts.add(snap.conditionText)
            if (settings.showHighLow && snap.highDisplay != null && snap.lowDisplay != null) {
                parts.add("H:${snap.highDisplay} L:${snap.lowDisplay}")
            }
            if (settings.showFeelsLike && snap.feelsLikeDisplay != null) {
                parts.add("Feels ${snap.feelsLikeDisplay}")
            }
            if (settings.showPrecipitation && snap.precipitationChancePercent != null) {
                parts.add("${snap.precipitationChancePercent}% rain")
            }
            if (settings.showHumidity && snap.humidityPercent != null) {
                parts.add("${snap.humidityPercent}% hum")
            }
            if (settings.showWind && snap.windDisplay != null) {
                parts.add(snap.windDisplay)
            }
            if (settings.showSunriseSunset && snap.sunriseTime != null && snap.sunsetTime != null) {
                parts.add("↑${snap.sunriseTime} ↓${snap.sunsetTime}")
            }
            if (snap.locationName.isNotBlank()) {
                parts.add(snap.locationName)
            }
            return parts.joinToString(" • ")
        }

        private fun broadcastPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, DashboardWidgetProvider::class.java).apply { this.action = action }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun activityPendingIntent(context: Context, intent: Intent, reqCode: Int): PendingIntent =
            PendingIntent.getActivity(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }
}
