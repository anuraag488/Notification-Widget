package com.anu.dashboardwidget

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.ui.DashboardAppTheme
import com.anu.dashboardwidget.ui.ForecastSheetContent
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater

class ForecastActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DashboardSnapshotStore.ensureLoaded(this)
        val settings = SettingsStore.ensureLoaded(this).settings

        setContent {
            val ws by DashboardSnapshotStore.weatherState.collectAsStateWithLifecycle()
            val snap = DashboardSnapshotStore.currentWeatherSnapshot()
            if (snap == null && ws !is WeatherUiState.Loading) {
                LaunchedEffect(Unit) { finish() }
                return@setContent
            }

            DashboardAppTheme(themeMode = settings.themeMode, accent = settings.accentOption) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { finish() }
                        )
                        .navigationBarsPadding()
                        .padding(12.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (snap != null) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            tonalElevation = 8.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {}
                                )
                        ) {
                            ForecastSheetContent(
                                snapshot = snap,
                                useFahrenheit = settings.useFahrenheit,
                                isLightSurface = DashboardWidgetProvider.resolveIsLight(this@ForecastActivity, settings.themeMode),
                                onRefresh = {
                                    DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(this@ForecastActivity, forceWeather = true)
                                },
                                onClose = { finish() }
                            )
                        }
                    }
                }
            }
        }
    }

    companion object {
        fun createIntent(context: Context): Intent =
            Intent(context, ForecastActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}
