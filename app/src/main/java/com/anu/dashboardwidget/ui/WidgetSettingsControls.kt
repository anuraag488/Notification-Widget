package com.anu.dashboardwidget.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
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
import kotlin.math.roundToInt

internal enum class ColorTarget(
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
    MORE_NOTIFS("\"N more\" Color", "Overflow counter row", false, Def.DEFAULT_EMPTY_MORE_NOTIFS_COLOR_ARGB, Def.DEFAULT_EMPTY_MORE_NOTIFS_COLOR_ARGB, null, { it.moreNotifsColorArgb }, { copy(moreNotifsColorArgb = it) }),
    EMPTY_NOTIFS("\"No Notifications\" Color", "Empty state message", false, Def.DEFAULT_EMPTY_MORE_NOTIFS_COLOR_ARGB, Def.DEFAULT_EMPTY_MORE_NOTIFS_COLOR_ARGB, null, { it.emptyNotifsColorArgb }, { copy(emptyNotifsColorArgb = it) }),
    BOTTOM_BAR_ICONS("Bottom Bar Icons Color", "Rules, history, refresh & settings", false, 0xFFB8C4D8.toInt(), 0xFF475569.toInt(), null, { it.bottomBarColorArgb }, { copy(bottomBarColorArgb = it) });

    fun read(s: DashboardSettings, light: Boolean): Int? = get(s.activeColors(light))
    fun fallback(s: DashboardSettings, light: Boolean): Int =
        if (light) lightFallback else if (s.themeMode == WidgetThemeMode.AMOLED) (amoledFallback ?: darkFallback) else darkFallback
    fun write(s: DashboardSettings, light: Boolean, v: Int?): DashboardSettings = s.updateColors(light) { set(v) }
    fun resetBoth(s: DashboardSettings): DashboardSettings = write(write(s, false, null), true, null)
    fun hasCustom(s: DashboardSettings): Boolean = read(s, false) != null || read(s, true) != null
}

internal enum class ResetAction(val label: String, val title: String, val message: String, val apply: DashboardSettings.() -> DashboardSettings) {
    TYPOGRAPHY("Text", "Reset Typography?", "Restores font family, all text sizes, styles, and empty-state text.", { resetTypographyToDefaults() }),
    COLORS("Colors", "Reset All Custom Colors?", "Clears all Dark & Light color overrides back to Auto.", { resetColorsToDefaults() }),
    ICONS("Icons", "Reset Icon & Media Sizes?", "Restores all icon sizes, album art, photo height, and pill shapes.", { resetIconSizesToDefaults() }),
    SPACING("Spacing", "Reset Spacing & Padding?", "Restores widget margins, card gaps, card padding, and bottom bar spacing.", { resetSpacingToDefaults() })
}

internal data class SliderSpec(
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

internal data class StyleSpec(
    val label: String,
    val defaultVal: WidgetTextStyle,
    val get: (DashboardSettings) -> WidgetTextStyle,
    val set: DashboardSettings.(WidgetTextStyle) -> DashboardSettings
) {
    fun isModified(s: DashboardSettings): Boolean = get(s) != defaultVal
}

internal val FRAME_SLIDERS = listOf(
    SliderSpec("Background Opacity", "%", 82, 0..100, get = { it.backgroundOpacityPercent }, set = { copy(backgroundOpacityPercent = it) }),
    SliderSpec("Widget Corner Radius", "dp", 20, 0..32, stepSize = 4, get = { it.cornerRadiusDp }, set = { copy(cornerRadiusDp = it) }),
    SliderSpec("Card & Pill Opacity", "%", Def.DEFAULT_CARD_OPACITY_PERCENT, 0..100, get = { it.cardOpacityPercent }, set = { copy(cardOpacityPercent = it) }),
    SliderSpec("Card Corner Radius", "dp", Def.DEFAULT_CARD_CORNER_DP, Def.MIN_CARD_CORNER_DP..Def.MAX_CARD_CORNER_DP, stepSize = 4, get = { it.cardCornerRadiusDp }, set = { copy(cardCornerRadiusDp = it) }),
    SliderSpec("Outer Padding (Horizontal)", "dp", Def.DEFAULT_WIDGET_PADDING_H_DP, 0..20, get = { it.widgetPaddingHorizontalDp }, set = { copy(widgetPaddingHorizontalDp = it) }),
    SliderSpec("Outer Padding (Vertical)", "dp", Def.DEFAULT_WIDGET_PADDING_V_DP, 0..20, get = { it.widgetPaddingVerticalDp }, set = { copy(widgetPaddingVerticalDp = it) }),
    SliderSpec("Space Between Cards", "dp", Def.DEFAULT_CARD_SPACING_DP, 0..16, get = { it.cardSpacingDp }, set = { copy(cardSpacingDp = it) })
)

internal val NOTIF_TITLE_SIZE = SliderSpec("Title Size", "sp", Def.DEFAULT_NOTIF_TITLE_SP, 9..22, get = { it.notifTitleTextSp }, set = { copy(notifTitleTextSp = it) })
internal val NOTIF_TITLE_STYLE = StyleSpec("Title Style", WidgetTextStyle.BOLD, { it.notifTitleStyle }, { copy(notifTitleStyle = it) })
internal val NOTIF_BODY_SIZE = SliderSpec("Body & Messages Size", "sp", Def.DEFAULT_NOTIF_BODY_SP, 8..20, get = { it.notifBodyTextSp }, set = { copy(notifBodyTextSp = it) })
internal val NOTIF_BODY_STYLE = StyleSpec("Body & Messages Style", WidgetTextStyle.MEDIUM, { it.notifBodyStyle }, { copy(notifBodyStyle = it) })
internal val NOTIF_META_SIZE = SliderSpec("App Name & Time Size", "sp", Def.DEFAULT_NOTIF_META_SP, 8..18, get = { it.notifMetaTextSp }, set = { copy(notifMetaTextSp = it) })
internal val NOTIF_META_STYLE = StyleSpec("App Name & Time Style", WidgetTextStyle.MEDIUM, { it.notifMetaStyle }, { copy(notifMetaStyle = it) })
internal val NOTIF_ACTION_SIZE = SliderSpec("Action Buttons Size", "sp", Def.DEFAULT_NOTIF_ACTION_SP, 8..18, get = { it.notifActionTextSp }, set = { copy(notifActionTextSp = it) })
internal val NOTIF_ACTION_STYLE = StyleSpec("Action Buttons Style", WidgetTextStyle.MEDIUM, { it.notifActionStyle }, { copy(notifActionStyle = it) })
internal val NOTIF_EMPTY_SIZE = SliderSpec("\"No Notifications\" Size", "sp", Def.DEFAULT_EMPTY_NOTIFS_SP, 8..24, get = { it.emptyNotifsTextSp }, set = { copy(emptyNotifsTextSp = it) })
internal val NOTIF_EMPTY_STYLE = StyleSpec("\"No Notifications\" Style", WidgetTextStyle.MEDIUM, { it.emptyNotifsStyle }, { copy(emptyNotifsStyle = it) })
internal val NOTIF_MORE_SIZE = SliderSpec("\"N more\" Size", "sp", Def.DEFAULT_MORE_NOTIFS_SP, 8..22, get = { it.moreNotifsTextSp }, set = { copy(moreNotifsTextSp = it) })
internal val NOTIF_MORE_STYLE = StyleSpec("\"N more\" Style", WidgetTextStyle.MEDIUM, { it.moreNotifsStyle }, { copy(moreNotifsStyle = it) })

internal val NOTIF_ICON_SLIDERS = listOf(
    SliderSpec("App Icon Size", "dp", Def.DEFAULT_NOTIF_APP_ICON_DP, 14..40, get = { it.notifAppIconSizeDp }, set = { copy(notifAppIconSizeDp = it) }),
    SliderSpec("Action Button Icon Size", "dp", Def.DEFAULT_NOTIF_ACTION_ICON_DP, 10..24, get = { it.notifActionIconSizeDp }, set = { copy(notifActionIconSizeDp = it) }),
    SliderSpec("Close / Snooze Button Size", "dp", Def.DEFAULT_NOTIF_PILL_ICON_DP, 14..36, get = { it.notifQuickPillIconSizeDp }, set = { copy(notifQuickPillIconSizeDp = it) }),
    SliderSpec("Close / Snooze Corner Radius", "dp", Def.DEFAULT_NOTIF_PILL_CORNER_DP, Def.MIN_CARD_CORNER_DP..Def.MAX_CARD_CORNER_DP, stepSize = 4, pillAtMax = true, get = { it.notifQuickPillCornerRadiusDp }, set = { copy(notifQuickPillCornerRadiusDp = it) }),
    SliderSpec("Media Controls Icon Size", "dp", Def.DEFAULT_MEDIA_ICON_DP, 20..44, get = { it.mediaControlIconSizeDp }, set = { copy(mediaControlIconSizeDp = it) }),
    SliderSpec("Album Art / Avatar Size", "dp", Def.DEFAULT_NOTIF_LARGE_ICON_DP, 24..64, get = { it.notifLargeIconSizeDp }, set = { copy(notifLargeIconSizeDp = it) }),
    SliderSpec("Big Picture Max Height", "dp", Def.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP, 80..280, get = { it.notifBigPictureHeightDp }, set = { copy(notifBigPictureHeightDp = it) })
)

internal val NOTIF_PADDING_SLIDERS = listOf(
    SliderSpec("Card Padding (Horizontal)", "dp", Def.DEFAULT_NOTIF_CARD_PADDING_H_DP, 4..18, get = { it.notifCardPaddingHorizontalDp }, set = { copy(notifCardPaddingHorizontalDp = it) }),
    SliderSpec("Card Padding (Vertical)", "dp", Def.DEFAULT_NOTIF_CARD_PADDING_V_DP, 2..16, get = { it.notifCardPaddingVerticalDp }, set = { copy(notifCardPaddingVerticalDp = it) }),
    SliderSpec("Action Button Row Padding", "dp", Def.DEFAULT_NOTIF_ACTION_ROW_PADDING_V_DP, 0..16, get = { it.notifActionRowPaddingVerticalDp }, set = { copy(notifActionRowPaddingVerticalDp = it) })
)

internal val WEATHER_TEMP_SIZE = SliderSpec("Temperature Size", "sp", Def.DEFAULT_WEATHER_TEMP_SP, 14..34, get = { it.weatherTempTextSp }, set = { copy(weatherTempTextSp = it) })
internal val WEATHER_TEMP_STYLE = StyleSpec("Temperature Style", WidgetTextStyle.BOLD, { it.weatherTempStyle }, { copy(weatherTempStyle = it) })
internal val WEATHER_INFO_SIZE = SliderSpec("Location & Info Size", "sp", Def.DEFAULT_WEATHER_INFO_SP, 8..20, get = { it.weatherInfoTextSp }, set = { copy(weatherInfoTextSp = it) })
internal val WEATHER_LOC_STYLE = StyleSpec("Location Style", WidgetTextStyle.MEDIUM, { it.weatherLocationStyle }, { copy(weatherLocationStyle = it) })
internal val WEATHER_INFO_STYLE = StyleSpec("Condition, Feels & Info Style", WidgetTextStyle.MEDIUM, { it.weatherInfoStyle }, { copy(weatherInfoStyle = it) })
internal val WEATHER_ICON_SIZE = SliderSpec("Weather Icon Size", "dp", Def.DEFAULT_WEATHER_ICON_DP, 18..52, get = { it.weatherIconSizeDp }, set = { copy(weatherIconSizeDp = it) })

internal val CAL_DATE_SIZE = SliderSpec("Date Header Size", "sp", Def.DEFAULT_CALENDAR_DATE_SP, 9..22, get = { it.calendarDateTextSp }, set = { copy(calendarDateTextSp = it) })
internal val CAL_DATE_STYLE = StyleSpec("Date Header Style", WidgetTextStyle.BOLD, { it.calendarDateStyle }, { copy(calendarDateStyle = it) })
internal val CAL_EVENT_SIZE = SliderSpec("Events Size", "sp", Def.DEFAULT_CALENDAR_EVENT_SP, 8..20, get = { it.calendarEventTextSp }, set = { copy(calendarEventTextSp = it) })
internal val CAL_EVENT_STYLE = StyleSpec("Event Title Style", WidgetTextStyle.MEDIUM, { it.calendarEventStyle }, { copy(calendarEventStyle = it) })
internal val CAL_TIME_STYLE = StyleSpec("Event Time Style", WidgetTextStyle.MEDIUM, { it.calendarTimeStyle }, { copy(calendarTimeStyle = it) })
internal val CAL_ICON_SIZE = SliderSpec("Calendar Icon Size", "dp", Def.DEFAULT_CALENDAR_ICON_DP, 10..26, get = { it.calendarIconSizeDp }, set = { copy(calendarIconSizeDp = it) })

internal val WC_PADDING_SLIDERS = listOf(
    SliderSpec("Card Padding (Horizontal)", "dp", Def.DEFAULT_WC_CARD_PADDING_H_DP, 4..18, get = { it.wcCardPaddingHorizontalDp }, set = { copy(wcCardPaddingHorizontalDp = it) }),
    SliderSpec("Card Padding (Vertical)", "dp", Def.DEFAULT_WC_CARD_PADDING_V_DP, 2..16, get = { it.wcCardPaddingVerticalDp }, set = { copy(wcCardPaddingVerticalDp = it) })
)

internal val BB_COUNT_SIZE = SliderSpec("Count Text Size", "sp", Def.DEFAULT_BOTTOM_BAR_SP, 8..22, get = { it.bottomBarTextSp }, set = { copy(bottomBarTextSp = it) })
internal val BB_COUNT_STYLE = StyleSpec("Count Text Style", WidgetTextStyle.BOLD, { it.bottomBarCountStyle }, { copy(bottomBarCountStyle = it) })
internal val BB_ICON_SIZE = SliderSpec("Icon Size", "dp", Def.DEFAULT_BOTTOM_BAR_ICON_DP, 12..34, get = { it.bottomBarIconSizeDp }, set = { copy(bottomBarIconSizeDp = it) })
internal val BB_CORNER_RADIUS = SliderSpec("Corner Radius", "dp", Def.DEFAULT_BOTTOM_BAR_CORNER_DP, Def.MIN_CARD_CORNER_DP..Def.MAX_CARD_CORNER_DP, stepSize = 4, pillAtMax = true, get = { it.bottomBarCornerRadiusDp }, set = { copy(bottomBarCornerRadiusDp = it) })
internal val BB_TOP_SPACING = SliderSpec("Top Spacing", "dp", Def.DEFAULT_BOTTOM_BAR_TOP_SPACING_DP, 0..16, get = { it.bottomBarTopSpacingDp }, set = { copy(bottomBarTopSpacingDp = it) })
internal val BB_ICON_SPACING = SliderSpec("Icon Spacing", "dp", Def.DEFAULT_BOTTOM_BAR_ICON_SPACING_DP, 0..18, get = { it.bottomBarIconSpacingDp }, set = { copy(bottomBarIconSpacingDp = it) })

internal fun accentDisplayColor(opt: WidgetAccentOption, isLightTheme: Boolean): Color =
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

/* ----------------------------- UI PRIMITIVES ------------------------------ */

@Composable
internal fun SubHeader(title: String) = Text(
    text = title.uppercase(),
    style = MaterialTheme.typography.labelSmall,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.7.sp,
    color = MaterialTheme.colorScheme.primary
)

@Composable
internal fun SectionDivider() = HorizontalDivider(
    Modifier.padding(vertical = 2.dp),
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
)

@Composable
internal fun ResetChip(action: ResetAction, modCount: Int, modifier: Modifier, onClick: () -> Unit) {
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
internal fun SettingsCard(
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
internal fun ThemeTile(mode: WidgetThemeMode, selected: Boolean, accent: WidgetAccentOption, modifier: Modifier, onClick: () -> Unit) {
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
internal fun IconBadge(iconRes: Int) = Box(
    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer),
    contentAlignment = Alignment.Center
) { Icon(painterResource(iconRes), null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(17.dp)) }

@Composable
internal fun IconAction(iconRes: Int, desc: String, sizeDp: Int = 24, iconDp: Int = 13, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape).background(cs.primaryContainer).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(painterResource(iconRes), desc, tint = cs.onPrimaryContainer, modifier = Modifier.size(iconDp.dp)) }
}

@Composable
internal fun RowDivider() = HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

@Composable
internal fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, onCheckedChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = cs.onSurface)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun StepperRow(title: String, valueLabel: String, canDec: Boolean, canInc: Boolean, onDec: () -> Unit, onInc: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = cs.onSurface, modifier = Modifier.weight(1f))
        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh).border(1.dp, cs.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
            StepButton(false, canDec, "Decrease $title", onDec)
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = cs.onSurface, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.widthIn(min = 48.dp).padding(horizontal = 4.dp))
            StepButton(true, canInc, "Increase $title", onInc)
        }
    }
}

@Composable
private fun StepButton(isPlus: Boolean, enabled: Boolean, description: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tint = if (enabled) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.35f)
    Box(
        Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(12.dp)) {
            val inset = 1.dp.toPx(); val stroke = 2.dp.toPx()
            drawLine(tint, Offset(inset, size.height / 2f), Offset(size.width - inset, size.height / 2f), stroke, StrokeCap.Round)
            if (isPlus) drawLine(tint, Offset(size.width / 2f, inset), Offset(size.width / 2f, size.height - inset), stroke, StrokeCap.Round)
        }
    }
}

@Composable
internal fun StyleRow(spec: StyleSpec, settings: DashboardSettings, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
    val current = spec.get(settings); val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(spec.label, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (current != spec.defaultVal) IconAction(R.drawable.ic_reset, "Reset ${spec.label}") { onUpdate { spec.set(this, spec.defaultVal) } }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh).border(1.dp, cs.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            WidgetTextStyle.entries.forEach { style ->
                val sel = current == style
                Box(Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(9.dp)).background(if (sel) cs.primary else Color.Transparent).semantics { contentDescription = "${spec.label}: ${style.label}"; selected = sel; role = Role.RadioButton }.clickable { if (!sel) onUpdate { spec.set(this, style) } }, contentAlignment = Alignment.Center) {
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
internal fun SliderRow(spec: SliderSpec, settings: DashboardSettings, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
    val current = spec.get(settings); val mod = current != spec.defaultVal; val cs = MaterialTheme.colorScheme
    val valueText = if (spec.pillAtMax && current >= spec.range.last) "Pill" else "$current${spec.unit}"
    val steps = if (spec.stepSize > 1) (((spec.range.last - spec.range.first) / spec.stepSize) - 1).coerceAtLeast(0) else 0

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
internal fun DualColorRow(target: ColorTarget, settings: DashboardSettings, onEdit: () -> Unit, onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit) {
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
