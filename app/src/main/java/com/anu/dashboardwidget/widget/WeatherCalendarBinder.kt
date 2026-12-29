package com.anu.dashboardwidget.widget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherInfoField
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.model.WidgetThemeMode
import java.time.LocalDate
import kotlin.math.roundToInt

internal object WidgetCardDrawables {
    private fun snapRadius(dp: Int): Int = ((dp.coerceIn(0, 28) + 2) / 4) * 4

    fun solidCard(radiusDp: Int): Int = when (snapRadius(radiusDp)) {
        0 -> R.drawable.widget_card_solid_r0
        4 -> R.drawable.widget_card_solid_r4
        8 -> R.drawable.widget_card_solid_r8
        12 -> R.drawable.widget_card_solid_r12
        16 -> R.drawable.widget_card_solid_r16
        20 -> R.drawable.widget_card_solid_r20
        24 -> R.drawable.widget_card_solid_r24
        else -> R.drawable.widget_card_solid_r28
    }

    fun notifBorder(radiusDp: Int): Int = when (snapRadius(radiusDp)) {
        0 -> R.drawable.widget_card_border_r0
        4 -> R.drawable.widget_card_border_r4
        8 -> R.drawable.widget_card_border_r8
        12 -> R.drawable.widget_card_border_r12
        16 -> R.drawable.widget_card_border_r16
        20 -> R.drawable.widget_card_border_r20
        24 -> R.drawable.widget_card_border_r24
        else -> R.drawable.widget_card_border_r28
    }

    fun resolveCardFillArgb(
        settings: DashboardSettings,
        isLight: Boolean,
        isWeatherCard: Boolean
    ): Int {
        val custom = settings.activeColors(isLight).cardBgColorArgb
        if (custom != null) {
            val alpha = if (settings.showWidgetBackground) 0xCC else 0xE2
            return (alpha shl 24) or (custom and 0x00FFFFFF)
        }
        return if (!settings.showWidgetBackground) {
            // Standalone frosted surface directly on wallpaper so cards never turn washed-out/broken
            when {
                isLight -> 0xEDF4F7FC.toInt()
                settings.themeMode == WidgetThemeMode.AMOLED -> 0xEB000000.toInt()
                else -> 0xDB141822.toInt()
            }
        } else {
            if (isLight) {
                if (isWeatherCard) 0xB8FFFFFF.toInt() else 0xCCFFFFFF.toInt()
            } else {
                if (isWeatherCard) 0x16FFFFFF else 0x1CFFFFFF
            }
        }
    }

    fun applyCardFill(rv: RemoteViews, viewId: Int, radiusDp: Int, fillArgb: Int) {
        rv.setImageViewResource(viewId, solidCard(radiusDp))
        rv.setInt(viewId, "setColorFilter", fillArgb or (0xFF shl 24))
        rv.setInt(viewId, "setImageAlpha", Color.alpha(fillArgb))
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
        bindClick: (viewId: Int, intent: Intent, reqOffset: Int, isActivity: Boolean) -> Unit
    ) {
        val scheme = settings.activeColors(isLight)
        val defaultPrimary = if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        val defaultSecondary = if (isLight) 0xFF334155.toInt() else 0xFFCBD5E1.toInt()
        val defaultMuted = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
        val dividerColor = if (isLight) 0x220F172A else 0x28FFFFFF
        val accentColor = settings.accentOption.colorArgb

        val weatherTempColor = scheme.weatherTempColorArgb ?: defaultPrimary
        val weatherInfoColor = scheme.weatherInfoColorArgb
        val calendarDateColor = scheme.calendarDateColorArgb ?: defaultPrimary
        val calendarEventColor = scheme.calendarEventColorArgb ?: defaultPrimary
        val calendarTimeColor = scheme.calendarEventColorArgb?.let { (it and 0x00FFFFFF) or (0xBF shl 24) } ?: defaultMuted

        val cardFillArgb = WidgetCardDrawables.resolveCardFillArgb(settings, isLight, isWeatherCard = true)
        WidgetCardDrawables.applyCardFill(rv, R.id.wc_card_bg, settings.cardCornerRadiusDp, cardFillArgb)
        rv.setImageViewResource(R.id.wc_card_border, WidgetCardDrawables.notifBorder(settings.cardCornerRadiusDp))
        val wcBorderColor = if (isLight) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt()
        val wcBorderAlpha = if (settings.showWidgetBackground) 0x28 else 0x3A
        rv.setInt(R.id.wc_card_border, "setColorFilter", wcBorderColor)
        rv.setInt(R.id.wc_card_border, "setImageAlpha", wcBorderAlpha)

        val showWeather = settings.showWeatherSection
        val showCalendar = settings.showCalendarSection
        rv.setViewVisibility(R.id.wc_weather_pane, if (showWeather) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.wc_calendar_pane, if (showCalendar) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.wc_vertical_divider, if (showWeather && showCalendar) View.VISIBLE else View.GONE)
        rv.setInt(R.id.wc_vertical_divider, "setBackgroundColor", dividerColor)

        // Left Pane: Weather
        if (showWeather) {
            val infoSp = settings.weatherInfoTextSp.toFloat()
            val subInfoSp = (infoSp - 1f).coerceAtLeast(8f)
            val tempSp = settings.weatherTempTextSp.toFloat()
            val iconDp = settings.weatherIconSizeDp.toFloat()
            val lineIds = intArrayOf(
                R.id.wc_weather_line0,
                R.id.wc_weather_line1,
                R.id.wc_weather_line2,
                R.id.wc_weather_line3,
                R.id.wc_weather_line4
            )

            rv.setTextColor(R.id.wc_weather_location, weatherInfoColor ?: defaultMuted)
            rv.setTextColor(R.id.wc_weather_temp, weatherTempColor)
            rv.setInt(R.id.wc_btn_refresh, "setColorFilter", weatherInfoColor ?: defaultMuted)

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

            val iconSizePx = (iconDp * context.resources.displayMetrics.density).roundToInt().coerceIn(56, 180)
            val snap = weatherSnapshot
            if (snap != null) {
                rv.setTextViewText(R.id.wc_weather_location, snap.locationName.ifBlank { "Weather" })
                rv.setTextViewText(R.id.wc_weather_temp, snap.temperatureDisplay)
                rv.setImageViewBitmap(
                    R.id.wc_weather_icon,
                    WeatherIconRenderer.renderWeatherIcon(snap.conditionType, snap.isDaytime, isLight, iconSizePx)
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
                        rv.setTextViewText(lineIds[i], lineText)
                        val color = weatherInfoColor ?: when {
                            isCondition -> defaultPrimary
                            i == 0 -> defaultSecondary
                            else -> defaultMuted
                        }
                        rv.setTextColor(lineIds[i], color)
                        WidgetScaleHelper.setTextSp(rv, lineIds[i], if (isCondition) infoSp else subInfoSp)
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
                rv.setTextViewText(R.id.wc_weather_location, "Weather")
                rv.setTextViewText(R.id.wc_weather_temp, "--°")
                val hint = when (weatherState) {
                    is WeatherUiState.Error -> weatherState.message
                    is WeatherUiState.Loading -> "Updating…"
                    else -> "Tap to open weather"
                }
                rv.setViewVisibility(R.id.wc_weather_line0, View.VISIBLE)
                rv.setTextViewText(R.id.wc_weather_line0, hint)
                rv.setTextColor(R.id.wc_weather_line0, weatherInfoColor ?: defaultPrimary)
                WidgetScaleHelper.setTextSp(rv, R.id.wc_weather_line0, infoSp)
                for (i in 1 until lineIds.size) {
                    rv.setViewVisibility(lineIds[i], View.GONE)
                }
                rv.setImageViewBitmap(
                    R.id.wc_weather_icon,
                    WeatherIconRenderer.renderWeatherIcon("PARTLY_CLOUDY", true, isLight, iconSizePx)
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

            rv.setInt(R.id.wc_cal_icon, "setColorFilter", scheme.calendarDateColorArgb ?: accentColor)
            rv.setTextViewText(R.id.wc_cal_date, CalendarRepository.formatDayMonthDay(LocalDate.now()))
            rv.setTextColor(R.id.wc_cal_date, calendarDateColor)

            WidgetScaleHelper.setSquareDp(rv, R.id.wc_cal_icon, calIconDp)
            WidgetScaleHelper.setTextSp(rv, R.id.wc_cal_date, calDateSp)
            WidgetScaleHelper.setTextSp(rv, R.id.wc_cal_empty, calTimeSp)

            rv.setViewVisibility(R.id.wc_cal_refresh, if (!showWeather) View.VISIBLE else View.GONE)
            if (!showWeather) {
                rv.setInt(R.id.wc_cal_refresh, "setColorFilter", defaultMuted)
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

            val is24h = DateFormat.is24HourFormat(context)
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
                    rv.setTextViewText(titleIds[i], ev.title)
                    rv.setTextColor(titleIds[i], calendarEventColor)
                    val sched = if (useCompact) {
                        CalendarRepository.formatCompactEventSchedule(ev, is24h)
                    } else {
                        CalendarRepository.formatEventSchedule(ev, is24h)
                    }
                    rv.setTextViewText(timeIds[i], sched)
                    rv.setTextColor(timeIds[i], calendarTimeColor)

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
                rv.setTextColor(R.id.wc_cal_empty, calendarTimeColor)
                rv.setTextViewText(
                    R.id.wc_cal_empty,
                    if (hasCalendarPerm) "No upcoming events" else "Tap to allow Calendar access"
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
