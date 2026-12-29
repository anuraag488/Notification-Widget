package com.anu.dashboardwidget.widget

import android.app.job.JobParameters
import android.app.job.JobService
import com.anu.dashboardwidget.core.AppCoroutineScopes
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class WeatherRefreshJobService : JobService() {

    @Volatile
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val appCtx = applicationContext
        activeJob?.cancel()
        val job = AppCoroutineScopes.io.launch {
            try {
                DashboardWidgetUpdater.refreshWeatherAndCalendarSuspended(
                    context = appCtx,
                    forceWeather = false,
                    forceWidgetRedraw = false,
                    requireActiveWidgets = true
                )
            } finally {
                if (activeJob === coroutineContext[Job]) {
                    activeJob = null
                }
                jobFinished(params, false)
            }
        }
        activeJob = job
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        val wasRunning = activeJob?.isActive == true
        activeJob?.cancel()
        activeJob = null
        return wasRunning
    }
}
