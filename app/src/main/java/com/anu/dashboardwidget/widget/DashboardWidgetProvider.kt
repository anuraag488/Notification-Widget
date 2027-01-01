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
import android.view.View
import android.widget.RemoteViews
import com.anu.dashboardwidget.DirectReplyActivity
import com.anu.dashboardwidget.HistoryActivity
import com.anu.dashboardwidget.MainActivity
import com.anu.dashboardwidget.RulesActivity
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.CallActionKind
import com.anu.dashboardwidget.service.MediaTransportCommand
import com.anu.dashboardwidget.service.NotificationHub
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class DashboardWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        DashboardWidgetUpdater.onWidgetPresenceChanged(context, hasWidgets = true)
        DashboardWidgetUpdater.schedulePeriodicRefresh(context)
        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(context, forceWeather = false)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        DashboardWidgetUpdater.onWidgetsDeleted(context, appWidgetIds)
    }

    override fun onDisabled(context: Context) {
        DashboardWidgetUpdater.onWidgetPresenceChanged(context, hasWidgets = false)
        DashboardWidgetUpdater.cancelPeriodicRefresh(context)
        super.onDisabled(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        DashboardWidgetUpdater.onWidgetPresenceChanged(context, hasWidgets = appWidgetIds.isNotEmpty())
        SettingsStore.ensureLoaded(context)
        DashboardSnapshotStore.ensureLoaded(context)
        appWidgetIds.forEach { id -> updateSingleWidget(context, appWidgetManager, id) }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_notifications_list)
        }
        DashboardWidgetUpdater.schedulePeriodicRefresh(context)
        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(
            context,
            forceWeather = false,
            forceWidgetRedraw = false,
            requireActiveWidgets = true
        )
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateSingleWidget(context, appWidgetManager, appWidgetId)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            appWidgetManager.notifyAppWidgetViewDataChanged(intArrayOf(appWidgetId), R.id.widget_notifications_list)
        }
    }

    private fun runAsyncBroadcast(timeoutMs: Long = 12_000L, block: suspend () -> Unit) {
        val pendingResult = goAsync()
        AppCoroutineScopes.io.launch {
            try {
                withTimeoutOrNull(timeoutMs) { block() }
            } finally {
                runQuietly { pendingResult.finish() }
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
            Intent.ACTION_BOOT_COMPLETED -> {
                if (intent.action == Intent.ACTION_LOCALE_CHANGED) {
                    MainActivity.clearInstalledAppsCache()
                }
                runAsyncBroadcast {
                    if (DashboardWidgetUpdater.hasActiveWidgets(appCtx, forceQuery = true)) {
                        DashboardWidgetUpdater.schedulePeriodicRefresh(appCtx)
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
                openWeatherTarget(context)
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
                openCalendarEventTarget(context, eventId, begin, end)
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
                openCalendarTarget(context)
            }
        }
    }

    companion object {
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

        fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val persisted = SettingsStore.ensureLoaded(context)
            val settings = persisted.effectiveSettings(appWidgetId)
            DashboardSnapshotStore.ensureLoaded(context)

            val views = RemoteViews(context.packageName, R.layout.widget_dashboard)
            val isLight = resolveIsLight(context, settings.themeMode)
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
                if (cardSpacingPx > 0) {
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
                    val reqCode = 10_000 + appWidgetId * 20 + reqOffset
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
                    WidgetRowBuilder.buildCollectionItems(context, isLight, appWidgetId)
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
            val templatePi = PendingIntent.getBroadcast(context, 900 + appWidgetId, templateIntent, templateFlags)
            views.setPendingIntentTemplate(R.id.widget_notifications_list, templatePi)

            // Centered Non-Full-Width Bottom Bar (configurable visibility, items, corner radius, spacing & Light/Dark colors)
            val showCount = settings.showBottomBar && settings.showNotificationsSection && settings.showBottomBarCount
            val showClearAll = settings.showBottomBar && settings.showNotificationsSection && settings.showBottomBarClearAll
            val showRules = settings.showBottomBar && settings.showBottomBarRules
            val showHistory = settings.showBottomBar && settings.showBottomBarHistory
            val showSettings = settings.showBottomBar && settings.showBottomBarSettings
            val showRefresh = settings.showBottomBar && settings.showBottomBarRefresh
            val showAnyBottomBarItem = showCount || showClearAll || showRules || showHistory || showSettings || showRefresh

            if (!showAnyBottomBarItem) {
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

                val batch = if (showCount || showClearAll) {
                    NotificationHub.widgetNotificationBatch(context, appWidgetId)
                } else {
                    NotificationHub.WidgetNotificationBatch(emptyList(), 0, 0, false)
                }

                views.setViewVisibility(R.id.widget_bb_count, if (showCount) View.VISIBLE else View.GONE)
                if (showCount) {
                    WidgetTextStyler.setText(views, R.id.widget_bb_count, "${batch.totalCount}", settings.widgetFontFamily, settings.bottomBarCountStyle)
                    WidgetThemeColor.setTextColor(views, R.id.widget_bb_count, mode, isLight, lRedAccent, dRedAccent)
                    WidgetScaleHelper.setTextSp(views, R.id.widget_bb_count, bbTextSp)
                    views.setOnClickPendingIntent(
                        R.id.widget_bb_count,
                        PendingIntent.getActivity(
                            context,
                            1050 + appWidgetId,
                            MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }

                views.setViewVisibility(R.id.widget_bb_clear_all, if (showClearAll) View.VISIBLE else View.GONE)
                if (showClearAll) {
                    WidgetThemeColor.setColorFilter(views, R.id.widget_bb_clear_all, mode, isLight, lRedAccent, dRedAccent)
                    views.setInt(R.id.widget_bb_clear_all, "setImageAlpha", if (batch.hasClearable) 255 else 110)
                    WidgetScaleHelper.setSquareDp(views, R.id.widget_bb_clear_all, bbIconBoxDp)
                    views.setOnClickPendingIntent(
                        R.id.widget_bb_clear_all,
                        PendingIntent.getBroadcast(
                            context,
                            1100 + appWidgetId,
                            Intent(context, DashboardWidgetProvider::class.java).apply { action = ACTION_CLEAR_ALL },
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }

                views.setViewVisibility(R.id.widget_bb_rules, if (showRules) View.VISIBLE else View.GONE)
                if (showRules) {
                    WidgetThemeColor.setColorFilter(views, R.id.widget_bb_rules, mode, isLight, lBarColor, dBarColor)
                    WidgetScaleHelper.setSquareDp(views, R.id.widget_bb_rules, bbIconBoxDp)
                    views.setOnClickPendingIntent(
                        R.id.widget_bb_rules,
                        PendingIntent.getActivity(
                            context,
                            1150 + appWidgetId,
                            RulesActivity.createIntent(context),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }

                views.setViewVisibility(R.id.widget_bb_history, if (showHistory) View.VISIBLE else View.GONE)
                if (showHistory) {
                    WidgetThemeColor.setColorFilter(views, R.id.widget_bb_history, mode, isLight, lBarColor, dBarColor)
                    WidgetScaleHelper.setSquareDp(views, R.id.widget_bb_history, bbIconBoxDp)
                    views.setOnClickPendingIntent(
                        R.id.widget_bb_history,
                        PendingIntent.getActivity(
                            context,
                            1200 + appWidgetId,
                            HistoryActivity.createIntent(context),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }

                views.setViewVisibility(R.id.widget_bb_settings, if (showSettings) View.VISIBLE else View.GONE)
                if (showSettings) {
                    WidgetThemeColor.setColorFilter(views, R.id.widget_bb_settings, mode, isLight, lBarColor, dBarColor)
                    WidgetScaleHelper.setSquareDp(views, R.id.widget_bb_settings, bbIconBoxDp)
                    views.setOnClickPendingIntent(
                        R.id.widget_bb_settings,
                        PendingIntent.getActivity(
                            context,
                            1300 + appWidgetId,
                            MainActivity.createTabIntent(context, MainActivity.TAB_WIDGET),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }

                views.setViewVisibility(R.id.widget_bb_refresh, if (showRefresh) View.VISIBLE else View.GONE)
                if (showRefresh) {
                    WidgetThemeColor.setColorFilter(views, R.id.widget_bb_refresh, mode, isLight, lBarColor, dBarColor)
                    WidgetScaleHelper.setSquareDp(views, R.id.widget_bb_refresh, bbIconBoxDp)
                    views.setOnClickPendingIntent(
                        R.id.widget_bb_refresh,
                        PendingIntent.getBroadcast(
                            context,
                            1400 + appWidgetId,
                            Intent(context, DashboardWidgetProvider::class.java).apply { action = ACTION_REFRESH },
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }

                fun bindGap(gapId: Int, visible: Boolean) {
                    views.setViewVisibility(gapId, if (visible && bbIconGapPx > 0) View.VISIBLE else View.GONE)
                    if (visible && bbIconGapPx > 0) views.setViewPadding(gapId, bbIconGapPx, 0, 0, 0)
                }
                bindGap(R.id.widget_bb_gap_count, showCount && (showClearAll || showRules || showHistory || showSettings || showRefresh))
                bindGap(R.id.widget_bb_gap_clear, showClearAll && (showRules || showHistory || showSettings || showRefresh))
                bindGap(R.id.widget_bb_gap_rules, showRules && (showHistory || showSettings || showRefresh))
                bindGap(R.id.widget_bb_gap_history, showHistory && (showSettings || showRefresh))
                bindGap(R.id.widget_bb_gap_refresh, showSettings && showRefresh)
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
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
