package com.anu.dashboardwidget.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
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
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.WidgetAccentOption
import com.anu.dashboardwidget.model.WidgetColorScheme
import com.anu.dashboardwidget.model.WidgetFontFamily
import com.anu.dashboardwidget.model.WidgetTextStyle
import com.anu.dashboardwidget.model.WidgetThemeMode
import kotlin.math.roundToInt

private enum class SettingsSectionTab(
    val label: String,
    val iconRes: Int
) {
    LAYOUT("Layout", R.drawable.ic_layout),
    TEXT("Text", R.drawable.ic_typography),
    COLORS("Colors", R.drawable.ic_palette),
    ICONS("Icons", R.drawable.ic_shapes),
    BEHAVIOR("Behavior", R.drawable.ic_tune)
}

private enum class ColorTarget(
    val label: String,
    val subtitle: String,
    val isSurface: Boolean,
    val defaultDarkArgb: Int,
    val defaultLightArgb: Int,
    val get: (WidgetColorScheme) -> Int?,
    val set: WidgetColorScheme.(Int?) -> WidgetColorScheme
) {
    WIDGET_BG("Widget Background", "Outer container backdrop", true, 0xFF141822.toInt(), 0xFFF4F7FC.toInt(), { it.widgetBgColorArgb }, { copy(widgetBgColorArgb = it) }),
    CARD_BG("Card Background", "Weather, calendar & notification cards", true, 0xFF1E2534.toInt(), 0xFFFFFFFF.toInt(), { it.cardBgColorArgb }, { copy(cardBgColorArgb = it) }),
    BOTTOM_BAR_BG("Bottom Bar Pill", "Floating action dock surface", true, 0xFF1E2534.toInt(), 0xFFFFFFFF.toInt(), { it.bottomBarBgColorArgb }, { copy(bottomBarBgColorArgb = it) }),
    WEATHER_TEMP("Temperature", "Primary weather reading", false, 0xFFF8FAFC.toInt(), 0xFF0F172A.toInt(), { it.weatherTempColorArgb }, { copy(weatherTempColorArgb = it) }),
    WEATHER_INFO("Location & Info", "City, condition, feels & stats", false, 0xFF94A3B8.toInt(), 0xFF64748B.toInt(), { it.weatherInfoColorArgb }, { copy(weatherInfoColorArgb = it) }),
    CALENDAR_DATE("Date Header", "Day & date heading", false, 0xFFF8FAFC.toInt(), 0xFF0F172A.toInt(), { it.calendarDateColorArgb }, { copy(calendarDateColorArgb = it) }),
    CALENDAR_EVENT("Calendar Events", "Agenda titles & times", false, 0xFFCBD5E1.toInt(), 0xFF334155.toInt(), { it.calendarEventColorArgb }, { copy(calendarEventColorArgb = it) }),
    NOTIF_TITLE("Notification Title", "Headline & sender name", false, 0xFFF8FAFC.toInt(), 0xFF0F172A.toInt(), { it.notifTitleColorArgb }, { copy(notifTitleColorArgb = it) }),
    NOTIF_BODY("Notification Body", "Message & content text", false, 0xFFCBD5E1.toInt(), 0xFF475569.toInt(), { it.notifBodyColorArgb }, { copy(notifBodyColorArgb = it) }),
    NOTIF_META("App Name & Time", "Card header metadata", false, 0xFF94A3B8.toInt(), 0xFF64748B.toInt(), { it.notifMetaColorArgb }, { copy(notifMetaColorArgb = it) }),
    NOTIF_ACTION_TEXT("Actions & Media", "Reply chips & media buttons", false, 0xFFF8FAFC.toInt(), 0xFF0F172A.toInt(), { it.notifActionTextColorArgb }, { copy(notifActionTextColorArgb = it) }),
    MORE_NOTIFS("\"N more\" Text", "Overflow counter row", false, 0xFF94A3B8.toInt(), 0xFF64748B.toInt(), { it.moreNotifsColorArgb }, { copy(moreNotifsColorArgb = it) }),
    EMPTY_NOTIFS("\"No Notifications\"", "Empty state message", false, 0xFF94A3B8.toInt(), 0xFF64748B.toInt(), { it.emptyNotifsColorArgb }, { copy(emptyNotifsColorArgb = it) }),
    BOTTOM_BAR_ICONS("Bottom Bar Icons", "History, refresh & settings", false, 0xFFB8C4D8.toInt(), 0xFF475569.toInt(), { it.bottomBarColorArgb }, { copy(bottomBarColorArgb = it) });

    fun read(settings: DashboardSettings, forLight: Boolean): Int? = get(settings.activeColors(forLight))
    fun write(settings: DashboardSettings, forLight: Boolean, value: Int?): DashboardSettings =
        settings.updateColors(forLight) { set(value) }
    fun resetBoth(settings: DashboardSettings): DashboardSettings =
        write(write(settings, false, null), true, null)
}

private enum class ResetAction(
    val title: String,
    val message: String,
    val apply: DashboardSettings.() -> DashboardSettings
) {
    SPACING(
        "Reset Spacing & Padding?",
        "Restores widget outer margins, card gaps, card padding, and bottom bar spacing to defaults.",
        { resetSpacingToDefaults() }
    ),
    TYPOGRAPHY(
        "Reset Typography?",
        "Restores font family, all text sizes, text weights/styles, and empty-state copy to defaults.",
        { resetTypographyToDefaults() }
    ),
    COLORS(
        "Reset All Custom Colors?",
        "Clears all custom Dark and Light surface & text overrides back to Auto theme colors.",
        { resetColorsToDefaults() }
    ),
    ICONS(
        "Reset Icon & Shape Sizes?",
        "Restores weather, calendar, notification, media, album art, and bottom bar sizes to defaults.",
        { resetIconSizesToDefaults() }
    )
}

private enum class WidgetStylePreset(
    val label: String,
    val subtitle: String,
    val previewBg: Color,
    val previewCard: Color,
    val previewBorder: Color,
    val apply: DashboardSettings.() -> DashboardSettings
) {
    DEFAULT(
        "Default",
        "Balanced",
        Color(0xFF141822),
        Color(0xFF1E2534),
        Color(0x44FFFFFF),
        {
            copy(
                showWidgetBackground = true,
                backgroundOpacityPercent = 82,
                cardOpacityPercent = DashboardDefaults.DEFAULT_CARD_OPACITY_PERCENT,
                cornerRadiusDp = 20,
                cardCornerRadiusDp = DashboardDefaults.DEFAULT_CARD_CORNER_DP,
                showWidgetBorder = true,
                widgetPaddingHorizontalDp = DashboardDefaults.DEFAULT_WIDGET_PADDING_H_DP,
                widgetPaddingVerticalDp = DashboardDefaults.DEFAULT_WIDGET_PADDING_V_DP,
                cardSpacingDp = DashboardDefaults.DEFAULT_CARD_SPACING_DP
            )
        }
    ),
    FROSTED(
        "Frosted",
        "Soft glass",
        Color(0x88182234),
        Color(0xAA253248),
        Color(0x66FFFFFF),
        {
            copy(
                showWidgetBackground = true,
                backgroundOpacityPercent = 52,
                cardOpacityPercent = 72,
                cornerRadiusDp = 24,
                cardCornerRadiusDp = 16,
                showWidgetBorder = true,
                widgetPaddingHorizontalDp = 10,
                widgetPaddingVerticalDp = 10,
                cardSpacingDp = 8
            )
        }
    ),
    FLOATING(
        "Floating",
        "No frame",
        Color(0x00000000),
        Color(0xDD1E2534),
        Color(0x5594A3B8),
        {
            copy(
                showWidgetBackground = false,
                cardOpacityPercent = 90,
                cardCornerRadiusDp = 16,
                widgetPaddingHorizontalDp = 2,
                widgetPaddingVerticalDp = 2,
                cardSpacingDp = 8
            )
        }
    ),
    AMOLED_CLEAN(
        "AMOLED",
        "Pure black",
        Color(0xFF000000),
        Color(0xFF11141C),
        Color(0x33FFFFFF),
        {
            copy(
                themeMode = WidgetThemeMode.AMOLED,
                showWidgetBackground = true,
                backgroundOpacityPercent = 96,
                cardOpacityPercent = 100,
                cornerRadiusDp = 20,
                cardCornerRadiusDp = 12,
                showWidgetBorder = true
            )
        }
    ),
    COMPACT(
        "Compact",
        "Dense feed",
        Color(0xFF141822),
        Color(0xFF1E2534),
        Color(0x38FFFFFF),
        {
            copy(
                showWidgetBackground = true,
                backgroundOpacityPercent = 88,
                cardOpacityPercent = 92,
                cornerRadiusDp = 16,
                cardCornerRadiusDp = 8,
                widgetPaddingHorizontalDp = 6,
                widgetPaddingVerticalDp = 6,
                cardSpacingDp = 4,
                notifCardPaddingHorizontalDp = 8,
                notifCardPaddingVerticalDp = 5,
                wcCardPaddingHorizontalDp = 8,
                wcCardPaddingVerticalDp = 5
            )
        }
    )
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

private data class SearchEntry(
    val title: String,
    val subtitle: String,
    val keywords: String,
    val tab: SettingsSectionTab,
    val expandGroupKey: String? = null,
    val colorTarget: ColorTarget? = null
)

private val SETTINGS_SEARCH_INDEX: List<SearchEntry> = buildList {
    // Layout
    add(SearchEntry("Style Presets", "Default, Frosted, Floating, AMOLED, Compact", "preset glass minimal theme look", SettingsSectionTab.LAYOUT))
    add(SearchEntry("Visible Sections", "Weather, Calendar, Pin to top, Notifications", "show hide weather calendar pin notifications section", SettingsSectionTab.LAYOUT))
    add(SearchEntry("Theme & Accent", "System, Dark, AMOLED, Light & Accent color", "theme dark light amoled system accent cobalt emerald violet rose amber mono", SettingsSectionTab.LAYOUT))
    add(SearchEntry("Background & Corners", "Widget opacity, border, card opacity & corner radius", "background opacity transparent floating border corner radius card pill", SettingsSectionTab.LAYOUT))
    add(SearchEntry("Spacing & Padding", "Outer margins, card gap, card & bottom bar padding", "spacing padding margin gap horizontal vertical action row bottom bar", SettingsSectionTab.LAYOUT, expandGroupKey = "layout_spacing"))
    // Text
    add(SearchEntry("Widget Font Family", "Sans-Serif, Condensed, Light, Serif, Monospace, Launcher", "font typeface family serif mono condensed light", SettingsSectionTab.TEXT))
    add(SearchEntry("Weather Text", "Temperature, location & condition size/style", "weather temperature location condition size bold italic sp", SettingsSectionTab.TEXT, expandGroupKey = "text_weather"))
    add(SearchEntry("Calendar Text", "Date header, event title & time size/style", "calendar date event time size bold italic sp", SettingsSectionTab.TEXT, expandGroupKey = "text_calendar"))
    add(SearchEntry("Notifications Text", "Title, body, app name, time & action button text", "notification title body message meta app name action button size style", SettingsSectionTab.TEXT, expandGroupKey = "text_notifs"))
    add(SearchEntry("Empty, Overflow & Bottom Bar", "\"All caught up\" message, \"N more\" & count text", "empty no notifications caught up more overflow bottom bar count text", SettingsSectionTab.TEXT, expandGroupKey = "text_extra"))
    // Colors
    ColorTarget.entries.forEach { target ->
        add(SearchEntry(target.label, "${target.subtitle} • Dark & Light", "color tint theme dark light ${target.label} ${target.subtitle}", SettingsSectionTab.COLORS, colorTarget = target))
    }
    // Icons
    add(SearchEntry("Weather & Calendar Icons", "Weather icon & calendar icon sizes", "weather calendar icon size dp", SettingsSectionTab.ICONS, expandGroupKey = "icons_wc"))
    add(SearchEntry("Notification Icons & Media", "App icon, action icon, close/snooze pill, media, album art & photo height", "app icon action close snooze pill corner media controls album art avatar big picture height", SettingsSectionTab.ICONS, expandGroupKey = "icons_notif"))
    add(SearchEntry("Bottom Bar Icons & Shape", "Bottom bar icon size & corner radius", "bottom bar icon size corner radius pill", SettingsSectionTab.ICONS, expandGroupKey = "icons_bar"))
    // Behavior
    add(SearchEntry("Notification Display & Controls", "Full text, ongoing, actions, custom views, snooze & max count", "full text ongoing persistent reply media action icons custom layout snooze pill side left right duration max visible", SettingsSectionTab.BEHAVIOR))
    add(SearchEntry("Chat & Messaging", "Messages per chat, hide own replies & timestamps", "chat messages self you replies timestamps messaging", SettingsSectionTab.BEHAVIOR))
    add(SearchEntry("App Filtering & Rules", "Hide apps, keyword rules & quiet hours", "filter exclude hide app rules quiet hours", SettingsSectionTab.BEHAVIOR))
    add(SearchEntry("Notification History", "Record history & retention limit", "history record retention limit log", SettingsSectionTab.BEHAVIOR))
    add(SearchEntry("Backup & Restore", "Export or import all settings & rules as JSON", "backup restore export import json save", SettingsSectionTab.BEHAVIOR))
}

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
    onOpenRules: (() -> Unit)? = null,
    onExportBackup: (() -> Unit)? = null,
    onRestoreBackup: (() -> Unit)? = null
) {
    var activeTab by rememberSaveable { mutableStateOf(SettingsSectionTab.LAYOUT) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showLivePreview by rememberSaveable { mutableStateOf(false) }
    var forcedExpandKey by remember { mutableStateOf<String?>(null) }
    var activeColorDialog by remember { mutableStateOf<ColorTarget?>(null) }
    var pendingReset by remember { mutableStateOf<ResetAction?>(null) }

    val layoutModCount = remember(settings) { countLayoutModifications(settings) }
    val textModCount = remember(settings) { countTypographyModifications(settings) }
    val colorModCount = remember(settings) { countColorModifications(settings) }
    val iconModCount = remember(settings) { countIconModifications(settings) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Pinned Studio Control Bar: Search + Live Preview Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SettingsSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                modifier = Modifier.weight(1f)
            )
            PreviewToggleChip(
                expanded = showLivePreview,
                onClick = { showLivePreview = !showLivePreview }
            )
        }

        // Collapsible Live Mini Widget Preview
        AnimatedVisibility(
            visible = showLivePreview,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            ) {
                LiveMiniWidgetPreview(settings = settings)
            }
        }

        val trimmedQuery = searchQuery.trim()
        if (trimmedQuery.isNotEmpty()) {
            val matches = remember(trimmedQuery) {
                val terms = trimmedQuery.lowercase().split(" ").filter { it.isNotBlank() }
                SETTINGS_SEARCH_INDEX.filter { entry ->
                    val haystack = "${entry.title} ${entry.subtitle} ${entry.keywords} ${entry.tab.label}".lowercase()
                    terms.all { it in haystack }
                }
            }
            SettingsSearchResultsPane(
                query = trimmedQuery,
                matches = matches,
                onSelect = { entry ->
                    searchQuery = ""
                    activeTab = entry.tab
                    if (entry.expandGroupKey != null) {
                        forcedExpandKey = entry.expandGroupKey
                    }
                    if (entry.colorTarget != null) {
                        activeColorDialog = entry.colorTarget
                    }
                },
                modifier = Modifier.weight(1f)
            )
        } else {
            // Category Pill Rail
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsSectionTab.entries.forEach { tab ->
                    val modCount = when (tab) {
                        SettingsSectionTab.LAYOUT -> layoutModCount
                        SettingsSectionTab.TEXT -> textModCount
                        SettingsSectionTab.COLORS -> colorModCount
                        SettingsSectionTab.ICONS -> iconModCount
                        SettingsSectionTab.BEHAVIOR -> 0
                    }
                    CategoryPillTab(
                        tab = tab,
                        selected = activeTab == tab,
                        badgeCount = modCount,
                        onClick = { activeTab = tab }
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (activeTab) {
                    SettingsSectionTab.LAYOUT -> LayoutSettingsPage(
                        settings = settings,
                        forceExpandKey = forcedExpandKey,
                        onRequestResetSpacing = { pendingReset = ResetAction.SPACING },
                        onUpdateSettings = onUpdateSettings
                    )
                    SettingsSectionTab.TEXT -> TypographySettingsPage(
                        settings = settings,
                        forceExpandKey = forcedExpandKey,
                        onRequestResetAll = { pendingReset = ResetAction.TYPOGRAPHY },
                        onUpdateSettings = onUpdateSettings
                    )
                    SettingsSectionTab.COLORS -> ColorsSettingsPage(
                        settings = settings,
                        customCount = colorModCount,
                        onEditColor = { activeColorDialog = it },
                        onRequestResetAll = { pendingReset = ResetAction.COLORS },
                        onUpdateSettings = onUpdateSettings
                    )
                    SettingsSectionTab.ICONS -> IconsSettingsPage(
                        settings = settings,
                        forceExpandKey = forcedExpandKey,
                        onRequestResetAll = { pendingReset = ResetAction.ICONS },
                        onUpdateSettings = onUpdateSettings
                    )
                    SettingsSectionTab.BEHAVIOR -> BehaviorSettingsPage(
                        settings = settings,
                        onOpenRules = onOpenRules,
                        onUpdateSettings = onUpdateSettings,
                        onExportBackup = onExportBackup,
                        onRestoreBackup = onRestoreBackup
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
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

    pendingReset?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingReset = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = action.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = action.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingReset = null }) { Text("Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateSettings(action.apply)
                        pendingReset = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Reset")
                }
            }
        )
    }
}

/* -------------------------------------------------------------------------- */
/*  Studio Header Components: Search, Live Preview, Category Pills            */
/* -------------------------------------------------------------------------- */

@Composable
private fun SettingsSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(17.dp)
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "Search settings…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = "Clear search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun PreviewToggleChip(
    expanded: Boolean,
    onClick: () -> Unit
) {
    val bg = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (expanded) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val borderColor = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)

    Row(
        modifier = Modifier
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_preview),
            contentDescription = "Toggle live preview",
            tint = fg,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "Preview",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun CategoryPillTab(
    tab: SettingsSectionTab,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit
) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
    val content = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val borderColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(container)
            .border(if (selected) 1.25.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            painter = painterResource(tab.iconRes),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$badgeCount",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsSearchResultsPane(
    query: String,
    matches: List<SearchEntry>,
    onSelect: (SearchEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (matches.isEmpty()) {
            SettingsCardContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "No settings match \"$query\"",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Try searching for opacity, font, color, snooze, chat, or backup",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            Text(
                text = "${matches.size} matching setting${if (matches.size == 1) "" else "s"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            matches.forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                        .clickable { onSelect(entry) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(entry.tab.iconRes),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = entry.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = entry.tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun LiveMiniWidgetPreview(settings: DashboardSettings) {
    val systemDark = isSystemInDarkTheme()
    var previewLightInSystem by remember(systemDark) { mutableStateOf(!systemDark) }
    val isLight = when (settings.themeMode) {
        WidgetThemeMode.LIGHT -> true
        WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> false
        WidgetThemeMode.SYSTEM -> previewLightInSystem
    }

    val scheme = settings.activeColors(isLight)
    val font = settings.widgetFontFamily
    val composeFont = font.toComposeFontFamily()
    val accent = Color(settings.accentOption.colorArgb)
    val widgetBg = scheme.widgetBgColorArgb?.let { Color(it) }
        ?: if (isLight) Color(0xFFF4F7FC) else if (settings.themeMode == WidgetThemeMode.AMOLED) Color.Black else Color(0xFF141822)
    val cardBg = (scheme.cardBgColorArgb?.let { Color(it) }
        ?: if (isLight) Color.White else if (settings.themeMode == WidgetThemeMode.AMOLED) Color(0xFF11141C) else Color(0xFF1E2534))
        .copy(alpha = settings.cardOpacityPercent.coerceIn(0, 100) / 100f)
    val barBg = (scheme.bottomBarBgColorArgb?.let { Color(it) }
        ?: if (isLight) Color.White else if (settings.themeMode == WidgetThemeMode.AMOLED) Color(0xFF11141C) else Color(0xFF1E2534))
        .copy(alpha = settings.cardOpacityPercent.coerceIn(0, 100) / 100f)

    val tempColor = scheme.weatherTempColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val infoColor = scheme.weatherInfoColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF64748B) else Color(0xFF94A3B8)
    val dateColor = scheme.calendarDateColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val eventColor = scheme.calendarEventColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF334155) else Color(0xFFCBD5E1)
    val titleColor = scheme.notifTitleColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val bodyColor = scheme.notifBodyColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF475569) else Color(0xFFCBD5E1)
    val metaColor = scheme.notifMetaColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF64748B) else Color(0xFF94A3B8)
    val actionColor = scheme.notifActionTextColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val barIconColor = scheme.bottomBarColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF475569) else Color(0xFFB8C4D8)
    val borderStroke = (if (isLight) Color(0xFF0F172A) else Color.White).copy(alpha = 0.2f)

    val outerShape = RoundedCornerShape(settings.cornerRadiusDp.dp)
    val cardShape = RoundedCornerShape(settings.cardCornerRadiusDp.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    if (isLight) listOf(Color(0xFFCBD5E1), Color(0xFFDBEAFE))
                    else listOf(Color(0xFF090D16), Color(0xFF1A2438))
                )
            )
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Live Widget Preview • ${if (isLight) "Light" else settings.themeMode.label}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (isLight) Color(0xFF334155) else Color(0xFFCBD5E1)
            )
            if (settings.themeMode == WidgetThemeMode.SYSTEM) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background((if (isLight) Color(0xFF0F172A) else Color.White).copy(alpha = 0.14f))
                        .clickable { previewLightInSystem = !previewLightInSystem }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (isLight) "Switch to Dark" else "Switch to Light",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isLight) Color(0xFF0F172A) else Color.White
                    )
                }
            }
        }

        val frameModifier = if (settings.showWidgetBackground) {
            Modifier
                .fillMaxWidth()
                .clip(outerShape)
                .background(widgetBg.copy(alpha = settings.backgroundOpacityPercent.coerceIn(0, 100) / 100f))
                .then(
                    if (settings.showWidgetBorder) Modifier.border(1.dp, borderStroke, outerShape)
                    else Modifier
                )
                .padding(
                    horizontal = settings.widgetPaddingHorizontalDp.dp,
                    vertical = settings.widgetPaddingVerticalDp.dp
                )
        } else {
            Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = settings.widgetPaddingHorizontalDp.dp,
                    vertical = settings.widgetPaddingVerticalDp.dp
                )
        }

        Column(
            modifier = frameModifier,
            verticalArrangement = Arrangement.spacedBy(settings.cardSpacingDp.dp)
        ) {
            // Weather & Calendar Mini Card
            if (settings.showWeatherSection || settings.showCalendarSection) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(cardBg)
                        .border(0.75.dp, borderStroke, cardShape)
                        .padding(
                            horizontal = settings.wcCardPaddingHorizontalDp.dp,
                            vertical = settings.wcCardPaddingVerticalDp.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (settings.showWeatherSection) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_weather),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size((settings.weatherIconSizeDp * 0.78f).coerceIn(16f, 34f).dp)
                            )
                            Column {
                                Text(
                                    text = "26°",
                                    fontSize = (settings.weatherTempTextSp * 0.85f).coerceIn(13f, 24f).sp,
                                    fontFamily = composeFont,
                                    fontWeight = settings.weatherTempStyle.toComposeWeight(font),
                                    fontStyle = settings.weatherTempStyle.toComposeFontStyle(),
                                    color = tempColor,
                                    maxLines = 1
                                )
                                Text(
                                    text = "Clear • 29°/20°",
                                    fontSize = (settings.weatherInfoTextSp * 0.9f).coerceIn(8f, 14f).sp,
                                    fontFamily = composeFont,
                                    fontWeight = settings.weatherInfoStyle.toComposeWeight(font),
                                    fontStyle = settings.weatherInfoStyle.toComposeFontStyle(),
                                    color = infoColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (settings.showWeatherSection && settings.showCalendarSection) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(30.dp)
                                .background(borderStroke)
                        )
                    }
                    if (settings.showCalendarSection) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_calendar),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size((settings.calendarIconSizeDp * 0.85f).coerceIn(10f, 18f).dp)
                                )
                                Text(
                                    text = "Wed, Dec 30",
                                    fontSize = (settings.calendarDateTextSp * 0.9f).coerceIn(9f, 15f).sp,
                                    fontFamily = composeFont,
                                    fontWeight = settings.calendarDateStyle.toComposeWeight(font),
                                    fontStyle = settings.calendarDateStyle.toComposeFontStyle(),
                                    color = dateColor,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = "4:00 PM Design Review",
                                fontSize = (settings.calendarEventTextSp * 0.9f).coerceIn(8f, 14f).sp,
                                fontFamily = composeFont,
                                fontWeight = settings.calendarEventStyle.toComposeWeight(font),
                                fontStyle = settings.calendarEventStyle.toComposeFontStyle(),
                                color = eventColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Sample Notification Mini Card
            if (settings.showNotificationsSection) {
                val isLeftPill = settings.quickPillPosition == QuickPillPosition.LEFT
                val pillShape = RoundedCornerShape(settings.notifQuickPillCornerRadiusDp.dp)
                val pillControl: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .clip(pillShape)
                            .background((if (isLight) Color(0xFF0F172A) else Color.White).copy(alpha = 0.12f))
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val iconDp = (settings.notifQuickPillIconSizeDp * 0.58f).coerceIn(10f, 18f).dp
                        if (settings.showSnoozeButton) {
                            Icon(painterResource(R.drawable.ic_snooze), null, tint = metaColor, modifier = Modifier.size(iconDp))
                        }
                        Icon(painterResource(R.drawable.ic_close), null, tint = Color(0xFFF87171), modifier = Modifier.size(iconDp))
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(cardBg)
                        .border(1.25.dp, accent.copy(alpha = 0.75f), cardShape)
                        .padding(
                            horizontal = settings.notifCardPaddingHorizontalDp.dp,
                            vertical = settings.notifCardPaddingVerticalDp.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isLeftPill) pillControl()
                        Box(
                            modifier = Modifier
                                .size((settings.notifAppIconSizeDp * 0.8f).coerceIn(14f, 24f).dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_notifications),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size((settings.notifAppIconSizeDp * 0.5f).coerceIn(9f, 16f).dp)
                            )
                        }
                        Text(
                            text = "Messages • Now",
                            fontSize = (settings.notifMetaTextSp * 0.95f).coerceIn(8f, 14f).sp,
                            fontFamily = composeFont,
                            fontWeight = settings.notifMetaStyle.toComposeWeight(font),
                            fontStyle = settings.notifMetaStyle.toComposeFontStyle(),
                            color = metaColor,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        if (!isLeftPill) pillControl()
                    }
                    Text(
                        text = "Riya Sharma",
                        fontSize = (settings.notifTitleTextSp * 0.95f).coerceIn(9f, 16f).sp,
                        fontFamily = composeFont,
                        fontWeight = settings.notifTitleStyle.toComposeWeight(font),
                        fontStyle = settings.notifTitleStyle.toComposeFontStyle(),
                        color = titleColor,
                        maxLines = 1
                    )
                    Text(
                        text = "Are we still on for coffee at 7?",
                        fontSize = (settings.notifBodyTextSp * 0.95f).coerceIn(8f, 15f).sp,
                        fontFamily = composeFont,
                        fontWeight = settings.notifBodyStyle.toComposeWeight(font),
                        fontStyle = settings.notifBodyStyle.toComposeFontStyle(),
                        color = bodyColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (settings.showNotificationActions) {
                        Row(
                            modifier = Modifier.padding(top = settings.notifActionRowPaddingVerticalDp.coerceAtMost(6).dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (settings.showNotificationActionIcons) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_send),
                                        contentDescription = null,
                                        tint = actionColor,
                                        modifier = Modifier.size((settings.notifActionIconSizeDp * 0.85f).coerceIn(9f, 16f).dp)
                                    )
                                }
                                Text(
                                    text = "Reply",
                                    fontSize = (settings.notifActionTextSp * 0.95f).coerceIn(8f, 14f).sp,
                                    fontFamily = composeFont,
                                    fontWeight = settings.notifActionStyle.toComposeWeight(font),
                                    fontStyle = settings.notifActionStyle.toComposeFontStyle(),
                                    color = actionColor
                                )
                            }
                            Text(
                                text = "Mark read",
                                fontSize = (settings.notifActionTextSp * 0.95f).coerceIn(8f, 14f).sp,
                                fontFamily = composeFont,
                                fontWeight = settings.notifActionStyle.toComposeWeight(font),
                                fontStyle = settings.notifActionStyle.toComposeFontStyle(),
                                color = actionColor
                            )
                        }
                    }
                }
            }

            // Bottom Action Bar Mini Pill
            val barCorner = if (settings.bottomBarCornerRadiusDp >= DashboardDefaults.MAX_CARD_CORNER_DP) 999.dp else settings.bottomBarCornerRadiusDp.dp
            val barIconDp = (settings.bottomBarIconSizeDp * 0.78f).coerceIn(11f, 20f).dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = (settings.bottomBarTopSpacingDp * 0.5f).dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(barCorner))
                        .background(barBg)
                        .border(0.75.dp, borderStroke, RoundedCornerShape(barCorner))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(settings.bottomBarIconSpacingDp.coerceIn(4, 14).dp)
                ) {
                    Text(
                        text = "3",
                        fontSize = (settings.bottomBarTextSp * 0.95f).coerceIn(8f, 15f).sp,
                        fontFamily = composeFont,
                        fontWeight = settings.bottomBarCountStyle.toComposeWeight(font),
                        fontStyle = settings.bottomBarCountStyle.toComposeFontStyle(),
                        color = if (isLight) Color(0xFFDC2626) else Color(0xFFF87171)
                    )
                    Icon(painterResource(R.drawable.ic_clear_all), null, tint = if (isLight) Color(0xFFDC2626) else Color(0xFFF87171), modifier = Modifier.size(barIconDp))
                    Icon(painterResource(R.drawable.ic_history), null, tint = barIconColor, modifier = Modifier.size(barIconDp))
                    Icon(painterResource(R.drawable.ic_refresh), null, tint = barIconColor, modifier = Modifier.size(barIconDp))
                    Icon(painterResource(R.drawable.ic_settings), null, tint = barIconColor, modifier = Modifier.size(barIconDp))
                }
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/*  TAB 1: LAYOUT                                                             */
/* -------------------------------------------------------------------------- */

@Composable
private fun LayoutSettingsPage(
    settings: DashboardSettings,
    forceExpandKey: String?,
    onRequestResetSpacing: () -> Unit,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    // Quick Look Presets
    SettingsGroupCard(
        title = "Quick Look Presets",
        subtitle = "Apply a curated layout style with one tap",
        iconRes = R.drawable.ic_widgets
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WidgetStylePreset.entries.forEach { preset ->
                Column(
                    modifier = Modifier
                        .width(86.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .clickable { onUpdateSettings(preset.apply) }
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                Brush.linearGradient(listOf(Color(0xFF1E293B), Color(0xFF334155)))
                            )
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(6.dp))
                                .background(preset.previewBg)
                                .border(0.75.dp, preset.previewBorder, RoundedCornerShape(6.dp))
                                .padding(3.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(preset.previewCard)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(preset.previewCard)
                                )
                            }
                        }
                    }
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = preset.subtitle,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }

    // Theme & Accent
    SettingsGroupCard(
        title = "Theme & Accent",
        subtitle = "${settings.themeMode.label} theme • ${settings.accentOption.label} accent",
        iconRes = R.drawable.ic_palette
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WidgetThemeMode.entries.forEach { mode ->
                ThemeModeTile(
                    mode = mode,
                    selected = settings.themeMode == mode,
                    accentColor = Color(settings.accentOption.colorArgb),
                    onClick = { onUpdateSettings { copy(themeMode = mode) } },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        SettingsHairlineDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Accent Color",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = settings.accentOption.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetAccentOption.entries.forEach { opt ->
                val selected = settings.accentOption == opt
                val swatchColor = Color(opt.colorArgb)
                val checkTint = if (swatchColor.luminance() > 0.5f) Color(0xFF0F172A) else Color.White
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .border(
                            width = if (selected) 2.dp else 0.dp,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                            shape = CircleShape
                        )
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), CircleShape)
                        .clickable { onUpdateSettings { copy(accentOption = opt) } },
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = "Selected",
                            tint = checkTint,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }

    // Visible Sections
    SettingsGroupCard(
        title = "Visible Sections",
        subtitle = "Choose which dashboard modules appear on your widget",
        iconRes = R.drawable.ic_layout
    ) {
        ModernSwitchRow(
            title = "Weather & Date Header",
            checked = settings.showWeatherSection,
            onCheckedChange = { onUpdateSettings { copy(showWeatherSection = it) } }
        )
        SettingsHairlineDivider()
        ModernSwitchRow(
            title = "Upcoming Calendar Events",
            checked = settings.showCalendarSection,
            onCheckedChange = { onUpdateSettings { copy(showCalendarSection = it) } }
        )
        SettingsHairlineDivider()
        ModernSwitchRow(
            title = "Pin Weather & Calendar at top",
            subtitle = "Keep the 50/50 card fixed while notifications scroll",
            checked = settings.pinWeatherCalendarToTop,
            onCheckedChange = { onUpdateSettings { copy(pinWeatherCalendarToTop = it) } }
        )
        SettingsHairlineDivider()
        ModernSwitchRow(
            title = "Notifications List",
            checked = settings.showNotificationsSection,
            onCheckedChange = { onUpdateSettings { copy(showNotificationsSection = it) } }
        )
    }

    // Background & Corners
    SettingsGroupCard(
        title = "Background & Corners",
        subtitle = if (settings.showWidgetBackground) {
            "Frame ${settings.backgroundOpacityPercent}% • Cards ${settings.cardOpacityPercent}%"
        } else {
            "Floating cards • ${settings.cardOpacityPercent}% opacity"
        },
        iconRes = R.drawable.ic_shapes
    ) {
        ModernSwitchRow(
            title = "Show widget background",
            subtitle = "Disable for floating frosted cards directly on wallpaper",
            checked = settings.showWidgetBackground,
            onCheckedChange = { onUpdateSettings { copy(showWidgetBackground = it) } }
        )

        AnimatedVisibility(visible = settings.showWidgetBackground) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsHairlineDivider()
                RenderSlider(
                    SliderSpec("Background Opacity", "%", 82, 0..100, get = { it.backgroundOpacityPercent }, set = { copy(backgroundOpacityPercent = it) }),
                    settings,
                    onUpdateSettings
                )
                RenderSlider(
                    SliderSpec("Widget Corner Radius", "dp", 20, 0..32, stepSize = 4, get = { it.cornerRadiusDp }, set = { copy(cornerRadiusDp = it) }),
                    settings,
                    onUpdateSettings
                )
                ModernSwitchRow(
                    title = "Show Subtle Border",
                    checked = settings.showWidgetBorder,
                    onCheckedChange = { onUpdateSettings { copy(showWidgetBorder = it) } }
                )
            }
        }

        SettingsHairlineDivider()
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

    // Spacing & Padding (Collapsible)
    val spacingModCount = remember(settings) { countSpacingModifications(settings) }
    ExpandableSettingsCard(
        title = "Spacing & Padding",
        summary = "Outer ${settings.widgetPaddingHorizontalDp}×${settings.widgetPaddingVerticalDp}dp • Gap ${settings.cardSpacingDp}dp",
        iconRes = R.drawable.ic_tune,
        modifiedCount = spacingModCount,
        initiallyExpanded = forceExpandKey == "layout_spacing",
        forceExpanded = forceExpandKey == "layout_spacing",
        resetLabel = if (spacingModCount > 0) "Reset" else null,
        onReset = onRequestResetSpacing
    ) {
        SubGroupLabel("Widget Frame")
        RenderSlider(SliderSpec("Outer Padding (Horizontal)", "dp", DashboardDefaults.DEFAULT_WIDGET_PADDING_H_DP, 0..20, get = { it.widgetPaddingHorizontalDp }, set = { copy(widgetPaddingHorizontalDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Outer Padding (Vertical)", "dp", DashboardDefaults.DEFAULT_WIDGET_PADDING_V_DP, 0..20, get = { it.widgetPaddingVerticalDp }, set = { copy(widgetPaddingVerticalDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Space Between Cards", "dp", DashboardDefaults.DEFAULT_CARD_SPACING_DP, 0..16, get = { it.cardSpacingDp }, set = { copy(cardSpacingDp = it) }), settings, onUpdateSettings)

        SettingsHairlineDivider()
        SubGroupLabel("Notification Cards")
        RenderSlider(SliderSpec("Card Padding (Horizontal)", "dp", DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_H_DP, 4..18, get = { it.notifCardPaddingHorizontalDp }, set = { copy(notifCardPaddingHorizontalDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Card Padding (Vertical)", "dp", DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_V_DP, 2..16, get = { it.notifCardPaddingVerticalDp }, set = { copy(notifCardPaddingVerticalDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Action Button Row Padding", "dp", DashboardDefaults.DEFAULT_NOTIF_ACTION_ROW_PADDING_V_DP, 0..12, get = { it.notifActionRowPaddingVerticalDp }, set = { copy(notifActionRowPaddingVerticalDp = it) }), settings, onUpdateSettings)

        SettingsHairlineDivider()
        SubGroupLabel("Weather & Calendar Card")
        RenderSlider(SliderSpec("Card Padding (Horizontal)", "dp", DashboardDefaults.DEFAULT_WC_CARD_PADDING_H_DP, 4..18, get = { it.wcCardPaddingHorizontalDp }, set = { copy(wcCardPaddingHorizontalDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Card Padding (Vertical)", "dp", DashboardDefaults.DEFAULT_WC_CARD_PADDING_V_DP, 2..16, get = { it.wcCardPaddingVerticalDp }, set = { copy(wcCardPaddingVerticalDp = it) }), settings, onUpdateSettings)

        SettingsHairlineDivider()
        SubGroupLabel("Bottom Action Bar")
        RenderSlider(SliderSpec("Top Spacing", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_TOP_SPACING_DP, 0..16, get = { it.bottomBarTopSpacingDp }, set = { copy(bottomBarTopSpacingDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Icon Spacing", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_SPACING_DP, 0..18, get = { it.bottomBarIconSpacingDp }, set = { copy(bottomBarIconSpacingDp = it) }), settings, onUpdateSettings)
    }
}

@Composable
private fun ThemeModeTile(
    mode: WidgetThemeMode,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgTop = when (mode) {
        WidgetThemeMode.LIGHT -> Color(0xFFF4F7FC)
        WidgetThemeMode.AMOLED -> Color.Black
        WidgetThemeMode.DARK -> Color(0xFF141822)
        WidgetThemeMode.SYSTEM -> Color(0xFF1E293B)
    }
    val cardColor = when (mode) {
        WidgetThemeMode.LIGHT -> Color.White
        WidgetThemeMode.AMOLED -> Color(0xFF131620)
        WidgetThemeMode.DARK -> Color(0xFF222B3D)
        WidgetThemeMode.SYSTEM -> Color(0xFFE2E8F0)
    }
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f))
            .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (mode == WidgetThemeMode.SYSTEM) {
                        Brush.horizontalGradient(listOf(Color(0xFF141822), Color(0xFFF4F7FC)))
                    } else {
                        SolidColor(bgTop)
                    }
                )
                .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                .padding(4.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.65f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(accentColor)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(4.dp))
                        .background(cardColor)
                )
            }
        }
        Text(
            text = mode.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/* -------------------------------------------------------------------------- */
/*  TAB 2: TEXT & TYPOGRAPHY                                                  */
/* -------------------------------------------------------------------------- */

@Composable
private fun TypographySettingsPage(
    settings: DashboardSettings,
    forceExpandKey: String?,
    onRequestResetAll: () -> Unit,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val font = settings.widgetFontFamily
    val composeFont = font.toComposeFontFamily()
    val totalTypoMods = remember(settings) { countTypographyModifications(settings) }

    SettingsGroupCard(
        title = "Widget Typeface",
        subtitle = "Applied uniformly across weather, calendar, notifications & dock",
        iconRes = R.drawable.ic_typography,
        trailingActionLabel = if (totalTypoMods > 0) "Reset All" else null,
        onTrailingAction = onRequestResetAll
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WidgetFontFamily.entries.forEach { family ->
                val selected = font == family
                Column(
                    modifier = Modifier
                        .widthIn(min = 78.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
                        )
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onUpdateSettings { copy(widgetFontFamily = family) } }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Aa",
                        fontSize = 18.sp,
                        fontFamily = family.toComposeFontFamily(),
                        fontWeight = if (family == WidgetFontFamily.LIGHT) FontWeight.Light else FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = family.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }

        // Specimen Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Regular", fontFamily = composeFont, fontWeight = WidgetTextStyle.REGULAR.toComposeWeight(font), fontSize = 12.sp)
            Text("Medium", fontFamily = composeFont, fontWeight = WidgetTextStyle.MEDIUM.toComposeWeight(font), fontSize = 12.sp)
            Text("Bold", fontFamily = composeFont, fontWeight = WidgetTextStyle.BOLD.toComposeWeight(font), fontSize = 12.sp)
            Text("Italic", fontFamily = composeFont, fontWeight = WidgetTextStyle.ITALIC.toComposeWeight(font), fontStyle = FontStyle.Italic, fontSize = 12.sp)
        }
    }

    val weatherTextMods = listOf(
        settings.weatherTempTextSp != DashboardDefaults.DEFAULT_WEATHER_TEMP_SP,
        settings.weatherTempStyle != WidgetTextStyle.BOLD,
        settings.weatherInfoTextSp != DashboardDefaults.DEFAULT_WEATHER_INFO_SP,
        settings.weatherLocationStyle != WidgetTextStyle.MEDIUM,
        settings.weatherInfoStyle != WidgetTextStyle.REGULAR
    ).count { it }

    ExpandableSettingsCard(
        title = "Weather Text",
        summary = "Temp ${settings.weatherTempTextSp}sp ${settings.weatherTempStyle.shortLabel} • Info ${settings.weatherInfoTextSp}sp",
        iconRes = R.drawable.ic_weather,
        modifiedCount = weatherTextMods,
        initiallyExpanded = forceExpandKey == null || forceExpandKey == "text_weather",
        forceExpanded = forceExpandKey == "text_weather"
    ) {
        RenderSlider(SliderSpec("Temperature Size", "sp", DashboardDefaults.DEFAULT_WEATHER_TEMP_SP, 14..32, get = { it.weatherTempTextSp }, set = { copy(weatherTempTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Temperature Style", WidgetTextStyle.BOLD, { it.weatherTempStyle }, { copy(weatherTempStyle = it) }), settings, onUpdateSettings)
        SettingsHairlineDivider()
        RenderSlider(SliderSpec("Location & Info Size", "sp", DashboardDefaults.DEFAULT_WEATHER_INFO_SP, 8..18, get = { it.weatherInfoTextSp }, set = { copy(weatherInfoTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Location Style", WidgetTextStyle.MEDIUM, { it.weatherLocationStyle }, { copy(weatherLocationStyle = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Condition, Feels & Info Style", WidgetTextStyle.REGULAR, { it.weatherInfoStyle }, { copy(weatherInfoStyle = it) }), settings, onUpdateSettings)
    }

    val calTextMods = listOf(
        settings.calendarDateTextSp != DashboardDefaults.DEFAULT_CALENDAR_DATE_SP,
        settings.calendarDateStyle != WidgetTextStyle.BOLD,
        settings.calendarEventTextSp != DashboardDefaults.DEFAULT_CALENDAR_EVENT_SP,
        settings.calendarEventStyle != WidgetTextStyle.MEDIUM,
        settings.calendarTimeStyle != WidgetTextStyle.REGULAR
    ).count { it }

    ExpandableSettingsCard(
        title = "Calendar Text",
        summary = "Date ${settings.calendarDateTextSp}sp ${settings.calendarDateStyle.shortLabel} • Events ${settings.calendarEventTextSp}sp",
        iconRes = R.drawable.ic_calendar,
        modifiedCount = calTextMods,
        initiallyExpanded = forceExpandKey == "text_calendar",
        forceExpanded = forceExpandKey == "text_calendar"
    ) {
        RenderSlider(SliderSpec("Date Header Size", "sp", DashboardDefaults.DEFAULT_CALENDAR_DATE_SP, 9..20, get = { it.calendarDateTextSp }, set = { copy(calendarDateTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Date Header Style", WidgetTextStyle.BOLD, { it.calendarDateStyle }, { copy(calendarDateStyle = it) }), settings, onUpdateSettings)
        SettingsHairlineDivider()
        RenderSlider(SliderSpec("Events Size", "sp", DashboardDefaults.DEFAULT_CALENDAR_EVENT_SP, 8..18, get = { it.calendarEventTextSp }, set = { copy(calendarEventTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Event Title Style", WidgetTextStyle.MEDIUM, { it.calendarEventStyle }, { copy(calendarEventStyle = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Event Time Style", WidgetTextStyle.REGULAR, { it.calendarTimeStyle }, { copy(calendarTimeStyle = it) }), settings, onUpdateSettings)
    }

    val notifTextMods = listOf(
        settings.notifTitleTextSp != DashboardDefaults.DEFAULT_NOTIF_TITLE_SP,
        settings.notifTitleStyle != WidgetTextStyle.BOLD,
        settings.notifBodyTextSp != DashboardDefaults.DEFAULT_NOTIF_BODY_SP,
        settings.notifBodyStyle != WidgetTextStyle.REGULAR,
        settings.notifMetaTextSp != DashboardDefaults.DEFAULT_NOTIF_META_SP,
        settings.notifMetaStyle != WidgetTextStyle.MEDIUM,
        settings.notifActionTextSp != DashboardDefaults.DEFAULT_NOTIF_ACTION_SP,
        settings.notifActionStyle != WidgetTextStyle.MEDIUM
    ).count { it }

    ExpandableSettingsCard(
        title = "Notifications Text",
        summary = "Title ${settings.notifTitleTextSp}sp • Body ${settings.notifBodyTextSp}sp • Meta ${settings.notifMetaTextSp}sp",
        iconRes = R.drawable.ic_notifications,
        modifiedCount = notifTextMods,
        initiallyExpanded = forceExpandKey == "text_notifs",
        forceExpanded = forceExpandKey == "text_notifs"
    ) {
        RenderSlider(SliderSpec("Title Size", "sp", DashboardDefaults.DEFAULT_NOTIF_TITLE_SP, 9..20, get = { it.notifTitleTextSp }, set = { copy(notifTitleTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Title Style", WidgetTextStyle.BOLD, { it.notifTitleStyle }, { copy(notifTitleStyle = it) }), settings, onUpdateSettings)
        SettingsHairlineDivider()
        RenderSlider(SliderSpec("Body & Messages Size", "sp", DashboardDefaults.DEFAULT_NOTIF_BODY_SP, 8..18, get = { it.notifBodyTextSp }, set = { copy(notifBodyTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Body & Messages Style", WidgetTextStyle.REGULAR, { it.notifBodyStyle }, { copy(notifBodyStyle = it) }), settings, onUpdateSettings)
        SettingsHairlineDivider()
        RenderSlider(SliderSpec("App Name & Time Size", "sp", DashboardDefaults.DEFAULT_NOTIF_META_SP, 8..16, get = { it.notifMetaTextSp }, set = { copy(notifMetaTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("App Name & Time Style", WidgetTextStyle.MEDIUM, { it.notifMetaStyle }, { copy(notifMetaStyle = it) }), settings, onUpdateSettings)
        SettingsHairlineDivider()
        RenderSlider(SliderSpec("Action Buttons Size", "sp", DashboardDefaults.DEFAULT_NOTIF_ACTION_SP, 8..16, get = { it.notifActionTextSp }, set = { copy(notifActionTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Action Buttons Style", WidgetTextStyle.MEDIUM, { it.notifActionStyle }, { copy(notifActionStyle = it) }), settings, onUpdateSettings)
    }

    val extraTextMods = listOf(
        settings.emptyNotifsText != DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT,
        settings.emptyNotifsTextSp != DashboardDefaults.DEFAULT_EMPTY_NOTIFS_SP,
        settings.emptyNotifsStyle != WidgetTextStyle.REGULAR,
        settings.moreNotifsTextSp != DashboardDefaults.DEFAULT_MORE_NOTIFS_SP,
        settings.moreNotifsStyle != WidgetTextStyle.MEDIUM,
        settings.bottomBarTextSp != DashboardDefaults.DEFAULT_BOTTOM_BAR_SP,
        settings.bottomBarCountStyle != WidgetTextStyle.BOLD
    ).count { it }

    ExpandableSettingsCard(
        title = "Empty, Overflow & Bottom Bar",
        summary = "\"${settings.emptyNotifsText.ifBlank { "Hidden" }}\" • Count ${settings.bottomBarTextSp}sp",
        iconRes = R.drawable.ic_widgets,
        modifiedCount = extraTextMods,
        initiallyExpanded = forceExpandKey == "text_extra",
        forceExpanded = forceExpandKey == "text_extra"
    ) {
        val emptyVal = settings.emptyNotifsText
        val emptyModified = emptyVal != DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT
        OutlinedTextField(
            value = emptyVal,
            onValueChange = { next ->
                val clipped = next.take(60)
                if (clipped != emptyVal) onUpdateSettings { copy(emptyNotifsText = clipped) }
            },
            label = { Text("\"No Notifications\" Text") },
            placeholder = { Text("Leave blank to hide") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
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
        SettingsHairlineDivider()
        RenderSlider(SliderSpec("\"N more\" Size", "sp", DashboardDefaults.DEFAULT_MORE_NOTIFS_SP, 8..20, get = { it.moreNotifsTextSp }, set = { copy(moreNotifsTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("\"N more\" Style", WidgetTextStyle.MEDIUM, { it.moreNotifsStyle }, { copy(moreNotifsStyle = it) }), settings, onUpdateSettings)
        SettingsHairlineDivider()
        RenderSlider(SliderSpec("Bottom Bar Count Size", "sp", DashboardDefaults.DEFAULT_BOTTOM_BAR_SP, 8..22, get = { it.bottomBarTextSp }, set = { copy(bottomBarTextSp = it) }), settings, onUpdateSettings)
        RenderTextStyleRow(TextStyleSpec("Bottom Bar Count Style", WidgetTextStyle.BOLD, { it.bottomBarCountStyle }, { copy(bottomBarCountStyle = it) }), settings, onUpdateSettings)
    }
}

/* -------------------------------------------------------------------------- */
/*  TAB 3: COLORS                                                             */
/* -------------------------------------------------------------------------- */

@Composable
private fun ColorsSettingsPage(
    settings: DashboardSettings,
    customCount: Int,
    onEditColor: (ColorTarget) -> Unit,
    onRequestResetAll: () -> Unit,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    // Summary & Reset Banner
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_palette),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (customCount == 0) "Using Auto Theme Colors" else "$customCount custom color override${if (customCount == 1) "" else "s"}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Tap any row to tune Dark (D) & Light (L) independently",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (customCount > 0) {
            TextButton(
                onClick = onRequestResetAll,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text("Reset All", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    SettingsGroupCard(title = "Surfaces", iconRes = R.drawable.ic_layout) {
        val surfaceTargets = buildList {
            if (settings.showWidgetBackground) add(ColorTarget.WIDGET_BG)
            add(ColorTarget.CARD_BG)
            add(ColorTarget.BOTTOM_BAR_BG)
        }
        surfaceTargets.forEachIndexed { idx, target ->
            if (idx > 0) SettingsHairlineDivider()
            DualColorSettingRow(target, settings, { onEditColor(target) }, onUpdateSettings)
        }
    }

    SettingsGroupCard(title = "Weather & Calendar", iconRes = R.drawable.ic_weather) {
        val wcTargets = listOf(
            ColorTarget.WEATHER_TEMP,
            ColorTarget.WEATHER_INFO,
            ColorTarget.CALENDAR_DATE,
            ColorTarget.CALENDAR_EVENT
        )
        wcTargets.forEachIndexed { idx, target ->
            if (idx > 0) SettingsHairlineDivider()
            DualColorSettingRow(target, settings, { onEditColor(target) }, onUpdateSettings)
        }
    }

    SettingsGroupCard(title = "Notifications", iconRes = R.drawable.ic_notifications) {
        val notifTargets = listOf(
            ColorTarget.NOTIF_TITLE,
            ColorTarget.NOTIF_BODY,
            ColorTarget.NOTIF_META,
            ColorTarget.NOTIF_ACTION_TEXT,
            ColorTarget.MORE_NOTIFS,
            ColorTarget.EMPTY_NOTIFS
        )
        notifTargets.forEachIndexed { idx, target ->
            if (idx > 0) SettingsHairlineDivider()
            DualColorSettingRow(target, settings, { onEditColor(target) }, onUpdateSettings)
        }
    }

    SettingsGroupCard(title = "Bottom Action Bar", iconRes = R.drawable.ic_widgets) {
        DualColorSettingRow(ColorTarget.BOTTOM_BAR_ICONS, settings, { onEditColor(ColorTarget.BOTTOM_BAR_ICONS) }, onUpdateSettings)
    }
}

/* -------------------------------------------------------------------------- */
/*  TAB 4: ICONS & MEDIA                                                      */
/* -------------------------------------------------------------------------- */

@Composable
private fun IconsSettingsPage(
    settings: DashboardSettings,
    forceExpandKey: String?,
    onRequestResetAll: () -> Unit,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    val totalIconMods = remember(settings) { countIconModifications(settings) }

    val wcIconMods = listOf(
        settings.weatherIconSizeDp != DashboardDefaults.DEFAULT_WEATHER_ICON_DP,
        settings.calendarIconSizeDp != DashboardDefaults.DEFAULT_CALENDAR_ICON_DP
    ).count { it }

    ExpandableSettingsCard(
        title = "Weather & Calendar Icons",
        summary = "Weather ${settings.weatherIconSizeDp}dp • Calendar ${settings.calendarIconSizeDp}dp",
        iconRes = R.drawable.ic_weather,
        modifiedCount = wcIconMods,
        initiallyExpanded = true,
        forceExpanded = forceExpandKey == "icons_wc",
        resetLabel = if (totalIconMods > 0) "Reset All" else null,
        onReset = onRequestResetAll
    ) {
        RenderSlider(SliderSpec("Weather Icon Size", "dp", DashboardDefaults.DEFAULT_WEATHER_ICON_DP, 18..52, get = { it.weatherIconSizeDp }, set = { copy(weatherIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Calendar Icon Size", "dp", DashboardDefaults.DEFAULT_CALENDAR_ICON_DP, 10..26, get = { it.calendarIconSizeDp }, set = { copy(calendarIconSizeDp = it) }), settings, onUpdateSettings)
    }

    val notifIconMods = listOf(
        settings.notifAppIconSizeDp != DashboardDefaults.DEFAULT_NOTIF_APP_ICON_DP,
        settings.notifActionIconSizeDp != DashboardDefaults.DEFAULT_NOTIF_ACTION_ICON_DP,
        settings.notifQuickPillIconSizeDp != DashboardDefaults.DEFAULT_NOTIF_PILL_ICON_DP,
        settings.notifQuickPillCornerRadiusDp != DashboardDefaults.DEFAULT_NOTIF_PILL_CORNER_DP,
        settings.mediaControlIconSizeDp != DashboardDefaults.DEFAULT_MEDIA_ICON_DP,
        settings.notifLargeIconSizeDp != DashboardDefaults.DEFAULT_NOTIF_LARGE_ICON_DP,
        settings.notifBigPictureHeightDp != DashboardDefaults.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP
    ).count { it }

    ExpandableSettingsCard(
        title = "Notification Icons & Media",
        summary = "App ${settings.notifAppIconSizeDp}dp • Art ${settings.notifLargeIconSizeDp}dp • Photo ${settings.notifBigPictureHeightDp}dp",
        iconRes = R.drawable.ic_notifications,
        modifiedCount = notifIconMods,
        initiallyExpanded = forceExpandKey == null || forceExpandKey == "icons_notif",
        forceExpanded = forceExpandKey == "icons_notif"
    ) {
        RenderSlider(SliderSpec("App Icon Size", "dp", DashboardDefaults.DEFAULT_NOTIF_APP_ICON_DP, 14..40, get = { it.notifAppIconSizeDp }, set = { copy(notifAppIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Action Button Icon Size", "dp", DashboardDefaults.DEFAULT_NOTIF_ACTION_ICON_DP, 10..24, get = { it.notifActionIconSizeDp }, set = { copy(notifActionIconSizeDp = it) }), settings, onUpdateSettings)
        SettingsHairlineDivider()
        RenderSlider(SliderSpec("Close / Snooze Button Size", "dp", DashboardDefaults.DEFAULT_NOTIF_PILL_ICON_DP, 14..36, get = { it.notifQuickPillIconSizeDp }, set = { copy(notifQuickPillIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Close / Snooze Corner Radius", "dp", DashboardDefaults.DEFAULT_NOTIF_PILL_CORNER_DP, DashboardDefaults.MIN_CARD_CORNER_DP..DashboardDefaults.MAX_CARD_CORNER_DP, stepSize = 4, get = { it.notifQuickPillCornerRadiusDp }, set = { copy(notifQuickPillCornerRadiusDp = it) }), settings, onUpdateSettings)
        SettingsHairlineDivider()
        RenderSlider(SliderSpec("Media Controls Icon Size", "dp", DashboardDefaults.DEFAULT_MEDIA_ICON_DP, 20..44, get = { it.mediaControlIconSizeDp }, set = { copy(mediaControlIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Album Art / Avatar Size", "dp", DashboardDefaults.DEFAULT_NOTIF_LARGE_ICON_DP, 24..64, get = { it.notifLargeIconSizeDp }, set = { copy(notifLargeIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Big Picture Height", "dp", DashboardDefaults.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP, 64..220, get = { it.notifBigPictureHeightDp }, set = { copy(notifBigPictureHeightDp = it) }), settings, onUpdateSettings)
    }

    val barIconMods = listOf(
        settings.bottomBarIconSizeDp != DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_DP,
        settings.bottomBarCornerRadiusDp != DashboardDefaults.DEFAULT_BOTTOM_BAR_CORNER_DP
    ).count { it }

    ExpandableSettingsCard(
        title = "Bottom Bar Icons & Shape",
        summary = "Icons ${settings.bottomBarIconSizeDp}dp • Radius ${if (settings.bottomBarCornerRadiusDp >= DashboardDefaults.MAX_CARD_CORNER_DP) "Pill" else "${settings.bottomBarCornerRadiusDp}dp"}",
        iconRes = R.drawable.ic_widgets,
        modifiedCount = barIconMods,
        initiallyExpanded = forceExpandKey == "icons_bar",
        forceExpanded = forceExpandKey == "icons_bar"
    ) {
        RenderSlider(SliderSpec("Bottom Bar Icon Size", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_DP, 12..34, get = { it.bottomBarIconSizeDp }, set = { copy(bottomBarIconSizeDp = it) }), settings, onUpdateSettings)
        RenderSlider(SliderSpec("Bottom Bar Corner Radius", "dp", DashboardDefaults.DEFAULT_BOTTOM_BAR_CORNER_DP, DashboardDefaults.MIN_CARD_CORNER_DP..DashboardDefaults.MAX_CARD_CORNER_DP, stepSize = 4, pillAtMax = true, get = { it.bottomBarCornerRadiusDp }, set = { copy(bottomBarCornerRadiusDp = it) }), settings, onUpdateSettings)
    }
}

/* -------------------------------------------------------------------------- */
/*  TAB 5: BEHAVIOR                                                           */
/* -------------------------------------------------------------------------- */

@Composable
private fun BehaviorSettingsPage(
    settings: DashboardSettings,
    onOpenRules: (() -> Unit)?,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onExportBackup: (() -> Unit)?,
    onRestoreBackup: (() -> Unit)?
) {
    SettingsGroupCard(
        title = "Notification Display & Controls",
        subtitle = "Content expansion, actions & quick controls",
        iconRes = R.drawable.ic_notifications
    ) {
        ModernSwitchRow(
            title = "Show complete notification text",
            subtitle = "Expand full multi-line body & chat messages instead of 2-line preview",
            checked = settings.showFullNotificationText,
            onCheckedChange = { onUpdateSettings { copy(showFullNotificationText = it) } }
        )
        SettingsHairlineDivider()
        ModernSwitchRow(
            title = "Hide ongoing / persistent notifications",
            subtitle = "Media, calls & rules with 'Force show' still appear",
            checked = settings.hideOngoingNotifications,
            onCheckedChange = { onUpdateSettings { copy(hideOngoingNotifications = it) } }
        )
        SettingsHairlineDivider()
        ModernSwitchRow(
            title = "Show Reply, Media & Action buttons",
            checked = settings.showNotificationActions,
            onCheckedChange = { onUpdateSettings { copy(showNotificationActions = it) } }
        )
        AnimatedVisibility(visible = settings.showNotificationActions) {
            Column {
                SettingsHairlineDivider()
                ModernSwitchRow(
                    title = "Show action button icons",
                    subtitle = "Display each button's icon next to its label when provided",
                    checked = settings.showNotificationActionIcons,
                    onCheckedChange = { onUpdateSettings { copy(showNotificationActionIcons = it) } }
                )
            }
        }
        SettingsHairlineDivider()
        ModernSwitchRow(
            title = "Show apps' custom notification layouts",
            subtitle = "Render an app's custom content view inside the card when provided",
            checked = settings.showCustomContentViews,
            onCheckedChange = { onUpdateSettings { copy(showCustomContentViews = it) } }
        )
        SettingsHairlineDivider()
        ModernSwitchRow(
            title = "Show Snooze button",
            checked = settings.showSnoozeButton,
            onCheckedChange = { onUpdateSettings { copy(showSnoozeButton = it) } }
        )
        SettingsHairlineDivider()

        // Segmented Snooze/Dismiss Pill Side selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Snooze + Dismiss pill side", style = MaterialTheme.typography.bodyMedium)
                Text("Placement in card header", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                QuickPillPosition.entries.forEach { pos ->
                    val selected = settings.quickPillPosition == pos
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .clickable { onUpdateSettings { copy(quickPillPosition = pos) } }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = pos.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        SettingsHairlineDivider()
        ModernStepperRow(
            title = "Default snooze duration",
            valueLabel = DashboardDefaults.formatSnoozeLabel(settings.defaultSnoozeMinutes),
            canDecrement = settings.defaultSnoozeMinutes > DashboardDefaults.MIN_SNOOZE_MINUTES,
            canIncrement = settings.defaultSnoozeMinutes < DashboardDefaults.MAX_SNOOZE_MINUTES,
            onDecrement = { onUpdateSettings { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes - 5).coerceAtLeast(DashboardDefaults.MIN_SNOOZE_MINUTES)) } },
            onIncrement = { onUpdateSettings { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes + 5).coerceAtMost(DashboardDefaults.MAX_SNOOZE_MINUTES)) } }
        )
        SettingsHairlineDivider()
        ModernStepperRow(
            title = "Max visible notifications",
            valueLabel = "${settings.maxVisibleNotifications}",
            canDecrement = settings.maxVisibleNotifications > DashboardDefaults.MIN_NOTIF_COUNT,
            canIncrement = settings.maxVisibleNotifications < DashboardDefaults.MAX_NOTIF_COUNT,
            onDecrement = { onUpdateSettings { copy(maxVisibleNotifications = (maxVisibleNotifications - 1).coerceAtLeast(DashboardDefaults.MIN_NOTIF_COUNT)) } },
            onIncrement = { onUpdateSettings { copy(maxVisibleNotifications = (maxVisibleNotifications + 1).coerceAtMost(DashboardDefaults.MAX_NOTIF_COUNT)) } }
        )
    }

    SettingsGroupCard(
        title = "Chat & Messaging",
        subtitle = "Conversation thread formatting",
        iconRes = R.drawable.ic_send
    ) {
        ModernStepperRow(
            title = "Messages shown per chat",
            valueLabel = "${settings.maxChatMessages}",
            canDecrement = settings.maxChatMessages > DashboardDefaults.MIN_CHAT_MESSAGES,
            canIncrement = settings.maxChatMessages < DashboardDefaults.MAX_CHAT_MESSAGES,
            onDecrement = { onUpdateSettings { copy(maxChatMessages = (maxChatMessages - 1).coerceAtLeast(DashboardDefaults.MIN_CHAT_MESSAGES)) } },
            onIncrement = { onUpdateSettings { copy(maxChatMessages = (maxChatMessages + 1).coerceAtMost(DashboardDefaults.MAX_CHAT_MESSAGES)) } }
        )
        SettingsHairlineDivider()
        ModernSwitchRow(
            title = "Hide my own replies (\"You\")",
            subtitle = "Keep chat cards focused on incoming unread messages",
            checked = settings.hideSelfMessages,
            onCheckedChange = { onUpdateSettings { copy(hideSelfMessages = it) } }
        )
        SettingsHairlineDivider()
        ModernSwitchRow(
            title = "Show per-message timestamps",
            subtitle = "Display a subtle send time beside each message in chat threads",
            checked = settings.showMessageTimestamps,
            onCheckedChange = { onUpdateSettings { copy(showMessageTimestamps = it) } }
        )
    }

    if (onOpenRules != null) {
        SettingsGroupCard(
            title = "App Filtering & Exclusions",
            subtitle = "Hide apps, filter by keyword/category, or schedule quiet hours",
            iconRes = R.drawable.ic_rule
        ) {
            FilledTonalButton(
                onClick = onOpenRules,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(painterResource(R.drawable.ic_rule), contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open Notification Rules", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    SettingsGroupCard(
        title = "Notification History",
        subtitle = "Local archive of received and dismissed notifications",
        iconRes = R.drawable.ic_history
    ) {
        ModernSwitchRow(
            title = "Record Notification History",
            checked = settings.notificationHistoryEnabled,
            onCheckedChange = { onUpdateSettings { copy(notificationHistoryEnabled = it) } }
        )
        SettingsHairlineDivider()
        ModernStepperRow(
            title = "History retention limit",
            valueLabel = "${settings.notificationHistoryLimit}",
            canDecrement = settings.notificationHistoryLimit > DashboardDefaults.MIN_HISTORY_LIMIT,
            canIncrement = settings.notificationHistoryLimit < DashboardDefaults.MAX_HISTORY_LIMIT,
            onDecrement = { onUpdateSettings { copy(notificationHistoryLimit = (notificationHistoryLimit - 25).coerceAtLeast(DashboardDefaults.MIN_HISTORY_LIMIT)) } },
            onIncrement = { onUpdateSettings { copy(notificationHistoryLimit = (notificationHistoryLimit + 25).coerceAtMost(DashboardDefaults.MAX_HISTORY_LIMIT)) } }
        )
    }

    if (onExportBackup != null && onRestoreBackup != null) {
        SettingsGroupCard(
            title = "Backup & Restore",
            subtitle = "Export or restore all widget appearance, colors, typography, weather config, rules & history as JSON",
            iconRes = R.drawable.ic_backup
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onExportBackup,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(painterResource(R.drawable.ic_backup), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Backup", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onRestoreBackup,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(painterResource(R.drawable.ic_restore), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Restore", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/*  Redesigned Material 3 Settings Building Blocks                            */
/* -------------------------------------------------------------------------- */

@Composable
private fun SettingsCardContainer(
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content()
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    subtitle: String? = null,
    iconRes: Int,
    trailingActionLabel: String? = null,
    onTrailingAction: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    SettingsCardContainer {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailingActionLabel != null && onTrailingAction != null) {
                TextButton(
                    onClick = onTrailingAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 32.dp)
                ) {
                    Text(trailingActionLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        content()
    }
}

@Composable
private fun ExpandableSettingsCard(
    title: String,
    summary: String,
    iconRes: Int,
    modifiedCount: Int = 0,
    initiallyExpanded: Boolean = false,
    forceExpanded: Boolean = false,
    resetLabel: String? = null,
    onReset: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    if (forceExpanded && !expanded) {
        expanded = true
    }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "accordion_arrow"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 15.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (modifiedCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "$modifiedCount custom",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (resetLabel != null && onReset != null) {
                TextButton(
                    onClick = onReset,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 30.dp)
                ) {
                    Text(resetLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                }
            }
            Icon(
                painter = painterResource(R.drawable.ic_arrow_down),
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(arrowRotation)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 15.dp, end = 15.dp, bottom = 15.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SettingsHairlineDivider()
                content()
            }
        }
    }
}

@Composable
private fun SubGroupLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.6.sp,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun SettingsHairlineDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
}

@Composable
private fun ModernSwitchRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ModernStepperRow(
    title: String,
    valueLabel: String,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .padding(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(enabled = canDecrement, onClick = onDecrement),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "−",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (canDecrement) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                )
            }
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(min = 48.dp)
                    .padding(horizontal = 4.dp)
            )
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(enabled = canIncrement, onClick = onIncrement),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (canIncrement) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                )
            }
        }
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
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = spec.label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (isModified) {
                IconButton(
                    onClick = { onUpdateSettings { spec.set(this, spec.defaultVal) } },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_reset),
                        contentDescription = "Reset ${spec.label}",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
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
                        .clip(RoundedCornerShape(9.dp))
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

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = spec.label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isModified) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isModified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isModified) {
                IconButton(
                    onClick = { onUpdateSettings { spec.set(this, spec.defaultVal) } },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_reset),
                        contentDescription = "Reset ${spec.label}",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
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
    val isCustomized = darkColor != null || lightColor != null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onEdit)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = target.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = target.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        MiniThemeSwatchBadge("D", darkColor, target.defaultDarkArgb)
        MiniThemeSwatchBadge("L", lightColor, target.defaultLightArgb)
        if (isCustomized) {
            IconButton(
                onClick = { onUpdateSettings { target.resetBoth(this) } },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_reset),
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
    customColorArgb: Int?,
    fallbackArgb: Int
) {
    val isCustom = customColorArgb != null
    val resolvedColor = Color(customColorArgb ?: fallbackArgb)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (isCustom) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .border(
                width = if (isCustom) 1.dp else 0.75.dp,
                color = if (isCustom) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(999.dp)
            )
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = tag,
            style = MaterialTheme.typography.labelSmall,
            color = if (isCustom) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold
        )
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(resolvedColor.copy(alpha = if (isCustom) 1f else 0.55f))
                .border(
                    width = if (isCustom) 1.25.dp else 0.75.dp,
                    color = if (isCustom) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    shape = CircleShape
                )
        )
    }
}

/* -------------------------------------------------------------------------- */
/*  Modification Counters                                                     */
/* -------------------------------------------------------------------------- */

private fun countSpacingModifications(s: DashboardSettings): Int = listOf(
    s.widgetPaddingHorizontalDp != DashboardDefaults.DEFAULT_WIDGET_PADDING_H_DP,
    s.widgetPaddingVerticalDp != DashboardDefaults.DEFAULT_WIDGET_PADDING_V_DP,
    s.cardSpacingDp != DashboardDefaults.DEFAULT_CARD_SPACING_DP,
    s.notifCardPaddingHorizontalDp != DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_H_DP,
    s.notifCardPaddingVerticalDp != DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_V_DP,
    s.notifActionRowPaddingVerticalDp != DashboardDefaults.DEFAULT_NOTIF_ACTION_ROW_PADDING_V_DP,
    s.wcCardPaddingHorizontalDp != DashboardDefaults.DEFAULT_WC_CARD_PADDING_H_DP,
    s.wcCardPaddingVerticalDp != DashboardDefaults.DEFAULT_WC_CARD_PADDING_V_DP,
    s.bottomBarTopSpacingDp != DashboardDefaults.DEFAULT_BOTTOM_BAR_TOP_SPACING_DP,
    s.bottomBarIconSpacingDp != DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_SPACING_DP
).count { it }

private fun countLayoutModifications(s: DashboardSettings): Int =
    countSpacingModifications(s) + listOf(
        !s.showWidgetBackground,
        s.backgroundOpacityPercent != 82,
        s.cornerRadiusDp != 20,
        !s.showWidgetBorder,
        s.cardOpacityPercent != DashboardDefaults.DEFAULT_CARD_OPACITY_PERCENT,
        s.cardCornerRadiusDp != DashboardDefaults.DEFAULT_CARD_CORNER_DP
    ).count { it }

private fun countTypographyModifications(s: DashboardSettings): Int = listOf(
    s.widgetFontFamily != WidgetFontFamily.SANS_SERIF,
    s.weatherTempTextSp != DashboardDefaults.DEFAULT_WEATHER_TEMP_SP,
    s.weatherInfoTextSp != DashboardDefaults.DEFAULT_WEATHER_INFO_SP,
    s.calendarDateTextSp != DashboardDefaults.DEFAULT_CALENDAR_DATE_SP,
    s.calendarEventTextSp != DashboardDefaults.DEFAULT_CALENDAR_EVENT_SP,
    s.notifTitleTextSp != DashboardDefaults.DEFAULT_NOTIF_TITLE_SP,
    s.notifBodyTextSp != DashboardDefaults.DEFAULT_NOTIF_BODY_SP,
    s.notifMetaTextSp != DashboardDefaults.DEFAULT_NOTIF_META_SP,
    s.notifActionTextSp != DashboardDefaults.DEFAULT_NOTIF_ACTION_SP,
    s.moreNotifsTextSp != DashboardDefaults.DEFAULT_MORE_NOTIFS_SP,
    s.emptyNotifsText != DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT,
    s.emptyNotifsTextSp != DashboardDefaults.DEFAULT_EMPTY_NOTIFS_SP,
    s.bottomBarTextSp != DashboardDefaults.DEFAULT_BOTTOM_BAR_SP,
    s.weatherTempStyle != WidgetTextStyle.BOLD,
    s.weatherLocationStyle != WidgetTextStyle.MEDIUM,
    s.weatherInfoStyle != WidgetTextStyle.REGULAR,
    s.calendarDateStyle != WidgetTextStyle.BOLD,
    s.calendarEventStyle != WidgetTextStyle.MEDIUM,
    s.calendarTimeStyle != WidgetTextStyle.REGULAR,
    s.notifMetaStyle != WidgetTextStyle.MEDIUM,
    s.notifTitleStyle != WidgetTextStyle.BOLD,
    s.notifBodyStyle != WidgetTextStyle.REGULAR,
    s.notifActionStyle != WidgetTextStyle.MEDIUM,
    s.moreNotifsStyle != WidgetTextStyle.MEDIUM,
    s.emptyNotifsStyle != WidgetTextStyle.REGULAR,
    s.bottomBarCountStyle != WidgetTextStyle.BOLD
).count { it }

private fun countColorModifications(s: DashboardSettings): Int =
    ColorTarget.entries.sumOf { target ->
        (if (target.read(s, false) != null) 1 else 0) +
            (if (target.read(s, true) != null) 1 else 0)
    }

private fun countIconModifications(s: DashboardSettings): Int = listOf(
    s.weatherIconSizeDp != DashboardDefaults.DEFAULT_WEATHER_ICON_DP,
    s.calendarIconSizeDp != DashboardDefaults.DEFAULT_CALENDAR_ICON_DP,
    s.notifAppIconSizeDp != DashboardDefaults.DEFAULT_NOTIF_APP_ICON_DP,
    s.notifActionIconSizeDp != DashboardDefaults.DEFAULT_NOTIF_ACTION_ICON_DP,
    s.notifQuickPillIconSizeDp != DashboardDefaults.DEFAULT_NOTIF_PILL_ICON_DP,
    s.notifQuickPillCornerRadiusDp != DashboardDefaults.DEFAULT_NOTIF_PILL_CORNER_DP,
    s.mediaControlIconSizeDp != DashboardDefaults.DEFAULT_MEDIA_ICON_DP,
    s.notifLargeIconSizeDp != DashboardDefaults.DEFAULT_NOTIF_LARGE_ICON_DP,
    s.notifBigPictureHeightDp != DashboardDefaults.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP,
    s.bottomBarIconSizeDp != DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_DP,
    s.bottomBarCornerRadiusDp != DashboardDefaults.DEFAULT_BOTTOM_BAR_CORNER_DP
).count { it }
