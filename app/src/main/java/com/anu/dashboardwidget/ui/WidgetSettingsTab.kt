package com.anu.dashboardwidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
                subtitle = "Disable for transparent floating cards directly on wallpaper",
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

        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Individual Text Sizes",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(onClick = { onUpdateSettings { resetSizesToDefaults() } }) {
                    Text("Reset All")
                }
            }

            SizeSliderRow("Weather Temperature", "${settings.weatherTempTextSp}sp", settings.weatherTempTextSp.toFloat(), 14f..32f) {
                onUpdateSettings { copy(weatherTempTextSp = it.roundToInt()) }
            }
            SizeSliderRow("Weather Location & Details", "${settings.weatherInfoTextSp}sp", settings.weatherInfoTextSp.toFloat(), 8f..18f) {
                onUpdateSettings { copy(weatherInfoTextSp = it.roundToInt()) }
            }
            SizeSliderRow("Calendar Date Header", "${settings.calendarDateTextSp}sp", settings.calendarDateTextSp.toFloat(), 9f..20f) {
                onUpdateSettings { copy(calendarDateTextSp = it.roundToInt()) }
            }
            SizeSliderRow("Calendar Events", "${settings.calendarEventTextSp}sp", settings.calendarEventTextSp.toFloat(), 8f..18f) {
                onUpdateSettings { copy(calendarEventTextSp = it.roundToInt()) }
            }
            SizeSliderRow("Notification Title", "${settings.notifTitleTextSp}sp", settings.notifTitleTextSp.toFloat(), 9f..20f) {
                onUpdateSettings { copy(notifTitleTextSp = it.roundToInt()) }
            }
            SizeSliderRow("Notification Body", "${settings.notifBodyTextSp}sp", settings.notifBodyTextSp.toFloat(), 8f..18f) {
                onUpdateSettings { copy(notifBodyTextSp = it.roundToInt()) }
            }
            SizeSliderRow("App Name, Time & Chips", "${settings.notifMetaTextSp}sp", settings.notifMetaTextSp.toFloat(), 8f..16f) {
                onUpdateSettings { copy(notifMetaTextSp = it.roundToInt()) }
            }
            SizeSliderRow("Bottom Bar Labels", "${settings.bottomBarTextSp}sp", settings.bottomBarTextSp.toFloat(), 8f..16f) {
                onUpdateSettings { copy(bottomBarTextSp = it.roundToInt()) }
            }
        }

        SectionCard {
            Text(
                text = "Individual Image & Icon Sizes",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            SizeSliderRow("Weather Condition Icon", "${settings.weatherIconSizeDp}dp", settings.weatherIconSizeDp.toFloat(), 18f..52f) {
                onUpdateSettings { copy(weatherIconSizeDp = it.roundToInt()) }
            }
            SizeSliderRow("Calendar Icon", "${settings.calendarIconSizeDp}dp", settings.calendarIconSizeDp.toFloat(), 10f..26f) {
                onUpdateSettings { copy(calendarIconSizeDp = it.roundToInt()) }
            }
            SizeSliderRow("Notification App Icon", "${settings.notifAppIconSizeDp}dp", settings.notifAppIconSizeDp.toFloat(), 14f..40f) {
                onUpdateSettings { copy(notifAppIconSizeDp = it.roundToInt()) }
            }
            SizeSliderRow("Snooze / Dismiss & Media Icons", "${settings.notifQuickPillIconSizeDp}dp", settings.notifQuickPillIconSizeDp.toFloat(), 14f..32f) {
                onUpdateSettings { copy(notifQuickPillIconSizeDp = it.roundToInt()) }
            }
            SizeSliderRow("Album Art / Avatar Thumbnail", "${settings.notifLargeIconSizeDp}dp", settings.notifLargeIconSizeDp.toFloat(), 24f..64f) {
                onUpdateSettings { copy(notifLargeIconSizeDp = it.roundToInt()) }
            }
            SizeSliderRow("Big Picture Preview Height", "${settings.notifBigPictureHeightDp}dp", settings.notifBigPictureHeightDp.toFloat(), 64f..220f) {
                onUpdateSettings { copy(notifBigPictureHeightDp = it.roundToInt()) }
            }
            SizeSliderRow("Bottom Bar Icons", "${settings.bottomBarIconSizeDp}dp", settings.bottomBarIconSizeDp.toFloat(), 12f..28f) {
                onUpdateSettings { copy(bottomBarIconSizeDp = it.roundToInt()) }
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
