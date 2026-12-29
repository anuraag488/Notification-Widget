package com.anu.dashboardwidget

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater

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
            registerReceiver(configReceiver, IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED))
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        handleNightModeChange(newConfig)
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
