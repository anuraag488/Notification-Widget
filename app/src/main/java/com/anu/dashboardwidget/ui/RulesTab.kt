package com.anu.dashboardwidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.service.NotificationContentExtractor
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.NotificationCategoryFilter
import com.anu.dashboardwidget.model.NotificationFlagFilter
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.NotificationTextMatchMode
import java.util.Locale
import java.util.UUID

@Composable
fun RulesTabContent(
    rules: List<NotificationRule>,
    rulesEnabled: Boolean = true,
    installedApps: List<InstalledAppEntry>,
    activeNotifications: List<ActiveNotificationItem>,
    seedRule: NotificationRule?,
    onConsumeSeedRule: () -> Unit,
    onSaveRule: (NotificationRule) -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit
) {
    var editingRule by remember { mutableStateOf<NotificationRule?>(null) }
    var pendingDeleteRule by remember { mutableStateOf<NotificationRule?>(null) }

    LaunchedEffect(seedRule) {
        if (seedRule != null) {
            editingRule = seedRule
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (rules.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painterResource(R.drawable.ic_rule),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text("No notification rules yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Hide noisy apps from the widget, pin VIP chats, highlight alerts, copy OTPs, or auto-snooze/dismiss notifications.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { editingRule = NotificationRule(id = UUID.randomUUID().toString(), name = "") },
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Create Rule", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            editingRule = NotificationRule(
                                id = UUID.randomUUID().toString(),
                                name = "Hide Apps",
                                actionHideFromWidget = true
                            )
                        },
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Text("Hide App", maxLines = 1, softWrap = false)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!rulesEnabled) {
                    item(key = "__rules_paused__") {
                        Text(
                            text = "Notification rules are paused — enable them in Widget → Rules & History.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
                items(rules, key = { it.id }) { rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .clickable { editingRule = rule }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .alpha(if (rulesEnabled && rule.enabled) 1f else 0.5f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (rule.actionHighlight) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(rule.highlightColorArgb))
                                    )
                                }
                                Text(
                                    text = rule.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val scopeDesc = buildList {
                                if (rule.effectiveAppLabels.isNotEmpty()) add(rule.effectiveAppLabels.take(2).joinToString(", "))
                                if (rule.categoryFilter != NotificationCategoryFilter.ANY) add(rule.categoryFilter.label)
                                if (rule.titlePattern.isNotBlank()) add("Title: ${rule.titlePattern}")
                                if (rule.textPattern.isNotBlank()) add("Text: ${rule.textPattern}")
                                if (rule.timeWindowEnabled) {
                                    add("${DashboardDefaults.formatMinuteOfDay(rule.startMinuteOfDay)}–${DashboardDefaults.formatMinuteOfDay(rule.endMinuteOfDay)}")
                                }
                            }.joinToString(" • ").ifEmpty { "All notifications" }
                            Text(
                                text = scopeDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = rule.actionSummary(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(checked = rule.enabled, onCheckedChange = { onToggleRule(rule.id, it) })
                        IconButton(onClick = { pendingDeleteRule = rule }, modifier = Modifier.size(36.dp)) {
                            Icon(painterResource(R.drawable.ic_delete), contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }

            FloatingActionButton(
                onClick = { editingRule = NotificationRule(id = UUID.randomUUID().toString(), name = "") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = "Add Rule")
            }
        }
    }

    editingRule?.let { initial ->
        RuleEditorDialog(
            initial = initial,
            installedApps = installedApps,
            activeNotifications = activeNotifications,
            onDismiss = {
                editingRule = null
                if (seedRule != null) onConsumeSeedRule()
            },
            onSave = { saved ->
                onSaveRule(saved)
                editingRule = null
                if (seedRule != null) onConsumeSeedRule()
            }
        )
    }

    pendingDeleteRule?.let { toDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRule = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Delete rule?") },
            text = { Text("Remove \"${toDelete.name}\"? This action cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteRule = null
                        onDeleteRule(toDelete.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRule = null }) { Text("Cancel") }
            }
        )
    }
}

private const val MAX_RULE_REGEX_LENGTH = 256

private fun regexValidationError(mode: NotificationTextMatchMode, pattern: String): String? {
    if (mode != NotificationTextMatchMode.REGEX) return null
    val trimmed = pattern.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.length > MAX_RULE_REGEX_LENGTH) return "Pattern too long (max $MAX_RULE_REGEX_LENGTH chars)"
    return if (runCatching { Regex(trimmed, RegexOption.IGNORE_CASE) }.isSuccess) null else "Invalid regular expression"
}

@Composable
private fun RuleEditorDialog(
    initial: NotificationRule,
    installedApps: List<InstalledAppEntry>,
    activeNotifications: List<ActiveNotificationItem>,
    onDismiss: () -> Unit,
    onSave: (NotificationRule) -> Unit
) {
    var draft by remember(initial.id) { mutableStateOf(initial) }
    var showAppPicker by remember { mutableStateOf(false) }

    val titleRegexError = remember(draft.titleMatchMode, draft.titlePattern) {
        regexValidationError(draft.titleMatchMode, draft.titlePattern)
    }
    val textRegexError = remember(draft.textMatchMode, draft.textPattern) {
        regexValidationError(draft.textMatchMode, draft.textPattern)
    }
    val titleRegexValid = titleRegexError == null
    val textRegexValid = textRegexError == null

    val liveMatches = remember(draft, activeNotifications) {
        val probe = draft.copy(enabled = true)
        activeNotifications.count {
            val matchText = NotificationContentExtractor.extractRuleMatchText(it.messages, it.text)
            NotificationRuleEngine.matches(
                rule = probe,
                packageName = it.packageName,
                title = it.title,
                text = matchText,
                isOngoing = it.isOngoing,
                isMedia = it.isMedia,
                category = it.category
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = { Text(if (initial.name.isBlank()) "Create Notification Rule" else "Edit Rule") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { draft = draft.copy(name = it) },
                    label = { Text("Rule name") },
                    placeholder = { Text("e.g. Auto-copy Bank OTPs") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (draft.effectiveAppLabels.isEmpty()) "Apps: Any app"
                        else "Apps: ${draft.effectiveAppLabels.take(2).joinToString(", ")}${if (draft.effectiveAppLabels.size > 2) " +${draft.effectiveAppLabels.size - 2}" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { showAppPicker = true },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 36.dp)
                    ) {
                        Text("Pick Apps")
                    }
                }

                Text("Title match", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NotificationTextMatchMode.entries.forEach { m ->
                        FilterChip(
                            selected = draft.titleMatchMode == m,
                            onClick = { draft = draft.copy(titleMatchMode = m) },
                            label = { Text(m.label) }
                        )
                    }
                }
                if (draft.titleMatchMode != NotificationTextMatchMode.IGNORE) {
                    OutlinedTextField(
                        value = draft.titlePattern,
                        onValueChange = { draft = draft.copy(titlePattern = it) },
                        label = { Text("Title pattern") },
                        isError = !titleRegexValid,
                        supportingText = titleRegexError?.let { err -> { Text(err) } },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text("Body match", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NotificationTextMatchMode.entries.forEach { m ->
                        FilterChip(
                            selected = draft.textMatchMode == m,
                            onClick = { draft = draft.copy(textMatchMode = m) },
                            label = { Text(m.label) }
                        )
                    }
                }
                if (draft.textMatchMode != NotificationTextMatchMode.IGNORE) {
                    OutlinedTextField(
                        value = draft.textPattern,
                        onValueChange = { draft = draft.copy(textPattern = it) },
                        label = { Text("Body pattern") },
                        isError = !textRegexValid,
                        supportingText = textRegexError?.let { err -> { Text(err) } },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text("Notification type", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NotificationFlagFilter.entries.forEach { f ->
                        FilterChip(
                            selected = draft.flagFilter == f,
                            onClick = { draft = draft.copy(flagFilter = f) },
                            label = { Text(f.label) }
                        )
                    }
                }

                Text("Category", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NotificationCategoryFilter.entries.forEach { cat ->
                        FilterChip(
                            selected = draft.categoryFilter == cat,
                            onClick = { draft = draft.copy(categoryFilter = cat) },
                            label = { Text(cat.label) }
                        )
                    }
                }

                ToggleSettingRow("Restrict to time window", draft.timeWindowEnabled) {
                    draft = draft.copy(timeWindowEnabled = it)
                }
                if (draft.timeWindowEnabled) {
                    StepperSettingRow(
                        title = "Start time",
                        valueLabel = DashboardDefaults.formatMinuteOfDay(draft.startMinuteOfDay),
                        onDecrement = { draft = draft.copy(startMinuteOfDay = (draft.startMinuteOfDay - 30 + 1440) % 1440) },
                        onIncrement = { draft = draft.copy(startMinuteOfDay = (draft.startMinuteOfDay + 30) % 1440) }
                    )
                    StepperSettingRow(
                        title = "End time",
                        valueLabel = DashboardDefaults.formatMinuteOfDay(draft.endMinuteOfDay),
                        onDecrement = { draft = draft.copy(endMinuteOfDay = (draft.endMinuteOfDay - 30 + 1440) % 1440) },
                        onIncrement = { draft = draft.copy(endMinuteOfDay = (draft.endMinuteOfDay + 30) % 1440) }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                Text("Actions", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)

                ToggleSettingRow(
                    title = "Hide from widget",
                    checked = draft.actionHideFromWidget,
                    subtitle = "Exclude matching apps or alerts from the widget (keeps them in status bar & History)"
                ) { on ->
                    draft = draft.copy(
                        actionHideFromWidget = on,
                        actionIncludeInWidget = if (on) false else draft.actionIncludeInWidget,
                        actionPinToTop = if (on) false else draft.actionPinToTop,
                        actionHighlight = if (on) false else draft.actionHighlight
                    )
                }
                ToggleSettingRow(
                    title = "Force show (even if ongoing)",
                    checked = draft.actionIncludeInWidget
                ) { on ->
                    draft = draft.copy(
                        actionIncludeInWidget = on,
                        actionHideFromWidget = if (on) false else draft.actionHideFromWidget
                    )
                }
                ToggleSettingRow("Pin to top of widget", draft.actionPinToTop) { on ->
                    draft = draft.copy(
                        actionPinToTop = on,
                        actionHideFromWidget = if (on) false else draft.actionHideFromWidget
                    )
                }
                ToggleSettingRow("Highlight with accent border", draft.actionHighlight) { on ->
                    draft = draft.copy(
                        actionHighlight = on,
                        actionHideFromWidget = if (on) false else draft.actionHideFromWidget
                    )
                }
                if (draft.actionHighlight) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DashboardDefaults.HIGHLIGHT_PRESET_COLORS.forEach { c ->
                            val sel = draft.highlightColorArgb == c
                            val swatch = Color(c)
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = if (sel) 2.dp else 0.dp,
                                        color = if (sel) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .padding(3.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), CircleShape)
                                    .semantics {
                                        selected = sel
                                        role = Role.RadioButton
                                    }
                                    .clickable { draft = draft.copy(highlightColorArgb = c) },
                                contentAlignment = Alignment.Center
                            ) {
                                if (sel) {
                                    Icon(
                                        painterResource(R.drawable.ic_check),
                                        contentDescription = "Selected highlight color",
                                        tint = if (swatch.luminance() > 0.45f) Color(0xFF0A0F1A) else Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                ToggleSettingRow("Auto-copy OTP to clipboard", draft.actionAutoCopyOtp) {
                    draft = draft.copy(actionAutoCopyOtp = it)
                }
                ToggleSettingRow("Auto-tap action button", draft.actionAutoTap) {
                    draft = draft.copy(actionAutoTap = it)
                }
                if (draft.actionAutoTap) {
                    OutlinedTextField(
                        value = draft.autoTapActionQuery,
                        onValueChange = { draft = draft.copy(autoTapActionQuery = it) },
                        label = { Text("Button label contains (e.g. Mark as read)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                ToggleSettingRow("Auto-snooze", draft.actionSnooze) {
                    draft = draft.copy(actionSnooze = it, actionAutoDismiss = if (it) false else draft.actionAutoDismiss)
                }
                if (draft.actionSnooze) {
                    StepperSettingRow(
                        title = "Snooze duration",
                        valueLabel = DashboardDefaults.formatSnoozeLabel(draft.snoozeDurationMinutes),
                        onDecrement = { draft = draft.copy(snoozeDurationMinutes = (draft.snoozeDurationMinutes - 5).coerceAtLeast(DashboardDefaults.MIN_SNOOZE_MINUTES)) },
                        onIncrement = { draft = draft.copy(snoozeDurationMinutes = (draft.snoozeDurationMinutes + 5).coerceAtMost(DashboardDefaults.MAX_SNOOZE_MINUTES)) }
                    )
                }
                ToggleSettingRow("Auto-dismiss", draft.actionAutoDismiss) {
                    draft = draft.copy(actionAutoDismiss = it, actionSnooze = if (it) false else draft.actionSnooze)
                }
                ToggleSettingRow("Exclude from History", draft.actionSkipHistory) {
                    draft = draft.copy(actionSkipHistory = it)
                }

                if (!draft.hasAnyAction) {
                    Text(
                        text = "Select at least one action above to save this rule.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = "Live test: matches $liveMatches of ${activeNotifications.size} active notification${if (activeNotifications.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draft.copy(name = draft.name.trim().ifBlank { "Notification Rule" }).sanitized()) },
                enabled = draft.hasAnyAction && titleRegexValid && textRegexValid
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showAppPicker) {
        var search by remember { mutableStateOf("") }
        var selectedPkgs by remember(draft.packageNames) { mutableStateOf(draft.effectivePackageNames.toSet()) }
        val mergedApps = remember(installedApps, activeNotifications, draft.packageNames) {
            val byPkg = LinkedHashMap<String, String>(installedApps.size + 16)
            installedApps.forEach { byPkg[it.packageName] = it.label }
            activeNotifications.forEach { n ->
                if (n.packageName.isNotBlank() && !byPkg.containsKey(n.packageName)) {
                    byPkg[n.packageName] = n.appName.ifBlank { n.packageName }
                }
            }
            draft.effectivePackageNames.forEachIndexed { idx, pkg ->
                if (!byPkg.containsKey(pkg)) {
                    byPkg[pkg] = draft.appLabels.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: pkg
                }
            }
            val initialSelected = draft.effectivePackageNames.toSet()
            byPkg.entries
                .map { InstalledAppEntry(it.key, it.value) }
                .sortedWith(
                    compareByDescending<InstalledAppEntry> { it.packageName in initialSelected }
                        .thenBy { it.label.lowercase(Locale.ROOT) }
                )
        }
        val filtered = remember(mergedApps, search) {
            val q = search.trim()
            if (q.isEmpty()) mergedApps
            else mergedApps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
        }
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Select Apps") },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 390.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        label = { Text("Search apps or packages") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (installedApps.isEmpty()) "Loading installed apps…" else "No matching apps",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(filtered, key = { it.packageName }) { app ->
                                val checked = app.packageName in selectedPkgs
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .toggleable(
                                            value = checked,
                                            role = Role.Checkbox,
                                            onValueChange = { on ->
                                                selectedPkgs = if (on) selectedPkgs + app.packageName else selectedPkgs - app.packageName
                                            }
                                        )
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = null
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!app.label.equals(app.packageName, ignoreCase = true)) {
                                            Text(
                                                text = app.packageName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val labelByPkg = mergedApps.associate { it.packageName to it.label }
                    val sortedPkgs = selectedPkgs.sorted()
                    draft = draft.copy(
                        packageNames = sortedPkgs,
                        appLabels = sortedPkgs.map { labelByPkg[it] ?: it }
                    )
                    showAppPicker = false
                }) { Text("Apply (${selectedPkgs.size})") }
            },
            dismissButton = {
                TextButton(onClick = {
                    draft = draft.copy(packageNames = emptyList(), appLabels = emptyList())
                    showAppPicker = false
                }) { Text("Any App") }
            }
        )
    }
}
