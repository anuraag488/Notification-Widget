package com.anu.dashboardwidget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.app.Activity
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.ui.AppPalette
import com.anu.dashboardwidget.ui.MATCH
import com.anu.dashboardwidget.ui.WRAP
import com.anu.dashboardwidget.ui.WidgetSettingsTabController
import com.anu.dashboardwidget.ui.add
import com.anu.dashboardwidget.ui.applySystemBarAppearance
import com.anu.dashboardwidget.ui.box
import com.anu.dashboardwidget.ui.createPrimaryButton
import com.anu.dashboardwidget.ui.dp
import com.anu.dashboardwidget.ui.hBox
import com.anu.dashboardwidget.ui.llp
import com.anu.dashboardwidget.ui.mediumTypeface
import com.anu.dashboardwidget.ui.resolveAppPalette
import com.anu.dashboardwidget.ui.text
import com.anu.dashboardwidget.ui.vBox
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import com.anu.dashboardwidget.ui.dismissActiveDialogs
import com.anu.dashboardwidget.ui.enableNativeEdgeToEdge
import com.anu.dashboardwidget.ui.onWindowInsets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WidgetConfigActivity : Activity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var activePalette: AppPalette? = null
    private var settingsController: WidgetSettingsTabController? = null
    private val expandedState = HashMap<String, Boolean>()
    private var startedScope: CoroutineScope? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNativeEdgeToEdge(this)
        val initial = SettingsStore.ensureLoaded(this).settings
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        rebuildUi(resolveAppPalette(this, initial.themeMode, initial.accentOption), initial)

    }

    override fun onStart() {
        super.onStart()
        startedScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        startedScope = scope
        scope.launch {
            SettingsStore.stateFlow.collect { state ->
                val s = state.settings
                val next = resolveAppPalette(this@WidgetConfigActivity, s.themeMode, s.accentOption)
                if (next != activePalette) rebuildUi(next, s) else settingsController?.bind(s)
            }
        }
    }

    override fun onStop() {
        startedScope?.cancel()
        startedScope = null
        super.onStop()
    }

    override fun onDestroy() {
        dismissActiveDialogs(this)
        startedScope?.cancel()
        super.onDestroy()
    }

    private fun rebuildUi(palette: AppPalette, settings: DashboardSettings) {
        dismissActiveDialogs(this)
        activePalette = palette

        val ctrl = WidgetSettingsTabController(
            context = this, palette = palette,
            onUpdateSettings = { block -> SettingsStore.updateAndNotify(applicationContext, transform = block) },
            expandedState = expandedState
        ).also { settingsController = it }

        lateinit var topBar: LinearLayout
        lateinit var contentHost: FrameLayout
        val root = vBox(ViewGroup.LayoutParams(MATCH, MATCH)) {
            setBackgroundColor(palette.background)
            topBar = hBox {
                setBackgroundColor(palette.background); minimumHeight = dp(56)
                text("Configure Widget", sp = 20f, color = palette.onBackground, tf = mediumTypeface(), lp = llp(0, WRAP, 1f))
                add(createPrimaryButton(this@WidgetConfigActivity, palette, "Done", onClick = ::confirmAndFinish))
            }
            contentHost = box(llp(MATCH, 0, 1f)) { addView(ctrl.root) }
        }
        setContentView(root)
        applySystemBarAppearance(this, palette.isDark)
        root.onWindowInsets { bars, ime ->
            topBar.setPadding(bars.left + dp(16), bars.top + dp(8), bars.right + dp(12), dp(8))
            contentHost.setPadding(bars.left, 0, bars.right, maxOf(bars.bottom, ime.bottom))
        }
        ctrl.bind(settings)
    }

    private fun confirmAndFinish() {
        val appCtx = applicationContext
        DashboardWidgetUpdater.onWidgetPresenceChanged(appCtx, hasWidgets = true)
        val mgr = AppWidgetManager.getInstance(appCtx)
        val allIds = (DashboardWidgetUpdater.getWidgetIds(appCtx).toList() + appWidgetId).distinct().toIntArray()
        allIds.forEach { DashboardWidgetProvider.updateSingleWidget(appCtx, mgr, it) }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION") mgr.notifyAppWidgetViewDataChanged(allIds, R.id.widget_notifications_list)
        }
        DashboardWidgetUpdater.schedulePeriodicRefresh(appCtx)
        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(appCtx, forceWeather = false)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        finish()
    }
}
