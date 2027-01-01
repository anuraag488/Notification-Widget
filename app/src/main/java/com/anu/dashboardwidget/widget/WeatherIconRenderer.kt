package com.anu.dashboardwidget.widget

import androidx.annotation.DrawableRes
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.WidgetThemeMode
import java.util.Locale

object WeatherIconRenderer {

    /**
     * Resolves a Vector Drawable XML weather icon.
     * - For [WidgetThemeMode.SYSTEM], returns the day/night resource-backed XML (`@color/weather_icon_*`)
     *   so the home-screen launcher switches Light/Dark natively.
     * - For explicit LIGHT / DARK / AMOLED themes, returns the fixed-palette XML matching [isLightSurface].
     */
    @DrawableRes
    fun resolveWeatherIconRes(
        conditionType: String?,
        isDaytime: Boolean,
        themeMode: WidgetThemeMode,
        isLightSurface: Boolean
    ): Int {
        val type = conditionType?.uppercase(Locale.ROOT).orEmpty()
        if (themeMode == WidgetThemeMode.SYSTEM) {
            return when {
                type.contains("THUNDER") -> R.drawable.ic_weather_thunderstorm
                type.contains("LIGHT_RAIN") || type.contains("DRIZZLE") -> R.drawable.ic_weather_light_rain
                type.contains("RAIN") -> R.drawable.ic_weather_rain
                type.contains("SNOW") -> R.drawable.ic_weather_snow
                type.contains("FOG") || type.contains("MIST") || type.contains("HAZE") -> R.drawable.ic_weather_fog
                type.contains("PARTLY") || type.contains("MOSTLY_CLEAR") ->
                    if (isDaytime) R.drawable.ic_weather_partly_cloudy_day else R.drawable.ic_weather_partly_cloudy_night
                type.contains("CLOUD") -> R.drawable.ic_weather_cloudy
                else -> if (isDaytime) R.drawable.ic_weather_clear_day else R.drawable.ic_weather_clear_night
            }
        }
        return resolveWeatherIconRes(conditionType, isDaytime, isLightSurface)
    }

    @DrawableRes
    fun resolveWeatherIconRes(
        conditionType: String?,
        isDaytime: Boolean,
        isLightSurface: Boolean
    ): Int {
        val type = conditionType?.uppercase(Locale.ROOT).orEmpty()
        return if (isLightSurface) {
            when {
                type.contains("THUNDER") -> R.drawable.ic_weather_thunderstorm_light
                type.contains("LIGHT_RAIN") || type.contains("DRIZZLE") -> R.drawable.ic_weather_light_rain_light
                type.contains("RAIN") -> R.drawable.ic_weather_rain_light
                type.contains("SNOW") -> R.drawable.ic_weather_snow_light
                type.contains("FOG") || type.contains("MIST") || type.contains("HAZE") -> R.drawable.ic_weather_fog_light
                type.contains("PARTLY") || type.contains("MOSTLY_CLEAR") ->
                    if (isDaytime) R.drawable.ic_weather_partly_cloudy_day_light else R.drawable.ic_weather_partly_cloudy_night_light
                type.contains("CLOUD") -> R.drawable.ic_weather_cloudy_light
                else -> if (isDaytime) R.drawable.ic_weather_clear_day_light else R.drawable.ic_weather_clear_night_light
            }
        } else {
            when {
                type.contains("THUNDER") -> R.drawable.ic_weather_thunderstorm_dark
                type.contains("LIGHT_RAIN") || type.contains("DRIZZLE") -> R.drawable.ic_weather_light_rain_dark
                type.contains("RAIN") -> R.drawable.ic_weather_rain_dark
                type.contains("SNOW") -> R.drawable.ic_weather_snow_dark
                type.contains("FOG") || type.contains("MIST") || type.contains("HAZE") -> R.drawable.ic_weather_fog_dark
                type.contains("PARTLY") || type.contains("MOSTLY_CLEAR") ->
                    if (isDaytime) R.drawable.ic_weather_partly_cloudy_day_dark else R.drawable.ic_weather_partly_cloudy_night_dark
                type.contains("CLOUD") -> R.drawable.ic_weather_cloudy_dark
                else -> if (isDaytime) R.drawable.ic_weather_clear_day_dark else R.drawable.ic_weather_clear_night_dark
            }
        }
    }
}
