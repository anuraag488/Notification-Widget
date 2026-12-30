package com.anu.dashboardwidget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.BackupManager
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.data.WeatherRepository
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.NotificationTextMatchMode
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.ui.DashboardAppTheme
import com.anu.dashboardwidget.ui.ForecastSheetContent
import com.anu.dashboardwidget.ui.HistoryTabContent
import com.anu.dashboardwidget.ui.OverviewTabContent
import com.anu.dashboardwidget.ui.RulesTabContent
import com.anu.dashboardwidget.ui.WeatherAndCalendarTabContent
import com.anu.dashboardwidget.ui.WidgetSettingsTabContent
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainActivity : ComponentActivity() {

    private var permissionTick by mutableIntStateOf(0)
    private var requestedTab by mutableIntStateOf(TAB_OVERVIEW)
    private var tabRequestNonce by mutableIntStateOf(0)
    private var isActivityForeground by mutableStateOf(false)

    private val calendarPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionTick++
        if (granted) {
            DashboardWidgetUpdater.schedulePeriodicRefresh(applicationContext)
            DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = false)
        } else {
            showToast("Calendar permission denied")
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionTick++
        if (granted) {
            DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = true)
        } else {
            showToast("Location permission denied — you can set a manual city")
        }
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val appCtx = applicationContext
        AppCoroutineScopes.io.launch {
            val result = BackupManager.exportToUri(appCtx, uri)
            val msg = result.fold(
                onSuccess = { s -> "Backup saved (${s.rulesCount} rules, ${s.historyCount} history)" },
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
                onSuccess = { s -> "Restored settings, ${s.rulesCount} rules & ${s.historyCount} history" },
                onFailure = { err -> "Restore failed: ${err.message ?: "invalid backup file"}" }
            )
            withContext(Dispatchers.Main) {
                Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedTab = intent?.getIntExtra(EXTRA_TAB, TAB_OVERVIEW) ?: TAB_OVERVIEW

        setContent {
            val persisted by SettingsStore.stateFlow.collectAsStateWithLifecycle()
            val settings = persisted.settings
            val rules = persisted.notificationRules
            val weatherState by DashboardSnapshotStore.weatherState.collectAsStateWithLifecycle()
            val rawNotifications by NotificationHub.notifications.collectAsStateWithLifecycle()
            val isNotifConnected by NotificationHub.isConnected.collectAsStateWithLifecycle()
            val historyEntries by NotificationHistoryStore.entries.collectAsStateWithLifecycle()
            val snoozedEntries by NotificationSnoozeStore.entriesFlow.collectAsStateWithLifecycle()

            var selectedTab by remember { mutableIntStateOf(requestedTab) }
            LaunchedEffect(tabRequestNonce, requestedTab) {
                selectedTab = requestedTab
            }

            var showForecastSheet by remember { mutableStateOf(false) }
            var ruleSeedFromHistory by remember { mutableStateOf<NotificationRule?>(null) }
            var installedApps by remember { mutableStateOf(cachedInstalledApps.orEmpty()) }

            LaunchedEffect(Unit) {
                val hasWidgets = DashboardWidgetUpdater.hasActiveWidgets(applicationContext)
                if (hasWidgets || settings.showWeatherSection) {
                    DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(
                        context = applicationContext,
                        forceWeather = false,
                        forceWidgetRedraw = hasWidgets,
                        includeCalendar = hasWidgets
                    )
                }
            }

            LaunchedEffect(selectedTab) {
                if (selectedTab == TAB_RULES && installedApps.isEmpty()) {
                    installedApps = withContext(Dispatchers.IO) { loadInstalledAppsCached(applicationContext) }
                }
            }

            DisposableEffect(selectedTab, isActivityForeground) {
                val active = isActivityForeground && selectedTab == TAB_RULES
                NotificationHub.setRulesPreviewActive(active)
                onDispose {
                    if (active) NotificationHub.setRulesPreviewActive(false)
                }
            }

            val currentWeatherSnapshot = remember(weatherState) {
                when (val ws = weatherState) {
                    is WeatherUiState.Loaded -> ws.snapshot
                    is WeatherUiState.Loading -> ws.previous
                    is WeatherUiState.Error -> ws.previous
                    WeatherUiState.Idle -> null
                }
            }

            val hasNotifAccess = remember(permissionTick, isNotifConnected) {
                isNotifConnected || NotificationHub.hasNotificationAccess(this)
            }
            val hasCalendarPerm = remember(permissionTick) { CalendarRepository.hasCalendarPermission(this) }
            val hasLocationPerm = remember(permissionTick) { WeatherRepository.hasLocationPermission(this) }
            val widgetCount = remember(permissionTick) { DashboardWidgetUpdater.getWidgetIds(this).size }

            DashboardAppTheme(themeMode = settings.themeMode, accent = settings.accentOption) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(
                                    text = when (selectedTab) {
                                        TAB_OVERVIEW -> "Dashboard Widget"
                                        TAB_WEATHER -> "Weather & Calendar"
                                        TAB_WIDGET -> "Widget & Notifications"
                                        TAB_RULES -> "Notification Rules"
                                        else -> "Notification History"
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        )
                    },
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            NavigationBarItem(
                                selected = selectedTab == TAB_OVERVIEW,
                                onClick = { selectedTab = TAB_OVERVIEW },
                                icon = { Icon(painterResource(R.drawable.ic_widgets), contentDescription = null, modifier = Modifier.size(20.dp)) },
                                label = { Text("Home", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == TAB_WEATHER,
                                onClick = { selectedTab = TAB_WEATHER },
                                icon = { Icon(painterResource(R.drawable.ic_weather), contentDescription = null, modifier = Modifier.size(20.dp)) },
                                label = { Text("Weather", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == TAB_WIDGET,
                                onClick = { selectedTab = TAB_WIDGET },
                                icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null, modifier = Modifier.size(20.dp)) },
                                label = { Text("Widget", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == TAB_RULES,
                                onClick = { selectedTab = TAB_RULES },
                                icon = { Icon(painterResource(R.drawable.ic_rule), contentDescription = null, modifier = Modifier.size(20.dp)) },
                                label = { Text("Rules", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == TAB_HISTORY,
                                onClick = { selectedTab = TAB_HISTORY },
                                icon = { Icon(painterResource(R.drawable.ic_history), contentDescription = null, modifier = Modifier.size(20.dp)) },
                                label = { Text("History", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        when (selectedTab) {
                            TAB_OVERVIEW -> OverviewTabContent(
                                settings = settings,
                                hasNotificationAccess = hasNotifAccess,
                                hasCalendarPermission = hasCalendarPerm,
                                hasLocationPermission = hasLocationPerm,
                                widgetCount = widgetCount,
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
                            )

                            TAB_WEATHER -> WeatherAndCalendarTabContent(
                                settings = settings,
                                hasWeatherSnapshot = currentWeatherSnapshot != null,
                                onUpdateSettings = { block -> applySettingsUpdate(debounceWidgetRedraw = false, block = block) },
                                onRefreshWeatherNow = {
                                    DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = true)
                                    showToast("Weather settings saved")
                                },
                                onOpenForecast = {
                                    if (currentWeatherSnapshot != null) showForecastSheet = true
                                }
                            )

                            TAB_WIDGET -> WidgetSettingsTabContent(
                                settings = settings,
                                onUpdateSettings = { block -> applySettingsUpdate(debounceWidgetRedraw = true, block = block) },
                                onOpenRules = { selectedTab = TAB_RULES },
                                onExportBackup = {
                                    exportBackupLauncher.launch(BackupManager.suggestedFileName())
                                },
                                onRestoreBackup = {
                                    restoreBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                }
                            )

                            TAB_RULES -> RulesTabContent(
                                rules = rules,
                                installedApps = installedApps,
                                activeNotifications = rawNotifications,
                                seedRule = ruleSeedFromHistory,
                                onConsumeSeedRule = { ruleSeedFromHistory = null },
                                onSaveRule = { rule ->
                                    SettingsStore.upsertRule(applicationContext, rule)
                                    DashboardWidgetUpdater.scheduleRuleWindowBoundary(applicationContext)
                                    NotificationHub.refresh()
                                    DashboardWidgetUpdater.updateAllWidgets(applicationContext, notifyListDataChanged = true)
                                    showToast("Saved rule '${rule.name}'")
                                },
                                onToggleRule = { id, on ->
                                    SettingsStore.toggleRule(applicationContext, id, on)
                                    DashboardWidgetUpdater.scheduleRuleWindowBoundary(applicationContext)
                                    NotificationHub.refresh()
                                    DashboardWidgetUpdater.updateAllWidgets(applicationContext, notifyListDataChanged = true)
                                },
                                onDeleteRule = { id ->
                                    SettingsStore.deleteRule(applicationContext, id)
                                    DashboardWidgetUpdater.scheduleRuleWindowBoundary(applicationContext)
                                    NotificationHub.refresh()
                                    DashboardWidgetUpdater.updateAllWidgets(applicationContext, notifyListDataChanged = true)
                                    showToast("Rule deleted")
                                }
                            )

                            TAB_HISTORY -> HistoryTabContent(
                                entries = historyEntries,
                                snoozed = snoozedEntries,
                                historyEnabled = settings.notificationHistoryEnabled,
                                onCreateRuleFromEntry = { entry ->
                                    ruleSeedFromHistory = NotificationRule(
                                        id = UUID.randomUUID().toString(),
                                        name = "${entry.appName} rule",
                                        packageNames = listOf(entry.packageName),
                                        appLabels = listOf(entry.appName),
                                        titleMatchMode = if (entry.title.isNotBlank()) NotificationTextMatchMode.CONTAINS else NotificationTextMatchMode.IGNORE,
                                        titlePattern = entry.title.take(40),
                                        actionPinToTop = true
                                    )
                                    selectedTab = TAB_RULES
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
                            )
                        }
                    }
                }

                if (showForecastSheet && currentWeatherSnapshot != null) {
                    ModalBottomSheet(
                        onDismissRequest = { showForecastSheet = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        ForecastSheetContent(
                            snapshot = currentWeatherSnapshot,
                            useFahrenheit = settings.useFahrenheit,
                            isLightSurface = when (settings.themeMode) {
                                WidgetThemeMode.LIGHT -> true
                                WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> false
                                WidgetThemeMode.SYSTEM -> !isSystemInDarkTheme()
                            },
                            onRefresh = {
                                DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(applicationContext, forceWeather = true)
                                showToast("Refreshing weather…")
                            },
                            onClose = { showForecastSheet = false }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedTab = intent.getIntExtra(EXTRA_TAB, TAB_OVERVIEW)
        tabRequestNonce++
    }

    override fun onStart() {
        super.onStart()
        isActivityForeground = true
    }

    override fun onStop() {
        isActivityForeground = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        permissionTick++
        NotificationSnoozeStore.pruneExpired(applicationContext)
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

    companion object {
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
