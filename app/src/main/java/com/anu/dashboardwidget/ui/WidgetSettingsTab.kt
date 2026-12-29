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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.WidgetAccentOption
import com.anu.dashboardwidget.model.WidgetColorScheme
import com.anu.dashboardwidget.model.WidgetThemeMode
import kotlin.math.roundToInt

private enum class ColorTarget(
    val label: String,
    val isSurface: Boolean,
    val get: (WidgetColorScheme) -> Int?,
    val set: WidgetColorScheme.(Int?) -> WidgetColorScheme
) {
    WIDGET_BG("Widget Background Color", true, { it.widgetBgColorArgb }, { copy(widgetBgColorArgb = it) }),
    CARD_BG("Card Background Color", true, { it.cardBgColorArgb }, { copy(cardBgColorArgb = it) }),
    BOTTOM_BAR_BG("Bottom Bar Pill Background", true, { it.bottomBarBgColorArgb }, { copy(bottomBarBgColorArgb = it) }),
    WEATHER_TEMP("Temperature Color", false, { it.weatherTempColorArgb }, { copy(weatherTempColorArgb = it) }),
    WEATHER_INFO("Location & Info Color", false, { it.weatherInfoColorArgb }, { copy(weatherInfoColorArgb = it) }),
    CALENDAR_DATE("Date Header Color", false, { it.calendarDateColorArgb }, { copy(calendarDateColorArgb = it) }),
    CALENDAR_EVENT("Events Text Color", false, { it.calendarEventColorArgb }, { copy(calendarEventColorArgb = it) }),
    NOTIF_TITLE("Title Color", false, { it.notifTitleColorArgb }, { copy(notifTitleColorArgb = it) }),
    NOTIF_BODY("Body Color", false, { it.notifBodyColorArgb }, { copy(notifBodyColorArgb = it) }),
    NOTIF_META("App Name & Time Color", false, { it.notifMetaColorArgb }, { copy(notifMetaColorArgb = it) }),
    NOTIF_ACTION_TEXT("Action Button & Media Icon Color", false, { it.notifActionTextColorArgb }, { copy(notifActionTextColorArgb = it) }),
    MORE_NOTIFS("\"N more\" Text Color", false, { it.moreNotifsColorArgb }, { copy(moreNotifsColorArgb = it) }),
    EMPTY_NOTIFS("\"No Notifications\" Text Color", false, { it.emptyNotifsColorArgb }, { copy(emptyNotifsColorArgb = it) }),
    BOTTOM_BAR_ICONS("History & Settings Icons Color", false, { it.bottomBarColorArgb }, { copy(bottomBarColorArgb = it) });

    fun read(settings: DashboardSettings, forLight: Boolean): Int? = get(settings.activeColors(forLight))
    fun write(settings: DashboardSettings, forLight: Boolean, value: Int?): DashboardSettings =
        settings.updateColors(forLight) { set(value) }
    fun resetBoth(settings: DashboardSettings): DashboardSettings =
        write(write(settings, false, null), true, null)
}

private sealed interface StyleControl {
    data class SliderControl(
        val label: String,
        val unit: String,
        val defaultVal: Int,
        val range: IntRange,
        val stepSize: Int = 1,
        val pillAtMax: Boolean = false,
        val get: (DashboardSettings) -> Int,
        val set: DashboardSettings.(Int) -> DashboardSettings
    ) : StyleControl

    data class ColorControl(val target: ColorTarget) : StyleControl

    data class TextControl(
        val label: String,
        val placeholder: String,
        val defaultVal: String,
        val maxLength: Int = 60,
        val get: (DashboardSettings) -> String,
        val set: DashboardSettings.(String) -> DashboardSettings
    ) : StyleControl
}

private data class StyleGroup(val title: String, val controls: List<StyleControl>)

private val STYLE_GROUPS: List<StyleGroup> = listOf(
    StyleGroup(
        "Surfaces",
        listOf(
            StyleControl.ColorControl(ColorTarget.WIDGET_BG),
            StyleControl.ColorControl(ColorTarget.CARD_BG),
            StyleControl.ColorControl(ColorTarget.BOTTOM_BAR_BG)
        )
    ),
    StyleGroup(
        "Spacing & Padding",
        listOf(
            StyleControl.SliderControl("Widget Outer Padding (Horizontal)", "dp", DashboardDefaults.DEFAULT_WIDGET_PADDING_H_DP, 0..20, get = { it.widgetPaddingHorizontalDp }, set = { copy(widgetPaddingHorizontalDp = it) }),
            StyleControl.SliderControl("Widget Outer Padding (Vertical)", "dp", DashboardDefaults.DEFAULT_WIDGET_PADDING_V_DP, 0..20, get = { it.widgetPaddingVerticalDp }, set = { copy(widgetPaddingVerticalDp = it) }),
            StyleControl.SliderControl("Space Between Cards", "dp", DashboardDefaults.DEFAULT_CARD_SPACING_DP, 0..16, get = { it.cardSpacingDp }, set = { copy(cardSpacingDp = it) }),
            StyleControl.SliderControl("Notification Card Padding (Horizontal)", "dp", DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_H_DP, 4..18, get = { it.notifCardPaddingHorizontalDp }, set = { copy(notifCardPaddingHorizontalDp = it) }),
            StyleControl.SliderControl("Notification Card Padding (Vertical)", "dp", DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_V_DP, 2..16, get = { it.notifCardPaddingVerticalDp }, set = { copy(notifCardPaddingVerticalDp = it) }),
            StyleControl.SliderControl("Action Button Row Padding", "dp", DashboardDefaults.DEFAULT_NOTIF_ACTION_ROW_PADDING_V_DP, 0..12, get = { it.notifActionRowPaddingVerticalDp }, set = { copy(notifActionRowPaddingVerticalDp = it) }),
            StyleControl.SliderControl("Weather & Calendar Padding (Horizontal)", "dp", DashboardDefaults.DEFAULT_WC_CARD_PADDING_H_DP, 4..18, get = { it.wcCardPaddingHorizontalDp }, set = { copy(wcCardPaddingHorizontalDp = it) }),
            StyleControl.SliderControl("Weather & Calendar Padding (Vertical)", "dp", DashboardDefaults.DEFAULT_WC_CARD_PADDING_V_DP, 2..16, get = { it.wcCardPaddingVerticalDp }, set = { copy(wcCardPaddingVerticalDp = it) }),
            StyleControl.SliderControl("Bottom Bar Top Spacing", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_TOP_SPACING_DP, 0..16, get = { it.bottomBarTopSpacingDp }, set = { copy(bottomBarTopSpacingDp = it) }),
            StyleControl.SliderControl("Bottom Bar Icon Spacing", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_SPACING_DP, 0..18, get = { it.bottomBarIconSpacingDp }, set = { copy(bottomBarIconSpacingDp = it) })
        )
    ),
    StyleGroup(
        "Weather",
        listOf(
            StyleControl.SliderControl("Temperature Size", "sp", DashboardDefaults.DEFAULT_WEATHER_TEMP_SP, 14..32, get = { it.weatherTempTextSp }, set = { copy(weatherTempTextSp = it) }),
            StyleControl.ColorControl(ColorTarget.WEATHER_TEMP),
            StyleControl.SliderControl("Location & Info Size", "sp", DashboardDefaults.DEFAULT_WEATHER_INFO_SP, 8..18, get = { it.weatherInfoTextSp }, set = { copy(weatherInfoTextSp = it) }),
            StyleControl.ColorControl(ColorTarget.WEATHER_INFO),
            StyleControl.SliderControl("Weather Icon Size", "dp", DashboardDefaults.DEFAULT_WEATHER_ICON_DP, 18..52, get = { it.weatherIconSizeDp }, set = { copy(weatherIconSizeDp = it) })
        )
    ),
    StyleGroup(
        "Calendar",
        listOf(
            StyleControl.SliderControl("Date Header Size", "sp", DashboardDefaults.DEFAULT_CALENDAR_DATE_SP, 9..20, get = { it.calendarDateTextSp }, set = { copy(calendarDateTextSp = it) }),
            StyleControl.ColorControl(ColorTarget.CALENDAR_DATE),
            StyleControl.SliderControl("Events Text Size", "sp", DashboardDefaults.DEFAULT_CALENDAR_EVENT_SP, 8..18, get = { it.calendarEventTextSp }, set = { copy(calendarEventTextSp = it) }),
            StyleControl.ColorControl(ColorTarget.CALENDAR_EVENT),
            StyleControl.SliderControl("Calendar Icon Size", "dp", DashboardDefaults.DEFAULT_CALENDAR_ICON_DP, 10..26, get = { it.calendarIconSizeDp }, set = { copy(calendarIconSizeDp = it) })
        )
    ),
    StyleGroup(
        "Notifications",
        listOf(
            StyleControl.SliderControl("Title Size", "sp", DashboardDefaults.DEFAULT_NOTIF_TITLE_SP, 9..20, get = { it.notifTitleTextSp }, set = { copy(notifTitleTextSp = it) }),
            StyleControl.ColorControl(ColorTarget.NOTIF_TITLE),
            StyleControl.SliderControl("Body Size", "sp", DashboardDefaults.DEFAULT_NOTIF_BODY_SP, 8..18, get = { it.notifBodyTextSp }, set = { copy(notifBodyTextSp = it) }),
            StyleControl.ColorControl(ColorTarget.NOTIF_BODY),
            StyleControl.SliderControl("App Name & Time Size", "sp", DashboardDefaults.DEFAULT_NOTIF_META_SP, 8..16, get = { it.notifMetaTextSp }, set = { copy(notifMetaTextSp = it) }),
            StyleControl.ColorControl(ColorTarget.NOTIF_META),
            StyleControl.SliderControl("App Icon Size", "dp", DashboardDefaults.DEFAULT_NOTIF_APP_ICON_DP, 14..40, get = { it.notifAppIconSizeDp }, set = { copy(notifAppIconSizeDp = it) }),
            StyleControl.SliderControl("Close / Snooze Button Size", "dp", DashboardDefaults.DEFAULT_NOTIF_PILL_ICON_DP, 14..36, get = { it.notifQuickPillIconSizeDp }, set = { copy(notifQuickPillIconSizeDp = it) }),
            StyleControl.SliderControl("Close / Snooze Corner Radius", "dp", DashboardDefaults.DEFAULT_NOTIF_PILL_CORNER_DP, DashboardDefaults.MIN_CARD_CORNER_DP..DashboardDefaults.MAX_CARD_CORNER_DP, stepSize = 4, get = { it.notifQuickPillCornerRadiusDp }, set = { copy(notifQuickPillCornerRadiusDp = it) }),
            StyleControl.SliderControl("Media Controls Icon Size", "dp", DashboardDefaults.DEFAULT_MEDIA_ICON_DP, 20..44, get = { it.mediaControlIconSizeDp }, set = { copy(mediaControlIconSizeDp = it) }),
            StyleControl.SliderControl("Album Art / Avatar Size", "dp", DashboardDefaults.DEFAULT_NOTIF_LARGE_ICON_DP, 24..64, get = { it.notifLargeIconSizeDp }, set = { copy(notifLargeIconSizeDp = it) }),
            StyleControl.SliderControl("Big Picture Height", "dp", DashboardDefaults.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP, 64..220, get = { it.notifBigPictureHeightDp }, set = { copy(notifBigPictureHeightDp = it) }),
            StyleControl.SliderControl("\"N more\" Text Size", "sp", DashboardDefaults.DEFAULT_MORE_NOTIFS_SP, 8..20, get = { it.moreNotifsTextSp }, set = { copy(moreNotifsTextSp = it) }),
            StyleControl.ColorControl(ColorTarget.MORE_NOTIFS),
            StyleControl.TextControl(
                label = "\"No Notifications\" Text",
                placeholder = DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT,
                defaultVal = DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT,
                get = { it.emptyNotifsText },
                set = { copy(emptyNotifsText = it) }
            ),
            StyleControl.SliderControl(
                label = "\"No Notifications\" Text Size",
                unit = "sp",
                defaultVal = DashboardDefaults.DEFAULT_EMPTY_NOTIFS_SP,
                range = 8..24,
                get = { it.emptyNotifsTextSp },
                set = { copy(emptyNotifsTextSp = it) }
            ),
            StyleControl.ColorControl(ColorTarget.EMPTY_NOTIFS)
        )
    ),
    StyleGroup(
        "Notification Action Buttons",
        listOf(
            StyleControl.SliderControl("Action Button Text Size", "sp", DashboardDefaults.DEFAULT_NOTIF_ACTION_SP, 8..16, get = { it.notifActionTextSp }, set = { copy(notifActionTextSp = it) }),
            StyleControl.SliderControl("Action Button Icon Size", "dp", DashboardDefaults.DEFAULT_NOTIF_ACTION_ICON_DP, 10..24, get = { it.notifActionIconSizeDp }, set = { copy(notifActionIconSizeDp = it) }),
            StyleControl.ColorControl(ColorTarget.NOTIF_ACTION_TEXT)
        )
    ),
    StyleGroup(
        "Bottom Action Bar",
        listOf(
            StyleControl.SliderControl("Count Text Size", "sp", DashboardDefaults.DEFAULT_BOTTOM_BAR_SP, 8..22, get = { it.bottomBarTextSp }, set = { copy(bottomBarTextSp = it) }),
            StyleControl.ColorControl(ColorTarget.BOTTOM_BAR_ICONS),
            StyleControl.SliderControl("Bottom Bar Icon Size", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_DP, 12..34, get = { it.bottomBarIconSizeDp }, set = { copy(bottomBarIconSizeDp = it) }),
            StyleControl.SliderControl("Bottom Bar Corner Radius", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_CORNER_DP, DashboardDefaults.MIN_CARD_CORNER_DP..DashboardDefaults.MAX_CARD_CORNER_DP, stepSize = 4, pillAtMax = true, get = { it.bottomBarCornerRadiusDp }, set = { copy(bottomBarCornerRadiusDp = it) })
        )
    )
)

@Composable
fun WidgetSettingsTabContent(
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onExportBackup: (() -> Unit)? = null,
    onRestoreBackup: (() -> Unit)? = null
) {
    var activeColorDialog by remember { mutableStateOf<ColorTarget?>(null) }
    val expandedGroups = remember { mutableStateMapOf("Surfaces" to true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard {
            Text("Visible Sections & Layout", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            ToggleSettingRow("Weather & Date Header", settings.showWeatherSection) { onUpdateSettings { copy(showWeatherSection = it) } }
            ToggleSettingRow("Upcoming Calendar Events", settings.showCalendarSection) { onUpdateSettings { copy(showCalendarSection = it) } }
            ToggleSettingRow(
                title = "Pin Weather & Calendar at top",
                subtitle = "Keep the 50/50 card fixed while notifications scroll",
                checked = settings.pinWeatherCalendarToTop
            ) { onUpdateSettings { copy(pinWeatherCalendarToTop = it) } }
            ToggleSettingRow("Notifications List", settings.showNotificationsSection) { onUpdateSettings { copy(showNotificationsSection = it) } }
        }

        SectionCard {
            Text("Widget Appearance", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WidgetThemeMode.entries.forEach { mode ->
                    FilterChip(selected = settings.themeMode == mode, onClick = { onUpdateSettings { copy(themeMode = mode) } }, label = { Text(mode.label) })
                }
            }

            Text("Accent Color", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .horizontalScroll(rememberScrollState()),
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
            ) { onUpdateSettings { copy(showWidgetBackground = it) } }

            if (settings.showWidgetBackground) {
                RenderSliderControl(
                    StyleControl.SliderControl("Background Opacity", "%", 82, 0..100, get = { it.backgroundOpacityPercent }, set = { copy(backgroundOpacityPercent = it) }),
                    settings,
                    onUpdateSettings
                )
                RenderSliderControl(
                    StyleControl.SliderControl("Widget Corner Radius", "dp", 20, 0..32, get = { it.cornerRadiusDp }, set = { copy(cornerRadiusDp = it) }),
                    settings,
                    onUpdateSettings
                )
                ToggleSettingRow("Show Subtle Border", settings.showWidgetBorder) { onUpdateSettings { copy(showWidgetBorder = it) } }
            }

            RenderSliderControl(
                StyleControl.SliderControl(
                    "Card Corner Radius",
                    "dp",
                    DashboardDefaults.DEFAULT_CARD_CORNER_DP,
                    DashboardDefaults.MIN_CARD_CORNER_DP..DashboardDefaults.MAX_CARD_CORNER_DP,
                    stepSize = 4,
                    get = { it.cardCornerRadiusDp },
                    set = { copy(cardCornerRadiusDp = it) }
                ),
                settings,
                onUpdateSettings
            )
        }

        SectionCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Sizes, Spacing & Colors", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = { onUpdateSettings { resetSizesToDefaults().resetColorsToDefaults().copy(emptyNotifsText = DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT) } }) { Text("Reset All") }
            }
            Text("Tap any color row to edit both Dark & Light colors together", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            STYLE_GROUPS.forEachIndexed { idx, group ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                val expanded = expandedGroups[group.title] == true
                ExpandableStyleGroupHeader(group.title, expanded) { expandedGroups[group.title] = !expanded }
                if (expanded) {
                    group.controls.forEach { control ->
                        when (control) {
                            is StyleControl.SliderControl -> RenderSliderControl(control, settings, onUpdateSettings)
                            is StyleControl.TextControl -> RenderTextControl(control, settings, onUpdateSettings)
                            is StyleControl.ColorControl -> {
                                if (control.target != ColorTarget.WIDGET_BG || settings.showWidgetBackground) {
                                    DualColorSettingRow(
                                        target = control.target,
                                        settings = settings,
                                        onEdit = { activeColorDialog = control.target },
                                        onUpdateSettings = onUpdateSettings
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        SectionCard {
            Text("Notifications & History", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            ToggleSettingRow("Show complete notification text", settings.showFullNotificationText, "Expand full multi-line body & chat messages instead of 2-line preview") {
                onUpdateSettings { copy(showFullNotificationText = it) }
            }
            ToggleSettingRow("Hide ongoing / persistent notifications", settings.hideOngoingNotifications, "Media, calls & rules with 'Force show' still appear") {
                onUpdateSettings { copy(hideOngoingNotifications = it) }
            }
            ToggleSettingRow("Show Reply, Media & Action buttons", settings.showNotificationActions) { onUpdateSettings { copy(showNotificationActions = it) } }
            if (settings.showNotificationActions) {
                ToggleSettingRow(
                    title = "Show action button icons",
                    checked = settings.showNotificationActionIcons,
                    subtitle = "Display each button's icon next to its label when the app provides one"
                ) { onUpdateSettings { copy(showNotificationActionIcons = it) } }
            }
            ToggleSettingRow("Show Snooze button", settings.showSnoozeButton) { onUpdateSettings { copy(showSnoozeButton = it) } }

            Text("Snooze + Dismiss pill side", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickPillPosition.entries.forEach { pos ->
                    FilterChip(selected = settings.quickPillPosition == pos, onClick = { onUpdateSettings { copy(quickPillPosition = pos) } }, label = { Text(pos.label) })
                }
            }

            StepperSettingRow(
                title = "Default snooze duration",
                valueLabel = DashboardDefaults.formatSnoozeLabel(settings.defaultSnoozeMinutes),
                onDecrement = { onUpdateSettings { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes - 5).coerceAtLeast(DashboardDefaults.MIN_SNOOZE_MINUTES)) } },
                onIncrement = { onUpdateSettings { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes + 5).coerceAtMost(DashboardDefaults.MAX_SNOOZE_MINUTES)) } }
            )
            StepperSettingRow(
                title = "Max visible notifications",
                valueLabel = "${settings.maxVisibleNotifications}",
                onDecrement = { onUpdateSettings { copy(maxVisibleNotifications = (maxVisibleNotifications - 1).coerceAtLeast(DashboardDefaults.MIN_NOTIF_COUNT)) } },
                onIncrement = { onUpdateSettings { copy(maxVisibleNotifications = (maxVisibleNotifications + 1).coerceAtMost(DashboardDefaults.MAX_NOTIF_COUNT)) } }
            )
            ToggleSettingRow("Record Notification History", settings.notificationHistoryEnabled) { onUpdateSettings { copy(notificationHistoryEnabled = it) } }
            StepperSettingRow(
                title = "History retention limit",
                valueLabel = "${settings.notificationHistoryLimit}",
                onDecrement = { onUpdateSettings { copy(notificationHistoryLimit = (notificationHistoryLimit - 25).coerceAtLeast(DashboardDefaults.MIN_HISTORY_LIMIT)) } },
                onIncrement = { onUpdateSettings { copy(notificationHistoryLimit = (notificationHistoryLimit + 25).coerceAtMost(DashboardDefaults.MAX_HISTORY_LIMIT)) } }
            )
        }

        if (onExportBackup != null && onRestoreBackup != null) {
            SectionCard {
                Text("Backup & Restore", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = "Save or restore all widget appearance, Light/Dark colors, sizes, weather config, rules, and notification history as a JSON file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onExportBackup, modifier = Modifier.weight(1f)) {
                        Icon(painterResource(R.drawable.ic_backup), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Backup")
                    }
                    OutlinedButton(onClick = onRestoreBackup, modifier = Modifier.weight(1f)) {
                        Icon(painterResource(R.drawable.ic_restore), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore")
                    }
                }
            }
        }
    }

    activeColorDialog?.let { target ->
        DualThemeColorDialog(
            title = target.label,
            darkColorArgb = target.read(settings, forLight = false),
            lightColorArgb = target.read(settings, forLight = true),
            presets = if (target.isSurface) DashboardDefaults.SURFACE_COLOR_PRESETS else DashboardDefaults.TEXT_COLOR_PRESETS,
            onSave = { newDark, newLight ->
                onUpdateSettings { target.write(target.write(this, false, newDark), true, newLight) }
                activeColorDialog = null
            },
            onDismiss = { activeColorDialog = null }
        )
    }
}

@Composable
private fun RenderSliderControl(
    spec: StyleControl.SliderControl,
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val current = spec.get(settings)
    val valueText = if (spec.pillAtMax && current >= spec.range.last) "Pill" else "$current${spec.unit}"
    val steps = if (spec.stepSize > 1) ((spec.range.last - spec.range.first) / spec.stepSize) - 1 else 0
    val isModified = current != spec.defaultVal

    Column {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = spec.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text(text = valueText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            if (isModified) {
                IconButton(onClick = { onUpdateSettings { spec.set(this, spec.defaultVal) } }, modifier = Modifier.size(28.dp)) {
                    Icon(painterResource(R.drawable.ic_reset), contentDescription = "Reset ${spec.label}", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                }
            }
        }
        Slider(
            value = current.toFloat().coerceIn(spec.range.first.toFloat(), spec.range.last.toFloat()),
            onValueChange = { raw ->
                val snapped = if (spec.stepSize > 1) {
                    ((raw / spec.stepSize).roundToInt() * spec.stepSize).coerceIn(spec.range)
                } else {
                    raw.roundToInt().coerceIn(spec.range)
                }
                if (snapped != current) onUpdateSettings { spec.set(this, snapped) }
            },
            valueRange = spec.range.first.toFloat()..spec.range.last.toFloat(),
            steps = steps
        )
    }
}

@Composable
private fun DualColorSettingRow(
    target: ColorTarget,
    settings: DashboardSettings,
    onEdit: () -> Unit,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val darkColor = target.read(settings, forLight = false)
    val lightColor = target.read(settings, forLight = true)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onEdit)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = target.label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        MiniThemeSwatchBadge("D", darkColor)
        MiniThemeSwatchBadge("L", lightColor)
        if (darkColor != null || lightColor != null) {
            IconButton(onClick = { onUpdateSettings { target.resetBoth(this) } }, modifier = Modifier.size(28.dp)) {
                Icon(painterResource(R.drawable.ic_reset), contentDescription = "Reset ${target.label}", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun MiniThemeSwatchBadge(tag: String, colorArgb: Int?) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = tag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
        if (colorArgb != null) {
            Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(Color(colorArgb)).border(0.75.dp, MaterialTheme.colorScheme.outline, CircleShape))
        } else {
            Text(text = "Auto", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ExpandableStyleGroupHeader(title: String, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Icon(
            painter = painterResource(if (expanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down),
            contentDescription = if (expanded) "Collapse" else "Expand",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun RenderTextControl(
    spec: StyleControl.TextControl,
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val current = spec.get(settings)
    val isModified = current != spec.defaultVal
    OutlinedTextField(
        value = current,
        onValueChange = { next ->
            val trimmedLen = next.take(spec.maxLength)
            if (trimmedLen != current) onUpdateSettings { spec.set(this, trimmedLen) }
        },
        label = { Text(spec.label) },
        placeholder = { Text(spec.placeholder) },
        singleLine = true,
        trailingIcon = if (isModified) {
            {
                IconButton(onClick = { onUpdateSettings { spec.set(this, spec.defaultVal) } }) {
                    Icon(
                        painterResource(R.drawable.ic_reset),
                        contentDescription = "Reset ${spec.label}",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth()
    )
}
