package com.anu.dashboardwidget.widget

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.SharedMainHandler
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.data.WeatherRepository
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.service.NotificationHub
import kotlinx.coroutines.launch
import java.time.LocalDate

object DashboardWidgetUpdater {
    private const val TAG = "WidgetUpdater"
    private const val WEATHER_JOB_ID = 4201
    private const val DEBOUNCE_MS = 140L

    @Volatile
    private var appCtxForDebounce: Context? = null
    @Volatile
    private var lastScheduledIntervalMs: Long = -1L
    @Volatile
    private var lastRenderedDateEpochDay: Long = -1L
    @Volatile
    private var cachedHasWidgets: Boolean? = null

    private val debouncedNotifRefresh = Runnable {
        val ctx = appCtxForDebounce ?: return@Runnable
        updateAllWidgets(ctx, notifyListDataChanged = true)
    }

    fun getWidgetIds(context: Context): IntArray {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, DashboardWidgetProvider::class.java))
        cachedHasWidgets = ids.isNotEmpty()
        return ids
    }

    fun hasActiveWidgets(context: Context, forceQuery: Boolean = false): Boolean {
        if (!forceQuery) {
            cachedHasWidgets?.let { return it }
        }
        return getWidgetIds(context.applicationContext).isNotEmpty()
    }

    fun onWidgetPresenceChanged(context: Context, hasWidgets: Boolean) {
        val prev = cachedHasWidgets
        cachedHasWidgets = hasWidgets
        if (hasWidgets && prev == false) {
            // Transitioned from zero-widget idle mode -> re-sync notifications with bitmaps & MediaControllers
            NotificationHub.refresh()
        } else if (!hasWidgets && prev != false) {
            NotificationHub.onWidgetsDisabled()
        }
    }

    fun requestNotificationsRefresh(context: Context) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx)) return
        appCtxForDebounce = appCtx
        SharedMainHandler.removeCallbacks(debouncedNotifRefresh)
        SharedMainHandler.postDelayed(debouncedNotifRefresh, DEBOUNCE_MS)
    }

    fun onSettingsUpdated(
        context: Context,
        prev: DashboardSettings,
        next: DashboardSettings,
        debounceWidgetRedraw: Boolean = true
    ) {
        val appCtx = context.applicationContext
        val hasWidgets = hasActiveWidgets(appCtx)
        val needsWeatherForce = prev.useFahrenheit != next.useFahrenheit ||
            prev.weatherProvider != next.weatherProvider ||
            prev.manualLocation != next.manualLocation ||
            prev.googleWeatherApiKey != next.googleWeatherApiKey ||
            prev.openWeatherApiKey != next.openWeatherApiKey
        val needsDataReload = (!prev.showWeatherSection && next.showWeatherSection) ||
            (!prev.showCalendarSection && next.showCalendarSection) ||
            (next.showCalendarSection && next.calendarEventCount > prev.calendarEventCount)
        val needsJobReschedule = prev.showWeatherSection != next.showWeatherSection ||
            prev.showCalendarSection != next.showCalendarSection ||
            prev.weatherUpdateIntervalMinutes != next.weatherUpdateIntervalMinutes
        val needsNotifResync = prev.hideOngoingNotifications != next.hideOngoingNotifications ||
            prev.notificationHistoryEnabled != next.notificationHistoryEnabled ||
            prev.notificationHistoryLimit != next.notificationHistoryLimit

        if (needsJobReschedule) schedulePeriodicRefresh(appCtx)
        if (needsNotifResync) NotificationHub.refresh()
        if (needsWeatherForce) {
            refreshWeatherAndCalendarAsync(appCtx, forceWeather = true, forceWidgetRedraw = hasWidgets)
        } else if (needsDataReload && hasWidgets) {
            refreshWeatherAndCalendarAsync(appCtx, forceWeather = false, forceWidgetRedraw = true)
        }

        if (!hasWidgets) return
        if (debounceWidgetRedraw) {
            requestNotificationsRefresh(appCtx)
        } else {
            updateAllWidgets(appCtx, notifyListDataChanged = true)
        }
    }

    fun updateAllWidgets(context: Context, notifyListDataChanged: Boolean = true) {
        val appCtx = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appCtx)
        val ids = getWidgetIds(appCtx)
        if (ids.isEmpty()) return
        lastRenderedDateEpochDay = LocalDate.now().toEpochDay()
        ids.forEach { id ->
            DashboardWidgetProvider.updateSingleWidget(appCtx, mgr, id)
        }
        if (notifyListDataChanged && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_notifications_list)
        }
    }

    suspend fun refreshWeatherAndCalendarSuspended(
        context: Context,
        forceWeather: Boolean = false,
        forceWidgetRedraw: Boolean = true,
        requireActiveWidgets: Boolean = false
    ) {
        val appCtx = context.applicationContext
        if (requireActiveWidgets && !hasActiveWidgets(appCtx, forceQuery = true)) {
            cancelPeriodicRefresh(appCtx)
            return
        }
        val settings = SettingsStore.ensureLoaded(appCtx).settings
        DashboardSnapshotStore.ensureLoaded(appCtx)

        val todayEpochDay = LocalDate.now().toEpochDay()
        var needsRedraw = forceWidgetRedraw || (todayEpochDay != lastRenderedDateEpochDay)

        if (settings.showCalendarSection) {
            val prevEvents = DashboardSnapshotStore.events.value
            val events = CalendarRepository.loadUpcomingEvents(appCtx, limit = settings.calendarEventCount)
            if (events != prevEvents) {
                DashboardSnapshotStore.setEvents(appCtx, events)
                needsRedraw = true
            }
        }

        if (settings.showWeatherSection) {
            val prev = DashboardSnapshotStore.currentWeatherSnapshot()
            val staleMs = settings.weatherUpdateIntervalMinutes.toLong() * 60_000L
            val isStale = prev == null || (System.currentTimeMillis() - prev.fetchedAtMillis) >= staleMs
            if (forceWeather || isStale) {
                WeatherRepository.fetchCurrentWeather(appCtx, settings)
                needsRedraw = true
            }
        }
        if (needsRedraw) {
            updateAllWidgets(appCtx, notifyListDataChanged = true)
        }
    }

    fun refreshWeatherAndCalendarAsync(
        context: Context,
        forceWeather: Boolean = false,
        forceWidgetRedraw: Boolean = true,
        requireActiveWidgets: Boolean = false
    ) {
        val appCtx = context.applicationContext
        AppCoroutineScopes.io.launch {
            refreshWeatherAndCalendarSuspended(appCtx, forceWeather, forceWidgetRedraw, requireActiveWidgets)
        }
    }

    fun schedulePeriodicRefresh(context: Context) {
        val appCtx = context.applicationContext
        val ids = getWidgetIds(appCtx)
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        val settings = SettingsStore.ensureLoaded(appCtx).settings

        if (ids.isEmpty() || (!settings.showWeatherSection && !settings.showCalendarSection)) {
            if (scheduler.getPendingJob(WEATHER_JOB_ID) != null) {
                scheduler.cancel(WEATHER_JOB_ID)
            }
            lastScheduledIntervalMs = -1L
            return
        }

        val intervalMs = (settings.weatherUpdateIntervalMinutes.coerceAtLeast(15).toLong()) * 60_000L
        val existing = scheduler.getPendingJob(WEATHER_JOB_ID)
        if (existing != null && lastScheduledIntervalMs == intervalMs && existing.intervalMillis == intervalMs) {
            return
        }

        val builder = JobInfo.Builder(
            WEATHER_JOB_ID,
            ComponentName(appCtx, WeatherRefreshJobService::class.java)
        )
            .setPeriodic(intervalMs)
            .setPersisted(true)
        if (settings.showWeatherSection) {
            builder.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        }
        val result = scheduler.schedule(builder.build())
        if (result == JobScheduler.RESULT_SUCCESS) {
            lastScheduledIntervalMs = intervalMs
        }
        AppLogger.d(TAG, "Scheduled periodic widget refresh (${settings.weatherUpdateIntervalMinutes}m): result=$result")
    }

    fun cancelPeriodicRefresh(context: Context) {
        SharedMainHandler.removeCallbacks(debouncedNotifRefresh)
        appCtxForDebounce = null
        lastScheduledIntervalMs = -1L
        context.applicationContext.getSystemService(JobScheduler::class.java)?.cancel(WEATHER_JOB_ID)
    }
}
