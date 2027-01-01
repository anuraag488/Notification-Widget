package com.anu.dashboardwidget.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.WidgetPackageFilterMode
import com.anu.dashboardwidget.model.WidgetProfile
import com.anu.dashboardwidget.model.WidgetThemeMode
import java.util.Locale

@Composable
fun WidgetProfileConfigScreen(
    appWidgetId: Int,
    globalSettings: DashboardSettings,
    profile: WidgetProfile,
    installedApps: List<InstalledAppEntry>,
    installedAppsLoaded: Boolean,
    activeNotifications: List<ActiveNotificationItem>,
    onChangeProfile: (WidgetProfile) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var showAppPicker by remember { mutableStateOf(false) }

    val effective = remember(globalSettings, profile) { profile.resolveSettings(globalSettings) }
    val installedLabelMap = remember(installedApps) { installedApps.associate { it.packageName to it.label } }
    val selectedPackages = remember(profile.packageFilter) { profile.effectivePackages.toList() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Profile Header & Reset
        ProfileCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Widget #$appWidgetId Profile",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface
                    )
                    Text(
                        text = if (profile.isCustomized) {
                            "${profile.overrideCount} custom override${if (profile.overrideCount == 1) "" else "s"} for this instance"
                        } else {
                            "Inheriting all global widget settings"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
                if (profile.isCustomized) {
                    OutlinedButton(
                        onClick = { onChangeProfile(WidgetProfile()) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 34.dp)
                    ) {
                        Icon(painterResource(R.drawable.ic_reset), contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Reset", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Section Visibility Overrides
        ProfileCard {
            Text(
                text = "VISIBLE SECTIONS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                color = cs.primary
            )
            TriStateOverrideRow(
                title = "Weather",
                globalValue = globalSettings.showWeatherSection,
                overrideValue = profile.showWeatherSection,
                onLabel = "Show",
                offLabel = "Hide",
                onSelect = { onChangeProfile(profile.copy(showWeatherSection = it)) }
            )
            ProfileRowDivider()
            TriStateOverrideRow(
                title = "Calendar Events",
                globalValue = globalSettings.showCalendarSection,
                overrideValue = profile.showCalendarSection,
                onLabel = "Show",
                offLabel = "Hide",
                onSelect = { onChangeProfile(profile.copy(showCalendarSection = it)) }
            )
            ProfileRowDivider()
            TriStateOverrideRow(
                title = "Pin Weather & Calendar",
                globalValue = globalSettings.pinWeatherCalendarToTop,
                overrideValue = profile.pinWeatherCalendarToTop,
                onLabel = "Pin",
                offLabel = "Scroll",
                onSelect = { onChangeProfile(profile.copy(pinWeatherCalendarToTop = it)) }
            )
            ProfileRowDivider()
            TriStateOverrideRow(
                title = "Notifications List",
                globalValue = globalSettings.showNotificationsSection,
                overrideValue = profile.showNotificationsSection,
                onLabel = "Show",
                offLabel = "Hide",
                onSelect = { onChangeProfile(profile.copy(showNotificationsSection = it)) }
            )
            ProfileRowDivider()
            TriStateOverrideRow(
                title = "Bottom Action Bar",
                globalValue = globalSettings.showBottomBar,
                overrideValue = profile.showBottomBar,
                onLabel = "Show",
                offLabel = "Hide",
                onSelect = { onChangeProfile(profile.copy(showBottomBar = it)) }
            )
        }

        // Theme & Limit Overrides
        ProfileCard {
            Text(
                text = "THEME & NOTIFICATION LIMIT",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                color = cs.primary
            )
            Text(
                text = "Theme mode",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = cs.onSurface
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = profile.themeMode == null,
                    onClick = { onChangeProfile(profile.copy(themeMode = null)) },
                    label = { Text("Global (${globalSettings.themeMode.label})") }
                )
                WidgetThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = profile.themeMode == mode,
                        onClick = { onChangeProfile(profile.copy(themeMode = mode)) },
                        label = { Text(mode.label) }
                    )
                }
            }

            ProfileRowDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Max visible notifications",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = cs.onSurface
                    )
                    Text(
                        text = if (profile.maxVisibleNotifications == null) {
                            "Using global (${globalSettings.maxVisibleNotifications})"
                        } else {
                            "Custom limit for this widget"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
                if (profile.maxVisibleNotifications != null) {
                    IconButton(
                        onClick = { onChangeProfile(profile.copy(maxVisibleNotifications = null)) },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_reset),
                            contentDescription = "Reset to global",
                            tint = cs.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                val currentMax = effective.maxVisibleNotifications
                OutlinedButton(
                    onClick = {
                        val next = (currentMax - 1).coerceAtLeast(DashboardDefaults.MIN_NOTIF_COUNT)
                        onChangeProfile(profile.copy(maxVisibleNotifications = next))
                    },
                    enabled = currentMax > DashboardDefaults.MIN_NOTIF_COUNT,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .widthIn(min = 36.dp)
                        .semantics { contentDescription = "Decrease max visible notifications" }
                ) { Text("−") }
                Text(
                    text = "$currentMax",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 28.dp)
                )
                OutlinedButton(
                    onClick = {
                        val next = (currentMax + 1).coerceAtMost(DashboardDefaults.MAX_NOTIF_COUNT)
                        onChangeProfile(profile.copy(maxVisibleNotifications = next))
                    },
                    enabled = currentMax < DashboardDefaults.MAX_NOTIF_COUNT,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .widthIn(min = 36.dp)
                        .semantics { contentDescription = "Increase max visible notifications" }
                ) { Text("+") }
            }
        }

        // Package Filter Card (ALL / INCLUDE_ONLY / EXCLUDE)
        ProfileCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "NOTIFICATION APP FILTER",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    color = cs.primary
                )
                if (!effective.showNotificationsSection) {
                    Text(
                        text = "Notifications hidden",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }

            // 3-way segmented selector
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(cs.surfaceContainerHigh)
                    .border(1.dp, cs.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                WidgetPackageFilterMode.entries.forEach { mode ->
                    val sel = profile.packageFilterMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (sel) cs.primary else Color.Transparent)
                            .clickable {
                                onChangeProfile(profile.copy(packageFilterMode = mode))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (sel) cs.onPrimary else cs.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val precedenceHint = when (profile.packageFilterMode) {
                WidgetPackageFilterMode.ALL ->
                    "Shows all apps permitted by your global Notification Rules."
                WidgetPackageFilterMode.INCLUDE_ONLY ->
                    "Shows only the selected apps on this widget and overrides global 'Hide from widget' rules for those apps."
                WidgetPackageFilterMode.EXCLUDE ->
                    "Always hides the selected apps on this widget, even if forced shown by a global rule."
            }
            Text(
                text = precedenceHint,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )

            if (profile.packageFilterMode != WidgetPackageFilterMode.ALL) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { showAppPicker = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (selectedPackages.isEmpty()) "Choose Apps…" else "Edit Apps (${selectedPackages.size})",
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (selectedPackages.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                onChangeProfile(
                                    profile.copy(
                                        packageFilter = emptyList(),
                                        packageFilterLabels = emptyMap()
                                    )
                                )
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Clear", maxLines = 1, softWrap = false)
                        }
                    }
                }

                if (profile.packageFilterMode == WidgetPackageFilterMode.INCLUDE_ONLY && selectedPackages.isEmpty()) {
                    Text(
                        text = "Select at least one app, or this widget will show no notifications.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.error
                    )
                }

                if (selectedPackages.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        selectedPackages.forEach { pkg ->
                            val isInstalled = !installedAppsLoaded || installedLabelMap.containsKey(pkg)
                            val label = installedLabelMap[pkg]
                                ?: profile.packageFilterLabels[pkg]?.takeIf { it.isNotBlank() }
                                ?: pkg
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(cs.surfaceContainerHigh.copy(alpha = 0.7f))
                                    .border(0.75.dp, cs.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (!isInstalled) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(cs.surfaceContainerHighest)
                                                    .border(0.75.dp, cs.outlineVariant, RoundedCornerShape(999.dp))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = "Uninstalled",
                                                    fontSize = 10.sp,
                                                    lineHeight = 12.sp,
                                                    color = cs.onSurfaceVariant,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                    if (!label.equals(pkg, ignoreCase = true)) {
                                        Text(
                                            text = pkg,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        val nextPkgs = selectedPackages.filterNot { it == pkg }
                                        val nextLabels = profile.packageFilterLabels - pkg
                                        onChangeProfile(
                                            profile.copy(
                                                packageFilter = nextPkgs,
                                                packageFilterLabels = nextLabels
                                            )
                                        )
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_close),
                                        contentDescription = "Remove $label",
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
    }

    if (showAppPicker) {
        ProfileAppPickerDialog(
            mode = profile.packageFilterMode,
            initialPackages = selectedPackages.toSet(),
            savedLabels = profile.packageFilterLabels,
            installedApps = installedApps,
            installedAppsLoaded = installedAppsLoaded,
            activeNotifications = activeNotifications,
            onApply = { pkgs, labels ->
                onChangeProfile(
                    profile.copy(
                        packageFilter = pkgs,
                        packageFilterLabels = labels
                    )
                )
                showAppPicker = false
            },
            onDismiss = { showAppPicker = false }
        )
    }
}

@Composable
private fun ProfileCard(content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surface)
            .border(1.dp, cs.outline.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content()
    }
}

@Composable
private fun ProfileRowDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
}

@Composable
private fun TriStateOverrideRow(
    title: String,
    globalValue: Boolean,
    overrideValue: Boolean?,
    onLabel: String,
    offLabel: String,
    onSelect: (Boolean?) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val globalText = if (globalValue) onLabel else offLabel
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (overrideValue == null) "Global ($globalText)" else "Override: ${if (overrideValue) onLabel else offLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = if (overrideValue == null) cs.onSurfaceVariant else cs.primary
            )
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(cs.surfaceContainerHigh)
                .border(1.dp, cs.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            TriStateOptionPill(
                description = "$title: Auto",
                label = "Auto",
                isSelected = overrideValue == null,
                onClick = { onSelect(null) }
            )
            TriStateOptionPill(
                description = "$title: $onLabel",
                label = onLabel,
                isSelected = overrideValue == true,
                onClick = { onSelect(true) }
            )
            TriStateOptionPill(
                description = "$title: $offLabel",
                label = offLabel,
                isSelected = overrideValue == false,
                onClick = { onSelect(false) }
            )
        }
    }
}

@Composable
private fun TriStateOptionPill(
    description: String,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .widthIn(min = 44.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) cs.primary else Color.Transparent)
            .semantics {
                contentDescription = description
                selected = isSelected
                role = Role.RadioButton
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (isSelected) cs.onPrimary else cs.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun ProfileAppPickerDialog(
    mode: WidgetPackageFilterMode,
    initialPackages: Set<String>,
    savedLabels: Map<String, String>,
    installedApps: List<InstalledAppEntry>,
    installedAppsLoaded: Boolean,
    activeNotifications: List<ActiveNotificationItem>,
    onApply: (List<String>, Map<String, String>) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var search by rememberSaveable { mutableStateOf("") }
    var selectedPkgs by remember(initialPackages) { mutableStateOf(initialPackages) }
    val installedPkgSet = remember(installedApps) { installedApps.mapTo(HashSet()) { it.packageName } }

    val mergedApps = remember(installedApps, activeNotifications, initialPackages, savedLabels) {
        val byPkg = LinkedHashMap<String, String>(installedApps.size + 16)
        installedApps.forEach { byPkg[it.packageName] = it.label }
        activeNotifications.forEach { n ->
            if (n.packageName.isNotBlank() && !byPkg.containsKey(n.packageName)) {
                byPkg[n.packageName] = n.appName.ifBlank { n.packageName }
            }
        }
        initialPackages.forEach { pkg ->
            if (!byPkg.containsKey(pkg)) {
                byPkg[pkg] = savedLabels[pkg]?.takeIf { it.isNotBlank() } ?: pkg
            }
        }
        byPkg.entries
            .map { InstalledAppEntry(it.key, it.value) }
            .sortedWith(
                compareByDescending<InstalledAppEntry> { it.packageName in initialPackages }
                    .thenBy { it.label.lowercase(Locale.ROOT) }
            )
    }

    val filtered = remember(mergedApps, search) {
        val q = search.trim()
        if (q.isEmpty()) mergedApps
        else mergedApps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surfaceContainerHigh,
        title = {
            Text(
                text = if (mode == WidgetPackageFilterMode.INCLUDE_ONLY) "Include Only Apps" else "Exclude Apps"
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search apps or packages") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (!installedAppsLoaded) "Loading installed apps…" else "No matching apps",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(filtered, key = { it.packageName }) { app ->
                            val checked = app.packageName in selectedPkgs
                            val isUninstalled = installedAppsLoaded && app.packageName !in installedPkgSet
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
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isUninstalled) {
                                            Text(
                                                text = "Uninstalled",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    if (!app.label.equals(app.packageName, ignoreCase = true)) {
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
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
                val sorted = selectedPkgs.sorted()
                val keptLabels = sorted.associateWith { labelByPkg[it] ?: it }
                onApply(sorted, keptLabels)
            }) {
                Text("Apply (${selectedPkgs.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
