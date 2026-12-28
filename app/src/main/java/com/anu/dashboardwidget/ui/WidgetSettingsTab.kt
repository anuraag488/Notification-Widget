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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.DashboardSettings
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
                text = "Visible Sections",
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

            Text(
                text = "Background Opacity: ${settings.backgroundOpacityPercent}%",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = settings.backgroundOpacityPercent.toFloat(),
                onValueChange = { v -> onUpdateSettings { copy(backgroundOpacityPercent = v.roundToInt()) } },
                valueRange = 0f..100f
            )

            Text(
                text = "Corner Radius: ${settings.cornerRadiusDp}dp",
                style = MaterialTheme.typography.bodyMedium
            )
            Slider(
                value = settings.cornerRadiusDp.toFloat(),
                onValueChange = { v -> onUpdateSettings { copy(cornerRadiusDp = v.roundToInt()) } },
                valueRange = 0f..32f
            )

            ToggleSettingRow("Show Subtle Border", settings.showWidgetBorder) {
                onUpdateSettings { copy(showWidgetBorder = it) }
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
                title = "Hide ongoing / persistent notifications",
                subtitle = "Rules with 'Force show' can override this",
                checked = settings.hideOngoingNotifications
            ) { onUpdateSettings { copy(hideOngoingNotifications = it) } }

            ToggleSettingRow("Show Reply & Action buttons", settings.showNotificationActions) {
                onUpdateSettings { copy(showNotificationActions = it) }
            }
            ToggleSettingRow("Show Snooze button", settings.showSnoozeButton) {
                onUpdateSettings { copy(showSnoozeButton = it) }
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
