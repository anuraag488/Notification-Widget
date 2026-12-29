package com.anu.dashboardwidget.widget

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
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
import com.anu.dashboardwidget.model.DashboardDefaults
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
    data class NotificationCard(val item: ActiveNotificationItem) : WidgetRowItem {
        override val stableId: Long = item.key.hashCode().toLong() and 0x7FFFFFFFL
    }
    data class MoreNotifications(val hiddenCount: Int) : WidgetRowItem {
        override val stableId: Long = -1002L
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

        val batch = if (settings.showNotificationsSection) {
            NotificationHub.widgetNotificationBatch(context)
        } else {
            NotificationHub.WidgetNotificationBatch(emptyList(), 0, 0, false)
        }

        val built = ArrayList<WidgetRowItem>(batch.visible.size + 3)
        val hasTopCard = settings.showWeatherSection || settings.showCalendarSection
        if (hasTopCard && !settings.pinWeatherCalendarToTop) {
            built.add(WidgetRowItem.WeatherCalendar)
        }
        if (settings.showNotificationsSection) {
            if (batch.visible.isEmpty()) {
                built.add(WidgetRowItem.NotificationsEmpty)
            } else {
                batch.visible.forEach { built.add(WidgetRowItem.NotificationCard(it)) }
                if (batch.hiddenCount > 0) {
                    built.add(WidgetRowItem.MoreNotifications(batch.hiddenCount))
                }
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
            is WidgetRowItem.NotificationCard -> bindNotificationCardRow(row.item, isLight)
            is WidgetRowItem.MoreNotifications -> bindMoreNotificationsRow(row.hiddenCount, isLight)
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

    private fun bindMoreNotificationsRow(hiddenCount: Int, isLight: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_item_notifications_more)
        val defaultMuted = if (isLight) 0xFF475569.toInt() else 0xFFB8C4D8.toInt()
        val textColor = settings.notifMetaColorArgb ?: defaultMuted
        val label = "$hiddenCount more notification${if (hiddenCount == 1) "" else "s"}"
        rv.setTextViewText(R.id.nm_text, label)
        rv.setTextColor(R.id.nm_text, textColor)
        WidgetScaleHelper.setTextSp(rv, R.id.nm_text, (settings.notifMetaTextSp + 1).toFloat())
        rv.setOnClickFillInIntent(
            R.id.nm_text,
            Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_OVERVIEW }
        )
        return rv
    }

    private fun bindNotificationsEmptyRow(isLight: Boolean): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_item_notifications_empty)
        val defaultMuted = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
        rv.setTextColor(R.id.ne_text, settings.notifBodyColorArgb ?: defaultMuted)
        WidgetScaleHelper.setTextSp(rv, R.id.ne_text, settings.notifBodyTextSp.toFloat())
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

        val defaultPrimary = if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        val defaultSecondary = if (isLight) 0xFF475569.toInt() else 0xFFCBD5E1.toInt()
        val defaultMuted = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
        val accentColor = settings.accentOption.colorArgb

        val titleColor = settings.notifTitleColorArgb ?: defaultPrimary
        val bodyColor = settings.notifBodyColorArgb ?: defaultSecondary
        val metaColor = settings.notifMetaColorArgb ?: defaultMuted
        // Action buttons NEVER use notification color — only user's action button color or theme primary!
        val actionTextColor = settings.notifActionTextColorArgb ?: defaultPrimary

        val titleSp = settings.notifTitleTextSp.toFloat()
        val bodySp = settings.notifBodyTextSp.toFloat()
        val metaSp = settings.notifMetaTextSp.toFloat()
        val actionSp = settings.notifActionTextSp.toFloat()
        val appIconDp = settings.notifAppIconSizeDp.toFloat()
        val pillIconDp = settings.notifQuickPillIconSizeDp.toFloat()
        val largeIconDp = settings.notifLargeIconSizeDp.toFloat()
        val bigPicHeightDp = settings.notifBigPictureHeightDp.toFloat()

        // Card fill + colored border using crisp corner-radius drawables
        rv.setImageViewResource(R.id.row_card_bg, WidgetCardDrawables.notifFill(isLight, settings.cardCornerRadiusDp))
        rv.setImageViewResource(R.id.row_card_border, WidgetCardDrawables.notifBorder(settings.cardCornerRadiusDp))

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
        WidgetScaleHelper.setSquareDp(rv, R.id.row_app_icon, appIconDp)

        val appHeader = buildString {
            if (item.isRulePinned) append("★ ")
            if (item.callInfo != null) append(if (item.callInfo.isVideo) "Video • " else "Call • ")
            append(item.appName)
            if (item.subText.isNotBlank() && !item.subText.equals(item.appName, ignoreCase = true)) {
                append(" • ")
                append(item.subText)
            }
        }
        rv.setTextViewText(R.id.row_app_name, appHeader)
        rv.setTextColor(
            R.id.row_app_name,
            settings.notifMetaColorArgb ?: if (item.isRulePinned || item.callInfo != null) visibleBorderColor else defaultMuted
        )
        WidgetScaleHelper.setTextSp(rv, R.id.row_app_name, metaSp)

        // Live Chronometer or formatted timestamp
        val chrono = item.chronometer
        if (chrono != null) {
            val baseElapsed = SystemClock.elapsedRealtime() + (chrono.baseWhenMillis - System.currentTimeMillis())
            rv.setViewVisibility(R.id.row_chronometer, View.VISIBLE)
            rv.setViewVisibility(R.id.row_time, View.GONE)
            rv.setChronometer(R.id.row_chronometer, baseElapsed, null, true)
            rv.setChronometerCountDown(R.id.row_chronometer, chrono.isCountDown)
            rv.setTextColor(R.id.row_chronometer, settings.notifMetaColorArgb ?: visibleBorderColor)
            WidgetScaleHelper.setTextSp(rv, R.id.row_chronometer, metaSp)
        } else {
            rv.setViewVisibility(R.id.row_chronometer, View.GONE)
            rv.setViewVisibility(R.id.row_time, View.VISIBLE)
            val is24h = DateFormat.is24HourFormat(context)
            rv.setTextViewText(R.id.row_time, CalendarRepository.formatLocalTime(item.postTime, is24h))
            rv.setTextColor(R.id.row_time, metaColor)
            WidgetScaleHelper.setTextSp(rv, R.id.row_time, metaSp)
        }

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
                rv.setInt(activeSnooze, "setColorFilter", defaultSecondary)
                WidgetScaleHelper.setSquareDp(rv, activeSnooze, pillIconDp)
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
            WidgetScaleHelper.setSquareDp(rv, activeDismiss, pillIconDp)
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

        // Title + Body
        val fullText = settings.showFullNotificationText
        rv.setTextViewText(R.id.row_title, item.title)
        rv.setTextColor(R.id.row_title, titleColor)
        WidgetScaleHelper.setTextSp(rv, R.id.row_title, titleSp)
        rv.setInt(R.id.row_title, "setMaxLines", if (fullText) 6 else 1)

        val formattedBody = formatBodyText(item, fullText)
        if (formattedBody.isNotBlank()) {
            rv.setViewVisibility(R.id.row_text, View.VISIBLE)
            rv.setTextViewText(R.id.row_text, formattedBody)
            rv.setTextColor(R.id.row_text, bodyColor)
            WidgetScaleHelper.setTextSp(rv, R.id.row_text, bodySp)
            rv.setInt(R.id.row_text, "setMaxLines", if (fullText) 40 else 2)
        } else {
            rv.setViewVisibility(R.id.row_text, View.GONE)
        }

        // Large icon / album art / contact avatar
        if (item.largeIconBitmap != null) {
            rv.setViewVisibility(R.id.row_large_icon, View.VISIBLE)
            rv.setImageViewBitmap(R.id.row_large_icon, item.largeIconBitmap)
            WidgetScaleHelper.setSquareDp(rv, R.id.row_large_icon, largeIconDp)
        } else {
            rv.setViewVisibility(R.id.row_large_icon, View.GONE)
        }

        // BigPictureStyle image preview
        if (item.bigPictureBitmap != null) {
            rv.setViewVisibility(R.id.row_big_picture, View.VISIBLE)
            rv.setImageViewBitmap(R.id.row_big_picture, item.bigPictureBitmap)
            WidgetScaleHelper.setHeightDp(rv, R.id.row_big_picture, bigPicHeightDp)
        } else {
            rv.setViewVisibility(R.id.row_big_picture, View.GONE)
        }

        // Progress Bar (Media playback progress OR standard notification progress)
        val mediaProg = item.mediaProgress
        val stdProg = item.progress
        if (item.isMedia && mediaProg != null && mediaProg.durationMs > 0L) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val currentPos = mediaProg.currentPositionMs(nowElapsed)
            val maxScaled = 1000
            val curScaled = ((currentPos.toDouble() / mediaProg.durationMs.toDouble()) * maxScaled).toInt().coerceIn(0, maxScaled)
            rv.setViewVisibility(R.id.row_progress_section, View.VISIBLE)
            rv.setProgressBar(R.id.row_progress_bar, maxScaled, curScaled, false)
            tintProgressBar(rv, accentColor)

            rv.setViewVisibility(R.id.row_progress_labels, View.VISIBLE)
            rv.setTextColor(R.id.row_progress_start_label, metaColor)
            rv.setTextColor(R.id.row_progress_end_label, metaColor)
            WidgetScaleHelper.setTextSp(rv, R.id.row_progress_start_label, (metaSp - 0.5f).coerceAtLeast(8f))
            WidgetScaleHelper.setTextSp(rv, R.id.row_progress_end_label, (metaSp - 0.5f).coerceAtLeast(8f))
            if (mediaProg.isTimeBased) {
                val stateTag = if (mediaProg.isPlaying) "Playing • " else "Paused • "
                rv.setTextViewText(R.id.row_progress_start_label, "$stateTag${DashboardDefaults.formatDurationMs(currentPos)}")
                rv.setTextViewText(R.id.row_progress_end_label, DashboardDefaults.formatDurationMs(mediaProg.durationMs))
            } else {
                val pct = ((currentPos * 100L) / mediaProg.durationMs).toInt().coerceIn(0, 100)
                rv.setTextViewText(R.id.row_progress_start_label, "$pct%")
                rv.setTextViewText(R.id.row_progress_end_label, "")
            }
        } else if (stdProg != null) {
            rv.setViewVisibility(R.id.row_progress_section, View.VISIBLE)
            rv.setProgressBar(R.id.row_progress_bar, stdProg.max.coerceAtLeast(1), stdProg.progress, stdProg.indeterminate)
            tintProgressBar(rv, accentColor)

            rv.setViewVisibility(R.id.row_progress_labels, View.VISIBLE)
            rv.setTextColor(R.id.row_progress_start_label, metaColor)
            rv.setTextColor(R.id.row_progress_end_label, metaColor)
            WidgetScaleHelper.setTextSp(rv, R.id.row_progress_start_label, (metaSp - 0.5f).coerceAtLeast(8f))
            WidgetScaleHelper.setTextSp(rv, R.id.row_progress_end_label, (metaSp - 0.5f).coerceAtLeast(8f))
            if (stdProg.indeterminate) {
                rv.setTextViewText(R.id.row_progress_start_label, "In progress…")
                rv.setTextViewText(R.id.row_progress_end_label, "")
            } else {
                val pct = ((stdProg.progress * 100L) / stdProg.max.coerceAtLeast(1)).toInt().coerceIn(0, 100)
                rv.setTextViewText(R.id.row_progress_start_label, "$pct%")
                rv.setTextViewText(R.id.row_progress_end_label, "${stdProg.progress}/${stdProg.max}")
            }
        } else {
            rv.setViewVisibility(R.id.row_progress_section, View.GONE)
        }

        // Media Playback Controls Bar: 100% ICON-ONLY buttons, using action button colors (never notification color)
        if (item.isMedia && settings.showNotificationActions) {
            val isPlaying = mediaProg?.isPlaying == true
            val mediaBtnDp = (pillIconDp + 8f).coerceIn(22f, 40f)
            val playBtnDp = (pillIconDp + 12f).coerceIn(26f, 44f)

            rv.setViewVisibility(R.id.row_media_controls_bar, View.VISIBLE)
            applyMediaPillBackground(rv, R.id.row_media_prev, isLight)
            applyMediaPillBackground(rv, R.id.row_media_play_pause, isLight)
            applyMediaPillBackground(rv, R.id.row_media_next, isLight)

            rv.setInt(R.id.row_media_prev, "setColorFilter", actionTextColor)
            rv.setImageViewResource(
                R.id.row_media_play_pause,
                if (isPlaying) R.drawable.ic_media_pause else R.drawable.ic_media_play
            )
            rv.setInt(R.id.row_media_play_pause, "setColorFilter", actionTextColor)
            rv.setInt(R.id.row_media_next, "setColorFilter", actionTextColor)

            WidgetScaleHelper.setSquareDp(rv, R.id.row_media_prev, mediaBtnDp)
            WidgetScaleHelper.setSquareDp(rv, R.id.row_media_play_pause, playBtnDp)
            WidgetScaleHelper.setSquareDp(rv, R.id.row_media_next, mediaBtnDp)

            rv.setOnClickFillInIntent(
                R.id.row_media_prev,
                Intent().apply {
                    action = DashboardWidgetProvider.ACTION_MEDIA_PREV
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                }
            )
            rv.setOnClickFillInIntent(
                R.id.row_media_play_pause,
                Intent().apply {
                    action = DashboardWidgetProvider.ACTION_MEDIA_PLAY_PAUSE
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                }
            )
            rv.setOnClickFillInIntent(
                R.id.row_media_next,
                Intent().apply {
                    action = DashboardWidgetProvider.ACTION_MEDIA_NEXT
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                }
            )

            // Up to 2 extra non-transport media actions rendered strictly as ICONS (extracted icon or vector fallback)
            val extraMediaIndices = item.actions.indices.filter { idx ->
                val act = item.actions[idx]
                !act.hasRemoteInput &&
                    !act.title.contains("play", true) &&
                    !act.title.contains("pause", true) &&
                    !act.title.contains("next", true) &&
                    !act.title.contains("prev", true) &&
                    !act.title.contains("skip", true)
            }.take(2)

            val extraSlots = intArrayOf(R.id.row_media_extra_1, R.id.row_media_extra_2)
            for (slot in extraSlots.indices) {
                val actIdx = extraMediaIndices.getOrNull(slot)
                if (actIdx != null) {
                    val act = item.actions[actIdx]
                    rv.setViewVisibility(extraSlots[slot], View.VISIBLE)
                    applyMediaPillBackground(rv, extraSlots[slot], isLight)
                    if (act.iconBitmap != null) {
                        rv.setImageViewBitmap(extraSlots[slot], act.iconBitmap)
                    } else {
                        rv.setImageViewResource(extraSlots[slot], resolveFallbackMediaIconRes(act.title))
                    }
                    rv.setInt(extraSlots[slot], "setColorFilter", actionTextColor)
                    WidgetScaleHelper.setSquareDp(rv, extraSlots[slot], mediaBtnDp)
                    rv.setOnClickFillInIntent(
                        extraSlots[slot],
                        Intent().apply {
                            action = DashboardWidgetProvider.ACTION_TRIGGER_NOTIF_ACTION
                            putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                            putExtra(DashboardWidgetProvider.EXTRA_ACTION_INDEX, actIdx)
                        }
                    )
                } else {
                    rv.setViewVisibility(extraSlots[slot], View.GONE)
                }
            }
        } else {
            rv.setViewVisibility(R.id.row_media_controls_bar, View.GONE)
        }

        // CallStyle Actions Bar (Answer / Decline / Hang Up)
        val callInfo = item.callInfo
        val hasCallButtons = callInfo != null && (callInfo.answerIntent != null || callInfo.declineIntent != null || callInfo.hangUpIntent != null)
        if (hasCallButtons && callInfo != null) {
            rv.setViewVisibility(R.id.row_call_actions_bar, View.VISIBLE)
            if (callInfo.answerIntent != null) {
                rv.setViewVisibility(R.id.row_call_answer, View.VISIBLE)
                rv.setTextViewText(R.id.row_call_answer_label, if (callInfo.isVideo) "Video" else "Answer")
                WidgetScaleHelper.setTextSp(rv, R.id.row_call_answer_label, actionSp)
                rv.setOnClickFillInIntent(
                    R.id.row_call_answer,
                    Intent().apply {
                        action = DashboardWidgetProvider.ACTION_CALL_ANSWER
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    }
                )
            } else {
                rv.setViewVisibility(R.id.row_call_answer, View.GONE)
            }

            if (callInfo.declineIntent != null || callInfo.hangUpIntent != null) {
                val isHangUp = callInfo.hangUpIntent != null && callInfo.answerIntent == null
                rv.setViewVisibility(R.id.row_call_decline, View.VISIBLE)
                rv.setTextViewText(R.id.row_call_decline_label, if (isHangUp) "Hang up" else "Decline")
                WidgetScaleHelper.setTextSp(rv, R.id.row_call_decline_label, actionSp)
                rv.setOnClickFillInIntent(
                    R.id.row_call_decline,
                    Intent().apply {
                        action = if (isHangUp) DashboardWidgetProvider.ACTION_CALL_HANGUP else DashboardWidgetProvider.ACTION_CALL_DECLINE
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    }
                )
            } else {
                rv.setViewVisibility(R.id.row_call_decline, View.GONE)
            }
        } else {
            rv.setViewVisibility(R.id.row_call_actions_bar, View.GONE)
        }

        // Tap card body -> open notification
        rv.setOnClickFillInIntent(
            R.id.row_root,
            Intent().apply {
                action = DashboardWidgetProvider.ACTION_OPEN_NOTIFICATION
                putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
            }
        )

        // Bottom standard action buttons (NEVER use notification color; use user's action button size & colors)
        val showStandardActions = settings.showNotificationActions && !item.isMedia && !hasCallButtons
        val replyIdx = if (showStandardActions) item.actions.indexOfFirst { it.hasRemoteInput } else -1
        val nonReplyIndices = if (showStandardActions) {
            item.actions.indices.filter { !item.actions[it].hasRemoteInput && item.actions[it].title.isNotBlank() }.take(3)
        } else {
            emptyList()
        }

        if (replyIdx < 0 && nonReplyIndices.isEmpty()) {
            rv.setViewVisibility(R.id.row_actions_bar, View.GONE)
        } else {
            rv.setViewVisibility(R.id.row_actions_bar, View.VISIBLE)
            if (replyIdx >= 0) {
                rv.setViewVisibility(R.id.row_btn_reply, View.VISIBLE)
                applyActionChipBackground(rv, R.id.row_btn_reply, isLight)
                rv.setTextColor(R.id.row_btn_reply, actionTextColor)
                WidgetScaleHelper.setTextSp(rv, R.id.row_btn_reply, actionSp)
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

            val actionViewIds = intArrayOf(R.id.row_btn_action1, R.id.row_btn_action2, R.id.row_btn_action3)
            for (slot in actionViewIds.indices) {
                val actIdx = nonReplyIndices.getOrNull(slot)
                if (actIdx != null) {
                    val act = item.actions[actIdx]
                    rv.setViewVisibility(actionViewIds[slot], View.VISIBLE)
                    applyActionChipBackground(rv, actionViewIds[slot], isLight)
                    rv.setTextViewText(actionViewIds[slot], act.title)
                    rv.setTextColor(actionViewIds[slot], actionTextColor)
                    WidgetScaleHelper.setTextSp(rv, actionViewIds[slot], actionSp)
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

    private fun applyActionChipBackground(rv: RemoteViews, viewId: Int, isLight: Boolean) {
        val customBg = settings.notifActionBgColorArgb
        if (customBg != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rv.setInt(viewId, "setBackgroundResource", R.drawable.widget_chip_solid)
            rv.setColorStateList(viewId, "setBackgroundTintList", ColorStateList.valueOf(customBg))
        } else {
            rv.setInt(
                viewId,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_chip_bg_light else R.drawable.widget_chip_bg
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                rv.setColorStateList(viewId, "setBackgroundTintList", null)
            }
        }
    }

    private fun applyMediaPillBackground(rv: RemoteViews, viewId: Int, isLight: Boolean) {
        val customBg = settings.notifActionBgColorArgb
        if (customBg != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rv.setInt(viewId, "setBackgroundResource", R.drawable.widget_pill_solid)
            rv.setColorStateList(viewId, "setBackgroundTintList", ColorStateList.valueOf(customBg))
        } else {
            rv.setInt(
                viewId,
                "setBackgroundResource",
                if (isLight) R.drawable.widget_pill_bg_light else R.drawable.widget_pill_bg_dark
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                rv.setColorStateList(viewId, "setBackgroundTintList", null)
            }
        }
    }

    private fun resolveFallbackMediaIconRes(title: String): Int {
        val lower = title.lowercase()
        return when {
            lower.contains("like") || lower.contains("fav") || lower.contains("heart") || lower.contains("love") || lower.contains("thumb") ->
                R.drawable.ic_media_favorite
            lower.contains("shuffle") -> R.drawable.ic_media_shuffle
            lower.contains("repeat") || lower.contains("loop") -> R.drawable.ic_media_repeat
            lower.contains("rewind") || lower.contains("replay") || lower.contains("back") || lower.contains("-10") || lower.contains("-15") || lower.contains("-30") ->
                R.drawable.ic_media_replay
            lower.contains("forward") || lower.contains("+10") || lower.contains("+15") || lower.contains("+30") ->
                R.drawable.ic_media_forward
            lower.contains("close") || lower.contains("stop") || lower.contains("dismiss") ->
                R.drawable.ic_close
            else -> R.drawable.ic_media_more
        }
    }

    private fun formatBodyText(item: ActiveNotificationItem, fullText: Boolean): String {
        if (item.messages.isNotEmpty()) {
            val slice = if (fullText) item.messages.takeLast(8) else item.messages.takeLast(2)
            return slice.joinToString("\n") { msg ->
                if (msg.sender.isNotBlank() && (item.isGroupConversation || msg.isFromSelf || !msg.sender.equals(item.title, true))) {
                    "${msg.sender}: ${msg.text}"
                } else {
                    msg.text
                }
            }
        }
        return item.text
    }

    private fun tintProgressBar(rv: RemoteViews, colorArgb: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rv.setColorStateList(
                R.id.row_progress_bar,
                "setProgressTintList",
                ColorStateList.valueOf(colorArgb)
            )
        }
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
