package com.anu.dashboardwidget

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.ScreenStateMonitor
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import com.anu.dashboardwidget.widget.WeatherIconRenderer
import kotlinx.coroutines.launch

class DashboardWidgetApp : Application() {

    private var lastNightMode: Int = Configuration.UI_MODE_NIGHT_UNDEFINED

    override fun onCreate() {
        super.onCreate()
        lastNightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        DashboardWidgetProvider.updateObservedSystemNightMode(lastNightMode)
        ScreenStateMonitor.register(
            context = this,
            onScreenOn = { DashboardWidgetUpdater.onScreenTurnedOn(this) },
            onScreenOff = { DashboardWidgetUpdater.onScreenTurnedOff() }
        )
        SettingsStore.ensureLoaded(this)
        AppCoroutineScopes.io.launch {
            DashboardSnapshotStore.ensureLoaded(this@DashboardWidgetApp)
            NotificationHistoryStore.ensureLoaded(this@DashboardWidgetApp)
            NotificationSnoozeStore.ensureLoaded(this@DashboardWidgetApp)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val currentNight = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (currentNight == lastNightMode) return
        lastNightMode = currentNight
        DashboardWidgetProvider.updateObservedSystemNightMode(currentNight)
        val settings = SettingsStore.ensureLoaded(this).settings
        if (settings.themeMode == WidgetThemeMode.SYSTEM && DashboardWidgetUpdater.hasActiveWidgets(this)) {
            DashboardWidgetUpdater.updateAllWidgets(this, notifyListDataChanged = true)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            WeatherIconRenderer.clearCache()
            NotificationHub.clearBatchCache()
            MainActivity.clearInstalledAppsCache()
        }
    }
}
