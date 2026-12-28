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
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.service.NotificationHub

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
        val hasTopCard = settings.showWeatherSection || settings.showCalendarSection
        if (hasTopCard && !settings.pinWeatherCalendarToTop) {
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
        WeatherCalendarBinder.bind(
            context = context,
            rv = rv,
            settings = settings,
            weatherState = weatherState,
            weatherSnapshot = weatherSnapshot,
            events = events,
            hasCalendarPerm = hasCalendarPerm,
            isLight = isLight
        ) { viewId, intent, _, _ ->
            rv.setOnClickFillInIntent(viewId, intent)
        }
        return rv
    }

    private fun bindNotificationsHeaderRow(isLight: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_item_notifications_header)
        val mutedText = if (isLight) 0xFF475569.toInt() else 0xFFB8C4D8.toInt()
        val textScale = settings.widgetTextScalePercent / 100f
        val imageScale = settings.widgetImageScalePercent / 100f

        val title = buildString {
            append("Notifications")
            if (visibleNotifs.isNotEmpty()) append(" (${visibleNotifs.size})")
            if (snoozedCount > 0) append(" • $snoozedCount snoozed")
        }
        rv.setTextViewText(R.id.nh_title, title)
        rv.setTextColor(R.id.nh_title, mutedText)
        WidgetScaleHelper.applyTextSize(rv, R.id.nh_title, 11f, textScale)

        // Show refresh only when both Weather and Calendar are hidden (otherwise Refresh lives on the top card)
        val showRefresh = !settings.showWeatherSection && !settings.showCalendarSection
        rv.setViewVisibility(R.id.nh_btn_refresh, if (showRefresh) View.VISIBLE else View.GONE)
        if (showRefresh) {
            rv.setInt(R.id.nh_btn_refresh, "setColorFilter", mutedText)
            WidgetScaleHelper.applyImageSquareSize(rv, R.id.nh_btn_refresh, 24f, imageScale)
            rv.setOnClickFillInIntent(
                R.id.nh_btn_refresh,
                Intent().apply { action = DashboardWidgetProvider.ACTION_REFRESH }
            )
        }
        return rv
    }

    private fun bindNotificationsEmptyRow(isLight: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_item_notifications_empty)
        val mutedText = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
        val textScale = settings.widgetTextScalePercent / 100f
        rv.setTextColor(R.id.ne_text, mutedText)
        WidgetScaleHelper.applyTextSize(rv, R.id.ne_text, 12f, textScale)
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
        val textScale = settings.widgetTextScalePercent / 100f
        val imageScale = settings.widgetImageScalePercent / 100f

        rv.setImageViewResource(
            R.id.row_card_bg,
            if (isLight) R.drawable.widget_card_fill_light else R.drawable.widget_card_fill_dark
        )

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
        WidgetScaleHelper.applyImageSquareSize(rv, R.id.row_app_icon, 20f, imageScale)

        val appHeader = if (item.isRulePinned) "★ ${item.appName}" else item.appName
        rv.setTextViewText(R.id.row_app_name, appHeader)
        rv.setTextColor(R.id.row_app_name, if (item.isRulePinned) visibleBorderColor else mutedText)
        WidgetScaleHelper.applyTextSize(rv, R.id.row_app_name, 10f, textScale)

        val is24h = DateFormat.is24HourFormat(context)
        rv.setTextViewText(R.id.row_time, CalendarRepository.formatLocalTime(item.postTime, is24h))
        rv.setTextColor(R.id.row_time, mutedText)
        WidgetScaleHelper.applyTextSize(rv, R.id.row_time, 10f, textScale)

        // Configurable top-left or top-right Snooze + Dismiss pill
        val canDismiss = item.isClearable && !item.isOngoing
        val showSnooze = settings.showSnoozeButton && canDismiss
        val pillBg = if (isLight) R.drawable.widget_pill_bg_light else R.drawable.widget_pill_bg_dark
        val dismissTint = if (isLight) 0xFFDC2626.toInt() else 0xFFFCA5A5.toInt()
        val isLeft = settings.quickPillPosition == QuickPillPosition.LEFT

        if (canDismiss) {
            val activePill = if (isLeft) R.id.row_quick_pill_left else R.id.row_quick_pill_right
            val inactivePill = if (isLeft) R.id.row_quick_pill_right else R.id.row_quick_pill_left
            val activeSnooze = if (isLeft) R.id.row_btn_snooze_left else R.id.row_btn_snooze_right
            val activeDismiss = if (isLeft) R.id.row_btn_dismiss_left else R.id.row_btn_dismiss_right

            rv.setViewVisibility(inactivePill, View.GONE)
            rv.setViewVisibility(activePill, View.VISIBLE)
            rv.setInt(activePill, "setBackgroundResource", pillBg)

            if (showSnooze) {
                rv.setViewVisibility(activeSnooze, View.VISIBLE)
                rv.setInt(activeSnooze, "setColorFilter", secondaryText)
                WidgetScaleHelper.applyImageSquareSize(rv, activeSnooze, 20f, imageScale)
                rv.setOnClickFillInIntent(
                    activeSnooze,
                    Intent().apply {
                        action = DashboardWidgetProvider.ACTION_SNOOZE_NOTIFICATION
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    }
                )
            } else {
                rv.setViewVisibility(activeSnooze, View.GONE)
            }

            rv.setViewVisibility(activeDismiss, View.VISIBLE)
            rv.setInt(activeDismiss, "setColorFilter", dismissTint)
            WidgetScaleHelper.applyImageSquareSize(rv, activeDismiss, 20f, imageScale)
            rv.setOnClickFillInIntent(
                activeDismiss,
                Intent().apply {
                    action = DashboardWidgetProvider.ACTION_DISMISS_NOTIFICATION
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                }
            )
        } else {
            rv.setViewVisibility(R.id.row_quick_pill_left, View.GONE)
            rv.setViewVisibility(R.id.row_quick_pill_right, View.GONE)
        }

        rv.setTextViewText(R.id.row_title, item.title)
        rv.setTextColor(R.id.row_title, primaryText)
        WidgetScaleHelper.applyTextSize(rv, R.id.row_title, 12f, textScale)

        if (item.text.isNotBlank()) {
            rv.setViewVisibility(R.id.row_text, View.VISIBLE)
            rv.setTextViewText(R.id.row_text, item.text)
            rv.setTextColor(R.id.row_text, secondaryText)
            WidgetScaleHelper.applyTextSize(rv, R.id.row_text, 11f, textScale)
        } else {
            rv.setViewVisibility(R.id.row_text, View.GONE)
        }

        rv.setOnClickFillInIntent(
            R.id.row_root,
            Intent().apply {
                action = DashboardWidgetProvider.ACTION_OPEN_NOTIFICATION
                putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
            }
        )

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
                WidgetScaleHelper.applyTextSize(rv, R.id.row_btn_reply, 10f, textScale)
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
                    WidgetScaleHelper.applyTextSize(rv, actionViewIds[slot], 10f, textScale)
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
