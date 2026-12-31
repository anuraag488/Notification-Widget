package com.anu.dashboardwidget.widget

import android.app.job.JobParameters
import android.app.job.JobService
import com.anu.dashboardwidget.core.AppCoroutineScopes
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class WeatherRefreshJobService : JobService() {

    private val activeJobs = ConcurrentHashMap<Int, Job>()

    override fun onStartJob(params: JobParameters?): Boolean {
        if (params == null) return false
        val appCtx = applicationContext
        val jobId = params.jobId
        activeJobs.remove(jobId)?.cancel()

        val job = AppCoroutineScopes.io.launch {
            try {
                when (jobId) {
                    DashboardWidgetUpdater.CALENDAR_OBSERVER_JOB_ID -> {
                        DashboardWidgetUpdater.refreshCalendarOnlySuspended(
                            context = appCtx,
                            forceWidgetRedraw = false,
                            requireActiveWidgets = true
                        )
                    }
                    DashboardWidgetUpdater.CALENDAR_BOUNDARY_JOB_ID -> {
                        DashboardWidgetUpdater.refreshCalendarOnlySuspended(
                            context = appCtx,
                            forceWidgetRedraw = true,
                            requireActiveWidgets = true
                        )
                    }
                    DashboardWidgetUpdater.WEATHER_RETRY_JOB_ID -> {
                        DashboardWidgetUpdater.refreshWeatherOnlySuspended(
                            context = appCtx,
                            forceWeather = true,
                            forceWidgetRedraw = false,
                            requireActiveWidgets = true
                        )
                    }
                    DashboardWidgetUpdater.RULE_WINDOW_JOB_ID -> {
                        DashboardWidgetUpdater.onRuleWindowBoundaryTriggered(appCtx)
                    }
                    else -> {
                        DashboardWidgetUpdater.refreshWeatherOnlySuspended(
                            context = appCtx,
                            forceWeather = false,
                            forceWidgetRedraw = false,
                            requireActiveWidgets = true
                        )
                    }
                }
            } finally {
                val cur = coroutineContext[Job]
                if (cur != null) {
                    activeJobs.remove(jobId, cur)
                }
                jobFinished(params, false)
            }
        }
        activeJobs[jobId] = job
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        val jobId = params?.jobId ?: return false
        val job = activeJobs.remove(jobId)
        val wasRunning = job?.isActive == true
        job?.cancel()
        return wasRunning
    }

    override fun onDestroy() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        super.onDestroy()
    }
}
