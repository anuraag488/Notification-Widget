package com.anu.dashboardwidget.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.model.DashboardDefaults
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
    historyLimit: Int,
    onToggleHistoryEnabled: (Boolean) -> Unit,
    onChangeHistoryLimit: (Int) -> Unit,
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
    var confirmClearAll by remember { mutableStateOf(false) }
    var compactMode by rememberSaveable { mutableStateOf(false) }
    val expandedIds = remember { mutableStateMapOf<String, Boolean>() }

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

    LaunchedEffect(filter) {
        if (filter == HistoryFilter.SNOOZED) {
            NotificationSnoozeStore.pruneExpired(context)
        }
    }

    val activeSnoozed = remember(snoozed, filter) {
        val now = System.currentTimeMillis()
        snoozed.filter { it.wakeAtMillis > now }
    }

    val filteredSnoozed = remember(activeSnoozed, search) {
        val q = search.trim()
        if (q.isEmpty()) activeSnoozed
        else activeSnoozed.filter { s ->
            s.appName.contains(q, true) ||
                s.title.contains(q, true) ||
                s.text.contains(q, true)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onToggleHistoryEnabled(!historyEnabled) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "Record Notification History",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (historyEnabled) "Saving up to $historyLimit recent notifications" else "Paused — new notifications won't be logged",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = historyEnabled, onCheckedChange = onToggleHistoryEnabled)
            }
            AnimatedVisibility(visible = historyEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    StepperSettingRow(
                        title = "Retention limit",
                        valueLabel = "$historyLimit",
                        onDecrement = {
                            onChangeHistoryLimit(
                                (historyLimit - 25).coerceAtLeast(DashboardDefaults.MIN_HISTORY_LIMIT)
                            )
                        },
                        onIncrement = {
                            onChangeHistoryLimit(
                                (historyLimit + 25).coerceAtMost(DashboardDefaults.MAX_HISTORY_LIMIT)
                            )
                        }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (historyEnabled) "History (${entries.size})" else "History (Paused)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(
                onClick = {
                    compactMode = !compactMode
                    expandedIds.clear()
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 34.dp)
            ) {
                Text(if (compactMode) "Full Text" else "Compact", maxLines = 1, softWrap = false)
            }
            if (entries.isNotEmpty() && filter != HistoryFilter.SNOOZED) {
                TextButton(
                    onClick = { confirmClearAll = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 34.dp)
                ) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = if (search.isNotEmpty()) {
                {
                    IconButton(onClick = { search = "" }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                null
            },
            placeholder = { Text("Search notifications, apps, OTPs…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HistoryFilter.entries.forEach { f ->
                val lbl = if (f == HistoryFilter.SNOOZED && activeSnoozed.isNotEmpty()) "${f.label} (${activeSnoozed.size})" else f.label
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(lbl) }
                )
            }
        }

        if (filter == HistoryFilter.SNOOZED) {
            if (filteredSnoozed.isEmpty()) {
                HistoryEmptyState(
                    iconRes = R.drawable.ic_snooze,
                    message = if (activeSnoozed.isEmpty()) "No snoozed notifications" else "No matching snoozed entries",
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredSnoozed, key = { it.key }) { s ->
                        val isExpanded = !compactMode || expandedIds[s.key] == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                .then(
                                    if (compactMode) {
                                        Modifier.clickable { expandedIds[s.key] = !(expandedIds[s.key] == true) }
                                    } else {
                                        Modifier
                                    }
                                )
                                .animateContentSize()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${s.appName} • wakes ${CalendarRepository.formatLocalTime(s.wakeAtMillis, is24h)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = s.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (s.text.isNotBlank()) {
                                    Text(
                                        text = s.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = if (isExpanded) Int.MAX_VALUE else 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onRestoreSnoozed(s.key) },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 36.dp)
                            ) {
                                Text("Restore")
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(12.dp)) }
                }
            }
        } else if (filteredHistory.isEmpty()) {
            HistoryEmptyState(
                iconRes = R.drawable.ic_history,
                message = if (entries.isEmpty()) "No notifications recorded yet" else "No matching entries",
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredHistory, key = { it.id }) { entry ->
                    val otp = remember(entry.title, entry.text) {
                        NotificationRuleEngine.extractOtpCode(entry.title, entry.text)
                    }
                    val isExpanded = !compactMode || expandedIds[entry.id] == true
                    var bodyOverflows by remember(entry.id, compactMode) { mutableStateOf(false) }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .then(
                                if (compactMode) {
                                    Modifier.clickable { expandedIds[entry.id] = !(expandedIds[entry.id] == true) }
                                } else {
                                    Modifier
                                }
                            )
                            .animateContentSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (entry.text.isNotBlank()) {
                            Text(
                                text = entry.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (isExpanded) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis,
                                onTextLayout = { layout ->
                                    if (!isExpanded) {
                                        bodyOverflows = layout.hasVisualOverflow
                                    }
                                }
                            )
                            if (compactMode && (bodyOverflows || expandedIds[entry.id] == true)) {
                                Text(
                                    text = if (isExpanded) "Show less" else "Show more",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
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
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (otp != null) {
                                TextButton(
                                    onClick = {
                                        runQuietly {
                                            val cm = context.getSystemService(ClipboardManager::class.java)
                                            cm?.setPrimaryClip(ClipData.newPlainText("OTP", otp))
                                            onShowToast("Copied OTP $otp")
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier.heightIn(min = 32.dp)
                                ) { Text("Copy $otp") }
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

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Clear notification history?") },
            text = { Text("This will permanently remove all ${entries.size} recorded notification entries.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearAll = false
                        onClearAllHistory()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun HistoryEmptyState(
    iconRes: Int,
    message: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
