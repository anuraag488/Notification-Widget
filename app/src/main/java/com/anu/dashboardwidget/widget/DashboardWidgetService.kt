package com.anu.dashboardwidget.widget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.service.NotificationHub
import java.time.LocalDate

class DashboardWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        DashboardUnifiedListFactory(applicationContext)
}

private sealed interface WidgetRowItem {
    val stableId: Long
    data object WeatherCalendar : WidgetRowItem {
        override val stableId: Long = -1001L
    }
    data object NotificationsHeader : WidgetRowItem {
        override val stableId: Long = -1002L
    }
    data class NotificationCard(val item: ActiveNotificationItem) : WidgetRowItem {
        override val stableId: Long = item.key.hashCode().toLong() and 0x7FFFFFFFL
    }
    data object NotificationsEmpty : WidgetRowItem {
        override val stableId: Long = -1003L
    }
}

private class DashboardUnifiedListFactory(
    private val context: Context
) : RemoteViewsService.RemoteViewsFactory {

    private var rows: List<WidgetRowItem> = emptyList()
    private var settings: DashboardSettings = DashboardSettings()
    private var weatherState: WeatherUiState = WeatherUiState.Idle
    private var weatherSnapshot: WeatherSnapshot? = null
    private var events: List<UpcomingCalendarEvent> = emptyList()
    private var visibleNotifs: List<ActiveNotificationItem> = emptyList()
    private var snoozedCount: Int = 0
    private var hasCalendarPerm: Boolean = false
    private var hasNotifPerm: Boolean = false

    override fun onCreate() = reload()
    override fun onDataSetChanged() = reload()

    private fun reload() {
        settings = SettingsStore.ensureLoaded(context).settings
        DashboardSnapshotStore.ensureLoaded(context)
        NotificationSnoozeStore.ensureLoaded(context)

        weatherState = DashboardSnapshotStore.weatherState.value
        weatherSnapshot = DashboardSnapshotStore.currentWeatherSnapshot()
        hasCalendarPerm = CalendarRepository.hasCalendarPermission(context)
        events = if (hasCalendarPerm) DashboardSnapshotStore.events.value.take(settings.calendarEventCount) else emptyList()
        hasNotifPerm = NotificationHub.hasNotificationAccess(context)
        visibleNotifs = if (settings.showNotificationsSection) NotificationHub.visibleNotificationsForWidget(context) else emptyList()
        snoozedCount = NotificationSnoozeStore.entriesFlow.value.size

        val built = ArrayList<WidgetRowItem>(visibleNotifs.size + 3)
        if (settings.showWeatherSection || settings.showCalendarSection) {
            built.add(WidgetRowItem.WeatherCalendar)
        }
        if (settings.showNotificationsSection) {
            built.add(WidgetRowItem.NotificationsHeader)
            if (visibleNotifs.isEmpty()) {
                built.add(WidgetRowItem.NotificationsEmpty)
            } else {
                visibleNotifs.forEach { built.add(WidgetRowItem.NotificationCard(it)) }
            }
        }
        rows = built
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    override fun getViewTypeCount(): Int = 4

    override fun getViewAt(position: Int): RemoteViews {
        val row = rows.getOrNull(position) ?: return RemoteViews(context.packageName, R.layout.widget_item_notifications_empty)
        val isLight = DashboardWidgetProvider.resolveIsLight(context, settings.themeMode)
        return when (row) {
            WidgetRowItem.WeatherCalendar -> bindWeatherCalendarRow(isLight)
            WidgetRowItem.NotificationsHeader -> bindNotificationsHeaderRow(isLight)
            is WidgetRowItem.NotificationCard -> bindNotificationCardRow(row.item, isLight)
            WidgetRowItem.NotificationsEmpty -> bindNotificationsEmptyRow(isLight)
        }
    }

    private fun bindWeatherCalendarRow(isLight: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_item_weather_calendar)
        val primaryText = if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        val secondaryText = if (isLight) 0xFF334155.toInt() else 0xFFCBD5E1.toInt()
        val mutedText = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
        val dividerColor = if (isLight) 0x220F172A else 0x28FFFFFF
        val accentColor = settings.accentOption.colorArgb

        rv.setImageViewResource(
            R.id.wc_card_bg,
            if (isLight) R.drawable.widget_wc_card_light else R.drawable.widget_wc_card_dark
        )

        val showWeather = settings.showWeatherSection
        val showCalendar = settings.showCalendarSection
        rv.setViewVisibility(R.id.wc_weather_pane, if (showWeather) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.wc_calendar_pane, if (showCalendar) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.wc_vertical_divider, if (showWeather && showCalendar) View.VISIBLE else View.GONE)
        rv.setInt(R.id.wc_vertical_divider, "setBackgroundColor", dividerColor)

        // Left Pane: Weather (Minimal Launcher compact 50% layout)
        if (showWeather) {
            rv.setTextColor(R.id.wc_weather_location, mutedText)
            rv.setTextColor(R.id.wc_weather_temp, primaryText)
            rv.setTextColor(R.id.wc_weather_condition, primaryText)
            rv.setTextColor(R.id.wc_weather_line1, secondaryText)
            rv.setTextColor(R.id.wc_weather_line2, mutedText)
            rv.setInt(R.id.wc_btn_refresh, "setColorFilter", mutedText)
            rv.setInt(R.id.wc_btn_settings, "setColorFilter", mutedText)

            rv.setOnClickFillInIntent(
                R.id.wc_btn_refresh,
                Intent().apply { action = DashboardWidgetProvider.ACTION_REFRESH }
            )
            rv.setOnClickFillInIntent(
                R.id.wc_btn_settings,
                Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_SETTINGS }
            )

            val snap = weatherSnapshot
            if (snap != null) {
                rv.setTextViewText(R.id.wc_weather_location, snap.locationName.ifBlank { "Weather" })
                rv.setTextViewText(R.id.wc_weather_temp, snap.temperatureDisplay)
                rv.setTextViewText(R.id.wc_weather_condition, snap.conditionText)
                rv.setImageViewBitmap(
                    R.id.wc_weather_icon,
                    WeatherIconRenderer.renderWeatherIcon(snap.conditionType, snap.isDaytime, isLight, 90)
                )

                val line1Parts = buildList {
                    if (settings.showFeelsLike && snap.feelsLikeDisplay != null) {
                        add("Feels ${snap.feelsLikeDisplay}")
                    }
                    if (settings.showHighLow && snap.highDisplay != null && snap.lowDisplay != null) {
                        add("H:${snap.highDisplay} L:${snap.lowDisplay}")
                    }
                }
                val line2Parts = buildList {
                    if (settings.showPrecipitation && snap.precipitationChancePercent != null) {
                        add("Rain ${snap.precipitationChancePercent}%")
                    }
                    if (settings.showHumidity && snap.humidityPercent != null) {
                        add("Hum ${snap.humidityPercent}%")
                    }
                    if (settings.showWind && snap.windDisplay != null) {
                        add(snap.windDisplay)
                    }
                    if (settings.showSunriseSunset && snap.sunriseTime != null && snap.sunsetTime != null) {
                        add("↑${snap.sunriseTime} ↓${snap.sunsetTime}")
                    }
                }

                if (line1Parts.isNotEmpty()) {
                    rv.setViewVisibility(R.id.wc_weather_line1, View.VISIBLE)
                    rv.setTextViewText(R.id.wc_weather_line1, line1Parts.joinToString(" • "))
                } else {
                    rv.setViewVisibility(R.id.wc_weather_line1, View.GONE)
                }
                if (line2Parts.isNotEmpty()) {
                    rv.setViewVisibility(R.id.wc_weather_line2, View.VISIBLE)
                    rv.setTextViewText(R.id.wc_weather_line2, line2Parts.joinToString(" • "))
                } else {
                    rv.setViewVisibility(R.id.wc_weather_line2, View.GONE)
                }

                rv.setOnClickFillInIntent(
                    R.id.wc_weather_tap_area,
                    Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_FORECAST }
                )
            } else {
                rv.setTextViewText(R.id.wc_weather_location, "Weather")
                rv.setTextViewText(R.id.wc_weather_temp, "--°")
                val hint = when (val ws = weatherState) {
                    is WeatherUiState.Error -> ws.message
                    is WeatherUiState.Loading -> "Updating…"
                    else -> "Tap to configure"
                }
                rv.setTextViewText(R.id.wc_weather_condition, hint)
                rv.setImageViewBitmap(
                    R.id.wc_weather_icon,
                    WeatherIconRenderer.renderWeatherIcon("PARTLY_CLOUDY", true, isLight, 90)
                )
                rv.setViewVisibility(R.id.wc_weather_line1, View.GONE)
                rv.setViewVisibility(R.id.wc_weather_line2, View.GONE)
                rv.setOnClickFillInIntent(
                    R.id.wc_weather_tap_area,
                    Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_WEATHER_SETTINGS }
                )
            }
        }

        // Right Pane: Calendar (Minimal Launcher CalendarSidePane layout)
        if (showCalendar) {
            rv.setInt(R.id.wc_cal_icon, "setColorFilter", accentColor)
            rv.setTextViewText(R.id.wc_cal_date, CalendarRepository.formatDayMonthDay(LocalDate.now()))
            rv.setTextColor(R.id.wc_cal_date, primaryText)
            rv.setOnClickFillInIntent(
                R.id.wc_cal_header,
                Intent().apply {
                    action = if (hasCalendarPerm) DashboardWidgetProvider.ACTION_OPEN_CALENDAR
                    else DashboardWidgetProvider.ACTION_OPEN_OVERVIEW
                }
            )

            val is24h = DateFormat.is24HourFormat(context)
            val useCompact = showWeather
            val rowIds = intArrayOf(R.id.wc_cal_row_0, R.id.wc_cal_row_1, R.id.wc_cal_row_2, R.id.wc_cal_row_3)
            val barIds = intArrayOf(R.id.wc_cal_bar_0, R.id.wc_cal_bar_1, R.id.wc_cal_bar_2, R.id.wc_cal_bar_3)
            val titleIds = intArrayOf(R.id.wc_cal_title_0, R.id.wc_cal_title_1, R.id.wc_cal_title_2, R.id.wc_cal_title_3)
            val timeIds = intArrayOf(R.id.wc_cal_time_0, R.id.wc_cal_time_1, R.id.wc_cal_time_2, R.id.wc_cal_time_3)

            for (i in 0 until 4) {
                val ev = events.getOrNull(i)
                if (ev != null) {
                    rv.setViewVisibility(rowIds[i], View.VISIBLE)
                    val barColor = if (ev.displayColor != 0) (ev.displayColor or (0xFF shl 24)) else accentColor
                    rv.setInt(barIds[i], "setColorFilter", barColor)
                    rv.setTextViewText(titleIds[i], ev.title)
                    rv.setTextColor(titleIds[i], primaryText)
                    val sched = if (useCompact) {
                        CalendarRepository.formatCompactEventSchedule(ev, is24h)
                    } else {
                        CalendarRepository.formatEventSchedule(ev, is24h)
                    }
                    rv.setTextViewText(timeIds[i], sched)
                    rv.setTextColor(timeIds[i], mutedText)
                    rv.setOnClickFillInIntent(
                        rowIds[i],
                        Intent().apply {
                            action = DashboardWidgetProvider.ACTION_OPEN_EVENT
                            putExtra(DashboardWidgetProvider.EXTRA_EVENT_ID, ev.eventId)
                            putExtra(DashboardWidgetProvider.EXTRA_EVENT_BEGIN, ev.beginMillis)
                            putExtra(DashboardWidgetProvider.EXTRA_EVENT_END, ev.endMillis)
                        }
                    )
                } else {
                    rv.setViewVisibility(rowIds[i], View.GONE)
                }
            }

            if (events.isEmpty()) {
                rv.setViewVisibility(R.id.wc_cal_empty, View.VISIBLE)
                rv.setTextColor(R.id.wc_cal_empty, mutedText)
                rv.setTextViewText(
                    R.id.wc_cal_empty,
                    if (hasCalendarPerm) "No upcoming events" else "Tap to allow Calendar access"
                )
                rv.setOnClickFillInIntent(
                    R.id.wc_cal_empty,
                    Intent().apply {
                        action = if (hasCalendarPerm) DashboardWidgetProvider.ACTION_OPEN_CALENDAR
                        else DashboardWidgetProvider.ACTION_OPEN_OVERVIEW
                    }
                )
            } else {
                rv.setViewVisibility(R.id.wc_cal_empty, View.GONE)
            }
        }

        return rv
    }

    private fun bindNotificationsHeaderRow(isLight: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_item_notifications_header)
        val mutedText = if (isLight) 0xFF475569.toInt() else 0xFFB8C4D8.toInt()

        val title = buildString {
            append("Notifications")
            if (visibleNotifs.isNotEmpty()) append(" (${visibleNotifs.size})")
            if (snoozedCount > 0) append(" • $snoozedCount snoozed")
        }
        rv.setTextViewText(R.id.nh_title, title)
        rv.setTextColor(R.id.nh_title, mutedText)

        rv.setInt(R.id.nh_btn_history, "setColorFilter", mutedText)
        rv.setInt(R.id.nh_btn_clear_all, "setColorFilter", mutedText)
        rv.setInt(R.id.nh_btn_settings, "setColorFilter", mutedText)

        rv.setOnClickFillInIntent(
            R.id.nh_btn_history,
            Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_HISTORY }
        )

        val hasClearable = visibleNotifs.any { it.isClearable && !it.isOngoing && !it.isMedia }
        rv.setViewVisibility(R.id.nh_btn_clear_all, if (hasClearable) View.VISIBLE else View.GONE)
        rv.setOnClickFillInIntent(
            R.id.nh_btn_clear_all,
            Intent().apply { action = DashboardWidgetProvider.ACTION_CLEAR_ALL }
        )

        // Expose settings shortcut here if Weather header is disabled
        rv.setViewVisibility(R.id.nh_btn_settings, if (!settings.showWeatherSection) View.VISIBLE else View.GONE)
        rv.setOnClickFillInIntent(
            R.id.nh_btn_settings,
            Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_SETTINGS }
        )
        return rv
    }

    private fun bindNotificationsEmptyRow(isLight: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_item_notifications_empty)
        val mutedText = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
        rv.setTextColor(R.id.ne_text, mutedText)
        rv.setTextViewText(
            R.id.ne_text,
            if (hasNotifPerm) "All caught up" else "Tap to enable Notification access"
        )
        if (!hasNotifPerm) {
            rv.setOnClickFillInIntent(
                R.id.ne_text,
                Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_OVERVIEW }
            )
        }
        return rv
    }

    private fun bindNotificationCardRow(item: ActiveNotificationItem, isLight: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_notification_row)

        val primaryText = if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        val secondaryText = if (isLight) 0xFF475569.toInt() else 0xFFCBD5E1.toInt()
        val mutedText = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
        val accentColor = settings.accentOption.colorArgb

        // Card fill
        rv.setImageViewResource(
            R.id.row_card_bg,
            if (isLight) R.drawable.widget_card_fill_light else R.drawable.widget_card_fill_dark
        )

        // Card colored border: Rule Highlight > Notification.color > Extracted App Icon dominant color > Default accent
        val rawBorderColor = item.ruleHighlightColorArgb
            ?: item.accentColorArgb
            ?: accentColor
        val visibleBorderColor = adjustBorderColorForContrast(rawBorderColor, isLight)
        rv.setInt(R.id.row_card_border, "setColorFilter", visibleBorderColor)

        if (item.appIconBitmap != null) {
            rv.setImageViewBitmap(R.id.row_app_icon, item.appIconBitmap)
        } else {
            rv.setImageViewResource(R.id.row_app_icon, R.drawable.ic_notifications)
        }

        val appHeader = if (item.isRulePinned) "★ ${item.appName}" else item.appName
        rv.setTextViewText(R.id.row_app_name, appHeader)
        rv.setTextColor(R.id.row_app_name, if (item.isRulePinned) visibleBorderColor else mutedText)

        val is24h = DateFormat.is24HourFormat(context)
        rv.setTextViewText(R.id.row_time, CalendarRepository.formatLocalTime(item.postTime, is24h))
        rv.setTextColor(R.id.row_time, mutedText)

        // Top-right Snooze + Dismiss pill
        val canDismiss = item.isClearable && !item.isOngoing
        val showSnooze = settings.showSnoozeButton && canDismiss
        if (canDismiss) {
            rv.setViewVisibility(R.id.row_quick_pill, View.VISIBLE)
            rv.setInt(
                R.id.row_quick_pill,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_pill_bg_light else R.drawable.widget_pill_bg_dark
            )
            if (showSnooze) {
                rv.setViewVisibility(R.id.row_btn_snooze, View.VISIBLE)
                rv.setInt(R.id.row_btn_snooze, "setColorFilter", secondaryText)
                rv.setOnClickFillInIntent(
                    R.id.row_btn_snooze,
                    Intent().apply {
                        action = DashboardWidgetProvider.ACTION_SNOOZE_NOTIFICATION
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    }
                )
            } else {
                rv.setViewVisibility(R.id.row_btn_snooze, View.GONE)
            }

            rv.setViewVisibility(R.id.row_btn_dismiss, View.VISIBLE)
            rv.setInt(
                R.id.row_btn_dismiss,
                "setColorFilter",
                if (isLight) 0xFFDC2626.toInt() else 0xFFFCA5A5.toInt()
            )
            rv.setOnClickFillInIntent(
                R.id.row_btn_dismiss,
                Intent().apply {
                    action = DashboardWidgetProvider.ACTION_DISMISS_NOTIFICATION
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                }
            )
        } else {
            rv.setViewVisibility(R.id.row_quick_pill, View.GONE)
        }

        rv.setTextViewText(R.id.row_title, item.title)
        rv.setTextColor(R.id.row_title, primaryText)

        if (item.text.isNotBlank()) {
            rv.setViewVisibility(R.id.row_text, View.VISIBLE)
            rv.setTextViewText(R.id.row_text, item.text)
            rv.setTextColor(R.id.row_text, secondaryText)
        } else {
            rv.setViewVisibility(R.id.row_text, View.GONE)
        }

        // Tap card body -> open notification
        rv.setOnClickFillInIntent(
            R.id.row_root,
            Intent().apply {
                action = DashboardWidgetProvider.ACTION_OPEN_NOTIFICATION
                putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
            }
        )

        // Bottom bar: Reply + up to 2 notification actions
        val showActions = settings.showNotificationActions
        val replyIdx = if (showActions) item.actions.indexOfFirst { it.hasRemoteInput } else -1
        val nonReplyIndices = if (showActions) {
            item.actions.indices.filter { !item.actions[it].hasRemoteInput }.take(2)
        } else {
            emptyList()
        }

        if (replyIdx < 0 && nonReplyIndices.isEmpty()) {
            rv.setViewVisibility(R.id.row_actions_bar, View.GONE)
        } else {
            rv.setViewVisibility(R.id.row_actions_bar, View.VISIBLE)
            val chipBg = if (isLight) R.drawable.widget_chip_bg_light else R.drawable.widget_chip_bg

            if (replyIdx >= 0) {
                rv.setViewVisibility(R.id.row_btn_reply, View.VISIBLE)
                rv.setInt(R.id.row_btn_reply, "setBackgroundResource", chipBg)
                rv.setTextColor(R.id.row_btn_reply, visibleBorderColor)
                rv.setOnClickFillInIntent(
                    R.id.row_btn_reply,
                    Intent().apply {
                        action = DashboardWidgetProvider.ACTION_TRIGGER_NOTIF_ACTION
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                        putExtra(DashboardWidgetProvider.EXTRA_ACTION_INDEX, replyIdx)
                    }
                )
            } else {
                rv.setViewVisibility(R.id.row_btn_reply, View.GONE)
            }

            val actionViewIds = intArrayOf(R.id.row_btn_action1, R.id.row_btn_action2)
            for (slot in actionViewIds.indices) {
                val actIdx = nonReplyIndices.getOrNull(slot)
                if (actIdx != null) {
                    val act = item.actions[actIdx]
                    rv.setViewVisibility(actionViewIds[slot], View.VISIBLE)
                    rv.setInt(actionViewIds[slot], "setBackgroundResource", chipBg)
                    rv.setTextViewText(actionViewIds[slot], act.title)
                    rv.setTextColor(actionViewIds[slot], primaryText)
                    rv.setOnClickFillInIntent(
                        actionViewIds[slot],
                        Intent().apply {
                            action = DashboardWidgetProvider.ACTION_TRIGGER_NOTIF_ACTION
                            putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                            putExtra(DashboardWidgetProvider.EXTRA_ACTION_INDEX, actIdx)
                        }
                    )
                } else {
                    rv.setViewVisibility(actionViewIds[slot], View.GONE)
                }
            }
        }

        return rv
    }

    private fun adjustBorderColorForContrast(colorArgb: Int, isLight: Boolean): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(colorArgb or (0xFF shl 24), hsv)
        if (isLight) {
            hsv[2] = hsv[2].coerceAtMost(0.76f)
            if (hsv[1] > 0.15f) hsv[1] = hsv[1].coerceAtLeast(0.45f)
        } else {
            hsv[2] = hsv[2].coerceAtLeast(0.56f)
            if (hsv[1] > 0.15f) hsv[1] = hsv[1].coerceAtLeast(0.38f)
        }
        return Color.HSVToColor(0xFF, hsv)
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getItemId(position: Int): Long = rows.getOrNull(position)?.stableId ?: position.toLong()
    override fun hasStableIds(): Boolean = true
}
