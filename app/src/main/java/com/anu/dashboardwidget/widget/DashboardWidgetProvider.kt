package com.anu.dashboardwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import com.anu.dashboardwidget.DirectReplyActivity
import com.anu.dashboardwidget.HistoryActivity
import com.anu.dashboardwidget.MainActivity
import com.anu.dashboardwidget.RulesActivity
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.runQuietly
import kotlinx.coroutines.CancellationException
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.BottomBarItem
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.MediaProgressInfo
import com.anu.dashboardwidget.model.NotificationChronometerInfo
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.CallActionKind
import com.anu.dashboardwidget.service.MediaTransportCommand
import com.anu.dashboardwidget.service.NotificationHub
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

private data class WidgetFullRenderKey(
    val settings: DashboardSettings,
    val isLight: Boolean,
    val is24h: Boolean,
    val hasNotifPerm: Boolean,
    val todayEpochDay: Long
)

private data class NotificationItemDigest(
    val key: String,
    val postTime: Long,
    val totalMessageCount: Int,
    val flags: Int,
    val accentColorArgb: Int?,
    val ruleHighlightColorArgb: Int?,
    val chronometer: NotificationChronometerInfo?,
    val mediaProgress: MediaProgressInfo?,
    val contentDigest: Long
)

private data class NotificationRenderFingerprint(
    val items: List<NotificationItemDigest>,
    val totalCount: Int,
    val hiddenCount: Int,
    val hasClearable: Boolean,
    val expandedChatKeys: Set<String>,
    val expandedStackPackages: Set<String>
)

private data class RenderedWidgetState(
    val fullKey: WidgetFullRenderKey,
    val notificationFingerprint: NotificationRenderFingerprint?,
    val bottomBarCountSlot: Int,
    val bottomBarClearSlot: Int
)

private data class BuiltWidgetPayload(
    val views: RemoteViews,
    val state: RenderedWidgetState
)

class DashboardWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        DashboardWidgetUpdater.onWidgetPresenceChanged(context, hasWidgets = true)
        DashboardWidgetUpdater.schedulePeriodicRefresh(context)
        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(context, forceWeather = false)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val appCtx = context.applicationContext
        val idsCopy = appWidgetIds.copyOf()
        runAsyncBroadcast {
            DashboardWidgetUpdater.onWidgetsDeleted(appCtx, idsCopy)
        }
    }

    override fun onDisabled(context: Context) {
        DashboardWidgetUpdater.onWidgetPresenceChanged(context, hasWidgets = false)
        DashboardWidgetUpdater.cancelPeriodicRefresh(context)
        super.onDisabled(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val appCtx = context.applicationContext
        val idsCopy = appWidgetIds.copyOf()
        DashboardWidgetUpdater.onWidgetPresenceChanged(appCtx, hasWidgets = idsCopy.isNotEmpty())
        runAsyncBroadcast {
            SettingsStore.ensureLoaded(appCtx)
            DashboardSnapshotStore.ensureLoaded(appCtx)
            DashboardWidgetUpdater.updateWidgetsSuspended(appCtx, idsCopy, notifyListDataChanged = true)
            DashboardWidgetUpdater.schedulePeriodicRefresh(appCtx)
            DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(
                appCtx,
                forceWeather = false,
                forceWidgetRedraw = false,
                requireActiveWidgets = true
            )
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val appCtx = context.applicationContext
        runAsyncBroadcast {
            DashboardWidgetUpdater.updateWidgetsSuspended(
                appCtx,
                intArrayOf(appWidgetId),
                notifyListDataChanged = true
            )
        }
    }

    private fun runAsyncBroadcast(timeoutMs: Long = 12_000L, block: suspend () -> Unit) {
        val pendingResult = runCatching { goAsync() }.getOrNull()
        AppCoroutineScopes.io.launch {
            try {
                withTimeoutOrNull(timeoutMs) { block() }
            } finally {
                if (pendingResult != null) runQuietly { pendingResult.finish() }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appCtx = context.applicationContext
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                if (intent.action == Intent.ACTION_LOCALE_CHANGED ||
                    intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
                ) {
                    MainActivity.clearInstalledAppsCache()
                    NotificationHub.onLocaleChanged()
                }
                clearRenderedWidgetStates()
                runAsyncBroadcast {
                    if (DashboardWidgetUpdater.hasActiveWidgets(appCtx, forceQuery = true)) {
                        DashboardWidgetUpdater.syncScreenStateMonitoring(appCtx)
                        DashboardWidgetUpdater.schedulePeriodicRefresh(appCtx, forceBoundaryReschedule = true)
                        DashboardWidgetPreviewBuilder.updateDynamicPreview(appCtx)
                        DashboardWidgetUpdater.refreshWeatherAndCalendarSuspended(
                            context = appCtx,
                            forceWeather = false,
                            forceWidgetRedraw = true,
                            requireActiveWidgets = true
                        )
                    } else {
                        DashboardWidgetUpdater.cancelPeriodicRefresh(appCtx)
                    }
                }
            }
            ACTION_REFRESH -> {
                NotificationHub.refresh()
                runAsyncBroadcast {
                    DashboardWidgetUpdater.refreshWeatherAndCalendarSuspended(
                        context = appCtx,
                        forceWeather = true,
                        forceWidgetRedraw = true,
                        allowWhenScreenOff = true
                    )
                }
            }
            ACTION_OPEN_FORECAST -> {
                if (SettingsStore.isLoaded()) {
                    openWeatherTarget(appCtx)
                } else {
                    runAsyncBroadcast { openWeatherTarget(appCtx) }
                }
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
                    if (SettingsStore.isLoaded()) {
                        val mins = SettingsStore.ensureLoaded(appCtx).settings.defaultSnoozeMinutes
                        NotificationHub.snooze(appCtx, key, mins)
                    } else {
                        runAsyncBroadcast {
                            val mins = SettingsStore.ensureLoaded(appCtx).settings.defaultSnoozeMinutes
                            NotificationHub.snooze(appCtx, key, mins)
                        }
                    }
                }
            }
            ACTION_CLEAR_ALL -> {
                val widgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID
                )
                if (SettingsStore.isLoaded()) {
                    NotificationHub.clearAllClearable(appCtx, widgetId)
                } else {
                    runAsyncBroadcast { NotificationHub.clearAllClearable(appCtx, widgetId) }
                }
            }
            ACTION_OPEN_NOTIFICATION -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME)
                if (!key.isNullOrBlank() || !pkg.isNullOrBlank()) {
                    NotificationHub.openNotification(context, key.orEmpty(), pkg)
                }
            }
            ACTION_CONTENT_VIEW_CLICK -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME)
                val idx = intent.getIntExtra(EXTRA_ACTION_INDEX, -1)
                if (!key.isNullOrBlank() || !pkg.isNullOrBlank()) {
                    NotificationHub.triggerContentViewClick(context, key.orEmpty(), idx, pkg)
                }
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
            ACTION_MEDIA_PREV -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                if (!key.isNullOrBlank()) NotificationHub.sendMediaTransport(context, key, MediaTransportCommand.PREVIOUS)
            }
            ACTION_MEDIA_PLAY_PAUSE -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                if (!key.isNullOrBlank()) NotificationHub.sendMediaTransport(context, key, MediaTransportCommand.PLAY_PAUSE)
            }
            ACTION_MEDIA_NEXT -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                if (!key.isNullOrBlank()) NotificationHub.sendMediaTransport(context, key, MediaTransportCommand.NEXT)
            }
            ACTION_CALL_ANSWER -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                if (!key.isNullOrBlank()) NotificationHub.triggerCallAction(context, key, CallActionKind.ANSWER)
            }
            ACTION_CALL_DECLINE -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                if (!key.isNullOrBlank()) NotificationHub.triggerCallAction(context, key, CallActionKind.DECLINE)
            }
            ACTION_CALL_HANGUP -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                if (!key.isNullOrBlank()) NotificationHub.triggerCallAction(context, key, CallActionKind.HANGUP)
            }
            ACTION_OPEN_EVENT -> {
                val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L)
                val begin = intent.getLongExtra(EXTRA_EVENT_BEGIN, 0L)
                val end = intent.getLongExtra(EXTRA_EVENT_END, 0L)
                if (SettingsStore.isLoaded()) {
                    openCalendarEventTarget(appCtx, eventId, begin, end)
                } else {
                    runAsyncBroadcast { openCalendarEventTarget(appCtx, eventId, begin, end) }
                }
            }
            ACTION_TOGGLE_CHAT_EXPANDED -> {
                val key = intent.getStringExtra(EXTRA_NOTIF_KEY)
                if (!key.isNullOrBlank()) NotificationHub.toggleConversationExpanded(context, key)
            }
            ACTION_TOGGLE_APP_STACK -> {
                val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME)
                if (!pkg.isNullOrBlank()) NotificationHub.toggleAppStackExpanded(context, pkg)
            }
            ACTION_OPEN_CALENDAR -> {
                if (SettingsStore.isLoaded()) {
                    openCalendarTarget(appCtx)
                } else {
                    runAsyncBroadcast { openCalendarTarget(appCtx) }
                }
            }
        }
    }

    companion object {
        private const val TAG = "DashboardWidgetProvider"
        private const val FALLBACK_COLLECTION_BITMAP_BYTES = 160_000
        private const val GOOGLE_WEATHER_DYNACT_URI = "dynact://velour/weather/ProxyActivity"
        private const val FALLBACK_WEATHER_WEB_URL = "https://weather.com"

        const val ACTION_REFRESH = "com.anu.dashboardwidget.ACTION_REFRESH"
        const val ACTION_DISMISS_NOTIFICATION = "com.anu.dashboardwidget.ACTION_DISMISS_NOTIFICATION"
        const val ACTION_SNOOZE_NOTIFICATION = "com.anu.dashboardwidget.ACTION_SNOOZE_NOTIFICATION"
        const val ACTION_CLEAR_ALL = "com.anu.dashboardwidget.ACTION_CLEAR_ALL"
        const val ACTION_OPEN_NOTIFICATION = "com.anu.dashboardwidget.ACTION_OPEN_NOTIFICATION"
        const val ACTION_CONTENT_VIEW_CLICK = "com.anu.dashboardwidget.ACTION_CONTENT_VIEW_CLICK"
        const val ACTION_TRIGGER_NOTIF_ACTION = "com.anu.dashboardwidget.ACTION_TRIGGER_NOTIF_ACTION"
        const val ACTION_OPEN_EVENT = "com.anu.dashboardwidget.ACTION_OPEN_EVENT"
        const val ACTION_OPEN_CALENDAR = "com.anu.dashboardwidget.ACTION_OPEN_CALENDAR"
        const val ACTION_TOGGLE_CHAT_EXPANDED = "com.anu.dashboardwidget.ACTION_TOGGLE_CHAT_EXPANDED"
        const val ACTION_TOGGLE_APP_STACK = "com.anu.dashboardwidget.ACTION_TOGGLE_APP_STACK"
        const val ACTION_OPEN_FORECAST = "com.anu.dashboardwidget.ACTION_OPEN_FORECAST"
        const val ACTION_OPEN_OVERVIEW = "com.anu.dashboardwidget.ACTION_OPEN_OVERVIEW"
        const val ACTION_MEDIA_PREV = "com.anu.dashboardwidget.ACTION_MEDIA_PREV"
        const val ACTION_MEDIA_PLAY_PAUSE = "com.anu.dashboardwidget.ACTION_MEDIA_PLAY_PAUSE"
        const val ACTION_MEDIA_NEXT = "com.anu.dashboardwidget.ACTION_MEDIA_NEXT"
        const val ACTION_CALL_ANSWER = "com.anu.dashboardwidget.ACTION_CALL_ANSWER"
        const val ACTION_CALL_DECLINE = "com.anu.dashboardwidget.ACTION_CALL_DECLINE"
        const val ACTION_CALL_HANGUP = "com.anu.dashboardwidget.ACTION_CALL_HANGUP"

        const val EXTRA_NOTIF_KEY = "extra_notif_key"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_ACTION_INDEX = "extra_action_index"
        const val EXTRA_EVENT_ID = "extra_event_id"
        const val EXTRA_EVENT_BEGIN = "extra_event_begin"
        const val EXTRA_EVENT_END = "extra_event_end"

        private val BOTTOM_BAR_COUNT_SLOTS = intArrayOf(
            R.id.widget_bb_count_0, R.id.widget_bb_count_1, R.id.widget_bb_count_2,
            R.id.widget_bb_count_3, R.id.widget_bb_count_4, R.id.widget_bb_count_5
        )
        private val BOTTOM_BAR_ICON_SLOTS = intArrayOf(
            R.id.widget_bb_icon_0, R.id.widget_bb_icon_1, R.id.widget_bb_icon_2,
            R.id.widget_bb_icon_3, R.id.widget_bb_icon_4, R.id.widget_bb_icon_5
        )
        private val BOTTOM_BAR_GAP_SLOTS = intArrayOf(
            R.id.widget_bb_gap_0, R.id.widget_bb_gap_1, R.id.widget_bb_gap_2,
            R.id.widget_bb_gap_3, R.id.widget_bb_gap_4
        )

        private val renderedStates = ConcurrentHashMap<Int, RenderedWidgetState>()

        internal fun invalidateRenderedWidgets(appWidgetIds: IntArray) {
            appWidgetIds.forEach { renderedStates.remove(it) }
        }

        internal fun clearRenderedWidgetStates() {
            renderedStates.clear()
        }

        @Volatile
        private var observedSystemNightMode: Int = Configuration.UI_MODE_NIGHT_UNDEFINED

        fun updateObservedSystemNightMode(nightMode: Int) {
            observedSystemNightMode = nightMode
        }

        private fun buildFallbackWeatherWebIntent(): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse(FALLBACK_WEATHER_WEB_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        private fun buildDefaultWeatherIntent(context: Context): Intent {
            val dynactIntent = Intent(Intent.ACTION_VIEW, Uri.parse(GOOGLE_WEATHER_DYNACT_URI)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return if (dynactIntent.resolveActivity(context.packageManager) != null) {
                dynactIntent
            } else {
                buildFallbackWeatherWebIntent()
            }
        }

        private fun buildPackageLaunchIntent(context: Context, packageName: String): Intent? {
            val pkg = packageName.trim()
            if (pkg.isEmpty()) return null
            return context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
        }

        fun buildWeatherLaunchIntent(context: Context): Intent {
            val customPkg = SettingsStore.ensureLoaded(context).settings.weatherAppPackage
            buildPackageLaunchIntent(context, customPkg)?.let { return it }
            return buildDefaultWeatherIntent(context)
        }

        fun openWeatherTarget(context: Context) {
            val primary = buildWeatherLaunchIntent(context)
            val launched = runCatching {
                context.startActivity(primary)
                true
            }.getOrDefault(false)
            if (!launched) {
                val fallback = buildDefaultWeatherIntent(context)
                val fallbackOk = runCatching {
                    context.startActivity(fallback)
                    true
                }.getOrDefault(false)
                if (!fallbackOk) {
                    runQuietly { context.startActivity(buildFallbackWeatherWebIntent()) }
                }
            }
        }

        fun buildCalendarLaunchIntent(context: Context): Intent {
            val pm = context.packageManager
            val customPkg = SettingsStore.ensureLoaded(context).settings.calendarAppPackage.trim()
            if (customPkg.isNotEmpty()) {
                val targeted = CalendarRepository.buildOpenCalendarIntent().setPackage(customPkg)
                if (targeted.resolveActivity(pm) != null) return targeted
                buildPackageLaunchIntent(context, customPkg)?.let { return it }
            }
            val defaultCal = CalendarRepository.buildOpenCalendarIntent()
            return if (defaultCal.resolveActivity(pm) != null) {
                defaultCal
            } else {
                MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW)
            }
        }

        fun buildCalendarEventLaunchIntent(
            context: Context,
            eventId: Long,
            beginMillis: Long,
            endMillis: Long
        ): Intent {
            if (eventId < 0L) return buildCalendarLaunchIntent(context)
            val pm = context.packageManager
            val customPkg = SettingsStore.ensureLoaded(context).settings.calendarAppPackage.trim()
            if (customPkg.isNotEmpty()) {
                val targetedEvent = CalendarRepository.buildOpenEventIntent(eventId, beginMillis, endMillis)
                    .setPackage(customPkg)
                if (targetedEvent.resolveActivity(pm) != null) return targetedEvent
                buildPackageLaunchIntent(context, customPkg)?.let { return it }
            }
            val defaultEvent = CalendarRepository.buildOpenEventIntent(eventId, beginMillis, endMillis)
            return if (defaultEvent.resolveActivity(pm) != null) {
                defaultEvent
            } else {
                buildCalendarLaunchIntent(context)
            }
        }

        fun openCalendarTarget(context: Context) {
            val primary = buildCalendarLaunchIntent(context)
            val launched = runCatching {
                context.startActivity(primary)
                true
            }.getOrDefault(false)
            if (!launched) {
                runQuietly { context.startActivity(CalendarRepository.buildOpenCalendarIntent()) }
            }
        }

        fun openCalendarEventTarget(context: Context, eventId: Long, beginMillis: Long, endMillis: Long) {
            val primary = buildCalendarEventLaunchIntent(context, eventId, beginMillis, endMillis)
            val launched = runCatching {
                context.startActivity(primary)
                true
            }.getOrDefault(false)
            if (!launched) {
                val fallback = if (eventId >= 0L) {
                    CalendarRepository.buildOpenEventIntent(eventId, beginMillis, endMillis)
                } else {
                    CalendarRepository.buildOpenCalendarIntent()
                }
                runQuietly { context.startActivity(fallback) }
            }
        }

        fun resolveIsLight(context: Context, mode: WidgetThemeMode): Boolean = when (mode) {
            WidgetThemeMode.LIGHT -> true
            WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> false
            WidgetThemeMode.SYSTEM -> {
                val observed = observedSystemNightMode
                val effective = if (observed == Configuration.UI_MODE_NIGHT_YES || observed == Configuration.UI_MODE_NIGHT_NO) {
                    observed
                } else {
                    context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                }
                effective != Configuration.UI_MODE_NIGHT_YES
            }
        }

        private fun widgetRequestCode(appWidgetId: Int, slot: Int): Int =
            ((appWidgetId.coerceAtLeast(0) and 0x00FFFFFF) shl 5) + (slot and 0x1F)

        private fun computeFullRenderKey(
            context: Context,
            settings: DashboardSettings,
            isLight: Boolean
        ): WidgetFullRenderKey = WidgetFullRenderKey(
            settings = settings,
            isLight = isLight,
            is24h = DateFormat.is24HourFormat(context),
            hasNotifPerm = NotificationHub.hasNotificationAccess(context),
            todayEpochDay = LocalDate.now().toEpochDay()
        )

        private fun resolveVisibleBottomBarItems(settings: DashboardSettings): List<BottomBarItem> =
            if (!settings.showBottomBar) {
                emptyList()
            } else {
                settings.bottomBarItemOrder.filter { item ->
                    when (item) {
                        BottomBarItem.COUNT, BottomBarItem.CLEAR_ALL ->
                            settings.showNotificationsSection && settings.isBottomBarItemEnabled(item)
                        else -> settings.isBottomBarItemEnabled(item)
                    }
                }
            }

        private fun mixHash(acc: Long, value: Long): Long =
            (acc xor value) * 0x100000001b3L

        private fun mixString(acc: Long, value: CharSequence?): Long {
            var h = mixHash(acc, (value?.length ?: -1).toLong())
            if (value != null) {
                for (i in 0 until value.length) {
                    h = mixHash(h, value[i].code.toLong())
                }
            }
            return h
        }

        private fun digestNotificationItem(item: ActiveNotificationItem): NotificationItemDigest {
            var flags = 0
            if (item.showWhen) flags = flags or (1 shl 0)
            if (item.isClearable) flags = flags or (1 shl 1)
            if (item.isOngoing) flags = flags or (1 shl 2)
            if (item.isPromotedOngoing) flags = flags or (1 shl 3)
            if (item.isMedia) flags = flags or (1 shl 4)
            if (item.isColorized) flags = flags or (1 shl 5)
            if (item.isInboxStyle) flags = flags or (1 shl 6)
            if (item.isGroupConversation) flags = flags or (1 shl 7)
            if (item.isRulePinned) flags = flags or (1 shl 8)
            if (item.isRuleForceIncluded) flags = flags or (1 shl 9)
            if (item.isRuleHiddenFromWidget) flags = flags or (1 shl 10)

            var h = -0x340d631b7bdddcdbL
            h = mixString(h, item.appName)
            h = mixString(h, item.subText)
            h = mixString(h, item.infoText)
            h = mixString(h, item.shortCriticalText)
            h = mixString(h, item.title)
            h = mixString(h, item.text)
            h = mixString(h, item.formattedText)

            h = mixHash(h, item.messages.size.toLong())
            for (m in item.messages) {
                h = mixString(h, m.sender)
                h = mixString(h, m.text)
                h = mixHash(h, m.timestampMillis)
                h = mixHash(h, if (m.isFromSelf) 1L else 0L)
                h = mixString(h, m.attachmentLabel)
                h = mixHash(h, System.identityHashCode(m.senderAvatarBitmap).toLong())
                h = mixHash(h, System.identityHashCode(m.attachmentPreviewBitmap).toLong())
            }

            h = mixHash(h, item.actions.size.toLong())
            for (a in item.actions) {
                h = mixString(h, a.title)
                h = mixHash(h, if (a.hasRemoteInput) 1L else 0L)
                h = mixHash(h, if (a.iconIsMonochrome) 1L else 0L)
                h = mixHash(h, System.identityHashCode(a.iconBitmap).toLong())
            }

            item.callInfo?.let { c ->
                h = mixHash(h, 0xCA11L)
                h = mixHash(h, if (c.isVideo) 1L else 0L)
                h = mixString(h, c.callerName)
                h = mixString(h, c.verificationText)
                h = mixHash(h, (c.answerColorArgb ?: 0).toLong())
                h = mixHash(h, (c.declineColorArgb ?: 0).toLong())
                h = mixHash(h, (if (c.answerIntent != null) 1L else 0L) or (if (c.declineIntent != null) 2L else 0L) or (if (c.hangUpIntent != null) 4L else 0L))
            }

            item.progress?.let { p ->
                h = mixHash(h, 0x900DL)
                h = mixHash(h, p.progress.toLong())
                h = mixHash(h, p.max.toLong())
                h = mixHash(h, (if (p.indeterminate) 1L else 0L) or (if (p.isProgressStyle) 2L else 0L) or (if (p.styledByProgress) 4L else 0L))
                h = mixHash(h, System.identityHashCode(p.renderedBarBitmap).toLong())
                for (s in p.segments) {
                    h = mixHash(h, s.length.toLong())
                    h = mixHash(h, (s.colorArgb ?: 0).toLong())
                }
                for (pt in p.points) {
                    h = mixHash(h, pt.position.toLong())
                    h = mixHash(h, (pt.colorArgb ?: 0).toLong())
                }
            }

            h = mixHash(h, System.identityHashCode(item.appIconBitmap).toLong())
            h = mixHash(h, System.identityHashCode(item.largeIconBitmap).toLong())
            h = mixHash(h, System.identityHashCode(item.bigPictureBitmap).toLong())
            item.contentView?.let { cv ->
                h = mixHash(h, System.identityHashCode(cv).toLong())
                h = mixHash(h, cv.parcelSizeBytes.toLong())
                h = mixHash(h, if (cv.isDecorated) 1L else 0L)
            }

            return NotificationItemDigest(
                key = item.key,
                postTime = item.postTime,
                totalMessageCount = item.totalMessageCount,
                flags = flags,
                accentColorArgb = item.accentColorArgb,
                ruleHighlightColorArgb = item.ruleHighlightColorArgb,
                chronometer = item.chronometer,
                mediaProgress = item.mediaProgress,
                contentDigest = h
            )
        }

        private fun computeNotificationFingerprint(
            batch: NotificationHub.WidgetNotificationBatch,
            stackNotificationsByApp: Boolean
        ): NotificationRenderFingerprint {
            val digests = if (batch.visible.isEmpty()) {
                emptyList()
            } else {
                ArrayList<NotificationItemDigest>(batch.visible.size).apply {
                    for (item in batch.visible) add(digestNotificationItem(item))
                }
            }
            var expandedChats: HashSet<String>? = null
            var expandedStacks: HashSet<String>? = null
            for (item in batch.visible) {
                if (item.messages.isNotEmpty() && NotificationHub.isConversationExpanded(item.key)) {
                    if (expandedChats == null) expandedChats = HashSet()
                    expandedChats.add(item.key)
                }
                if (stackNotificationsByApp && NotificationHub.isAppStackExpanded(item.packageName)) {
                    if (expandedStacks == null) expandedStacks = HashSet()
                    expandedStacks.add(item.packageName)
                }
            }
            return NotificationRenderFingerprint(
                items = digests,
                totalCount = batch.totalCount,
                hiddenCount = batch.hiddenCount,
                hasClearable = batch.hasClearable,
                expandedChatKeys = expandedChats ?: emptySet(),
                expandedStackPackages = expandedStacks ?: emptySet()
            )
        }

        private fun applyBottomBarNotificationDelta(
            views: RemoteViews,
            settings: DashboardSettings,
            batch: NotificationHub.WidgetNotificationBatch,
            countSlot: Int,
            clearSlot: Int
        ) {
            if (countSlot in BOTTOM_BAR_COUNT_SLOTS.indices) {
                WidgetTextStyler.setText(
                    views,
                    BOTTOM_BAR_COUNT_SLOTS[countSlot],
                    "${batch.totalCount}",
                    settings.widgetFontFamily,
                    settings.bottomBarCountStyle
                )
            }
            if (clearSlot in BOTTOM_BAR_ICON_SLOTS.indices) {
                views.setInt(
                    BOTTOM_BAR_ICON_SLOTS[clearSlot],
                    "setImageAlpha",
                    if (batch.hasClearable) 255 else 110
                )
            }
        }

        @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
        private fun buildPartialNotificationRemoteViews(
            context: Context,
            appWidgetId: Int,
            settings: DashboardSettings,
            isLight: Boolean,
            batch: NotificationHub.WidgetNotificationBatch,
            countSlot: Int,
            clearSlot: Int,
            maxCollectionBitmapBytes: Int,
            allowCustomContentViews: Boolean
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_dashboard)
            views.setRemoteAdapter(
                R.id.widget_notifications_list,
                WidgetRowBuilder.buildCollectionItems(
                    context = context,
                    isLight = isLight,
                    appWidgetId = appWidgetId,
                    maxBitmapBytes = maxCollectionBitmapBytes,
                    allowCustomContentViews = allowCustomContentViews
                )
            )
            applyBottomBarNotificationDelta(views, settings, batch, countSlot, clearSlot)
            return views
        }

        /**
         * Updates only notification-dependent parts of a single widget when safe:
         * - Skips widgets with notifications disabled or whose notification fingerprint is unchanged.
         * - Uses [AppWidgetManager.partiallyUpdateAppWidget] when the widget already has a matching full render.
         * - Falls back to [updateSingleWidget] if settings/theme/date/permission changed or no full render exists yet.
         *
         * @return true if pre-API-31 callers should invoke notifyAppWidgetViewDataChanged for this widget ID.
         */
        internal fun updateSingleWidgetNotifications(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ): Boolean {
            val persisted = SettingsStore.ensureLoaded(context)
            val settings = persisted.effectiveSettings(appWidgetId)
            if (!settings.showNotificationsSection) {
                return false
            }

            val isLight = resolveIsLight(context, settings.themeMode)
            val fullKey = computeFullRenderKey(context, settings, isLight)
            val batch = NotificationHub.widgetNotificationBatch(context, appWidgetId)
            val nextFp = computeNotificationFingerprint(batch, settings.stackNotificationsByApp)
            val prev = renderedStates[appWidgetId]

            if (prev == null || prev.fullKey != fullKey) {
                updateSingleWidget(context, appWidgetManager, appWidgetId)
                return Build.VERSION.SDK_INT < Build.VERSION_CODES.S
            }

            if (prev.notificationFingerprint == nextFp) {
                return false
            }

            val prevNotif = prev.notificationFingerprint
            val countSlot = if (prev.bottomBarCountSlot in BOTTOM_BAR_COUNT_SLOTS.indices &&
                (prevNotif == null || prevNotif.totalCount != nextFp.totalCount)
            ) prev.bottomBarCountSlot else -1
            val clearSlot = if (prev.bottomBarClearSlot in BOTTOM_BAR_ICON_SLOTS.indices &&
                (prevNotif == null || prevNotif.hasClearable != nextFp.hasClearable)
            ) prev.bottomBarClearSlot else -1

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val primaryPartial = buildPartialNotificationRemoteViews(
                    context = context,
                    appWidgetId = appWidgetId,
                    settings = settings,
                    isLight = isLight,
                    batch = batch,
                    countSlot = countSlot,
                    clearSlot = clearSlot,
                    maxCollectionBitmapBytes = WidgetRowBuilder.MAX_COLLECTION_BITMAP_BYTES,
                    allowCustomContentViews = true
                )
                try {
                    appWidgetManager.partiallyUpdateAppWidget(appWidgetId, primaryPartial)
                    renderedStates[appWidgetId] = prev.copy(notificationFingerprint = nextFp)
                    return false
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    AppLogger.w(TAG, "partiallyUpdateAppWidget failed for widget $appWidgetId; retrying with lean payload", t)
                    val fallbackPartial = buildPartialNotificationRemoteViews(
                        context = context,
                        appWidgetId = appWidgetId,
                        settings = settings,
                        isLight = isLight,
                        batch = batch,
                        countSlot = countSlot,
                        clearSlot = clearSlot,
                        maxCollectionBitmapBytes = FALLBACK_COLLECTION_BITMAP_BYTES,
                        allowCustomContentViews = false
                    )
                    val fallbackOk = runCatching {
                        appWidgetManager.partiallyUpdateAppWidget(appWidgetId, fallbackPartial)
                        true
                    }.onFailure { err ->
                        AppLogger.w(TAG, "Lean partiallyUpdateAppWidget failed for widget $appWidgetId; falling back to full update", err)
                    }.getOrDefault(false)
                    if (fallbackOk) {
                        renderedStates[appWidgetId] = prev.copy(notificationFingerprint = nextFp)
                        return false
                    }
                    renderedStates.remove(appWidgetId)
                    updateSingleWidget(context, appWidgetManager, appWidgetId)
                    return false
                }
            } else {
                if (countSlot >= 0 || clearSlot >= 0) {
                    val partial = RemoteViews(context.packageName, R.layout.widget_dashboard)
                    applyBottomBarNotificationDelta(partial, settings, batch, countSlot, clearSlot)
                    val ok = runCatching {
                        appWidgetManager.partiallyUpdateAppWidget(appWidgetId, partial)
                        true
                    }.onFailure { err ->
                        AppLogger.w(TAG, "Pre-S partiallyUpdateAppWidget failed for widget $appWidgetId; falling back to full update", err)
                    }.getOrDefault(false)
                    if (!ok) {
                        renderedStates.remove(appWidgetId)
                        updateSingleWidget(context, appWidgetManager, appWidgetId)
                        return true
                    }
                }
                renderedStates[appWidgetId] = prev.copy(notificationFingerprint = nextFp)
                return true
            }
        }

        fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val primary = buildWidgetRemoteViews(
                context = context,
                appWidgetId = appWidgetId,
                maxCollectionBitmapBytes = WidgetRowBuilder.MAX_COLLECTION_BITMAP_BYTES,
                allowCustomContentViews = true
            )
            try {
                appWidgetManager.updateAppWidget(appWidgetId, primary.views)
                renderedStates[appWidgetId] = primary.state
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppLogger.w(TAG, "updateAppWidget failed for widget $appWidgetId; retrying with lean payload", t)
                val fallback = buildWidgetRemoteViews(
                    context = context,
                    appWidgetId = appWidgetId,
                    maxCollectionBitmapBytes = FALLBACK_COLLECTION_BITMAP_BYTES,
                    allowCustomContentViews = false
                )
                val fallbackOk = runCatching {
                    appWidgetManager.updateAppWidget(appWidgetId, fallback.views)
                    true
                }.onFailure { err ->
                    AppLogger.e(TAG, "Fallback updateAppWidget failed for widget $appWidgetId", err)
                }.getOrDefault(false)
                if (fallbackOk) {
                    renderedStates[appWidgetId] = fallback.state
                } else {
                    renderedStates.remove(appWidgetId)
                }
            }
        }

        private fun buildWidgetRemoteViews(
            context: Context,
            appWidgetId: Int,
            maxCollectionBitmapBytes: Int,
            allowCustomContentViews: Boolean
        ): BuiltWidgetPayload {
            val persisted = SettingsStore.ensureLoaded(context)
            val settings = persisted.effectiveSettings(appWidgetId)
            DashboardSnapshotStore.ensureLoaded(context)

            val views = RemoteViews(context.packageName, R.layout.widget_dashboard)
            val isLight = resolveIsLight(context, settings.themeMode)
            val fullKey = computeFullRenderKey(context, settings, isLight)
            val density = context.resources.displayMetrics.density

            val mode = settings.themeMode
            val lBarColor = settings.lightColors.bottomBarColorArgb ?: 0xFF475569.toInt()
            val dBarColor = settings.darkColors.bottomBarColorArgb ?: 0xFFB8C4D8.toInt()
            val lRedAccent = 0xFFDC2626.toInt()
            val dRedAccent = 0xFFF87171.toInt()

            if (settings.showWidgetBackground) {
                val lBgColor = settings.lightColors.widgetBgColorArgb ?: 0xFFF4F7FC.toInt()
                val dBgColor = settings.darkColors.widgetBgColorArgb
                    ?: if (mode == WidgetThemeMode.AMOLED) 0xFF000000.toInt() else 0xFF141822.toInt()
                val bgAlpha = ((settings.backgroundOpacityPercent.coerceIn(0, 100) / 100f) * 255f).roundToInt().coerceIn(0, 255)

                views.setViewVisibility(R.id.widget_bg_fill, View.VISIBLE)
                views.setImageViewResource(R.id.widget_bg_fill, WidgetCardDrawables.solidCard(settings.cornerRadiusDp))
                WidgetThemeColor.setColorFilter(views, R.id.widget_bg_fill, mode, isLight, lBgColor, dBgColor)
                views.setInt(R.id.widget_bg_fill, "setImageAlpha", bgAlpha)

                if (settings.showWidgetBorder) {
                    views.setViewVisibility(R.id.widget_bg_border, View.VISIBLE)
                    views.setImageViewResource(R.id.widget_bg_border, WidgetCardDrawables.notifBorder(settings.cornerRadiusDp))
                    WidgetThemeColor.setColorFilter(views, R.id.widget_bg_border, mode, isLight, 0xFF0F172A.toInt(), Color.WHITE)
                    views.setInt(R.id.widget_bg_border, "setImageAlpha", 0x36)
                } else {
                    views.setViewVisibility(R.id.widget_bg_border, View.GONE)
                }
            } else {
                views.setViewVisibility(R.id.widget_bg_fill, View.GONE)
                views.setViewVisibility(R.id.widget_bg_border, View.GONE)
            }

            // Always apply user-configured outer padding (never auto-forcing 0dp when background is off)
            val widgetPadHPx = (settings.widgetPaddingHorizontalDp * density).roundToInt()
            val widgetPadVPx = (settings.widgetPaddingVerticalDp * density).roundToInt()
            views.setViewPadding(R.id.widget_content_container, widgetPadHPx, widgetPadVPx, widgetPadHPx, widgetPadVPx)

            // Optional Pinned Weather & Calendar Card at top
            val showTopCard = settings.showWeatherSection || settings.showCalendarSection
            val cardSpacingPx = (settings.cardSpacingDp * density).roundToInt()
            if (settings.pinWeatherCalendarToTop && showTopCard) {
                views.setViewVisibility(R.id.wc_outer_wrapper, View.VISIBLE)
                views.setViewPadding(R.id.wc_outer_wrapper, 0, 0, 0, 0)
                views.setViewVisibility(R.id.wc_card_root, View.VISIBLE)
                if (cardSpacingPx > 0 && settings.showNotificationsSection) {
                    views.setViewVisibility(R.id.widget_pinned_wc_spacer, View.VISIBLE)
                    views.setViewPadding(R.id.widget_pinned_wc_spacer, 0, cardSpacingPx, 0, 0)
                } else {
                    views.setViewVisibility(R.id.widget_pinned_wc_spacer, View.GONE)
                }
                val hasCalendarPerm = CalendarRepository.hasCalendarPermission(context)
                val events = if (hasCalendarPerm) {
                    DashboardSnapshotStore.events.value.take(settings.calendarEventCount)
                } else {
                    emptyList()
                }
                WeatherCalendarBinder.bind(
                    context = context,
                    rv = views,
                    settings = settings,
                    weatherState = DashboardSnapshotStore.weatherState.value,
                    weatherSnapshot = DashboardSnapshotStore.currentWeatherSnapshot(),
                    events = events,
                    hasCalendarPerm = hasCalendarPerm,
                    isLight = isLight
                ) { viewId, intent, reqOffset, isActivity ->
                    val reqCode = widgetRequestCode(appWidgetId, 10 + (reqOffset and 0x0F))
                    val pi = if (isActivity) {
                        resolveDirectActivityPendingIntent(context, intent, reqCode)
                    } else {
                        val bIntent = Intent(context, DashboardWidgetProvider::class.java).apply {
                            action = intent.action
                            intent.extras?.let { putExtras(it) }
                        }
                        PendingIntent.getBroadcast(
                            context,
                            reqCode,
                            bIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    }
                    views.setOnClickPendingIntent(viewId, pi)
                }
            } else {
                views.setViewVisibility(R.id.wc_outer_wrapper, View.GONE)
                views.setViewVisibility(R.id.wc_card_root, View.GONE)
                views.setViewVisibility(R.id.widget_pinned_wc_spacer, View.GONE)
            }

            // Scrolling ListView setup: atomic RemoteCollectionItems on API 31+ (instant updates on Android 12-17)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setRemoteAdapter(
                    R.id.widget_notifications_list,
                    WidgetRowBuilder.buildCollectionItems(
                        context = context,
                        isLight = isLight,
                        appWidgetId = appWidgetId,
                        maxBitmapBytes = maxCollectionBitmapBytes,
                        allowCustomContentViews = allowCustomContentViews
                    )
                )
            } else {
                val svcIntent = Intent(context, DashboardWidgetService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
                }
                @Suppress("DEPRECATION")
                views.setRemoteAdapter(R.id.widget_notifications_list, svcIntent)
            }

            val templateIntent = Intent(context, DashboardWidgetProvider::class.java)
            val templateFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val templatePi = PendingIntent.getBroadcast(context, widgetRequestCode(appWidgetId, 0), templateIntent, templateFlags)
            views.setPendingIntentTemplate(R.id.widget_notifications_list, templatePi)

            val notificationBatch = if (settings.showNotificationsSection) {
                NotificationHub.widgetNotificationBatch(context, appWidgetId)
            } else {
                null
            }
            val notificationFingerprint = notificationBatch?.let {
                computeNotificationFingerprint(it, settings.stackNotificationsByApp)
            }

            // Centered Non-Full-Width Bottom Bar (configurable order, visibility, corner radius, spacing & Light/Dark colors)
            val orderedVisibleItems = resolveVisibleBottomBarItems(settings)
            val bottomBarCountSlot = orderedVisibleItems.indexOf(BottomBarItem.COUNT)
            val bottomBarClearSlot = orderedVisibleItems.indexOf(BottomBarItem.CLEAR_ALL)

            if (orderedVisibleItems.isEmpty()) {
                views.setViewVisibility(R.id.widget_bottom_bar_wrapper, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_bottom_bar_wrapper, View.VISIBLE)
                val bbTopPx = (settings.bottomBarTopSpacingDp * density).roundToInt()
                views.setViewPadding(R.id.widget_bottom_bar_wrapper, 0, bbTopPx, 0, 0)
                val bbIconGapPx = (settings.bottomBarIconSpacingDp * density).roundToInt()

                val lPillBg = settings.lightColors.bottomBarBgColorArgb ?: 0xFFFFFFFF.toInt()
                val dPillBg = settings.darkColors.bottomBarBgColorArgb
                    ?: if (mode == WidgetThemeMode.AMOLED) 0xFF11141C.toInt() else 0xFF1E2534.toInt()
                views.setImageViewResource(R.id.widget_bottom_bar_bg, WidgetCardDrawables.bottomBarSolid(settings.bottomBarCornerRadiusDp))
                WidgetThemeColor.setColorFilter(views, R.id.widget_bottom_bar_bg, mode, isLight, lPillBg, dPillBg)
                views.setInt(R.id.widget_bottom_bar_bg, "setImageAlpha", WidgetCardDrawables.cardAlpha(settings))

                views.setImageViewResource(R.id.widget_bottom_bar_border, WidgetCardDrawables.bottomBarBorder(settings.bottomBarCornerRadiusDp))
                WidgetThemeColor.setColorFilter(views, R.id.widget_bottom_bar_border, mode, isLight, 0xFF0F172A.toInt(), Color.WHITE)
                views.setInt(R.id.widget_bottom_bar_border, "setImageAlpha", 0x33)

                val bbIconBoxDp = (settings.bottomBarIconSizeDp + 10).coerceIn(22, 48).toFloat()
                val bbTextSp = settings.bottomBarTextSp.toFloat()

                val batch = notificationBatch ?: NotificationHub.WidgetNotificationBatch(emptyList(), 0, 0, false)
                val countSlotIds = BOTTOM_BAR_COUNT_SLOTS
                val iconSlotIds = BOTTOM_BAR_ICON_SLOTS
                val gapSlotIds = BOTTOM_BAR_GAP_SLOTS

                for (slot in countSlotIds.indices) {
                    val item = orderedVisibleItems.getOrNull(slot)
                    val countId = countSlotIds[slot]
                    val iconId = iconSlotIds[slot]
                    if (item == null) {
                        views.setViewVisibility(countId, View.GONE)
                        views.setViewVisibility(iconId, View.GONE)
                        continue
                    }
                    when (item) {
                        BottomBarItem.COUNT -> {
                            views.setViewVisibility(iconId, View.GONE)
                            views.setViewVisibility(countId, View.VISIBLE)
                            WidgetTextStyler.setText(views, countId, "${batch.totalCount}", settings.widgetFontFamily, settings.bottomBarCountStyle)
                            WidgetThemeColor.setTextColor(views, countId, mode, isLight, lRedAccent, dRedAccent)
                            WidgetScaleHelper.setTextSp(views, countId, bbTextSp)
                            views.setOnClickPendingIntent(
                                countId,
                                PendingIntent.getActivity(
                                    context,
                                    widgetRequestCode(appWidgetId, 1),
                                    MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW),
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                        }
                        BottomBarItem.CLEAR_ALL -> {
                            views.setViewVisibility(countId, View.GONE)
                            views.setViewVisibility(iconId, View.VISIBLE)
                            views.setImageViewResource(iconId, R.drawable.ic_clear_all)
                            views.setContentDescription(iconId, "Clear all")
                            WidgetThemeColor.setColorFilter(views, iconId, mode, isLight, lRedAccent, dRedAccent)
                            views.setInt(iconId, "setImageAlpha", if (batch.hasClearable) 255 else 110)
                            WidgetScaleHelper.setSquareDp(views, iconId, bbIconBoxDp)
                            views.setOnClickPendingIntent(
                                iconId,
                                PendingIntent.getBroadcast(
                                    context,
                                    widgetRequestCode(appWidgetId, 2),
                                    Intent(context, DashboardWidgetProvider::class.java).apply {
                                        action = ACTION_CLEAR_ALL
                                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                                    },
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                        }
                        BottomBarItem.RULES -> {
                            views.setViewVisibility(countId, View.GONE)
                            views.setViewVisibility(iconId, View.VISIBLE)
                            views.setImageViewResource(iconId, R.drawable.ic_rule)
                            views.setContentDescription(iconId, "Rules")
                            WidgetThemeColor.setColorFilter(views, iconId, mode, isLight, lBarColor, dBarColor)
                            views.setInt(iconId, "setImageAlpha", 255)
                            WidgetScaleHelper.setSquareDp(views, iconId, bbIconBoxDp)
                            views.setOnClickPendingIntent(
                                iconId,
                                PendingIntent.getActivity(
                                    context,
                                    widgetRequestCode(appWidgetId, 3),
                                    RulesActivity.createIntent(context),
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                        }
                        BottomBarItem.HISTORY -> {
                            views.setViewVisibility(countId, View.GONE)
                            views.setViewVisibility(iconId, View.VISIBLE)
                            views.setImageViewResource(iconId, R.drawable.ic_history)
                            views.setContentDescription(iconId, "History")
                            WidgetThemeColor.setColorFilter(views, iconId, mode, isLight, lBarColor, dBarColor)
                            views.setInt(iconId, "setImageAlpha", 255)
                            WidgetScaleHelper.setSquareDp(views, iconId, bbIconBoxDp)
                            views.setOnClickPendingIntent(
                                iconId,
                                PendingIntent.getActivity(
                                    context,
                                    widgetRequestCode(appWidgetId, 4),
                                    HistoryActivity.createIntent(context),
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                        }
                        BottomBarItem.SETTINGS -> {
                            views.setViewVisibility(countId, View.GONE)
                            views.setViewVisibility(iconId, View.VISIBLE)
                            views.setImageViewResource(iconId, R.drawable.ic_settings)
                            views.setContentDescription(iconId, "Settings")
                            WidgetThemeColor.setColorFilter(views, iconId, mode, isLight, lBarColor, dBarColor)
                            views.setInt(iconId, "setImageAlpha", 255)
                            WidgetScaleHelper.setSquareDp(views, iconId, bbIconBoxDp)
                            views.setOnClickPendingIntent(
                                iconId,
                                PendingIntent.getActivity(
                                    context,
                                    widgetRequestCode(appWidgetId, 5),
                                    MainActivity.createTabIntent(context, MainActivity.TAB_WIDGET),
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                        }
                        BottomBarItem.REFRESH -> {
                            views.setViewVisibility(countId, View.GONE)
                            views.setViewVisibility(iconId, View.VISIBLE)
                            views.setImageViewResource(iconId, R.drawable.ic_refresh)
                            views.setContentDescription(iconId, "Refresh")
                            WidgetThemeColor.setColorFilter(views, iconId, mode, isLight, lBarColor, dBarColor)
                            views.setInt(iconId, "setImageAlpha", 255)
                            WidgetScaleHelper.setSquareDp(views, iconId, bbIconBoxDp)
                            views.setOnClickPendingIntent(
                                iconId,
                                PendingIntent.getBroadcast(
                                    context,
                                    widgetRequestCode(appWidgetId, 6),
                                    Intent(context, DashboardWidgetProvider::class.java).apply { action = ACTION_REFRESH },
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                        }
                    }
                }

                for (g in gapSlotIds.indices) {
                    val visible = (g + 1 < orderedVisibleItems.size) && bbIconGapPx > 0
                    views.setViewVisibility(gapSlotIds[g], if (visible) View.VISIBLE else View.GONE)
                    if (visible) views.setViewPadding(gapSlotIds[g], bbIconGapPx, 0, 0, 0)
                }
            }

            val state = RenderedWidgetState(
                fullKey = fullKey,
                notificationFingerprint = notificationFingerprint,
                bottomBarCountSlot = bottomBarCountSlot,
                bottomBarClearSlot = bottomBarClearSlot
            )
            return BuiltWidgetPayload(views = views, state = state)
        }

        private fun resolveDirectActivityPendingIntent(
            context: Context,
            actionIntent: Intent,
            reqCode: Int
        ): PendingIntent {
            val targetIntent = when (actionIntent.action) {
                ACTION_OPEN_FORECAST -> buildWeatherLaunchIntent(context)
                ACTION_OPEN_OVERVIEW -> MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW)
                ACTION_OPEN_EVENT -> {
                    val eventId = actionIntent.getLongExtra(EXTRA_EVENT_ID, -1L)
                    val begin = actionIntent.getLongExtra(EXTRA_EVENT_BEGIN, 0L)
                    val end = actionIntent.getLongExtra(EXTRA_EVENT_END, 0L)
                    buildCalendarEventLaunchIntent(context, eventId, begin, end)
                }
                ACTION_OPEN_CALENDAR -> buildCalendarLaunchIntent(context)
                else -> MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW)
            }
            return PendingIntent.getActivity(
                context,
                reqCode,
                targetIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
