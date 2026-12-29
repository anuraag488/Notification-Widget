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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import com.anu.dashboardwidget.model.WidgetThemeMode
import kotlin.math.roundToInt

private enum class ColorTarget(
    val label: String,
    val isSurface: Boolean
) {
    WIDGET_BG("Widget Background Color", true),
    CARD_BG("Card Background Color", true),
    BOTTOM_BAR_BG("Bottom Bar Pill Background", true),
    WEATHER_TEMP("Temperature Color", false),
    WEATHER_INFO("Location & Info Color", false),
    CALENDAR_DATE("Date Header Color", false),
    CALENDAR_EVENT("Events Text Color", false),
    NOTIF_TITLE("Title Color", false),
    NOTIF_BODY("Body Color", false),
    NOTIF_META("App Name & Time Color", false),
    NOTIF_ACTION_TEXT("Action Button & Media Icon Color", false),
    BOTTOM_BAR_ICONS("History & Settings Icons Color", false);

    fun read(settings: DashboardSettings, forLight: Boolean): Int? {
        val s = settings.activeColors(forLight)
        return when (this) {
            WIDGET_BG -> s.widgetBgColorArgb
            CARD_BG -> s.cardBgColorArgb
            BOTTOM_BAR_BG -> s.bottomBarBgColorArgb
            WEATHER_TEMP -> s.weatherTempColorArgb
            WEATHER_INFO -> s.weatherInfoColorArgb
            CALENDAR_DATE -> s.calendarDateColorArgb
            CALENDAR_EVENT -> s.calendarEventColorArgb
            NOTIF_TITLE -> s.notifTitleColorArgb
            NOTIF_BODY -> s.notifBodyColorArgb
            NOTIF_META -> s.notifMetaColorArgb
            NOTIF_ACTION_TEXT -> s.notifActionTextColorArgb
            BOTTOM_BAR_ICONS -> s.bottomBarColorArgb
        }
    }

    fun write(settings: DashboardSettings, forLight: Boolean, value: Int?): DashboardSettings =
        settings.updateColors(forLight) {
            when (this@ColorTarget) {
                WIDGET_BG -> copy(widgetBgColorArgb = value)
                CARD_BG -> copy(cardBgColorArgb = value)
                BOTTOM_BAR_BG -> copy(bottomBarBgColorArgb = value)
                WEATHER_TEMP -> copy(weatherTempColorArgb = value)
                WEATHER_INFO -> copy(weatherInfoColorArgb = value)
                CALENDAR_DATE -> copy(calendarDateColorArgb = value)
                CALENDAR_EVENT -> copy(calendarEventColorArgb = value)
                NOTIF_TITLE -> copy(notifTitleColorArgb = value)
                NOTIF_BODY -> copy(notifBodyColorArgb = value)
                NOTIF_META -> copy(notifMetaColorArgb = value)
                NOTIF_ACTION_TEXT -> copy(notifActionTextColorArgb = value)
                BOTTOM_BAR_ICONS -> copy(bottomBarColorArgb = value)
            }
        }
}

@Composable
fun WidgetSettingsTabContent(
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onExportBackup: (() -> Unit)? = null,
    onRestoreBackup: (() -> Unit)? = null
) {
    var activeColorDialog by remember { mutableStateOf<ColorTarget?>(null) }
    var expandSurfacesStyle by remember { mutableStateOf(true) }
    var expandWeatherStyle by remember { mutableStateOf(false) }
    var expandCalendarStyle by remember { mutableStateOf(false) }
    var expandNotifStyle by remember { mutableStateOf(false) }
    var expandActionStyle by remember { mutableStateOf(false) }
    var expandBottomBarStyle by remember { mutableStateOf(false) }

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
                DualColorSettingRow(
                    target = ColorTarget.WIDGET_BG,
                    settings = settings,
                    onEdit = { activeColorDialog = ColorTarget.WIDGET_BG },
                    onReset = {
                        onUpdateSettings {
                            ColorTarget.WIDGET_BG.write(
                                ColorTarget.WIDGET_BG.write(this, false, null),
                                true,
                                null
                            )
                        }
                    }
                )

                SizeSliderRow(
                    label = "Background Opacity",
                    valueText = "${settings.backgroundOpacityPercent}%",
                    value = settings.backgroundOpacityPercent.toFloat(),
                    defaultValue = 82f,
                    range = 0f..100f,
                    onValueChange = { v -> onUpdateSettings { copy(backgroundOpacityPercent = v.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(backgroundOpacityPercent = 82) } }
                )

                SizeSliderRow(
                    label = "Widget Corner Radius",
                    valueText = "${settings.cornerRadiusDp}dp",
                    value = settings.cornerRadiusDp.toFloat(),
                    defaultValue = 20f,
                    range = 0f..32f,
                    onValueChange = { v -> onUpdateSettings { copy(cornerRadiusDp = v.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(cornerRadiusDp = 20) } }
                )

                ToggleSettingRow("Show Subtle Border", settings.showWidgetBorder) {
                    onUpdateSettings { copy(showWidgetBorder = it) }
                }
            }

            SizeSliderRow(
                label = "Card Corner Radius",
                valueText = "${settings.cardCornerRadiusDp}dp",
                value = settings.cardCornerRadiusDp.toFloat(),
                defaultValue = DashboardDefaults.DEFAULT_CARD_CORNER_DP.toFloat(),
                range = DashboardDefaults.MIN_CARD_CORNER_DP.toFloat()..DashboardDefaults.MAX_CARD_CORNER_DP.toFloat(),
                steps = ((DashboardDefaults.MAX_CARD_CORNER_DP - DashboardDefaults.MIN_CARD_CORNER_DP) / 4) - 1,
                onValueChange = { v ->
                    val snapped = ((v / 4f).roundToInt() * 4).coerceIn(
                        DashboardDefaults.MIN_CARD_CORNER_DP,
                        DashboardDefaults.MAX_CARD_CORNER_DP
                    )
                    onUpdateSettings { copy(cardCornerRadiusDp = snapped) }
                },
                onReset = { onUpdateSettings { copy(cardCornerRadiusDp = DashboardDefaults.DEFAULT_CARD_CORNER_DP) } }
            )
        }

        // Grouped Text Size, Light & Dark Colors (Dual Dialog), and Image/Icon Size controls
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Text Size, Colors & Image Size",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(onClick = { onUpdateSettings { resetSizesToDefaults().resetColorsToDefaults() } }) {
                    Text("Reset All")
                }
            }
            Text(
                text = "Tap any color row to edit both Dark & Light colors together",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Group 0: Surfaces
            ExpandableStyleGroupHeader("Surfaces", expandSurfacesStyle) { expandSurfacesStyle = !expandSurfacesStyle }
            if (expandSurfacesStyle) {
                listOf(ColorTarget.WIDGET_BG, ColorTarget.CARD_BG, ColorTarget.BOTTOM_BAR_BG).forEach { target ->
                    DualColorSettingRow(
                        target = target,
                        settings = settings,
                        onEdit = { activeColorDialog = target },
                        onReset = {
                            onUpdateSettings {
                                target.write(target.write(this, false, null), true, null)
                            }
                        }
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Group 1: Weather
            ExpandableStyleGroupHeader("Weather", expandWeatherStyle) { expandWeatherStyle = !expandWeatherStyle }
            if (expandWeatherStyle) {
                SizeSliderRow(
                    label = "Temperature Size",
                    valueText = "${settings.weatherTempTextSp}sp",
                    value = settings.weatherTempTextSp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_WEATHER_TEMP_SP.toFloat(),
                    range = 14f..32f,
                    onValueChange = { onUpdateSettings { copy(weatherTempTextSp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(weatherTempTextSp = DashboardDefaults.DEFAULT_WEATHER_TEMP_SP) } }
                )
                DualColorSettingRow(
                    target = ColorTarget.WEATHER_TEMP,
                    settings = settings,
                    onEdit = { activeColorDialog = ColorTarget.WEATHER_TEMP },
                    onReset = { onUpdateSettings { ColorTarget.WEATHER_TEMP.write(ColorTarget.WEATHER_TEMP.write(this, false, null), true, null) } }
                )
                SizeSliderRow(
                    label = "Location & Info Size",
                    valueText = "${settings.weatherInfoTextSp}sp",
                    value = settings.weatherInfoTextSp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_WEATHER_INFO_SP.toFloat(),
                    range = 8f..18f,
                    onValueChange = { onUpdateSettings { copy(weatherInfoTextSp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(weatherInfoTextSp = DashboardDefaults.DEFAULT_WEATHER_INFO_SP) } }
                )
                DualColorSettingRow(
                    target = ColorTarget.WEATHER_INFO,
                    settings = settings,
                    onEdit = { activeColorDialog = ColorTarget.WEATHER_INFO },
                    onReset = { onUpdateSettings { ColorTarget.WEATHER_INFO.write(ColorTarget.WEATHER_INFO.write(this, false, null), true, null) } }
                )
                SizeSliderRow(
                    label = "Weather Icon Size",
                    valueText = "${settings.weatherIconSizeDp}dp",
                    value = settings.weatherIconSizeDp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_WEATHER_ICON_DP.toFloat(),
                    range = 18f..52f,
                    onValueChange = { onUpdateSettings { copy(weatherIconSizeDp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(weatherIconSizeDp = DashboardDefaults.DEFAULT_WEATHER_ICON_DP) } }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Group 2: Calendar
            ExpandableStyleGroupHeader("Calendar", expandCalendarStyle) { expandCalendarStyle = !expandCalendarStyle }
            if (expandCalendarStyle) {
                SizeSliderRow(
                    label = "Date Header Size",
                    valueText = "${settings.calendarDateTextSp}sp",
                    value = settings.calendarDateTextSp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_CALENDAR_DATE_SP.toFloat(),
                    range = 9f..20f,
                    onValueChange = { onUpdateSettings { copy(calendarDateTextSp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(calendarDateTextSp = DashboardDefaults.DEFAULT_CALENDAR_DATE_SP) } }
                )
                DualColorSettingRow(
                    target = ColorTarget.CALENDAR_DATE,
                    settings = settings,
                    onEdit = { activeColorDialog = ColorTarget.CALENDAR_DATE },
                    onReset = { onUpdateSettings { ColorTarget.CALENDAR_DATE.write(ColorTarget.CALENDAR_DATE.write(this, false, null), true, null) } }
                )
                SizeSliderRow(
                    label = "Events Text Size",
                    valueText = "${settings.calendarEventTextSp}sp",
                    value = settings.calendarEventTextSp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_CALENDAR_EVENT_SP.toFloat(),
                    range = 8f..18f,
                    onValueChange = { onUpdateSettings { copy(calendarEventTextSp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(calendarEventTextSp = DashboardDefaults.DEFAULT_CALENDAR_EVENT_SP) } }
                )
                DualColorSettingRow(
                    target = ColorTarget.CALENDAR_EVENT,
                    settings = settings,
                    onEdit = { activeColorDialog = ColorTarget.CALENDAR_EVENT },
                    onReset = { onUpdateSettings { ColorTarget.CALENDAR_EVENT.write(ColorTarget.CALENDAR_EVENT.write(this, false, null), true, null) } }
                )
                SizeSliderRow(
                    label = "Calendar Icon Size",
                    valueText = "${settings.calendarIconSizeDp}dp",
                    value = settings.calendarIconSizeDp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_CALENDAR_ICON_DP.toFloat(),
                    range = 10f..26f,
                    onValueChange = { onUpdateSettings { copy(calendarIconSizeDp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(calendarIconSizeDp = DashboardDefaults.DEFAULT_CALENDAR_ICON_DP) } }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Group 3: Notifications
            ExpandableStyleGroupHeader("Notifications", expandNotifStyle) { expandNotifStyle = !expandNotifStyle }
            if (expandNotifStyle) {
                SizeSliderRow(
                    label = "Title Size",
                    valueText = "${settings.notifTitleTextSp}sp",
                    value = settings.notifTitleTextSp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_NOTIF_TITLE_SP.toFloat(),
                    range = 9f..20f,
                    onValueChange = { onUpdateSettings { copy(notifTitleTextSp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(notifTitleTextSp = DashboardDefaults.DEFAULT_NOTIF_TITLE_SP) } }
                )
                DualColorSettingRow(
                    target = ColorTarget.NOTIF_TITLE,
                    settings = settings,
                    onEdit = { activeColorDialog = ColorTarget.NOTIF_TITLE },
                    onReset = { onUpdateSettings { ColorTarget.NOTIF_TITLE.write(ColorTarget.NOTIF_TITLE.write(this, false, null), true, null) } }
                )
                SizeSliderRow(
                    label = "Body Size",
                    valueText = "${settings.notifBodyTextSp}sp",
                    value = settings.notifBodyTextSp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_NOTIF_BODY_SP.toFloat(),
                    range = 8f..18f,
                    onValueChange = { onUpdateSettings { copy(notifBodyTextSp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(notifBodyTextSp = DashboardDefaults.DEFAULT_NOTIF_BODY_SP) } }
                )
                DualColorSettingRow(
                    target = ColorTarget.NOTIF_BODY,
                    settings = settings,
                    onEdit = { activeColorDialog = ColorTarget.NOTIF_BODY },
                    onReset = { onUpdateSettings { ColorTarget.NOTIF_BODY.write(ColorTarget.NOTIF_BODY.write(this, false, null), true, null) } }
                )
                SizeSliderRow(
                    label = "App Name & Time Size",
                    valueText = "${settings.notifMetaTextSp}sp",
                    value = settings.notifMetaTextSp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_NOTIF_META_SP.toFloat(),
                    range = 8f..16f,
                    onValueChange = { onUpdateSettings { copy(notifMetaTextSp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(notifMetaTextSp = DashboardDefaults.DEFAULT_NOTIF_META_SP) } }
                )
                DualColorSettingRow(
                    target = ColorTarget.NOTIF_META,
                    settings = settings,
                    onEdit = { activeColorDialog = ColorTarget.NOTIF_META },
                    onReset = { onUpdateSettings { ColorTarget.NOTIF_META.write(ColorTarget.NOTIF_META.write(this, false, null), true, null) } }
                )
                SizeSliderRow(
                    label = "App Icon Size",
                    valueText = "${settings.notifAppIconSizeDp}dp",
                    value = settings.notifAppIconSizeDp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_NOTIF_APP_ICON_DP.toFloat(),
                    range = 14f..40f,
                    onValueChange = { onUpdateSettings { copy(notifAppIconSizeDp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(notifAppIconSizeDp = DashboardDefaults.DEFAULT_NOTIF_APP_ICON_DP) } }
                )
                SizeSliderRow(
                    label = "Snooze / Dismiss & Media Icon Size",
                    valueText = "${settings.notifQuickPillIconSizeDp}dp",
                    value = settings.notifQuickPillIconSizeDp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_NOTIF_PILL_ICON_DP.toFloat(),
                    range = 14f..32f,
                    onValueChange = { onUpdateSettings { copy(notifQuickPillIconSizeDp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(notifQuickPillIconSizeDp = DashboardDefaults.DEFAULT_NOTIF_PILL_ICON_DP) } }
                )
                SizeSliderRow(
                    label = "Album Art / Avatar Size",
                    valueText = "${settings.notifLargeIconSizeDp}dp",
                    value = settings.notifLargeIconSizeDp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_NOTIF_LARGE_ICON_DP.toFloat(),
                    range = 24f..64f,
                    onValueChange = { onUpdateSettings { copy(notifLargeIconSizeDp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(notifLargeIconSizeDp = DashboardDefaults.DEFAULT_NOTIF_LARGE_ICON_DP) } }
                )
                SizeSliderRow(
                    label = "Big Picture Height",
                    valueText = "${settings.notifBigPictureHeightDp}dp",
                    value = settings.notifBigPictureHeightDp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP.toFloat(),
                    range = 64f..220f,
                    onValueChange = { onUpdateSettings { copy(notifBigPictureHeightDp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(notifBigPictureHeightDp = DashboardDefaults.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP) } }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Group 4: Notification Action Buttons
            ExpandableStyleGroupHeader("Notification Action Buttons", expandActionStyle) { expandActionStyle = !expandActionStyle }
            if (expandActionStyle) {
                SizeSliderRow(
                    label = "Action Button Text Size",
                    valueText = "${settings.notifActionTextSp}sp",
                    value = settings.notifActionTextSp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_NOTIF_ACTION_SP.toFloat(),
                    range = 8f..16f,
                    onValueChange = { onUpdateSettings { copy(notifActionTextSp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(notifActionTextSp = DashboardDefaults.DEFAULT_NOTIF_ACTION_SP) } }
                )
                DualColorSettingRow(
                    target = ColorTarget.NOTIF_ACTION_TEXT,
                    settings = settings,
                    onEdit = { activeColorDialog = ColorTarget.NOTIF_ACTION_TEXT },
                    onReset = { onUpdateSettings { ColorTarget.NOTIF_ACTION_TEXT.write(ColorTarget.NOTIF_ACTION_TEXT.write(this, false, null), true, null) } }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Group 5: Bottom Action Bar
            ExpandableStyleGroupHeader("Bottom Action Bar", expandBottomBarStyle) { expandBottomBarStyle = !expandBottomBarStyle }
            if (expandBottomBarStyle) {
                SizeSliderRow(
                    label = "Count Text Size",
                    valueText = "${settings.bottomBarTextSp}sp",
                    value = settings.bottomBarTextSp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_BOTTOM_BAR_SP.toFloat(),
                    range = 8f..16f,
                    onValueChange = { onUpdateSettings { copy(bottomBarTextSp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(bottomBarTextSp = DashboardDefaults.DEFAULT_BOTTOM_BAR_SP) } }
                )
                DualColorSettingRow(
                    target = ColorTarget.BOTTOM_BAR_ICONS,
                    settings = settings,
                    onEdit = { activeColorDialog = ColorTarget.BOTTOM_BAR_ICONS },
                    onReset = { onUpdateSettings { ColorTarget.BOTTOM_BAR_ICONS.write(ColorTarget.BOTTOM_BAR_ICONS.write(this, false, null), true, null) } }
                )
                SizeSliderRow(
                    label = "Bottom Bar Icon Size",
                    valueText = "${settings.bottomBarIconSizeDp}dp",
                    value = settings.bottomBarIconSizeDp.toFloat(),
                    defaultValue = DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_DP.toFloat(),
                    range = 12f..28f,
                    onValueChange = { onUpdateSettings { copy(bottomBarIconSizeDp = it.roundToInt()) } },
                    onReset = { onUpdateSettings { copy(bottomBarIconSizeDp = DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_DP) } }
                )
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

        if (onExportBackup != null && onRestoreBackup != null) {
            SectionCard {
                Text(
                    text = "Backup & Restore",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Save or restore all widget appearance, Light/Dark colors, sizes, weather config, rules, and notification history as a JSON file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onExportBackup,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(painterResource(R.drawable.ic_backup), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Backup")
                    }
                    OutlinedButton(
                        onClick = onRestoreBackup,
                        modifier = Modifier.weight(1f)
                    ) {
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
                onUpdateSettings {
                    target.write(target.write(this, false, newDark), true, newLight)
                }
                activeColorDialog = null
            },
            onDismiss = { activeColorDialog = null }
        )
    }
}

@Composable
private fun DualColorSettingRow(
    target: ColorTarget,
    settings: DashboardSettings,
    onEdit: () -> Unit,
    onReset: () -> Unit
) {
    val darkColor = target.read(settings, forLight = false)
    val lightColor = target.read(settings, forLight = true)
    val hasCustom = darkColor != null || lightColor != null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onEdit)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = target.label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        MiniThemeSwatchBadge("D", darkColor)
        MiniThemeSwatchBadge("L", lightColor)
        if (hasCustom) {
            IconButton(onClick = onReset, modifier = Modifier.size(28.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_reset),
                    contentDescription = "Reset ${target.label}",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun MiniThemeSwatchBadge(
    tag: String,
    colorArgb: Int?
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = tag,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold
        )
        if (colorArgb != null) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color(colorArgb))
                    .border(0.75.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
        } else {
            Text(
                text = "Auto",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DualThemeColorDialog(
    title: String,
    darkColorArgb: Int?,
    lightColorArgb: Int?,
    presets: List<Int>,
    onSave: (darkColor: Int?, lightColor: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var draftDark by remember(title, darkColorArgb) { mutableStateOf(darkColorArgb) }
    var draftLight by remember(title, lightColorArgb) { mutableStateOf(lightColorArgb) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SingleThemeColorSection(
                    heading = "Dark Theme Color",
                    currentColorArgb = draftDark,
                    presets = presets,
                    onChange = { draftDark = it }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                SingleThemeColorSection(
                    heading = "Light Theme Color",
                    currentColorArgb = draftLight,
                    presets = presets,
                    onChange = { draftLight = it }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(onClick = { onSave(draftDark, draftLight) }) { Text("Apply") }
        }
    )
}

@Composable
private fun SingleThemeColorSection(
    heading: String,
    currentColorArgb: Int?,
    presets: List<Int>,
    onChange: (Int?) -> Unit
) {
    var hexText by remember(currentColorArgb) {
        mutableStateOf(
            currentColorArgb?.let { String.format("#%06X", it and 0x00FFFFFF) }.orEmpty()
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = heading,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (currentColorArgb != null) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color(currentColorArgb))
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
                }
            }
            if (currentColorArgb != null) {
                TextButton(
                    onClick = { onChange(null) },
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isAuto = currentColorArgb == null
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isAuto) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        width = if (isAuto) 1.5.dp else 1.dp,
                        color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable { onChange(null) }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Auto",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isAuto) FontWeight.Bold else FontWeight.Medium
                )
            }
            presets.forEach { argb ->
                val selected = currentColorArgb == argb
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
                        .clickable { onChange(argb) }
                )
            }
        }

        OutlinedTextField(
            value = hexText,
            onValueChange = { input ->
                val cleaned = input.uppercase().filter { it == '#' || it in '0'..'9' || it in 'A'..'F' }.take(7)
                hexText = cleaned
                parseHexColorOrNull(cleaned)?.let { onChange(it) }
            },
            label = { Text("Custom Hex (e.g. #141822)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun parseHexColorOrNull(raw: String): Int? {
    val clean = raw.removePrefix("#")
    if (clean.length != 6) return null
    val rgb = clean.toIntOrNull(16) ?: return null
    return (0xFF shl 24) or rgb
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
private fun SizeSliderRow(
    label: String,
    valueText: String,
    value: Float,
    defaultValue: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
    onReset: () -> Unit
) {
    val isModified = value.roundToInt() != defaultValue.roundToInt()
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            if (isModified) {
                IconButton(onClick = onReset, modifier = Modifier.size(28.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_reset),
                        contentDescription = "Reset $label",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps
        )
    }
}
