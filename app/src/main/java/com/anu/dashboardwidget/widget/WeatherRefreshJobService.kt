package com.anu.dashboardwidget.widget

import android.app.job.JobParameters
import android.app.job.JobService
import com.anu.dashboardwidget.core.AppCoroutineScopes
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class WeatherRefreshJobService : JobService() {

    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val appCtx = applicationContext
        activeJob?.cancel()
        activeJob = AppCoroutineScopes.io.launch {
            try {
                DashboardWidgetUpdater.refreshWeatherAndCalendarSuspended(appCtx, forceWeather = false)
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
