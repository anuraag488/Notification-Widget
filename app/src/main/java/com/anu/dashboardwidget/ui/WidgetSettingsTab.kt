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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.WidgetAccentOption
import com.anu.dashboardwidget.model.WidgetColorScheme
import com.anu.dashboardwidget.model.WidgetFontFamily
import com.anu.dashboardwidget.model.WidgetTextStyle
import com.anu.dashboardwidget.model.WidgetThemeMode
import kotlin.math.roundToInt

private enum class SettingsSectionTab(val label: String) {
    LAYOUT("Layout"),
    TEXT("Text"),
    COLORS("Colors"),
    ICONS("Icons"),
    BEHAVIOR("Behavior")
}

private enum class ColorTarget(
    val label: String,
    val isSurface: Boolean,
    val get: (WidgetColorScheme) -> Int?,
    val set: WidgetColorScheme.(Int?) -> WidgetColorScheme
) {
    WIDGET_BG("Widget Background", true, { it.widgetBgColorArgb }, { copy(widgetBgColorArgb = it) }),
    CARD_BG("Card Background", true, { it.cardBgColorArgb }, { copy(cardBgColorArgb = it) }),
    BOTTOM_BAR_BG("Bottom Bar Pill Background", true, { it.bottomBarBgColorArgb }, { copy(bottomBarBgColorArgb = it) }),
    WEATHER_TEMP("Temperature", false, { it.weatherTempColorArgb }, { copy(weatherTempColorArgb = it) }),
    WEATHER_INFO("Location & Weather Info", false, { it.weatherInfoColorArgb }, { copy(weatherInfoColorArgb = it) }),
    CALENDAR_DATE("Date Header", false, { it.calendarDateColorArgb }, { copy(calendarDateColorArgb = it) }),
    CALENDAR_EVENT("Calendar Events", false, { it.calendarEventColorArgb }, { copy(calendarEventColorArgb = it) }),
    NOTIF_TITLE("Notification Title", false, { it.notifTitleColorArgb }, { copy(notifTitleColorArgb = it) }),
    NOTIF_BODY("Notification Body", false, { it.notifBodyColorArgb }, { copy(notifBodyColorArgb = it) }),
    NOTIF_META("App Name & Time", false, { it.notifMetaColorArgb }, { copy(notifMetaColorArgb = it) }),
    NOTIF_ACTION_TEXT("Action Buttons & Media Icons", false, { it.notifActionTextColorArgb }, { copy(notifActionTextColorArgb = it) }),
    MORE_NOTIFS("\"N more\" Text", false, { it.moreNotifsColorArgb }, { copy(moreNotifsColorArgb = it) }),
    EMPTY_NOTIFS("\"No Notifications\" Text", false, { it.emptyNotifsColorArgb }, { copy(emptyNotifsColorArgb = it) }),
    BOTTOM_BAR_ICONS("History & Settings Icons", false, { it.bottomBarColorArgb }, { copy(bottomBarColorArgb = it) });

    fun read(settings: DashboardSettings, forLight: Boolean): Int? = get(settings.activeColors(forLight))
    fun write(settings: DashboardSettings, forLight: Boolean, value: Int?): DashboardSettings =
        settings.updateColors(forLight) { set(value) }
    fun resetBoth(settings: DashboardSettings): DashboardSettings =
        write(write(settings, false, null), true, null)
}

private data class SliderSpec(
    val label: String,
    val unit: String,
    val defaultVal: Int,
    val range: IntRange,
    val stepSize: Int = 1,
    val pillAtMax: Boolean = false,
    val get: (DashboardSettings) -> Int,
    val set: DashboardSettings.(Int) -> DashboardSettings
)

private data class TextStyleSpec(
    val label: String,
    val defaultVal: WidgetTextStyle,
    val get: (DashboardSettings) -> WidgetTextStyle,
    val set: DashboardSettings.(WidgetTextStyle) -> DashboardSettings
)

internal fun WidgetFontFamily.toComposeFontFamily(): FontFamily = when (this) {
    WidgetFontFamily.SANS_SERIF, WidgetFontFamily.CONDENSED, WidgetFontFamily.LIGHT -> FontFamily.SansSerif
    WidgetFontFamily.SERIF -> FontFamily.Serif
    WidgetFontFamily.MONOSPACE -> FontFamily.Monospace
    WidgetFontFamily.SYSTEM -> FontFamily.Default
}

internal fun WidgetTextStyle.toComposeWeight(fontFamily: WidgetFontFamily): FontWeight = when (this) {
    WidgetTextStyle.REGULAR, WidgetTextStyle.ITALIC ->
        if (fontFamily == WidgetFontFamily.LIGHT) FontWeight.Light else FontWeight.Normal
    WidgetTextStyle.MEDIUM ->
        if (fontFamily == WidgetFontFamily.LIGHT) FontWeight.Normal else FontWeight.Medium
    WidgetTextStyle.BOLD, WidgetTextStyle.BOLD_ITALIC -> FontWeight.Bold
}

internal fun WidgetTextStyle.toComposeFontStyle(): FontStyle = when (this) {
    WidgetTextStyle.ITALIC, WidgetTextStyle.BOLD_ITALIC -> FontStyle.Italic
    else -> FontStyle.Normal
}

@Composable
fun WidgetSettingsTabContent(
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    installedApps: List<InstalledAppEntry> = emptyList(),
    activeNotifications: List<ActiveNotificationItem> = emptyList(),
    onRequestLoadInstalledApps: (() -> Unit)? = null,
    onExportBackup: (() -> Unit)? = null,
    onRestoreBackup: (() -> Unit)? = null
) {
    var activeTab by rememberSaveable { mutableStateOf(SettingsSectionTab.LAYOUT) }
    var activeColorDialog by remember { mutableStateOf<ColorTarget?>(null) }
    var showExcludedAppsDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Pinned Category Pill Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsSectionTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label, maxLines = 1) }
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (activeTab) {
                SettingsSectionTab.LAYOUT -> LayoutSettingsPage(settings, onUpdateSettings)
                SettingsSectionTab.TEXT -> TypographySettingsPage(settings, onUpdateSettings)
                SettingsSectionTab.COLORS -> ColorsSettingsPage(
                    settings = settings,
                    onEditColor = { activeColorDialog = it },
                    onUpdateSettings = onUpdateSettings
                )
                SettingsSectionTab.ICONS -> IconsSettingsPage(settings, onUpdateSettings)
                SettingsSectionTab.BEHAVIOR -> BehaviorSettingsPage(
                    settings = settings,
                    installedApps = installedApps,
                    onOpenExcludedApps = {
                        onRequestLoadInstalledApps?.invoke()
                        showExcludedAppsDialog = true
                    },
                    onUpdateSettings = onUpdateSettings,
                    onExportBackup = onExportBackup,
                    onRestoreBackup = onRestoreBackup
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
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

    if (showExcludedAppsDialog) {
        ExcludedAppsPickerDialog(
            excludedPackages = settings.excludedPackages,
            installedApps = installedApps,
            activeNotifications = activeNotifications,
            onSave = { updated ->
                onUpdateSettings { copy(excludedPackages = updated) }
                showExcludedAppsDialog = false
            },
            onDismiss = { showExcludedAppsDialog = false }
        )
    }
}

@Composable
private fun LayoutSettingsPage(
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    SectionCard {
        Text("Visible Sections", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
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
        Text("Theme & Accent", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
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
    }

    SectionCard {
        Text("Background & Corners", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        ToggleSettingRow(
            title = "Show widget background",
            subtitle = "Disable for floating frosted cards directly on wallpaper",
            checked = settings.showWidgetBackground
        ) { onUpdateSettings { copy(showWidgetBackground = it) } }

        if (settings.showWidgetBackground) {
            RenderSlider(
                SliderSpec("Background Opacity", "%", 82, 0..100, get = { it.backgroundOpacityPercent }, set = { copy(backgroundOpacityPercent = it) }),
                settings,
                onUpdateSettings
            )
            RenderSlider(
                SliderSpec("Widget Corner Radius", "dp", 20, 0..32, get = { it.cornerRadiusDp }, set = { copy(cornerRadiusDp = it) }),
                settings,
                onUpdateSettings
            )
            ToggleSettingRow("Show Subtle Border", settings.showWidgetBorder) { onUpdateSettings { copy(showWidgetBorder = it) } }
        }

        RenderSlider(
            SliderSpec(
                "Card & Pill Opacity",
                "%",
                DashboardDefaults.DEFAULT_CARD_OPACITY_PERCENT,
                0..100,
                get = { it.cardOpacityPercent },
                set = { copy(cardOpacityPercent = it) }
            ),
            settings,
            onUpdateSettings
        )
        RenderSlider(
            SliderSpec(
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
        SectionHeaderWithReset("Spacing & Padding", "Reset") {
            onUpdateSettings { resetSpacingToDefaults() }
        }
        RenderSlider(SliderSpec("Widget Outer Padding (Horizontal)", "dp", DashboardDefaults.DEFAULT_WIDGET_PADDING_H_DP, 0..20, get = { it.widgetPaddingHorizontalDp }, set = { copy(widgetPaddingHorizontalDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Widget Outer Padding (Vertical)", "dp", DashboardDefaults.DEFAULT_WIDGET_PADDING_V_DP, 0..20, get = { it.widgetPaddingVerticalDp }, set = { copy(widgetPaddingVerticalDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Space Between Cards", "dp", DashboardDefaults.DEFAULT_CARD_SPACING_DP, 0..16, get = { it.cardSpacingDp }, set = { copy(cardSpacingDp = it) }), settings, onUpdateSettings)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        RenderSlider(SliderSpec("Notification Card Padding (Horizontal)", "dp", DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_H_DP, 4..18, get = { it.notifCardPaddingHorizontalDp }, set = { copy(notifCardPaddingHorizontalDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Notification Card Padding (Vertical)", "dp", DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_V_DP, 2..16, get = { it.notifCardPaddingVerticalDp }, set = { copy(notifCardPaddingVerticalDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Action Button Row Padding", "dp", DashboardDefaults.DEFAULT_NOTIF_ACTION_ROW_PADDING_V_DP, 0..12, get = { it.notifActionRowPaddingVerticalDp }, set = { copy(notifActionRowPaddingVerticalDp = it) }), settings, onUpdateSettings)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        RenderSlider(SliderSpec("Weather & Calendar Padding (Horizontal)", "dp", DashboardDefaults.DEFAULT_WC_CARD_PADDING_H_DP, 4..18, get = { it.wcCardPaddingHorizontalDp }, set = { copy(wcCardPaddingHorizontalDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Weather & Calendar Padding (Vertical)", "dp", DashboardDefaults.DEFAULT_WC_CARD_PADDING_V_DP, 2..16, get = { it.wcCardPaddingVerticalDp }, set = { copy(wcCardPaddingVerticalDp = it) }), settings, onUpdateSettings)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        RenderSlider(SliderSpec("Bottom Bar Top Spacing", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_TOP_SPACING_DP, 0..16, get = { it.bottomBarTopSpacingDp }, set = { copy(bottomBarTopSpacingDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Bottom Bar Icon Spacing", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_SPACING_DP, 0..18, get = { it.bottomBarIconSpacingDp }, set = { copy(bottomBarIconSpacingDp = it) }), settings, onUpdateSettings)
    }
}

@Composable
private fun TypographySettingsPage(
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val font = settings.widgetFontFamily
    val composeFont = font.toComposeFontFamily()

    SectionCard {
        SectionHeaderWithReset("Widget Font Family", "Reset All") {
            onUpdateSettings { resetTypographyToDefaults() }
        }
        Text(
            text = "Applied uniformly across the pinned card, notifications list & bottom bar",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WidgetFontFamily.entries.forEach { family ->
                FilterChip(
                    selected = font == family,
                    onClick = { onUpdateSettings { copy(widgetFontFamily = family) } },
                    label = {
                        Text(
                            text = family.label,
                            fontFamily = family.toComposeFontFamily(),
                            fontWeight = if (family == WidgetFontFamily.LIGHT) FontWeight.Light else FontWeight.Normal
                        )
                    }
                )
            }
        }
        // Live compact typeface specimen strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Regular", fontFamily = composeFont, fontWeight = WidgetTextStyle.REGULAR.toComposeWeight(font), fontSize = 12.sp)
            Text("Medium", fontFamily = composeFont, fontWeight = WidgetTextStyle.MEDIUM.toComposeWeight(font), fontSize = 12.sp)
            Text("Bold", fontFamily = composeFont, fontWeight = WidgetTextStyle.BOLD.toComposeWeight(font), fontSize = 12.sp)
            Text("Italic", fontFamily = composeFont, fontWeight = WidgetTextStyle.ITALIC.toComposeWeight(font), fontStyle = FontStyle.Italic, fontSize = 12.sp)
        }
    }

    SectionCard {
        Text("Weather Text", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        RenderSlider(SliderSpec("Temperature Size", "sp", DashboardDefaults.DEFAULT_WEATHER_TEMP_SP, 14..32, get = { it.weatherTempTextSp }, set = { copy(weatherTempTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Temperature Style", WidgetTextStyle.BOLD, { it.weatherTempStyle }, { copy(weatherTempStyle = it) }), settings, onUpdateSettings)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        RenderSlider(SliderSpec("Location & Info Size", "sp", DashboardDefaults.DEFAULT_WEATHER_INFO_SP, 8..18, get = { it.weatherInfoTextSp }, set = { copy(weatherInfoTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Location Style", WidgetTextStyle.MEDIUM, { it.weatherLocationStyle }, { copy(weatherLocationStyle = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Condition, Feels & Info Style", WidgetTextStyle.REGULAR, { it.weatherInfoStyle }, { copy(weatherInfoStyle = it) }), settings, onUpdateSettings)
    }

    SectionCard {
        Text("Calendar Text", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        RenderSlider(SliderSpec("Date Header Size", "sp", DashboardDefaults.DEFAULT_CALENDAR_DATE_SP, 9..20, get = { it.calendarDateTextSp }, set = { copy(calendarDateTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Date Header Style", WidgetTextStyle.BOLD, { it.calendarDateStyle }, { copy(calendarDateStyle = it) }), settings, onUpdateSettings)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        RenderSlider(SliderSpec("Events Size", "sp", DashboardDefaults.DEFAULT_CALENDAR_EVENT_SP, 8..18, get = { it.calendarEventTextSp }, set = { copy(calendarEventTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Event Title Style", WidgetTextStyle.MEDIUM, { it.calendarEventStyle }, { copy(calendarEventStyle = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Event Time Style", WidgetTextStyle.REGULAR, { it.calendarTimeStyle }, { copy(calendarTimeStyle = it) }), settings, onUpdateSettings)
    }

    SectionCard {
        Text("Notifications Text", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        RenderSlider(SliderSpec("Title Size", "sp", DashboardDefaults.DEFAULT_NOTIF_TITLE_SP, 9..20, get = { it.notifTitleTextSp }, set = { copy(notifTitleTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Title Style", WidgetTextStyle.BOLD, { it.notifTitleStyle }, { copy(notifTitleStyle = it) }), settings, onUpdateSettings)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        RenderSlider(SliderSpec("Body & Messages Size", "sp", DashboardDefaults.DEFAULT_NOTIF_BODY_SP, 8..18, get = { it.notifBodyTextSp }, set = { copy(notifBodyTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Body & Messages Style", WidgetTextStyle.REGULAR, { it.notifBodyStyle }, { copy(notifBodyStyle = it) }), settings, onUpdateSettings)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        RenderSlider(SliderSpec("App Name & Time Size", "sp", DashboardDefaults.DEFAULT_NOTIF_META_SP, 8..16, get = { it.notifMetaTextSp }, set = { copy(notifMetaTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("App Name & Time Style", WidgetTextStyle.MEDIUM, { it.notifMetaStyle }, { copy(notifMetaStyle = it) }), settings, onUpdateSettings)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        RenderSlider(SliderSpec("Action Buttons Size", "sp", DashboardDefaults.DEFAULT_NOTIF_ACTION_SP, 8..16, get = { it.notifActionTextSp }, set = { copy(notifActionTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Action Buttons Style", WidgetTextStyle.MEDIUM, { it.notifActionStyle }, { copy(notifActionStyle = it) }), settings, onUpdateSettings)
    }

    SectionCard {
        Text("Empty, Overflow & Bottom Bar Text", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        val emptyVal = settings.emptyNotifsText
        val emptyModified = emptyVal != DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT
        OutlinedTextField(
            value = emptyVal,
            onValueChange = { next ->
                val clipped = next.take(60)
                if (clipped != emptyVal) onUpdateSettings { copy(emptyNotifsText = clipped) }
            },
            label = { Text("\"No Notifications\" Text") },
            placeholder = { Text(DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT) },
            singleLine = true,
            trailingIcon = if (emptyModified) {
                {
                    IconButton(onClick = { onUpdateSettings { copy(emptyNotifsText = DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT) } }) {
                        Icon(painterResource(R.drawable.ic_reset), contentDescription = "Reset text", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    }
                }
            } else {
                null
            },
            modifier = Modifier.fillMaxWidth()
        )
        RenderSlider(SliderSpec("\"No Notifications\" Size", "sp", DashboardDefaults.DEFAULT_EMPTY_NOTIFS_SP, 8..24, get = { it.emptyNotifsTextSp }, set = { copy(emptyNotifsTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("\"No Notifications\" Style", WidgetTextStyle.REGULAR, { it.emptyNotifsStyle }, { copy(emptyNotifsStyle = it) }), settings, onUpdateSettings)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        RenderSlider(SliderSpec("\"N more\" Size", "sp", DashboardDefaults.DEFAULT_MORE_NOTIFS_SP, 8..20, get = { it.moreNotifsTextSp }, set = { copy(moreNotifsTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("\"N more\" Style", WidgetTextStyle.MEDIUM, { it.moreNotifsStyle }, { copy(moreNotifsStyle = it) }), settings, onUpdateSettings)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        RenderSlider(SliderSpec("Bottom Bar Count Size", "sp", DashboardDefaults.DEFAULT_BOTTOM_BAR_SP, 8..22, get = { it.bottomBarTextSp }, set = { copy(bottomBarTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Bottom Bar Count Style", WidgetTextStyle.BOLD, { it.bottomBarCountStyle }, { copy(bottomBarCountStyle = it) }), settings, onUpdateSettings)
    }
}

@Composable
private fun ColorsSettingsPage(
    settings: DashboardSettings,
    onEditColor: (ColorTarget) -> Unit,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    SectionCard {
        SectionHeaderWithReset("Surfaces", "Reset All") {
            onUpdateSettings { resetColorsToDefaults() }
        }
        Text(
            text = "Tap any row to customize Dark & Light mode colors independently",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (settings.showWidgetBackground) {
            DualColorSettingRow(ColorTarget.WIDGET_BG, settings, { onEditColor(ColorTarget.WIDGET_BG) }, onUpdateSettings)
        }
        DualColorSettingRow(ColorTarget.CARD_BG, settings, { onEditColor(ColorTarget.CARD_BG) }, onUpdateSettings)
        DualColorSettingRow(ColorTarget.BOTTOM_BAR_BG, settings, { onEditColor(ColorTarget.BOTTOM_BAR_BG) }, onUpdateSettings)
    }

    SectionCard {
        Text("Weather & Calendar Colors", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        DualColorSettingRow(ColorTarget.WEATHER_TEMP, settings, { onEditColor(ColorTarget.WEATHER_TEMP) }, onUpdateSettings)
        DualColorSettingRow(ColorTarget.WEATHER_INFO, settings, { onEditColor(ColorTarget.WEATHER_INFO) }, onUpdateSettings)
        DualColorSettingRow(ColorTarget.CALENDAR_DATE, settings, { onEditColor(ColorTarget.CALENDAR_DATE) }, onUpdateSettings)
        DualColorSettingRow(ColorTarget.CALENDAR_EVENT, settings, { onEditColor(ColorTarget.CALENDAR_EVENT) }, onUpdateSettings)
    }

    SectionCard {
        Text("Notifications Colors", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        DualColorSettingRow(ColorTarget.NOTIF_TITLE, settings, { onEditColor(ColorTarget.NOTIF_TITLE) }, onUpdateSettings)
        DualColorSettingRow(ColorTarget.NOTIF_BODY, settings, { onEditColor(ColorTarget.NOTIF_BODY) }, onUpdateSettings)
        DualColorSettingRow(ColorTarget.NOTIF_META, settings, { onEditColor(ColorTarget.NOTIF_META) }, onUpdateSettings)
        DualColorSettingRow(ColorTarget.NOTIF_ACTION_TEXT, settings, { onEditColor(ColorTarget.NOTIF_ACTION_TEXT) }, onUpdateSettings)
        DualColorSettingRow(ColorTarget.MORE_NOTIFS, settings, { onEditColor(ColorTarget.MORE_NOTIFS) }, onUpdateSettings)
        DualColorSettingRow(ColorTarget.EMPTY_NOTIFS, settings, { onEditColor(ColorTarget.EMPTY_NOTIFS) }, onUpdateSettings)
    }

    SectionCard {
        Text("Bottom Action Bar Colors", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        DualColorSettingRow(ColorTarget.BOTTOM_BAR_ICONS, settings, { onEditColor(ColorTarget.BOTTOM_BAR_ICONS) }, onUpdateSettings)
    }
}

@Composable
private fun IconsSettingsPage(
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    SectionCard {
        SectionHeaderWithReset("Weather & Calendar Icons", "Reset All") {
            onUpdateSettings { resetIconSizesToDefaults() }
        }
        RenderSlider(SliderSpec("Weather Icon Size", "dp", DashboardDefaults.DEFAULT_WEATHER_ICON_DP, 18..52, get = { it.weatherIconSizeDp }, set = { copy(weatherIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Calendar Icon Size", "dp", DashboardDefaults.DEFAULT_CALENDAR_ICON_DP, 10..26, get = { it.calendarIconSizeDp }, set = { copy(calendarIconSizeDp = it) }), settings, onUpdateSettings)
    }

    SectionCard {
        Text("Notification Icons & Media", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        RenderSlider(SliderSpec("App Icon Size", "dp", DashboardDefaults.DEFAULT_NOTIF_APP_ICON_DP, 14..40, get = { it.notifAppIconSizeDp }, set = { copy(notifAppIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Action Button Icon Size", "dp", DashboardDefaults.DEFAULT_NOTIF_ACTION_ICON_DP, 10..24, get = { it.notifActionIconSizeDp }, set = { copy(notifActionIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Close / Snooze Button Size", "dp", DashboardDefaults.DEFAULT_NOTIF_PILL_ICON_DP, 14..36, get = { it.notifQuickPillIconSizeDp }, set = { copy(notifQuickPillIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Close / Snooze Corner Radius", "dp", DashboardDefaults.DEFAULT_NOTIF_PILL_CORNER_DP, DashboardDefaults.MIN_CARD_CORNER_DP..DashboardDefaults.MAX_CARD_CORNER_DP, stepSize = 4, get = { it.notifQuickPillCornerRadiusDp }, set = { copy(notifQuickPillCornerRadiusDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Media Controls Icon Size", "dp", DashboardDefaults.DEFAULT_MEDIA_ICON_DP, 20..44, get = { it.mediaControlIconSizeDp }, set = { copy(mediaControlIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Album Art / Avatar Size", "dp", DashboardDefaults.DEFAULT_NOTIF_LARGE_ICON_DP, 24..64, get = { it.notifLargeIconSizeDp }, set = { copy(notifLargeIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Big Picture Height", "dp", DashboardDefaults.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP, 64..220, get = { it.notifBigPictureHeightDp }, set = { copy(notifBigPictureHeightDp = it) }), settings, onUpdateSettings)
    }

    SectionCard {
        Text("Bottom Bar Icons & Shape", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        RenderSlider(SliderSpec("Bottom Bar Icon Size", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_DP, 12..34, get = { it.bottomBarIconSizeDp }, set = { copy(bottomBarIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Bottom Bar Corner Radius", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_CORNER_DP, DashboardDefaults.MIN_CARD_CORNER_DP..DashboardDefaults.MAX_CARD_CORNER_DP, stepSize = 4, pillAtMax = true, get = { it.bottomBarCornerRadiusDp }, set = { copy(bottomBarCornerRadiusDp = it) }), settings, onUpdateSettings)
    }
}

@Composable
private fun BehaviorSettingsPage(
    settings: DashboardSettings,
    installedApps: List<InstalledAppEntry>,
    onOpenExcludedApps: () -> Unit,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onExportBackup: (() -> Unit)?,
    onRestoreBackup: (() -> Unit)?
) {
    SectionCard {
        Text("Notification Display & Controls", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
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
    }

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Excluded Apps", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            if (settings.excludedPackages.isNotEmpty()) {
                TextButton(onClick = { onUpdateSettings { copy(excludedPackages = emptyList()) } }) {
                    Text("Clear")
                }
            }
        }
        val labelByPkg = remember(installedApps) { installedApps.associate { it.packageName to it.label } }
        val excludedSummary = remember(settings.excludedPackages, labelByPkg) {
            val pkgs = settings.excludedPackages
            if (pkgs.isEmpty()) {
                "No apps hidden from the widget"
            } else {
                val names = pkgs.take(3).map { labelByPkg[it] ?: it.substringAfterLast('.') }
                val suffix = if (pkgs.size > 3) " +${pkgs.size - 3} more" else ""
                "${pkgs.size} hidden: ${names.joinToString(", ")}$suffix"
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = excludedSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onOpenExcludedApps,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Text("Manage Apps")
            }
        }
    }

    SectionCard {
        Text("Notification History", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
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
                text = "Save or restore all widget appearance, typography, spacing, Light/Dark colors, weather config, rules, and notification history as a JSON file.",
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

@Composable
private fun SectionHeaderWithReset(
    title: String,
    resetLabel: String,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        TextButton(onClick = onReset) { Text(resetLabel) }
    }
}

@Composable
private fun RenderTextStyleRow(
    spec: TextStyleSpec,
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val current = spec.get(settings)
    val isModified = current != spec.defaultVal
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(text = spec.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            if (isModified) {
                IconButton(onClick = { onUpdateSettings { spec.set(this, spec.defaultVal) } }, modifier = Modifier.size(26.dp)) {
                    Icon(painterResource(R.drawable.ic_reset), contentDescription = "Reset ${spec.label}", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            WidgetTextStyle.entries.forEach { style ->
                val selected = current == style
                val bg = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(7.dp))
                        .background(bg)
                        .clickable { if (!selected) onUpdateSettings { spec.set(this, style) } }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = style.shortLabel,
                        fontSize = 11.sp,
                        color = fg,
                        fontWeight = when (style) {
                            WidgetTextStyle.BOLD, WidgetTextStyle.BOLD_ITALIC -> FontWeight.Bold
                            WidgetTextStyle.MEDIUM -> FontWeight.Medium
                            else -> FontWeight.Normal
                        },
                        fontStyle = if (style == WidgetTextStyle.ITALIC || style == WidgetTextStyle.BOLD_ITALIC) FontStyle.Italic else FontStyle.Normal,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderSlider(
    spec: SliderSpec,
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val current = spec.get(settings)
    val valueText = if (spec.pillAtMax && current >= spec.range.last) "Pill" else "$current${spec.unit}"
    val steps = if (spec.stepSize > 1) ((spec.range.last - spec.range.first) / spec.stepSize) - 1 else 0
    val isModified = current != spec.defaultVal

    Column {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = spec.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text(text = valueText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            if (isModified) {
                IconButton(onClick = { onUpdateSettings { spec.set(this, spec.defaultVal) } }, modifier = Modifier.size(26.dp)) {
                    Icon(painterResource(R.drawable.ic_reset), contentDescription = "Reset ${spec.label}", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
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
            .heightIn(min = 38.dp)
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
private fun ExcludedAppsPickerDialog(
    excludedPackages: List<String>,
    installedApps: List<InstalledAppEntry>,
    activeNotifications: List<ActiveNotificationItem>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selectedPkgs by remember(excludedPackages) { mutableStateOf(excludedPackages.toSet()) }

    val mergedApps = remember(installedApps, activeNotifications, excludedPackages) {
        val byPkg = LinkedHashMap<String, String>(installedApps.size + 16)
        installedApps.forEach { byPkg[it.packageName] = it.label }
        activeNotifications.forEach { n ->
            if (n.packageName.isNotBlank() && !byPkg.containsKey(n.packageName)) {
                byPkg[n.packageName] = n.appName.ifBlank { n.packageName }
            }
        }
        excludedPackages.forEach { pkg ->
            if (pkg.isNotBlank() && !byPkg.containsKey(pkg)) {
                byPkg[pkg] = pkg
            }
        }
        byPkg.entries
            .map { InstalledAppEntry(it.key, it.value) }
            .sortedWith(
                compareByDescending<InstalledAppEntry> { it.packageName in excludedPackages }
                    .thenBy { it.label.lowercase() }
            )
    }

    val filtered = remember(mergedApps, search) {
        val q = search.trim()
        if (q.isEmpty()) mergedApps
        else mergedApps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exclude Apps from Widget") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                Text(
                    text = "Notifications from checked apps stay hidden on the widget (History & Rules still work).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search apps") },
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
                                    .clickable {
                                        selectedPkgs = if (checked) selectedPkgs - app.packageName else selectedPkgs + app.packageName
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { on ->
                                        selectedPkgs = if (on) selectedPkgs + app.packageName else selectedPkgs - app.packageName
                                    }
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
            Button(onClick = { onSave(selectedPkgs.sorted()) }) {
                Text("Save (${selectedPkgs.size})")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (selectedPkgs.isNotEmpty()) {
                    TextButton(onClick = { selectedPkgs = emptySet() }) {
                        Text("Clear")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
