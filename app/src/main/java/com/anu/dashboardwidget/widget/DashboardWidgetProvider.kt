package com.anu.dashboardwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.anu.dashboardwidget.DirectReplyActivity
import com.anu.dashboardwidget.MainActivity
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.CallActionKind
import com.anu.dashboardwidget.service.MediaTransportCommand
import com.anu.dashboardwidget.service.NotificationHub
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
                openWeatherTarget(context)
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
        private const val GOOGLE_WEATHER_DYNACT_URI = "dynact://velour/weather/ProxyActivity"
        private const val FALLBACK_WEATHER_WEB_URL = "https://weather.com"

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
        const val ACTION_MEDIA_PREV = "com.anu.dashboardwidget.ACTION_MEDIA_PREV"
        const val ACTION_MEDIA_PLAY_PAUSE = "com.anu.dashboardwidget.ACTION_MEDIA_PLAY_PAUSE"
        const val ACTION_MEDIA_NEXT = "com.anu.dashboardwidget.ACTION_MEDIA_NEXT"
        const val ACTION_CALL_ANSWER = "com.anu.dashboardwidget.ACTION_CALL_ANSWER"
        const val ACTION_CALL_DECLINE = "com.anu.dashboardwidget.ACTION_CALL_DECLINE"
        const val ACTION_CALL_HANGUP = "com.anu.dashboardwidget.ACTION_CALL_HANGUP"

        const val EXTRA_NOTIF_KEY = "extra_notif_key"
        const val EXTRA_ACTION_INDEX = "extra_action_index"
        const val EXTRA_EVENT_ID = "extra_event_id"
        const val EXTRA_EVENT_BEGIN = "extra_event_begin"
        const val EXTRA_EVENT_END = "extra_event_end"

        @Volatile
        private var observedSystemNightMode: Int = Configuration.UI_MODE_NIGHT_UNDEFINED

        fun updateObservedSystemNightMode(nightMode: Int) {
            observedSystemNightMode = nightMode
        }

        fun buildWeatherLaunchIntent(context: Context): Intent {
            val dynactIntent = Intent(Intent.ACTION_VIEW, Uri.parse(GOOGLE_WEATHER_DYNACT_URI)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (dynactIntent.resolveActivity(context.packageManager) != null) {
                return dynactIntent
            }
            return Intent(Intent.ACTION_VIEW, Uri.parse(FALLBACK_WEATHER_WEB_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        fun openWeatherTarget(context: Context) {
            val dynactIntent = Intent(Intent.ACTION_VIEW, Uri.parse(GOOGLE_WEATHER_DYNACT_URI)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launchedDynact = runCatching {
                context.startActivity(dynactIntent)
                true
            }.getOrDefault(false)
            if (!launchedDynact) {
                val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(FALLBACK_WEATHER_WEB_URL)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runQuietly { context.startActivity(webIntent) }
            }
        }

        fun resolveIsLight(context: Context, mode: WidgetThemeMode): Boolean = when (mode) {
            WidgetThemeMode.LIGHT -> true
            WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> false
            WidgetThemeMode.SYSTEM -> {
                val resNight = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                val effective = if (resNight != Configuration.UI_MODE_NIGHT_UNDEFINED) {
                    resNight
                } else {
                    observedSystemNightMode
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
            val settings = persisted.settings
            DashboardSnapshotStore.ensureLoaded(context)
            NotificationSnoozeStore.ensureLoaded(context)

            val views = RemoteViews(context.packageName, R.layout.widget_dashboard)
            val isLight = resolveIsLight(context, settings.themeMode)
            val density = context.resources.displayMetrics.density

            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280).coerceIn(140, 800)
            val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 220).coerceIn(100, 1000)

            val scheme = settings.activeColors(isLight)
            val defaultMuted = if (isLight) 0xFF475569.toInt() else 0xFFB8C4D8.toInt()
            val barColor = scheme.bottomBarColorArgb ?: defaultMuted
            val redAccent = if (isLight) 0xFFDC2626.toInt() else 0xFFF87171.toInt()

            val aspect = widthDp.toFloat() / heightDp.toFloat()
            val maxPixels = 56_000f
            val bmpH = sqrt(maxPixels / aspect).roundToInt().coerceIn(80, 420)
            val bmpW = (bmpH * aspect).roundToInt().coerceIn(80, 420)
            val pxPerDp = bmpW.toFloat() / widthDp.toFloat()

            if (settings.showWidgetBackground) {
                val baseBgRgb = when {
                    scheme.widgetBgColorArgb != null -> scheme.widgetBgColorArgb and 0x00FFFFFF
                    isLight -> 0xF4F7FC
                    settings.themeMode == WidgetThemeMode.AMOLED -> 0x000000
                    else -> 0x141822
                }
                val bgAlpha = ((settings.backgroundOpacityPercent.coerceIn(0, 100) / 100f) * 255f).toInt()
                val bgColor = (bgAlpha shl 24) or baseBgRgb
                val borderColor = if (isLight) 0x3A0F172A else 0x33FFFFFF
                val cornerRadiusPx = settings.cornerRadiusDp * pxPerDp
                val borderWidthPx = (1.25f * pxPerDp).coerceAtLeast(1.0f)

                val fillBmp = WeatherIconRenderer.renderWidgetBackgroundFill(
                    widthPx = bmpW,
                    heightPx = bmpH,
                    fillColorArgb = bgColor,
                    cornerRadiusPx = cornerRadiusPx,
                    insetPx = if (settings.showWidgetBorder) borderWidthPx * 0.5f else 0f
                )
                views.setViewVisibility(R.id.widget_bg_fill, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_bg_fill, fillBmp)

                if (settings.showWidgetBorder) {
                    val borderBmp = WeatherIconRenderer.renderWidgetBorderOverlay(
                        widthPx = bmpW,
                        heightPx = bmpH,
                        borderColorArgb = borderColor,
                        cornerRadiusPx = cornerRadiusPx,
                        borderWidthPx = borderWidthPx
                    )
                    views.setViewVisibility(R.id.widget_bg_border, View.VISIBLE)
                    views.setImageViewBitmap(R.id.widget_bg_border, borderBmp)
                } else {
                    views.setViewVisibility(R.id.widget_bg_border, View.GONE)
                }

                val hPadPx = ((settings.cornerRadiusDp * 0.30f).coerceIn(8f, 12f) * density).roundToInt()
                val topPadPx = ((settings.cornerRadiusDp * 0.32f).coerceIn(8f, 12f) * density).roundToInt()
                val botPadPx = ((settings.cornerRadiusDp * 0.25f).coerceIn(6f, 10f) * density).roundToInt()
                views.setViewPadding(R.id.widget_content_container, hPadPx, topPadPx, hPadPx, botPadPx)
            } else {
                // Keep an identical-aspect transparent bitmap on widget_bg_fill so FrameLayout & ListView
                // measurement never collapses on launchers that measure AppWidgetHostView with AT_MOST.
                val transparentBmp = WeatherIconRenderer.renderWidgetBackgroundFill(
                    widthPx = bmpW,
                    heightPx = bmpH,
                    fillColorArgb = 0x00000000,
                    cornerRadiusPx = 0f,
                    insetPx = 0f
                )
                views.setViewVisibility(R.id.widget_bg_fill, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_bg_fill, transparentBmp)
                views.setViewVisibility(R.id.widget_bg_border, View.GONE)
                val padPx = (4f * density).roundToInt()
                views.setViewPadding(R.id.widget_content_container, padPx, padPx, padPx, padPx)
            }

            // Optional Pinned Weather & Calendar Card at top
            val showTopCard = settings.showWeatherSection || settings.showCalendarSection
            if (settings.pinWeatherCalendarToTop && showTopCard) {
                views.setViewVisibility(R.id.wc_card_root, View.VISIBLE)
                views.setViewVisibility(R.id.widget_pinned_wc_spacer, View.VISIBLE)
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
                views.setViewVisibility(R.id.wc_card_root, View.GONE)
                views.setViewVisibility(R.id.widget_pinned_wc_spacer, View.GONE)
            }

            // Scrolling ListView setup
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

            // Centered Non-Full-Width Pill Bottom Bar
            val customBarBg = scheme.bottomBarBgColorArgb
            if (customBarBg != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val barAlpha = if (settings.showWidgetBackground) 0xCC else 0xE6
                val tinted = (barAlpha shl 24) or (customBarBg and 0x00FFFFFF)
                views.setInt(R.id.widget_bottom_bar, "setBackgroundResource", R.drawable.widget_pill_solid)
                views.setColorStateList(R.id.widget_bottom_bar, "setBackgroundTintList", ColorStateList.valueOf(tinted))
            } else {
                val barBgRes = if (!settings.showWidgetBackground) {
                    when {
                        isLight -> R.drawable.widget_bottom_bar_pill_light_solid
                        settings.themeMode == WidgetThemeMode.AMOLED -> R.drawable.widget_bottom_bar_pill_amoled_solid
                        else -> R.drawable.widget_bottom_bar_pill_dark_solid
                    }
                } else {
                    if (isLight) R.drawable.widget_bottom_bar_pill_light else R.drawable.widget_bottom_bar_pill_dark
                }
                views.setInt(R.id.widget_bottom_bar, "setBackgroundResource", barBgRes)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    views.setColorStateList(R.id.widget_bottom_bar, "setBackgroundTintList", null)
                }
            }

            val bbIconBoxDp = (settings.bottomBarIconSizeDp + 10).coerceIn(22, 42).toFloat()
            val bbTextSp = settings.bottomBarTextSp.toFloat()

            val batch = if (settings.showNotificationsSection) {
                NotificationHub.widgetNotificationBatch(context)
            } else {
                NotificationHub.WidgetNotificationBatch(emptyList(), 0, 0, false)
            }

            if (settings.showNotificationsSection) {
                views.setViewVisibility(R.id.widget_bb_count, View.VISIBLE)
                views.setViewVisibility(R.id.widget_bb_clear_all, View.VISIBLE)
                // Count text has NO background and is red
                views.setTextViewText(R.id.widget_bb_count, "${batch.totalCount}")
                views.setTextColor(R.id.widget_bb_count, redAccent)
                WidgetScaleHelper.setTextSp(views, R.id.widget_bb_count, bbTextSp)

                // Clear all button is red (slightly dimmed when nothing is clearable)
                views.setInt(R.id.widget_bb_clear_all, "setColorFilter", redAccent)
                views.setInt(R.id.widget_bb_clear_all, "setImageAlpha", if (batch.hasClearable) 255 else 110)
            } else {
                views.setViewVisibility(R.id.widget_bb_count, View.GONE)
                views.setViewVisibility(R.id.widget_bb_clear_all, View.GONE)
            }

            views.setInt(R.id.widget_bb_history, "setColorFilter", barColor)
            views.setInt(R.id.widget_bb_settings, "setColorFilter", barColor)

            val showBottomRefresh = !settings.showWeatherSection && !settings.showCalendarSection
            views.setViewVisibility(R.id.widget_bb_refresh, if (showBottomRefresh) View.VISIBLE else View.GONE)
            if (showBottomRefresh) {
                views.setInt(R.id.widget_bb_refresh, "setColorFilter", barColor)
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

            WidgetScaleHelper.setSquareDp(views, R.id.widget_bb_clear_all, bbIconBoxDp)
            WidgetScaleHelper.setSquareDp(views, R.id.widget_bb_history, bbIconBoxDp)
            WidgetScaleHelper.setSquareDp(views, R.id.widget_bb_settings, bbIconBoxDp)

            views.setOnClickPendingIntent(
                R.id.widget_bb_count,
                PendingIntent.getActivity(
                    context,
                    1050 + appWidgetId,
                    MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_bb_clear_all,
                PendingIntent.getBroadcast(
                    context,
                    1100 + appWidgetId,
                    Intent(context, DashboardWidgetProvider::class.java).apply { action = ACTION_CLEAR_ALL },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_bb_history,
                PendingIntent.getActivity(
                    context,
                    1200 + appWidgetId,
                    MainActivity.createTabIntent(context, MainActivity.TAB_HISTORY),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_bb_settings,
                PendingIntent.getActivity(
                    context,
                    1300 + appWidgetId,
                    MainActivity.createTabIntent(context, MainActivity.TAB_WIDGET),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun resolveDirectActivityPendingIntent(
            context: Context,
            actionIntent: Intent,
            reqCode: Int
        ): PendingIntent {
            val targetIntent = when (actionIntent.action) {
                ACTION_OPEN_FORECAST -> buildWeatherLaunchIntent(context)
                ACTION_OPEN_WEATHER_SETTINGS -> MainActivity.createTabIntent(context, MainActivity.TAB_WEATHER)
                ACTION_OPEN_SETTINGS -> MainActivity.createTabIntent(context, MainActivity.TAB_WIDGET)
                ACTION_OPEN_HISTORY -> MainActivity.createTabIntent(context, MainActivity.TAB_HISTORY)
                ACTION_OPEN_OVERVIEW -> MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW)
                ACTION_OPEN_EVENT -> {
                    val eventId = actionIntent.getLongExtra(EXTRA_EVENT_ID, -1L)
                    val begin = actionIntent.getLongExtra(EXTRA_EVENT_BEGIN, 0L)
                    val end = actionIntent.getLongExtra(EXTRA_EVENT_END, 0L)
                    val evIntent = if (eventId >= 0L) {
                        CalendarRepository.buildOpenEventIntent(eventId, begin, end)
                    } else {
                        CalendarRepository.buildOpenCalendarIntent()
                    }
                    if (evIntent.resolveActivity(context.packageManager) != null) evIntent
                    else MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW)
                }
                ACTION_OPEN_CALENDAR -> {
                    val calIntent = CalendarRepository.buildOpenCalendarIntent()
                    if (calIntent.resolveActivity(context.packageManager) != null) calIntent
                    else MainActivity.createTabIntent(context, MainActivity.TAB_OVERVIEW)
                }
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
