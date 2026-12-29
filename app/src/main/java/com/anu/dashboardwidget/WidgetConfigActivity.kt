package com.anu.dashboardwidget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.ui.DashboardAppTheme
import com.anu.dashboardwidget.ui.WidgetSettingsTabContent
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class WidgetConfigActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SettingsStore.ensureLoaded(this)
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        setContent {
            val persisted by SettingsStore.stateFlow.collectAsStateWithLifecycle()
            val settings = persisted.settings
            val rawNotifications by NotificationHub.notifications.collectAsStateWithLifecycle()
            var installedApps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }
            var appLoadTick by remember { mutableIntStateOf(0) }

            LaunchedEffect(appLoadTick, settings.excludedPackages.isNotEmpty()) {
                if ((appLoadTick > 0 || settings.excludedPackages.isNotEmpty()) && installedApps.isEmpty()) {
                    installedApps = withContext(Dispatchers.IO) {
                        MainActivity.loadInstalledAppsCached(applicationContext)
                    }
                }
            }

            DashboardAppTheme(themeMode = settings.themeMode, accent = settings.accentOption) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Configure Widget") },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            actions = {
                                Button(
                                    onClick = ::confirmAndFinish,
                                    modifier = Modifier.padding(end = 12.dp)
                                ) {
                                    Text("Done")
                                }
                            }
                        )
                    }
                ) { padding ->
                    Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                        WidgetSettingsTabContent(
                            settings = settings,
                            onUpdateSettings = { block ->
                                val appCtx = applicationContext
                                val prev = SettingsStore.ensureLoaded(appCtx).settings
                                SettingsStore.updateSettings(appCtx, block)
                                val next = SettingsStore.stateFlow.value.settings
                                DashboardWidgetUpdater.onSettingsUpdated(appCtx, prev, next)
                            },
                            installedApps = installedApps,
                            activeNotifications = rawNotifications,
                            onRequestLoadInstalledApps = { appLoadTick++ }
                        )
                    }
                }
            }
        }
    }

    private fun confirmAndFinish() {
        val appCtx = applicationContext
        DashboardWidgetUpdater.onWidgetPresenceChanged(appCtx, hasWidgets = true)
        val mgr = AppWidgetManager.getInstance(appCtx)
        val existingIds = DashboardWidgetUpdater.getWidgetIds(appCtx)
        val allIds = (existingIds.toList() + appWidgetId).distinct().toIntArray()
        allIds.forEach { id ->
            DashboardWidgetProvider.updateSingleWidget(appCtx, mgr, id)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(allIds, R.id.widget_notifications_list)
        }
        DashboardWidgetUpdater.schedulePeriodicRefresh(appCtx)
        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(appCtx, forceWeather = false)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        finish()
    }
}
