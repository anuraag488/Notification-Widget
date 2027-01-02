package com.anu.dashboardwidget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.ui.DashboardAppTheme
import com.anu.dashboardwidget.ui.RulesTabContent
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

class RulesActivity : ComponentActivity() {

    private var isActivityForeground by mutableStateOf(false)
    private var incomingSeedRule by mutableStateOf<NotificationRule?>(null)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SettingsStore.ensureLoaded(this)
        readSeedFromIntent(intent)

        setContent {
            val persisted by SettingsStore.stateFlow.collectAsStateWithLifecycle()
            val settings = persisted.settings
            val rules = persisted.notificationRules
            val rawNotifications by NotificationHub.notifications.collectAsStateWithLifecycle()
            var installedApps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }

            LaunchedEffect(Unit) {
                installedApps = withContext(Dispatchers.IO) {
                    MainActivity.loadInstalledAppsCached(applicationContext)
                }
            }

            DisposableEffect(isActivityForeground) {
                val active = isActivityForeground
                NotificationHub.setRulesPreviewActive(active)
                onDispose {
                    if (active) NotificationHub.setRulesPreviewActive(false)
                }
            }

            DashboardAppTheme(themeMode = settings.themeMode, accent = settings.accentOption) {
                val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
                Scaffold(
                    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                    topBar = {
                        TopAppBar(
                            scrollBehavior = scrollBehavior,
                            title = {
                                Text(
                                    text = "Notification Rules",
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
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        )
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        RulesTabContent(
                            rules = rules,
                            rulesEnabled = settings.notificationRulesEnabled,
                            installedApps = installedApps,
                            activeNotifications = rawNotifications,
                            seedRule = incomingSeedRule,
                            onConsumeSeedRule = { incomingSeedRule = null },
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
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readSeedFromIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        isActivityForeground = true
    }

    override fun onStop() {
        isActivityForeground = false
        super.onStop()
    }

    private fun readSeedFromIntent(intent: Intent?) {
        val raw = intent?.getStringExtra(EXTRA_SEED_RULE_JSON) ?: return
        runCatching { AppJson.decodeFromString<NotificationRule>(raw) }
            .getOrNull()
            ?.let { incomingSeedRule = it }
    }

    private fun onRulesMutated() {
        val appCtx = applicationContext
        DashboardWidgetUpdater.scheduleRuleWindowBoundary(appCtx)
        NotificationHub.refresh()
        DashboardWidgetUpdater.updateAllWidgets(appCtx, notifyListDataChanged = true)
    }

    private fun showToast(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val EXTRA_SEED_RULE_JSON = "extra_seed_rule_json"

        fun createIntent(context: Context, seedRule: NotificationRule? = null): Intent =
            Intent(context, RulesActivity::class.java).apply {
                if (seedRule != null) {
                    putExtra(EXTRA_SEED_RULE_JSON, AppJson.encodeToString(seedRule))
                }
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
    }
}
