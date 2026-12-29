package com.anu.dashboardwidget

import android.appwidget.AppWidgetManager
import android.content.Intent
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.ui.DashboardAppTheme
import com.anu.dashboardwidget.ui.WidgetSettingsTabContent
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater

class WidgetConfigActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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

            DashboardAppTheme(themeMode = settings.themeMode, accent = settings.accentOption) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Configure Widget") },
                            actions = {
                                Button(
                                    onClick = ::confirmAndFinish,
                                    modifier = Modifier.padding(end = 10.dp)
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
                                val prev = SettingsStore.ensureLoaded(this@WidgetConfigActivity).settings
                                SettingsStore.updateSettings(this@WidgetConfigActivity, block)
                                val next = SettingsStore.stateFlow.value.settings
                                DashboardWidgetUpdater.onSettingsUpdated(this@WidgetConfigActivity, prev, next)
                            }
                        )
                    }
                }
            }
        }
    }

    private fun confirmAndFinish() {
        val mgr = AppWidgetManager.getInstance(this)
        DashboardWidgetProvider.updateSingleWidget(this, mgr, appWidgetId)
        DashboardWidgetUpdater.updateAllWidgets(this, notifyListDataChanged = true)
        DashboardWidgetUpdater.schedulePeriodicRefresh(this)
        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(this, forceWeather = false)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        finish()
    }
}
