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
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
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
import com.anu.dashboardwidget.ui.OverviewTabController
import com.anu.dashboardwidget.ui.RulesTabController
import com.anu.dashboardwidget.ui.WeatherAndCalendarTabController
import com.anu.dashboardwidget.ui.WidgetSettingsTabController
import com.anu.dashboardwidget.ui.applySystemBarAppearance
import com.anu.dashboardwidget.ui.dp
import com.anu.dashboardwidget.ui.mediumTypeface
import com.anu.dashboardwidget.ui.resolveAppPalette
import com.anu.dashboardwidget.ui.roundedDrawable
import com.anu.dashboardwidget.ui.withAlpha
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainActivity : ComponentActivity() {

    private var selectedTab: Int = TAB_OVERVIEW
    private var isActivityForeground = false
    private var activePalette: AppPalette? = null
    private var persistedState: DashboardPersistedState = DashboardPersistedState()
    private var rawNotifications: List<ActiveNotificationItem> = emptyList()
    private var isNotifConnected: Boolean = false
    private var historyEntries: List<NotificationHistoryEntry> = emptyList()
    private var snoozedEntries: List<SnoozedNotificationEntry> = emptyList()
    private var installedApps: List<InstalledAppEntry> = cachedInstalledApps.orEmpty()
    private var pendingSeedRule: NotificationRule? = null

    private val widgetSettingsExpanded = HashMap<String, Boolean>()

    private lateinit var rootLayout: LinearLayout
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

    private val calendarPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            DashboardWidgetUpdater.schedulePeriodicRefresh(applicationContext)
            DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = false)
        } else {
            showToast("Calendar permission denied")
        }
        renderCurrentState()
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = true)
        } else {
            showToast("Location permission denied — you can set a manual city")
        }
        renderCurrentState()
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val appCtx = applicationContext
        AppCoroutineScopes.io.launch {
            val result = BackupManager.exportToUri(appCtx, uri)
            val msg = result.fold(
                onSuccess = { s -> "Backup saved (${s.rulesCount} rules)" },
                onFailure = { err -> "Backup failed: ${err.message ?: "unknown error"}" }
            )
            withContext(Dispatchers.Main) {
                Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val restoreBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val appCtx = applicationContext
        AppCoroutineScopes.io.launch {
            val result = BackupManager.restoreFromUri(appCtx, uri)
            val msg = result.fold(
                onSuccess = { s -> "Restored settings & ${s.rulesCount} rules" },
                onFailure = { err -> "Restore failed: ${err.message ?: "invalid backup file"}" }
            )
            withContext(Dispatchers.Main) {
                Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        persistedState = SettingsStore.ensureLoaded(this)
        selectedTab = savedInstanceState?.getInt(STATE_TAB)
            ?: intent?.getIntExtra(EXTRA_TAB, TAB_OVERVIEW)
            ?: TAB_OVERVIEW

        rebuildChrome(resolveAppPalette(this, persistedState.settings.themeMode, persistedState.settings.accentOption))

        lifecycleScope.launch {
            val hasWidgets = DashboardWidgetUpdater.hasActiveWidgets(applicationContext)
            if (hasWidgets || persistedState.settings.showWeatherSection) {
                DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(
                    context = applicationContext,
                    forceWeather = false,
                    forceWidgetRedraw = hasWidgets,
                    includeCalendar = hasWidgets
                )
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    SettingsStore.stateFlow.collect { state ->
                        persistedState = state
                        onDataChanged()
                    }
                }
                launch {
                    NotificationHub.notifications.collect { list ->
                        rawNotifications = list
                        if (selectedTab == TAB_RULES) renderCurrentState()
                    }
                }
                launch {
                    NotificationHub.isConnected.collect { connected ->
                        isNotifConnected = connected
                        if (selectedTab == TAB_OVERVIEW) renderCurrentState()
                    }
                }
                launch {
                    NotificationHistoryStore.entries.collect { list ->
                        historyEntries = list
                        if (selectedTab == TAB_HISTORY) renderCurrentState()
                    }
                }
                launch {
                    NotificationSnoozeStore.entriesFlow.collect { list ->
                        snoozedEntries = list
                        if (selectedTab == TAB_HISTORY) renderCurrentState()
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, selectedTab)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        selectTab(intent.getIntExtra(EXTRA_TAB, TAB_OVERVIEW))
    }

    override fun onStart() {
        super.onStart()
        isActivityForeground = true
        updateRulesPreviewFlag()
    }

    override fun onStop() {
        isActivityForeground = false
        updateRulesPreviewFlag()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        NotificationSnoozeStore.pruneExpired(applicationContext)
        renderCurrentState()
    }

    private fun updateRulesPreviewFlag() {
        NotificationHub.setRulesPreviewActive(isActivityForeground && selectedTab == TAB_RULES)
    }

    private fun ensureInstalledAppsLoaded() {
        if (installedApps.isNotEmpty()) return
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { loadInstalledAppsCached(applicationContext) }
            installedApps = loaded
            if (selectedTab == TAB_RULES || selectedTab == TAB_WEATHER) {
                renderCurrentState()
            }
        }
    }

    private fun onDataChanged() {
        val nextPalette = resolveAppPalette(this, persistedState.settings.themeMode, persistedState.settings.accentOption)
        if (nextPalette != activePalette) {
            rebuildChrome(nextPalette)
        } else {
            renderCurrentState()
        }
    }

    private fun rebuildChrome(palette: AppPalette) {
        activePalette = palette
        applySystemBarAppearance(this, palette.isDark)

        overviewTab = null
        weatherTab = null
        widgetTab = null
        rulesTab = null
        historyTab = null
        navItems.clear()

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.background)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        topTitleTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(palette.onBackground)
            typeface = mediumTypeface()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56)
            )
            setPadding(dp(16), 0, dp(16), 0)
        }
        topBar = FrameLayout(this).apply {
            setBackgroundColor(palette.background)
            addView(topTitleTv)
        }

        contentHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        bottomNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(palette.surfaceLow)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val tabs = listOf(
            Triple(TAB_OVERVIEW, "Home", R.drawable.ic_widgets),
            Triple(TAB_WEATHER, "Weather", R.drawable.ic_weather),
            Triple(TAB_WIDGET, "Widget", R.drawable.ic_settings),
            Triple(TAB_RULES, "Rules", R.drawable.ic_rule),
            Triple(TAB_HISTORY, "History", R.drawable.ic_history)
        )
        tabs.forEach { (tabId, label, iconRes) ->
            val holder = NavItemHolder(this, palette, tabId, label, iconRes) { selectTab(tabId) }
            navItems.add(holder)
            bottomNav.addView(holder.root)
        }

        rootLayout.addView(topBar)
        rootLayout.addView(contentHost)
        rootLayout.addView(View(this).apply {
            setBackgroundColor(withAlpha(palette.outlineVariant, 0.7f))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1))
        })
        rootLayout.addView(bottomNav)

        setContentView(rootLayout)

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topBar.setPadding(bars.left, bars.top, bars.right, 0)
            bottomNav.setPadding(bars.left, dp(6), bars.right, bars.bottom + dp(6))
            insets
        }

        selectTab(selectedTab)
    }

    private fun selectTab(tab: Int) {
        selectedTab = tab.coerceIn(TAB_OVERVIEW, TAB_HISTORY)
        updateRulesPreviewFlag()
        if (selectedTab == TAB_RULES || selectedTab == TAB_WEATHER) {
            ensureInstalledAppsLoaded()
        }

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
            TAB_OVERVIEW -> {
                val ctrl = overviewTab ?: OverviewTabController(
                    context = this,
                    palette = palette,
                    onPinWidget = ::requestPinWidget,
                    onRefreshAll = {
                        NotificationHub.refresh()
                        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = true)
                        showToast("Refreshing widget…")
                    },
                    onRequestNotificationAccess = {
                        runQuietly { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    },
                    onRequestCalendarPermission = {
                        calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                    },
                    onRequestLocationPermission = {
                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                ).also { overviewTab = it }
                ctrl.root
            }

            TAB_WEATHER -> {
                val ctrl = weatherTab ?: WeatherAndCalendarTabController(
                    context = this,
                    palette = palette,
                    onUpdateSettings = { block -> applySettingsUpdate(debounceWidgetRedraw = false, block = block) },
                    onRefreshWeatherNow = {
                        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = true)
                        showToast("Weather settings saved")
                    }
                ).also { weatherTab = it }
                ctrl.root
            }

            TAB_WIDGET -> {
                val ctrl = widgetTab ?: WidgetSettingsTabController(
                    context = this,
                    palette = palette,
                    onUpdateSettings = { block -> applySettingsUpdate(debounceWidgetRedraw = true, block = block) },
                    onOpenRules = { selectTab(TAB_RULES) },
                    onExportBackup = { exportBackupLauncher.launch(BackupManager.suggestedFileName()) },
                    onRestoreBackup = { restoreBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    expandedState = widgetSettingsExpanded
                ).also { widgetTab = it }
                ctrl.root
            }

            TAB_RULES -> {
                val ctrl = rulesTab ?: RulesTabController(
                    context = this,
                    palette = palette,
                    onSaveRule = { rule ->
                        SettingsStore.upsertRule(applicationContext, rule)
                        onRulesMutated()
                        showToast("Saved rule '${rule.name}'")
                    },
                    onToggleRule = { id, on ->
                        SettingsStore.toggleRule(applicationContext, id, on)
                        onRulesMutated()
                    },
                    onDeleteRule = { id ->
                        SettingsStore.deleteRule(applicationContext, id)
                        onRulesMutated()
                        showToast("Rule deleted")
                    }
                ).also { rulesTab = it }
                ctrl.root
            }

            else -> {
                val ctrl = historyTab ?: HistoryTabController(
                    context = this,
                    palette = palette,
                    onCreateRuleFromEntry = { entry ->
                        pendingSeedRule = NotificationRule(
                            id = UUID.randomUUID().toString(),
                            name = "${entry.appName} rule",
                            packageNames = listOf(entry.packageName),
                            appLabels = listOf(entry.appName),
                            titleMatchMode = if (entry.title.isNotBlank()) NotificationTextMatchMode.CONTAINS else NotificationTextMatchMode.IGNORE,
                            titlePattern = entry.title.take(40),
                            actionPinToTop = true
                        )
                        selectTab(TAB_RULES)
                    },
                    onDeleteEntry = { NotificationHistoryStore.deleteEntry(applicationContext, it) },
                    onClearAllHistory = {
                        NotificationHistoryStore.clearAll(applicationContext)
                        showToast("Notification history cleared")
                    },
                    onRestoreSnoozed = {
                        NotificationHub.unsnooze(applicationContext, it)
                        showToast("Restoring notification…")
                    },
                    onShowToast = ::showToast
                ).also { historyTab = it }
                ctrl.root
            }
        }

        if (contentHost.childCount != 1 || contentHost.getChildAt(0) !== activeView) {
            contentHost.removeAllViews()
            (activeView.parent as? ViewGroup)?.removeView(activeView)
            contentHost.addView(activeView)
        }

        renderCurrentState()

        if (selectedTab == TAB_RULES) {
            val seed = pendingSeedRule
            if (seed != null) {
                pendingSeedRule = null
                rulesTab?.openEditor(seed)
            }
        }
    }

    private fun renderCurrentState() {
        val settings = persistedState.settings
        when (selectedTab) {
            TAB_OVERVIEW -> overviewTab?.bind(
                settings = settings,
                hasNotificationAccess = isNotifConnected || NotificationHub.hasNotificationAccess(this),
                hasCalendarPermission = CalendarRepository.hasCalendarPermission(this),
                hasLocationPermission = WeatherRepository.hasLocationPermission(this),
                widgetCount = DashboardWidgetUpdater.getWidgetIds(this).size
            )
            TAB_WEATHER -> weatherTab?.bind(settings, installedApps)
            TAB_WIDGET -> widgetTab?.bind(settings)
            TAB_RULES -> rulesTab?.bind(
                rules = persistedState.notificationRules,
                rulesEnabled = settings.notificationRulesEnabled,
                apps = installedApps,
                activeNotifs = rawNotifications
            )
            TAB_HISTORY -> historyTab?.bind(
                newEntries = historyEntries,
                newSnoozed = snoozedEntries,
                enabled = settings.notificationHistoryEnabled
            )
        }
    }

    private fun applySettingsUpdate(
        debounceWidgetRedraw: Boolean,
        block: DashboardSettings.() -> DashboardSettings
    ) {
        val appCtx = applicationContext
        val prev = SettingsStore.ensureLoaded(appCtx).settings
        SettingsStore.updateSettings(appCtx, block)
        val next = SettingsStore.stateFlow.value.settings
        DashboardWidgetUpdater.onSettingsUpdated(appCtx, prev, next, debounceWidgetRedraw = debounceWidgetRedraw)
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
        if (mgr.isRequestPinAppWidgetSupported) {
            val ok = mgr.requestPinAppWidget(provider, null, null)
            if (!ok) showToast("Long-press your Home Screen → Widgets → Dashboard Widget")
        } else {
            showToast("Long-press your Home Screen → Widgets → Dashboard Widget")
        }
    }

    private fun showToast(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    private class NavItemHolder(
        private val context: Context,
        private val palette: AppPalette,
        val tabId: Int,
        label: String,
        iconRes: Int,
        onClick: () -> Unit
    ) {
        private val pillBox: FrameLayout
        private val iconIv: ImageView
        private val labelTv: TextView
        val root: LinearLayout

        init {
            iconIv = ImageView(context).apply {
                setImageResource(iconRes)
                layoutParams = FrameLayout.LayoutParams(context.dp(20), context.dp(20), Gravity.CENTER)
            }
            pillBox = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(context.dp(52), context.dp(28))
                addView(iconIv)
            }
            labelTv = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = context.dp(3) }
            }
            root = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(context.dp(2), context.dp(4), context.dp(2), context.dp(2))
                isClickable = true
                isFocusable = true
                addView(pillBox)
                addView(labelTv)
                setOnClickListener { onClick() }
            }
        }

        fun setSelected(selected: Boolean) {
            pillBox.background = if (selected) roundedDrawable(context, palette.primaryContainer, 14f) else null
            iconIv.imageTintList = ColorStateList.valueOf(
                if (selected) palette.onPrimaryContainer else palette.onSurfaceVariant
            )
            labelTv.setTextColor(if (selected) palette.onSurface else palette.onSurfaceVariant)
            labelTv.typeface = if (selected) mediumTypeface() else Typeface.DEFAULT
        }
    }

    companion object {
        private const val STATE_TAB = "state_selected_tab"

        @Volatile
        private var cachedInstalledApps: List<InstalledAppEntry>? = null

        fun clearInstalledAppsCache() {
            cachedInstalledApps = null
        }

        fun loadInstalledAppsCached(context: Context): List<InstalledAppEntry> {
            cachedInstalledApps?.let { return it }
            val appCtx = context.applicationContext
            val pm = appCtx.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(mainIntent, 0)
                }
            }.getOrDefault(emptyList())
            val selfPkg = appCtx.packageName
            val list = resolved
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == selfPkg) return@mapNotNull null
                    val label = ri.loadLabel(pm).toString().trim().ifEmpty { pkg }
                    InstalledAppEntry(pkg, label)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
            cachedInstalledApps = list
            return list
        }

        const val EXTRA_TAB = "extra_tab"
        const val TAB_OVERVIEW = 0
        const val TAB_WEATHER = 1
        const val TAB_WIDGET = 2
        const val TAB_RULES = 3
        const val TAB_HISTORY = 4

        fun createTabIntent(context: Context, tab: Int): Intent =
            Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_TAB, tab)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
    }
}
