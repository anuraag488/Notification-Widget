package com.anu.dashboardwidget.widget

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.SharedMainHandler
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.data.WeatherRepository
import kotlinx.coroutines.launch

object DashboardWidgetUpdater {
    private const val TAG = "WidgetUpdater"
    private const val WEATHER_JOB_ID = 4201
    private const val DEBOUNCE_MS = 180L

    @Volatile
    private var appCtxForDebounce: Context? = null

    private val debouncedNotifRefresh = Runnable {
        val ctx = appCtxForDebounce ?: return@Runnable
        updateAllWidgets(ctx, notifyListDataChanged = true)
    }

    fun getWidgetIds(context: Context): IntArray {
        val mgr = AppWidgetManager.getInstance(context)
        return mgr.getAppWidgetIds(ComponentName(context, DashboardWidgetProvider::class.java))
    }

    fun requestNotificationsRefresh(context: Context) {
        val appCtx = context.applicationContext
        appCtxForDebounce = appCtx
        SharedMainHandler.removeCallbacks(debouncedNotifRefresh)
        SharedMainHandler.postDelayed(debouncedNotifRefresh, DEBOUNCE_MS)
    }

    fun updateAllWidgets(context: Context, notifyListDataChanged: Boolean = true) {
        val appCtx = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appCtx)
        val ids = getWidgetIds(appCtx)
        if (ids.isEmpty()) return
        if (notifyListDataChanged) {
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_notifications_list)
        }
        ids.forEach { id ->
            DashboardWidgetProvider.updateSingleWidget(appCtx, mgr, id)
        }
    }

    fun refreshWeatherAndCalendarAsync(context: Context, forceWeather: Boolean = false) {
        val appCtx = context.applicationContext
        AppCoroutineScopes.io.launch {
            val state = SettingsStore.ensureLoaded(appCtx)
            val settings = state.settings
            DashboardSnapshotStore.ensureLoaded(appCtx)

            if (settings.showCalendarSection) {
                val events = CalendarRepository.loadUpcomingEvents(appCtx, limit = settings.calendarEventCount)
                DashboardSnapshotStore.setEvents(appCtx, events)
            }

            if (settings.showWeatherSection) {
                val prev = DashboardSnapshotStore.currentWeatherSnapshot()
                val staleMs = settings.weatherUpdateIntervalMinutes.toLong() * 60_000L
                val isStale = prev == null || (System.currentTimeMillis() - prev.fetchedAtMillis) >= staleMs
                if (forceWeather || isStale) {
                    WeatherRepository.fetchCurrentWeather(appCtx, settings)
                }
            }
            // Weather & Calendar live inside the unified scrolling ListView, so notify list data changed.
            updateAllWidgets(appCtx, notifyListDataChanged = true)
        }
    }

    fun schedulePeriodicRefresh(context: Context) {
        val appCtx = context.applicationContext
        val ids = getWidgetIds(appCtx)
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        if (ids.isEmpty()) {
            scheduler.cancel(WEATHER_JOB_ID)
            return
        }
        val settings = SettingsStore.ensureLoaded(appCtx).settings
        val intervalMs = (settings.weatherUpdateIntervalMinutes.coerceAtLeast(15).toLong()) * 60_000L
        val info = JobInfo.Builder(
            WEATHER_JOB_ID,
            ComponentName(appCtx, WeatherRefreshJobService::class.java)
        )
            .setPeriodic(intervalMs)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        val result = scheduler.schedule(info)
        AppLogger.d(TAG, "Scheduled periodic widget refresh (${settings.weatherUpdateIntervalMinutes}m): result=$result")
    }

    fun cancelPeriodicRefresh(context: Context) {
        context.applicationContext.getSystemService(JobScheduler::class.java)?.cancel(WEATHER_JOB_ID)
    }
}
