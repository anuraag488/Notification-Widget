package com.anu.dashboardwidget.widget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.os.Build
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.NotificationMessageItem
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherInfoField
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.model.WidgetFontFamily
import com.anu.dashboardwidget.model.WidgetTextStyle
import com.anu.dashboardwidget.model.WidgetThemeMode
import java.time.LocalDate
import kotlin.math.roundToInt

internal object WidgetThemeColor {
    fun setTextColor(
        rv: RemoteViews,
        viewId: Int,
        mode: WidgetThemeMode,
        isLight: Boolean,
        lightColor: Int,
        darkColor: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (mode == WidgetThemeMode.SYSTEM) {
                rv.setColorInt(viewId, "setTextColor", lightColor, darkColor)
            } else {
                val fixed = if (isLight) lightColor else darkColor
                rv.setColorInt(viewId, "setTextColor", fixed, fixed)
            }
        } else {
            rv.setTextColor(viewId, if (isLight) lightColor else darkColor)
        }
    }

    fun setColorFilter(
        rv: RemoteViews,
        viewId: Int,
        mode: WidgetThemeMode,
        isLight: Boolean,
        lightColor: Int,
        darkColor: Int
    ) {
        val lightOpaque = lightColor or (0xFF shl 24)
        val darkOpaque = darkColor or (0xFF shl 24)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (mode == WidgetThemeMode.SYSTEM) {
                rv.setColorInt(viewId, "setColorFilter", lightOpaque, darkOpaque)
            } else {
                val fixed = if (isLight) lightOpaque else darkOpaque
                rv.setColorInt(viewId, "setColorFilter", fixed, fixed)
            }
        } else {
            rv.setInt(viewId, "setColorFilter", if (isLight) lightOpaque else darkOpaque)
        }
    }

    fun clearColorFilter(rv: RemoteViews, viewId: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rv.setColorInt(viewId, "setColorFilter", Color.TRANSPARENT, Color.TRANSPARENT)
        } else {
            rv.setInt(viewId, "setColorFilter", Color.TRANSPARENT)
        }
    }

    fun setBackgroundColor(
        rv: RemoteViews,
        viewId: Int,
        mode: WidgetThemeMode,
        isLight: Boolean,
        lightColor: Int,
        darkColor: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (mode == WidgetThemeMode.SYSTEM) {
                rv.setColorInt(viewId, "setBackgroundColor", lightColor, darkColor)
            } else {
                val fixed = if (isLight) lightColor else darkColor
                rv.setColorInt(viewId, "setBackgroundColor", fixed, fixed)
            }
        } else {
            rv.setInt(viewId, "setBackgroundColor", if (isLight) lightColor else darkColor)
        }
    }
}

internal object WidgetCardDrawables {
    private fun snapRadius(dp: Int): Int = ((dp.coerceIn(0, 32) + 2) / 4) * 4

    fun solidCard(radiusDp: Int): Int = when (snapRadius(radiusDp)) {
        0 -> R.drawable.widget_card_solid_r0
        4 -> R.drawable.widget_card_solid_r4
        8 -> R.drawable.widget_card_solid_r8
        12 -> R.drawable.widget_card_solid_r12
        16 -> R.drawable.widget_card_solid_r16
        20 -> R.drawable.widget_card_solid_r20
        24 -> R.drawable.widget_card_solid_r24
        28 -> R.drawable.widget_card_solid_r28
        else -> R.drawable.widget_card_solid_r32
    }

    fun notifBorder(radiusDp: Int): Int = when (snapRadius(radiusDp)) {
        0 -> R.drawable.widget_card_border_r0
        4 -> R.drawable.widget_card_border_r4
        8 -> R.drawable.widget_card_border_r8
        12 -> R.drawable.widget_card_border_r12
        16 -> R.drawable.widget_card_border_r16
        20 -> R.drawable.widget_card_border_r20
        24 -> R.drawable.widget_card_border_r24
        28 -> R.drawable.widget_card_border_r28
        else -> R.drawable.widget_card_border_r32
    }

    fun bottomBarSolid(radiusDp: Int): Int =
        if (snapRadius(radiusDp) >= 28) R.drawable.widget_pill_solid else solidCard(radiusDp)

    fun bottomBarBorder(radiusDp: Int): Int =
        if (snapRadius(radiusDp) >= 28) R.drawable.widget_pill_border else notifBorder(radiusDp)

    fun resolveLightCardFill(settings: DashboardSettings): Int =
        settings.lightColors.cardBgColorArgb ?: 0xFFFFFFFF.toInt()

    fun resolveDarkCardFill(settings: DashboardSettings): Int =
        settings.darkColors.cardBgColorArgb
            ?: if (settings.themeMode == WidgetThemeMode.AMOLED) 0xFF11141C.toInt() else 0xFF1E2534.toInt()

    fun cardAlpha(settings: DashboardSettings): Int =
        ((settings.cardOpacityPercent.coerceIn(0, 100) / 100f) * 255f).roundToInt().coerceIn(0, 255)

    fun applyCardFill(
        rv: RemoteViews,
        viewId: Int,
        radiusDp: Int,
        settings: DashboardSettings,
        isLight: Boolean,
        alpha: Int = cardAlpha(settings)
    ) {
        rv.setImageViewResource(viewId, solidCard(radiusDp))
        WidgetThemeColor.setColorFilter(
            rv = rv,
            viewId = viewId,
            mode = settings.themeMode,
            isLight = isLight,
            lightColor = resolveLightCardFill(settings),
            darkColor = resolveDarkCardFill(settings)
        )
        rv.setInt(viewId, "setImageAlpha", alpha)
    }

    fun applyTintedShape(
        rv: RemoteViews,
        viewId: Int,
        radiusDp: Int,
        mode: WidgetThemeMode,
        isLight: Boolean,
        lightColor: Int,
        darkColor: Int,
        alpha: Int
    ) {
        rv.setImageViewResource(viewId, solidCard(radiusDp))
        WidgetThemeColor.setColorFilter(rv, viewId, mode, isLight, lightColor, darkColor)
        rv.setInt(viewId, "setImageAlpha", alpha)
    }
}

internal object WidgetTextStyler {
    fun format(
        text: String,
        fontFamily: WidgetFontFamily,
        style: WidgetTextStyle
    ): CharSequence {
        if (text.isEmpty()) return text
        val resolvedFamily: String?
        val typefaceStyle: Int
        when (style) {
            WidgetTextStyle.REGULAR -> {
                resolvedFamily = fontFamily.androidFamily
                typefaceStyle = Typeface.NORMAL
            }
            WidgetTextStyle.MEDIUM -> {
                when {
                    fontFamily.mediumAndroidFamily != null -> {
                        resolvedFamily = fontFamily.mediumAndroidFamily
                        typefaceStyle = Typeface.NORMAL
                    }
                    fontFamily == WidgetFontFamily.SYSTEM -> {
                        resolvedFamily = "sans-serif-medium"
                        typefaceStyle = Typeface.NORMAL
                    }
                    else -> {
                        resolvedFamily = fontFamily.androidFamily
                        typefaceStyle = Typeface.BOLD
                    }
                }
            }
            WidgetTextStyle.BOLD -> {
                resolvedFamily = fontFamily.androidFamily
                typefaceStyle = Typeface.BOLD
            }
            WidgetTextStyle.ITALIC -> {
                resolvedFamily = fontFamily.androidFamily
                typefaceStyle = Typeface.ITALIC
            }
            WidgetTextStyle.BOLD_ITALIC -> {
                resolvedFamily = fontFamily.androidFamily
                typefaceStyle = Typeface.BOLD_ITALIC
            }
        }
        if (resolvedFamily == null && typefaceStyle == Typeface.NORMAL) return text
        val span = SpannableString(text)
        if (resolvedFamily != null) {
            span.setSpan(TypefaceSpan(resolvedFamily), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (typefaceStyle != Typeface.NORMAL) {
            span.setSpan(StyleSpan(typefaceStyle), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return span
    }

    private val SENDER_PALETTE_LIGHT = intArrayOf(
        0xFF1D4ED8.toInt(), // Cobalt
        0xFF047857.toInt(), // Emerald
        0xFF7C3AED.toInt(), // Violet
        0xFFB45309.toInt(), // Amber
        0xFFBE123C.toInt(), // Rose
        0xFF0E7490.toInt()  // Cyan
    )

    private val SENDER_PALETTE_DARK = intArrayOf(
        0xFF60A5FA.toInt(), // Sky Blue
        0xFF34D399.toInt(), // Mint
        0xFFA78BFA.toInt(), // Lavender
        0xFFFBBF24.toInt(), // Amber
        0xFFFB7185.toInt(), // Coral Rose
        0xFF22D3EE.toInt()  // Cyan
    )

    fun senderColorForName(sender: String, isLight: Boolean): Int {
        val palette = if (isLight) SENDER_PALETTE_LIGHT else SENDER_PALETTE_DARK
        val idx = (sender.lowercase().hashCode() and 0x7FFFFFFF) % palette.size
        return palette[idx]
    }

    private fun resolveFontAndStyle(
        fontFamily: WidgetFontFamily,
        style: WidgetTextStyle
    ): Pair<String?, Int> = when (style) {
        WidgetTextStyle.REGULAR -> fontFamily.androidFamily to Typeface.NORMAL
        WidgetTextStyle.MEDIUM -> when {
            fontFamily.mediumAndroidFamily != null -> fontFamily.mediumAndroidFamily to Typeface.NORMAL
            fontFamily == WidgetFontFamily.SYSTEM -> "sans-serif-medium" to Typeface.NORMAL
            else -> fontFamily.androidFamily to Typeface.BOLD
        }
        WidgetTextStyle.BOLD -> fontFamily.androidFamily to Typeface.BOLD
        WidgetTextStyle.ITALIC -> fontFamily.androidFamily to Typeface.ITALIC
        WidgetTextStyle.BOLD_ITALIC -> fontFamily.androidFamily to Typeface.BOLD_ITALIC
    }

    private fun appendStyled(
        sb: SpannableStringBuilder,
        text: String,
        fontFamily: WidgetFontFamily,
        style: WidgetTextStyle,
        colorArgb: Int? = null,
        relativeSize: Float? = null
    ) {
        if (text.isEmpty()) return
        val start = sb.length
        sb.append(text)
        val end = sb.length
        val (resolvedFamily, typefaceStyle) = resolveFontAndStyle(fontFamily, style)
        if (resolvedFamily != null) {
            sb.setSpan(TypefaceSpan(resolvedFamily), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (typefaceStyle != Typeface.NORMAL) {
            sb.setSpan(StyleSpan(typefaceStyle), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (colorArgb != null) {
            sb.setSpan(ForegroundColorSpan(colorArgb), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (relativeSize != null) {
            sb.setSpan(RelativeSizeSpan(relativeSize), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /**
     * Formats EXTRA_MESSAGES into a rich SpannableStringBuilder for RemoteViews:
     * - Optional self-message hiding
     * - Consecutive same-sender grouping (avoids repeating "Sender:" on every line)
     * - Bold/medium color-coded sender names in group chats and muted italic "You"
     * - Optional muted per-message timestamps
     */
    fun formatConversation(
        messages: List<NotificationMessageItem>,
        title: String,
        isGroupConversation: Boolean,
        maxMessages: Int,
        hideSelfMessages: Boolean,
        showTimestamps: Boolean,
        is24h: Boolean,
        fontFamily: WidgetFontFamily,
        bodyStyle: WidgetTextStyle,
        isLight: Boolean,
        metaColorArgb: Int
    ): CharSequence {
        if (messages.isEmpty()) return ""
        val filtered = if (hideSelfMessages) {
            messages.filterNot { it.isFromSelf }.ifEmpty { messages }
        } else {
            messages
        }
        val slice = if (filtered.size > maxMessages) filtered.takeLast(maxMessages) else filtered
        val showSenderFlags = BooleanArray(slice.size)
        val senderKeys = arrayOfNulls<String>(slice.size)
        for (i in slice.indices) {
            val m = slice[i]
            val show = m.sender.isNotBlank() &&
                (isGroupConversation || m.isFromSelf || !m.sender.equals(title, ignoreCase = true))
            showSenderFlags[i] = show
            senderKeys[i] = if (show) "${m.isFromSelf}:${m.sender.lowercase()}" else null
        }

        val sb = SpannableStringBuilder()
        for ((idx, msg) in slice.withIndex()) {
            val showSender = showSenderFlags[idx]
            val curSenderKey = senderKeys[idx]
            val sameAsPrev = idx > 0 && showSender && curSenderKey == senderKeys[idx - 1]
            val sameAsNext = idx < slice.lastIndex && showSender && curSenderKey == senderKeys[idx + 1]

            if (idx > 0) {
                sb.append(if (sameAsPrev) "\n" else "\n\n")
            }

            if (showSender && !sameAsPrev) {
                val senderStyle = if (msg.isFromSelf) WidgetTextStyle.ITALIC else WidgetTextStyle.BOLD
                val senderColor = when {
                    msg.isFromSelf -> metaColorArgb
                    isGroupConversation -> senderColorForName(msg.sender, isLight)
                    else -> null
                }
                val suffix = if (sameAsNext) ":\n" else ": "
                appendStyled(sb, "${msg.sender}$suffix", fontFamily, senderStyle, colorArgb = senderColor)
            }

            appendStyled(sb, msg.text, fontFamily, bodyStyle)

            if (showTimestamps && msg.timestampMillis > 0L) {
                val timeStr = CalendarRepository.formatLocalTime(msg.timestampMillis, is24h)
                appendStyled(
                    sb = sb,
                    text = "  $timeStr",
                    fontFamily = fontFamily,
                    style = WidgetTextStyle.MEDIUM,
                    colorArgb = metaColorArgb,
                    relativeSize = 0.85f
                )
            }
        }
        return sb
    }

    fun setText(
        rv: RemoteViews,
        viewId: Int,
        text: String,
        fontFamily: WidgetFontFamily,
        style: WidgetTextStyle
    ) {
        rv.setTextViewText(viewId, format(text, fontFamily, style))
    }
}

internal object WidgetScaleHelper {
    fun setTextSp(rv: RemoteViews, viewId: Int, sp: Float) {
        rv.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, sp.coerceIn(7f, 36f))
    }

    fun setSquareDp(rv: RemoteViews, viewId: Int, dp: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val safe = dp.coerceIn(10f, 80f)
            rv.setViewLayoutWidth(viewId, safe, TypedValue.COMPLEX_UNIT_DIP)
            rv.setViewLayoutHeight(viewId, safe, TypedValue.COMPLEX_UNIT_DIP)
        }
    }

    fun setHeightDp(rv: RemoteViews, viewId: Int, dp: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rv.setViewLayoutHeight(viewId, dp.coerceIn(8f, 260f), TypedValue.COMPLEX_UNIT_DIP)
        }
    }
}

internal object WeatherCalendarBinder {

    private const val LIGHT_PRIMARY = 0xFF000000.toInt()
    private const val DARK_PRIMARY = 0xFFFFFFFF.toInt()
    private const val LIGHT_MUTED = 0xFF000000.toInt()
    private const val DARK_MUTED = 0xFFFFFFFF.toInt()

    fun buildOrderedWeatherInfoItems(
        snap: WeatherSnapshot,
        settings: DashboardSettings
    ): List<Pair<WeatherInfoField, String>> = buildList {
        settings.weatherInfoOrder.forEach { field ->
            if (!settings.isWeatherInfoEnabled(field)) return@forEach
            val text = when (field) {
                WeatherInfoField.CONDITION -> snap.conditionText.takeIf { it.isNotBlank() }
                WeatherInfoField.FEELS_LIKE -> snap.feelsLikeDisplay?.let { "Feels $it" }
                WeatherInfoField.HIGH_LOW -> if (snap.highDisplay != null && snap.lowDisplay != null) {
                    "H:${snap.highDisplay} L:${snap.lowDisplay}"
                } else {
                    null
                }
                WeatherInfoField.PRECIPITATION -> snap.precipitationChancePercent?.let { "Rain $it%" }
                WeatherInfoField.HUMIDITY -> snap.humidityPercent?.let { "Humidity $it%" }
                WeatherInfoField.WIND -> snap.windDisplay?.let { "Wind $it" }
                WeatherInfoField.SUNRISE_SUNSET -> if (snap.sunriseTime != null && snap.sunsetTime != null) {
                    "↑${snap.sunriseTime} ↓${snap.sunsetTime}"
                } else {
                    null
                }
            }
            if (!text.isNullOrBlank()) {
                add(field to text)
            }
        }
    }

    fun bind(
        context: Context,
        rv: RemoteViews,
        settings: DashboardSettings,
        weatherState: WeatherUiState,
        weatherSnapshot: WeatherSnapshot?,
        events: List<UpcomingCalendarEvent>,
        hasCalendarPerm: Boolean,
        isLight: Boolean,
        is24h: Boolean = DateFormat.is24HourFormat(context),
        bindClick: (viewId: Int, intent: Intent, reqOffset: Int, isActivity: Boolean) -> Unit
    ) {
        val mode = settings.themeMode
        val font = settings.widgetFontFamily
        val lightScheme = settings.lightColors
        val darkScheme = settings.darkColors
        val accentColor = settings.accentOption.colorArgb

        val lTemp = lightScheme.weatherTempColorArgb ?: LIGHT_PRIMARY
        val dTemp = darkScheme.weatherTempColorArgb ?: DARK_PRIMARY
        val lInfo = lightScheme.weatherInfoColorArgb
        val dInfo = darkScheme.weatherInfoColorArgb
        val lCalDate = lightScheme.calendarDateColorArgb ?: LIGHT_PRIMARY
        val dCalDate = darkScheme.calendarDateColorArgb ?: DARK_PRIMARY
        val lCalEvent = lightScheme.calendarEventColorArgb ?: LIGHT_PRIMARY
        val dCalEvent = darkScheme.calendarEventColorArgb ?: DARK_PRIMARY
        val lCalTime = lightScheme.calendarEventColorArgb ?: LIGHT_PRIMARY
        val dCalTime = darkScheme.calendarEventColorArgb ?: DARK_PRIMARY

        // Card fill & border (natively theme-reactive on SYSTEM mode!)
        WidgetCardDrawables.applyCardFill(rv, R.id.wc_card_bg, settings.cardCornerRadiusDp, settings, isLight)
        rv.setImageViewResource(R.id.wc_card_border, WidgetCardDrawables.notifBorder(settings.cardCornerRadiusDp))
        WidgetThemeColor.setColorFilter(rv, R.id.wc_card_border, mode, isLight, LIGHT_PRIMARY, Color.WHITE)
        rv.setInt(R.id.wc_card_border, "setImageAlpha", 0x33)

        val density = context.resources.displayMetrics.density
        val wcPadHPx = (settings.wcCardPaddingHorizontalDp * density).roundToInt()
        val wcPadVPx = (settings.wcCardPaddingVerticalDp * density).roundToInt()
        rv.setViewPadding(R.id.wc_card_content, wcPadHPx, wcPadVPx, wcPadHPx, wcPadVPx)

        val showWeather = settings.showWeatherSection
        val showCalendar = settings.showCalendarSection
        val dividerGapPx = (7f * density).roundToInt()
        rv.setViewVisibility(R.id.wc_weather_pane, if (showWeather) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.wc_calendar_pane, if (showCalendar) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.wc_vertical_divider, if (showWeather && showCalendar) View.VISIBLE else View.GONE)
        rv.setViewPadding(R.id.wc_weather_pane, 0, 0, if (showWeather && showCalendar) dividerGapPx else 0, 0)
        rv.setViewPadding(R.id.wc_calendar_pane, if (showWeather && showCalendar) dividerGapPx else 0, 0, 0, 0)
        WidgetThemeColor.setBackgroundColor(rv, R.id.wc_vertical_divider, mode, isLight, 0x220F172A, 0x28FFFFFF)

        // Left Pane: Weather
        if (showWeather) {
            val infoSp = settings.weatherInfoTextSp.toFloat()
            val tempSp = settings.weatherTempTextSp.toFloat()
            val iconDp = settings.weatherIconSizeDp.toFloat()
            val lineIds = intArrayOf(
                R.id.wc_weather_line0,
                R.id.wc_weather_line1,
                R.id.wc_weather_line2,
                R.id.wc_weather_line3,
                R.id.wc_weather_line4
            )

            WidgetThemeColor.setTextColor(rv, R.id.wc_weather_location, mode, isLight, lInfo ?: LIGHT_MUTED, dInfo ?: DARK_MUTED)
            WidgetThemeColor.setTextColor(rv, R.id.wc_weather_temp, mode, isLight, lTemp, dTemp)
            WidgetThemeColor.setColorFilter(rv, R.id.wc_btn_refresh, mode, isLight, lInfo ?: LIGHT_MUTED, dInfo ?: DARK_MUTED)

            WidgetScaleHelper.setTextSp(rv, R.id.wc_weather_location, infoSp)
            WidgetScaleHelper.setTextSp(rv, R.id.wc_weather_temp, tempSp)
            WidgetScaleHelper.setSquareDp(rv, R.id.wc_weather_icon, iconDp)
            WidgetScaleHelper.setSquareDp(rv, R.id.wc_btn_refresh, (iconDp * 0.78f).coerceIn(18f, 34f))

            bindClick(
                R.id.wc_btn_refresh,
                Intent().apply { action = DashboardWidgetProvider.ACTION_REFRESH },
                1,
                false
            )

            val snap = weatherSnapshot
            if (snap != null) {
                WidgetTextStyler.setText(rv, R.id.wc_weather_location, snap.locationName.ifBlank { "Weather" }, font, settings.weatherLocationStyle)
                WidgetTextStyler.setText(rv, R.id.wc_weather_temp, snap.temperatureDisplay, font, settings.weatherTempStyle)
                rv.setImageViewResource(
                    R.id.wc_weather_icon,
                    WeatherIconRenderer.resolveWeatherIconRes(snap.conditionType, snap.isDaytime, mode, isLight)
                )

                val orderedItems = buildOrderedWeatherInfoItems(snap, settings)
                val renderedLines: List<Pair<Boolean, String>> = if (orderedItems.size <= lineIds.size) {
                    orderedItems.map { (field, txt) -> (field == WeatherInfoField.CONDITION) to txt }
                } else {
                    val head = orderedItems.take(lineIds.size - 1)
                        .map { (field, txt) -> (field == WeatherInfoField.CONDITION) to txt }
                    val tailJoined = orderedItems.drop(lineIds.size - 1).joinToString(" • ") { it.second }
                    head + (false to tailJoined)
                }

                for (i in lineIds.indices) {
                    val entry = renderedLines.getOrNull(i)
                    if (entry != null) {
                        val (isCondition, lineText) = entry
                        rv.setViewVisibility(lineIds[i], View.VISIBLE)
                        WidgetTextStyler.setText(rv, lineIds[i], lineText, font, settings.weatherInfoStyle)
                        val lc = lInfo ?: if (isCondition) LIGHT_PRIMARY else LIGHT_MUTED
                        val dc = dInfo ?: if (isCondition) DARK_PRIMARY else DARK_MUTED
                        WidgetThemeColor.setTextColor(rv, lineIds[i], mode, isLight, lc, dc)
                        WidgetScaleHelper.setTextSp(rv, lineIds[i], infoSp)
                    } else {
                        rv.setViewVisibility(lineIds[i], View.GONE)
                    }
                }

                bindClick(
                    R.id.wc_weather_tap_area,
                    Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_FORECAST },
                    2,
                    true
                )
            } else {
                WidgetTextStyler.setText(rv, R.id.wc_weather_location, "Weather", font, settings.weatherLocationStyle)
                WidgetTextStyler.setText(rv, R.id.wc_weather_temp, "--°", font, settings.weatherTempStyle)
                val hint = when (weatherState) {
                    is WeatherUiState.Error -> weatherState.message
                    is WeatherUiState.Loading -> "Updating…"
                    else -> "Tap to open weather"
                }
                rv.setViewVisibility(R.id.wc_weather_line0, View.VISIBLE)
                WidgetTextStyler.setText(rv, R.id.wc_weather_line0, hint, font, settings.weatherInfoStyle)
                WidgetThemeColor.setTextColor(rv, R.id.wc_weather_line0, mode, isLight, lInfo ?: LIGHT_PRIMARY, dInfo ?: DARK_PRIMARY)
                WidgetScaleHelper.setTextSp(rv, R.id.wc_weather_line0, infoSp)
                for (i in 1 until lineIds.size) {
                    rv.setViewVisibility(lineIds[i], View.GONE)
                }
                rv.setImageViewResource(
                    R.id.wc_weather_icon,
                    WeatherIconRenderer.resolveWeatherIconRes("PARTLY_CLOUDY", true, mode, isLight)
                )
                bindClick(
                    R.id.wc_weather_tap_area,
                    Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_FORECAST },
                    2,
                    true
                )
            }
        }

        // Right Pane: Calendar
        if (showCalendar) {
            val calDateSp = settings.calendarDateTextSp.toFloat()
            val calEventSp = settings.calendarEventTextSp.toFloat()
            val calTimeSp = (calEventSp - 1f).coerceAtLeast(8f)
            val calIconDp = settings.calendarIconSizeDp.toFloat()

            WidgetThemeColor.setColorFilter(
                rv, R.id.wc_cal_icon, mode, isLight,
                lightScheme.calendarDateColorArgb ?: accentColor,
                darkScheme.calendarDateColorArgb ?: accentColor
            )
            WidgetTextStyler.setText(rv, R.id.wc_cal_date, CalendarRepository.formatDayMonthDay(LocalDate.now()), font, settings.calendarDateStyle)
            WidgetThemeColor.setTextColor(rv, R.id.wc_cal_date, mode, isLight, lCalDate, dCalDate)

            WidgetScaleHelper.setSquareDp(rv, R.id.wc_cal_icon, calIconDp)
            WidgetScaleHelper.setTextSp(rv, R.id.wc_cal_date, calDateSp)
            WidgetScaleHelper.setTextSp(rv, R.id.wc_cal_empty, calTimeSp)

            rv.setViewVisibility(R.id.wc_cal_refresh, if (!showWeather) View.VISIBLE else View.GONE)
            if (!showWeather) {
                WidgetThemeColor.setColorFilter(rv, R.id.wc_cal_refresh, mode, isLight, LIGHT_MUTED, DARK_MUTED)
                WidgetScaleHelper.setSquareDp(rv, R.id.wc_cal_refresh, (calIconDp * 1.4f).coerceIn(18f, 32f))
                bindClick(
                    R.id.wc_cal_refresh,
                    Intent().apply { action = DashboardWidgetProvider.ACTION_REFRESH },
                    3,
                    false
                )
            }

            bindClick(
                R.id.wc_cal_header,
                Intent().apply {
                    action = if (hasCalendarPerm) DashboardWidgetProvider.ACTION_OPEN_CALENDAR
                    else DashboardWidgetProvider.ACTION_OPEN_OVERVIEW
                },
                4,
                true
            )

            val useCompact = showWeather
            val rowIds = intArrayOf(R.id.wc_cal_row_0, R.id.wc_cal_row_1, R.id.wc_cal_row_2, R.id.wc_cal_row_3)
            val barIds = intArrayOf(R.id.wc_cal_bar_0, R.id.wc_cal_bar_1, R.id.wc_cal_bar_2, R.id.wc_cal_bar_3)
            val titleIds = intArrayOf(R.id.wc_cal_title_0, R.id.wc_cal_title_1, R.id.wc_cal_title_2, R.id.wc_cal_title_3)
            val timeIds = intArrayOf(R.id.wc_cal_time_0, R.id.wc_cal_time_1, R.id.wc_cal_time_2, R.id.wc_cal_time_3)

            for (i in 0 until 4) {
                val ev = events.getOrNull(i)
                if (ev != null) {
                    rv.setViewVisibility(rowIds[i], View.VISIBLE)
                    val barColor = if (ev.displayColor != 0) (ev.displayColor or (0xFF shl 24)) else accentColor
                    rv.setInt(barIds[i], "setColorFilter", barColor)
                    WidgetTextStyler.setText(rv, titleIds[i], ev.title, font, settings.calendarEventStyle)
                    WidgetThemeColor.setTextColor(rv, titleIds[i], mode, isLight, lCalEvent, dCalEvent)
                    val sched = if (useCompact) {
                        CalendarRepository.formatCompactEventSchedule(ev, is24h)
                    } else {
                        CalendarRepository.formatEventSchedule(ev, is24h)
                    }
                    WidgetTextStyler.setText(rv, timeIds[i], sched, font, settings.calendarTimeStyle)
                    WidgetThemeColor.setTextColor(rv, timeIds[i], mode, isLight, lCalTime, dCalTime)

                    WidgetScaleHelper.setHeightDp(rv, barIds[i], (calEventSp + 2f).coerceIn(10f, 24f))
                    WidgetScaleHelper.setTextSp(rv, titleIds[i], calEventSp)
                    WidgetScaleHelper.setTextSp(rv, timeIds[i], calTimeSp)

                    bindClick(
                        rowIds[i],
                        Intent().apply {
                            action = DashboardWidgetProvider.ACTION_OPEN_EVENT
                            putExtra(DashboardWidgetProvider.EXTRA_EVENT_ID, ev.eventId)
                            putExtra(DashboardWidgetProvider.EXTRA_EVENT_BEGIN, ev.beginMillis)
                            putExtra(DashboardWidgetProvider.EXTRA_EVENT_END, ev.endMillis)
                        },
                        5 + i,
                        true
                    )
                } else {
                    rv.setViewVisibility(rowIds[i], View.GONE)
                }
            }

            if (events.isEmpty()) {
                rv.setViewVisibility(R.id.wc_cal_empty, View.VISIBLE)
                WidgetThemeColor.setTextColor(rv, R.id.wc_cal_empty, mode, isLight, lCalTime, dCalTime)
                WidgetTextStyler.setText(
                    rv,
                    R.id.wc_cal_empty,
                    if (hasCalendarPerm) "No upcoming events" else "Tap to allow Calendar access",
                    font,
                    settings.calendarTimeStyle
                )
                bindClick(
                    R.id.wc_cal_empty,
                    Intent().apply {
                        action = if (hasCalendarPerm) DashboardWidgetProvider.ACTION_OPEN_CALENDAR
                        else DashboardWidgetProvider.ACTION_OPEN_OVERVIEW
                    },
                    9,
                    true
                )
            } else {
                rv.setViewVisibility(R.id.wc_cal_empty, View.GONE)
            }
        }
    }
}
