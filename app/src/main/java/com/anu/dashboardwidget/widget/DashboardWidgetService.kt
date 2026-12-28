package com.anu.dashboardwidget.widget

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.service.NotificationHub

class DashboardWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        DashboardNotificationListFactory(applicationContext)
}

private class DashboardNotificationListFactory(
    private val context: Context
) : RemoteViewsService.RemoteViewsFactory {

    private var items: List<ActiveNotificationItem> = emptyList()
    private var settings: DashboardSettings = DashboardSettings()

    override fun onCreate() = reload()
    override fun onDataSetChanged() = reload()

    private fun reload() {
        settings = SettingsStore.ensureLoaded(context).settings
        items = NotificationHub.visibleNotificationsForWidget(context)
    }

    override fun onDestroy() {
        items = emptyList()
    }

    override fun getCount(): Int = items.size

    override fun getViewAt(position: Int): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_notification_row)
        val item = items.getOrNull(position) ?: return rv

        val isLight = DashboardWidgetProvider.resolveIsLight(context, settings.themeMode)
        val primaryText = if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        val secondaryText = if (isLight) 0xFF475569.toInt() else 0xFFCBD5E1.toInt()
        val mutedText = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
        val accentText = settings.accentOption.colorArgb

        val barColor = item.ruleHighlightColorArgb ?: if (item.isRulePinned) accentText else null
        if (barColor != null) {
            rv.setViewVisibility(R.id.row_highlight_bar, View.VISIBLE)
            rv.setInt(R.id.row_highlight_bar, "setBackgroundColor", barColor or (0xFF shl 24))
        } else {
            rv.setViewVisibility(R.id.row_highlight_bar, View.GONE)
        }

        if (item.appIconBitmap != null) {
            rv.setImageViewBitmap(R.id.row_app_icon, item.appIconBitmap)
        } else {
            rv.setImageViewResource(R.id.row_app_icon, R.drawable.ic_notifications)
        }

        val appHeader = if (item.isRulePinned) "★ ${item.appName}" else item.appName
        rv.setTextViewText(R.id.row_app_name, appHeader)
        rv.setTextColor(R.id.row_app_name, if (item.isRulePinned) accentText else mutedText)

        val is24h = DateFormat.is24HourFormat(context)
        rv.setTextViewText(R.id.row_time, CalendarRepository.formatLocalTime(item.postTime, is24h))
        rv.setTextColor(R.id.row_time, mutedText)

        rv.setTextViewText(R.id.row_title, item.title)
        rv.setTextColor(R.id.row_title, primaryText)

        if (item.text.isNotBlank()) {
            rv.setViewVisibility(R.id.row_text, View.VISIBLE)
            rv.setTextViewText(R.id.row_text, item.text)
            rv.setTextColor(R.id.row_text, secondaryText)
        } else {
            rv.setViewVisibility(R.id.row_text, View.GONE)
        }

        val openFill = Intent().apply {
            action = DashboardWidgetProvider.ACTION_OPEN_NOTIFICATION
            putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
        }
        rv.setOnClickFillInIntent(R.id.row_root, openFill)

        val showActions = settings.showNotificationActions
        val replyIdx = item.actions.indexOfFirst { it.hasRemoteInput }
        val nonReplyIdx = item.actions.indexOfFirst { !it.hasRemoteInput }
        val canDismiss = item.isClearable && !item.isOngoing
        val showSnooze = settings.showSnoozeButton && canDismiss

        if (!showActions && !canDismiss) {
            rv.setViewVisibility(R.id.row_actions_bar, View.GONE)
        } else {
            rv.setViewVisibility(R.id.row_actions_bar, View.VISIBLE)

            if (showActions && replyIdx >= 0) {
                rv.setViewVisibility(R.id.row_btn_reply, View.VISIBLE)
                rv.setTextColor(R.id.row_btn_reply, accentText)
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

            if (showActions && nonReplyIdx >= 0) {
                val act = item.actions[nonReplyIdx]
                rv.setViewVisibility(R.id.row_btn_action1, View.VISIBLE)
                rv.setTextViewText(R.id.row_btn_action1, act.title)
                rv.setTextColor(R.id.row_btn_action1, primaryText)
                rv.setOnClickFillInIntent(
                    R.id.row_btn_action1,
                    Intent().apply {
                        action = DashboardWidgetProvider.ACTION_TRIGGER_NOTIF_ACTION
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                        putExtra(DashboardWidgetProvider.EXTRA_ACTION_INDEX, nonReplyIdx)
                    }
                )
            } else {
                rv.setViewVisibility(R.id.row_btn_action1, View.GONE)
            }

            if (showSnooze) {
                rv.setViewVisibility(R.id.row_btn_snooze, View.VISIBLE)
                rv.setTextColor(R.id.row_btn_snooze, secondaryText)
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

            if (canDismiss) {
                rv.setViewVisibility(R.id.row_btn_dismiss, View.VISIBLE)
                rv.setOnClickFillInIntent(
                    R.id.row_btn_dismiss,
                    Intent().apply {
                        action = DashboardWidgetProvider.ACTION_DISMISS_NOTIFICATION
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    }
                )
            } else {
                rv.setViewVisibility(R.id.row_btn_dismiss, View.GONE)
            }
        }

        return rv
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = items.getOrNull(position)?.key?.hashCode()?.toLong() ?: position.toLong()
    override fun hasStableIds(): Boolean = true
}
