package com.anu.dashboardwidget.widget

import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.model.WeatherUiState
import java.time.LocalDate
import kotlin.math.roundToInt

internal object WidgetScaleHelper {
    fun applyTextSize(rv: RemoteViews, viewId: Int, baseSp: Float, scale: Float) {
        val scaled = (baseSp * scale).coerceIn(8f, 36f)
        rv.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, scaled)
    }

    fun applyImageSquareSize(rv: RemoteViews, viewId: Int, baseDp: Float, scale: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dp = (baseDp * scale).coerceIn(10f, 64f)
            rv.setViewLayoutWidth(viewId, dp, TypedValue.COMPLEX_UNIT_DIP)
            rv.setViewLayoutHeight(viewId, dp, TypedValue.COMPLEX_UNIT_DIP)
        }
    }

    fun applyImageHeightOnly(rv: RemoteViews, viewId: Int, baseDp: Float, scale: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dp = (baseDp * scale).coerceIn(8f, 36f)
            rv.setViewLayoutHeight(viewId, dp, TypedValue.COMPLEX_UNIT_DIP)
        }
    }
}

internal object WeatherCalendarBinder {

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
        val primaryText = if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        val secondaryText = if (isLight) 0xFF334155.toInt() else 0xFFCBD5E1.toInt()
        val mutedText = if (isLight) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
        val dividerColor = if (isLight) 0x220F172A else 0x28FFFFFF
        val accentColor = settings.accentOption.colorArgb

        val textScale = settings.widgetTextScalePercent / 100f
        val imageScale = settings.widgetImageScalePercent / 100f

        rv.setImageViewResource(
            R.id.wc_card_bg,
            if (isLight) R.drawable.widget_wc_card_light else R.drawable.widget_wc_card_dark
        )

        val showWeather = settings.showWeatherSection
        val showCalendar = settings.showCalendarSection
        rv.setViewVisibility(R.id.wc_weather_pane, if (showWeather) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.wc_calendar_pane, if (showCalendar) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.wc_vertical_divider, if (showWeather && showCalendar) View.VISIBLE else View.GONE)
        rv.setInt(R.id.wc_vertical_divider, "setBackgroundColor", dividerColor)

        // Left Pane: Weather
        if (showWeather) {
            rv.setTextColor(R.id.wc_weather_location, mutedText)
            rv.setTextColor(R.id.wc_weather_temp, primaryText)
            rv.setTextColor(R.id.wc_weather_condition, primaryText)
            rv.setTextColor(R.id.wc_weather_line1, secondaryText)
            rv.setTextColor(R.id.wc_weather_line2, mutedText)
            rv.setInt(R.id.wc_btn_refresh, "setColorFilter", mutedText)

            WidgetScaleHelper.applyTextSize(rv, R.id.wc_weather_location, 11f, textScale)
            WidgetScaleHelper.applyTextSize(rv, R.id.wc_weather_temp, 21f, textScale)
            WidgetScaleHelper.applyTextSize(rv, R.id.wc_weather_condition, 11f, textScale)
            WidgetScaleHelper.applyTextSize(rv, R.id.wc_weather_line1, 10f, textScale)
            WidgetScaleHelper.applyTextSize(rv, R.id.wc_weather_line2, 10f, textScale)
            WidgetScaleHelper.applyImageSquareSize(rv, R.id.wc_weather_icon, 30f, imageScale)
            WidgetScaleHelper.applyImageSquareSize(rv, R.id.wc_btn_refresh, 24f, imageScale)

            bindClick(
                R.id.wc_btn_refresh,
                Intent().apply { action = DashboardWidgetProvider.ACTION_REFRESH },
                1,
                false
            )

            val iconSizePx = (90f * imageScale).roundToInt().coerceIn(56, 168)
            val snap = weatherSnapshot
            if (snap != null) {
                rv.setTextViewText(R.id.wc_weather_location, snap.locationName.ifBlank { "Weather" })
                rv.setTextViewText(R.id.wc_weather_temp, snap.temperatureDisplay)
                rv.setTextViewText(R.id.wc_weather_condition, snap.conditionText)
                rv.setImageViewBitmap(
                    R.id.wc_weather_icon,
                    WeatherIconRenderer.renderWeatherIcon(snap.conditionType, snap.isDaytime, isLight, iconSizePx)
                )

                val line1Parts = buildList {
                    if (settings.showFeelsLike && snap.feelsLikeDisplay != null) {
                        add("Feels ${snap.feelsLikeDisplay}")
                    }
                    if (settings.showHighLow && snap.highDisplay != null && snap.lowDisplay != null) {
                        add("H:${snap.highDisplay} L:${snap.lowDisplay}")
                    }
                }
                val line2Parts = buildList {
                    if (settings.showPrecipitation && snap.precipitationChancePercent != null) {
                        add("Rain ${snap.precipitationChancePercent}%")
                    }
                    if (settings.showHumidity && snap.humidityPercent != null) {
                        add("Hum ${snap.humidityPercent}%")
                    }
                    if (settings.showWind && snap.windDisplay != null) {
                        add(snap.windDisplay)
                    }
                    if (settings.showSunriseSunset && snap.sunriseTime != null && snap.sunsetTime != null) {
                        add("↑${snap.sunriseTime} ↓${snap.sunsetTime}")
                    }
                }

                if (line1Parts.isNotEmpty()) {
                    rv.setViewVisibility(R.id.wc_weather_line1, View.VISIBLE)
                    rv.setTextViewText(R.id.wc_weather_line1, line1Parts.joinToString(" • "))
                } else {
                    rv.setViewVisibility(R.id.wc_weather_line1, View.GONE)
                }
                if (line2Parts.isNotEmpty()) {
                    rv.setViewVisibility(R.id.wc_weather_line2, View.VISIBLE)
                    rv.setTextViewText(R.id.wc_weather_line2, line2Parts.joinToString(" • "))
                } else {
                    rv.setViewVisibility(R.id.wc_weather_line2, View.GONE)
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
                    else -> "Tap to configure"
                }
                rv.setTextViewText(R.id.wc_weather_condition, hint)
                rv.setImageViewBitmap(
                    R.id.wc_weather_icon,
                    WeatherIconRenderer.renderWeatherIcon("PARTLY_CLOUDY", true, isLight, iconSizePx)
                )
                rv.setViewVisibility(R.id.wc_weather_line1, View.GONE)
                rv.setViewVisibility(R.id.wc_weather_line2, View.GONE)
                bindClick(
                    R.id.wc_weather_tap_area,
                    Intent().apply { action = DashboardWidgetProvider.ACTION_OPEN_WEATHER_SETTINGS },
                    2,
                    true
                )
            }
        }

        // Right Pane: Calendar
        if (showCalendar) {
            rv.setInt(R.id.wc_cal_icon, "setColorFilter", accentColor)
            rv.setTextViewText(R.id.wc_cal_date, CalendarRepository.formatDayMonthDay(LocalDate.now()))
            rv.setTextColor(R.id.wc_cal_date, primaryText)

            WidgetScaleHelper.applyImageSquareSize(rv, R.id.wc_cal_icon, 14f, imageScale)
            WidgetScaleHelper.applyTextSize(rv, R.id.wc_cal_date, 12f, textScale)
            WidgetScaleHelper.applyTextSize(rv, R.id.wc_cal_empty, 10f, textScale)

            // Show refresh button on calendar header only when weather pane is hidden
            rv.setViewVisibility(R.id.wc_cal_refresh, if (!showWeather) View.VISIBLE else View.GONE)
            if (!showWeather) {
                rv.setInt(R.id.wc_cal_refresh, "setColorFilter", mutedText)
                WidgetScaleHelper.applyImageSquareSize(rv, R.id.wc_cal_refresh, 22f, imageScale)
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
                    rv.setTextColor(titleIds[i], primaryText)
                    val sched = if (useCompact) {
                        CalendarRepository.formatCompactEventSchedule(ev, is24h)
                    } else {
                        CalendarRepository.formatEventSchedule(ev, is24h)
                    }
                    rv.setTextViewText(timeIds[i], sched)
                    rv.setTextColor(timeIds[i], mutedText)

                    WidgetScaleHelper.applyImageHeightOnly(rv, barIds[i], 13f, textScale)
                    WidgetScaleHelper.applyTextSize(rv, titleIds[i], 11f, textScale)
                    WidgetScaleHelper.applyTextSize(rv, timeIds[i], 10f, textScale)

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
                rv.setTextColor(R.id.wc_cal_empty, mutedText)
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
