package com.anu.dashboardwidget.widget

import android.app.job.JobParameters
import android.app.job.JobService
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.data.WeatherRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class WeatherRefreshJobService : JobService() {

    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val appCtx = applicationContext
        activeJob?.cancel()
        activeJob = AppCoroutineScopes.io.launch {
            try {
                val settings = SettingsStore.ensureLoaded(appCtx).settings
                DashboardSnapshotStore.ensureLoaded(appCtx)
                if (settings.showCalendarSection) {
                    val events = CalendarRepository.loadUpcomingEvents(appCtx, limit = settings.calendarEventCount)
                    DashboardSnapshotStore.setEvents(appCtx, events)
                }
                if (settings.showWeatherSection) {
                    WeatherRepository.fetchCurrentWeather(appCtx, settings)
                }
                DashboardWidgetUpdater.updateAllWidgets(appCtx, notifyListDataChanged = true)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        activeJob = null
        return true
    }
}
