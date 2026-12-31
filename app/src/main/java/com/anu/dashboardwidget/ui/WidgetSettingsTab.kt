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

private enum class ColorTarget(
    val label: String,
    val subtitle: String,
    val isSurface: Boolean,
    val darkFallback: Int,
    val lightFallback: Int,
    val amoledFallback: Int? = null,
    val get: (WidgetColorScheme) -> Int?,
    val set: WidgetColorScheme.(Int?) -> WidgetColorScheme
) {
    WIDGET_BG("Widget Background", "Outer frame backdrop", true, 0xFF141822.toInt(), 0xFFF4F7FC.toInt(), 0xFF000000.toInt(), { it.widgetBgColorArgb }, { copy(widgetBgColorArgb = it) }),
    CARD_BG("Card Background", "Weather, calendar & notifications", true, 0xFF1E2534.toInt(), 0xFFFFFFFF.toInt(), 0xFF11141C.toInt(), { it.cardBgColorArgb }, { copy(cardBgColorArgb = it) }),
    BOTTOM_BAR_BG("Bottom Bar Pill", "Floating action dock surface", true, 0xFF1E2534.toInt(), 0xFFFFFFFF.toInt(), 0xFF11141C.toInt(), { it.bottomBarBgColorArgb }, { copy(bottomBarBgColorArgb = it) }),
    WEATHER_TEMP("Temperature Color", "Primary weather reading", false, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), null, { it.weatherTempColorArgb }, { copy(weatherTempColorArgb = it) }),
    WEATHER_INFO("Location & Info Color", "City, condition & details", false, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), null, { it.weatherInfoColorArgb }, { copy(weatherInfoColorArgb = it) }),
    CALENDAR_DATE("Date Header Color", "Day & date heading", false, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), null, { it.calendarDateColorArgb }, { copy(calendarDateColorArgb = it) }),
    CALENDAR_EVENT("Calendar Events Color", "Agenda titles & times", false, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), null, { it.calendarEventColorArgb }, { copy(calendarEventColorArgb = it) }),
    NOTIF_TITLE("Title Color", "Headline & sender name", false, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), null, { it.notifTitleColorArgb }, { copy(notifTitleColorArgb = it) }),
    NOTIF_BODY("Body & Messages Color", "Message & content text", false, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), null, { it.notifBodyColorArgb }, { copy(notifBodyColorArgb = it) }),
    NOTIF_META("App Name & Time Color", "Card header metadata", false, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), null, { it.notifMetaColorArgb }, { copy(notifMetaColorArgb = it) }),
    NOTIF_ACTION_TEXT("Actions & Media Color", "Reply chips & media icons", false, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), null, { it.notifActionTextColorArgb }, { copy(notifActionTextColorArgb = it) }),
    MORE_NOTIFS("\"N more\" Color", "Overflow counter row", false, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), null, { it.moreNotifsColorArgb }, { copy(moreNotifsColorArgb = it) }),
    EMPTY_NOTIFS("\"No Notifications\" Color", "Empty state message", false, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), null, { it.emptyNotifsColorArgb }, { copy(emptyNotifsColorArgb = it) }),
    BOTTOM_BAR_ICONS("Bottom Bar Icons Color", "History, refresh & settings", false, 0xFFB8C4D8.toInt(), 0xFF475569.toInt(), null, { it.bottomBarColorArgb }, { copy(bottomBarColorArgb = it) });

    fun read(s: DashboardSettings, light: Boolean): Int? = get(s.activeColors(light))
    fun fallback(s: DashboardSettings, light: Boolean): Int =
        if (light) lightFallback else if (s.themeMode == WidgetThemeMode.AMOLED) (amoledFallback ?: darkFallback) else darkFallback
    fun write(s: DashboardSettings, light: Boolean, v: Int?): DashboardSettings = s.updateColors(light) { set(v) }
    fun resetBoth(s: DashboardSettings): DashboardSettings = write(write(s, false, null), true, null)
    fun hasCustom(s: DashboardSettings): Boolean = read(s, false) != null || read(s, true) != null
}

private enum class ResetAction(val label: String, val title: String, val message: String, val apply: DashboardSettings.() -> DashboardSettings) {
    TYPOGRAPHY("Text", "Reset Typography?", "Restores font family, all text sizes, styles, and empty-state text.", { resetTypographyToDefaults() }),
    COLORS("Colors", "Reset All Custom Colors?", "Clears all Dark & Light color overrides back to Auto.", { resetColorsToDefaults() }),
    ICONS("Icons", "Reset Icon & Media Sizes?", "Restores all icon sizes, album art, photo height, and pill shapes.", { resetIconSizesToDefaults() }),
    SPACING("Spacing", "Reset Spacing & Padding?", "Restores widget margins, card gaps, card padding, and bottom bar spacing.", { resetSpacingToDefaults() })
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
) {
    fun isModified(s: DashboardSettings): Boolean = get(s) != defaultVal
}

private data class StyleSpec(
    val label: String,
    val defaultVal: WidgetTextStyle,
    val get: (DashboardSettings) -> WidgetTextStyle,
    val set: DashboardSettings.(WidgetTextStyle) -> DashboardSettings
) {
    fun isModified(s: DashboardSettings): Boolean = get(s) != defaultVal
}

private val FRAME_SLIDERS = listOf(
    SliderSpec("Background Opacity", "%", 82, 0..100, get = { it.backgroundOpacityPercent }, set = { copy(backgroundOpacityPercent = it) }),
    SliderSpec("Widget Corner Radius", "dp", 20, 0..32, stepSize = 4, get = { it.cornerRadiusDp }, set = { copy(cornerRadiusDp = it) }),
    SliderSpec("Card & Pill Opacity", "%", Def.DEFAULT_CARD_OPACITY_PERCENT, 0..100, get = { it.cardOpacityPercent }, set = { copy(cardOpacityPercent = it) }),
    SliderSpec("Card Corner Radius", "dp", Def.DEFAULT_CARD_CORNER_DP, Def.MIN_CARD_CORNER_DP..Def.MAX_CARD_CORNER_DP, stepSize = 4, get = { it.cardCornerRadiusDp }, set = { copy(cardCornerRadiusDp = it) }),
    SliderSpec("Outer Padding (Horizontal)", "dp", Def.DEFAULT_WIDGET_PADDING_H_DP, 0..20, get = { it.widgetPaddingHorizontalDp }, set = { copy(widgetPaddingHorizontalDp = it) }),
    SliderSpec("Outer Padding (Vertical)", "dp", Def.DEFAULT_WIDGET_PADDING_V_DP, 0..20, get = { it.widgetPaddingVerticalDp }, set = { copy(widgetPaddingVerticalDp = it) }),
    SliderSpec("Space Between Cards", "dp", Def.DEFAULT_CARD_SPACING_DP, 0..16, get = { it.cardSpacingDp }, set = { copy(cardSpacingDp = it) })
)

private val NOTIF_TITLE_SIZE = SliderSpec("Title Size", "sp", Def.DEFAULT_NOTIF_TITLE_SP, 9..22, get = { it.notifTitleTextSp }, set = { copy(notifTitleTextSp = it) })
private val NOTIF_TITLE_STYLE = StyleSpec("Title Style", WidgetTextStyle.BOLD, { it.notifTitleStyle }, { copy(notifTitleStyle = it) })
private val NOTIF_BODY_SIZE = SliderSpec("Body & Messages Size", "sp", Def.DEFAULT_NOTIF_BODY_SP, 8..20, get = { it.notifBodyTextSp }, set = { copy(notifBodyTextSp = it) })
private val NOTIF_BODY_STYLE = StyleSpec("Body & Messages Style", WidgetTextStyle.MEDIUM, { it.notifBodyStyle }, { copy(notifBodyStyle = it) })
private val NOTIF_META_SIZE = SliderSpec("App Name & Time Size", "sp", Def.DEFAULT_NOTIF_META_SP, 8..18, get = { it.notifMetaTextSp }, set = { copy(notifMetaTextSp = it) })
private val NOTIF_META_STYLE = StyleSpec("App Name & Time Style", WidgetTextStyle.MEDIUM, { it.notifMetaStyle }, { copy(notifMetaStyle = it) })
private val NOTIF_ACTION_SIZE = SliderSpec("Action Buttons Size", "sp", Def.DEFAULT_NOTIF_ACTION_SP, 8..18, get = { it.notifActionTextSp }, set = { copy(notifActionTextSp = it) })
private val NOTIF_ACTION_STYLE = StyleSpec("Action Buttons Style", WidgetTextStyle.MEDIUM, { it.notifActionStyle }, { copy(notifActionStyle = it) })
private val NOTIF_EMPTY_SIZE = SliderSpec("\"No Notifications\" Size", "sp", Def.DEFAULT_EMPTY_NOTIFS_SP, 8..24, get = { it.emptyNotifsTextSp }, set = { copy(emptyNotifsTextSp = it) })
private val NOTIF_EMPTY_STYLE = StyleSpec("\"No Notifications\" Style", WidgetTextStyle.MEDIUM, { it.emptyNotifsStyle }, { copy(emptyNotifsStyle = it) })
private val NOTIF_MORE_SIZE = SliderSpec("\"N more\" Size", "sp", Def.DEFAULT_MORE_NOTIFS_SP, 8..22, get = { it.moreNotifsTextSp }, set = { copy(moreNotifsTextSp = it) })
private val NOTIF_MORE_STYLE = StyleSpec("\"N more\" Style", WidgetTextStyle.MEDIUM, { it.moreNotifsStyle }, { copy(moreNotifsStyle = it) })

private val NOTIF_ICON_SLIDERS = listOf(
    SliderSpec("App Icon Size", "dp", Def.DEFAULT_NOTIF_APP_ICON_DP, 14..40, get = { it.notifAppIconSizeDp }, set = { copy(notifAppIconSizeDp = it) }),
    SliderSpec("Action Button Icon Size", "dp", Def.DEFAULT_NOTIF_ACTION_ICON_DP, 10..24, get = { it.notifActionIconSizeDp }, set = { copy(notifActionIconSizeDp = it) }),
    SliderSpec("Close / Snooze Button Size", "dp", Def.DEFAULT_NOTIF_PILL_ICON_DP, 14..36, get = { it.notifQuickPillIconSizeDp }, set = { copy(notifQuickPillIconSizeDp = it) }),
    SliderSpec("Close / Snooze Corner Radius", "dp", Def.DEFAULT_NOTIF_PILL_CORNER_DP, Def.MIN_CARD_CORNER_DP..Def.MAX_CARD_CORNER_DP, stepSize = 4, pillAtMax = true, get = { it.notifQuickPillCornerRadiusDp }, set = { copy(notifQuickPillCornerRadiusDp = it) }),
    SliderSpec("Media Controls Icon Size", "dp", Def.DEFAULT_MEDIA_ICON_DP, 20..44, get = { it.mediaControlIconSizeDp }, set = { copy(mediaControlIconSizeDp = it) }),
    SliderSpec("Album Art / Avatar Size", "dp", Def.DEFAULT_NOTIF_LARGE_ICON_DP, 24..64, get = { it.notifLargeIconSizeDp }, set = { copy(notifLargeIconSizeDp = it) }),
    SliderSpec("Big Picture Max Height", "dp", Def.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP, 80..280, get = { it.notifBigPictureHeightDp }, set = { copy(notifBigPictureHeightDp = it) })
)

private val NOTIF_PADDING_SLIDERS = listOf(
    SliderSpec("Card Padding (Horizontal)", "dp", Def.DEFAULT_NOTIF_CARD_PADDING_H_DP, 4..18, get = { it.notifCardPaddingHorizontalDp }, set = { copy(notifCardPaddingHorizontalDp = it) }),
    SliderSpec("Card Padding (Vertical)", "dp", Def.DEFAULT_NOTIF_CARD_PADDING_V_DP, 2..16, get = { it.notifCardPaddingVerticalDp }, set = { copy(notifCardPaddingVerticalDp = it) }),
    SliderSpec("Action Button Row Padding", "dp", Def.DEFAULT_NOTIF_ACTION_ROW_PADDING_V_DP, 0..16, get = { it.notifActionRowPaddingVerticalDp }, set = { copy(notifActionRowPaddingVerticalDp = it) })
)

private val WEATHER_TEMP_SIZE = SliderSpec("Temperature Size", "sp", Def.DEFAULT_WEATHER_TEMP_SP, 14..34, get = { it.weatherTempTextSp }, set = { copy(weatherTempTextSp = it) })
private val WEATHER_TEMP_STYLE = StyleSpec("Temperature Style", WidgetTextStyle.BOLD, { it.weatherTempStyle }, { copy(weatherTempStyle = it) })
private val WEATHER_INFO_SIZE = SliderSpec("Location & Info Size", "sp", Def.DEFAULT_WEATHER_INFO_SP, 8..20, get = { it.weatherInfoTextSp }, set = { copy(weatherInfoTextSp = it) })
private val WEATHER_LOC_STYLE = StyleSpec("Location Style", WidgetTextStyle.MEDIUM, { it.weatherLocationStyle }, { copy(weatherLocationStyle = it) })
private val WEATHER_INFO_STYLE = StyleSpec("Condition, Feels & Info Style", WidgetTextStyle.MEDIUM, { it.weatherInfoStyle }, { copy(weatherInfoStyle = it) })
private val WEATHER_ICON_SIZE = SliderSpec("Weather Icon Size", "dp", Def.DEFAULT_WEATHER_ICON_DP, 18..52, get = { it.weatherIconSizeDp }, set = { copy(weatherIconSizeDp = it) })

private val CAL_DATE_SIZE = SliderSpec("Date Header Size", "sp", Def.DEFAULT_CALENDAR_DATE_SP, 9..22, get = { it.calendarDateTextSp }, set = { copy(calendarDateTextSp = it) })
private val CAL_DATE_STYLE = StyleSpec("Date Header Style", WidgetTextStyle.BOLD, { it.calendarDateStyle }, { copy(calendarDateStyle = it) })
private val CAL_EVENT_SIZE = SliderSpec("Events Size", "sp", Def.DEFAULT_CALENDAR_EVENT_SP, 8..20, get = { it.calendarEventTextSp }, set = { copy(calendarEventTextSp = it) })
private val CAL_EVENT_STYLE = StyleSpec("Event Title Style", WidgetTextStyle.MEDIUM, { it.calendarEventStyle }, { copy(calendarEventStyle = it) })
private val CAL_TIME_STYLE = StyleSpec("Event Time Style", WidgetTextStyle.MEDIUM, { it.calendarTimeStyle }, { copy(calendarTimeStyle = it) })
private val CAL_ICON_SIZE = SliderSpec("Calendar Icon Size", "dp", Def.DEFAULT_CALENDAR_ICON_DP, 10..26, get = { it.calendarIconSizeDp }, set = { copy(calendarIconSizeDp = it) })

private val WC_PADDING_SLIDERS = listOf(
    SliderSpec("Card Padding (Horizontal)", "dp", Def.DEFAULT_WC_CARD_PADDING_H_DP, 4..18, get = { it.wcCardPaddingHorizontalDp }, set = { copy(wcCardPaddingHorizontalDp = it) }),
    SliderSpec("Card Padding (Vertical)", "dp", Def.DEFAULT_WC_CARD_PADDING_V_DP, 2..16, get = { it.wcCardPaddingVerticalDp }, set = { copy(wcCardPaddingVerticalDp = it) })
)

private val BB_COUNT_SIZE = SliderSpec("Count Text Size", "sp", Def.DEFAULT_BOTTOM_BAR_SP, 8..22, get = { it.bottomBarTextSp }, set = { copy(bottomBarTextSp = it) })
private val BB_COUNT_STYLE = StyleSpec("Count Text Style", WidgetTextStyle.BOLD, { it.bottomBarCountStyle }, { copy(bottomBarCountStyle = it) })
private val BB_ICON_SIZE = SliderSpec("Icon Size", "dp", Def.DEFAULT_BOTTOM_BAR_ICON_DP, 12..34, get = { it.bottomBarIconSizeDp }, set = { copy(bottomBarIconSizeDp = it) })
private val BB_CORNER_RADIUS = SliderSpec("Corner Radius", "dp", Def.DEFAULT_BOTTOM_BAR_CORNER_DP, Def.MIN_CARD_CORNER_DP..Def.MAX_CARD_CORNER_DP, stepSize = 4, pillAtMax = true, get = { it.bottomBarCornerRadiusDp }, set = { copy(bottomBarCornerRadiusDp = it) })
private val BB_TOP_SPACING = SliderSpec("Top Spacing", "dp", Def.DEFAULT_BOTTOM_BAR_TOP_SPACING_DP, 0..16, get = { it.bottomBarTopSpacingDp }, set = { copy(bottomBarTopSpacingDp = it) })
private val BB_ICON_SPACING = SliderSpec("Icon Spacing", "dp", Def.DEFAULT_BOTTOM_BAR_ICON_SPACING_DP, 0..18, get = { it.bottomBarIconSpacingDp }, set = { copy(bottomBarIconSpacingDp = it) })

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
    var activeColorDialog by remember { mutableStateOf<ColorTarget?>(null) }
    var pendingReset by remember { mutableStateOf<ResetAction?>(null) }
    val cs = MaterialTheme.colorScheme

    val frameMods = remember(settings) {
        FRAME_SLIDERS.count { it.isModified(settings) } +
            (if (!settings.showWidgetBackground) 1 else 0) +
            (if (!settings.showWidgetBorder) 1 else 0) +
            (if (settings.widgetFontFamily != WidgetFontFamily.SANS_SERIF) 1 else 0) +
            (if (ColorTarget.WIDGET_BG.hasCustom(settings)) 1 else 0) +
            (if (ColorTarget.CARD_BG.hasCustom(settings)) 1 else 0)
    }

    val notifMods = remember(settings) {
        listOf(NOTIF_TITLE_SIZE, NOTIF_BODY_SIZE, NOTIF_META_SIZE, NOTIF_ACTION_SIZE, NOTIF_EMPTY_SIZE, NOTIF_MORE_SIZE).count { it.isModified(settings) } +
            listOf(NOTIF_TITLE_STYLE, NOTIF_BODY_STYLE, NOTIF_META_STYLE, NOTIF_ACTION_STYLE, NOTIF_EMPTY_STYLE, NOTIF_MORE_STYLE).count { it.isModified(settings) } +
            NOTIF_ICON_SLIDERS.count { it.isModified(settings) } +
            NOTIF_PADDING_SLIDERS.count { it.isModified(settings) } +
            listOf(ColorTarget.NOTIF_TITLE, ColorTarget.NOTIF_BODY, ColorTarget.NOTIF_META, ColorTarget.NOTIF_ACTION_TEXT, ColorTarget.EMPTY_NOTIFS, ColorTarget.MORE_NOTIFS).count { it.hasCustom(settings) } +
            (if (settings.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) 1 else 0)
    }

    val wcMods = remember(settings) {
        listOf(WEATHER_TEMP_SIZE, WEATHER_INFO_SIZE, WEATHER_ICON_SIZE, CAL_DATE_SIZE, CAL_EVENT_SIZE, CAL_ICON_SIZE).count { it.isModified(settings) } +
            listOf(WEATHER_TEMP_STYLE, WEATHER_LOC_STYLE, WEATHER_INFO_STYLE, CAL_DATE_STYLE, CAL_EVENT_STYLE, CAL_TIME_STYLE).count { it.isModified(settings) } +
            WC_PADDING_SLIDERS.count { it.isModified(settings) } +
            listOf(ColorTarget.WEATHER_TEMP, ColorTarget.WEATHER_INFO, ColorTarget.CALENDAR_DATE, ColorTarget.CALENDAR_EVENT).count { it.hasCustom(settings) }
    }

    val barMods = remember(settings) {
        listOf(BB_COUNT_SIZE, BB_ICON_SIZE, BB_CORNER_RADIUS, BB_TOP_SPACING, BB_ICON_SPACING).count { it.isModified(settings) } +
            (if (BB_COUNT_STYLE.isModified(settings)) 1 else 0) +
            (if (ColorTarget.BOTTOM_BAR_BG.hasCustom(settings)) 1 else 0) +
            (if (ColorTarget.BOTTOM_BAR_ICONS.hasCustom(settings)) 1 else 0)
    }

    val typographyMods = remember(settings) {
        (if (settings.widgetFontFamily != WidgetFontFamily.SANS_SERIF) 1 else 0) +
            (if (settings.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) 1 else 0) +
            listOf(WEATHER_TEMP_SIZE, WEATHER_INFO_SIZE, CAL_DATE_SIZE, CAL_EVENT_SIZE, NOTIF_TITLE_SIZE, NOTIF_BODY_SIZE, NOTIF_META_SIZE, NOTIF_ACTION_SIZE, NOTIF_EMPTY_SIZE, NOTIF_MORE_SIZE, BB_COUNT_SIZE).count { it.isModified(settings) } +
            listOf(WEATHER_TEMP_STYLE, WEATHER_LOC_STYLE, WEATHER_INFO_STYLE, CAL_DATE_STYLE, CAL_EVENT_STYLE, CAL_TIME_STYLE, NOTIF_TITLE_STYLE, NOTIF_BODY_STYLE, NOTIF_META_STYLE, NOTIF_ACTION_STYLE, NOTIF_EMPTY_STYLE, NOTIF_MORE_STYLE, BB_COUNT_STYLE).count { it.isModified(settings) }
    }
    val colorMods = remember(settings) { ColorTarget.entries.count { it.hasCustom(settings) } }
    val iconMods = remember(settings) {
        (listOf(WEATHER_ICON_SIZE, CAL_ICON_SIZE, BB_ICON_SIZE, BB_CORNER_RADIUS) + NOTIF_ICON_SLIDERS).count { it.isModified(settings) }
    }
    val spacingMods = remember(settings) {
        (FRAME_SLIDERS.drop(4) + NOTIF_PADDING_SLIDERS + WC_PADDING_SLIDERS + listOf(BB_TOP_SPACING, BB_ICON_SPACING)).count { it.isModified(settings) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WidgetFrameSection(
            settings = settings,
            badgeCount = frameMods,
            onEditColor = { activeColorDialog = it },
            onUpdate = onUpdateSettings
        )

        NotificationsSection(
            settings = settings,
            badgeCount = notifMods,
            onEditColor = { activeColorDialog = it },
            onUpdate = onUpdateSettings
        )

        WeatherCalendarSection(
            settings = settings,
            badgeCount = wcMods,
            onEditColor = { activeColorDialog = it },
            onUpdate = onUpdateSettings
        )

        BottomBarSection(
            settings = settings,
            badgeCount = barMods,
            onEditColor = { activeColorDialog = it },
            onUpdate = onUpdateSettings
        )

        RulesAndHistorySection(
            settings = settings,
            onOpenRules = onOpenRules,
            onUpdate = onUpdateSettings
        )

        BackupAndResetSection(
            typographyMods = typographyMods,
            colorMods = colorMods,
            iconMods = iconMods,
            spacingMods = spacingMods,
            onExportBackup = onExportBackup,
            onRestoreBackup = onRestoreBackup,
            onRequestReset = { pendingReset = it }
        )

        Spacer(Modifier.height(8.dp))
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

/* ----------------------------- SECTION CARDS ------------------------------ */

@Composable
private fun WidgetFrameSection(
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
private fun NotificationsSection(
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
private fun WeatherCalendarSection(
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
private fun BottomBarSection(
    settings: DashboardSettings,
    badgeCount: Int,
    onEditColor: (ColorTarget) -> Unit,
    onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val activeItems = listOf(
        settings.showNotificationsSection && settings.showBottomBarCount,
        settings.showNotificationsSection && settings.showBottomBarClearAll,
        settings.showBottomBarHistory,
        settings.showBottomBarSettings,
        settings.showBottomBarRefresh
    ).count { it }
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
                SubHeader("Buttons")
                Column(Modifier.fillMaxWidth()) {
                    if (settings.showNotificationsSection) {
                        SwitchRow("Notification Count", settings.showBottomBarCount) { onUpdate { copy(showBottomBarCount = it) } }
                        RowDivider()
                        SwitchRow("Clear All Button", settings.showBottomBarClearAll) { onUpdate { copy(showBottomBarClearAll = it) } }
                        RowDivider()
                    }
                    SwitchRow("History Button", settings.showBottomBarHistory) { onUpdate { copy(showBottomBarHistory = it) } }
                    RowDivider()
                    SwitchRow("Settings Button", settings.showBottomBarSettings) { onUpdate { copy(showBottomBarSettings = it) } }
                    RowDivider()
                    SwitchRow("Refresh Button", settings.showBottomBarRefresh) { onUpdate { copy(showBottomBarRefresh = it) } }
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
private fun RulesAndHistorySection(
    settings: DashboardSettings,
    onOpenRules: (() -> Unit)?,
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
    }
}

@Composable
private fun BackupAndResetSection(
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

/* ----------------------------- UI PRIMITIVES ------------------------------ */

@Composable
private fun SubHeader(title: String) = Text(
    text = title.uppercase(),
    style = MaterialTheme.typography.labelSmall,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.7.sp,
    color = MaterialTheme.colorScheme.primary
)

@Composable
private fun SectionDivider() = HorizontalDivider(
    Modifier.padding(vertical = 2.dp),
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
)

@Composable
private fun ResetChip(action: ResetAction, modCount: Int, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val active = modCount > 0
    Row(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) cs.primaryContainer else cs.surfaceContainerHigh.copy(alpha = 0.6f))
            .border(1.dp, if (active) cs.primary.copy(alpha = 0.5f) else cs.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .clickable(enabled = active, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            painterResource(R.drawable.ic_reset),
            null,
            tint = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (active) "${action.label} ($modCount)" else action.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant.copy(alpha = 0.55f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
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
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onEdit).padding(vertical = 3.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
