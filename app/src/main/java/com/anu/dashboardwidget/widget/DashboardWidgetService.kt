package com.anu.dashboardwidget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.text.format.DateFormat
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
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.service.NotificationHub
import java.util.IdentityHashMap
import kotlin.math.roundToInt

class DashboardWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        return DashboardUnifiedListFactory(applicationContext, appWidgetId)
    }
}

internal fun stablePositiveHash64(input: String): Long {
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
    data class NotificationCard(
        val item: ActiveNotificationItem,
        val stackCount: Int = 1,
        val stackExpanded: Boolean = false
    ) : WidgetRowItem {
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
    private val seenInCurrentRow = IdentityHashMap<Bitmap, Boolean>()
    private var usedBytes = 0

    fun beginRow() {
        seenInCurrentRow.clear()
    }

    fun tryTake(bitmap: Bitmap?): Bitmap? {
        if (bitmap == null || bitmap.isRecycled) return null
        if (seenInCurrentRow.containsKey(bitmap)) return bitmap
        val bytes = bitmap.allocationByteCount.coerceAtLeast(bitmap.byteCount)
        if (usedBytes + bytes > maxBytes) return null
        seenInCurrentRow[bitmap] = true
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
    internal const val MAX_COLLECTION_BITMAP_BYTES = 600_000
    internal const val MAX_SINGLE_ROW_BITMAP_BYTES = 450_000
    internal const val VIEW_TYPE_COUNT = 5

    fun loadSnapshot(
        context: Context,
        appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    ): WidgetListSnapshot {
        val settings = SettingsStore.effectiveSettings(context, appWidgetId)
        DashboardSnapshotStore.ensureLoaded(context)

        val weatherState = DashboardSnapshotStore.weatherState.value
        val weatherSnapshot = DashboardSnapshotStore.currentWeatherSnapshot()
        val hasCalendarPerm = CalendarRepository.hasCalendarPermission(context)
        val events = if (hasCalendarPerm) DashboardSnapshotStore.events.value.take(settings.calendarEventCount) else emptyList()
        val hasNotifPerm = NotificationHub.hasNotificationAccess(context)
        val is24h = DateFormat.is24HourFormat(context)

        val batch = if (settings.showNotificationsSection) {
            NotificationHub.widgetNotificationBatch(context, appWidgetId)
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
                if (settings.stackNotificationsByApp) {
                    val stackBuckets = LinkedHashMap<String, MutableList<ActiveNotificationItem>>()
                    val orderedEntries = ArrayList<Any>(batch.visible.size)
                    for (notif in batch.visible) {
                        val keepUnstacked = notif.callInfo != null || notif.isMedia || notif.isRulePinned
                        if (keepUnstacked) {
                            orderedEntries.add(notif)
                        } else {
                            val bucket = stackBuckets[notif.packageName]
                            if (bucket == null) {
                                val created = mutableListOf(notif)
                                stackBuckets[notif.packageName] = created
                                orderedEntries.add(notif.packageName)
                            } else {
                                bucket.add(notif)
                            }
                        }
                    }
                    for (entry in orderedEntries) {
                        when (entry) {
                            is ActiveNotificationItem -> built.add(WidgetRowItem.NotificationCard(entry))
                            is String -> {
                                val group = stackBuckets[entry] ?: continue
                                if (group.size <= 1) {
                                    built.add(WidgetRowItem.NotificationCard(group.first()))
                                } else {
                                    val expanded = NotificationHub.isAppStackExpanded(entry)
                                    built.add(
                                        WidgetRowItem.NotificationCard(
                                            item = group.first(),
                                            stackCount = group.size,
                                            stackExpanded = expanded
                                        )
                                    )
                                    if (expanded) {
                                        for (idx in 1 until group.size) {
                                            built.add(WidgetRowItem.NotificationCard(group[idx]))
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    batch.visible.forEach { built.add(WidgetRowItem.NotificationCard(it)) }
                }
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
    fun buildCollectionItems(
        context: Context,
        isLight: Boolean,
        appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
        maxBitmapBytes: Int = MAX_COLLECTION_BITMAP_BYTES,
        allowCustomContentViews: Boolean = true
    ): RemoteViews.RemoteCollectionItems {
        val snap = loadSnapshot(context, appWidgetId)
        val budget = CollectionBitmapBudget(maxBitmapBytes)
        val builder = RemoteViews.RemoteCollectionItems.Builder()
            .setHasStableIds(true)
            .setViewTypeCount(VIEW_TYPE_COUNT)
        val lastIdx = snap.rows.lastIndex
        snap.rows.forEachIndexed { idx, row ->
            budget.beginRow()
            builder.addItem(
                row.stableId,
                buildRowView(
                    context = context,
                    snap = snap,
                    row = row,
                    isLight = isLight,
                    bitmapBudget = budget,
                    hasNextRow = idx < lastIdx,
                    allowCustomContentViews = allowCustomContentViews
                )
            )
        }
        return builder.build()
    }

    fun buildRowView(
        context: Context,
        snap: WidgetListSnapshot,
        row: WidgetRowItem,
        isLight: Boolean,
        bitmapBudget: CollectionBitmapBudget? = null,
        hasNextRow: Boolean = false,
        allowCustomContentViews: Boolean = true
    ): RemoteViews = when (row) {
        WidgetRowItem.WeatherCalendar -> bindWeatherCalendarRow(context, snap, isLight, hasNextRow)
        is WidgetRowItem.NotificationCard -> NotificationRowBinder.bind(
            context = context,
            snap = snap,
            item = row.item,
            isLight = isLight,
            budget = bitmapBudget,
            hasNextRow = hasNextRow,
            stackCount = row.stackCount,
            stackExpanded = row.stackExpanded,
            allowCustomContentViews = allowCustomContentViews
        )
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
        val lColor = settings.lightColors.moreNotifsColorArgb ?: DashboardDefaults.DEFAULT_EMPTY_MORE_NOTIFS_COLOR_ARGB
        val dColor = settings.darkColors.moreNotifsColorArgb ?: DashboardDefaults.DEFAULT_EMPTY_MORE_NOTIFS_COLOR_ARGB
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
        val lColor = settings.lightColors.emptyNotifsColorArgb ?: DashboardDefaults.DEFAULT_EMPTY_MORE_NOTIFS_COLOR_ARGB
        val dColor = settings.darkColors.emptyNotifsColorArgb ?: DashboardDefaults.DEFAULT_EMPTY_MORE_NOTIFS_COLOR_ARGB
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
}

private class DashboardUnifiedListFactory(
    private val context: Context,
    private val appWidgetId: Int
) : RemoteViewsService.RemoteViewsFactory {

    @Volatile
    private var snap: WidgetListSnapshot? = null

    private fun ensureSnap(): WidgetListSnapshot =
        snap ?: WidgetRowBuilder.loadSnapshot(context, appWidgetId).also { snap = it }

    override fun onCreate() {
        // Loaded lazily on first onDataSetChanged / getCount call
    }

    override fun onDataSetChanged() {
        snap = WidgetRowBuilder.loadSnapshot(context, appWidgetId)
    }

    override fun onDestroy() {
        snap = null
    }

    override fun getCount(): Int = ensureSnap().rows.size
    override fun getViewTypeCount(): Int = WidgetRowBuilder.VIEW_TYPE_COUNT
    override fun getLoadingView(): RemoteViews? = null
    override fun getItemId(position: Int): Long = ensureSnap().rows.getOrNull(position)?.stableId ?: position.toLong()
    override fun hasStableIds(): Boolean = true

    override fun getViewAt(position: Int): RemoteViews {
        val current = ensureSnap()
        val row = current.rows.getOrNull(position) ?: return RemoteViews(context.packageName, R.layout.widget_item_notifications_empty)
        val isLight = DashboardWidgetProvider.resolveIsLight(context, current.settings.themeMode)
        val hasNextRow = position < current.rows.lastIndex
        val rowBudget = CollectionBitmapBudget(WidgetRowBuilder.MAX_SINGLE_ROW_BITMAP_BYTES)
        return WidgetRowBuilder.buildRowView(
            context = context,
            snap = current,
            row = row,
            isLight = isLight,
            bitmapBudget = rowBudget,
            hasNextRow = hasNextRow
        )
    }
}
