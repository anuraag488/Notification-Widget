package com.anu.dashboardwidget.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.AppIconCacheStore
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.HistoryAppIconState
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.model.NotificationHistoryEntry
import com.anu.dashboardwidget.model.SnoozedNotificationEntry
import com.anu.dashboardwidget.widget.WidgetTextStyler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class HistoryFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    DISMISSED("Dismissed"),
    SNOOZED("Snoozed")
}

private val UninstalledDesaturateFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply { setToSaturation(0.25f) }
)

@Composable
private fun rememberHistoryAppIcon(
    packageName: String,
    refreshTick: Int
): HistoryAppIconState? {
    val context = LocalContext.current
    var state by remember(packageName) { mutableStateOf(AppIconCacheStore.peekMemory(packageName)) }
    LaunchedEffect(packageName, refreshTick) {
        val loaded = withContext(Dispatchers.IO) {
            AppIconCacheStore.loadForHistory(context, packageName)
        }
        state = loaded
    }
    return state
}

@Composable
private fun HistoryAppIconBadge(
    iconState: HistoryAppIconState?,
    appName: String,
    sizeDp: Int = 24
) {
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val shape = RoundedCornerShape((sizeDp * 0.28f).dp)
    val imageBitmap = remember(iconState?.bitmap) {
        iconState?.bitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val isUninstalled = iconState?.isInstalled == false

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = if (isUninstalled) UninstalledDesaturateFilter else null,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(shape)
                .alpha(if (isUninstalled) 0.78f else 1f)
                .then(
                    if (isUninstalled) {
                        Modifier.border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), shape)
                    } else {
                        Modifier
                    }
                )
        )
    } else {
        val fallbackColor = remember(appName, isLight) {
            Color(WidgetTextStyler.senderColorForName(appName.ifBlank { "App" }, isLight))
        }
        val initial = appName.trim().firstOrNull()?.uppercaseChar()?.toString().orEmpty()
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(shape)
                .background(
                    if (isUninstalled) MaterialTheme.colorScheme.surfaceContainerHighest
                    else fallbackColor.copy(alpha = 0.20f)
                )
                .border(
                    0.75.dp,
                    if (isUninstalled) MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    else fallbackColor.copy(alpha = 0.35f),
                    shape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (initial.isNotEmpty()) {
                Text(
                    text = initial,
                    fontSize = (sizeDp * 0.48f).coerceIn(10f, 15f).sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isUninstalled) MaterialTheme.colorScheme.onSurfaceVariant else fallbackColor,
                    maxLines = 1
                )
            } else {
                Icon(
                    painterResource(R.drawable.ic_notifications),
                    contentDescription = null,
                    tint = if (isUninstalled) MaterialTheme.colorScheme.onSurfaceVariant else fallbackColor,
                    modifier = Modifier.size((sizeDp * 0.58f).dp)
                )
            }
        }
    }
}

@Composable
private fun UninstalledTag() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(999.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Uninstalled",
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun HistoryTabContent(
    entries: List<NotificationHistoryEntry>,
    snoozed: List<SnoozedNotificationEntry>,
    historyEnabled: Boolean,
    iconRefreshTick: Int = 0,
    onCreateRuleFromEntry: (NotificationHistoryEntry) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onClearAllHistory: () -> Unit,
    onRestoreSnoozed: (String) -> Unit,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val is24h = remember(context, iconRefreshTick) { DateFormat.is24HourFormat(context) }
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(HistoryFilter.ALL) }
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

    val activeSnoozed = remember(snoozed, filter, iconRefreshTick) {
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
            shape = RoundedCornerShape(14.dp),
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
                        val iconState = rememberHistoryAppIcon(s.packageName, iconRefreshTick)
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
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HistoryAppIconBadge(iconState = iconState, appName = s.appName, sizeDp = 30)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${s.appName} • wakes ${CalendarRepository.formatLocalTime(s.wakeAtMillis, is24h)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (iconState?.isInstalled == false) {
                                        UninstalledTag()
                                    }
                                }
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
                    val iconState = rememberHistoryAppIcon(entry.packageName, iconRefreshTick)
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
                            HistoryAppIconBadge(iconState = iconState, appName = entry.appName, sizeDp = 24)
                            Text(
                                text = "${entry.appName} • ${CalendarRepository.formatLocalTime(entry.postTime, is24h)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (iconState?.isInstalled == false) {
                                UninstalledTag()
                            }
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
                                            val clip = ClipData.newPlainText("OTP", otp).apply {
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                    description.extras = PersistableBundle().apply {
                                                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                                    }
                                                }
                                            }
                                            cm?.setPrimaryClip(clip)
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
                            IconButton(onClick = {
                                expandedIds.remove(entry.id)
                                onDeleteEntry(entry.id)
                            }, modifier = Modifier.size(32.dp)) {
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
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Clear notification history?") },
            text = { Text("This will permanently remove all ${entries.size} recorded notification entries.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearAll = false
                        expandedIds.clear()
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
