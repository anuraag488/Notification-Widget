package com.anu.dashboardwidget.widget

import android.app.job.JobParameters
import android.app.job.JobService
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class WeatherRefreshJobService : JobService() {

    private class RunningJob(
        val job: Job,
        val stoppedBySystem: AtomicBoolean = AtomicBoolean(false)
    )

    private val activeJobs = ConcurrentHashMap<Int, RunningJob>()

    override fun onStartJob(params: JobParameters?): Boolean {
        if (params == null) return false
        val appCtx = applicationContext
        val jobId = params.jobId
        activeJobs.remove(jobId)?.let { prev ->
            prev.stoppedBySystem.set(true)
            prev.job.cancel()
        }

        val stoppedBySystem = AtomicBoolean(false)
        lateinit var running: RunningJob
        val job = AppCoroutineScopes.io.launch(start = CoroutineStart.LAZY) {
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
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Background job $jobId failed", t)
            } finally {
                activeJobs.remove(jobId, running)
                if (!stoppedBySystem.get()) {
                    jobFinished(params, false)
                }
            }
        }
        running = RunningJob(job, stoppedBySystem)
        activeJobs[jobId] = running
        job.start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        val jobId = params?.jobId ?: return false
        val running = activeJobs.remove(jobId) ?: return false
        running.stoppedBySystem.set(true)
        val wasRunning = running.job.isActive
        running.job.cancel()
        return wasRunning
    }

    override fun onDestroy() {
        activeJobs.values.forEach {
            it.stoppedBySystem.set(true)
            it.job.cancel()
        }
        activeJobs.clear()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WeatherRefreshJob"
    }
}
