package com.anu.dashboardwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.WidgetProfile
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.ui.DashboardAppTheme
import com.anu.dashboardwidget.ui.WidgetProfileConfigScreen
import com.anu.dashboardwidget.ui.WidgetSettingsTabContent
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

class WidgetConfigActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var draftProfileState = mutableStateOf(WidgetProfile())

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

        val restoredProfile = savedInstanceState?.getString(STATE_DRAFT_PROFILE_JSON)
            ?.let { raw -> runCatching { AppJson.decodeFromString<WidgetProfile>(raw) }.getOrNull() }
        draftProfileState.value = restoredProfile ?: SettingsStore.profileFor(this, appWidgetId)

        setContent {
            val persisted by SettingsStore.stateFlow.collectAsStateWithLifecycle()
            val settings = persisted.settings
            val activeNotifications by NotificationHub.notifications.collectAsStateWithLifecycle()
            var draftProfile by draftProfileState
            var selectedTab by rememberSaveable { mutableIntStateOf(0) }
            var installedApps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }
            var installedAppsLoaded by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                installedApps = withContext(Dispatchers.IO) {
                    MainActivity.loadInstalledAppsCached(applicationContext)
                }
                installedAppsLoaded = true
            }

            val previewThemeMode = draftProfile.themeMode ?: settings.themeMode
            DashboardAppTheme(themeMode = previewThemeMode, accent = settings.accentOption) {
                val cs = MaterialTheme.colorScheme
                val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
                Scaffold(
                    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(
                                    text = "Configure Widget",
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = { finish() }) {
                                    Icon(
                                        painterResource(R.drawable.ic_arrow_back),
                                        contentDescription = "Back",
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            },
                            scrollBehavior = scrollBehavior,
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = cs.background,
                                scrolledContainerColor = cs.surfaceContainerLow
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
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(cs.surfaceContainerHigh)
                                .border(1.dp, cs.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf("This Widget", "Global Style").forEachIndexed { idx, label ->
                                val sel = selectedTab == idx
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 36.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (sel) cs.primary else Color.Transparent)
                                        .semantics {
                                            selected = sel
                                            role = Role.Tab
                                        }
                                        .clickable { selectedTab = idx }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (sel) cs.onPrimary else cs.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            if (selectedTab == 0) {
                                WidgetProfileConfigScreen(
                                    appWidgetId = appWidgetId,
                                    globalSettings = settings,
                                    profile = draftProfile,
                                    installedApps = installedApps,
                                    installedAppsLoaded = installedAppsLoaded,
                                    activeNotifications = activeNotifications,
                                    onChangeProfile = { draftProfile = it }
                                )
                            } else {
                                WidgetSettingsTabContent(
                                    settings = settings,
                                    onUpdateSettings = { block ->
                                        SettingsStore.updateAndNotify(applicationContext, transform = block)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        runCatching { AppJson.encodeToString(draftProfileState.value) }
            .getOrNull()
            ?.let { outState.putString(STATE_DRAFT_PROFILE_JSON, it) }
    }

    private fun confirmAndFinish() {
        val appCtx = applicationContext
        val committedDraft = draftProfileState.value
        val (prevProfile, nextProfile) = SettingsStore.updateWidgetProfile(appCtx, appWidgetId) {
            committedDraft
        }
        DashboardWidgetUpdater.onWidgetPresenceChanged(appCtx, hasWidgets = true)
        DashboardWidgetUpdater.onWidgetProfileUpdated(appCtx, appWidgetId, prevProfile, nextProfile)

        DashboardWidgetUpdater.schedulePeriodicRefresh(appCtx)
        DashboardWidgetUpdater.refreshWeatherAndCalendarAsync(
            context = appCtx,
            forceWeather = false,
            forceWidgetRedraw = false
        )
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        finish()
    }

    companion object {
        private const val STATE_DRAFT_PROFILE_JSON = "state_draft_profile_json"

        fun createIntent(context: Context, appWidgetId: Int): Intent =
            Intent(context, WidgetConfigActivity::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
    }
}
