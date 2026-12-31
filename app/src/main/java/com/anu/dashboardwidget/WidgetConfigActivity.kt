package com.anu.dashboardwidget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.ui.AppPalette
import com.anu.dashboardwidget.ui.WidgetSettingsTabController
import com.anu.dashboardwidget.ui.applySystemBarAppearance
import com.anu.dashboardwidget.ui.createPrimaryButton
import com.anu.dashboardwidget.ui.dp
import com.anu.dashboardwidget.ui.mediumTypeface
import com.anu.dashboardwidget.ui.resolveAppPalette
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.launch

class WidgetConfigActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var activePalette: AppPalette? = null
    private var settingsController: WidgetSettingsTabController? = null
    private val expandedState = HashMap<String, Boolean>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialSettings = SettingsStore.ensureLoaded(this).settings
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        rebuildUi(resolveAppPalette(this, initialSettings.themeMode, initialSettings.accentOption), initialSettings)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SettingsStore.stateFlow.collect { state ->
                    val s = state.settings
                    val nextPalette = resolveAppPalette(this@WidgetConfigActivity, s.themeMode, s.accentOption)
                    if (nextPalette != activePalette) {
                        rebuildUi(nextPalette, s)
                    } else {
                        settingsController?.bind(s)
                    }
                }
            }
        }
    }

    private fun rebuildUi(palette: AppPalette, settings: DashboardSettings) {
        activePalette = palette
        applySystemBarAppearance(this, palette.isDark)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.background)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(palette.background)
            minimumHeight = dp(56)
            addView(TextView(this@WidgetConfigActivity).apply {
                text = "Configure Widget"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setTextColor(palette.onBackground)
                typeface = mediumTypeface()
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(createPrimaryButton(this@WidgetConfigActivity, palette, "Done", onClick = ::confirmAndFinish))
        }

        val ctrl = WidgetSettingsTabController(
            context = this,
            palette = palette,
            onUpdateSettings = { block ->
                val appCtx = applicationContext
                val prev = SettingsStore.ensureLoaded(appCtx).settings
                SettingsStore.updateSettings(appCtx, block)
                val next = SettingsStore.stateFlow.value.settings
                DashboardWidgetUpdater.onSettingsUpdated(appCtx, prev, next)
            },
            expandedState = expandedState
        )
        settingsController = ctrl

        val contentHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(ctrl.root)
        }

        root.addView(topBar)
        root.addView(contentHost)
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topBar.setPadding(bars.left + dp(16), bars.top + dp(8), bars.right + dp(12), dp(8))
            contentHost.setPadding(bars.left, 0, bars.right, bars.bottom)
            insets
        }

        ctrl.bind(settings)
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
