package com.anu.dashboardwidget.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.WidgetThemeMode
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Generates and registers a live, user-themed widget picker preview via Android 15+'s
 * AppWidgetManager.setWidgetPreview(). Falls back to XML previewLayout on Android 12-14.
 */
internal object DashboardWidgetPreviewBuilder {
    private const val TAG = "WidgetPreviewBuilder"

    fun updateDynamicPreview(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val appCtx = context.applicationContext
        runQuietly(onFailure = { err -> AppLogger.w(TAG, "Failed to push live widget preview", err) }) {
            val mgr = AppWidgetManager.getInstance(appCtx) ?: return
            val provider = ComponentName(appCtx, DashboardWidgetProvider::class.java)
            val preview = buildDynamicPreview(appCtx)
            mgr.setWidgetPreview(
                provider,
                AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
                preview
            )
        }
    }

    private fun buildDynamicPreview(context: Context): RemoteViews {
        val settings = SettingsStore.ensureLoaded(context).settings
        DashboardSnapshotStore.ensureLoaded(context)

        val rv = RemoteViews(context.packageName, R.layout.widget_dashboard_preview)
        val mode = settings.themeMode
        val isLight = DashboardWidgetProvider.resolveIsLight(context, mode)
        val font = settings.widgetFontFamily
        val density = context.resources.displayMetrics.density
        val lAccent = settings.accentOption.colorArgbFor(isLight = true)
        val dAccent = settings.accentOption.colorArgbFor(isLight = false)

        val lTitle = settings.lightColors.notifTitleColorArgb ?: 0xFF0F172A.toInt()
        val dTitle = settings.darkColors.notifTitleColorArgb ?: 0xFFF8FAFC.toInt()
        val lBody = settings.lightColors.notifBodyColorArgb ?: 0xFF1E293B.toInt()
        val dBody = settings.darkColors.notifBodyColorArgb ?: 0xFFE2E8F0.toInt()
        val lMeta = settings.lightColors.notifMetaColorArgb ?: 0xFF475569.toInt()
        val dMeta = settings.darkColors.notifMetaColorArgb ?: 0xFFCBD5E1.toInt()
        val lBar = settings.lightColors.bottomBarColorArgb ?: 0xFF475569.toInt()
        val dBar = settings.darkColors.bottomBarColorArgb ?: 0xFFB8C4D8.toInt()
        val lRed = 0xFFDC2626.toInt()
        val dRed = 0xFFF87171.toInt()

        // Outer background & border
        if (settings.showWidgetBackground) {
            val lBg = settings.lightColors.widgetBgColorArgb ?: 0xFFF4F7FC.toInt()
            val dBg = settings.darkColors.widgetBgColorArgb
                ?: if (mode == WidgetThemeMode.AMOLED) 0xFF000000.toInt() else 0xFF141822.toInt()
            val bgAlpha = ((settings.backgroundOpacityPercent.coerceIn(0, 100) / 100f) * 255f).roundToInt().coerceIn(0, 255)
            rv.setViewVisibility(R.id.preview_bg_fill, View.VISIBLE)
            rv.setImageViewResource(R.id.preview_bg_fill, WidgetCardDrawables.solidCard(settings.cornerRadiusDp))
            WidgetThemeColor.setColorFilter(rv, R.id.preview_bg_fill, mode, isLight, lBg, dBg)
            rv.setInt(R.id.preview_bg_fill, "setImageAlpha", bgAlpha)

            if (settings.showWidgetBorder) {
                rv.setViewVisibility(R.id.preview_bg_border, View.VISIBLE)
                rv.setImageViewResource(R.id.preview_bg_border, WidgetCardDrawables.notifBorder(settings.cornerRadiusDp))
                WidgetThemeColor.setColorFilter(rv, R.id.preview_bg_border, mode, isLight, 0xFF0F172A.toInt(), Color.WHITE)
                rv.setInt(R.id.preview_bg_border, "setImageAlpha", 0x36)
            } else {
                rv.setViewVisibility(R.id.preview_bg_border, View.GONE)
            }
        } else {
            rv.setViewVisibility(R.id.preview_bg_fill, View.GONE)
            rv.setViewVisibility(R.id.preview_bg_border, View.GONE)
        }

        val padH = (settings.widgetPaddingHorizontalDp * density).roundToInt()
        val padV = (settings.widgetPaddingVerticalDp * density).roundToInt()
        rv.setViewPadding(R.id.preview_content_container, padH, padV, padH, padV)

        // Weather & Calendar Card (live cached snapshot with realistic fallback)
        val showWc = settings.showWeatherSection || settings.showCalendarSection
        rv.setViewVisibility(R.id.preview_wc_card, if (showWc) View.VISIBLE else View.GONE)
        if (showWc) {
            WidgetCardDrawables.applyCardFill(rv, R.id.preview_wc_bg, settings.cardCornerRadiusDp, settings, isLight)
            rv.setImageViewResource(R.id.preview_wc_border, WidgetCardDrawables.notifBorder(settings.cardCornerRadiusDp))
            WidgetThemeColor.setColorFilter(rv, R.id.preview_wc_border, mode, isLight, 0xFF0F172A.toInt(), Color.WHITE)
            rv.setInt(R.id.preview_wc_border, "setImageAlpha", 0x33)

            rv.setViewVisibility(R.id.preview_weather_pane, if (settings.showWeatherSection) View.VISIBLE else View.GONE)
            rv.setViewVisibility(R.id.preview_cal_pane, if (settings.showCalendarSection) View.VISIBLE else View.GONE)
            rv.setViewVisibility(R.id.preview_wc_divider, if (settings.showWeatherSection && settings.showCalendarSection) View.VISIBLE else View.GONE)
            WidgetThemeColor.setBackgroundColor(rv, R.id.preview_wc_divider, mode, isLight, 0x220F172A, 0x28FFFFFF)

            val snap = DashboardSnapshotStore.currentWeatherSnapshot()
            val locText = snap?.locationName?.takeIf { it.isNotBlank() } ?: "Weather"
            val tempText = snap?.temperatureDisplay ?: if (settings.useFahrenheit) "75°F" else "24°C"
            val condText = snap?.let {
                buildString {
                    append(it.conditionText)
                    if (it.highDisplay != null && it.lowDisplay != null) {
                        append(" • H:${it.highDisplay} L:${it.lowDisplay}")
                    }
                }
            } ?: "Partly cloudy"

            rv.setImageViewResource(
                R.id.preview_weather_icon,
                WeatherIconRenderer.resolveWeatherIconRes(snap?.conditionType ?: "PARTLY_CLOUDY", snap?.isDaytime ?: true, mode, isLight)
            )
            WidgetTextStyler.setText(rv, R.id.preview_weather_location, locText, font, settings.weatherLocationStyle)
            WidgetTextStyler.setText(rv, R.id.preview_weather_temp, tempText, font, settings.weatherTempStyle)
            WidgetTextStyler.setText(rv, R.id.preview_weather_cond, condText, font, settings.weatherInfoStyle)
            WidgetThemeColor.setTextColor(rv, R.id.preview_weather_location, mode, isLight, settings.lightColors.weatherInfoColorArgb ?: lMeta, settings.darkColors.weatherInfoColorArgb ?: dMeta)
            WidgetThemeColor.setTextColor(rv, R.id.preview_weather_temp, mode, isLight, settings.lightColors.weatherTempColorArgb ?: lTitle, settings.darkColors.weatherTempColorArgb ?: dTitle)
            WidgetThemeColor.setTextColor(rv, R.id.preview_weather_cond, mode, isLight, settings.lightColors.weatherInfoColorArgb ?: lMeta, settings.darkColors.weatherInfoColorArgb ?: dMeta)

            val is24h = DateFormat.is24HourFormat(context)
            val lCalDate = settings.lightColors.calendarDateColorArgb ?: lTitle
            val dCalDate = settings.darkColors.calendarDateColorArgb ?: dTitle
            val lCalEv = settings.lightColors.calendarEventColorArgb ?: lTitle
            val dCalEv = settings.darkColors.calendarEventColorArgb ?: dTitle

            setIconTint(rv, R.id.preview_cal_icon, mode, isLight, settings.lightColors.calendarDateColorArgb ?: lAccent, settings.darkColors.calendarDateColorArgb ?: dAccent)
            WidgetTextStyler.setText(rv, R.id.preview_cal_date, CalendarRepository.formatDayMonthDay(LocalDate.now()), font, settings.calendarDateStyle)
            WidgetThemeColor.setTextColor(rv, R.id.preview_cal_date, mode, isLight, lCalDate, dCalDate)

            val cachedEvents = DashboardSnapshotStore.events.value.take(2)
            val ev0 = cachedEvents.getOrNull(0)
            val ev1 = cachedEvents.getOrNull(1)

            WidgetTextStyler.setText(rv, R.id.preview_cal_title0, ev0?.title ?: "Team Standup", font, settings.calendarEventStyle)
            WidgetTextStyler.setText(rv, R.id.preview_cal_time0, ev0?.let { CalendarRepository.formatCompactEventSchedule(it, is24h) } ?: "10:00", font, settings.calendarTimeStyle)
            WidgetThemeColor.setTextColor(rv, R.id.preview_cal_title0, mode, isLight, lCalEv, dCalEv)
            WidgetThemeColor.setTextColor(rv, R.id.preview_cal_time0, mode, isLight, lMeta, dMeta)
            setIconTint(rv, R.id.preview_cal_bar0, mode, isLight, ev0?.displayColor?.takeIf { it != 0 } ?: lAccent, ev0?.displayColor?.takeIf { it != 0 } ?: dAccent)

            WidgetTextStyler.setText(rv, R.id.preview_cal_title1, ev1?.title ?: "Design Review", font, settings.calendarEventStyle)
            WidgetTextStyler.setText(rv, R.id.preview_cal_time1, ev1?.let { CalendarRepository.formatCompactEventSchedule(it, is24h) } ?: "14:30", font, settings.calendarTimeStyle)
            WidgetThemeColor.setTextColor(rv, R.id.preview_cal_title1, mode, isLight, lCalEv, dCalEv)
            WidgetThemeColor.setTextColor(rv, R.id.preview_cal_time1, mode, isLight, lMeta, dMeta)
            setIconTint(rv, R.id.preview_cal_bar1, mode, isLight, ev1?.displayColor?.takeIf { it != 0 } ?: 0xFF10B981.toInt(), ev1?.displayColor?.takeIf { it != 0 } ?: 0xFF34D399.toInt())
        }

        // Sample Notification Cards
        val showNotifs = settings.showNotificationsSection
        rv.setViewVisibility(R.id.preview_notif_card0, if (showNotifs) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.preview_notif_card1, if (showNotifs) View.VISIBLE else View.GONE)
        if (showNotifs) {
            WidgetCardDrawables.applyCardFill(rv, R.id.preview_notif0_bg, settings.cardCornerRadiusDp, settings, isLight)
            rv.setImageViewResource(R.id.preview_notif0_border, WidgetCardDrawables.notifBorder(settings.cardCornerRadiusDp))
            WidgetThemeColor.setColorFilter(rv, R.id.preview_notif0_border, mode, isLight, 0xFF16A34A.toInt(), 0xFF34D399.toInt())
            setIconTint(rv, R.id.preview_notif0_icon, mode, isLight, 0xFF16A34A.toInt(), 0xFF34D399.toInt())
            WidgetTextStyler.setText(rv, R.id.preview_notif0_meta, "Messages • 2 msgs", font, settings.notifMetaStyle)
            WidgetTextStyler.setText(rv, R.id.preview_notif0_time, "09:42", font, settings.notifMetaStyle)
            WidgetTextStyler.setText(rv, R.id.preview_notif0_title, "Riya", font, settings.notifTitleStyle)
            val previewBubbleBgRes = when (mode) {
                WidgetThemeMode.SYSTEM -> R.drawable.widget_chat_bubble_in_first_sys
                WidgetThemeMode.LIGHT -> R.drawable.widget_chat_bubble_in_first_light
                WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> R.drawable.widget_chat_bubble_in_first_dark
            }
            rv.setInt(R.id.preview_notif0_body, "setBackgroundResource", previewBubbleBgRes)
            WidgetTextStyler.setText(rv, R.id.preview_notif0_body, "See you at coffee in 10 mins!", font, settings.notifBodyStyle)
            WidgetThemeColor.setTextColor(rv, R.id.preview_notif0_meta, mode, isLight, lMeta, dMeta)
            WidgetThemeColor.setTextColor(rv, R.id.preview_notif0_time, mode, isLight, lMeta, dMeta)
            WidgetThemeColor.setTextColor(rv, R.id.preview_notif0_title, mode, isLight, lTitle, dTitle)
            WidgetThemeColor.setTextColor(rv, R.id.preview_notif0_body, mode, isLight, lBody, dBody)

            WidgetCardDrawables.applyCardFill(rv, R.id.preview_notif1_bg, settings.cardCornerRadiusDp, settings, isLight)
            rv.setImageViewResource(R.id.preview_notif1_border, WidgetCardDrawables.notifBorder(settings.cardCornerRadiusDp))
            WidgetThemeColor.setColorFilter(rv, R.id.preview_notif1_border, mode, isLight, lAccent, dAccent)
            setIconTint(rv, R.id.preview_notif1_icon, mode, isLight, lAccent, dAccent)
            WidgetTextStyler.setText(rv, R.id.preview_notif1_meta, "Mail • Inbox", font, settings.notifMetaStyle)
            WidgetTextStyler.setText(rv, R.id.preview_notif1_time, "09:15", font, settings.notifMetaStyle)
            WidgetTextStyler.setText(rv, R.id.preview_notif1_title, "Flight Check-in Open", font, settings.notifTitleStyle)
            WidgetTextStyler.setText(rv, R.id.preview_notif1_body, "Boarding pass ready for Gate 4B", font, settings.notifBodyStyle)
            WidgetThemeColor.setTextColor(rv, R.id.preview_notif1_meta, mode, isLight, lMeta, dMeta)
            WidgetThemeColor.setTextColor(rv, R.id.preview_notif1_time, mode, isLight, lMeta, dMeta)
            WidgetThemeColor.setTextColor(rv, R.id.preview_notif1_title, mode, isLight, lTitle, dTitle)
            WidgetThemeColor.setTextColor(rv, R.id.preview_notif1_body, mode, isLight, lBody, dBody)
        }

        // Bottom bar preview
        rv.setViewVisibility(R.id.preview_bottom_bar_wrapper, if (settings.showBottomBar) View.VISIBLE else View.GONE)
        if (settings.showBottomBar) {
            val lPill = settings.lightColors.bottomBarBgColorArgb ?: 0xFFFFFFFF.toInt()
            val dPill = settings.darkColors.bottomBarBgColorArgb
                ?: if (mode == WidgetThemeMode.AMOLED) 0xFF11141C.toInt() else 0xFF1E2534.toInt()
            rv.setImageViewResource(R.id.preview_bb_bg, WidgetCardDrawables.bottomBarSolid(settings.bottomBarCornerRadiusDp))
            WidgetThemeColor.setColorFilter(rv, R.id.preview_bb_bg, mode, isLight, lPill, dPill)
            rv.setInt(R.id.preview_bb_bg, "setImageAlpha", WidgetCardDrawables.cardAlpha(settings))
            rv.setImageViewResource(R.id.preview_bb_border, WidgetCardDrawables.bottomBarBorder(settings.bottomBarCornerRadiusDp))
            WidgetThemeColor.setColorFilter(rv, R.id.preview_bb_border, mode, isLight, 0xFF0F172A.toInt(), Color.WHITE)
            rv.setInt(R.id.preview_bb_border, "setImageAlpha", 0x33)

            WidgetThemeColor.setTextColor(rv, R.id.preview_bb_count, mode, isLight, lRed, dRed)
            WidgetScaleHelper.setTextSp(rv, R.id.preview_bb_count, settings.bottomBarTextSp.toFloat())
            setIconTint(rv, R.id.preview_bb_clear, mode, isLight, lRed, dRed)
            setIconTint(rv, R.id.preview_bb_rules, mode, isLight, lBar, dBar)
            setIconTint(rv, R.id.preview_bb_history, mode, isLight, lBar, dBar)
            setIconTint(rv, R.id.preview_bb_settings, mode, isLight, lBar, dBar)
        }

        return rv
    }

    private fun setIconTint(
        rv: RemoteViews,
        viewId: Int,
        mode: WidgetThemeMode,
        isLight: Boolean,
        lightColor: Int,
        darkColor: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val l = ColorStateList.valueOf(lightColor or (0xFF shl 24))
            val d = ColorStateList.valueOf(darkColor or (0xFF shl 24))
            if (mode == WidgetThemeMode.SYSTEM) {
                rv.setColorStateList(viewId, "setImageTintList", l, d)
            } else {
                val fixed = if (isLight) l else d
                rv.setColorStateList(viewId, "setImageTintList", fixed, fixed)
            }
        }
    }
}
