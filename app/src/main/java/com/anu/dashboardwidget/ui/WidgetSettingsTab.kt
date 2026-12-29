package com.anu.dashboardwidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.WidgetAccentOption
import com.anu.dashboardwidget.model.WidgetThemeMode
import kotlin.math.roundToInt

@Composable
fun WidgetSettingsTabContent(
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    var editingLightColors by remember(settings.themeMode) {
        mutableStateOf(settings.themeMode == WidgetThemeMode.LIGHT)
    }
    var expandSurfacesStyle by remember { mutableStateOf(true) }
    var expandWeatherStyle by remember { mutableStateOf(false) }
    var expandCalendarStyle by remember { mutableStateOf(false) }
    var expandNotifStyle by remember { mutableStateOf(false) }
    var expandActionStyle by remember { mutableStateOf(false) }
    var expandBottomBarStyle by remember { mutableStateOf(false) }

    val activeScheme = settings.activeColors(editingLightColors)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard {
            Text(
                text = "Visible Sections & Layout",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            ToggleSettingRow("Weather & Date Header", settings.showWeatherSection) {
                onUpdateSettings { copy(showWeatherSection = it) }
            }
            ToggleSettingRow("Upcoming Calendar Events", settings.showCalendarSection) {
                onUpdateSettings { copy(showCalendarSection = it) }
            }
            ToggleSettingRow(
                title = "Pin Weather & Calendar at top",
                subtitle = "Keep the 50/50 card fixed while notifications scroll",
                checked = settings.pinWeatherCalendarToTop
            ) {
                onUpdateSettings { copy(pinWeatherCalendarToTop = it) }
            }
            ToggleSettingRow("Notifications List", settings.showNotificationsSection) {
                onUpdateSettings { copy(showNotificationsSection = it) }
            }
        }

        SectionCard {
            Text(
                text = "Widget Appearance",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WidgetThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { onUpdateSettings { copy(themeMode = mode) } },
                        label = { Text(mode.label) }
                    )
                }
            }

            Text("Accent Color", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetAccentOption.entries.forEach { opt ->
                    val selected = settings.accentOption == opt
                    Box(
                        modifier = Modifier
                            .size(if (selected) 34.dp else 28.dp)
                            .clip(CircleShape)
                            .background(Color(opt.colorArgb))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                            .clickable { onUpdateSettings { copy(accentOption = opt) } }
                    )
                }
            }

            ToggleSettingRow(
                title = "Show widget background",
                subtitle = "Disable for floating frosted cards directly on wallpaper",
                checked = settings.showWidgetBackground
            ) {
                onUpdateSettings { copy(showWidgetBackground = it) }
            }

            if (settings.showWidgetBackground) {
                SizeSliderRow(
                    label = "Background Opacity",
                    valueText = "${settings.backgroundOpacityPercent}%",
                    value = settings.backgroundOpacityPercent.toFloat(),
                    range = 0f..100f,
                    onValueChange = { v -> onUpdateSettings { copy(backgroundOpacityPercent = v.roundToInt()) } }
                )

                SizeSliderRow(
                    label = "Widget Corner Radius",
                    valueText = "${settings.cornerRadiusDp}dp",
                    value = settings.cornerRadiusDp.toFloat(),
                    range = 0f..32f,
                    onValueChange = { v -> onUpdateSettings { copy(cornerRadiusDp = v.roundToInt()) } }
                )

                ToggleSettingRow("Show Subtle Border", settings.showWidgetBorder) {
                    onUpdateSettings { copy(showWidgetBorder = it) }
                }
            }

            SizeSliderRow(
                label = "Card Corner Radius",
                valueText = "${settings.cardCornerRadiusDp}dp",
                value = settings.cardCornerRadiusDp.toFloat(),
                range = DashboardDefaults.MIN_CARD_CORNER_DP.toFloat()..DashboardDefaults.MAX_CARD_CORNER_DP.toFloat(),
                steps = ((DashboardDefaults.MAX_CARD_CORNER_DP - DashboardDefaults.MIN_CARD_CORNER_DP) / 4) - 1,
                onValueChange = { v ->
                    val snapped = ((v / 4f).roundToInt() * 4).coerceIn(
                        DashboardDefaults.MIN_CARD_CORNER_DP,
                        DashboardDefaults.MAX_CARD_CORNER_DP
                    )
                    onUpdateSettings { copy(cardCornerRadiusDp = snapped) }
                }
            )
        }

        // Grouped Text Size, Light/Dark Colors, and Image/Icon Size controls
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Text Size, Color & Image Size",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(onClick = { onUpdateSettings { resetSizesToDefaults().resetColorsToDefaults() } }) {
                    Text("Reset All")
                }
            }

            // Dark vs Light Color Palette Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Color Palette:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChip(
                    selected = !editingLightColors,
                    onClick = { editingLightColors = false },
                    label = { Text("Dark Colors") }
                )
                FilterChip(
                    selected = editingLightColors,
                    onClick = { editingLightColors = true },
                    label = { Text("Light Colors") }
                )
            }

            // Group 0: Surfaces (Widget / Cards / Bottom Bar backgrounds for Light or Dark)
            ExpandableStyleGroupHeader(
                title = "Surfaces (${if (editingLightColors) "Light" else "Dark"})",
                expanded = expandSurfacesStyle
            ) { expandSurfacesStyle = !expandSurfacesStyle }
            if (expandSurfacesStyle) {
                ColorSwatchPickerRow(
                    label = "Widget Background Color",
                    selectedColorArgb = activeScheme.widgetBgColorArgb,
                    presets = DashboardDefaults.SURFACE_COLOR_PRESETS
                ) { c -> onUpdateSettings { updateColors(editingLightColors) { copy(widgetBgColorArgb = c) } } }

                ColorSwatchPickerRow(
                    label = "Card Background Color",
                    selectedColorArgb = activeScheme.cardBgColorArgb,
                    presets = DashboardDefaults.SURFACE_COLOR_PRESETS
                ) { c -> onUpdateSettings { updateColors(editingLightColors) { copy(cardBgColorArgb = c) } } }

                ColorSwatchPickerRow(
                    label = "Bottom Bar Pill Background",
                    selectedColorArgb = activeScheme.bottomBarBgColorArgb,
                    presets = DashboardDefaults.SURFACE_COLOR_PRESETS
                ) { c -> onUpdateSettings { updateColors(editingLightColors) { copy(bottomBarBgColorArgb = c) } } }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Group 1: Weather
            ExpandableStyleGroupHeader("Weather", expandWeatherStyle) { expandWeatherStyle = !expandWeatherStyle }
            if (expandWeatherStyle) {
                SizeSliderRow("Temperature Size", "${settings.weatherTempTextSp}sp", settings.weatherTempTextSp.toFloat(), 14f..32f) {
                    onUpdateSettings { copy(weatherTempTextSp = it.roundToInt()) }
                }
                ColorSwatchPickerRow("Temperature Color", activeScheme.weatherTempColorArgb, DashboardDefaults.TEXT_COLOR_PRESETS) { c ->
                    onUpdateSettings { updateColors(editingLightColors) { copy(weatherTempColorArgb = c) } }
                }
                SizeSliderRow("Location & Info Size", "${settings.weatherInfoTextSp}sp", settings.weatherInfoTextSp.toFloat(), 8f..18f) {
                    onUpdateSettings { copy(weatherInfoTextSp = it.roundToInt()) }
                }
                ColorSwatchPickerRow("Location & Info Color", activeScheme.weatherInfoColorArgb, DashboardDefaults.TEXT_COLOR_PRESETS) { c ->
                    onUpdateSettings { updateColors(editingLightColors) { copy(weatherInfoColorArgb = c) } }
                }
                SizeSliderRow("Weather Icon Size", "${settings.weatherIconSizeDp}dp", settings.weatherIconSizeDp.toFloat(), 18f..52f) {
                    onUpdateSettings { copy(weatherIconSizeDp = it.roundToInt()) }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Group 2: Calendar
            ExpandableStyleGroupHeader("Calendar", expandCalendarStyle) { expandCalendarStyle = !expandCalendarStyle }
            if (expandCalendarStyle) {
                SizeSliderRow("Date Header Size", "${settings.calendarDateTextSp}sp", settings.calendarDateTextSp.toFloat(), 9f..20f) {
                    onUpdateSettings { copy(calendarDateTextSp = it.roundToInt()) }
                }
                ColorSwatchPickerRow("Date Header Color", activeScheme.calendarDateColorArgb, DashboardDefaults.TEXT_COLOR_PRESETS) { c ->
                    onUpdateSettings { updateColors(editingLightColors) { copy(calendarDateColorArgb = c) } }
                }
                SizeSliderRow("Events Text Size", "${settings.calendarEventTextSp}sp", settings.calendarEventTextSp.toFloat(), 8f..18f) {
                    onUpdateSettings { copy(calendarEventTextSp = it.roundToInt()) }
                }
                ColorSwatchPickerRow("Events Text Color", activeScheme.calendarEventColorArgb, DashboardDefaults.TEXT_COLOR_PRESETS) { c ->
                    onUpdateSettings { updateColors(editingLightColors) { copy(calendarEventColorArgb = c) } }
                }
                SizeSliderRow("Calendar Icon Size", "${settings.calendarIconSizeDp}dp", settings.calendarIconSizeDp.toFloat(), 10f..26f) {
                    onUpdateSettings { copy(calendarIconSizeDp = it.roundToInt()) }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Group 3: Notifications
            ExpandableStyleGroupHeader("Notifications", expandNotifStyle) { expandNotifStyle = !expandNotifStyle }
            if (expandNotifStyle) {
                SizeSliderRow("Title Size", "${settings.notifTitleTextSp}sp", settings.notifTitleTextSp.toFloat(), 9f..20f) {
                    onUpdateSettings { copy(notifTitleTextSp = it.roundToInt()) }
                }
                ColorSwatchPickerRow("Title Color", activeScheme.notifTitleColorArgb, DashboardDefaults.TEXT_COLOR_PRESETS) { c ->
                    onUpdateSettings { updateColors(editingLightColors) { copy(notifTitleColorArgb = c) } }
                }
                SizeSliderRow("Body Size", "${settings.notifBodyTextSp}sp", settings.notifBodyTextSp.toFloat(), 8f..18f) {
                    onUpdateSettings { copy(notifBodyTextSp = it.roundToInt()) }
                }
                ColorSwatchPickerRow("Body Color", activeScheme.notifBodyColorArgb, DashboardDefaults.TEXT_COLOR_PRESETS) { c ->
                    onUpdateSettings { updateColors(editingLightColors) { copy(notifBodyColorArgb = c) } }
                }
                SizeSliderRow("App Name & Time Size", "${settings.notifMetaTextSp}sp", settings.notifMetaTextSp.toFloat(), 8f..16f) {
                    onUpdateSettings { copy(notifMetaTextSp = it.roundToInt()) }
                }
                ColorSwatchPickerRow("App Name & Time Color", activeScheme.notifMetaColorArgb, DashboardDefaults.TEXT_COLOR_PRESETS) { c ->
                    onUpdateSettings { updateColors(editingLightColors) { copy(notifMetaColorArgb = c) } }
                }
                SizeSliderRow("App Icon Size", "${settings.notifAppIconSizeDp}dp", settings.notifAppIconSizeDp.toFloat(), 14f..40f) {
                    onUpdateSettings { copy(notifAppIconSizeDp = it.roundToInt()) }
                }
                SizeSliderRow("Snooze / Dismiss & Media Icon Size", "${settings.notifQuickPillIconSizeDp}dp", settings.notifQuickPillIconSizeDp.toFloat(), 14f..32f) {
                    onUpdateSettings { copy(notifQuickPillIconSizeDp = it.roundToInt()) }
                }
                SizeSliderRow("Album Art / Avatar Size", "${settings.notifLargeIconSizeDp}dp", settings.notifLargeIconSizeDp.toFloat(), 24f..64f) {
                    onUpdateSettings { copy(notifLargeIconSizeDp = it.roundToInt()) }
                }
                SizeSliderRow("Big Picture Height", "${settings.notifBigPictureHeightDp}dp", settings.notifBigPictureHeightDp.toFloat(), 64f..220f) {
                    onUpdateSettings { copy(notifBigPictureHeightDp = it.roundToInt()) }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Group 4: Notification Action Buttons
            ExpandableStyleGroupHeader("Notification Action Buttons", expandActionStyle) { expandActionStyle = !expandActionStyle }
            if (expandActionStyle) {
                SizeSliderRow("Action Button Text Size", "${settings.notifActionTextSp}sp", settings.notifActionTextSp.toFloat(), 8f..16f) {
                    onUpdateSettings { copy(notifActionTextSp = it.roundToInt()) }
                }
                ColorSwatchPickerRow("Action Button Text / Media Icon Color", activeScheme.notifActionTextColorArgb, DashboardDefaults.TEXT_COLOR_PRESETS) { c ->
                    onUpdateSettings { updateColors(editingLightColors) { copy(notifActionTextColorArgb = c) } }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Group 5: Bottom Action Bar
            ExpandableStyleGroupHeader("Bottom Action Bar", expandBottomBarStyle) { expandBottomBarStyle = !expandBottomBarStyle }
            if (expandBottomBarStyle) {
                SizeSliderRow("Count Text Size", "${settings.bottomBarTextSp}sp", settings.bottomBarTextSp.toFloat(), 8f..16f) {
                    onUpdateSettings { copy(bottomBarTextSp = it.roundToInt()) }
                }
                ColorSwatchPickerRow("History & Settings Icons Color", activeScheme.bottomBarColorArgb, DashboardDefaults.TEXT_COLOR_PRESETS) { c ->
                    onUpdateSettings { updateColors(editingLightColors) { copy(bottomBarColorArgb = c) } }
                }
                SizeSliderRow("Bottom Bar Icon Size", "${settings.bottomBarIconSizeDp}dp", settings.bottomBarIconSizeDp.toFloat(), 12f..28f) {
                    onUpdateSettings { copy(bottomBarIconSizeDp = it.roundToInt()) }
                }
            }
        }

        SectionCard {
            Text(
                text = "Notifications & History",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            ToggleSettingRow(
                title = "Show complete notification text",
                subtitle = "Expand full multi-line body & chat messages instead of 2-line preview",
                checked = settings.showFullNotificationText
            ) { onUpdateSettings { copy(showFullNotificationText = it) } }

            ToggleSettingRow(
                title = "Hide ongoing / persistent notifications",
                subtitle = "Media, calls & rules with 'Force show' still appear",
                checked = settings.hideOngoingNotifications
            ) { onUpdateSettings { copy(hideOngoingNotifications = it) } }

            ToggleSettingRow("Show Reply, Media & Action buttons", settings.showNotificationActions) {
                onUpdateSettings { copy(showNotificationActions = it) }
            }
            ToggleSettingRow("Show Snooze button", settings.showSnoozeButton) {
                onUpdateSettings { copy(showSnoozeButton = it) }
            }

            Text(
                text = "Snooze + Dismiss pill side",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickPillPosition.entries.forEach { pos ->
                    FilterChip(
                        selected = settings.quickPillPosition == pos,
                        onClick = { onUpdateSettings { copy(quickPillPosition = pos) } },
                        label = { Text(pos.label) }
                    )
                }
            }

            StepperSettingRow(
                title = "Default snooze duration",
                valueLabel = DashboardDefaults.formatSnoozeLabel(settings.defaultSnoozeMinutes),
                onDecrement = {
                    onUpdateSettings {
                        copy(defaultSnoozeMinutes = (defaultSnoozeMinutes - 5).coerceAtLeast(DashboardDefaults.MIN_SNOOZE_MINUTES))
                    }
                },
                onIncrement = {
                    onUpdateSettings {
                        copy(defaultSnoozeMinutes = (defaultSnoozeMinutes + 5).coerceAtMost(DashboardDefaults.MAX_SNOOZE_MINUTES))
                    }
                }
            )

            StepperSettingRow(
                title = "Max visible notifications",
                valueLabel = "${settings.maxVisibleNotifications}",
                onDecrement = {
                    onUpdateSettings {
                        copy(maxVisibleNotifications = (maxVisibleNotifications - 1).coerceAtLeast(DashboardDefaults.MIN_NOTIF_COUNT))
                    }
                },
                onIncrement = {
                    onUpdateSettings {
                        copy(maxVisibleNotifications = (maxVisibleNotifications + 1).coerceAtMost(DashboardDefaults.MAX_NOTIF_COUNT))
                    }
                }
            )

            ToggleSettingRow("Record Notification History", settings.notificationHistoryEnabled) {
                onUpdateSettings { copy(notificationHistoryEnabled = it) }
            }

            StepperSettingRow(
                title = "History retention limit",
                valueLabel = "${settings.notificationHistoryLimit}",
                onDecrement = {
                    onUpdateSettings {
                        copy(notificationHistoryLimit = (notificationHistoryLimit - 25).coerceAtLeast(DashboardDefaults.MIN_HISTORY_LIMIT))
                    }
                },
                onIncrement = {
                    onUpdateSettings {
                        copy(notificationHistoryLimit = (notificationHistoryLimit + 25).coerceAtMost(DashboardDefaults.MAX_HISTORY_LIMIT))
                    }
                }
            )
        }
    }
}

@Composable
private fun ExpandableStyleGroupHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Icon(
            painter = painterResource(if (expanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down),
            contentDescription = if (expanded) "Collapse" else "Expand",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ColorSwatchPickerRow(
    label: String,
    selectedColorArgb: Int?,
    presets: List<Int>,
    onSelect: (Int?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isAuto = selectedColorArgb == null
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isAuto) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        width = if (isAuto) 1.5.dp else 1.dp,
                        color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable { onSelect(null) }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Auto",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isAuto) FontWeight.Bold else FontWeight.Medium
                )
            }
            presets.forEach { argb ->
                val selected = selectedColorArgb == argb
                Box(
                    modifier = Modifier
                        .size(if (selected) 28.dp else 24.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        )
                        .clickable { onSelect(argb) }
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
    }
}

@Composable
private fun SizeSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps
        )
    }
}
