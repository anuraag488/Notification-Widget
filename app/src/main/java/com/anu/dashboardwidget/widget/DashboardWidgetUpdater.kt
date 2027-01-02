package com.anu.dashboardwidget.widget

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.CalendarContract
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.ScreenStateMonitor
import com.anu.dashboardwidget.core.SerializedIoQueue
import com.anu.dashboardwidget.core.SharedMainHandler
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.data.WeatherRepository
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.model.WidgetProfile
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.NotificationHub
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

object DashboardWidgetUpdater {
    private const val TAG = "WidgetUpdater"
    internal const val WEATHER_JOB_ID = 4201
    internal const val CALENDAR_OBSERVER_JOB_ID = 4202
    internal const val CALENDAR_BOUNDARY_JOB_ID = 4203
    internal const val WEATHER_RETRY_JOB_ID = 4204
    internal const val RULE_WINDOW_JOB_ID = 4205
    private const val DEBOUNCE_MS = 140L
    private const val PREVIEW_DEBOUNCE_MS = 1_000L
    private const val MIN_BOUNDARY_DELAY_MS = 5_000L
    private const val WEATHER_RETRY_MIN_DELAY_MS = 15_000L

    private val widgetUpdateQueue = SerializedIoQueue()
    private val debounceScheduled = AtomicBoolean(false)
    private val pendingDebouncedFullRedraw = AtomicBoolean(false)
    private val pendingWidgetRedraw = AtomicBoolean(false)
    private val pendingNotificationRedraw = AtomicBoolean(false)
    private val pendingCalendarRefresh = AtomicBoolean(false)
    private val pendingWeatherRefresh = AtomicBoolean(false)
    private val pendingWeatherForce = AtomicBoolean(false)
    private val pendingRuleWindowRefresh = AtomicBoolean(false)

    @Volatile
    private var appCtxForDebounce: Context? = null
    @Volatile
    private var lastScheduledIntervalMs: Long = -1L
    @Volatile
    private var lastRenderedDateEpochDay: Long = -1L
    @Volatile
    private var lastScheduledBoundaryMs: Long = -1L
    @Volatile
    private var lastScheduledRuleBoundaryMs: Long = -1L
    @Volatile
    private var cachedHasWidgets: Boolean? = null
    @Volatile
    private var cachedWidgetIds: IntArray? = null

    private val debouncedRefreshRunnable = Runnable {
        debounceScheduled.set(false)
        val runFull = pendingDebouncedFullRedraw.getAndSet(false)
        val ctx = appCtxForDebounce ?: return@Runnable
        if (!ScreenStateMonitor.isScreenOn(ctx)) {
            if (runFull) pendingWidgetRedraw.set(true) else pendingNotificationRedraw.set(true)
            return@Runnable
        }
        widgetUpdateQueue.execute {
            if (runFull) {
                updateAllWidgetsImmediate(ctx, notifyListDataChanged = true)
            } else {
                updateNotificationWidgetsImmediate(ctx)
            }
        }
    }

    private val debouncedPreviewRefresh = Runnable {
        val ctx = appCtxForDebounce ?: return@Runnable
        widgetUpdateQueue.execute {
            DashboardWidgetPreviewBuilder.updateDynamicPreview(ctx)
        }
    }

    private fun scheduleDynamicPreviewUpdate(appCtx: Context) {
        appCtxForDebounce = appCtx
        SharedMainHandler.removeCallbacks(debouncedPreviewRefresh)
        SharedMainHandler.postDelayed(debouncedPreviewRefresh, PREVIEW_DEBOUNCE_MS)
    }

    fun getWidgetIds(context: Context, forceQuery: Boolean = false): IntArray {
        if (!forceQuery) {
            cachedWidgetIds?.let { return it.copyOf() }
        }
        val appCtx = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appCtx)
        val ids = mgr.getAppWidgetIds(ComponentName(appCtx, DashboardWidgetProvider::class.java))
        cachedWidgetIds = ids.copyOf()
        cachedHasWidgets = ids.isNotEmpty()
        return ids
    }

    fun hasActiveWidgets(context: Context, forceQuery: Boolean = false): Boolean {
        if (!forceQuery) {
            cachedHasWidgets?.let { return it }
        }
        return getWidgetIds(context.applicationContext, forceQuery = forceQuery).isNotEmpty()
    }

    fun anyWidgetShowsWeather(context: Context): Boolean {
        val appCtx = context.applicationContext
        val persisted = SettingsStore.ensureLoaded(appCtx)
        return persisted.anyWidgetShowsWeather(getWidgetIds(appCtx))
    }

    fun anyWidgetShowsCalendar(context: Context): Boolean {
        val appCtx = context.applicationContext
        val persisted = SettingsStore.ensureLoaded(appCtx)
        return persisted.anyWidgetShowsCalendar(getWidgetIds(appCtx))
    }

    fun anyWidgetShowsNotifications(context: Context): Boolean {
        val appCtx = context.applicationContext
        val ids = getWidgetIds(appCtx)
        if (ids.isEmpty()) return false
        return SettingsStore.ensureLoaded(appCtx).anyWidgetShowsNotifications(ids)
    }

    fun anyWidgetUsesSystemTheme(context: Context): Boolean {
        val appCtx = context.applicationContext
        val persisted = SettingsStore.ensureLoaded(appCtx)
        val ids = getWidgetIds(appCtx)
        if (ids.isEmpty()) return persisted.settings.themeMode == WidgetThemeMode.SYSTEM
        return ids.any { persisted.widgetThemeMode(it) == WidgetThemeMode.SYSTEM }
    }

    fun explicitlyIncludedPackages(context: Context): Set<String> {
        val appCtx = context.applicationContext
        val ids = getWidgetIds(appCtx)
        if (ids.isEmpty()) return emptySet()
        return SettingsStore.ensureLoaded(appCtx).explicitlyIncludedPackages(ids)
    }

    fun onWidgetsDeleted(context: Context, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val appCtx = context.applicationContext
        DashboardWidgetProvider.invalidateRenderedWidgets(appWidgetIds)
        SettingsStore.removeWidgetProfiles(appCtx, appWidgetIds)
        NotificationHub.clearBatchCache()
        val remaining = getWidgetIds(appCtx, forceQuery = true)
        if (remaining.isEmpty()) {
            onWidgetPresenceChanged(appCtx, hasWidgets = false)
            cancelPeriodicRefresh(appCtx)
        } else {
            schedulePeriodicRefresh(appCtx)
            NotificationHub.refresh()
        }
    }

    fun onWidgetProfileUpdated(
        context: Context,
        appWidgetId: Int,
        prev: WidgetProfile,
        next: WidgetProfile
    ) {
        val appCtx = context.applicationContext
        NotificationHub.clearBatchCache()
        val base = SettingsStore.ensureLoaded(appCtx).settings
        val prevEff = prev.resolveSettings(base)
        val nextEff = next.resolveSettings(base)

        val sectionsChanged = prevEff.showWeatherSection != nextEff.showWeatherSection ||
            prevEff.showCalendarSection != nextEff.showCalendarSection ||
            prevEff.showNotificationsSection != nextEff.showNotificationsSection
        if (sectionsChanged) {
            schedulePeriodicRefresh(appCtx)
        }

        val needsNotifResync = prevEff.showNotificationsSection != nextEff.showNotificationsSection ||
            prev.packageFilterMode != next.packageFilterMode ||
            prev.packageFilter != next.packageFilter
        if (needsNotifResync) {
            NotificationHub.refresh()
        }

        val needsDataReload = (!prevEff.showWeatherSection && nextEff.showWeatherSection) ||
            (!prevEff.showCalendarSection && nextEff.showCalendarSection)
        if (needsDataReload) {
            refreshWeatherAndCalendarAsync(
                context = appCtx,
                forceWeather = false,
                forceWidgetRedraw = true,
                allowWhenScreenOff = true
            )
        }

        if (appWidgetId > 0) {
            widgetUpdateQueue.execute {
                val mgr = AppWidgetManager.getInstance(appCtx)
                DashboardWidgetProvider.updateSingleWidget(appCtx, mgr, appWidgetId)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    @Suppress("DEPRECATION")
                    mgr.notifyAppWidgetViewDataChanged(intArrayOf(appWidgetId), R.id.widget_notifications_list)
                }
            }
        }
    }

    fun syncScreenStateMonitoring(context: Context) {
        val appCtx = context.applicationContext
        if (hasActiveWidgets(appCtx, forceQuery = true)) {
            ScreenStateMonitor.register(
                context = appCtx,
                onScreenOn = { onScreenTurnedOn(appCtx) },
                onScreenOff = { onScreenTurnedOff() }
            )
        } else {
            ScreenStateMonitor.unregister(appCtx)
        }
    }

    fun onWidgetPresenceChanged(context: Context, hasWidgets: Boolean) {
        val appCtx = context.applicationContext
        val prev = cachedHasWidgets
        if (hasWidgets) {
            getWidgetIds(appCtx, forceQuery = true)
            ScreenStateMonitor.register(
                context = appCtx,
                onScreenOn = { onScreenTurnedOn(appCtx) },
                onScreenOff = { onScreenTurnedOff() }
            )
            if (prev == false || (prev == null && NotificationHub.notifications.value.isEmpty())) {
                NotificationHub.refresh()
            }
        } else {
            cachedWidgetIds = IntArray(0)
            cachedHasWidgets = false
            DashboardWidgetProvider.clearRenderedWidgetStates()
            ScreenStateMonitor.unregister(appCtx)
            if (prev != false) {
                clearDeferredFlags()
                NotificationHub.onWidgetsDisabled()
            }
        }
    }

    fun onScreenTurnedOff() {
        if (debounceScheduled.getAndSet(false)) {
            SharedMainHandler.removeCallbacks(debouncedRefreshRunnable)
            if (pendingDebouncedFullRedraw.getAndSet(false)) {
                pendingWidgetRedraw.set(true)
            } else {
                pendingNotificationRedraw.set(true)
            }
        }
    }

    fun onScreenTurnedOn(context: Context) {
        val appCtx = context.applicationContext
        val activeIds = getWidgetIds(appCtx, forceQuery = true)
        if (activeIds.isEmpty()) {
            clearDeferredFlags()
            return
        }
        val persistedState = SettingsStore.ensureLoaded(appCtx)
        val settings = persistedState.settings
        DashboardSnapshotStore.ensureLoaded(appCtx)
        val todayEpochDay = LocalDate.now().toEpochDay()
        val dateRolledOver = lastRenderedDateEpochDay != -1L && todayEpochDay != lastRenderedDateEpochDay
        val anyCal = persistedState.anyWidgetShowsCalendar(activeIds)
        val anyWeather = persistedState.anyWidgetShowsWeather(activeIds)
        val anyNotif = persistedState.anyWidgetShowsNotifications(activeIds)
        val needCal = (pendingCalendarRefresh.getAndSet(false) || dateRolledOver) && anyCal
        val cachedWeather = DashboardSnapshotStore.currentWeatherSnapshot()
        val staleWeatherMs = settings.weatherUpdateIntervalMinutes.toLong() * 60_000L
        val weatherIsStale = cachedWeather == null || (System.currentTimeMillis() - cachedWeather.fetchedAtMillis) >= staleWeatherMs
        val wantsWeather = (pendingWeatherRefresh.getAndSet(false) || weatherIsStale) && anyWeather
        val canFetchWeather = wantsWeather && WeatherRepository.isNetworkAvailable(appCtx)
        if (wantsWeather && !canFetchWeather) {
            pendingWeatherRefresh.set(true)
            scheduleWeatherRetryIfOffline(appCtx)
        }
        val needWeather = canFetchWeather
        val needWeatherForce = if (canFetchWeather) pendingWeatherForce.getAndSet(false) else false
        val needRuleWindow = pendingRuleWindowRefresh.getAndSet(false) && anyNotif
        val notifHydrating = if (needRuleWindow) {
            NotificationHub.refresh()
            scheduleRuleWindowBoundary(appCtx)
            true
        } else {
            NotificationHub.onScreenTurnedOn()
        }
        val needFullRedraw = pendingWidgetRedraw.getAndSet(false) || dateRolledOver
        val needNotifRedraw = pendingNotificationRedraw.getAndSet(false) && anyNotif

        if (needCal || needWeather) {
            // If notifications changed while asleep and weather/calendar is refreshing in background,
            // paint the affected widgets immediately so the user does not see stale notifications.
            val paintedFullImmediately = needFullRedraw && !notifHydrating && !needCal
            if (paintedFullImmediately) {
                updateAllWidgets(appCtx, notifyListDataChanged = true)
            } else if (needNotifRedraw && !needFullRedraw && !notifHydrating) {
                updateNotificationWidgets(appCtx)
            }
            val deferredFullRedraw = needFullRedraw && !paintedFullImmediately
            AppCoroutineScopes.io.launch {
                when {
                    needCal && needWeather -> {
                        refreshWeatherAndCalendarSuspended(
                            context = appCtx,
                            forceWeather = needWeatherForce,
                            forceWidgetRedraw = deferredFullRedraw,
                            requireActiveWidgets = true,
                            includeCalendar = true,
                            allowWhenScreenOff = true
                        )
                    }
                    needCal -> {
                        refreshCalendarOnlySuspended(
                            context = appCtx,
                            forceWidgetRedraw = deferredFullRedraw,
                            requireActiveWidgets = true,
                            allowWhenScreenOff = true
                        )
                    }
                    else -> {
                        refreshWeatherOnlySuspended(
                            context = appCtx,
                            forceWeather = needWeatherForce,
                            forceWidgetRedraw = deferredFullRedraw,
                            requireActiveWidgets = true,
                            allowWhenScreenOff = true
                        )
                    }
                }
            }
        } else if (needFullRedraw) {
            updateAllWidgets(appCtx, notifyListDataChanged = true)
        } else if (needNotifRedraw && !notifHydrating) {
            updateNotificationWidgets(appCtx)
        }
    }

    fun requestNotificationsRefresh(context: Context) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx) || !anyWidgetShowsNotifications(appCtx)) return
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingNotificationRedraw.set(true)
            if (debounceScheduled.getAndSet(false)) {
                SharedMainHandler.removeCallbacks(debouncedRefreshRunnable)
                if (pendingDebouncedFullRedraw.getAndSet(false)) {
                    pendingWidgetRedraw.set(true)
                }
            }
            return
        }
        appCtxForDebounce = appCtx
        SharedMainHandler.removeCallbacks(debouncedRefreshRunnable)
        debounceScheduled.set(true)
        SharedMainHandler.postDelayed(debouncedRefreshRunnable, DEBOUNCE_MS)
    }

    fun requestDebouncedFullRefresh(context: Context) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx)) return
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingWidgetRedraw.set(true)
            pendingDebouncedFullRedraw.set(false)
            if (debounceScheduled.getAndSet(false)) {
                SharedMainHandler.removeCallbacks(debouncedRefreshRunnable)
            }
            return
        }
        pendingDebouncedFullRedraw.set(true)
        appCtxForDebounce = appCtx
        SharedMainHandler.removeCallbacks(debouncedRefreshRunnable)
        debounceScheduled.set(true)
        SharedMainHandler.postDelayed(debouncedRefreshRunnable, DEBOUNCE_MS)
    }

    fun updateNotificationWidgets(context: Context) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx) || !anyWidgetShowsNotifications(appCtx)) return
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingNotificationRedraw.set(true)
            return
        }
        widgetUpdateQueue.execute {
            updateNotificationWidgetsImmediate(appCtx)
        }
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
            prev.showNotificationsSection != next.showNotificationsSection ||
            prev.notificationRulesEnabled != next.notificationRulesEnabled ||
            prev.weatherUpdateIntervalMinutes != next.weatherUpdateIntervalMinutes
        val needsNotifResync = prev.hideOngoingNotifications != next.hideOngoingNotifications ||
            prev.showNotificationsSection != next.showNotificationsSection ||
            prev.showNotificationActionIcons != next.showNotificationActionIcons ||
            prev.showCustomContentViews != next.showCustomContentViews ||
            prev.notificationRulesEnabled != next.notificationRulesEnabled ||
            prev.notificationHistoryEnabled != next.notificationHistoryEnabled

        NotificationHub.clearBatchCache()
        if (needsJobReschedule) schedulePeriodicRefresh(appCtx)
        if (prev.notificationHistoryRetentionDays != next.notificationHistoryRetentionDays) {
            NotificationHistoryStore.pruneOlderThanDays(appCtx, next.notificationHistoryRetentionDays)
        }
        if (needsNotifResync) NotificationHub.refresh()
        if (needsWeatherForce) {
            refreshWeatherAndCalendarAsync(
                context = appCtx,
                forceWeather = true,
                forceWidgetRedraw = hasWidgets,
                allowWhenScreenOff = true
            )
        } else if (needsDataReload && hasWidgets) {
            refreshWeatherAndCalendarAsync(
                context = appCtx,
                forceWeather = false,
                forceWidgetRedraw = true,
                allowWhenScreenOff = true
            )
        }

        scheduleDynamicPreviewUpdate(appCtx)

        if (!hasWidgets) return
        if (debounceWidgetRedraw) {
            requestDebouncedFullRefresh(appCtx)
        } else {
            updateAllWidgets(appCtx, notifyListDataChanged = true)
        }
    }

    suspend fun updateWidgetsSuspended(context: Context, appWidgetIds: IntArray, notifyListDataChanged: Boolean = true) {
        if (appWidgetIds.isEmpty()) return
        val appCtx = context.applicationContext
        val idsCopy = appWidgetIds.distinct().toIntArray()
        widgetUpdateQueue.executeAndAwait {
            updateWidgetsImmediate(appCtx, idsCopy, notifyListDataChanged)
        }
    }

    private fun updateWidgetsImmediate(appCtx: Context, ids: IntArray, notifyListDataChanged: Boolean) {
        val currentCached = cachedWidgetIds
        if (currentCached == null || ids.any { it !in currentCached }) {
            getWidgetIds(appCtx, forceQuery = true)
        }
        val mgr = AppWidgetManager.getInstance(appCtx)
        ids.forEach { id ->
            DashboardWidgetProvider.updateSingleWidget(appCtx, mgr, id)
        }
        if (notifyListDataChanged && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_notifications_list)
        }
    }

    fun updateAllWidgets(context: Context, notifyListDataChanged: Boolean = true) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx)) return
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingWidgetRedraw.set(true)
            return
        }
        widgetUpdateQueue.execute {
            updateAllWidgetsImmediate(appCtx, notifyListDataChanged)
        }
    }

    private suspend fun updateAllWidgetsSuspended(appCtx: Context, notifyListDataChanged: Boolean = true) {
        if (!hasActiveWidgets(appCtx)) return
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingWidgetRedraw.set(true)
            return
        }
        widgetUpdateQueue.executeAndAwait {
            updateAllWidgetsImmediate(appCtx, notifyListDataChanged)
        }
    }

    private fun updateNotificationWidgetsImmediate(appCtx: Context) {
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingNotificationRedraw.set(true)
            return
        }
        val ids = getWidgetIds(appCtx)
        if (ids.isEmpty()) return
        pendingNotificationRedraw.set(false)
        val mgr = AppWidgetManager.getInstance(appCtx)
        var legacyChangedIds: MutableList<Int>? = null
        for (id in ids) {
            val needsLegacyNotify = DashboardWidgetProvider.updateSingleWidgetNotifications(appCtx, mgr, id)
            if (needsLegacyNotify) {
                if (legacyChangedIds == null) legacyChangedIds = ArrayList(ids.size)
                legacyChangedIds.add(id)
            }
        }
        if (legacyChangedIds != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(legacyChangedIds.toIntArray(), R.id.widget_notifications_list)
        }
    }

    private fun updateAllWidgetsImmediate(appCtx: Context, notifyListDataChanged: Boolean) {
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingWidgetRedraw.set(true)
            return
        }
        val mgr = AppWidgetManager.getInstance(appCtx)
        val ids = getWidgetIds(appCtx, forceQuery = true)
        if (ids.isEmpty()) return
        pendingWidgetRedraw.set(false)
        pendingNotificationRedraw.set(false)
        lastRenderedDateEpochDay = LocalDate.now().toEpochDay()
        ids.forEach { id ->
            DashboardWidgetProvider.updateSingleWidget(appCtx, mgr, id)
        }
        if (notifyListDataChanged && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_notifications_list)
        }
    }

    suspend fun refreshCalendarOnlySuspended(
        context: Context,
        forceWidgetRedraw: Boolean = false,
        forceCalendarWidgetsRedraw: Boolean = false,
        requireActiveWidgets: Boolean = true,
        allowWhenScreenOff: Boolean = false,
        rescheduleJobs: Boolean = true
    ) {
        val appCtx = context.applicationContext
        if (requireActiveWidgets && !hasActiveWidgets(appCtx, forceQuery = true)) {
            cancelPeriodicRefresh(appCtx)
            return
        }
        val settings = SettingsStore.ensureLoaded(appCtx).settings
        if (!anyWidgetShowsCalendar(appCtx)) {
            cancelCalendarJobs(appCtx)
            return
        }
        if (!allowWhenScreenOff && !ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingCalendarRefresh.set(true)
            if (forceWidgetRedraw) pendingWidgetRedraw.set(true)
            return
        }
        DashboardSnapshotStore.ensureLoaded(appCtx)

        val todayEpochDay = LocalDate.now().toEpochDay()
        val dateRolledOver = todayEpochDay != lastRenderedDateEpochDay
        var needsRedraw = forceWidgetRedraw || forceCalendarWidgetsRedraw || dateRolledOver

        val prevEvents = DashboardSnapshotStore.events.value
        val events = CalendarRepository.loadUpcomingEvents(appCtx, limit = settings.calendarEventCount)
        if (events != prevEvents) {
            DashboardSnapshotStore.setEvents(appCtx, events)
            needsRedraw = true
        }

        if (rescheduleJobs) {
            scheduleCalendarObserverJob(appCtx, settings)
            scheduleCalendarBoundaryJob(appCtx, settings, events)
        }

        if (needsRedraw) {
            if (forceWidgetRedraw || dateRolledOver) {
                updateAllWidgetsSuspended(appCtx, notifyListDataChanged = true)
            } else {
                val persisted = SettingsStore.ensureLoaded(appCtx)
                val calIds = getWidgetIds(appCtx)
                    .filter { persisted.widgetShowsCalendar(it) }
                    .toIntArray()
                if (calIds.isNotEmpty()) {
                    updateWidgetsSuspended(appCtx, calIds, notifyListDataChanged = true)
                }
            }
        }
    }

    /**
     * @return true only when invoked from [WEATHER_RETRY_JOB_ID] and the retry should be
     * rescheduled by JobScheduler (offline error).
     */
    suspend fun refreshWeatherOnlySuspended(
        context: Context,
        forceWeather: Boolean = false,
        forceWidgetRedraw: Boolean = false,
        requireActiveWidgets: Boolean = true,
        allowWhenScreenOff: Boolean = false,
        isWeatherRetryJob: Boolean = false
    ): Boolean {
        val appCtx = context.applicationContext
        if (requireActiveWidgets && !hasActiveWidgets(appCtx, forceQuery = true)) {
            cancelPeriodicRefresh(appCtx)
            return false
        }
        val settings = SettingsStore.ensureLoaded(appCtx).settings
        if (!anyWidgetShowsWeather(appCtx)) {
            cancelWeatherJobs(appCtx)
            return false
        }
        if (!allowWhenScreenOff && !ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingWeatherRefresh.set(true)
            if (forceWeather) pendingWeatherForce.set(true)
            if (forceWidgetRedraw) pendingWidgetRedraw.set(true)
            return false
        }
        DashboardSnapshotStore.ensureLoaded(appCtx)

        val prev = DashboardSnapshotStore.currentWeatherSnapshot()
        val staleMs = settings.weatherUpdateIntervalMinutes.toLong() * 60_000L
        val isStale = prev == null || (System.currentTimeMillis() - prev.fetchedAtMillis) >= staleMs
        var needsRedraw = forceWidgetRedraw
        var shouldRescheduleRetry = false

        if (forceWeather || isStale) {
            val state = WeatherRepository.fetchCurrentWeather(appCtx, settings)
            needsRedraw = true
            shouldRescheduleRetry = handleWeatherRetryScheduling(appCtx, state, isWeatherRetryJob)
        }
        if (needsRedraw && hasActiveWidgets(appCtx)) {
            if (forceWidgetRedraw) {
                updateAllWidgetsSuspended(appCtx, notifyListDataChanged = true)
            } else {
                val persisted = SettingsStore.ensureLoaded(appCtx)
                val weatherIds = getWidgetIds(appCtx)
                    .filter { persisted.widgetShowsWeather(it) }
                    .toIntArray()
                if (weatherIds.isNotEmpty()) {
                    updateWidgetsSuspended(appCtx, weatherIds, notifyListDataChanged = true)
                }
            }
        }
        return shouldRescheduleRetry
    }

    suspend fun refreshWeatherAndCalendarSuspended(
        context: Context,
        forceWeather: Boolean = false,
        forceWidgetRedraw: Boolean = true,
        requireActiveWidgets: Boolean = false,
        includeCalendar: Boolean = true,
        allowWhenScreenOff: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val activeIds = getWidgetIds(appCtx, forceQuery = requireActiveWidgets)
        val hasWidgets = activeIds.isNotEmpty()
        if (requireActiveWidgets && !hasWidgets) {
            cancelPeriodicRefresh(appCtx)
            return
        }
        val persisted = SettingsStore.ensureLoaded(appCtx)
        val settings = persisted.settings
        val wantsCalendar = if (hasWidgets) persisted.anyWidgetShowsCalendar(activeIds) else settings.showCalendarSection
        val wantsWeather = if (hasWidgets) persisted.anyWidgetShowsWeather(activeIds) else settings.showWeatherSection
        if (requireActiveWidgets && !allowWhenScreenOff && !ScreenStateMonitor.isScreenOn(appCtx)) {
            if (includeCalendar && wantsCalendar) pendingCalendarRefresh.set(true)
            if (wantsWeather) {
                pendingWeatherRefresh.set(true)
                if (forceWeather) pendingWeatherForce.set(true)
            }
            if (forceWidgetRedraw) pendingWidgetRedraw.set(true)
            return
        }
        DashboardSnapshotStore.ensureLoaded(appCtx)

        val todayEpochDay = LocalDate.now().toEpochDay()
        val dateRolledOver = hasWidgets && todayEpochDay != lastRenderedDateEpochDay
        var calendarChanged = false
        var weatherChanged = false

        if (includeCalendar && wantsCalendar) {
            val prevEvents = DashboardSnapshotStore.events.value
            val events = CalendarRepository.loadUpcomingEvents(appCtx, limit = settings.calendarEventCount)
            if (events != prevEvents) {
                DashboardSnapshotStore.setEvents(appCtx, events)
                calendarChanged = true
            }
            if (hasWidgets) {
                scheduleCalendarObserverJob(appCtx, settings)
                scheduleCalendarBoundaryJob(appCtx, settings, events)
            }
        }

        if (wantsWeather) {
            val prev = DashboardSnapshotStore.currentWeatherSnapshot()
            val staleMs = settings.weatherUpdateIntervalMinutes.toLong() * 60_000L
            val isStale = prev == null || (System.currentTimeMillis() - prev.fetchedAtMillis) >= staleMs
            if (forceWeather || isStale) {
                val state = WeatherRepository.fetchCurrentWeather(appCtx, settings)
                weatherChanged = true
                if (hasWidgets) {
                    handleWeatherRetryScheduling(appCtx, state)
                }
            }
        }
        if (hasWidgets && (forceWidgetRedraw || dateRolledOver || calendarChanged || weatherChanged)) {
            if (forceWidgetRedraw || dateRolledOver) {
                updateAllWidgetsSuspended(appCtx, notifyListDataChanged = true)
            } else {
                val targetIds = activeIds.filter { id ->
                    (calendarChanged && persisted.widgetShowsCalendar(id)) ||
                        (weatherChanged && persisted.widgetShowsWeather(id))
                }.toIntArray()
                if (targetIds.isNotEmpty()) {
                    updateWidgetsSuspended(appCtx, targetIds, notifyListDataChanged = true)
                }
            }
        }
    }

    fun refreshWeatherAndCalendarAsync(
        context: Context,
        forceWeather: Boolean = false,
        forceWidgetRedraw: Boolean = true,
        requireActiveWidgets: Boolean = false,
        includeCalendar: Boolean = true,
        allowWhenScreenOff: Boolean = false
    ) {
        val appCtx = context.applicationContext
        AppCoroutineScopes.io.launch {
            refreshWeatherAndCalendarSuspended(
                context = appCtx,
                forceWeather = forceWeather,
                forceWidgetRedraw = forceWidgetRedraw,
                requireActiveWidgets = requireActiveWidgets,
                includeCalendar = includeCalendar,
                allowWhenScreenOff = allowWhenScreenOff
            )
        }
    }

    fun schedulePeriodicRefresh(context: Context, forceBoundaryReschedule: Boolean = false) {
        val appCtx = context.applicationContext
        val ids = getWidgetIds(appCtx, forceQuery = true)
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        val persisted = SettingsStore.ensureLoaded(appCtx)
        val settings = persisted.settings

        if (ids.isEmpty()) {
            cancelPeriodicRefresh(appCtx)
            return
        }

        // 1. Weather periodic job — ONLY when at least one widget shows Weather
        if (persisted.anyWidgetShowsWeather(ids)) {
            val intervalMs = (settings.weatherUpdateIntervalMinutes.coerceAtLeast(15).toLong()) * 60_000L
            val existing = scheduler.getPendingJob(WEATHER_JOB_ID)
            val flexMs = (intervalMs / 5L).coerceIn(5L * 60_000L, intervalMs)
            if (existing == null || lastScheduledIntervalMs != intervalMs || existing.intervalMillis != intervalMs) {
                val info = JobInfo.Builder(
                    WEATHER_JOB_ID,
                    ComponentName(appCtx, WeatherRefreshJobService::class.java)
                )
                    .setPeriodic(intervalMs, flexMs)
                    .setPersisted(true)
                    .setRequiresBatteryNotLow(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build()
                val result = scheduler.schedule(info)
                if (result == JobScheduler.RESULT_SUCCESS) {
                    lastScheduledIntervalMs = intervalMs
                }
                AppLogger.d(TAG, "Scheduled periodic weather refresh (${settings.weatherUpdateIntervalMinutes}m): result=$result")
            }
        } else {
            cancelWeatherJobs(appCtx)
        }

        // 2. Event-driven Calendar observer + exact event/midnight boundary job
        if (persisted.anyWidgetShowsCalendar(ids)) {
            scheduleCalendarObserverJob(appCtx, settings)
            scheduleCalendarBoundaryJob(
                context = appCtx,
                settings = settings,
                events = DashboardSnapshotStore.events.value,
                force = forceBoundaryReschedule
            )
        } else {
            cancelCalendarJobs(appCtx)
        }

        // 3. Event-driven Notification Rule time-window boundary job (zero polling)
        scheduleRuleWindowBoundary(appCtx, force = forceBoundaryReschedule)
    }

    internal fun onJobCompleted(context: Context, jobId: Int) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx)) return
        val settings = SettingsStore.ensureLoaded(appCtx).settings
        when (jobId) {
            CALENDAR_OBSERVER_JOB_ID -> {
                scheduleCalendarObserverJob(appCtx, settings, force = true)
                scheduleCalendarBoundaryJob(appCtx, settings, DashboardSnapshotStore.events.value, force = false)
            }
            CALENDAR_BOUNDARY_JOB_ID -> {
                scheduleCalendarObserverJob(appCtx, settings, force = false)
                scheduleCalendarBoundaryJob(appCtx, settings, DashboardSnapshotStore.events.value, force = true)
            }
            RULE_WINDOW_JOB_ID -> {
                scheduleRuleWindowBoundary(appCtx, force = true)
            }
        }
    }

    fun scheduleRuleWindowBoundary(context: Context, force: Boolean = false) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        val persisted = SettingsStore.ensureLoaded(appCtx)
        if (!anyWidgetShowsNotifications(appCtx) || !persisted.settings.notificationRulesEnabled) {
            cancelRuleWindowJob(appCtx)
            return
        }
        val nowMs = System.currentTimeMillis()
        val targetMs = NotificationRuleEngine.computeNextTimeWindowBoundaryMillis(persisted.notificationRules, nowMs)
        if (targetMs == null) {
            cancelRuleWindowJob(appCtx)
            return
        }
        val existing = scheduler.getPendingJob(RULE_WINDOW_JOB_ID)
        if (!force && existing != null && abs(lastScheduledRuleBoundaryMs - targetMs) < 5_000L) return

        val delayMs = (targetMs - nowMs).coerceAtLeast(MIN_BOUNDARY_DELAY_MS)
        val info = JobInfo.Builder(
            RULE_WINDOW_JOB_ID,
            ComponentName(appCtx, WeatherRefreshJobService::class.java)
        )
            .setMinimumLatency(delayMs)
            .setOverrideDeadline(delayMs + 60_000L)
            .build()
        if (scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS) {
            lastScheduledRuleBoundaryMs = targetMs
        }
    }

    fun onRuleWindowBoundaryTriggered(context: Context, rescheduleBoundary: Boolean = true) {
        val appCtx = context.applicationContext
        if (!hasActiveWidgets(appCtx, forceQuery = true)) {
            cancelPeriodicRefresh(appCtx)
            return
        }
        if (!anyWidgetShowsNotifications(appCtx)) {
            cancelRuleWindowJob(appCtx)
            return
        }
        if (rescheduleBoundary) {
            scheduleRuleWindowBoundary(appCtx)
        }
        if (!ScreenStateMonitor.isScreenOn(appCtx)) {
            pendingRuleWindowRefresh.set(true)
            pendingNotificationRedraw.set(true)
            return
        }
        NotificationHub.refresh()
    }

    internal fun scheduleCalendarObserverJob(
        context: Context,
        settings: DashboardSettings,
        force: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        if (!hasActiveWidgets(appCtx) || !anyWidgetShowsCalendar(appCtx) || !CalendarRepository.hasCalendarPermission(appCtx)) {
            scheduler.cancel(CALENDAR_OBSERVER_JOB_ID)
            return
        }
        if (!force && scheduler.getPendingJob(CALENDAR_OBSERVER_JOB_ID) != null) return
        val info = JobInfo.Builder(
            CALENDAR_OBSERVER_JOB_ID,
            ComponentName(appCtx, WeatherRefreshJobService::class.java)
        )
            .addTriggerContentUri(
                JobInfo.TriggerContentUri(
                    CalendarContract.CONTENT_URI,
                    JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
                )
            )
            .setTriggerContentUpdateDelay(1_500L)
            .setTriggerContentMaxDelay(10_000L)
            .build()
        scheduler.schedule(info)
    }

    private fun scheduleCalendarBoundaryJob(
        context: Context,
        settings: DashboardSettings,
        events: List<UpcomingCalendarEvent>,
        force: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        if (!hasActiveWidgets(appCtx) || !anyWidgetShowsCalendar(appCtx)) {
            scheduler.cancel(CALENDAR_BOUNDARY_JOB_ID)
            lastScheduledBoundaryMs = -1L
            return
        }
        val nowMs = System.currentTimeMillis()
        val targetMs = CalendarRepository.computeNextBoundaryMillis(events, nowMs)
        val existing = scheduler.getPendingJob(CALENDAR_BOUNDARY_JOB_ID)
        if (!force && existing != null && abs(lastScheduledBoundaryMs - targetMs) < 5_000L) return

        val delayMs = (targetMs - nowMs).coerceAtLeast(MIN_BOUNDARY_DELAY_MS)
        val info = JobInfo.Builder(
            CALENDAR_BOUNDARY_JOB_ID,
            ComponentName(appCtx, WeatherRefreshJobService::class.java)
        )
            .setMinimumLatency(delayMs)
            .setOverrideDeadline(delayMs + 60_000L)
            .build()
        if (scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS) {
            lastScheduledBoundaryMs = targetMs
        }
    }

    private fun scheduleWeatherRetryIfOffline(context: Context) {
        val appCtx = context.applicationContext
        val scheduler = appCtx.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(WEATHER_RETRY_JOB_ID) != null) return
        val info = JobInfo.Builder(
            WEATHER_RETRY_JOB_ID,
            ComponentName(appCtx, WeatherRefreshJobService::class.java)
        )
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(WEATHER_RETRY_MIN_DELAY_MS)
            .build()
        scheduler.schedule(info)
    }

    private fun handleWeatherRetryScheduling(
        context: Context,
        state: WeatherUiState,
        isWeatherRetryJob: Boolean = false
    ): Boolean {
        val scheduler = context.applicationContext.getSystemService(JobScheduler::class.java) ?: return false
        if (state is WeatherUiState.Loaded) {
            // Never cancel WEATHER_RETRY_JOB_ID while it is executing (would trigger onStopJob before redraw).
            if (!isWeatherRetryJob) {
                scheduler.cancel(WEATHER_RETRY_JOB_ID)
            }
            return false
        }
        if (state is WeatherUiState.Error && !WeatherRepository.isNetworkAvailable(context)) {
            if (isWeatherRetryJob) {
                return true
            }
            scheduleWeatherRetryIfOffline(context)
        }
        return false
    }

    private fun cancelWeatherJobs(context: Context) {
        lastScheduledIntervalMs = -1L
        context.applicationContext.getSystemService(JobScheduler::class.java)?.let { s ->
            s.cancel(WEATHER_JOB_ID)
            s.cancel(WEATHER_RETRY_JOB_ID)
        }
    }

    private fun cancelCalendarJobs(context: Context) {
        lastScheduledBoundaryMs = -1L
        context.applicationContext.getSystemService(JobScheduler::class.java)?.let { s ->
            s.cancel(CALENDAR_OBSERVER_JOB_ID)
            s.cancel(CALENDAR_BOUNDARY_JOB_ID)
        }
    }

    private fun cancelRuleWindowJob(context: Context) {
        lastScheduledRuleBoundaryMs = -1L
        context.applicationContext.getSystemService(JobScheduler::class.java)?.cancel(RULE_WINDOW_JOB_ID)
    }

    private fun clearDeferredFlags() {
        debounceScheduled.set(false)
        pendingDebouncedFullRedraw.set(false)
        pendingWidgetRedraw.set(false)
        pendingNotificationRedraw.set(false)
        pendingCalendarRefresh.set(false)
        pendingWeatherRefresh.set(false)
        pendingWeatherForce.set(false)
        pendingRuleWindowRefresh.set(false)
    }

    fun cancelPeriodicRefresh(context: Context) {
        ScreenStateMonitor.unregister(context)
        DashboardWidgetProvider.clearRenderedWidgetStates()
        SharedMainHandler.removeCallbacks(debouncedRefreshRunnable)
        SharedMainHandler.removeCallbacks(debouncedPreviewRefresh)
        appCtxForDebounce = null
        clearDeferredFlags()
        cancelWeatherJobs(context)
        cancelCalendarJobs(context)
        cancelRuleWindowJob(context)
    }
}
