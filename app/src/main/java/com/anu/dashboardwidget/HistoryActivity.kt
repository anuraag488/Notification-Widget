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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anu.dashboardwidget.data.AppIconCacheStore
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.NotificationTextMatchMode
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.ui.DashboardAppTheme
import com.anu.dashboardwidget.ui.HistoryTabContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class HistoryActivity : ComponentActivity() {

    private var iconRefreshTick by mutableIntStateOf(0)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SettingsStore.ensureLoaded(this)

        setContent {
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    NotificationHistoryStore.ensureLoaded(applicationContext)
                    NotificationSnoozeStore.ensureLoaded(applicationContext)
                }
            }
            val persisted by SettingsStore.stateFlow.collectAsStateWithLifecycle()
            val settings = persisted.settings
            val historyEntries by NotificationHistoryStore.entries.collectAsStateWithLifecycle()
            val snoozedEntries by NotificationSnoozeStore.entriesFlow.collectAsStateWithLifecycle()

            DashboardAppTheme(themeMode = settings.themeMode, accent = settings.accentOption) {
                val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
                Scaffold(
                    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                    topBar = {
                        TopAppBar(
                            scrollBehavior = scrollBehavior,
                            title = {
                                Text(
                                    text = "Notification History",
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
                        HistoryTabContent(
                            entries = historyEntries,
                            snoozed = snoozedEntries,
                            historyEnabled = settings.notificationHistoryEnabled,
                            iconRefreshTick = iconRefreshTick,
                            onCreateRuleFromEntry = { entry ->
                                val seed = NotificationRule(
                                    id = UUID.randomUUID().toString(),
                                    name = "${entry.appName} rule",
                                    packageNames = listOf(entry.packageName),
                                    appLabels = listOf(entry.appName),
                                    titleMatchMode = if (entry.title.isNotBlank()) NotificationTextMatchMode.CONTAINS else NotificationTextMatchMode.IGNORE,
                                    titlePattern = entry.title.take(40),
                                    actionPinToTop = true
                                )
                                startActivity(RulesActivity.createIntent(this@HistoryActivity, seed))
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
        }
    }

    override fun onRestart() {
        super.onRestart()
        AppIconCacheStore.clearMemoryCache()
        iconRefreshTick++
    }

    override fun onResume() {
        super.onResume()
        NotificationSnoozeStore.pruneExpired(applicationContext)
    }

    private fun showToast(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {
        fun createIntent(context: Context): Intent =
            Intent(context, HistoryActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
    }
}
