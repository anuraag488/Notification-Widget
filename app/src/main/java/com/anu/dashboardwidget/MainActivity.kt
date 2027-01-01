package com.anu.dashboardwidget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.app.Activity
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.BackupManager
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.data.WeatherRepository
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardPersistedState
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.NotificationHistoryEntry
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.NotificationTextMatchMode
import com.anu.dashboardwidget.model.SnoozedNotificationEntry
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.ui.AppPalette
import com.anu.dashboardwidget.ui.HistoryTabController
import com.anu.dashboardwidget.ui.MATCH
import com.anu.dashboardwidget.ui.OverviewTabController
import com.anu.dashboardwidget.ui.RulesTabController
import com.anu.dashboardwidget.ui.WRAP
import com.anu.dashboardwidget.ui.WeatherAndCalendarTabController
import com.anu.dashboardwidget.ui.WidgetSettingsTabController
import com.anu.dashboardwidget.ui.applySystemBarAppearance
import com.anu.dashboardwidget.ui.box
import com.anu.dashboardwidget.ui.divider
import com.anu.dashboardwidget.ui.dp
import com.anu.dashboardwidget.ui.flp
import com.anu.dashboardwidget.ui.hBox
import com.anu.dashboardwidget.ui.icon
import com.anu.dashboardwidget.ui.llp
import com.anu.dashboardwidget.ui.mediumTypeface
import com.anu.dashboardwidget.ui.pad
import com.anu.dashboardwidget.ui.resolveAppPalette
import com.anu.dashboardwidget.ui.roundedDrawable
import com.anu.dashboardwidget.ui.text
import com.anu.dashboardwidget.ui.vBox
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.Dispatchers
import com.anu.dashboardwidget.data.HistoryAppIconCache
import com.anu.dashboardwidget.ui.dismissActiveDialogs
import com.anu.dashboardwidget.ui.enableNativeEdgeToEdge
import com.anu.dashboardwidget.ui.onWindowInsets
import com.anu.dashboardwidget.ui.visible
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainActivity : Activity() {

    private var selectedTab: Int = TAB_OVERVIEW
    private var isActivityForeground = false
    private var activePalette: AppPalette? = null
    private var persistedState = DashboardPersistedState()
    private var rawNotifications: List<ActiveNotificationItem> = emptyList()
    private var isNotifConnected = false
    private var historyEntries: List<NotificationHistoryEntry> = emptyList()
    private var snoozedEntries: List<SnoozedNotificationEntry> = emptyList()
    private var installedApps: List<InstalledAppEntry> = cachedInstalledApps.orEmpty()
    private var pendingSeedRule: NotificationRule? = null
    private val widgetSettingsExpanded = HashMap<String, Boolean>()

    private lateinit var topBar: FrameLayout
    private lateinit var topTitleTv: TextView
    private lateinit var contentHost: FrameLayout
    private lateinit var bottomNav: LinearLayout
    private val navItems = ArrayList<NavItemHolder>(5)

    private var overviewTab: OverviewTabController? = null
    private var weatherTab: WeatherAndCalendarTabController? = null
    private var widgetTab: WidgetSettingsTabController? = null
    private var rulesTab: RulesTabController? = null
    private var historyTab: HistoryTabController? = null

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var startedScope: CoroutineScope? = null

    private fun launchExportBackup() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, BackupManager.suggestedFileName())
        }
        @Suppress("DEPRECATION")
        runQuietly { startActivityForResult(intent, REQ_EXPORT_BACKUP) }
    }

    private fun launchRestoreBackup() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "*/*"))
        }
        @Suppress("DEPRECATION")
        runQuietly { startActivityForResult(intent, REQ_RESTORE_BACKUP) }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            REQ_PERM_CALENDAR -> {
                if (granted) {
                    DashboardWidgetUpdater.schedulePeriodicRefresh(applicationContext)
                    DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = false)
                } else {
                    showToast("Calendar permission denied")
                }
                renderCurrentState()
            }
            REQ_PERM_LOCATION -> {
                if (granted) {
                    DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = true)
                } else {
                    showToast("Location permission denied — you can set a manual city")
                }
                renderCurrentState()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val appCtx = applicationContext
        when (requestCode) {
            REQ_EXPORT_BACKUP -> AppCoroutineScopes.io.launch {
                val msg = BackupManager.exportToUri(appCtx, uri).fold(
                    { "Backup saved (${it.rulesCount} rules)" },
                    { "Backup failed: ${it.message ?: "unknown error"}" }
                )
                withContext(Dispatchers.Main) { Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show() }
            }
            REQ_RESTORE_BACKUP -> AppCoroutineScopes.io.launch {
                val msg = BackupManager.restoreFromUri(appCtx, uri).fold(
                    { "Restored settings & ${it.rulesCount} rules" },
                    { "Restore failed: ${it.message ?: "invalid backup file"}" }
                )
                withContext(Dispatchers.Main) { Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show() }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNativeEdgeToEdge(this)
        persistedState = SettingsStore.ensureLoaded(this)
        selectedTab = savedInstanceState?.getInt(STATE_TAB) ?: intent?.getIntExtra(EXTRA_TAB, TAB_OVERVIEW) ?: TAB_OVERVIEW

        rebuildChrome(resolveAppPalette(this, persistedState.settings.themeMode, persistedState.settings.accentOption))

        activityScope.launch {
            val hasWidgets = DashboardWidgetUpdater.hasActiveWidgets(applicationContext)
            if (hasWidgets || persistedState.settings.showWeatherSection) {
                DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = false, forceWidgetRedraw = hasWidgets, includeCalendar = hasWidgets)
            }
        }

    }

    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.putInt(STATE_TAB, selectedTab) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); selectTab(intent.getIntExtra(EXTRA_TAB, TAB_OVERVIEW)) }
    override fun onStart() {
        super.onStart()
        isActivityForeground = true
        updateRulesPreviewFlag()
        startedScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        startedScope = scope
        scope.launch { SettingsStore.stateFlow.collect { persistedState = it; onDataChanged() } }
        scope.launch { NotificationHub.notifications.collect { rawNotifications = it; if (selectedTab == TAB_RULES) renderCurrentState() } }
        scope.launch { NotificationHub.isConnected.collect { isNotifConnected = it; if (selectedTab == TAB_OVERVIEW) renderCurrentState() } }
        scope.launch { NotificationHistoryStore.entries.collect { historyEntries = it; if (selectedTab == TAB_HISTORY) renderCurrentState() } }
        scope.launch { NotificationSnoozeStore.entriesFlow.collect { snoozedEntries = it; if (selectedTab == TAB_HISTORY) renderCurrentState() } }
    }

    override fun onStop() {
        startedScope?.cancel()
        startedScope = null
        isActivityForeground = false
        updateRulesPreviewFlag()
        super.onStop()
    }

    override fun onDestroy() {
        dismissActiveDialogs(this)
        startedScope?.cancel()
        activityScope.cancel()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        NotificationSnoozeStore.pruneExpired(applicationContext)
        HistoryAppIconCache.clearUninstalledEntries()
        renderCurrentState()
    }

    private fun updateRulesPreviewFlag() = NotificationHub.setRulesPreviewActive(isActivityForeground && selectedTab == TAB_RULES)

    private fun ensureInstalledAppsLoaded() {
        if (installedApps.isNotEmpty()) return
        activityScope.launch {
            installedApps = withContext(Dispatchers.IO) { loadInstalledAppsCached(applicationContext) }
            if (selectedTab == TAB_RULES || selectedTab == TAB_WEATHER) renderCurrentState()
        }
    }

    private fun onDataChanged() {
        val next = resolveAppPalette(this, persistedState.settings.themeMode, persistedState.settings.accentOption)
        if (next != activePalette) rebuildChrome(next) else renderCurrentState()
    }

    private fun rebuildChrome(palette: AppPalette) {
        dismissActiveDialogs(this)
        activePalette = palette
        overviewTab = null; weatherTab = null; widgetTab = null; rulesTab = null; historyTab = null
        navItems.clear()

        lateinit var bottomDivider: View
        val root = vBox(ViewGroup.LayoutParams(MATCH, MATCH)) {
            setBackgroundColor(palette.background)
            topBar = box {
                setBackgroundColor(palette.background)
                topTitleTv = text("", sp = 20f, color = palette.onBackground, tf = mediumTypeface(), maxLines = 1, gravity = Gravity.CENTER_VERTICAL, lp = flp(MATCH, dp(56))) {
                    pad(16, 0)
                }
            }
            contentHost = box(llp(MATCH, 0, 1f))
            bottomDivider = divider(palette, 0)
            bottomNav = hBox {
                setBackgroundColor(palette.surfaceLow)
                listOf(
                    Triple(TAB_OVERVIEW, "Home", R.drawable.ic_widgets),
                    Triple(TAB_WEATHER, "Weather", R.drawable.ic_weather),
                    Triple(TAB_WIDGET, "Widget", R.drawable.ic_settings),
                    Triple(TAB_RULES, "Rules", R.drawable.ic_rule),
                    Triple(TAB_HISTORY, "History", R.drawable.ic_history)
                ).forEach { (id, lbl, res) ->
                    NavItemHolder(this@MainActivity, palette, id, lbl, res) { selectTab(id) }.also {
                        navItems.add(it); addView(it.root)
                    }
                }
            }
        }
        setContentView(root)
        applySystemBarAppearance(this, palette.isDark)
        root.onWindowInsets { bars, ime ->
            val imeVisible = ime.bottom > bars.bottom
            topBar.setPadding(bars.left, bars.top, bars.right, 0)
            contentHost.setPadding(bars.left, 0, bars.right, if (imeVisible) ime.bottom else 0)
            bottomDivider.visible = !imeVisible
            bottomNav.visible = !imeVisible
            bottomNav.setPadding(bars.left, dp(6), bars.right, bars.bottom + dp(6))
        }
        selectTab(selectedTab)
    }

    private fun selectTab(tab: Int) {
        selectedTab = tab.coerceIn(TAB_OVERVIEW, TAB_HISTORY)
        updateRulesPreviewFlag()
        if (selectedTab == TAB_RULES || selectedTab == TAB_WEATHER) ensureInstalledAppsLoaded()

        topTitleTv.text = when (selectedTab) {
            TAB_OVERVIEW -> "Dashboard Widget"
            TAB_WEATHER -> "Weather & Calendar"
            TAB_WIDGET -> "Widget & Notifications"
            TAB_RULES -> "Notification Rules"
            else -> "Notification History"
        }
        navItems.forEach { it.setSelected(it.tabId == selectedTab) }

        val palette = activePalette ?: return
        val activeView: View = when (selectedTab) {
            TAB_OVERVIEW -> (overviewTab ?: OverviewTabController(
                this, palette, ::requestPinWidget,
                onRefreshAll = {
                    NotificationHub.refresh()
                    DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = true)
                    showToast("Refreshing widget…")
                },
                onRequestNotificationAccess = { runQuietly { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } },
                onRequestCalendarPermission = { requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), REQ_PERM_CALENDAR) },
                onRequestLocationPermission = { requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_PERM_LOCATION) }
            ).also { overviewTab = it }).root

            TAB_WEATHER -> (weatherTab ?: WeatherAndCalendarTabController(
                this, palette,
                onUpdateSettings = { applySettingsUpdate(false, it) },
                onRefreshWeatherNow = { DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = true); showToast("Weather settings saved") }
            ).also { weatherTab = it }).root

            TAB_WIDGET -> (widgetTab ?: WidgetSettingsTabController(
                this, palette,
                onUpdateSettings = { applySettingsUpdate(true, it) },
                onOpenRules = { selectTab(TAB_RULES) },
                onExportBackup = { launchExportBackup() },
                onRestoreBackup = { launchRestoreBackup() },
                expandedState = widgetSettingsExpanded
            ).also { widgetTab = it }).root

            TAB_RULES -> (rulesTab ?: RulesTabController(
                this, palette,
                onSaveRule = { SettingsStore.upsertRule(applicationContext, it); onRulesMutated(); showToast("Saved rule '${it.name}'") },
                onToggleRule = { id, on -> SettingsStore.toggleRule(applicationContext, id, on); onRulesMutated() },
                onDeleteRule = { SettingsStore.deleteRule(applicationContext, it); onRulesMutated(); showToast("Rule deleted") }
            ).also { rulesTab = it }).root

            else -> (historyTab ?: HistoryTabController(
                this, palette,
                onCreateRuleFromEntry = { e ->
                    pendingSeedRule = NotificationRule(
                        id = UUID.randomUUID().toString(), name = "${e.appName} rule",
                        packageNames = listOf(e.packageName), appLabels = listOf(e.appName),
                        titleMatchMode = if (e.title.isNotBlank()) NotificationTextMatchMode.CONTAINS else NotificationTextMatchMode.IGNORE,
                        titlePattern = e.title.take(40), actionPinToTop = true
                    )
                    selectTab(TAB_RULES)
                },
                onDeleteEntry = { NotificationHistoryStore.deleteEntry(applicationContext, it) },
                onClearAllHistory = { NotificationHistoryStore.clearAll(applicationContext); showToast("Notification history cleared") },
                onRestoreSnoozed = { NotificationHub.unsnooze(applicationContext, it); showToast("Restoring notification…") },
                onShowToast = ::showToast
            ).also { historyTab = it }).root
        }

        if (contentHost.childCount != 1 || contentHost.getChildAt(0) !== activeView) {
            contentHost.removeAllViews()
            (activeView.parent as? ViewGroup)?.removeView(activeView)
            contentHost.addView(activeView)
        }
        renderCurrentState()
        if (selectedTab == TAB_RULES) pendingSeedRule?.let { pendingSeedRule = null; rulesTab?.openEditor(it) }
    }

    private fun renderCurrentState() {
        val s = persistedState.settings
        when (selectedTab) {
            TAB_OVERVIEW -> overviewTab?.bind(s, isNotifConnected || NotificationHub.hasNotificationAccess(this), CalendarRepository.hasCalendarPermission(this), WeatherRepository.hasLocationPermission(this), DashboardWidgetUpdater.getWidgetIds(this).size)
            TAB_WEATHER -> weatherTab?.bind(s, installedApps)
            TAB_WIDGET -> widgetTab?.bind(s)
            TAB_RULES -> rulesTab?.bind(persistedState.notificationRules, s.notificationRulesEnabled, installedApps, rawNotifications)
            TAB_HISTORY -> historyTab?.bind(historyEntries, snoozedEntries, s.notificationHistoryEnabled)
        }
    }

    private fun applySettingsUpdate(debounceWidgetRedraw: Boolean, block: DashboardSettings.() -> DashboardSettings) {
        SettingsStore.updateAndNotify(applicationContext, debounceWidgetRedraw = debounceWidgetRedraw, transform = block)
    }

    private fun onRulesMutated() {
        val appCtx = applicationContext
        DashboardWidgetUpdater.scheduleRuleWindowBoundary(appCtx)
        NotificationHub.refresh()
        DashboardWidgetUpdater.updateAllWidgets(appCtx, notifyListDataChanged = true)
    }

    private fun requestPinWidget() {
        val mgr = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, DashboardWidgetProvider::class.java)
        if (!mgr.isRequestPinAppWidgetSupported || !mgr.requestPinAppWidget(provider, null, null)) {
            showToast("Long-press your Home Screen → Widgets → Dashboard Widget")
        }
    }

    private fun showToast(msg: String) = Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()

    private class NavItemHolder(
        private val context: Context,
        private val palette: AppPalette,
        val tabId: Int,
        label: String,
        iconRes: Int,
        onClick: () -> Unit
    ) {
        private lateinit var pillBox: FrameLayout
        private lateinit var iconIv: ImageView
        private lateinit var labelTv: TextView
        val root: LinearLayout = context.vBox(context.llp(0, WRAP, 1f)) {
            gravity = Gravity.CENTER; pad(2, 4, 2, 2); isClickable = true; isFocusable = true
            pillBox = box(context.llp(context.dp(52), context.dp(28))) {
                iconIv = icon(iconRes, 20, lp = context.flp(context.dp(20), context.dp(20), Gravity.CENTER))
            }
            labelTv = text(label, sp = 11.5f, maxLines = 1, gravity = Gravity.CENTER, lp = context.llp(WRAP, WRAP, top = 3))
            setOnClickListener { onClick() }
        }

        fun setSelected(selected: Boolean) {
            pillBox.background = if (selected) roundedDrawable(context, palette.primaryContainer, 14f) else null
            iconIv.imageTintList = ColorStateList.valueOf(if (selected) palette.onPrimaryContainer else palette.onSurfaceVariant)
            labelTv.setTextColor(if (selected) palette.onSurface else palette.onSurfaceVariant)
            labelTv.typeface = if (selected) mediumTypeface() else Typeface.DEFAULT
        }
    }

    companion object {
        private const val STATE_TAB = "state_selected_tab"
        private const val REQ_PERM_CALENDAR = 1001
        private const val REQ_PERM_LOCATION = 1002
        private const val REQ_EXPORT_BACKUP = 1003
        private const val REQ_RESTORE_BACKUP = 1004
        @Volatile private var cachedInstalledApps: List<InstalledAppEntry>? = null

        fun clearInstalledAppsCache() { cachedInstalledApps = null }

        fun loadInstalledAppsCached(context: Context): List<InstalledAppEntry> {
            cachedInstalledApps?.let { return it }
            val appCtx = context.applicationContext
            val pm = appCtx.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
                else @Suppress("DEPRECATION") pm.queryIntentActivities(mainIntent, 0)
            }.getOrDefault(emptyList())
            val selfPkg = appCtx.packageName
            return resolved.mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName?.takeIf { it != selfPkg } ?: return@mapNotNull null
                InstalledAppEntry(pkg, ri.loadLabel(pm).toString().trim().ifEmpty { pkg })
            }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }.also { cachedInstalledApps = it }
        }

        const val EXTRA_TAB = "extra_tab"
        const val TAB_OVERVIEW = 0; const val TAB_WEATHER = 1; const val TAB_WIDGET = 2; const val TAB_RULES = 3; const val TAB_HISTORY = 4

        fun createTabIntent(context: Context, tab: Int): Intent =
            Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_TAB, tab)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
    }
}
