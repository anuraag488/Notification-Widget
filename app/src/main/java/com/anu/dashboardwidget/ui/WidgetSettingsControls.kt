package com.anu.dashboardwidget.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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

internal enum class ResetAction(
    val label: String,
    val title: String,
    val message: String,
    val apply: DashboardSettings.() -> DashboardSettings
) {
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

internal fun accentDisplayColorArgb(opt: WidgetAccentOption, isLightTheme: Boolean): Int =
    if (isLightTheme && opt == WidgetAccentOption.MONO) 0xFF334155.toInt() else opt.colorArgb

internal class AccordionCardHolder(
    private val context: Context,
    private val palette: AppPalette,
    title: String,
    iconRes: Int,
    initiallyExpanded: Boolean = false,
    onExpandedChanged: ((Boolean) -> Unit)? = null
) {
    private var expanded = initiallyExpanded
    private val subtitleTv: TextView
    private val badgeTv: TextView
    private val arrowIv: ImageView
    private val bodyWrapper: LinearLayout
    val body: LinearLayout
    val root: LinearLayout

    init {
        val badgeIcon = FrameLayout(context).apply {
            val sz = context.dp(32)
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = context.dp(10) }
            background = roundedDrawable(context, palette.primaryContainer, 10f)
            addView(ImageView(context).apply {
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(palette.onPrimaryContainer)
                layoutParams = FrameLayout.LayoutParams(context.dp(17), context.dp(17), Gravity.CENTER)
            })
        }

        val titleTv = TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(palette.onSurface)
            typeface = mediumTypeface()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        badgeTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTextColor(palette.onPrimaryContainer)
            typeface = mediumTypeface()
            gravity = Gravity.CENTER
            setPadding(context.dp(6), context.dp(1), context.dp(6), context.dp(1))
            background = roundedDrawable(context, palette.primaryContainer, 999f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                context.dp(18)
            ).apply { marginStart = context.dp(6) }
            visibility = View.GONE
        }
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(titleTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(badgeTv)
        }
        subtitleTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.onSurfaceVariant)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val headerTextCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(titleRow)
            addView(subtitleTv)
        }
        arrowIv = ImageView(context).apply {
            setImageResource(R.drawable.ic_arrow_down)
            imageTintList = ColorStateList.valueOf(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(context.dp(20), context.dp(20))
            rotation = if (expanded) 180f else 0f
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(14), context.dp(13), context.dp(14), context.dp(13))
            background = rippleOver(withAlpha(palette.primary, 0.10f), roundedDrawable(context, Color.TRANSPARENT, 18f))
            isClickable = true
            isFocusable = true
            addView(badgeIcon)
            addView(headerTextCol)
            addView(arrowIv)
            setOnClickListener {
                expanded = !expanded
                bodyWrapper.visibility = if (expanded) View.VISIBLE else View.GONE
                arrowIv.animate().rotation(if (expanded) 180f else 0f).setDuration(150L).start()
                onExpandedChanged?.invoke(expanded)
            }
        }

        body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(14), context.dp(8), context.dp(14), context.dp(14))
        }
        bodyWrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (expanded) View.VISIBLE else View.GONE
            addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    context.dp(1).coerceAtLeast(1)
                ).apply {
                    marginStart = context.dp(14)
                    marginEnd = context.dp(14)
                }
                setBackgroundColor(withAlpha(palette.outlineVariant, 0.6f))
            })
            addView(body)
        }

        root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            background = roundedDrawable(
                context = context,
                fillColor = palette.surface,
                radiusDp = 18f,
                strokeColor = withAlpha(palette.outline, 0.5f),
                strokeWidthDp = 1f
            )
            addView(headerRow)
            addView(bodyWrapper)
        }
    }

    fun bindHeader(subtitle: String, badgeCount: Int = 0) {
        subtitleTv.text = subtitle
        if (badgeCount > 0) {
            badgeTv.visibility = View.VISIBLE
            badgeTv.text = "$badgeCount custom"
        } else {
            badgeTv.visibility = View.GONE
        }
    }
}

internal class SliderRowHolder(
    private val context: Context,
    private val palette: AppPalette,
    private val spec: SliderSpec,
    private val onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    private var binding = false
    private val resetBtn: FrameLayout
    private val valueBadge: TextView
    private val seekBar: SeekBar
    val root: LinearLayout

    private val stepCount: Int = ((spec.range.last - spec.range.first) / spec.stepSize).coerceAtLeast(1)

    init {
        resetBtn = createIconButton(
            context = context,
            palette = palette,
            iconRes = R.drawable.ic_reset,
            contentDesc = "Reset ${spec.label}",
            sizeDp = 24,
            iconDp = 13,
            tint = palette.onPrimaryContainer,
            bgColor = palette.primaryContainer
        ) {
            onUpdate { spec.set(this, spec.defaultVal) }
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = context.dp(6)
            visibility = View.GONE
        }

        valueBadge = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = context.dp(46)
            setPadding(context.dp(8), context.dp(2), context.dp(8), context.dp(2))
            maxLines = 1
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = spec.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.onSurface)
                typeface = mediumTypeface()
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = context.dp(6)
                }
            })
            addView(resetBtn)
            addView(valueBadge)
        }

        seekBar = SeekBar(context).apply {
            max = stepCount
            themeSeekBar(this, palette)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                context.dp(34)
            )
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

        root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, context.dp(4), 0, context.dp(2))
            addView(topRow)
            addView(seekBar)
        }
    }

    private fun updateBadge(current: Int) {
        val mod = current != spec.defaultVal
        resetBtn.visibility = if (mod) View.VISIBLE else View.GONE
        valueBadge.text = if (spec.pillAtMax && current >= spec.range.last) "Pill" else "$current${spec.unit}"
        valueBadge.setTextColor(if (mod) palette.onPrimaryContainer else palette.onSurfaceVariant)
        valueBadge.background = roundedDrawable(
            context,
            if (mod) palette.primaryContainer else palette.surfaceHigh,
            999f
        )
    }

    fun bind(settings: DashboardSettings) {
        val current = spec.get(settings).coerceIn(spec.range)
        updateBadge(current)
        val targetProgress = ((current - spec.range.first) / spec.stepSize).coerceIn(0, stepCount)
        if (seekBar.progress != targetProgress) {
            binding = true
            seekBar.progress = targetProgress
            binding = false
        }
    }
}

internal class StyleRowHolder(
    private val context: Context,
    private val palette: AppPalette,
    private val spec: StyleSpec,
    private val onUpdate: (DashboardSettings.() -> DashboardSettings) -> Unit
) {
    private val resetBtn: FrameLayout
    private val cells = LinkedHashMap<WidgetTextStyle, TextView>()
    val root: LinearLayout

    init {
        resetBtn = createIconButton(
            context = context,
            palette = palette,
            iconRes = R.drawable.ic_reset,
            contentDesc = "Reset ${spec.label}",
            sizeDp = 24,
            iconDp = 13,
            tint = palette.onPrimaryContainer,
            bgColor = palette.primaryContainer
        ) {
            onUpdate { spec.set(this, spec.defaultVal) }
        }.apply { visibility = View.GONE }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = spec.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.onSurfaceVariant)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(resetBtn)
        }

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(context.dp(3), context.dp(3), context.dp(3), context.dp(3))
            background = roundedDrawable(context, palette.surfaceHigh, 12f, withAlpha(palette.outlineVariant, 0.7f), 1f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(4) }
        }
        WidgetTextStyle.entries.forEach { st ->
            val tv = TextView(context).apply {
                text = st.shortLabel
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                maxLines = 1
                typeface = when (st) {
                    WidgetTextStyle.BOLD -> Typeface.DEFAULT_BOLD
                    WidgetTextStyle.ITALIC -> Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                    WidgetTextStyle.BOLD_ITALIC -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
                    WidgetTextStyle.MEDIUM -> mediumTypeface()
                    WidgetTextStyle.REGULAR -> Typeface.DEFAULT
                }
                layoutParams = LinearLayout.LayoutParams(0, context.dp(30), 1f).apply {
                    marginStart = context.dp(1)
                    marginEnd = context.dp(1)
                }
                setOnClickListener { onUpdate { spec.set(this, st) } }
            }
            cells[st] = tv
            bar.addView(tv)
        }

        root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, context.dp(4), 0, context.dp(4))
            addView(topRow)
            addView(bar)
        }
    }

    fun bind(settings: DashboardSettings) {
        val current = spec.get(settings)
        resetBtn.visibility = if (current != spec.defaultVal) View.VISIBLE else View.GONE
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
    private val darkBadge: SwatchBadgeHolder
    private val lightBadge: SwatchBadgeHolder
    private val resetBtn: FrameLayout
    val root: LinearLayout

    init {
        darkBadge = SwatchBadgeHolder(context, palette, "D")
        lightBadge = SwatchBadgeHolder(context, palette, "L")
        resetBtn = createIconButton(
            context = context,
            palette = palette,
            iconRes = R.drawable.ic_reset,
            contentDesc = "Reset ${target.label}",
            sizeDp = 26,
            iconDp = 14,
            tint = palette.onPrimaryContainer,
            bgColor = palette.primaryContainer
        ) {
            onUpdate { target.resetBoth(this) }
        }

        root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(44)
            setPadding(context.dp(2), context.dp(4), context.dp(2), context.dp(4))
            background = rippleOver(withAlpha(palette.primary, 0.1f), roundedDrawable(context, Color.TRANSPARENT, 12f))
            isClickable = true
            isFocusable = true
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = context.dp(6)
                }
                addView(TextView(context).apply {
                    text = target.label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(palette.onSurface)
                    typeface = mediumTypeface()
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                addView(TextView(context).apply {
                    text = target.subtitle
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(palette.onSurfaceVariant)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
            })
            addView(darkBadge.root.apply {
                layoutParams = LinearLayout.LayoutParams(context.dp(46), context.dp(26)).apply {
                    marginEnd = context.dp(6)
                }
            })
            addView(lightBadge.root.apply {
                layoutParams = LinearLayout.LayoutParams(context.dp(46), context.dp(26)).apply {
                    marginEnd = context.dp(6)
                }
            })
            addView(resetBtn)
            setOnClickListener { onEdit() }
        }
    }

    fun bind(settings: DashboardSettings) {
        val dark = target.read(settings, false)
        val light = target.read(settings, true)
        darkBadge.bind(dark, target.fallback(settings, false))
        lightBadge.bind(light, target.fallback(settings, true))
        resetBtn.visibility = if (dark != null || light != null) View.VISIBLE else View.INVISIBLE
    }

    private class SwatchBadgeHolder(
        private val context: Context,
        private val palette: AppPalette,
        tag: String
    ) {
        private val tagTv = TextView(context).apply {
            text = tag
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }
        private val dot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(14), context.dp(14))
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(6), 0, context.dp(6), 0)
            addView(tagTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(dot)
        }

        fun bind(customArgb: Int?, fallbackArgb: Int) {
            val custom = customArgb != null
            root.background = roundedDrawable(
                context = context,
                fillColor = if (custom) palette.primaryContainer else palette.surfaceHigh,
                radiusDp = 999f,
                strokeColor = if (custom) withAlpha(palette.primary, 0.7f) else palette.outlineVariant,
                strokeWidthDp = if (custom) 1f else 0.75f
            )
            tagTv.setTextColor(if (custom) palette.onPrimaryContainer else palette.onSurfaceVariant)
            val fill = withAlpha(customArgb ?: fallbackArgb, if (custom) 1f else 0.85f)
            dot.background = circleDrawable(
                context,
                fill,
                if (custom) palette.primary else palette.outline,
                if (custom) 1.25f else 0.75f
            )
        }
    }
}

internal class ResetChipHolder(
    private val context: Context,
    private val palette: AppPalette,
    private val action: ResetAction,
    onClick: () -> Unit
) {
    private val iconIv: ImageView
    private val labelTv: TextView
    val root: LinearLayout

    init {
        iconIv = ImageView(context).apply {
            setImageResource(R.drawable.ic_reset)
            layoutParams = LinearLayout.LayoutParams(context.dp(14), context.dp(14)).apply {
                marginEnd = context.dp(6)
            }
        }
        labelTv = TextView(context).apply {
            text = action.label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = context.dp(38)
            setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
            addView(iconIv)
            addView(labelTv)
            setOnClickListener { if (isEnabled) onClick() }
        }
    }

    fun bind(modCount: Int) {
        val active = modCount > 0
        root.isEnabled = active
        root.isClickable = active
        root.background = rippleOver(
            withAlpha(palette.primary, 0.16f),
            roundedDrawable(
                context = context,
                fillColor = if (active) palette.primaryContainer else withAlpha(palette.surfaceHigh, 0.6f),
                radiusDp = 12f,
                strokeColor = if (active) withAlpha(palette.primary, 0.5f) else withAlpha(palette.outlineVariant, 0.6f),
                strokeWidthDp = 1f
            )
        )
        iconIv.imageTintList = ColorStateList.valueOf(
            if (active) palette.onPrimaryContainer else withAlpha(palette.onSurfaceVariant, 0.45f)
        )
        labelTv.text = if (active) "${action.label} ($modCount)" else action.label
        labelTv.typeface = if (active) mediumTypeface() else Typeface.DEFAULT
        labelTv.setTextColor(
            if (active) palette.onPrimaryContainer else withAlpha(palette.onSurfaceVariant, 0.55f)
        )
    }
}
