package com.anu.dashboardwidget.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults as Def
import com.anu.dashboardwidget.model.*
import kotlin.math.roundToInt

private enum class SettingsTab(val label: String, val iconRes: Int) {
    BEHAVIOR("Behavior", R.drawable.ic_tune),
    LAYOUT("Layout", R.drawable.ic_layout),
    TEXT("Text", R.drawable.ic_typography),
    COLORS("Colors", R.drawable.ic_palette),
    ICONS("Icons", R.drawable.ic_shapes)
}

private enum class ColorGroup(val title: String, val iconRes: Int) {
    SURFACES("Surfaces", R.drawable.ic_layout),
    WEATHER_CAL("Weather & Calendar", R.drawable.ic_weather),
    NOTIFS("Notifications", R.drawable.ic_notifications),
    BOTTOM_BAR("Bottom Action Bar", R.drawable.ic_widgets)
}

private enum class ColorTarget(
    val group: ColorGroup,
    val label: String,
    val subtitle: String,
    val isSurface: Boolean,
    val darkFallback: Int,
    val lightFallback: Int,
    val amoledFallback: Int? = null,
    val get: (WidgetColorScheme) -> Int?,
    val set: WidgetColorScheme.(Int?) -> WidgetColorScheme
) {
    WIDGET_BG(ColorGroup.SURFACES, "Widget Background", "Outer frame backdrop", true, 0xFF141822.toInt(), 0xFFF4F7FC.toInt(), 0xFF000000.toInt(), { it.widgetBgColorArgb }, { copy(widgetBgColorArgb = it) }),
    CARD_BG(ColorGroup.SURFACES, "Card Background", "Weather, calendar & notifications", true, 0xFF1E2534.toInt(), 0xFFFFFFFF.toInt(), 0xFF11141C.toInt(), { it.cardBgColorArgb }, { copy(cardBgColorArgb = it) }),
    BOTTOM_BAR_BG(ColorGroup.SURFACES, "Bottom Bar Pill", "Floating action dock surface", true, 0xFF1E2534.toInt(), 0xFFFFFFFF.toInt(), 0xFF11141C.toInt(), { it.bottomBarBgColorArgb }, { copy(bottomBarBgColorArgb = it) }),
    WEATHER_TEMP(ColorGroup.WEATHER_CAL, "Temperature", "Primary weather reading", false, 0xFFF8FAFC.toInt(), 0xFF0F172A.toInt(), null, { it.weatherTempColorArgb }, { copy(weatherTempColorArgb = it) }),
    WEATHER_INFO(ColorGroup.WEATHER_CAL, "Location & Info", "City, condition & details", false, 0xFF94A3B8.toInt(), 0xFF64748B.toInt(), null, { it.weatherInfoColorArgb }, { copy(weatherInfoColorArgb = it) }),
    CALENDAR_DATE(ColorGroup.WEATHER_CAL, "Date Header", "Day & date heading", false, 0xFFF8FAFC.toInt(), 0xFF0F172A.toInt(), null, { it.calendarDateColorArgb }, { copy(calendarDateColorArgb = it) }),
    CALENDAR_EVENT(ColorGroup.WEATHER_CAL, "Calendar Events", "Agenda titles & times", false, 0xFFF8FAFC.toInt(), 0xFF0F172A.toInt(), null, { it.calendarEventColorArgb }, { copy(calendarEventColorArgb = it) }),
    NOTIF_TITLE(ColorGroup.NOTIFS, "Notification Title", "Headline & sender name", false, 0xFFF8FAFC.toInt(), 0xFF0F172A.toInt(), null, { it.notifTitleColorArgb }, { copy(notifTitleColorArgb = it) }),
    NOTIF_BODY(ColorGroup.NOTIFS, "Notification Body", "Message & content text", false, 0xFFCBD5E1.toInt(), 0xFF475569.toInt(), null, { it.notifBodyColorArgb }, { copy(notifBodyColorArgb = it) }),
    NOTIF_META(ColorGroup.NOTIFS, "App Name & Time", "Card header metadata", false, 0xFF94A3B8.toInt(), 0xFF64748B.toInt(), null, { it.notifMetaColorArgb }, { copy(notifMetaColorArgb = it) }),
    NOTIF_ACTION_TEXT(ColorGroup.NOTIFS, "Actions & Media", "Reply chips & media icons", false, 0xFFF8FAFC.toInt(), 0xFF0F172A.toInt(), null, { it.notifActionTextColorArgb }, { copy(notifActionTextColorArgb = it) }),
    MORE_NOTIFS(ColorGroup.NOTIFS, "\"N more\" Text", "Overflow counter row", false, 0xFFB8C4D8.toInt(), 0xFF475569.toInt(), null, { it.moreNotifsColorArgb }, { copy(moreNotifsColorArgb = it) }),
    EMPTY_NOTIFS(ColorGroup.NOTIFS, "\"No Notifications\"", "Empty state message", false, 0xFF94A3B8.toInt(), 0xFF64748B.toInt(), null, { it.emptyNotifsColorArgb }, { copy(emptyNotifsColorArgb = it) }),
    BOTTOM_BAR_ICONS(ColorGroup.BOTTOM_BAR, "Bottom Bar Icons", "History, refresh & settings", false, 0xFFB8C4D8.toInt(), 0xFF475569.toInt(), null, { it.bottomBarColorArgb }, { copy(bottomBarColorArgb = it) });

    fun read(s: DashboardSettings, light: Boolean): Int? = get(s.activeColors(light))
    fun fallback(s: DashboardSettings, light: Boolean): Int =
        if (light) lightFallback else if (s.themeMode == WidgetThemeMode.AMOLED) (amoledFallback ?: darkFallback) else darkFallback
    fun write(s: DashboardSettings, light: Boolean, v: Int?): DashboardSettings = s.updateColors(light) { set(v) }
    fun resetBoth(s: DashboardSettings): DashboardSettings = write(write(s, false, null), true, null)
}

private enum class ResetAction(val title: String, val message: String, val apply: DashboardSettings.() -> DashboardSettings) {
    SPACING("Reset Spacing & Padding?", "Restores widget margins, card gaps, card padding, and bottom bar spacing.", { resetSpacingToDefaults() }),
    TYPOGRAPHY("Reset Typography?", "Restores font family, all text sizes, styles, and empty-state text.", { resetTypographyToDefaults() }),
    COLORS("Reset All Custom Colors?", "Clears all Dark & Light color overrides back to Auto.", { resetColorsToDefaults() }),
    ICONS("Reset Icon & Media Sizes?", "Restores all icon sizes, album art, photo height, and pill shapes.", { resetIconSizesToDefaults() })
}

private sealed interface ControlSpec {
    fun isModified(s: DashboardSettings): Boolean = false
}
private data class SliderSpec(val label: String, val unit: String, val defaultVal: Int, val range: IntRange, val stepSize: Int = 1, val pillAtMax: Boolean = false, val get: (DashboardSettings) -> Int, val set: DashboardSettings.(Int) -> DashboardSettings) : ControlSpec {
    override fun isModified(s: DashboardSettings) = get(s) != defaultVal
}
private data class StyleSpec(val label: String, val defaultVal: WidgetTextStyle, val get: (DashboardSettings) -> WidgetTextStyle, val set: DashboardSettings.(WidgetTextStyle) -> DashboardSettings) : ControlSpec {
    override fun isModified(s: DashboardSettings) = get(s) != defaultVal
}
private data class SubHeaderSpec(val title: String) : ControlSpec
private data object DividerSpec : ControlSpec

private val SPACING_SPECS = listOf(
    SubHeaderSpec("Widget Frame"),
    SliderSpec("Outer Padding (Horizontal)", "dp", Def.DEFAULT_WIDGET_PADDING_H_DP, 0..20, get = { it.widgetPaddingHorizontalDp }, set = { copy(widgetPaddingHorizontalDp = it) }),
    SliderSpec("Outer Padding (Vertical)", "dp", Def.DEFAULT_WIDGET_PADDING_V_DP, 0..20, get = { it.widgetPaddingVerticalDp }, set = { copy(widgetPaddingVerticalDp = it) }),
    SliderSpec("Space Between Cards", "dp", Def.DEFAULT_CARD_SPACING_DP, 0..16, get = { it.cardSpacingDp }, set = { copy(cardSpacingDp = it) }),
    DividerSpec, SubHeaderSpec("Notification Cards"),
    SliderSpec("Card Padding (Horizontal)", "dp", Def.DEFAULT_NOTIF_CARD_PADDING_H_DP, 4..18, get = { it.notifCardPaddingHorizontalDp }, set = { copy(notifCardPaddingHorizontalDp = it) }),
    SliderSpec("Card Padding (Vertical)", "dp", Def.DEFAULT_NOTIF_CARD_PADDING_V_DP, 2..16, get = { it.notifCardPaddingVerticalDp }, set = { copy(notifCardPaddingVerticalDp = it) }),
    SliderSpec("Action Button Row Padding", "dp", Def.DEFAULT_NOTIF_ACTION_ROW_PADDING_V_DP, 0..12, get = { it.notifActionRowPaddingVerticalDp }, set = { copy(notifActionRowPaddingVerticalDp = it) }),
    DividerSpec, SubHeaderSpec("Weather & Calendar Card"),
    SliderSpec("Card Padding (Horizontal)", "dp", Def.DEFAULT_WC_CARD_PADDING_H_DP, 4..18, get = { it.wcCardPaddingHorizontalDp }, set = { copy(wcCardPaddingHorizontalDp = it) }),
    SliderSpec("Card Padding (Vertical)", "dp", Def.DEFAULT_WC_CARD_PADDING_V_DP, 2..16, get = { it.wcCardPaddingVerticalDp }, set = { copy(wcCardPaddingVerticalDp = it) }),
    DividerSpec, SubHeaderSpec("Bottom Action Bar"),
    SliderSpec("Top Spacing", "dp", Def.DEFAULT_BOTTOM_BAR_TOP_SPACING_DP, 0..16, get = { it.bottomBarTopSpacingDp }, set = { copy(bottomBarTopSpacingDp = it) }),
    SliderSpec("Icon Spacing", "dp", Def.DEFAULT_BOTTOM_BAR_ICON_SPACING_DP, 0..18, get = { it.bottomBarIconSpacingDp }, set = { copy(bottomBarIconSpacingDp = it) })
)

private val WEATHER_TEXT_SPECS = listOf(
    SliderSpec("Temperature Size", "sp", Def.DEFAULT_WEATHER_TEMP_SP, 14..32, get = { it.weatherTempTextSp }, set = { copy(weatherTempTextSp = it) }),
    StyleSpec("Temperature Style", WidgetTextStyle.BOLD, { it.weatherTempStyle }, { copy(weatherTempStyle = it) }),
    DividerSpec,
    SliderSpec("Location & Info Size", "sp", Def.DEFAULT_WEATHER_INFO_SP, 8..18, get = { it.weatherInfoTextSp }, set = { copy(weatherInfoTextSp = it) }),
    StyleSpec("Location Style", WidgetTextStyle.MEDIUM, { it.weatherLocationStyle }, { copy(weatherLocationStyle = it) }),
    StyleSpec("Condition, Feels & Info Style", WidgetTextStyle.REGULAR, { it.weatherInfoStyle }, { copy(weatherInfoStyle = it) })
)

private val CALENDAR_TEXT_SPECS = listOf(
    SliderSpec("Date Header Size", "sp", Def.DEFAULT_CALENDAR_DATE_SP, 9..20, get = { it.calendarDateTextSp }, set = { copy(calendarDateTextSp = it) }),
    StyleSpec("Date Header Style", WidgetTextStyle.BOLD, { it.calendarDateStyle }, { copy(calendarDateStyle = it) }),
    DividerSpec,
    SliderSpec("Events Size", "sp", Def.DEFAULT_CALENDAR_EVENT_SP, 8..18, get = { it.calendarEventTextSp }, set = { copy(calendarEventTextSp = it) }),
    StyleSpec("Event Title Style", WidgetTextStyle.MEDIUM, { it.calendarEventStyle }, { copy(calendarEventStyle = it) }),
    StyleSpec("Event Time Style", WidgetTextStyle.REGULAR, { it.calendarTimeStyle }, { copy(calendarTimeStyle = it) })
)

private val NOTIF_TEXT_SPECS = listOf(
    SliderSpec("Title Size", "sp", Def.DEFAULT_NOTIF_TITLE_SP, 9..20, get = { it.notifTitleTextSp }, set = { copy(notifTitleTextSp = it) }),
    StyleSpec("Title Style", WidgetTextStyle.BOLD, { it.notifTitleStyle }, { copy(notifTitleStyle = it) }),
    DividerSpec,
    SliderSpec("Body & Messages Size", "sp", Def.DEFAULT_NOTIF_BODY_SP, 8..18, get = { it.notifBodyTextSp }, set = { copy(notifBodyTextSp = it) }),
    StyleSpec("Body & Messages Style", WidgetTextStyle.REGULAR, { it.notifBodyStyle }, { copy(notifBodyStyle = it) }),
    DividerSpec,
    SliderSpec("App Name & Time Size", "sp", Def.DEFAULT_NOTIF_META_SP, 8..16, get = { it.notifMetaTextSp }, set = { copy(notifMetaTextSp = it) }),
    StyleSpec("App Name & Time Style", WidgetTextStyle.MEDIUM, { it.notifMetaStyle }, { copy(notifMetaStyle = it) }),
    DividerSpec,
    SliderSpec("Action Buttons Size", "sp", Def.DEFAULT_NOTIF_ACTION_SP, 8..16, get = { it.notifActionTextSp }, set = { copy(notifActionTextSp = it) }),
    StyleSpec("Action Buttons Style", WidgetTextStyle.MEDIUM, { it.notifActionStyle }, { copy(notifActionStyle = it) })
)

private val EXTRA_TEXT_SPECS = listOf(
    SliderSpec("\"No Notifications\" Size", "sp", Def.DEFAULT_EMPTY_NOTIFS_SP, 8..24, get = { it.emptyNotifsTextSp }, set = { copy(emptyNotifsTextSp = it) }),
    StyleSpec("\"No Notifications\" Style", WidgetTextStyle.REGULAR, { it.emptyNotifsStyle }, { copy(emptyNotifsStyle = it) }),
    DividerSpec,
    SliderSpec("\"N more\" Size", "sp", Def.DEFAULT_MORE_NOTIFS_SP, 8..20, get = { it.moreNotifsTextSp }, set = { copy(moreNotifsTextSp = it) }),
    StyleSpec("\"N more\" Style", WidgetTextStyle.MEDIUM, { it.moreNotifsStyle }, { copy(moreNotifsStyle = it) }),
    DividerSpec,
    SliderSpec("Bottom Bar Count Size", "sp", Def.DEFAULT_BOTTOM_BAR_SP, 8..22, get = { it.bottomBarTextSp }, set = { copy(bottomBarTextSp = it) }),
    StyleSpec("Bottom Bar Count Style", WidgetTextStyle.BOLD, { it.bottomBarCountStyle }, { copy(bottomBarCountStyle = it) })
)

private val WC_ICON_SPECS = listOf(
    SliderSpec("Weather Icon Size", "dp", Def.DEFAULT_WEATHER_ICON_DP, 18..52, get = { it.weatherIconSizeDp }, set = { copy(weatherIconSizeDp = it) }),
    SliderSpec("Calendar Icon Size", "dp", Def.DEFAULT_CALENDAR_ICON_DP, 10..26, get = { it.calendarIconSizeDp }, set = { copy(calendarIconSizeDp = it) })
)

private val NOTIF_ICON_SPECS = listOf(
    SliderSpec("App Icon Size", "dp", Def.DEFAULT_NOTIF_APP_ICON_DP, 14..40, get = { it.notifAppIconSizeDp }, set = { copy(notifAppIconSizeDp = it) }),
    SliderSpec("Action Button Icon Size", "dp", Def.DEFAULT_NOTIF_ACTION_ICON_DP, 10..24, get = { it.notifActionIconSizeDp }, set = { copy(notifActionIconSizeDp = it) }),
    DividerSpec,
    SliderSpec("Close / Snooze Button Size", "dp", Def.DEFAULT_NOTIF_PILL_ICON_DP, 14..36, get = { it.notifQuickPillIconSizeDp }, set = { copy(notifQuickPillIconSizeDp = it) }),
    SliderSpec("Close / Snooze Corner Radius", "dp", Def.DEFAULT_NOTIF_PILL_CORNER_DP, Def.MIN_CARD_CORNER_DP..Def.MAX_CARD_CORNER_DP, stepSize = 4, pillAtMax = true, get = { it.notifQuickPillCornerRadiusDp }, set = { copy(notifQuickPillCornerRadiusDp = it) }),
    DividerSpec,
    SliderSpec("Media Controls Icon Size", "dp", Def.DEFAULT_MEDIA_ICON_DP, 20..44, get = { it.mediaControlIconSizeDp }, set = { copy(mediaControlIconSizeDp = it) }),
    SliderSpec("Album Art / Avatar Size", "dp", Def.DEFAULT_NOTIF_LARGE_ICON_DP, 24..64, get = { it.notifLargeIconSizeDp }, set = { copy(notifLargeIconSizeDp = it) }),
    SliderSpec("Big Picture Height", "dp", Def.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP, 64..220, get = { it.notifBigPictureHeightDp }, set = { copy(notifBigPictureHeightDp = it) })
)

private val BAR_ICON_SPECS = listOf(
    SliderSpec("Bottom Bar Icon Size", "dp", Def.DEFAULT_BOTTOM_BAR_ICON_DP, 12..34, get = { it.bottomBarIconSizeDp }, set = { copy(bottomBarIconSizeDp = it) }),
    SliderSpec("Bottom Bar Corner Radius", "dp", Def.DEFAULT_BOTTOM_BAR_CORNER_DP, Def.MIN_CARD_CORNER_DP..Def.MAX_CARD_CORNER_DP, stepSize = 4, pillAtMax = true, get = { it.bottomBarCornerRadiusDp }, set = { copy(bottomBarCornerRadiusDp = it) })
)

private fun List<ControlSpec>.modCount(s: DashboardSettings): Int = count { it.isModified(s) }

private fun accentDisplayColor(opt: WidgetAccentOption, isLightTheme: Boolean): Color =
    if (isLightTheme && opt == WidgetAccentOption.MONO) Color(0xFF334155) else Color(opt.colorArgb)

private val CondensedDeviceName = DeviceFontFamilyName("sans-serif-condensed")
private val CondensedComposeFont: FontFamily = FontFamily(
    Font(CondensedDeviceName, FontWeight.Light, FontStyle.Normal),
    Font(CondensedDeviceName, FontWeight.Normal, FontStyle.Normal),
    Font(CondensedDeviceName, FontWeight.Medium, FontStyle.Normal),
    Font(CondensedDeviceName, FontWeight.Bold, FontStyle.Normal),
    Font(CondensedDeviceName, FontWeight.Normal, FontStyle.Italic),
    Font(CondensedDeviceName, FontWeight.Bold, FontStyle.Italic)
)

internal fun WidgetFontFamily.toComposeFontFamily(): FontFamily = when (this) {
    WidgetFontFamily.CONDENSED -> CondensedComposeFont
    WidgetFontFamily.SANS_SERIF, WidgetFontFamily.LIGHT -> FontFamily.SansSerif
    WidgetFontFamily.SERIF -> FontFamily.Serif
    WidgetFontFamily.MONOSPACE -> FontFamily.Monospace
    WidgetFontFamily.SYSTEM -> FontFamily.Default
}

internal fun WidgetTextStyle.toComposeWeight(fontFamily: WidgetFontFamily): FontWeight = when (this) {
    WidgetTextStyle.REGULAR, WidgetTextStyle.ITALIC -> if (fontFamily == WidgetFontFamily.LIGHT) FontWeight.Light else FontWeight.Normal
    WidgetTextStyle.MEDIUM -> when (fontFamily) {
        WidgetFontFamily.LIGHT -> FontWeight.Normal
        WidgetFontFamily.SERIF, WidgetFontFamily.MONOSPACE -> FontWeight.Bold
        else -> FontWeight.Medium
    }
    WidgetTextStyle.BOLD, WidgetTextStyle.BOLD_ITALIC -> FontWeight.Bold
}

internal fun WidgetTextStyle.toComposeFontStyle(): FontStyle =
    if (this == WidgetTextStyle.ITALIC || this == WidgetTextStyle.BOLD_ITALIC) FontStyle.Italic else FontStyle.Normal

@Composable
fun WidgetSettingsTabContent(
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onOpenRules: (() -> Unit)? = null,
    onExportBackup: (() -> Unit)? = null,
    onRestoreBackup: (() -> Unit)? = null
) {
    var activeTab by rememberSaveable { mutableStateOf(SettingsTab.BEHAVIOR) }
    var activeColorDialog by remember { mutableStateOf<ColorTarget?>(null) }
    var pendingReset by remember { mutableStateOf<ResetAction?>(null) }

    val layoutMods = remember(settings) {
        SPACING_SPECS.modCount(settings) + listOf(
            !settings.showWidgetBackground, settings.backgroundOpacityPercent != 82,
            settings.cornerRadiusDp != 20, !settings.showWidgetBorder,
            settings.cardOpacityPercent != Def.DEFAULT_CARD_OPACITY_PERCENT,
            settings.cardCornerRadiusDp != Def.DEFAULT_CARD_CORNER_DP
        ).count { it }
    }
    val textMods = remember(settings) {
        (if (settings.widgetFontFamily != WidgetFontFamily.SANS_SERIF) 1 else 0) +
            (if (settings.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) 1 else 0) +
            WEATHER_TEXT_SPECS.modCount(settings) + CALENDAR_TEXT_SPECS.modCount(settings) +
            NOTIF_TEXT_SPECS.modCount(settings) + EXTRA_TEXT_SPECS.modCount(settings)
    }
    val colorMods = remember(settings) {
        ColorTarget.entries.sumOf { (if (it.read(settings, false) != null) 1 else 0) + (if (it.read(settings, true) != null) 1 else 0) }
    }
    val iconMods = remember(settings) {
        WC_ICON_SPECS.modCount(settings) + NOTIF_ICON_SPECS.modCount(settings) + BAR_ICON_SPECS.modCount(settings)
    }

    val cs = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsTab.entries.forEach { tab ->
                val badge = when (tab) {
                    SettingsTab.LAYOUT -> layoutMods; SettingsTab.TEXT -> textMods
                    SettingsTab.COLORS -> colorMods; SettingsTab.ICONS -> iconMods; else -> 0
                }
                CategoryPill(tab, activeTab == tab, badge) { activeTab = tab }
            }
        }
        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.7f))

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activeTab) {
                SettingsTab.LAYOUT -> LayoutPage(settings, { pendingReset = ResetAction.SPACING }, onUpdateSettings)
                SettingsTab.TEXT -> TextPage(settings, textMods, { pendingReset = ResetAction.TYPOGRAPHY }, onUpdateSettings)
                SettingsTab.COLORS -> ColorsPage(settings, colorMods, { activeColorDialog = it }, { pendingReset = ResetAction.COLORS }, onUpdateSettings)
                SettingsTab.ICONS -> IconsPage(settings, iconMods, { pendingReset = ResetAction.ICONS }, onUpdateSettings)
                SettingsTab.BEHAVIOR -> BehaviorPage(settings, onOpenRules, onUpdateSettings, onExportBackup, onRestoreBackup)
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    activeColorDialog?.let { t ->
        DualThemeColorDialog(
            title = t.label,
            darkColorArgb = t.read(settings, false),
            lightColorArgb = t.read(settings, true),
            presets = if (t.isSurface) Def.SURFACE_COLOR_PRESETS else Def.TEXT_COLOR_PRESETS,
            recentColors = settings.recentColors,
            darkFallbackArgb = t.fallback(settings, false),
            lightFallbackArgb = t.fallback(settings, true),
            onSave = { d, l ->
                onUpdateSettings {
                    val changedDark = d?.takeIf { it != t.read(this, false) }
                    val changedLight = l?.takeIf { it != t.read(this, true) }
                    t.write(t.write(this, false, d), true, l)
                        .recordRecentColors(changedLight, changedDark)
                }
                activeColorDialog = null
            },
            onDismiss = { activeColorDialog = null }
        )
    }

    pendingReset?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingReset = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = cs.surfaceContainerHigh,
            titleContentColor = cs.onSurface,
            textContentColor = cs.onSurfaceVariant,
            title = { Text(action.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) },
            text = { Text(action.message, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) },
            dismissButton = { TextButton(onClick = { pendingReset = null }) { Text("Cancel") } },
            confirmButton = { Button(onClick = { onUpdateSettings(action.apply); pendingReset = null }, shape = RoundedCornerShape(12.dp)) { Text("Reset") } }
        )
    }
}

/* --------------------------------- PAGES ---------------------------------- */

@Composable
private fun LayoutPage(settings: DashboardSettings, onResetSpacing: () -> Unit, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val isLightApp = cs.background.luminance() > 0.5f

    SettingsCard("Theme & Accent", "${settings.themeMode.label} • ${settings.accentOption.label}", R.drawable.ic_palette) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WidgetThemeMode.entries.forEach { mode ->
                ThemeTile(mode, settings.themeMode == mode, settings.accentOption, Modifier.weight(1f)) { onUpdate { copy(themeMode = mode) } }
            }
        }
        RowDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            WidgetAccentOption.entries.forEach { opt ->
                val sel = settings.accentOption == opt
                val c = accentDisplayColor(opt, isLightApp)
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .border(if (sel) 2.dp else 0.dp, if (sel) cs.onSurface else Color.Transparent, CircleShape).padding(3.dp)
                        .clip(CircleShape).background(c).border(1.dp, cs.outline.copy(alpha = 0.5f), CircleShape)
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
    }

    SettingsCard("Visible Sections", iconRes = R.drawable.ic_layout) {
        Column(Modifier.fillMaxWidth()) {
            SwitchRow("Weather & Date Header", settings.showWeatherSection) { onUpdate { copy(showWeatherSection = it) } }
            RowDivider()
            SwitchRow("Upcoming Calendar Events", settings.showCalendarSection) { onUpdate { copy(showCalendarSection = it) } }
            RowDivider()
            SwitchRow("Pin Weather & Calendar at top", settings.pinWeatherCalendarToTop, "Keep 50/50 card fixed while notifications scroll") { onUpdate { copy(pinWeatherCalendarToTop = it) } }
            RowDivider()
            SwitchRow("Notifications List", settings.showNotificationsSection) { onUpdate { copy(showNotificationsSection = it) } }
        }
    }

    val activeBbItems = listOf(
        settings.showNotificationsSection && settings.showBottomBarCount,
        settings.showNotificationsSection && settings.showBottomBarClearAll,
        settings.showBottomBarHistory,
        settings.showBottomBarSettings,
        settings.showBottomBarRefresh
    ).count { it }
    SettingsCard(
        title = "Bottom Action Bar",
        subtitle = if (!settings.showBottomBar) "Disabled" else "$activeBbItems item${if (activeBbItems == 1) "" else "s"} shown",
        iconRes = R.drawable.ic_widgets
    ) {
        Column(Modifier.fillMaxWidth()) {
            SwitchRow("Show Bottom Action Bar", settings.showBottomBar, "Toggle the floating quick-action dock at the bottom") { onUpdate { copy(showBottomBar = it) } }
            AnimatedVisibility(settings.showBottomBar) {
                Column(Modifier.fillMaxWidth()) {
                    if (settings.showNotificationsSection) {
                        RowDivider()
                        SwitchRow("Notification Count", settings.showBottomBarCount) { onUpdate { copy(showBottomBarCount = it) } }
                        RowDivider()
                        SwitchRow("Clear All Button", settings.showBottomBarClearAll) { onUpdate { copy(showBottomBarClearAll = it) } }
                    }
                    RowDivider()
                    SwitchRow("History Button", settings.showBottomBarHistory) { onUpdate { copy(showBottomBarHistory = it) } }
                    RowDivider()
                    SwitchRow("Settings Button", settings.showBottomBarSettings) { onUpdate { copy(showBottomBarSettings = it) } }
                    RowDivider()
                    SwitchRow("Refresh Button", settings.showBottomBarRefresh) { onUpdate { copy(showBottomBarRefresh = it) } }
                }
            }
        }
    }

    SettingsCard(
        title = "Background & Corners",
        subtitle = if (settings.showWidgetBackground) "Frame ${settings.backgroundOpacityPercent}% • Cards ${settings.cardOpacityPercent}%" else "Floating cards • ${settings.cardOpacityPercent}%",
        iconRes = R.drawable.ic_shapes
    ) {
        Column(Modifier.fillMaxWidth()) {
            SwitchRow("Show widget background", settings.showWidgetBackground, "Disable for floating cards directly on wallpaper") { onUpdate { copy(showWidgetBackground = it) } }
            AnimatedVisibility(settings.showWidgetBackground) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RowDivider()
                    SliderRow(SliderSpec("Background Opacity", "%", 82, 0..100, get = { it.backgroundOpacityPercent }, set = { copy(backgroundOpacityPercent = it) }), settings, onUpdate)
                    SliderRow(SliderSpec("Widget Corner Radius", "dp", 20, 0..32, stepSize = 4, get = { it.cornerRadiusDp }, set = { copy(cornerRadiusDp = it) }), settings, onUpdate)
                    SwitchRow("Show Subtle Border", settings.showWidgetBorder) { onUpdate { copy(showWidgetBorder = it) } }
                }
            }
            RowDivider()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SliderRow(SliderSpec("Card & Pill Opacity", "%", Def.DEFAULT_CARD_OPACITY_PERCENT, 0..100, get = { it.cardOpacityPercent }, set = { copy(cardOpacityPercent = it) }), settings, onUpdate)
                SliderRow(SliderSpec("Card Corner Radius", "dp", Def.DEFAULT_CARD_CORNER_DP, Def.MIN_CARD_CORNER_DP..Def.MAX_CARD_CORNER_DP, stepSize = 4, get = { it.cardCornerRadiusDp }, set = { copy(cardCornerRadiusDp = it) }), settings, onUpdate)
            }
        }
    }

    val spMods = SPACING_SPECS.modCount(settings)
    SettingsCard(
        title = "Spacing & Padding",
        subtitle = "Outer ${settings.widgetPaddingHorizontalDp}×${settings.widgetPaddingVerticalDp}dp • Gap ${settings.cardSpacingDp}dp",
        iconRes = R.drawable.ic_tune,
        collapsible = true,
        badgeCount = spMods,
        actionLabel = if (spMods > 0) "Reset" else null,
        onAction = onResetSpacing
    ) { RenderSpecs(SPACING_SPECS, settings, onUpdate) }
}

@Composable
private fun TextPage(settings: DashboardSettings, totalMods: Int, onResetAll: () -> Unit, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
    val font = settings.widgetFontFamily
    val composeFont = font.toComposeFontFamily()
    val cs = MaterialTheme.colorScheme

    SettingsCard("Widget Typeface", "Applied across weather, calendar, notifications & dock", R.drawable.ic_typography, actionLabel = if (totalMods > 0) "Reset All" else null, onAction = onResetAll) {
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
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh).padding(horizontal = 14.dp, vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Regular", fontFamily = composeFont, fontWeight = WidgetTextStyle.REGULAR.toComposeWeight(font), color = cs.onSurface, fontSize = 12.sp)
            Text("Medium", fontFamily = composeFont, fontWeight = WidgetTextStyle.MEDIUM.toComposeWeight(font), color = cs.onSurface, fontSize = 12.sp)
            Text("Bold", fontFamily = composeFont, fontWeight = WidgetTextStyle.BOLD.toComposeWeight(font), color = cs.onSurface, fontSize = 12.sp)
            Text("Italic", fontFamily = composeFont, fontWeight = WidgetTextStyle.ITALIC.toComposeWeight(font), fontStyle = FontStyle.Italic, color = cs.onSurface, fontSize = 12.sp)
        }
    }

    SettingsCard("Weather Text", "Temp ${settings.weatherTempTextSp}sp • Info ${settings.weatherInfoTextSp}sp", R.drawable.ic_weather, collapsible = true, initiallyExpanded = true, badgeCount = WEATHER_TEXT_SPECS.modCount(settings)) {
        RenderSpecs(WEATHER_TEXT_SPECS, settings, onUpdate)
    }
    SettingsCard("Calendar Text", "Date ${settings.calendarDateTextSp}sp • Events ${settings.calendarEventTextSp}sp", R.drawable.ic_calendar, collapsible = true, badgeCount = CALENDAR_TEXT_SPECS.modCount(settings)) {
        RenderSpecs(CALENDAR_TEXT_SPECS, settings, onUpdate)
    }
    SettingsCard("Notifications Text", "Title ${settings.notifTitleTextSp}sp • Body ${settings.notifBodyTextSp}sp • Meta ${settings.notifMetaTextSp}sp", R.drawable.ic_notifications, collapsible = true, badgeCount = NOTIF_TEXT_SPECS.modCount(settings)) {
        RenderSpecs(NOTIF_TEXT_SPECS, settings, onUpdate)
    }

    val extraMods = EXTRA_TEXT_SPECS.modCount(settings) + if (settings.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) 1 else 0
    SettingsCard("Empty, Overflow & Bottom Bar", "\"${settings.emptyNotifsText.ifBlank { "Hidden" }}\" • Count ${settings.bottomBarTextSp}sp", R.drawable.ic_widgets, collapsible = true, badgeCount = extraMods) {
        val v = settings.emptyNotifsText
        OutlinedTextField(
            value = v,
            onValueChange = { next -> next.take(60).let { if (it != v) onUpdate { copy(emptyNotifsText = it) } } },
            label = { Text("\"No Notifications\" Text") }, placeholder = { Text("Leave blank to hide") },
            singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
            trailingIcon = if (v != Def.DEFAULT_EMPTY_NOTIFS_TEXT) { { IconAction(R.drawable.ic_reset, "Reset text") { onUpdate { copy(emptyNotifsText = Def.DEFAULT_EMPTY_NOTIFS_TEXT) } } } } else null
        )
        RenderSpecs(EXTRA_TEXT_SPECS, settings, onUpdate)
    }
}

@Composable
private fun ColorsPage(settings: DashboardSettings, customCount: Int, onEdit: (ColorTarget) -> Unit, onResetAll: () -> Unit, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
    StatusBanner(R.drawable.ic_palette, if (customCount == 0) "Using Auto Theme Colors" else "$customCount custom color override${if (customCount == 1) "" else "s"}", "Tap any row to tune Dark (D) & Light (L) independently", if (customCount > 0) "Reset All" else null, onResetAll)
    ColorGroup.entries.forEach { group ->
        val targets = ColorTarget.entries.filter {
            it.group == group &&
                (it != ColorTarget.WIDGET_BG || settings.showWidgetBackground) &&
                ((it != ColorTarget.BOTTOM_BAR_BG && it != ColorTarget.BOTTOM_BAR_ICONS) || settings.showBottomBar)
        }
        if (targets.isNotEmpty()) {
            SettingsCard(group.title, iconRes = group.iconRes) {
                Column(Modifier.fillMaxWidth()) {
                    targets.forEachIndexed { i, t -> if (i > 0) RowDivider(); DualColorRow(t, settings, { onEdit(t) }, onUpdate) }
                }
            }
        }
    }
}

@Composable
private fun IconsPage(settings: DashboardSettings, totalMods: Int, onResetAll: () -> Unit, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
    StatusBanner(R.drawable.ic_shapes, if (totalMods == 0) "Default Icon & Media Sizes" else "$totalMods custom size${if (totalMods == 1) "" else "s"} active", "Scale icons, album art, photo height & pill shapes", if (totalMods > 0) "Reset All" else null, onResetAll)
    SettingsCard("Weather & Calendar Icons", "Weather ${settings.weatherIconSizeDp}dp • Calendar ${settings.calendarIconSizeDp}dp", R.drawable.ic_weather, collapsible = true, initiallyExpanded = true, badgeCount = WC_ICON_SPECS.modCount(settings)) {
        RenderSpecs(WC_ICON_SPECS, settings, onUpdate)
    }
    SettingsCard("Notification Icons & Media", "App ${settings.notifAppIconSizeDp}dp • Art ${settings.notifLargeIconSizeDp}dp • Photo ${settings.notifBigPictureHeightDp}dp", R.drawable.ic_notifications, collapsible = true, initiallyExpanded = true, badgeCount = NOTIF_ICON_SPECS.modCount(settings)) {
        RenderSpecs(NOTIF_ICON_SPECS, settings, onUpdate)
    }
    if (settings.showBottomBar) {
        val barRadius = if (settings.bottomBarCornerRadiusDp >= Def.MAX_CARD_CORNER_DP) "Pill" else "${settings.bottomBarCornerRadiusDp}dp"
        SettingsCard("Bottom Bar Icons & Shape", "Icons ${settings.bottomBarIconSizeDp}dp • Radius $barRadius", R.drawable.ic_widgets, collapsible = true, badgeCount = BAR_ICON_SPECS.modCount(settings)) {
            RenderSpecs(BAR_ICON_SPECS, settings, onUpdate)
        }
    }
}

@Composable
private fun BehaviorPage(
    settings: DashboardSettings,
    onOpenRules: (() -> Unit)?,
    onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onExportBackup: (() -> Unit)?,
    onRestoreBackup: (() -> Unit)?
) {
    val cs = MaterialTheme.colorScheme
    SettingsCard("Notification Display & Controls", iconRes = R.drawable.ic_notifications) {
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
                        Box(Modifier.width(56.dp).height(30.dp).clip(RoundedCornerShape(9.dp)).background(if (sel) cs.primary else Color.Transparent).clickable { onUpdate { copy(quickPillPosition = pos) } }, contentAlignment = Alignment.Center) {
                            Text(pos.label, style = MaterialTheme.typography.labelMedium, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium, color = if (sel) cs.onPrimary else cs.onSurfaceVariant)
                        }
                    }
                }
            }
            RowDivider()
            StepperRow("Default snooze duration", Def.formatSnoozeLabel(settings.defaultSnoozeMinutes), settings.defaultSnoozeMinutes > Def.MIN_SNOOZE_MINUTES, settings.defaultSnoozeMinutes < Def.MAX_SNOOZE_MINUTES,
                { onUpdate { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes - 5).coerceAtLeast(Def.MIN_SNOOZE_MINUTES)) } },
                { onUpdate { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes + 5).coerceAtMost(Def.MAX_SNOOZE_MINUTES)) } })
            RowDivider()
            StepperRow("Max visible notifications", "${settings.maxVisibleNotifications}", settings.maxVisibleNotifications > Def.MIN_NOTIF_COUNT, settings.maxVisibleNotifications < Def.MAX_NOTIF_COUNT,
                { onUpdate { copy(maxVisibleNotifications = (maxVisibleNotifications - 1).coerceAtLeast(Def.MIN_NOTIF_COUNT)) } },
                { onUpdate { copy(maxVisibleNotifications = (maxVisibleNotifications + 1).coerceAtMost(Def.MAX_NOTIF_COUNT)) } })
        }
    }

    SettingsCard("Chat & Messaging", iconRes = R.drawable.ic_send) {
        Column(Modifier.fillMaxWidth()) {
            SwitchRow("Hide my own replies (\"You\")", settings.hideSelfMessages, "Focus chat cards on incoming unread messages") { onUpdate { copy(hideSelfMessages = it) } }
            RowDivider()
            SwitchRow("Show per-message timestamps", settings.showMessageTimestamps, "Show send time beside each message") { onUpdate { copy(showMessageTimestamps = it) } }
        }
    }

    SettingsCard("Notification Rules", "Hide apps, filter by keyword/category, pin alerts & run auto-actions", R.drawable.ic_rule) {
        Column(Modifier.fillMaxWidth()) {
            SwitchRow(
                "Enable Notification Rules",
                settings.notificationRulesEnabled,
                if (settings.notificationRulesEnabled) "Active rules run on incoming notifications" else "All rules paused — notifications appear normally"
            ) { onUpdate { copy(notificationRulesEnabled = it) } }
            if (onOpenRules != null) {
                RowDivider()
                Spacer(Modifier.height(4.dp))
                FilledTonalButton(onClick = onOpenRules, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Icon(painterResource(R.drawable.ic_rule), null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                    Text("Manage Notification Rules", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    SettingsCard("Notification History", "Local archive of received and dismissed notifications", R.drawable.ic_history) {
        Column(Modifier.fillMaxWidth()) {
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
        }
    }

    if (onExportBackup != null && onRestoreBackup != null) {
        SettingsCard("Backup & Restore", "Save or restore widget settings, colors, typography & rules as JSON", R.drawable.ic_backup) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onExportBackup, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Icon(painterResource(R.drawable.ic_backup), null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Backup", maxLines = 1, softWrap = false)
                }
                OutlinedButton(onClick = onRestoreBackup, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Icon(painterResource(R.drawable.ic_restore), null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Restore", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/* ----------------------------- UI PRIMITIVES ------------------------------ */

@Composable
private fun RenderSpecs(specs: List<ControlSpec>, settings: DashboardSettings, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
    val cs = MaterialTheme.colorScheme
    specs.forEach { spec ->
        when (spec) {
            is SliderSpec -> SliderRow(spec, settings, onUpdate)
            is StyleSpec -> StyleRow(spec, settings, onUpdate)
            is SubHeaderSpec -> Text(spec.title.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp, color = cs.onSurfaceVariant)
            DividerSpec -> HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun CategoryPill(tab: SettingsTab, selected: Boolean, badge: Int, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val fg = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant
    Row(
        Modifier.height(38.dp).clip(RoundedCornerShape(14.dp))
            .background(if (selected) cs.primaryContainer else cs.surface)
            .border(if (selected) 1.25.dp else 1.dp, if (selected) cs.primary.copy(alpha = 0.7f) else cs.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(painterResource(tab.iconRes), null, tint = fg, modifier = Modifier.size(16.dp))
        Text(tab.label, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = if (selected) cs.onPrimaryContainer else cs.onSurface, maxLines = 1, softWrap = false)
        if (badge > 0) {
            Box(Modifier.defaultMinSize(18.dp, 18.dp).clip(CircleShape).background(if (selected) cs.primary else cs.surfaceContainerHigh).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                Text("$badge", fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, color = if (selected) cs.onPrimary else cs.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun StatusBanner(iconRes: Int, title: String, subtitle: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cs.primaryContainer.copy(alpha = 0.65f))
            .border(1.dp, cs.primary.copy(alpha = 0.3f), RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        IconBadge(iconRes)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = cs.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (actionLabel != null && onAction != null) ResetPill(actionLabel, onAction)
    }
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String? = null,
    iconRes: Int,
    collapsible: Boolean = false,
    initiallyExpanded: Boolean = false,
    badgeCount: Int = 0,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(!collapsible || initiallyExpanded) }
    val arrowRot by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    val cs = MaterialTheme.colorScheme

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cs.surface)
            .border(1.dp, cs.outline.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
    ) {
        Row(
            Modifier.fillMaxWidth().then(if (collapsible) Modifier.clickable { expanded = !expanded } else Modifier)
                .padding(horizontal = 14.dp, vertical = if (collapsible) 13.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconBadge(iconRes)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (badgeCount > 0) {
                        Box(Modifier.height(18.dp).clip(RoundedCornerShape(999.dp)).background(cs.primaryContainer).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                            Text("$badgeCount custom", fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.SemiBold, color = cs.onPrimaryContainer, maxLines = 1, softWrap = false)
                        }
                    }
                }
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = if (collapsible) 1 else 2, overflow = TextOverflow.Ellipsis)
            }
            if (actionLabel != null && onAction != null) ResetPill(actionLabel, onAction)
            if (collapsible) Icon(painterResource(R.drawable.ic_arrow_down), if (expanded) "Collapse" else "Expand", tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp).rotate(arrowRot))
        }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (collapsible) HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                content()
            }
        }
    }
}

@Composable
private fun ThemeTile(mode: WidgetThemeMode, selected: Boolean, accent: WidgetAccentOption, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tileLight = mode == WidgetThemeMode.LIGHT
    val bg = when (mode) { WidgetThemeMode.LIGHT -> Color(0xFFF4F7FC); WidgetThemeMode.AMOLED -> Color.Black; else -> Color(0xFF141822) }
    val card = when (mode) { WidgetThemeMode.LIGHT -> Color.White; WidgetThemeMode.AMOLED -> Color(0xFF11141C); WidgetThemeMode.DARK -> Color(0xFF1E2534); WidgetThemeMode.SYSTEM -> Color(0xDDE2E8F0) }
    val barColor = accentDisplayColor(accent, tileLight)

    Column(
        modifier.clip(RoundedCornerShape(14.dp))
            .background(if (selected) cs.primaryContainer else cs.surfaceContainerHigh.copy(alpha = 0.6f))
            .border(if (selected) 1.5.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 5.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(8.dp)).border(0.75.dp, cs.outline.copy(alpha = 0.4f), RoundedCornerShape(8.dp))) {
            if (mode == WidgetThemeMode.SYSTEM) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(Color(0xFF141822)))
                    Box(Modifier.weight(1f).fillMaxHeight().background(Color(0xFFF4F7FC)))
                }
            } else Box(Modifier.fillMaxSize().background(bg))
            Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.fillMaxWidth(0.6f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(barColor))
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(4.dp)).background(card))
            }
        }
        Text(
            mode.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) cs.onPrimaryContainer else cs.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun IconBadge(iconRes: Int) = Box(
    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer),
    contentAlignment = Alignment.Center
) { Icon(painterResource(iconRes), null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(17.dp)) }

@Composable
private fun ResetPill(label: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.height(28.dp).clip(RoundedCornerShape(999.dp)).background(cs.primaryContainer)
            .border(1.dp, cs.primary.copy(alpha = 0.45f), RoundedCornerShape(999.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = cs.onPrimaryContainer, maxLines = 1, softWrap = false) }
}

@Composable
private fun IconAction(iconRes: Int, desc: String, sizeDp: Int = 24, iconDp: Int = 13, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape).background(cs.primaryContainer).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(painterResource(iconRes), desc, tint = cs.onPrimaryContainer, modifier = Modifier.size(iconDp.dp)) }
}

@Composable
private fun RowDivider() = HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

@Composable
private fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, onCheckedChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable { onCheckedChange(!checked) }.padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = cs.onSurface)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StepperRow(title: String, valueLabel: String, canDec: Boolean, canInc: Boolean, onDec: () -> Unit, onInc: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = cs.onSurface, modifier = Modifier.weight(1f))
        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh).border(1.dp, cs.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
            StepButton(false, canDec, onDec)
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = cs.onSurface, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.widthIn(min = 48.dp).padding(horizontal = 4.dp))
            StepButton(true, canInc, onInc)
        }
    }
}

@Composable
private fun StepButton(isPlus: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tint = if (enabled) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.35f)
    Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(12.dp)) {
            val inset = 1.dp.toPx(); val stroke = 2.dp.toPx()
            drawLine(tint, Offset(inset, size.height / 2f), Offset(size.width - inset, size.height / 2f), stroke, StrokeCap.Round)
            if (isPlus) drawLine(tint, Offset(size.width / 2f, inset), Offset(size.width / 2f, size.height - inset), stroke, StrokeCap.Round)
        }
    }
}

@Composable
private fun StyleRow(spec: StyleSpec, settings: DashboardSettings, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
    val current = spec.get(settings); val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(spec.label, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (current != spec.defaultVal) IconAction(R.drawable.ic_reset, "Reset ${spec.label}") { onUpdate { spec.set(this, spec.defaultVal) } }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh).border(1.dp, cs.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            WidgetTextStyle.entries.forEach { style ->
                val sel = current == style
                Box(Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(9.dp)).background(if (sel) cs.primary else Color.Transparent).clickable { if (!sel) onUpdate { spec.set(this, style) } }, contentAlignment = Alignment.Center) {
                    Text(
                        style.shortLabel, fontSize = 11.sp, lineHeight = 12.sp, maxLines = 1,
                        color = if (sel) cs.onPrimary else cs.onSurfaceVariant,
                        fontWeight = when (style) { WidgetTextStyle.BOLD, WidgetTextStyle.BOLD_ITALIC -> FontWeight.Bold; WidgetTextStyle.MEDIUM -> FontWeight.Medium; else -> FontWeight.Normal },
                        fontStyle = if (style == WidgetTextStyle.ITALIC || style == WidgetTextStyle.BOLD_ITALIC) FontStyle.Italic else FontStyle.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun SliderRow(spec: SliderSpec, settings: DashboardSettings, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
    val current = spec.get(settings); val mod = current != spec.defaultVal; val cs = MaterialTheme.colorScheme
    val valueText = if (spec.pillAtMax && current >= spec.range.last) "Pill" else "$current${spec.unit}"
    val steps = if (spec.stepSize > 1) ((spec.range.last - spec.range.first) / spec.stepSize) - 1 else 0

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(spec.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (mod) IconAction(R.drawable.ic_reset, "Reset ${spec.label}") { onUpdate { spec.set(this, spec.defaultVal) } }
            Box(Modifier.widthIn(min = 46.dp).height(22.dp).clip(RoundedCornerShape(999.dp)).background(if (mod) cs.primaryContainer else cs.surfaceContainerHigh).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                Text(valueText, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = if (mod) cs.onPrimaryContainer else cs.onSurfaceVariant, maxLines = 1, softWrap = false)
            }
        }
        Slider(
            value = current.toFloat().coerceIn(spec.range.first.toFloat(), spec.range.last.toFloat()),
            onValueChange = { raw ->
                val snapped = (if (spec.stepSize > 1) (raw / spec.stepSize).roundToInt() * spec.stepSize else raw.roundToInt()).coerceIn(spec.range)
                if (snapped != current) onUpdate { spec.set(this, snapped) }
            },
            valueRange = spec.range.first.toFloat()..spec.range.last.toFloat(),
            steps = steps,
            modifier = Modifier.fillMaxWidth().height(34.dp)
        )
    }
}

@Composable
private fun DualColorRow(target: ColorTarget, settings: DashboardSettings, onEdit: () -> Unit, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
    val dark = target.read(settings, false); val light = target.read(settings, true); val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onEdit).padding(vertical = 3.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(target.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(target.subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SwatchBadge("D", dark, target.fallback(settings, false))
        SwatchBadge("L", light, target.fallback(settings, true))
        if (dark != null || light != null) IconAction(R.drawable.ic_reset, "Reset ${target.label}", 26, 14) { onUpdate { target.resetBoth(this) } }
        else Spacer(Modifier.size(26.dp))
    }
}

@Composable
private fun SwatchBadge(tag: String, customArgb: Int?, fallbackArgb: Int) {
    val custom = customArgb != null; val cs = MaterialTheme.colorScheme
    Row(
        Modifier.width(46.dp).height(26.dp).clip(RoundedCornerShape(999.dp))
            .background(if (custom) cs.primaryContainer else cs.surfaceContainerHigh)
            .border(if (custom) 1.dp else 0.75.dp, if (custom) cs.primary.copy(alpha = 0.7f) else cs.outlineVariant, RoundedCornerShape(999.dp))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(tag, style = MaterialTheme.typography.labelSmall, color = if (custom) cs.onPrimaryContainer else cs.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1)
        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(customArgb ?: fallbackArgb).copy(alpha = if (custom) 1f else 0.85f)).border(if (custom) 1.25.dp else 0.75.dp, if (custom) cs.primary else cs.outline, CircleShape))
    }
}
