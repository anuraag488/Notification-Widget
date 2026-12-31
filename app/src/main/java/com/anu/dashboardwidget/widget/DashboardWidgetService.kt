package com.anu.dashboardwidget.widget

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.annotation.RequiresApi
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.NotificationContentViews
import com.anu.dashboardwidget.service.NotificationContentExtractor
import com.anu.dashboardwidget.service.NotificationHub
import java.util.IdentityHashMap
import kotlin.math.roundToInt

class DashboardWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        DashboardUnifiedListFactory(applicationContext)
}

private fun stablePositiveHash64(input: String): Long {
    var hash = -0x340d631b7bdddcdbL
    for (i in input.indices) {
        hash = hash xor input[i].code.toLong()
        hash *= 0x100000001b3L
    }
    return hash and 0x7FFFFFFFFFFFFFFFL
}

internal sealed interface WidgetRowItem {
    val stableId: Long
    data object WeatherCalendar : WidgetRowItem {
        override val stableId: Long = -1001L
    }
    data class NotificationCard(val item: ActiveNotificationItem) : WidgetRowItem {
        override val stableId: Long = stablePositiveHash64(item.key)
    }
    data class MoreNotifications(val hiddenCount: Int) : WidgetRowItem {
        override val stableId: Long = -1002L
    }
    data object NotificationsEmpty : WidgetRowItem {
        override val stableId: Long = -1003L
    }
}

internal data class WidgetListSnapshot(
    val settings: DashboardSettings,
    val weatherState: WeatherUiState,
    val weatherSnapshot: WeatherSnapshot?,
    val events: List<UpcomingCalendarEvent>,
    val hasCalendarPerm: Boolean,
    val hasNotifPerm: Boolean,
    val is24h: Boolean,
    val rows: List<WidgetRowItem>
)

internal class CollectionBitmapBudget(private val maxBytes: Int) {
    private val seen = IdentityHashMap<Bitmap, Boolean>()
    private var usedBytes = 0

    fun tryTake(bitmap: Bitmap?): Bitmap? {
        if (bitmap == null || bitmap.isRecycled) return null
        if (seen.containsKey(bitmap)) return bitmap
        val bytes = bitmap.allocationByteCount.coerceAtLeast(bitmap.byteCount)
        if (usedBytes + bytes > maxBytes) return null
        seen[bitmap] = true
        usedBytes += bytes
        return bitmap
    }

    fun canFitBytes(bytes: Int): Boolean =
        bytes > 0 && (usedBytes + bytes) <= maxBytes

    fun tryTakeBytes(bytes: Int): Boolean {
        if (bytes <= 0) return false
        if (usedBytes + bytes > maxBytes) return false
        usedBytes += bytes
        return true
    }
}

internal object WidgetRowBuilder {
    private const val MAX_COLLECTION_BITMAP_BYTES = 600_000

    fun loadSnapshot(context: Context): WidgetListSnapshot {
        val settings = SettingsStore.ensureLoaded(context).settings
        DashboardSnapshotStore.ensureLoaded(context)

        val weatherState = DashboardSnapshotStore.weatherState.value
        val weatherSnapshot = DashboardSnapshotStore.currentWeatherSnapshot()
        val hasCalendarPerm = CalendarRepository.hasCalendarPermission(context)
        val events = if (hasCalendarPerm) DashboardSnapshotStore.events.value.take(settings.calendarEventCount) else emptyList()
        val hasNotifPerm = NotificationHub.hasNotificationAccess(context)
        val is24h = DateFormat.is24HourFormat(context)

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
                if (!hasNotifPerm || settings.emptyNotifsText.isNotBlank()) {
                    built.add(WidgetRowItem.NotificationsEmpty)
                }
            } else {
                batch.visible.forEach { built.add(WidgetRowItem.NotificationCard(it)) }
                if (batch.hiddenCount > 0) {
                    built.add(WidgetRowItem.MoreNotifications(batch.hiddenCount))
                }
            }
        }
        return WidgetListSnapshot(
            settings = settings,
            weatherState = weatherState,
            weatherSnapshot = weatherSnapshot,
            events = events,
            hasCalendarPerm = hasCalendarPerm,
            hasNotifPerm = hasNotifPerm,
            is24h = is24h,
            rows = built
        )
    }

    @RequiresApi(Build.VERSION_CODES.S)
    fun buildCollectionItems(context: Context, isLight: Boolean): RemoteViews.RemoteCollectionItems {
        val snap = loadSnapshot(context)
        val budget = CollectionBitmapBudget(MAX_COLLECTION_BITMAP_BYTES)
        val builder = RemoteViews.RemoteCollectionItems.Builder()
            .setHasStableIds(true)
            .setViewTypeCount(4)
        val lastIdx = snap.rows.lastIndex
        snap.rows.forEachIndexed { idx, row ->
            builder.addItem(row.stableId, buildRowView(context, snap, row, isLight, budget, hasNextRow = idx < lastIdx))
        }
        return builder.build()
    }

    fun buildRowView(
        context: Context,
        snap: WidgetListSnapshot,
        row: WidgetRowItem,
        isLight: Boolean,
        bitmapBudget: CollectionBitmapBudget? = null,
        hasNextRow: Boolean = false
    ): RemoteViews = when (row) {
        WidgetRowItem.WeatherCalendar -> bindWeatherCalendarRow(context, snap, isLight, hasNextRow)
        is WidgetRowItem.NotificationCard -> bindNotificationCardRow(context, snap, row.item, isLight, bitmapBudget, hasNextRow)
        is WidgetRowItem.MoreNotifications -> bindMoreNotificationsRow(context, snap.settings, row.hiddenCount, isLight)
        WidgetRowItem.NotificationsEmpty -> bindNotificationsEmptyRow(context, snap.settings, snap.hasNotifPerm, isLight)
    }

    private fun bindWeatherCalendarRow(
        context: Context,
        snap: WidgetListSnapshot,
        isLight: Boolean,
        hasNextRow: Boolean
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_item_weather_calendar)
        val density = context.resources.displayMetrics.density
        val bottomGapPx = if (hasNextRow) (snap.settings.cardSpacingDp * density).roundToInt() else 0
        rv.setViewPadding(R.id.wc_outer_wrapper, 0, 0, 0, bottomGapPx)
        WeatherCalendarBinder.bind(
            context = context,
            rv = rv,
            settings = snap.settings,
            weatherState = snap.weatherState,
            weatherSnapshot = snap.weatherSnapshot,
            events = snap.events,
            hasCalendarPerm = snap.hasCalendarPerm,
            isLight = isLight,
            is24h = snap.is24h
        ) { viewId, intent, _, _ ->
            rv.setOnClickFillInIntent(viewId, intent)
        }
        return rv
    }

    private fun bindMoreNotificationsRow(
        context: Context,
        settings: DashboardSettings,
        hiddenCount: Int,
        isLight: Boolean
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_item_notifications_more)
        val lColor = settings.lightColors.moreNotifsColorArgb ?: 0xFF475569.toInt()
        val dColor = settings.darkColors.moreNotifsColorArgb ?: 0xFFB8C4D8.toInt()
        val label = "$hiddenCount more notification${if (hiddenCount == 1) "" else "s"}"
        WidgetTextStyler.setText(rv, R.id.nm_text, label, settings.widgetFontFamily, settings.moreNotifsStyle)
        WidgetThemeColor.setTextColor(rv, R.id.nm_text, settings.themeMode, isLight, lColor, dColor)
        WidgetScaleHelper.setTextSp(rv, R.id.nm_text, settings.moreNotifsTextSp.toFloat())
        rv.setOnClickFillInIntent(
            R.id.nm_text,
            Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_OVERVIEW }
        )
        return rv
    }

    private fun bindNotificationsEmptyRow(
        context: Context,
        settings: DashboardSettings,
        hasNotifPerm: Boolean,
        isLight: Boolean
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_item_notifications_empty)
        val lColor = settings.lightColors.emptyNotifsColorArgb ?: 0xFF64748B.toInt()
        val dColor = settings.darkColors.emptyNotifsColorArgb ?: 0xFF94A3B8.toInt()
        WidgetThemeColor.setTextColor(rv, R.id.ne_text, settings.themeMode, isLight, lColor, dColor)
        WidgetScaleHelper.setTextSp(rv, R.id.ne_text, settings.emptyNotifsTextSp.toFloat())
        val emptyMsg = settings.emptyNotifsText.trim()
        WidgetTextStyler.setText(
            rv,
            R.id.ne_text,
            if (hasNotifPerm) emptyMsg else "Tap to enable Notification access",
            settings.widgetFontFamily,
            settings.emptyNotifsStyle
        )
        if (!hasNotifPerm) {
            rv.setOnClickFillInIntent(
                R.id.ne_text,
                Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_OVERVIEW }
            )
        }
        return rv
    }

    private fun bindNotificationCardRow(
        context: Context,
        snap: WidgetListSnapshot,
        item: ActiveNotificationItem,
        isLight: Boolean,
        budget: CollectionBitmapBudget?,
        hasNextRow: Boolean
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_notification_row)
        val settings = snap.settings
        val density = context.resources.displayMetrics.density
        val bottomGapPx = if (hasNextRow) (settings.cardSpacingDp * density).roundToInt() else 0
        rv.setViewPadding(R.id.row_outer_wrapper, 0, 0, 0, bottomGapPx)

        val cardPadHPx = (settings.notifCardPaddingHorizontalDp * density).roundToInt()
        val cardPadVPx = (settings.notifCardPaddingVerticalDp * density).roundToInt()
        rv.setViewPadding(R.id.row_card_content, cardPadHPx, cardPadVPx, cardPadHPx, cardPadVPx)
        val mode = settings.themeMode
        val font = settings.widgetFontFamily
        val lightScheme = settings.lightColors
        val darkScheme = settings.darkColors
        val accentColor = settings.accentOption.colorArgb

        val lTitle = lightScheme.notifTitleColorArgb ?: 0xFF0F172A.toInt()
        val dTitle = darkScheme.notifTitleColorArgb ?: 0xFFF8FAFC.toInt()
        val lBody = lightScheme.notifBodyColorArgb ?: 0xFF475569.toInt()
        val dBody = darkScheme.notifBodyColorArgb ?: 0xFFCBD5E1.toInt()
        val lMeta = lightScheme.notifMetaColorArgb ?: 0xFF64748B.toInt()
        val dMeta = darkScheme.notifMetaColorArgb ?: 0xFF94A3B8.toInt()
        val lAction = lightScheme.notifActionTextColorArgb ?: 0xFF0F172A.toInt()
        val dAction = darkScheme.notifActionTextColorArgb ?: 0xFFF8FAFC.toInt()

        val titleSp = settings.notifTitleTextSp.toFloat()
        val bodySp = settings.notifBodyTextSp.toFloat()
        val metaSp = settings.notifMetaTextSp.toFloat()
        val actionSp = settings.notifActionTextSp.toFloat()
        val appIconDp = settings.notifAppIconSizeDp.toFloat()
        val pillIconDp = settings.notifQuickPillIconSizeDp.toFloat()
        val largeIconDp = settings.notifLargeIconSizeDp.toFloat()
        val bigPicHeightDp = settings.notifBigPictureHeightDp.toFloat()

        // Card fill & contrast-adjusted colored border
        WidgetCardDrawables.applyCardFill(rv, R.id.row_card_bg, settings.cardCornerRadiusDp, settings, isLight)
        rv.setImageViewResource(R.id.row_card_border, WidgetCardDrawables.notifBorder(settings.cardCornerRadiusDp))

        val rawBorderColor = item.ruleHighlightColorArgb ?: item.accentColorArgb ?: accentColor
        val lBorder = adjustBorderColorForContrast(rawBorderColor, isLight = true)
        val dBorder = adjustBorderColorForContrast(rawBorderColor, isLight = false)
        WidgetThemeColor.setColorFilter(rv, R.id.row_card_border, mode, isLight, lBorder, dBorder)

        val appIcon = if (budget != null) budget.tryTake(item.appIconBitmap) else item.appIconBitmap
        if (appIcon != null) {
            WidgetThemeColor.clearColorFilter(rv, R.id.row_app_icon)
            rv.setImageViewBitmap(R.id.row_app_icon, appIcon)
        } else {
            rv.setImageViewResource(R.id.row_app_icon, R.drawable.ic_notifications)
            WidgetThemeColor.setColorFilter(rv, R.id.row_app_icon, mode, isLight, lMeta, dMeta)
        }
        WidgetScaleHelper.setSquareDp(rv, R.id.row_app_icon, appIconDp)

        val msgCount = maxOf(item.totalMessageCount, item.messages.size)
        val appHeader = buildString {
            if (item.isRulePinned) append("★ ")
            if (item.callInfo != null) append(if (item.callInfo.isVideo) "Video • " else "Call • ")
            append(item.appName)
            if (item.subText.isNotBlank() && !item.subText.equals(item.appName, ignoreCase = true)) {
                append(" • ")
                append(item.subText)
            }
            if (msgCount > 1 && item.callInfo == null && !item.isMedia) {
                append(" • ")
                append(msgCount)
                append(" msgs")
            }
        }
        WidgetTextStyler.setText(rv, R.id.row_app_name, appHeader, font, settings.notifMetaStyle)
        WidgetThemeColor.setTextColor(
            rv, R.id.row_app_name, mode, isLight,
            lightScheme.notifMetaColorArgb ?: if (item.isRulePinned || item.callInfo != null) lBorder else 0xFF64748B.toInt(),
            darkScheme.notifMetaColorArgb ?: if (item.isRulePinned || item.callInfo != null) dBorder else 0xFF94A3B8.toInt()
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
            WidgetThemeColor.setTextColor(
                rv, R.id.row_chronometer, mode, isLight,
                lightScheme.notifMetaColorArgb ?: lBorder,
                darkScheme.notifMetaColorArgb ?: dBorder
            )
            WidgetScaleHelper.setTextSp(rv, R.id.row_chronometer, metaSp)
        } else {
            rv.setViewVisibility(R.id.row_chronometer, View.GONE)
            rv.setViewVisibility(R.id.row_time, View.VISIBLE)
            WidgetTextStyler.setText(rv, R.id.row_time, CalendarRepository.formatLocalTime(item.postTime, snap.is24h), font, settings.notifMetaStyle)
            WidgetThemeColor.setTextColor(rv, R.id.row_time, mode, isLight, lMeta, dMeta)
            WidgetScaleHelper.setTextSp(rv, R.id.row_time, metaSp)
        }

        // Configurable top-left or top-right Snooze + Dismiss pill
        val canDismiss = item.isClearable && !item.isOngoing
        val showSnooze = settings.showSnoozeButton && canDismiss
        val pillBg = when (mode) {
            WidgetThemeMode.SYSTEM -> R.drawable.widget_media_pill_bg
            WidgetThemeMode.LIGHT -> R.drawable.widget_pill_bg_light
            WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> R.drawable.widget_pill_bg_dark
        }
        val isLeft = settings.quickPillPosition == QuickPillPosition.LEFT

        if (canDismiss) {
            val activePill = if (isLeft) R.id.row_quick_pill_left else R.id.row_quick_pill_right
            val activePillBg = if (isLeft) R.id.row_quick_pill_left_bg else R.id.row_quick_pill_right_bg
            val activePillBorder = if (isLeft) R.id.row_quick_pill_left_border else R.id.row_quick_pill_right_border
            val inactivePill = if (isLeft) R.id.row_quick_pill_right else R.id.row_quick_pill_left
            val activeSnooze = if (isLeft) R.id.row_btn_snooze_left else R.id.row_btn_snooze_right
            val activeDismiss = if (isLeft) R.id.row_btn_dismiss_left else R.id.row_btn_dismiss_right

            rv.setViewVisibility(inactivePill, View.GONE)
            rv.setViewVisibility(activePill, View.VISIBLE)
            rv.setImageViewResource(activePillBg, WidgetCardDrawables.bottomBarSolid(settings.notifQuickPillCornerRadiusDp))
            WidgetThemeColor.setColorFilter(rv, activePillBg, mode, isLight, 0xFF0F172A.toInt(), Color.WHITE)
            rv.setInt(activePillBg, "setImageAlpha", if (isLight) 0x1E else 0x26)

            rv.setImageViewResource(activePillBorder, WidgetCardDrawables.bottomBarBorder(settings.notifQuickPillCornerRadiusDp))
            WidgetThemeColor.setColorFilter(rv, activePillBorder, mode, isLight, 0xFF0F172A.toInt(), Color.WHITE)
            rv.setInt(activePillBorder, "setImageAlpha", if (isLight) 0x22 else 0x2C)

            if (showSnooze) {
                rv.setViewVisibility(activeSnooze, View.VISIBLE)
                WidgetThemeColor.setColorFilter(rv, activeSnooze, mode, isLight, 0xFF475569.toInt(), 0xFFCBD5E1.toInt())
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
            WidgetThemeColor.setColorFilter(rv, activeDismiss, mode, isLight, 0xFFDC2626.toInt(), 0xFFFCA5A5.toInt())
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

        // Custom layout replaces the rebuilt title, body, images and progress bar.
        // Copy per bind so parceling a parent RemoteViews never mutates a shared BitmapCache.
        val candidateCustom = item.contentView?.takeIf { settings.showCustomContentViews && it.parcelSizeBytes > 0 }
        val copiedCustomViews = candidateCustom?.let { cv ->
            if (budget == null || budget.canFitBytes(cv.parcelSizeBytes)) {
                runCatching { NotificationContentViews.copyRemoteViews(cv.views) }.getOrNull()?.also {
                    budget?.tryTakeBytes(cv.parcelSizeBytes)
                }
            } else {
                null
            }
        }
        val custom = if (copiedCustomViews != null) candidateCustom else null
        val mediaProg = item.mediaProgress
        val stdProg = item.progress

        rv.removeAllViews(R.id.row_content_view)
        if (copiedCustomViews != null) {
            rv.setViewVisibility(R.id.row_main_body, View.GONE)
            rv.setViewVisibility(R.id.row_big_picture, View.GONE)
            rv.setViewVisibility(R.id.row_progress_section, View.GONE)
            rv.setViewVisibility(R.id.row_content_view, View.VISIBLE)
            rv.addView(R.id.row_content_view, copiedCustomViews)
        } else {
            rv.setViewVisibility(R.id.row_content_view, View.GONE)
            rv.setViewVisibility(R.id.row_main_body, View.VISIBLE)
            rv.setViewVisibility(R.id.row_title, View.VISIBLE)

            // Title + Body
            val fullText = settings.showFullNotificationText
            WidgetTextStyler.setText(rv, R.id.row_title, item.title, font, settings.notifTitleStyle)
            WidgetThemeColor.setTextColor(rv, R.id.row_title, mode, isLight, lTitle, dTitle)
            WidgetScaleHelper.setTextSp(rv, R.id.row_title, titleSp)
            rv.setInt(R.id.row_title, "setMaxLines", if (fullText) 6 else 1)

            val chatLimit = if (fullText) item.messages.size.coerceAtLeast(1) else 3
            val styledBody: CharSequence = if (item.messages.isNotEmpty()) {
                WidgetTextStyler.formatConversation(
                    messages = item.messages,
                    title = item.title,
                    isGroupConversation = item.isGroupConversation,
                    maxMessages = chatLimit,
                    hideSelfMessages = settings.hideSelfMessages,
                    showTimestamps = settings.showMessageTimestamps,
                    is24h = snap.is24h,
                    fontFamily = font,
                    bodyStyle = settings.notifBodyStyle,
                    isLight = isLight,
                    metaColorArgb = if (isLight) lMeta else dMeta
                )
            } else {
                WidgetTextStyler.format(item.text, font, settings.notifBodyStyle)
            }
            if (styledBody.isNotBlank()) {
                rv.setViewVisibility(R.id.row_text, View.VISIBLE)
                rv.setTextViewText(R.id.row_text, styledBody)
                WidgetThemeColor.setTextColor(rv, R.id.row_text, mode, isLight, lBody, dBody)
                WidgetScaleHelper.setTextSp(rv, R.id.row_text, bodySp)
                val maxBodyLines = when {
                    fullText -> 40
                    item.messages.size > 1 -> 8
                    else -> 2
                }
                rv.setInt(R.id.row_text, "setMaxLines", maxBodyLines)
            } else {
                rv.setViewVisibility(R.id.row_text, View.GONE)
            }

            // Large icon / album art / contact avatar
            val largeIcon = if (budget != null) budget.tryTake(item.largeIconBitmap) else item.largeIconBitmap
            if (largeIcon != null) {
                rv.setViewVisibility(R.id.row_large_icon, View.VISIBLE)
                rv.setImageViewBitmap(R.id.row_large_icon, largeIcon)
                WidgetScaleHelper.setSquareDp(rv, R.id.row_large_icon, largeIconDp)
            } else {
                rv.setViewVisibility(R.id.row_large_icon, View.GONE)
            }

            // BigPictureStyle image preview
            val bigPic = if (budget != null) budget.tryTake(item.bigPictureBitmap) else item.bigPictureBitmap
            if (bigPic != null) {
                rv.setViewVisibility(R.id.row_big_picture, View.VISIBLE)
                rv.setImageViewBitmap(R.id.row_big_picture, bigPic)
                WidgetScaleHelper.setHeightDp(rv, R.id.row_big_picture, bigPicHeightDp)
            } else {
                rv.setViewVisibility(R.id.row_big_picture, View.GONE)
            }

            // Progress Bar (Media playback progress OR standard notification progress)
            if (item.isMedia && mediaProg != null && mediaProg.durationMs > 0L) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val currentPos = mediaProg.currentPositionMs(nowElapsed)
                val maxScaled = 1000
                val curScaled = ((currentPos.toDouble() / mediaProg.durationMs.toDouble()) * maxScaled).toInt().coerceIn(0, maxScaled)
                rv.setViewVisibility(R.id.row_progress_section, View.VISIBLE)
                rv.setProgressBar(R.id.row_progress_bar, maxScaled, curScaled, false)
                tintProgressBar(rv, accentColor)

                rv.setViewVisibility(R.id.row_progress_labels, View.VISIBLE)
                WidgetThemeColor.setTextColor(rv, R.id.row_progress_start_label, mode, isLight, lMeta, dMeta)
                WidgetThemeColor.setTextColor(rv, R.id.row_progress_end_label, mode, isLight, lMeta, dMeta)
                WidgetScaleHelper.setTextSp(rv, R.id.row_progress_start_label, (metaSp - 0.5f).coerceAtLeast(8f))
                WidgetScaleHelper.setTextSp(rv, R.id.row_progress_end_label, (metaSp - 0.5f).coerceAtLeast(8f))
                if (mediaProg.isTimeBased) {
                    val stateTag = if (mediaProg.isPlaying) "Playing • " else "Paused • "
                    WidgetTextStyler.setText(rv, R.id.row_progress_start_label, "$stateTag${DashboardDefaults.formatDurationMs(currentPos)}", font, settings.notifMetaStyle)
                    WidgetTextStyler.setText(rv, R.id.row_progress_end_label, DashboardDefaults.formatDurationMs(mediaProg.durationMs), font, settings.notifMetaStyle)
                } else {
                    val pct = ((currentPos * 100L) / mediaProg.durationMs).toInt().coerceIn(0, 100)
                    WidgetTextStyler.setText(rv, R.id.row_progress_start_label, "$pct%", font, settings.notifMetaStyle)
                    rv.setTextViewText(R.id.row_progress_end_label, "")
                }
            } else if (stdProg != null) {
                rv.setViewVisibility(R.id.row_progress_section, View.VISIBLE)
                rv.setProgressBar(R.id.row_progress_bar, stdProg.max.coerceAtLeast(1), stdProg.progress, stdProg.indeterminate)
                tintProgressBar(rv, accentColor)

                rv.setViewVisibility(R.id.row_progress_labels, View.VISIBLE)
                WidgetThemeColor.setTextColor(rv, R.id.row_progress_start_label, mode, isLight, lMeta, dMeta)
                WidgetThemeColor.setTextColor(rv, R.id.row_progress_end_label, mode, isLight, lMeta, dMeta)
                WidgetScaleHelper.setTextSp(rv, R.id.row_progress_start_label, (metaSp - 0.5f).coerceAtLeast(8f))
                WidgetScaleHelper.setTextSp(rv, R.id.row_progress_end_label, (metaSp - 0.5f).coerceAtLeast(8f))
                if (stdProg.indeterminate) {
                    WidgetTextStyler.setText(rv, R.id.row_progress_start_label, "In progress…", font, settings.notifMetaStyle)
                    rv.setTextViewText(R.id.row_progress_end_label, "")
                } else {
                    val pct = ((stdProg.progress * 100L) / stdProg.max.coerceAtLeast(1)).toInt().coerceIn(0, 100)
                    WidgetTextStyler.setText(rv, R.id.row_progress_start_label, "$pct%", font, settings.notifMetaStyle)
                    WidgetTextStyler.setText(rv, R.id.row_progress_end_label, "${stdProg.progress}/${stdProg.max}", font, settings.notifMetaStyle)
                }
            } else {
                rv.setViewVisibility(R.id.row_progress_section, View.GONE)
            }
        }

        // Media Playback Controls Bar: 100% ICON-ONLY buttons driven by PlaybackState + filtered actions
        if (item.isMedia && settings.showNotificationActions) {
            val controls = item.mediaControls
            val showPrev = controls?.showPrev ?: item.actions.any {
                NotificationContentExtractor.isMediaSkipPrevTitle(it.title) || NotificationContentExtractor.isMediaRewindTitle(it.title)
            }
            val prevIsRewind = controls?.prevIsRewind ?: false
            val showPlayPause = controls?.showPlayPause ?: (
                mediaProg?.hasMediaController == true ||
                    item.actions.any { NotificationContentExtractor.isMediaPlayPauseTitle(it.title) }
                )
            val showNext = controls?.showNext ?: item.actions.any {
                NotificationContentExtractor.isMediaSkipNextTitle(it.title) || NotificationContentExtractor.isMediaFastForwardTitle(it.title)
            }
            val nextIsFastForward = controls?.nextIsFastForward ?: false

            val isPlaying = when {
                mediaProg?.hasMediaController == true -> mediaProg.isPlaying
                else -> item.actions.any { it.title.contains("pause", true) }
            }
            val mediaBtnDp = settings.mediaControlIconSizeDp.toFloat()
            val playBtnDp = (settings.mediaControlIconSizeDp + 4).coerceIn(24, 48).toFloat()

            // Extra slots: prefer PlaybackState.customActions (Android 13+ standard), else fall back to non-transport notif.actions
            val customActions = controls?.customActions.orEmpty().filter { ca ->
                ca.iconBitmap != null || resolveFallbackMediaIconResOrNull(ca.title) != null
            }.take(2)

            val fallbackNotifExtraIndices = if (customActions.isEmpty()) {
                item.actions.indices.filter { idx ->
                    val act = item.actions[idx]
                    val t = act.title
                    !act.hasRemoteInput &&
                        !NotificationContentExtractor.isMediaPlayPauseTitle(t) &&
                        !NotificationContentExtractor.isMediaSkipPrevTitle(t) &&
                        !NotificationContentExtractor.isMediaSkipNextTitle(t) &&
                        !NotificationContentExtractor.isMediaDismissOrStopTitle(t) &&
                        !(prevIsRewind && NotificationContentExtractor.isMediaRewindTitle(t)) &&
                        !(nextIsFastForward && NotificationContentExtractor.isMediaFastForwardTitle(t)) &&
                        (act.iconBitmap != null || resolveFallbackMediaIconResOrNull(t) != null)
                }.take(2)
            } else {
                emptyList()
            }

            val hasAnyMediaControl = showPrev || showPlayPause || showNext ||
                customActions.isNotEmpty() || fallbackNotifExtraIndices.isNotEmpty()

            if (!hasAnyMediaControl) {
                rv.setViewVisibility(R.id.row_media_controls_bar, View.GONE)
            } else {
                rv.setViewVisibility(R.id.row_media_controls_bar, View.VISIBLE)

                if (showPrev) {
                    rv.setViewVisibility(R.id.row_media_prev, View.VISIBLE)
                    rv.setInt(R.id.row_media_prev, "setBackgroundResource", pillBg)
                    rv.setImageViewResource(
                        R.id.row_media_prev,
                        if (prevIsRewind) R.drawable.ic_media_replay else R.drawable.ic_media_prev
                    )
                    WidgetThemeColor.setColorFilter(rv, R.id.row_media_prev, mode, isLight, lAction, dAction)
                    WidgetScaleHelper.setSquareDp(rv, R.id.row_media_prev, mediaBtnDp)
                    rv.setOnClickFillInIntent(R.id.row_media_prev, Intent().apply {
                        action = DashboardWidgetProvider.ACTION_MEDIA_PREV
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    })
                } else {
                    rv.setViewVisibility(R.id.row_media_prev, View.GONE)
                }

                if (showPlayPause) {
                    rv.setViewVisibility(R.id.row_media_play_pause, View.VISIBLE)
                    rv.setInt(R.id.row_media_play_pause, "setBackgroundResource", pillBg)
                    rv.setImageViewResource(
                        R.id.row_media_play_pause,
                        if (isPlaying) R.drawable.ic_media_pause else R.drawable.ic_media_play
                    )
                    WidgetThemeColor.setColorFilter(rv, R.id.row_media_play_pause, mode, isLight, lAction, dAction)
                    WidgetScaleHelper.setSquareDp(rv, R.id.row_media_play_pause, playBtnDp)
                    rv.setOnClickFillInIntent(R.id.row_media_play_pause, Intent().apply {
                        action = DashboardWidgetProvider.ACTION_MEDIA_PLAY_PAUSE
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    })
                } else {
                    rv.setViewVisibility(R.id.row_media_play_pause, View.GONE)
                }

                if (showNext) {
                    rv.setViewVisibility(R.id.row_media_next, View.VISIBLE)
                    rv.setInt(R.id.row_media_next, "setBackgroundResource", pillBg)
                    rv.setImageViewResource(
                        R.id.row_media_next,
                        if (nextIsFastForward) R.drawable.ic_media_forward else R.drawable.ic_media_next
                    )
                    WidgetThemeColor.setColorFilter(rv, R.id.row_media_next, mode, isLight, lAction, dAction)
                    WidgetScaleHelper.setSquareDp(rv, R.id.row_media_next, mediaBtnDp)
                    rv.setOnClickFillInIntent(R.id.row_media_next, Intent().apply {
                        action = DashboardWidgetProvider.ACTION_MEDIA_NEXT
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    })
                } else {
                    rv.setViewVisibility(R.id.row_media_next, View.GONE)
                }

                val extraSlots = intArrayOf(R.id.row_media_extra_1, R.id.row_media_extra_2)
                for (slot in extraSlots.indices) {
                    val customAct = customActions.getOrNull(slot)
                    val notifActIdx = if (customAct == null) fallbackNotifExtraIndices.getOrNull(slot) else null
                    if (customAct != null) {
                        rv.setViewVisibility(extraSlots[slot], View.VISIBLE)
                        rv.setInt(extraSlots[slot], "setBackgroundResource", pillBg)
                        val actBmp = if (budget != null) budget.tryTake(customAct.iconBitmap) else customAct.iconBitmap
                        if (actBmp != null) {
                            rv.setImageViewBitmap(extraSlots[slot], actBmp)
                            if (customAct.iconIsMonochrome) {
                                WidgetThemeColor.setColorFilter(rv, extraSlots[slot], mode, isLight, lAction, dAction)
                            } else {
                                WidgetThemeColor.clearColorFilter(rv, extraSlots[slot])
                            }
                        } else {
                            rv.setImageViewResource(extraSlots[slot], resolveFallbackMediaIconResOrNull(customAct.title) ?: R.drawable.ic_media_more)
                            WidgetThemeColor.setColorFilter(rv, extraSlots[slot], mode, isLight, lAction, dAction)
                        }
                        WidgetScaleHelper.setSquareDp(rv, extraSlots[slot], mediaBtnDp)
                        rv.setOnClickFillInIntent(extraSlots[slot], Intent().apply {
                            action = DashboardWidgetProvider.ACTION_MEDIA_CUSTOM_ACTION
                            putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                            putExtra(DashboardWidgetProvider.EXTRA_MEDIA_CUSTOM_ACTION_ID, customAct.actionId)
                        })
                    } else if (notifActIdx != null) {
                        val act = item.actions[notifActIdx]
                        rv.setViewVisibility(extraSlots[slot], View.VISIBLE)
                        rv.setInt(extraSlots[slot], "setBackgroundResource", pillBg)
                        val actBmp = if (budget != null) budget.tryTake(act.iconBitmap) else act.iconBitmap
                        if (actBmp != null) {
                            rv.setImageViewBitmap(extraSlots[slot], actBmp)
                            if (act.iconIsMonochrome) {
                                WidgetThemeColor.setColorFilter(rv, extraSlots[slot], mode, isLight, lAction, dAction)
                            } else {
                                WidgetThemeColor.clearColorFilter(rv, extraSlots[slot])
                            }
                        } else {
                            rv.setImageViewResource(extraSlots[slot], resolveFallbackMediaIconResOrNull(act.title) ?: R.drawable.ic_media_more)
                            WidgetThemeColor.setColorFilter(rv, extraSlots[slot], mode, isLight, lAction, dAction)
                        }
                        WidgetScaleHelper.setSquareDp(rv, extraSlots[slot], mediaBtnDp)
                        rv.setOnClickFillInIntent(extraSlots[slot], Intent().apply {
                            action = DashboardWidgetProvider.ACTION_TRIGGER_NOTIF_ACTION
                            putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                            putExtra(DashboardWidgetProvider.EXTRA_ACTION_INDEX, notifActIdx)
                        })
                    } else {
                        rv.setViewVisibility(extraSlots[slot], View.GONE)
                    }
                }
            }
        } else {
            rv.setViewVisibility(R.id.row_media_controls_bar, View.GONE)
        }

        // CallStyle Actions Bar
        val activeCall = item.callInfo?.takeIf {
            it.answerIntent != null || it.declineIntent != null || it.hangUpIntent != null
        }
        val hasCallButtons = activeCall != null
        if (activeCall != null) {
            rv.setViewVisibility(R.id.row_call_actions_bar, View.VISIBLE)
            if (activeCall.answerIntent != null) {
                rv.setViewVisibility(R.id.row_call_answer, View.VISIBLE)
                WidgetTextStyler.setText(rv, R.id.row_call_answer_label, if (activeCall.isVideo) "Video" else "Answer", font, settings.notifActionStyle)
                WidgetScaleHelper.setTextSp(rv, R.id.row_call_answer_label, actionSp)
                rv.setOnClickFillInIntent(R.id.row_call_answer, Intent().apply {
                    action = DashboardWidgetProvider.ACTION_CALL_ANSWER
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                })
            } else {
                rv.setViewVisibility(R.id.row_call_answer, View.GONE)
            }

            if (activeCall.declineIntent != null || activeCall.hangUpIntent != null) {
                val isHangUp = activeCall.hangUpIntent != null && activeCall.answerIntent == null
                rv.setViewVisibility(R.id.row_call_decline, View.VISIBLE)
                WidgetTextStyler.setText(rv, R.id.row_call_decline_label, if (isHangUp) "Hang up" else "Decline", font, settings.notifActionStyle)
                WidgetScaleHelper.setTextSp(rv, R.id.row_call_decline_label, actionSp)
                rv.setOnClickFillInIntent(R.id.row_call_decline, Intent().apply {
                    action = if (isHangUp) DashboardWidgetProvider.ACTION_CALL_HANGUP else DashboardWidgetProvider.ACTION_CALL_DECLINE
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                })
            } else {
                rv.setViewVisibility(R.id.row_call_decline, View.GONE)
            }
        } else {
            rv.setViewVisibility(R.id.row_call_actions_bar, View.GONE)
        }

        // Tap card body -> open notification (attach on both outer ListView item root & card root with package fallback)
        val openFillIn = Intent().apply {
            action = DashboardWidgetProvider.ACTION_OPEN_NOTIFICATION
            putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
            putExtra(DashboardWidgetProvider.EXTRA_PACKAGE_NAME, item.packageName)
        }
        rv.setOnClickFillInIntent(R.id.row_outer_wrapper, openFillIn)
        rv.setOnClickFillInIntent(R.id.row_root, openFillIn)

        // Bottom standard action buttons: Divider Line + Equal-Width Icon + Label Buttons Separated by Dots
        // Only keep the separate action row on custom layouts that opt into DecoratedCustomViewStyle.
        val showStandardActions = settings.showNotificationActions && !item.isMedia && !hasCallButtons && (custom == null || custom.isDecorated)
        val resolvedActions: List<Pair<Int, String>> = if (showStandardActions) {
            buildList {
                val replyIdx = item.actions.indexOfFirst { it.hasRemoteInput }
                if (replyIdx >= 0) add(replyIdx to "Reply")
                item.actions.indices
                    .filter { idx ->
                        val a = item.actions[idx]
                        !a.hasRemoteInput && (a.title.isNotBlank() || (settings.showNotificationActionIcons && a.iconBitmap != null))
                    }
                    .take(4 - size)
                    .forEach { idx -> add(idx to item.actions[idx].title) }
            }
        } else {
            emptyList()
        }

        if (resolvedActions.isEmpty()) {
            rv.setViewVisibility(R.id.row_actions_divider, View.GONE)
            rv.setViewVisibility(R.id.row_actions_bar, View.GONE)
        } else {
            rv.setViewVisibility(R.id.row_actions_divider, View.VISIBLE)
            WidgetThemeColor.setBackgroundColor(rv, R.id.row_actions_divider, mode, isLight, 0x220F172A, 0x26FFFFFF)
            rv.setViewVisibility(R.id.row_actions_bar, View.VISIBLE)

            val slotIds = intArrayOf(R.id.row_action_0, R.id.row_action_1, R.id.row_action_2, R.id.row_action_3)
            val iconIds = intArrayOf(R.id.row_action_icon_0, R.id.row_action_icon_1, R.id.row_action_icon_2, R.id.row_action_icon_3)
            val labelIds = intArrayOf(R.id.row_action_label_0, R.id.row_action_label_1, R.id.row_action_label_2, R.id.row_action_label_3)
            val dotIds = intArrayOf(R.id.row_action_dot_0, R.id.row_action_dot_1, R.id.row_action_dot_2)
            val lDot = (lMeta and 0x00FFFFFF) or (0x99 shl 24)
            val dDot = (dMeta and 0x00FFFFFF) or (0x99 shl 24)
            val actionIconDp = settings.notifActionIconSizeDp.toFloat()
            val actionPadHPx = (2f * density).roundToInt()
            val actionPadVPx = (settings.notifActionRowPaddingVerticalDp * density).roundToInt()

            for (slot in slotIds.indices) {
                val entry = resolvedActions.getOrNull(slot)
                if (entry != null) {
                    val (actIdx, label) = entry
                    val actItem = item.actions.getOrNull(actIdx)
                    rv.setViewVisibility(slotIds[slot], View.VISIBLE)
                    rv.setViewPadding(slotIds[slot], actionPadHPx, actionPadVPx, actionPadHPx, actionPadVPx)

                    val rawBmp = if (settings.showNotificationActionIcons) actItem?.iconBitmap else null
                    val actBmp = if (budget != null) budget.tryTake(rawBmp) else rawBmp
                    if (actBmp != null) {
                        rv.setViewVisibility(iconIds[slot], View.VISIBLE)
                        rv.setImageViewBitmap(iconIds[slot], actBmp)
                        WidgetScaleHelper.setSquareDp(rv, iconIds[slot], actionIconDp)
                        if (actItem?.iconIsMonochrome == true) {
                            WidgetThemeColor.setColorFilter(rv, iconIds[slot], mode, isLight, lAction, dAction)
                        } else {
                            WidgetThemeColor.clearColorFilter(rv, iconIds[slot])
                        }
                    } else {
                        rv.setViewVisibility(iconIds[slot], View.GONE)
                    }

                    if (label.isNotBlank()) {
                        rv.setViewVisibility(labelIds[slot], View.VISIBLE)
                        WidgetTextStyler.setText(rv, labelIds[slot], label, font, settings.notifActionStyle)
                        WidgetThemeColor.setTextColor(rv, labelIds[slot], mode, isLight, lAction, dAction)
                        WidgetScaleHelper.setTextSp(rv, labelIds[slot], actionSp)
                    } else {
                        rv.setViewVisibility(labelIds[slot], View.GONE)
                    }

                    rv.setOnClickFillInIntent(slotIds[slot], Intent().apply {
                        action = DashboardWidgetProvider.ACTION_TRIGGER_NOTIF_ACTION
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                        putExtra(DashboardWidgetProvider.EXTRA_ACTION_INDEX, actIdx)
                    })
                } else {
                    rv.setViewVisibility(slotIds[slot], View.GONE)
                }
            }
            for (d in dotIds.indices) {
                if (d + 1 < resolvedActions.size) {
                    rv.setViewVisibility(dotIds[d], View.VISIBLE)
                    WidgetThemeColor.setTextColor(rv, dotIds[d], mode, isLight, lDot, dDot)
                    WidgetScaleHelper.setTextSp(rv, dotIds[d], actionSp)
                } else {
                    rv.setViewVisibility(dotIds[d], View.GONE)
                }
            }
        }

        return rv
    }

    private fun resolveFallbackMediaIconResOrNull(title: String): Int? {
        val lower = title.lowercase()
        return when {
            lower.contains("like") || lower.contains("fav") || lower.contains("heart") || lower.contains("love") || lower.contains("thumb") ->
                R.drawable.ic_media_favorite
            lower.contains("shuffle") -> R.drawable.ic_media_shuffle
            lower.contains("repeat") || lower.contains("loop") -> R.drawable.ic_media_repeat
            lower.contains("rewind") || lower.contains("replay") || lower.contains("-10") || lower.contains("-15") || lower.contains("-30") ->
                R.drawable.ic_media_replay
            lower.contains("forward") || lower.contains("+10") || lower.contains("+15") || lower.contains("+30") ->
                R.drawable.ic_media_forward
            else -> null
        }
    }

    private fun tintProgressBar(rv: RemoteViews, colorArgb: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rv.setColorStateList(R.id.row_progress_bar, "setProgressTintList", ColorStateList.valueOf(colorArgb))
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
}

private class DashboardUnifiedListFactory(
    private val context: Context
) : RemoteViewsService.RemoteViewsFactory {

    @Volatile
    private var snap: WidgetListSnapshot? = null

    private fun ensureSnap(): WidgetListSnapshot =
        snap ?: WidgetRowBuilder.loadSnapshot(context).also { snap = it }

    override fun onCreate() {
        // Loaded lazily on first onDataSetChanged / getCount call
    }

    override fun onDataSetChanged() {
        snap = WidgetRowBuilder.loadSnapshot(context)
    }

    override fun onDestroy() {
        snap = null
    }

    override fun getCount(): Int = ensureSnap().rows.size
    override fun getViewTypeCount(): Int = 4
    override fun getLoadingView(): RemoteViews? = null
    override fun getItemId(position: Int): Long = ensureSnap().rows.getOrNull(position)?.stableId ?: position.toLong()
    override fun hasStableIds(): Boolean = true

    override fun getViewAt(position: Int): RemoteViews {
        val current = ensureSnap()
        val row = current.rows.getOrNull(position) ?: return RemoteViews(context.packageName, R.layout.widget_item_notifications_empty)
        val isLight = DashboardWidgetProvider.resolveIsLight(context, current.settings.themeMode)
        val hasNextRow = position < current.rows.lastIndex
        return WidgetRowBuilder.buildRowView(context, current, row, isLight, hasNextRow = hasNextRow)
    }
}
