package com.anu.dashboardwidget

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import androidx.core.content.ContextCompat
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import com.anu.dashboardwidget.widget.WeatherIconRenderer

class DashboardWidgetApp : Application() {

    private var lastNightMode: Int = Configuration.UI_MODE_NIGHT_UNDEFINED

    private val configReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_CONFIGURATION_CHANGED) {
                handleNightModeChange(resources.configuration)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        lastNightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        DashboardWidgetProvider.updateObservedSystemNightMode(lastNightMode)
        SettingsStore.ensureLoaded(this)
        DashboardSnapshotStore.ensureLoaded(this)
        NotificationHistoryStore.ensureLoaded(this)
        NotificationSnoozeStore.ensureLoaded(this)
        runQuietly {
            ContextCompat.registerReceiver(
                this,
                configReceiver,
                IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        handleNightModeChange(newConfig)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            WeatherIconRenderer.clearCache()
        }
    }

    private fun handleNightModeChange(config: Configuration) {
        val currentNight = config.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (currentNight == lastNightMode) return
        lastNightMode = currentNight
        DashboardWidgetProvider.updateObservedSystemNightMode(currentNight)
        val settings = SettingsStore.ensureLoaded(this).settings
        if (settings.themeMode == WidgetThemeMode.SYSTEM) {
            DashboardWidgetUpdater.updateAllWidgets(this, notifyListDataChanged = true)
        }
    }
}
