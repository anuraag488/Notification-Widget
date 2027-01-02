package com.anu.dashboardwidget

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.AppIconCacheStore
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.widget.DashboardWidgetPreviewBuilder
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.launch

class DashboardWidgetApp : Application() {

    private var lastNightMode: Int = Configuration.UI_MODE_NIGHT_UNDEFINED
    private var lastLocaleTag: String = ""

    override fun onCreate() {
        super.onCreate()
        val cfg = resources.configuration
        lastNightMode = cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK
        lastLocaleTag = cfg.locales.toLanguageTags()
        DashboardWidgetProvider.updateObservedSystemNightMode(lastNightMode)
        AppCoroutineScopes.io.launch {
            val appCtx = this@DashboardWidgetApp
            runQuietly({ AppLogger.e(TAG, "Failed to load SettingsStore", it) }) {
                SettingsStore.ensureLoaded(appCtx)
            }
            runQuietly({ AppLogger.e(TAG, "Failed to load DashboardSnapshotStore", it) }) {
                DashboardSnapshotStore.ensureLoaded(appCtx)
            }
            runQuietly({ AppLogger.e(TAG, "Failed to load NotificationHistoryStore", it) }) {
                NotificationHistoryStore.ensureLoaded(appCtx)
            }
            runQuietly({ AppLogger.e(TAG, "Failed to load NotificationSnoozeStore", it) }) {
                NotificationSnoozeStore.ensureLoaded(appCtx)
            }
            runQuietly({ AppLogger.e(TAG, "Failed to sync screen state monitor", it) }) {
                DashboardWidgetUpdater.syncScreenStateMonitoring(appCtx)
            }
            runQuietly({ AppLogger.e(TAG, "Failed to update dynamic widget preview", it) }) {
                DashboardWidgetPreviewBuilder.updateDynamicPreview(appCtx)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val currentLocaleTag = newConfig.locales.toLanguageTags()
        val localeChanged = currentLocaleTag != lastLocaleTag
        if (localeChanged) {
            lastLocaleTag = currentLocaleTag
            MainActivity.clearInstalledAppsCache()
            NotificationHub.onLocaleChanged()
        }

        val currentNight = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val nightChanged = currentNight != lastNightMode
        if (nightChanged) {
            lastNightMode = currentNight
            DashboardWidgetProvider.updateObservedSystemNightMode(currentNight)
        }

        if (!nightChanged && !localeChanged) return
        val shouldRedraw = localeChanged || DashboardWidgetUpdater.anyWidgetUsesSystemTheme(this)
        if (shouldRedraw) {
            DashboardWidgetProvider.clearRenderedWidgetStates()
            if (DashboardWidgetUpdater.hasActiveWidgets(this)) {
                DashboardWidgetUpdater.updateAllWidgets(this, notifyListDataChanged = true)
            }
        }
    }

    companion object {
        private const val TAG = "DashboardWidgetApp"
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            NotificationHub.clearBatchCache()
            DashboardWidgetProvider.clearRenderedWidgetStates()
            MainActivity.clearInstalledAppsCache()
            AppIconCacheStore.clearMemoryCache()
        }
    }
}
