package com.anu.dashboardwidget.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults as Def
import com.anu.dashboardwidget.model.*

/* ----------------------------- SECTION CARDS ------------------------------ */

@Composable
internal fun WidgetFrameSection(
    settings: DashboardSettings,
    badgeCount: Int,
    onEditColor: (ColorTarget) -> Unit,
    onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isLightApp = cs.background.luminance() > 0.5f
    val font = settings.widgetFontFamily
    val composeFont = font.toComposeFontFamily()

    SettingsCard(
        title = "Widget & Theme",
        subtitle = "${settings.themeMode.label} • ${settings.accentOption.label} • ${font.label}",
        iconRes = R.drawable.ic_palette,
        collapsible = true,
        initiallyExpanded = false,
        badgeCount = badgeCount
    ) {
        SubHeader("Theme & Accent")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WidgetThemeMode.entries.forEach { mode ->
                ThemeTile(mode, settings.themeMode == mode, settings.accentOption, Modifier.weight(1f)) { onUpdate { copy(themeMode = mode) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            WidgetAccentOption.entries.forEach { opt ->
                val sel = settings.accentOption == opt
                val c = accentDisplayColor(opt, isLightApp)
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .border(if (sel) 2.dp else 0.dp, if (sel) cs.onSurface else Color.Transparent, CircleShape).padding(3.dp)
                        .clip(CircleShape).background(c).border(1.dp, cs.outline.copy(alpha = 0.5f), CircleShape)
                        .semantics {
                            contentDescription = "Accent ${opt.label}"
                            selected = sel
                            role = Role.RadioButton
                        }
                        .clickable { onUpdate { copy(accentOption = opt) } },
                    contentAlignment = Alignment.Center
                ) {
                    if (sel) {
                        Icon(
                            painterResource(R.drawable.ic_check),
                            "Selected",
                            tint = if (c.luminance() > 0.45f) Color(0xFF0A0F1A) else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        SectionDivider()
        SubHeader("Typeface")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetFontFamily.entries.forEach { family ->
                val sel = font == family
                Column(
                    Modifier.width(86.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (sel) cs.primaryContainer else cs.surfaceContainerHigh.copy(alpha = 0.7f))
                        .border(if (sel) 1.5.dp else 1.dp, if (sel) cs.primary else cs.outlineVariant.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                        .clickable { onUpdate { copy(widgetFontFamily = family) } }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "Aa",
                        fontSize = 17.sp,
                        fontFamily = family.toComposeFontFamily(),
                        fontWeight = if (family == WidgetFontFamily.LIGHT) FontWeight.Light else FontWeight.SemiBold,
                        color = if (sel) cs.onPrimaryContainer else cs.onSurface
                    )
                    Text(
                        family.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh).padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Regular", fontFamily = composeFont, fontWeight = WidgetTextStyle.REGULAR.toComposeWeight(font), color = cs.onSurface, fontSize = 12.sp)
            Text("Medium", fontFamily = composeFont, fontWeight = WidgetTextStyle.MEDIUM.toComposeWeight(font), color = cs.onSurface, fontSize = 12.sp)
            Text("Bold", fontFamily = composeFont, fontWeight = WidgetTextStyle.BOLD.toComposeWeight(font), color = cs.onSurface, fontSize = 12.sp)
            Text("Italic", fontFamily = composeFont, fontWeight = WidgetTextStyle.ITALIC.toComposeWeight(font), fontStyle = FontStyle.Italic, color = cs.onSurface, fontSize = 12.sp)
        }

        SectionDivider()
        SubHeader("Visible Sections")
        Column(Modifier.fillMaxWidth()) {
            SwitchRow("Weather & Date Header", settings.showWeatherSection) { onUpdate { copy(showWeatherSection = it) } }
            RowDivider()
            SwitchRow("Upcoming Calendar Events", settings.showCalendarSection) { onUpdate { copy(showCalendarSection = it) } }
            RowDivider()
            SwitchRow("Pin Weather & Calendar at top", settings.pinWeatherCalendarToTop, "Keep 50/50 card fixed while notifications scroll") { onUpdate { copy(pinWeatherCalendarToTop = it) } }
            RowDivider()
            SwitchRow("Notifications List", settings.showNotificationsSection) { onUpdate { copy(showNotificationsSection = it) } }
        }

        SectionDivider()
        SubHeader("Background, Cards & Colors")
        SwitchRow("Show widget background", settings.showWidgetBackground, "Disable for floating cards directly on wallpaper") { onUpdate { copy(showWidgetBackground = it) } }
        AnimatedVisibility(settings.showWidgetBackground) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DualColorRow(ColorTarget.WIDGET_BG, settings, { onEditColor(ColorTarget.WIDGET_BG) }, onUpdate)
                SliderRow(FRAME_SLIDERS[0], settings, onUpdate)
                SliderRow(FRAME_SLIDERS[1], settings, onUpdate)
                SwitchRow("Show Subtle Border", settings.showWidgetBorder) { onUpdate { copy(showWidgetBorder = it) } }
            }
        }
        DualColorRow(ColorTarget.CARD_BG, settings, { onEditColor(ColorTarget.CARD_BG) }, onUpdate)
        SliderRow(FRAME_SLIDERS[2], settings, onUpdate)
        SliderRow(FRAME_SLIDERS[3], settings, onUpdate)

        SectionDivider()
        SubHeader("Outer Spacing")
        SliderRow(FRAME_SLIDERS[4], settings, onUpdate)
        SliderRow(FRAME_SLIDERS[5], settings, onUpdate)
        SliderRow(FRAME_SLIDERS[6], settings, onUpdate)
    }
}

@Composable
internal fun NotificationsSection(
    settings: DashboardSettings,
    badgeCount: Int,
    onEditColor: (ColorTarget) -> Unit,
    onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val subtitle = if (!settings.showNotificationsSection) {
        "Hidden from widget"
    } else {
        "Max ${settings.maxVisibleNotifications} • Title ${settings.notifTitleTextSp}sp • Icons ${settings.notifAppIconSizeDp}dp"
    }

    SettingsCard(
        title = "Notifications",
        subtitle = subtitle,
        iconRes = R.drawable.ic_notifications,
        collapsible = true,
        initiallyExpanded = false,
        badgeCount = badgeCount
    ) {
        SubHeader("Display & Controls")
        Column(Modifier.fillMaxWidth()) {
            SwitchRow("Show complete notification text", settings.showFullNotificationText, "Expand full multi-line body & chat messages") { onUpdate { copy(showFullNotificationText = it) } }
            RowDivider()
            SwitchRow("Hide ongoing / persistent notifications", settings.hideOngoingNotifications, "Media, calls & 'Force show' rules still appear") { onUpdate { copy(hideOngoingNotifications = it) } }
            RowDivider()
            SwitchRow("Show Reply, Media & Action buttons", settings.showNotificationActions) { onUpdate { copy(showNotificationActions = it) } }
            AnimatedVisibility(settings.showNotificationActions) {
                Column(Modifier.fillMaxWidth()) {
                    RowDivider()
                    SwitchRow("Show action button icons", settings.showNotificationActionIcons, "Display button icons when provided by the app") { onUpdate { copy(showNotificationActionIcons = it) } }
                }
            }
            RowDivider()
            SwitchRow("Show apps' custom notification layouts", settings.showCustomContentViews, "Render custom content views inside cards") { onUpdate { copy(showCustomContentViews = it) } }
            RowDivider()
            SwitchRow("Stack notifications by app", settings.stackNotificationsByApp, "Collapse multiple notifications from the same app into an expandable stack") { onUpdate { copy(stackNotificationsByApp = it) } }
            RowDivider()
            SwitchRow("Show Snooze button", settings.showSnoozeButton) { onUpdate { copy(showSnoozeButton = it) } }
            RowDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Snooze + Dismiss side", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = cs.onSurface)
                    Text("Placement in card header", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                Row(Modifier.clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh).border(1.dp, cs.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    QuickPillPosition.entries.forEach { pos ->
                        val sel = settings.quickPillPosition == pos
                        Box(
                            Modifier
                                .widthIn(min = 56.dp)
                                .heightIn(min = 32.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (sel) cs.primary else Color.Transparent)
                                .semantics {
                                    contentDescription = "Quick actions side: ${pos.label}"
                                    selected = sel
                                    role = Role.RadioButton
                                }
                                .clickable { onUpdate { copy(quickPillPosition = pos) } }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                pos.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (sel) cs.onPrimary else cs.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
            RowDivider()
            StepperRow(
                "Default snooze duration",
                Def.formatSnoozeLabel(settings.defaultSnoozeMinutes),
                settings.defaultSnoozeMinutes > Def.MIN_SNOOZE_MINUTES,
                settings.defaultSnoozeMinutes < Def.MAX_SNOOZE_MINUTES,
                { onUpdate { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes - 5).coerceAtLeast(Def.MIN_SNOOZE_MINUTES)) } },
                { onUpdate { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes + 5).coerceAtMost(Def.MAX_SNOOZE_MINUTES)) } }
            )
            RowDivider()
            StepperRow(
                "Max visible notifications",
                "${settings.maxVisibleNotifications}",
                settings.maxVisibleNotifications > Def.MIN_NOTIF_COUNT,
                settings.maxVisibleNotifications < Def.MAX_NOTIF_COUNT,
                { onUpdate { copy(maxVisibleNotifications = (maxVisibleNotifications - 1).coerceAtLeast(Def.MIN_NOTIF_COUNT)) } },
                { onUpdate { copy(maxVisibleNotifications = (maxVisibleNotifications + 1).coerceAtMost(Def.MAX_NOTIF_COUNT)) } }
            )
        }

        SectionDivider()
        SubHeader("Chat & Messaging")
        Column(Modifier.fillMaxWidth()) {
            SwitchRow("Hide my own replies (\"You\")", settings.hideSelfMessages, "Focus chat cards on incoming unread messages") { onUpdate { copy(hideSelfMessages = it) } }
            RowDivider()
            SwitchRow("Show per-message timestamps", settings.showMessageTimestamps, "Show send time beside each message") { onUpdate { copy(showMessageTimestamps = it) } }
        }

        SectionDivider()
        SubHeader("Text, Style & Colors")
        SliderRow(NOTIF_TITLE_SIZE, settings, onUpdate)
        StyleRow(NOTIF_TITLE_STYLE, settings, onUpdate)
        DualColorRow(ColorTarget.NOTIF_TITLE, settings, { onEditColor(ColorTarget.NOTIF_TITLE) }, onUpdate)

        RowDivider()
        SliderRow(NOTIF_BODY_SIZE, settings, onUpdate)
        StyleRow(NOTIF_BODY_STYLE, settings, onUpdate)
        DualColorRow(ColorTarget.NOTIF_BODY, settings, { onEditColor(ColorTarget.NOTIF_BODY) }, onUpdate)

        RowDivider()
        SliderRow(NOTIF_META_SIZE, settings, onUpdate)
        StyleRow(NOTIF_META_STYLE, settings, onUpdate)
        DualColorRow(ColorTarget.NOTIF_META, settings, { onEditColor(ColorTarget.NOTIF_META) }, onUpdate)

        RowDivider()
        SliderRow(NOTIF_ACTION_SIZE, settings, onUpdate)
        StyleRow(NOTIF_ACTION_STYLE, settings, onUpdate)
        DualColorRow(ColorTarget.NOTIF_ACTION_TEXT, settings, { onEditColor(ColorTarget.NOTIF_ACTION_TEXT) }, onUpdate)

        RowDivider()
        val emptyVal = settings.emptyNotifsText
        OutlinedTextField(
            value = emptyVal,
            onValueChange = { next -> next.take(60).let { if (it != emptyVal) onUpdate { copy(emptyNotifsText = it) } } },
            label = { Text("\"No Notifications\" Text") },
            placeholder = { Text("Leave blank to hide") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = if (emptyVal != Def.DEFAULT_EMPTY_NOTIFS_TEXT) {
                { IconAction(R.drawable.ic_reset, "Reset text") { onUpdate { copy(emptyNotifsText = Def.DEFAULT_EMPTY_NOTIFS_TEXT) } } }
            } else null
        )
        SliderRow(NOTIF_EMPTY_SIZE, settings, onUpdate)
        StyleRow(NOTIF_EMPTY_STYLE, settings, onUpdate)
        DualColorRow(ColorTarget.EMPTY_NOTIFS, settings, { onEditColor(ColorTarget.EMPTY_NOTIFS) }, onUpdate)

        RowDivider()
        SliderRow(NOTIF_MORE_SIZE, settings, onUpdate)
        StyleRow(NOTIF_MORE_STYLE, settings, onUpdate)
        DualColorRow(ColorTarget.MORE_NOTIFS, settings, { onEditColor(ColorTarget.MORE_NOTIFS) }, onUpdate)

        SectionDivider()
        SubHeader("Icons & Media")
        NOTIF_ICON_SLIDERS.forEach { SliderRow(it, settings, onUpdate) }

        SectionDivider()
        SubHeader("Card Padding")
        NOTIF_PADDING_SLIDERS.forEach { SliderRow(it, settings, onUpdate) }
    }
}

@Composable
internal fun WeatherCalendarSection(
    settings: DashboardSettings,
    badgeCount: Int,
    onEditColor: (ColorTarget) -> Unit,
    onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    SettingsCard(
        title = "Weather & Calendar",
        subtitle = "Temp ${settings.weatherTempTextSp}sp • Events ${settings.calendarEventTextSp}sp • Icons ${settings.weatherIconSizeDp}dp",
        iconRes = R.drawable.ic_weather,
        collapsible = true,
        initiallyExpanded = false,
        badgeCount = badgeCount
    ) {
        SubHeader("Weather")
        SliderRow(WEATHER_TEMP_SIZE, settings, onUpdate)
        StyleRow(WEATHER_TEMP_STYLE, settings, onUpdate)
        DualColorRow(ColorTarget.WEATHER_TEMP, settings, { onEditColor(ColorTarget.WEATHER_TEMP) }, onUpdate)

        RowDivider()
        SliderRow(WEATHER_INFO_SIZE, settings, onUpdate)
        StyleRow(WEATHER_LOC_STYLE, settings, onUpdate)
        StyleRow(WEATHER_INFO_STYLE, settings, onUpdate)
        DualColorRow(ColorTarget.WEATHER_INFO, settings, { onEditColor(ColorTarget.WEATHER_INFO) }, onUpdate)

        RowDivider()
        SliderRow(WEATHER_ICON_SIZE, settings, onUpdate)

        SectionDivider()
        SubHeader("Calendar")
        SliderRow(CAL_DATE_SIZE, settings, onUpdate)
        StyleRow(CAL_DATE_STYLE, settings, onUpdate)
        DualColorRow(ColorTarget.CALENDAR_DATE, settings, { onEditColor(ColorTarget.CALENDAR_DATE) }, onUpdate)

        RowDivider()
        SliderRow(CAL_EVENT_SIZE, settings, onUpdate)
        StyleRow(CAL_EVENT_STYLE, settings, onUpdate)
        StyleRow(CAL_TIME_STYLE, settings, onUpdate)
        DualColorRow(ColorTarget.CALENDAR_EVENT, settings, { onEditColor(ColorTarget.CALENDAR_EVENT) }, onUpdate)

        RowDivider()
        SliderRow(CAL_ICON_SIZE, settings, onUpdate)

        SectionDivider()
        SubHeader("Card Padding")
        WC_PADDING_SLIDERS.forEach { SliderRow(it, settings, onUpdate) }
    }
}

@Composable
internal fun BottomBarSection(
    settings: DashboardSettings,
    badgeCount: Int,
    onEditColor: (ColorTarget) -> Unit,
    onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val activeItems = (if (settings.showNotificationsSection && settings.showBottomBarCount) 1 else 0) +
        (if (settings.showNotificationsSection && settings.showBottomBarClearAll) 1 else 0) +
        (if (settings.showBottomBarRules) 1 else 0) +
        (if (settings.showBottomBarHistory) 1 else 0) +
        (if (settings.showBottomBarSettings) 1 else 0) +
        (if (settings.showBottomBarRefresh) 1 else 0)
    val radiusLabel = if (settings.bottomBarCornerRadiusDp >= Def.MAX_CARD_CORNER_DP) "Pill" else "${settings.bottomBarCornerRadiusDp}dp"

    SettingsCard(
        title = "Bottom Action Bar",
        subtitle = if (!settings.showBottomBar) "Disabled" else "$activeItems item${if (activeItems == 1) "" else "s"} • Icons ${settings.bottomBarIconSizeDp}dp • $radiusLabel",
        iconRes = R.drawable.ic_widgets,
        collapsible = true,
        initiallyExpanded = false,
        badgeCount = badgeCount
    ) {
        SwitchRow("Show Bottom Action Bar", settings.showBottomBar, "Floating quick-action dock at the bottom") { onUpdate { copy(showBottomBar = it) } }

        AnimatedVisibility(settings.showBottomBar) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionDivider()
                SubHeader("Buttons & Order")
                Text(
                    text = "Toggle buttons and use arrows to change their order",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val orderedBarItems = remember(settings.bottomBarItemOrder) {
                    if (settings.bottomBarItemOrder.size == BottomBarItem.entries.size) {
                        settings.bottomBarItemOrder
                    } else {
                        settings.sanitized().bottomBarItemOrder
                    }
                }
                Column(Modifier.fillMaxWidth()) {
                    orderedBarItems.forEachIndexed { idx, item ->
                        if (idx > 0) RowDivider()
                        val enabled = settings.isBottomBarItemEnabled(item)
                        val needsNotifsNote = !settings.showNotificationsSection &&
                            (item == BottomBarItem.COUNT || item == BottomBarItem.CLEAR_ALL)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (needsNotifsNote) {
                                    Text(
                                        text = "Shown when Notifications are visible",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onUpdate { moveBottomBarItem(item, -1) } },
                                enabled = idx > 0,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_arrow_up),
                                    contentDescription = "Move up",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onUpdate { moveBottomBarItem(item, +1) } },
                                enabled = idx < orderedBarItems.lastIndex,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_arrow_down),
                                    contentDescription = "Move down",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = enabled,
                                onCheckedChange = { on -> onUpdate { withBottomBarItemEnabled(item, on) } }
                            )
                        }
                    }
                }

                SectionDivider()
                SubHeader("Appearance, Size & Colors")
                DualColorRow(ColorTarget.BOTTOM_BAR_BG, settings, { onEditColor(ColorTarget.BOTTOM_BAR_BG) }, onUpdate)
                DualColorRow(ColorTarget.BOTTOM_BAR_ICONS, settings, { onEditColor(ColorTarget.BOTTOM_BAR_ICONS) }, onUpdate)
                SliderRow(BB_ICON_SIZE, settings, onUpdate)
                SliderRow(BB_CORNER_RADIUS, settings, onUpdate)
                SliderRow(BB_COUNT_SIZE, settings, onUpdate)
                StyleRow(BB_COUNT_STYLE, settings, onUpdate)
                SliderRow(BB_TOP_SPACING, settings, onUpdate)
                SliderRow(BB_ICON_SPACING, settings, onUpdate)
            }
        }
    }
}

@Composable
internal fun RulesAndHistorySection(
    settings: DashboardSettings,
    onOpenRules: (() -> Unit)?,
    onOpenHistory: (() -> Unit)? = null,
    onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val rulesPart = if (settings.notificationRulesEnabled) "Rules On" else "Rules Paused"
    val histPart = if (settings.notificationHistoryEnabled) "History ${Def.formatRetentionDays(settings.notificationHistoryRetentionDays)}" else "History Off"

    SettingsCard(
        title = "Rules & History",
        subtitle = "$rulesPart • $histPart",
        iconRes = R.drawable.ic_rule,
        collapsible = true,
        initiallyExpanded = false
    ) {
        SubHeader("Notification Rules")
        SwitchRow(
            "Enable Notification Rules",
            settings.notificationRulesEnabled,
            if (settings.notificationRulesEnabled) "Active rules run on incoming notifications" else "All rules paused — notifications appear normally"
        ) { onUpdate { copy(notificationRulesEnabled = it) } }
        if (onOpenRules != null) {
            FilledTonalButton(onClick = onOpenRules, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Icon(painterResource(R.drawable.ic_rule), null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Manage Notification Rules", fontWeight = FontWeight.SemiBold)
            }
        }

        SectionDivider()
        SubHeader("Notification History")
        SwitchRow(
            "Record Notification History",
            settings.notificationHistoryEnabled,
            if (settings.notificationHistoryEnabled) "Keeping entries for ${Def.formatRetentionDays(settings.notificationHistoryRetentionDays)}" else "Paused — new notifications won't be logged"
        ) { onUpdate { copy(notificationHistoryEnabled = it) } }
        AnimatedVisibility(settings.notificationHistoryEnabled) {
            Column(Modifier.fillMaxWidth()) {
                RowDivider()
                StepperRow(
                    "Retention limit",
                    Def.formatRetentionDays(settings.notificationHistoryRetentionDays),
                    settings.notificationHistoryRetentionDays > Def.MIN_HISTORY_RETENTION_DAYS,
                    settings.notificationHistoryRetentionDays < Def.MAX_HISTORY_RETENTION_DAYS,
                    { onUpdate { copy(notificationHistoryRetentionDays = Def.stepRetentionDays(notificationHistoryRetentionDays, -1)) } },
                    { onUpdate { copy(notificationHistoryRetentionDays = Def.stepRetentionDays(notificationHistoryRetentionDays, +1)) } }
                )
            }
        }
        if (onOpenHistory != null) {
            FilledTonalButton(onClick = onOpenHistory, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Icon(painterResource(R.drawable.ic_history), null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Notification History", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun BackupAndResetSection(
    typographyMods: Int,
    colorMods: Int,
    iconMods: Int,
    spacingMods: Int,
    onExportBackup: (() -> Unit)?,
    onRestoreBackup: (() -> Unit)?,
    onRequestReset: (ResetAction) -> Unit
) {
    val totalMods = typographyMods + colorMods + iconMods + spacingMods
    val hasBackup = onExportBackup != null && onRestoreBackup != null
    val subtitle = when {
        hasBackup && totalMods > 0 -> "JSON backup • $totalMods custom override${if (totalMods == 1) "" else "s"}"
        hasBackup -> "Export or restore settings & rules as JSON"
        totalMods > 0 -> "$totalMods custom override${if (totalMods == 1) "" else "s"} active"
        else -> "All appearance values at defaults"
    }

    SettingsCard(
        title = if (hasBackup) "Backup & Reset" else "Reset Defaults",
        subtitle = subtitle,
        iconRes = if (hasBackup) R.drawable.ic_backup else R.drawable.ic_reset,
        collapsible = true,
        initiallyExpanded = false
    ) {
        if (hasBackup) {
            SubHeader("Backup & Restore")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onExportBackup, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Icon(painterResource(R.drawable.ic_backup), null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Backup", maxLines = 1, softWrap = false)
                }
                OutlinedButton(onClick = onRestoreBackup, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Icon(painterResource(R.drawable.ic_restore), null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore", maxLines = 1, softWrap = false)
                }
            }
            SectionDivider()
        }

        SubHeader("Reset Appearance")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ResetChip(ResetAction.TYPOGRAPHY, typographyMods, Modifier.weight(1f)) { onRequestReset(ResetAction.TYPOGRAPHY) }
            ResetChip(ResetAction.COLORS, colorMods, Modifier.weight(1f)) { onRequestReset(ResetAction.COLORS) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ResetChip(ResetAction.ICONS, iconMods, Modifier.weight(1f)) { onRequestReset(ResetAction.ICONS) }
            ResetChip(ResetAction.SPACING, spacingMods, Modifier.weight(1f)) { onRequestReset(ResetAction.SPACING) }
        }
    }
}
