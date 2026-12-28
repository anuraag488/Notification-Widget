package com.anu.dashboardwidget.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.model.NotificationHistoryEntry
import com.anu.dashboardwidget.model.SnoozedNotificationEntry

private enum class HistoryFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    DISMISSED("Dismissed"),
    SNOOZED("Snoozed")
}

@Composable
fun HistoryTabContent(
    entries: List<NotificationHistoryEntry>,
    snoozed: List<SnoozedNotificationEntry>,
    historyEnabled: Boolean,
    onCreateRuleFromEntry: (NotificationHistoryEntry) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onClearAllHistory: () -> Unit,
    onRestoreSnoozed: (String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val is24h = remember(context) { DateFormat.is24HourFormat(context) }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(HistoryFilter.ALL) }

    val filteredHistory = remember(entries, search, filter) {
        val q = search.trim()
        entries.filter { e ->
            val modeOk = when (filter) {
                HistoryFilter.ALL -> true
                HistoryFilter.ACTIVE -> !e.dismissed
                HistoryFilter.DISMISSED -> e.dismissed
                HistoryFilter.SNOOZED -> false
            }
            val queryOk = q.isEmpty() ||
                e.appName.contains(q, true) ||
                e.title.contains(q, true) ||
                e.text.contains(q, true)
            modeOk && queryOk
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (historyEnabled) "History (${entries.size})" else "History (Paused)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (entries.isNotEmpty() && filter != HistoryFilter.SNOOZED) {
                TextButton(onClick = onClearAllHistory) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(18.dp)) },
            placeholder = { Text("Search notifications, apps, OTPs…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HistoryFilter.entries.forEach { f ->
                val lbl = if (f == HistoryFilter.SNOOZED && snoozed.isNotEmpty()) "${f.label} (${snoozed.size})" else f.label
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(lbl) }
                )
            }
        }

        if (filter == HistoryFilter.SNOOZED) {
            if (snoozed.isEmpty()) {
                Text(
                    text = "No snoozed notifications",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 24.dp)
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(snoozed, key = { it.key }) { s ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${s.appName} • wakes ${CalendarRepository.formatLocalTime(s.wakeAtMillis, is24h)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(s.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (s.text.isNotBlank()) {
                                    Text(s.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            OutlinedButton(onClick = { onRestoreSnoozed(s.key) }) {
                                Text("Restore")
                            }
                        }
                    }
                }
            }
        } else if (filteredHistory.isEmpty()) {
            Text(
                text = if (entries.isEmpty()) "No notifications recorded yet" else "No matching entries",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 24.dp)
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filteredHistory, key = { it.id }) { entry ->
                    val otp = remember(entry.title, entry.text) {
                        NotificationRuleEngine.extractOtpCode(entry.title, entry.text)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${entry.appName} • ${CalendarRepository.formatLocalTime(entry.postTime, is24h)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (entry.dismissed) "Dismissed" else "Active",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (entry.dismissed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                            )
                        }
                        if (entry.title.isNotBlank()) {
                            Text(entry.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (entry.text.isNotBlank()) {
                            Text(entry.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        if (!entry.matchedRuleName.isNullOrBlank()) {
                            Text(
                                text = "Rule: ${entry.matchedRuleName} (${entry.matchedRuleActions.orEmpty()})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (otp != null) {
                                TextButton(onClick = {
                                    runQuietly {
                                        val cm = context.getSystemService(ClipboardManager::class.java)
                                        cm?.setPrimaryClip(ClipData.newPlainText("OTP", otp))
                                        onShowToast("Copied OTP $otp")
                                    }
                                }) { Text("Copy $otp") }
                            }
                            IconButton(onClick = {
                                runQuietly {
                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                    cm?.setPrimaryClip(ClipData.newPlainText("Notification", "${entry.title}\n${entry.text}".trim()))
                                    onShowToast("Copied text")
                                }
                            }, modifier = Modifier.size(32.dp)) {
                                Icon(painterResource(R.drawable.ic_copy), contentDescription = "Copy", modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onCreateRuleFromEntry(entry) }, modifier = Modifier.size(32.dp)) {
                                Icon(painterResource(R.drawable.ic_rule), contentDescription = "Create Rule", modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onDeleteEntry(entry.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(painterResource(R.drawable.ic_delete), contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}
