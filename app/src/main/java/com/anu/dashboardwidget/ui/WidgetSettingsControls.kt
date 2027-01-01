package com.anu.dashboardwidget.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults as Def
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.WidgetAccentOption
import com.anu.dashboardwidget.model.WidgetColorScheme
import com.anu.dashboardwidget.model.WidgetTextStyle
import com.anu.dashboardwidget.model.WidgetThemeMode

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
    fun isModified(s: DashboardSettings) = get(s) != defaultVal
}

internal data class StyleSpec(
    val label: String,
    val defaultVal: WidgetTextStyle,
    val get: (DashboardSettings) -> WidgetTextStyle,
    val set: DashboardSettings.(WidgetTextStyle) -> DashboardSettings
) {
    fun isModified(s: DashboardSettings) = get(s) != defaultVal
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

internal fun accentDisplayColorArgb(opt: WidgetAccentOption, isLightTheme: Boolean): Int =
    if (isLightTheme && opt == WidgetAccentOption.MONO) 0xFF334155.toInt() else opt.colorArgb

internal class AccordionCardHolder(
    context: Context,
    palette: AppPalette,
    title: String,
    iconRes: Int,
    initiallyExpanded: Boolean = false,
    onExpandedChanged: ((Boolean) -> Unit)? = null
) {
    private var expanded = initiallyExpanded
    private lateinit var subtitleTv: TextView
    private lateinit var badgeTv: TextView
    private lateinit var arrowIv: ImageView
    private lateinit var bodyWrapper: LinearLayout
    lateinit var body: LinearLayout
        private set

    val root: LinearLayout = context.vBox {
        background = roundedDrawable(context, palette.surface, 18f, withAlpha(palette.outline, 0.5f), 1f)
        hBox {
            pad(14, 13)
            background = rippleOver(withAlpha(palette.primary, 0.10f), roundedDrawable(context, Color.TRANSPARENT, 18f))
            isClickable = true; isFocusable = true
            box(context.llp(context.dp(32), context.dp(32), end = 10)) {
                background = roundedDrawable(context, palette.primaryContainer, 10f)
                icon(iconRes, 17, palette.onPrimaryContainer, lp = context.flp(context.dp(17), context.dp(17), Gravity.CENTER))
            }
            vBox(context.llp(0, WRAP, 1f, end = 8)) {
                hBox {
                    text(title, sp = 15f, color = palette.onSurface, tf = mediumTypeface(), maxLines = 1, lp = context.llp(WRAP, WRAP))
                    badgeTv = text("", sp = 10f, color = palette.onPrimaryContainer, tf = mediumTypeface(), gravity = Gravity.CENTER, lp = context.llp(WRAP, context.dp(18), start = 6)) {
                        pad(6, 1); background = roundedDrawable(context, palette.primaryContainer, 999f); visible = false
                    }
                }
                subtitleTv = text("", sp = 12f, color = palette.onSurfaceVariant, maxLines = 1)
            }
            arrowIv = icon(R.drawable.ic_arrow_down, 20, palette.onSurfaceVariant) { rotation = if (expanded) 180f else 0f }
            setOnClickListener {
                expanded = !expanded
                bodyWrapper.visible = expanded
                arrowIv.animate().rotation(if (expanded) 180f else 0f).setDuration(150L).start()
                onExpandedChanged?.invoke(expanded)
            }
        }
        bodyWrapper = vBox {
            visible = expanded
            add(View(context), context.llp(MATCH, context.dp(1).coerceAtLeast(1), start = 14, end = 14)) {
                setBackgroundColor(withAlpha(palette.outlineVariant, 0.6f))
            }
            body = vBox { pad(14, 8, 14, 14) }
        }
    }

    fun bindHeader(subtitle: String, badgeCount: Int = 0) {
        subtitleTv.text = subtitle
        badgeTv.visible = badgeCount > 0
        if (badgeCount > 0) badgeTv.text = "$badgeCount custom"
    }
}

internal class SliderRowHolder(
    private val context: Context,
    private val palette: AppPalette,
    private val spec: SliderSpec,
    private val onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    private var binding = false
    private val stepCount = ((spec.range.last - spec.range.first) / spec.stepSize).coerceAtLeast(1)
    private lateinit var resetBtn: FrameLayout
    private lateinit var valueBadge: TextView
    private lateinit var seekBar: SeekBar

    val root: LinearLayout = context.vBox {
        pad(0, 4, 0, 2)
        hBox {
            text(spec.label, sp = 12.5f, color = palette.onSurface, tf = mediumTypeface(), maxLines = 1, lp = context.llp(0, WRAP, 1f, end = 6))
            resetBtn = add(createIconButton(context, palette, R.drawable.ic_reset, "Reset ${spec.label}", 24, 13, palette.onPrimaryContainer, palette.primaryContainer) {
                onUpdate { spec.set(this, spec.defaultVal) }
            }, context.llp(context.dp(24), context.dp(24), end = 6)) { visible = false }
            valueBadge = text("", sp = 11f, tf = Typeface.DEFAULT_BOLD, maxLines = 1, gravity = Gravity.CENTER) {
                minWidth = context.dp(46); pad(8, 2)
            }
        }
        seekBar = add(SeekBar(context), context.llp(MATCH, context.dp(34))) {
            max = stepCount; themeSeekBar(this, palette)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (binding || !fromUser) return
                    val nextVal = (spec.range.first + progress * spec.stepSize).coerceIn(spec.range)
                    updateBadge(nextVal)
                    onUpdate { spec.set(this, nextVal) }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }
    }

    private fun updateBadge(current: Int) {
        val mod = current != spec.defaultVal
        resetBtn.visible = mod
        valueBadge.text = if (spec.pillAtMax && current >= spec.range.last) "Pill" else "$current${spec.unit}"
        valueBadge.setTextColor(if (mod) palette.onPrimaryContainer else palette.onSurfaceVariant)
        valueBadge.background = roundedDrawable(context, if (mod) palette.primaryContainer else palette.surfaceHigh, 999f)
    }

    fun bind(settings: DashboardSettings) {
        val cur = spec.get(settings).coerceIn(spec.range)
        updateBadge(cur)
        val p = ((cur - spec.range.first) / spec.stepSize).coerceIn(0, stepCount)
        if (seekBar.progress != p) { binding = true; seekBar.progress = p; binding = false }
    }
}

internal class StyleRowHolder(
    private val context: Context,
    private val palette: AppPalette,
    private val spec: StyleSpec,
    private val onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    private lateinit var resetBtn: FrameLayout
    private val cells = LinkedHashMap<WidgetTextStyle, TextView>()

    val root: LinearLayout = context.vBox {
        pad(0, 4)
        hBox {
            text(spec.label, sp = 12f, color = palette.onSurfaceVariant, maxLines = 1, lp = context.llp(0, WRAP, 1f))
            resetBtn = add(createIconButton(context, palette, R.drawable.ic_reset, "Reset ${spec.label}", 24, 13, palette.onPrimaryContainer, palette.primaryContainer) {
                onUpdate { spec.set(this, spec.defaultVal) }
            }) { visible = false }
        }
        hBox(Gravity.CENTER_VERTICAL, context.llp(top = 4)) {
            pad(3)
            background = roundedDrawable(context, palette.surfaceHigh, 12f, withAlpha(palette.outlineVariant, 0.7f), 1f)
            WidgetTextStyle.entries.forEach { st ->
                val tf = when (st) {
                    WidgetTextStyle.BOLD -> Typeface.DEFAULT_BOLD
                    WidgetTextStyle.ITALIC -> Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                    WidgetTextStyle.BOLD_ITALIC -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
                    WidgetTextStyle.MEDIUM -> mediumTypeface()
                    WidgetTextStyle.REGULAR -> Typeface.DEFAULT
                }
                cells[st] = text(st.shortLabel, sp = 11f, tf = tf, maxLines = 1, gravity = Gravity.CENTER, lp = context.llp(0, context.dp(30), 1f, start = 1, end = 1)) {
                    setOnClickListener { onUpdate { spec.set(this, st) } }
                }
            }
        }
    }

    fun bind(settings: DashboardSettings) {
        val current = spec.get(settings)
        resetBtn.visible = current != spec.defaultVal
        cells.forEach { (st, tv) ->
            val sel = current == st
            tv.setTextColor(if (sel) palette.onPrimary else palette.onSurfaceVariant)
            tv.background = roundedDrawable(context, if (sel) palette.primary else Color.TRANSPARENT, 9f)
        }
    }
}

internal class DualColorRowHolder(
    private val context: Context,
    private val palette: AppPalette,
    private val target: ColorTarget,
    onEdit: () -> Unit,
    onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    private val darkBadge = SwatchBadgeHolder(context, palette, "D")
    private val lightBadge = SwatchBadgeHolder(context, palette, "L")
    private lateinit var resetBtn: FrameLayout

    val root: LinearLayout = context.hBox {
        minimumHeight = context.dp(44); pad(2, 4)
        background = rippleOver(withAlpha(palette.primary, 0.1f), roundedDrawable(context, Color.TRANSPARENT, 12f))
        isClickable = true; isFocusable = true
        vBox(context.llp(0, WRAP, 1f, end = 6)) {
            text(target.label, sp = 14f, color = palette.onSurface, tf = mediumTypeface(), maxLines = 1)
            text(target.subtitle, sp = 12f, color = palette.onSurfaceVariant, maxLines = 1)
        }
        add(darkBadge.root, context.llp(context.dp(46), context.dp(26), end = 6))
        add(lightBadge.root, context.llp(context.dp(46), context.dp(26), end = 6))
        resetBtn = add(createIconButton(context, palette, R.drawable.ic_reset, "Reset ${target.label}", 26, 14, palette.onPrimaryContainer, palette.primaryContainer) {
            onUpdate { target.resetBoth(this) }
        })
        setOnClickListener { onEdit() }
    }

    fun bind(settings: DashboardSettings) {
        val dark = target.read(settings, false)
        val light = target.read(settings, true)
        darkBadge.bind(dark, target.fallback(settings, false))
        lightBadge.bind(light, target.fallback(settings, true))
        resetBtn.visibility = if (dark != null || light != null) View.VISIBLE else View.INVISIBLE
    }

    private class SwatchBadgeHolder(private val context: Context, private val palette: AppPalette, tag: String) {
        private lateinit var tagTv: TextView
        private lateinit var dot: View
        val root: LinearLayout = context.hBox {
            pad(6, 0)
            tagTv = text(tag, sp = 11f, tf = Typeface.DEFAULT_BOLD, maxLines = 1, lp = context.llp(0, WRAP, 1f))
            dot = add(View(context), context.llp(context.dp(14), context.dp(14)))
        }

        fun bind(customArgb: Int?, fallbackArgb: Int) {
            val custom = customArgb != null
            root.background = roundedDrawable(context, if (custom) palette.primaryContainer else palette.surfaceHigh, 999f, if (custom) withAlpha(palette.primary, 0.7f) else palette.outlineVariant, if (custom) 1f else 0.75f)
            tagTv.setTextColor(if (custom) palette.onPrimaryContainer else palette.onSurfaceVariant)
            dot.background = circleDrawable(context, withAlpha(customArgb ?: fallbackArgb, if (custom) 1f else 0.85f), if (custom) palette.primary else palette.outline, if (custom) 1.25f else 0.75f)
        }
    }
}

internal class ResetChipHolder(
    private val context: Context,
    private val palette: AppPalette,
    private val action: ResetAction,
    onClick: () -> Unit
) {
    private lateinit var iconIv: ImageView
    private lateinit var labelTv: TextView

    val root: LinearLayout = context.hBox(Gravity.CENTER) {
        minimumHeight = context.dp(38); pad(10, 6)
        iconIv = icon(R.drawable.ic_reset, 14, lp = context.llp(context.dp(14), context.dp(14), end = 6))
        labelTv = text(action.label, sp = 12.5f, maxLines = 1)
        setOnClickListener { if (isEnabled) onClick() }
    }

    fun bind(modCount: Int) {
        val active = modCount > 0
        root.isEnabled = active; root.isClickable = active
        root.background = rippleOver(
            withAlpha(palette.primary, 0.16f),
            roundedDrawable(context, if (active) palette.primaryContainer else withAlpha(palette.surfaceHigh, 0.6f), 12f, if (active) withAlpha(palette.primary, 0.5f) else withAlpha(palette.outlineVariant, 0.6f), 1f)
        )
        iconIv.imageTintList = ColorStateList.valueOf(if (active) palette.onPrimaryContainer else withAlpha(palette.onSurfaceVariant, 0.45f))
        labelTv.text = if (active) "${action.label} ($modCount)" else action.label
        labelTv.typeface = if (active) mediumTypeface() else Typeface.DEFAULT
        labelTv.setTextColor(if (active) palette.onPrimaryContainer else withAlpha(palette.onSurfaceVariant, 0.55f))
    }
}
