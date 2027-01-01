package com.anu.dashboardwidget.model

import android.app.PendingIntent
import android.app.RemoteInput
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Immutable
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@Serializable
enum class WeatherProviderOption(
    val label: String,
    val requiresApiKey: Boolean
) {
    OPEN_METEO("Open-Meteo (Free)", false),
    GOOGLE("Google Weather", true),
    OPEN_WEATHER_MAP("OpenWeather", true)
}

@Serializable
enum class WeatherInfoField(val label: String) {
    CONDITION("Condition"),
    FEELS_LIKE("Feels like"),
    HIGH_LOW("High / Low"),
    PRECIPITATION("Precipitation %"),
    HUMIDITY("Humidity %"),
    WIND("Wind speed"),
    SUNRISE_SUNSET("Sunrise / Sunset")
}

@Serializable
enum class BottomBarItem(val label: String) {
    COUNT("Notification Count"),
    CLEAR_ALL("Clear All Button"),
    RULES("Rules Button"),
    HISTORY("History Button"),
    SETTINGS("Settings Button"),
    REFRESH("Refresh Button")
}

@Serializable
enum class QuickPillPosition(val label: String) {
    LEFT("Left"),
    RIGHT("Right")
}

@Serializable
enum class WidgetFontFamily(
    val label: String,
    val androidFamily: String?,
    val mediumAndroidFamily: String?
) {
    SANS_SERIF("Sans-Serif", "sans-serif", "sans-serif-medium"),
    CONDENSED("Condensed", "sans-serif-condensed", "sans-serif-condensed-medium"),
    LIGHT("Light", "sans-serif-light", "sans-serif"),
    SERIF("Serif", "serif", null),
    MONOSPACE("Monospace", "monospace", null),
    SYSTEM("Launcher", null, null)
}

@Serializable
enum class WidgetTextStyle(
    val label: String,
    val shortLabel: String
) {
    REGULAR("Regular", "Reg"),
    MEDIUM("Medium", "Med"),
    BOLD("Bold", "B"),
    ITALIC("Italic", "I"),
    BOLD_ITALIC("Bold Italic", "BI")
}

@Serializable
enum class WidgetThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    AMOLED("AMOLED"),
    LIGHT("Light")
}

@Serializable
enum class WidgetAccentOption(val label: String, val colorArgb: Int) {
    COBALT("Cobalt", 0xFF5B9BFF.toInt()),
    EMERALD("Emerald", 0xFF10B981.toInt()),
    VIOLET("Violet", 0xFF8B5CF6.toInt()),
    ROSE("Rose", 0xFFF43F5E.toInt()),
    AMBER("Amber", 0xFFF59E0B.toInt()),
    MONO("Monochrome", 0xFFCBD5E1.toInt())
}

@Serializable
enum class NotificationTextMatchMode(val label: String) {
    IGNORE("Any"),
    CONTAINS("Contains"),
    STARTS_WITH("Starts with"),
    REGEX("Regex")
}

@Serializable
enum class NotificationFlagFilter(val label: String) {
    ANY("Any"),
    ONGOING_ONLY("Ongoing only"),
    NON_ONGOING_ONLY("Clearable only"),
    MEDIA_ONLY("Media only"),
    NON_MEDIA_ONLY("Non-media only")
}

@Serializable
enum class NotificationCategoryFilter(val label: String, val androidCategory: String?) {
    ANY("Any", null),
    MESSAGE("Messages", "msg"),
    CALL("Calls", "call"),
    MISSED_CALL("Missed Calls", "missed_call"),
    VOICEMAIL("Voicemail", "voicemail"),
    EMAIL("Email", "email"),
    SOCIAL("Social", "social"),
    ALARM("Alarms", "alarm"),
    STOPWATCH("Stopwatch", "stopwatch"),
    REMINDER("Reminders", "reminder"),
    EVENT("Events", "event"),
    NAVIGATION("Navigation", "navigation"),
    TRANSPORT("Media / Transport", "transport"),
    PROGRESS("Progress", "progress"),
    WORKOUT("Workout", "workout"),
    LOCATION_SHARING("Location Sharing", "location_sharing"),
    PROMO("Promotions", "promo"),
    RECOMMENDATION("Recommendations", "recommendation"),
    STATUS("Status", "status"),
    SERVICE("Service", "service"),
    SYSTEM("System", "sys"),
    ERROR("Errors", "err");

    fun matchesCategory(raw: String?): Boolean =
        androidCategory == null || raw.equals(androidCategory, ignoreCase = true)
}

object DashboardDefaults {
    const val MIN_UPDATE_MINUTES = 15
    const val MAX_UPDATE_MINUTES = 360
    const val DEFAULT_UPDATE_MINUTES = 30
    const val MIN_CALENDAR_EVENTS = 1
    const val MAX_CALENDAR_EVENTS = 4
    const val DEFAULT_CALENDAR_EVENTS = 3
    const val MIN_NOTIF_COUNT = 3
    const val MAX_NOTIF_COUNT = 30
    const val DEFAULT_NOTIF_COUNT = 15
    const val MIN_SNOOZE_MINUTES = 5
    const val MAX_SNOOZE_MINUTES = 240
    const val DEFAULT_SNOOZE_MINUTES = 15
    const val MIN_HISTORY_RETENTION_DAYS = 1
    const val MAX_HISTORY_RETENTION_DAYS = 90
    const val DEFAULT_HISTORY_RETENTION_DAYS = 7
    const val MAX_HISTORY_HARD_CAP = 2000
    val HISTORY_RETENTION_DAY_STEPS: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7, 14, 21, 30, 60, 90)
    const val MIN_CARD_CORNER_DP = 0
    const val MAX_CARD_CORNER_DP = 28
    const val DEFAULT_CARD_CORNER_DP = 12
    const val DEFAULT_CARD_OPACITY_PERCENT = 88
    const val MAX_RECENT_COLORS = 10
    const val DEFAULT_HIGHLIGHT_COLOR_ARGB: Int = 0xFF5B9BFF.toInt()

    // Individual text size defaults (sp)
    const val DEFAULT_WEATHER_TEMP_SP = 24
    const val DEFAULT_WEATHER_INFO_SP = 13
    const val DEFAULT_CALENDAR_DATE_SP = 14
    const val DEFAULT_CALENDAR_EVENT_SP = 13
    const val DEFAULT_NOTIF_TITLE_SP = 14
    const val DEFAULT_NOTIF_BODY_SP = 13
    const val DEFAULT_NOTIF_META_SP = 12
    const val DEFAULT_NOTIF_ACTION_SP = 12
    const val DEFAULT_MORE_NOTIFS_SP = 13
    const val DEFAULT_EMPTY_NOTIFS_SP = 14
    const val DEFAULT_EMPTY_NOTIFS_TEXT = "All caught up"
    const val DEFAULT_BOTTOM_BAR_SP = 16
    const val DEFAULT_EMPTY_MORE_NOTIFS_COLOR_ARGB: Int = 0xFFFF0000.toInt()

    val TEXT_COLOR_PRESETS: List<Int> = listOf(
        0xFFFFFFFF.toInt(), // Pure White
        0xFFCBD5E1.toInt(), // Silver
        0xFF94A3B8.toInt(), // Slate
        0xFF334155.toInt(), // Dark Slate
        0xFF000000.toInt(), // Pure Black
        0xFF5B9BFF.toInt(), // Cobalt
        0xFF38BDF8.toInt(), // Sky
        0xFF34D399.toInt(), // Emerald
        0xFFFBBF24.toInt(), // Amber
        0xFFFB7185.toInt(), // Rose
        0xFFA78BFA.toInt(), // Violet
        0xFF22D3EE.toInt()  // Cyan
    )

    val SURFACE_COLOR_PRESETS: List<Int> = listOf(
        0xFF000000.toInt(), // True Black
        0xFF0F172A.toInt(), // Midnight Slate
        0xFF141822.toInt(), // Carbon Dark
        0xFF1E293B.toInt(), // Charcoal Blue
        0xFF1E1B4B.toInt(), // Deep Indigo
        0xFF064E3B.toInt(), // Forest Dark
        0xFFFFFFFF.toInt(), // Pure White
        0xFFF4F7FC.toInt(), // Ice White
        0xFFE2E8F0.toInt(), // Cool Gray
        0xFFFEF3C7.toInt(), // Warm Cream
        0xFFDBEAFE.toInt(), // Soft Sky
        0xFFDCFCE7.toInt()  // Mint Tint
    )

    // Individual image/icon size defaults (dp)
    const val DEFAULT_WEATHER_ICON_DP = 30
    const val DEFAULT_CALENDAR_ICON_DP = 14
    const val DEFAULT_NOTIF_APP_ICON_DP = 20
    const val DEFAULT_NOTIF_ACTION_ICON_DP = 13
    const val DEFAULT_NOTIF_PILL_ICON_DP = 20
    const val DEFAULT_NOTIF_PILL_CORNER_DP = 24
    const val DEFAULT_MEDIA_ICON_DP = 28
    const val DEFAULT_NOTIF_LARGE_ICON_DP = 40
    const val DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP = 160
    const val DEFAULT_BOTTOM_BAR_ICON_DP = 24
    const val DEFAULT_BOTTOM_BAR_CORNER_DP = 28

    // Spacing & padding defaults (dp)
    const val DEFAULT_WIDGET_PADDING_H_DP = 8
    const val DEFAULT_WIDGET_PADDING_V_DP = 8
    const val DEFAULT_CARD_SPACING_DP = 6
    const val DEFAULT_NOTIF_CARD_PADDING_H_DP = 10
    const val DEFAULT_NOTIF_CARD_PADDING_V_DP = 8
    const val DEFAULT_NOTIF_ACTION_ROW_PADDING_V_DP = 6
    const val DEFAULT_WC_CARD_PADDING_H_DP = 9
    const val DEFAULT_WC_CARD_PADDING_V_DP = 7
    const val DEFAULT_BOTTOM_BAR_TOP_SPACING_DP = 6
    const val DEFAULT_BOTTOM_BAR_ICON_SPACING_DP = 10

    val HIGHLIGHT_PRESET_COLORS: List<Int> = listOf(
        0xFF5B9BFF.toInt(),
        0xFF10B981.toInt(),
        0xFFF59E0B.toInt(),
        0xFFF43F5E.toInt(),
        0xFF8B5CF6.toInt(),
        0xFF06B6D4.toInt()
    )

    fun formatSnoozeLabel(minutes: Int): String = when {
        minutes >= 60 && minutes % 60 == 0 -> "${minutes / 60}h"
        minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
        else -> "${minutes}m"
    }

    fun formatRetentionDays(days: Int): String =
        if (days == 1) "1 day" else "$days days"

    fun stepRetentionDays(current: Int, direction: Int): Int {
        val steps = HISTORY_RETENTION_DAY_STEPS
        return if (direction > 0) {
            steps.firstOrNull { it > current } ?: MAX_HISTORY_RETENTION_DAYS
        } else {
            steps.lastOrNull { it < current } ?: MIN_HISTORY_RETENTION_DAYS
        }
    }

    fun formatMinuteOfDay(minuteOfDay: Int): String {
        val m = minuteOfDay.coerceIn(0, 1439)
        return "%02d:%02d".format(m / 60, m % 60)
    }

    fun formatDurationMs(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
        val hrs = totalSec / 3600
        val mins = (totalSec % 3600) / 60
        val secs = totalSec % 60
        return if (hrs > 0) "%d:%02d:%02d".format(hrs, mins, secs) else "%d:%02d".format(mins, secs)
    }
}

@Immutable
@Serializable
data class NotificationRule(
    val id: String,
    val name: String = "New Rule",
    val enabled: Boolean = true,
    val packageNames: List<String> = emptyList(),
    val appLabels: List<String> = emptyList(),
    val titleMatchMode: NotificationTextMatchMode = NotificationTextMatchMode.IGNORE,
    val titlePattern: String = "",
    val textMatchMode: NotificationTextMatchMode = NotificationTextMatchMode.IGNORE,
    val textPattern: String = "",
    val flagFilter: NotificationFlagFilter = NotificationFlagFilter.ANY,
    val categoryFilter: NotificationCategoryFilter = NotificationCategoryFilter.ANY,
    val timeWindowEnabled: Boolean = false,
    val startMinuteOfDay: Int = 9 * 60,
    val endMinuteOfDay: Int = 18 * 60,
    val actionIncludeInWidget: Boolean = false,
    val actionHideFromWidget: Boolean = false,
    val actionPinToTop: Boolean = false,
    val actionHighlight: Boolean = false,
    val highlightColorArgb: Int = DashboardDefaults.DEFAULT_HIGHLIGHT_COLOR_ARGB,
    val actionAutoCopyOtp: Boolean = false,
    val actionAutoTap: Boolean = false,
    val autoTapActionQuery: String = "",
    val actionSnooze: Boolean = false,
    val snoozeDurationMinutes: Int = DashboardDefaults.DEFAULT_SNOOZE_MINUTES,
    val actionAutoDismiss: Boolean = false,
    val actionSkipHistory: Boolean = false
) {
    val effectivePackageNames: List<String>
        get() = packageNames.filter { it.isNotBlank() }.distinct()

    val effectiveAppLabels: List<String>
        get() = appLabels.filter { it.isNotBlank() }.ifEmpty { effectivePackageNames }

    val hasAnyAction: Boolean
        get() = actionIncludeInWidget ||
            actionHideFromWidget ||
            actionPinToTop ||
            actionHighlight ||
            actionAutoCopyOtp ||
            (actionAutoTap && autoTapActionQuery.isNotBlank()) ||
            actionSnooze ||
            actionAutoDismiss ||
            actionSkipHistory

    fun actionSummary(): String = buildList {
        if (actionPinToTop) add("Pin")
        if (actionHighlight) add("Highlight")
        if (actionIncludeInWidget) add("Force show")
        if (actionHideFromWidget) add("Hide from widget")
        if (actionAutoCopyOtp) add("Copy OTP")
        if (actionAutoTap && autoTapActionQuery.isNotBlank()) add("Tap '${autoTapActionQuery.trim()}'")
        if (actionSnooze) add("Snooze ${DashboardDefaults.formatSnoozeLabel(snoozeDurationMinutes)}")
        if (actionAutoDismiss) add("Dismiss")
        if (actionSkipHistory) add("Skip history")
    }.joinToString(" • ").ifEmpty { "No actions" }
}

@Immutable
@Serializable
data class WidgetColorScheme(
    val widgetBgColorArgb: Int? = null,
    val cardBgColorArgb: Int? = null,
    val bottomBarBgColorArgb: Int? = null,
    val weatherTempColorArgb: Int? = null,
    val weatherInfoColorArgb: Int? = null,
    val calendarDateColorArgb: Int? = null,
    val calendarEventColorArgb: Int? = null,
    val notifTitleColorArgb: Int? = null,
    val notifBodyColorArgb: Int? = null,
    val notifMetaColorArgb: Int? = null,
    val notifActionTextColorArgb: Int? = null,
    val moreNotifsColorArgb: Int? = null,
    val emptyNotifsColorArgb: Int? = null,
    val bottomBarColorArgb: Int? = null
)

@Immutable
@Serializable
data class DashboardSettings(
    val showWeatherSection: Boolean = true,
    val showCalendarSection: Boolean = true,
    val showNotificationsSection: Boolean = true,
    val showBottomBar: Boolean = true,
    val showBottomBarCount: Boolean = true,
    val showBottomBarClearAll: Boolean = true,
    val showBottomBarRules: Boolean = true,
    val showBottomBarHistory: Boolean = true,
    val showBottomBarSettings: Boolean = true,
    val showBottomBarRefresh: Boolean = false,
    val bottomBarItemOrder: List<BottomBarItem> = BottomBarItem.entries.toList(),
    val weatherProvider: WeatherProviderOption = WeatherProviderOption.OPEN_METEO,
    val googleWeatherApiKey: String = "",
    val openWeatherApiKey: String = "",
    val manualLocation: String = "",
    val weatherAppPackage: String = "",
    val calendarAppPackage: String = "",
    val useFahrenheit: Boolean = false,
    val weatherUpdateIntervalMinutes: Int = DashboardDefaults.DEFAULT_UPDATE_MINUTES,
    val showCondition: Boolean = true,
    val showFeelsLike: Boolean = false,
    val showHighLow: Boolean = true,
    val showHumidity: Boolean = false,
    val showPrecipitation: Boolean = true,
    val showWind: Boolean = false,
    val showSunriseSunset: Boolean = false,
    val weatherInfoOrder: List<WeatherInfoField> = WeatherInfoField.entries.toList(),
    val calendarEventCount: Int = DashboardDefaults.DEFAULT_CALENDAR_EVENTS,
    val hideOngoingNotifications: Boolean = true,
    val showFullNotificationText: Boolean = false,
    val maxVisibleNotifications: Int = DashboardDefaults.DEFAULT_NOTIF_COUNT,
    val hideSelfMessages: Boolean = false,
    val showMessageTimestamps: Boolean = true,
    val showNotificationActions: Boolean = true,
    val showNotificationActionIcons: Boolean = true,
    val showCustomContentViews: Boolean = true,
    val stackNotificationsByApp: Boolean = false,
    val showSnoozeButton: Boolean = true,
    val defaultSnoozeMinutes: Int = DashboardDefaults.DEFAULT_SNOOZE_MINUTES,
    val notificationRulesEnabled: Boolean = true,
    val notificationHistoryEnabled: Boolean = true,
    val notificationHistoryRetentionDays: Int = DashboardDefaults.DEFAULT_HISTORY_RETENTION_DAYS,
    val themeMode: WidgetThemeMode = WidgetThemeMode.SYSTEM,
    val accentOption: WidgetAccentOption = WidgetAccentOption.COBALT,
    val pinWeatherCalendarToTop: Boolean = false,
    val quickPillPosition: QuickPillPosition = QuickPillPosition.RIGHT,
    val showWidgetBackground: Boolean = true,
    val backgroundOpacityPercent: Int = 82,
    val cardOpacityPercent: Int = DashboardDefaults.DEFAULT_CARD_OPACITY_PERCENT,
    val cornerRadiusDp: Int = 20,
    val cardCornerRadiusDp: Int = DashboardDefaults.DEFAULT_CARD_CORNER_DP,
    val showWidgetBorder: Boolean = true,
    // Individual text sizes (sp)
    val weatherTempTextSp: Int = DashboardDefaults.DEFAULT_WEATHER_TEMP_SP,
    val weatherInfoTextSp: Int = DashboardDefaults.DEFAULT_WEATHER_INFO_SP,
    val calendarDateTextSp: Int = DashboardDefaults.DEFAULT_CALENDAR_DATE_SP,
    val calendarEventTextSp: Int = DashboardDefaults.DEFAULT_CALENDAR_EVENT_SP,
    val notifTitleTextSp: Int = DashboardDefaults.DEFAULT_NOTIF_TITLE_SP,
    val notifBodyTextSp: Int = DashboardDefaults.DEFAULT_NOTIF_BODY_SP,
    val notifMetaTextSp: Int = DashboardDefaults.DEFAULT_NOTIF_META_SP,
    val notifActionTextSp: Int = DashboardDefaults.DEFAULT_NOTIF_ACTION_SP,
    val moreNotifsTextSp: Int = DashboardDefaults.DEFAULT_MORE_NOTIFS_SP,
    val emptyNotifsText: String = DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT,
    val emptyNotifsTextSp: Int = DashboardDefaults.DEFAULT_EMPTY_NOTIFS_SP,
    val bottomBarTextSp: Int = DashboardDefaults.DEFAULT_BOTTOM_BAR_SP,
    // Separate customizable color schemes for Dark/AMOLED mode and Light mode
    val darkColors: WidgetColorScheme = WidgetColorScheme(),
    val lightColors: WidgetColorScheme = WidgetColorScheme(),
    val recentColors: List<Int> = emptyList(),
    // Individual image/icon sizes (dp)
    val weatherIconSizeDp: Int = DashboardDefaults.DEFAULT_WEATHER_ICON_DP,
    val calendarIconSizeDp: Int = DashboardDefaults.DEFAULT_CALENDAR_ICON_DP,
    val notifAppIconSizeDp: Int = DashboardDefaults.DEFAULT_NOTIF_APP_ICON_DP,
    val notifActionIconSizeDp: Int = DashboardDefaults.DEFAULT_NOTIF_ACTION_ICON_DP,
    val notifQuickPillIconSizeDp: Int = DashboardDefaults.DEFAULT_NOTIF_PILL_ICON_DP,
    val notifQuickPillCornerRadiusDp: Int = DashboardDefaults.DEFAULT_NOTIF_PILL_CORNER_DP,
    val mediaControlIconSizeDp: Int = DashboardDefaults.DEFAULT_MEDIA_ICON_DP,
    val notifLargeIconSizeDp: Int = DashboardDefaults.DEFAULT_NOTIF_LARGE_ICON_DP,
    val notifBigPictureHeightDp: Int = DashboardDefaults.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP,
    val bottomBarIconSizeDp: Int = DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_DP,
    val bottomBarCornerRadiusDp: Int = DashboardDefaults.DEFAULT_BOTTOM_BAR_CORNER_DP,
    // Spacing & padding (dp)
    val widgetPaddingHorizontalDp: Int = DashboardDefaults.DEFAULT_WIDGET_PADDING_H_DP,
    val widgetPaddingVerticalDp: Int = DashboardDefaults.DEFAULT_WIDGET_PADDING_V_DP,
    val cardSpacingDp: Int = DashboardDefaults.DEFAULT_CARD_SPACING_DP,
    val notifCardPaddingHorizontalDp: Int = DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_H_DP,
    val notifCardPaddingVerticalDp: Int = DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_V_DP,
    val notifActionRowPaddingVerticalDp: Int = DashboardDefaults.DEFAULT_NOTIF_ACTION_ROW_PADDING_V_DP,
    val wcCardPaddingHorizontalDp: Int = DashboardDefaults.DEFAULT_WC_CARD_PADDING_H_DP,
    val wcCardPaddingVerticalDp: Int = DashboardDefaults.DEFAULT_WC_CARD_PADDING_V_DP,
    val bottomBarTopSpacingDp: Int = DashboardDefaults.DEFAULT_BOTTOM_BAR_TOP_SPACING_DP,
    val bottomBarIconSpacingDp: Int = DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_SPACING_DP,
    // Typography: global font family & per-element text styles
    val widgetFontFamily: WidgetFontFamily = WidgetFontFamily.SANS_SERIF,
    val weatherTempStyle: WidgetTextStyle = WidgetTextStyle.BOLD,
    val weatherLocationStyle: WidgetTextStyle = WidgetTextStyle.MEDIUM,
    val weatherInfoStyle: WidgetTextStyle = WidgetTextStyle.MEDIUM,
    val calendarDateStyle: WidgetTextStyle = WidgetTextStyle.BOLD,
    val calendarEventStyle: WidgetTextStyle = WidgetTextStyle.MEDIUM,
    val calendarTimeStyle: WidgetTextStyle = WidgetTextStyle.MEDIUM,
    val notifMetaStyle: WidgetTextStyle = WidgetTextStyle.MEDIUM,
    val notifTitleStyle: WidgetTextStyle = WidgetTextStyle.BOLD,
    val notifBodyStyle: WidgetTextStyle = WidgetTextStyle.MEDIUM,
    val notifActionStyle: WidgetTextStyle = WidgetTextStyle.MEDIUM,
    val moreNotifsStyle: WidgetTextStyle = WidgetTextStyle.MEDIUM,
    val emptyNotifsStyle: WidgetTextStyle = WidgetTextStyle.MEDIUM,
    val bottomBarCountStyle: WidgetTextStyle = WidgetTextStyle.BOLD
) {
    val activeApiKey: String
        get() = when (weatherProvider) {
            WeatherProviderOption.OPEN_METEO -> ""
            WeatherProviderOption.GOOGLE -> googleWeatherApiKey.trim()
            WeatherProviderOption.OPEN_WEATHER_MAP -> openWeatherApiKey.trim()
        }

    fun sanitized(): DashboardSettings = copy(
        weatherAppPackage = weatherAppPackage.trim(),
        calendarAppPackage = calendarAppPackage.trim(),
        weatherUpdateIntervalMinutes = weatherUpdateIntervalMinutes.coerceIn(
            DashboardDefaults.MIN_UPDATE_MINUTES,
            DashboardDefaults.MAX_UPDATE_MINUTES
        ),
        calendarEventCount = calendarEventCount.coerceIn(
            DashboardDefaults.MIN_CALENDAR_EVENTS,
            DashboardDefaults.MAX_CALENDAR_EVENTS
        ),
        maxVisibleNotifications = maxVisibleNotifications.coerceIn(
            DashboardDefaults.MIN_NOTIF_COUNT,
            DashboardDefaults.MAX_NOTIF_COUNT
        ),
        defaultSnoozeMinutes = defaultSnoozeMinutes.coerceIn(
            DashboardDefaults.MIN_SNOOZE_MINUTES,
            DashboardDefaults.MAX_SNOOZE_MINUTES
        ),
        notificationHistoryRetentionDays = notificationHistoryRetentionDays.coerceIn(
            DashboardDefaults.MIN_HISTORY_RETENTION_DAYS,
            DashboardDefaults.MAX_HISTORY_RETENTION_DAYS
        ),
        backgroundOpacityPercent = backgroundOpacityPercent.coerceIn(0, 100),
        cardOpacityPercent = cardOpacityPercent.coerceIn(0, 100),
        cornerRadiusDp = cornerRadiusDp.coerceIn(0, 32),
        cardCornerRadiusDp = cardCornerRadiusDp.coerceIn(
            DashboardDefaults.MIN_CARD_CORNER_DP,
            DashboardDefaults.MAX_CARD_CORNER_DP
        ),
        weatherTempTextSp = weatherTempTextSp.coerceIn(14, 34),
        weatherInfoTextSp = weatherInfoTextSp.coerceIn(8, 20),
        calendarDateTextSp = calendarDateTextSp.coerceIn(9, 22),
        calendarEventTextSp = calendarEventTextSp.coerceIn(8, 20),
        notifTitleTextSp = notifTitleTextSp.coerceIn(9, 22),
        notifBodyTextSp = notifBodyTextSp.coerceIn(8, 20),
        notifMetaTextSp = notifMetaTextSp.coerceIn(8, 18),
        notifActionTextSp = notifActionTextSp.coerceIn(8, 18),
        moreNotifsTextSp = moreNotifsTextSp.coerceIn(8, 22),
        emptyNotifsText = emptyNotifsText.take(60),
        emptyNotifsTextSp = emptyNotifsTextSp.coerceIn(8, 24),
        bottomBarTextSp = bottomBarTextSp.coerceIn(8, 22),
        weatherInfoOrder = buildList {
            weatherInfoOrder.forEach { if (it !in this) add(it) }
            WeatherInfoField.entries.forEach { if (it !in this) add(it) }
        },
        bottomBarItemOrder = buildList {
            bottomBarItemOrder.forEach { if (it !in this) add(it) }
            BottomBarItem.entries.forEach { if (it !in this) add(it) }
        },
        weatherIconSizeDp = weatherIconSizeDp.coerceIn(18, 52),
        calendarIconSizeDp = calendarIconSizeDp.coerceIn(10, 26),
        notifAppIconSizeDp = notifAppIconSizeDp.coerceIn(14, 40),
        notifActionIconSizeDp = notifActionIconSizeDp.coerceIn(10, 24),
        notifQuickPillIconSizeDp = notifQuickPillIconSizeDp.coerceIn(14, 36),
        notifQuickPillCornerRadiusDp = notifQuickPillCornerRadiusDp.coerceIn(
            DashboardDefaults.MIN_CARD_CORNER_DP,
            DashboardDefaults.MAX_CARD_CORNER_DP
        ),
        mediaControlIconSizeDp = mediaControlIconSizeDp.coerceIn(20, 44),
        notifLargeIconSizeDp = notifLargeIconSizeDp.coerceIn(24, 64),
        notifBigPictureHeightDp = notifBigPictureHeightDp.coerceIn(80, 280),
        bottomBarIconSizeDp = bottomBarIconSizeDp.coerceIn(12, 34),
        bottomBarCornerRadiusDp = bottomBarCornerRadiusDp.coerceIn(
            DashboardDefaults.MIN_CARD_CORNER_DP,
            DashboardDefaults.MAX_CARD_CORNER_DP
        ),
        widgetPaddingHorizontalDp = widgetPaddingHorizontalDp.coerceIn(0, 20),
        widgetPaddingVerticalDp = widgetPaddingVerticalDp.coerceIn(0, 20),
        cardSpacingDp = cardSpacingDp.coerceIn(0, 16),
        notifCardPaddingHorizontalDp = notifCardPaddingHorizontalDp.coerceIn(4, 18),
        notifCardPaddingVerticalDp = notifCardPaddingVerticalDp.coerceIn(2, 16),
        notifActionRowPaddingVerticalDp = notifActionRowPaddingVerticalDp.coerceIn(0, 16),
        wcCardPaddingHorizontalDp = wcCardPaddingHorizontalDp.coerceIn(4, 18),
        wcCardPaddingVerticalDp = wcCardPaddingVerticalDp.coerceIn(2, 16),
        bottomBarTopSpacingDp = bottomBarTopSpacingDp.coerceIn(0, 16),
        bottomBarIconSpacingDp = bottomBarIconSpacingDp.coerceIn(0, 18),
        recentColors = recentColors
            .map { it or (0xFF shl 24) }
            .distinct()
            .take(DashboardDefaults.MAX_RECENT_COLORS)
    )

    fun resetSpacingToDefaults(): DashboardSettings = copy(
        widgetPaddingHorizontalDp = DashboardDefaults.DEFAULT_WIDGET_PADDING_H_DP,
        widgetPaddingVerticalDp = DashboardDefaults.DEFAULT_WIDGET_PADDING_V_DP,
        cardSpacingDp = DashboardDefaults.DEFAULT_CARD_SPACING_DP,
        notifCardPaddingHorizontalDp = DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_H_DP,
        notifCardPaddingVerticalDp = DashboardDefaults.DEFAULT_NOTIF_CARD_PADDING_V_DP,
        notifActionRowPaddingVerticalDp = DashboardDefaults.DEFAULT_NOTIF_ACTION_ROW_PADDING_V_DP,
        wcCardPaddingHorizontalDp = DashboardDefaults.DEFAULT_WC_CARD_PADDING_H_DP,
        wcCardPaddingVerticalDp = DashboardDefaults.DEFAULT_WC_CARD_PADDING_V_DP,
        bottomBarTopSpacingDp = DashboardDefaults.DEFAULT_BOTTOM_BAR_TOP_SPACING_DP,
        bottomBarIconSpacingDp = DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_SPACING_DP
    )

    fun resetTypographyToDefaults(): DashboardSettings = copy(
        widgetFontFamily = WidgetFontFamily.SANS_SERIF,
        weatherTempTextSp = DashboardDefaults.DEFAULT_WEATHER_TEMP_SP,
        weatherInfoTextSp = DashboardDefaults.DEFAULT_WEATHER_INFO_SP,
        calendarDateTextSp = DashboardDefaults.DEFAULT_CALENDAR_DATE_SP,
        calendarEventTextSp = DashboardDefaults.DEFAULT_CALENDAR_EVENT_SP,
        notifTitleTextSp = DashboardDefaults.DEFAULT_NOTIF_TITLE_SP,
        notifBodyTextSp = DashboardDefaults.DEFAULT_NOTIF_BODY_SP,
        notifMetaTextSp = DashboardDefaults.DEFAULT_NOTIF_META_SP,
        notifActionTextSp = DashboardDefaults.DEFAULT_NOTIF_ACTION_SP,
        moreNotifsTextSp = DashboardDefaults.DEFAULT_MORE_NOTIFS_SP,
        emptyNotifsText = DashboardDefaults.DEFAULT_EMPTY_NOTIFS_TEXT,
        emptyNotifsTextSp = DashboardDefaults.DEFAULT_EMPTY_NOTIFS_SP,
        bottomBarTextSp = DashboardDefaults.DEFAULT_BOTTOM_BAR_SP,
        weatherTempStyle = WidgetTextStyle.BOLD,
        weatherLocationStyle = WidgetTextStyle.MEDIUM,
        weatherInfoStyle = WidgetTextStyle.MEDIUM,
        calendarDateStyle = WidgetTextStyle.BOLD,
        calendarEventStyle = WidgetTextStyle.MEDIUM,
        calendarTimeStyle = WidgetTextStyle.MEDIUM,
        notifMetaStyle = WidgetTextStyle.MEDIUM,
        notifTitleStyle = WidgetTextStyle.BOLD,
        notifBodyStyle = WidgetTextStyle.MEDIUM,
        notifActionStyle = WidgetTextStyle.MEDIUM,
        moreNotifsStyle = WidgetTextStyle.MEDIUM,
        emptyNotifsStyle = WidgetTextStyle.MEDIUM,
        bottomBarCountStyle = WidgetTextStyle.BOLD
    )

    fun resetIconSizesToDefaults(): DashboardSettings = copy(
        weatherIconSizeDp = DashboardDefaults.DEFAULT_WEATHER_ICON_DP,
        calendarIconSizeDp = DashboardDefaults.DEFAULT_CALENDAR_ICON_DP,
        notifAppIconSizeDp = DashboardDefaults.DEFAULT_NOTIF_APP_ICON_DP,
        notifActionIconSizeDp = DashboardDefaults.DEFAULT_NOTIF_ACTION_ICON_DP,
        notifQuickPillIconSizeDp = DashboardDefaults.DEFAULT_NOTIF_PILL_ICON_DP,
        notifQuickPillCornerRadiusDp = DashboardDefaults.DEFAULT_NOTIF_PILL_CORNER_DP,
        mediaControlIconSizeDp = DashboardDefaults.DEFAULT_MEDIA_ICON_DP,
        notifLargeIconSizeDp = DashboardDefaults.DEFAULT_NOTIF_LARGE_ICON_DP,
        notifBigPictureHeightDp = DashboardDefaults.DEFAULT_NOTIF_BIG_PICTURE_HEIGHT_DP,
        bottomBarIconSizeDp = DashboardDefaults.DEFAULT_BOTTOM_BAR_ICON_DP,
        bottomBarCornerRadiusDp = DashboardDefaults.DEFAULT_BOTTOM_BAR_CORNER_DP
    )

    fun activeColors(isLight: Boolean): WidgetColorScheme =
        if (isLight) lightColors else darkColors

    fun updateColors(
        forLight: Boolean,
        transform: WidgetColorScheme.() -> WidgetColorScheme
    ): DashboardSettings = if (forLight) {
        copy(lightColors = lightColors.transform())
    } else {
        copy(darkColors = darkColors.transform())
    }

    fun resetColorsToDefaults(forLight: Boolean? = null): DashboardSettings = when (forLight) {
        true -> copy(lightColors = WidgetColorScheme())
        false -> copy(darkColors = WidgetColorScheme())
        null -> copy(darkColors = WidgetColorScheme(), lightColors = WidgetColorScheme())
    }

    fun recordRecentColors(vararg argbs: Int?): DashboardSettings {
        val additions = argbs.filterNotNull().map { it or (0xFF shl 24) }.distinct()
        if (additions.isEmpty()) return this
        val merged = (additions + recentColors)
            .distinct()
            .take(DashboardDefaults.MAX_RECENT_COLORS)
        return if (merged == recentColors) this else copy(recentColors = merged)
    }

    fun isWeatherInfoEnabled(field: WeatherInfoField): Boolean = when (field) {
        WeatherInfoField.CONDITION -> showCondition
        WeatherInfoField.FEELS_LIKE -> showFeelsLike
        WeatherInfoField.HIGH_LOW -> showHighLow
        WeatherInfoField.PRECIPITATION -> showPrecipitation
        WeatherInfoField.HUMIDITY -> showHumidity
        WeatherInfoField.WIND -> showWind
        WeatherInfoField.SUNRISE_SUNSET -> showSunriseSunset
    }

    fun withWeatherInfoEnabled(field: WeatherInfoField, enabled: Boolean): DashboardSettings = when (field) {
        WeatherInfoField.CONDITION -> copy(showCondition = enabled)
        WeatherInfoField.FEELS_LIKE -> copy(showFeelsLike = enabled)
        WeatherInfoField.HIGH_LOW -> copy(showHighLow = enabled)
        WeatherInfoField.PRECIPITATION -> copy(showPrecipitation = enabled)
        WeatherInfoField.HUMIDITY -> copy(showHumidity = enabled)
        WeatherInfoField.WIND -> copy(showWind = enabled)
        WeatherInfoField.SUNRISE_SUNSET -> copy(showSunriseSunset = enabled)
    }

    fun moveWeatherInfoField(field: WeatherInfoField, delta: Int): DashboardSettings {
        val list = sanitized().weatherInfoOrder.toMutableList()
        val idx = list.indexOf(field)
        val target = idx + delta
        if (idx < 0 || target !in list.indices) return this
        val item = list.removeAt(idx)
        list.add(target, item)
        return copy(weatherInfoOrder = list)
    }

    fun isBottomBarItemEnabled(item: BottomBarItem): Boolean = when (item) {
        BottomBarItem.COUNT -> showBottomBarCount
        BottomBarItem.CLEAR_ALL -> showBottomBarClearAll
        BottomBarItem.RULES -> showBottomBarRules
        BottomBarItem.HISTORY -> showBottomBarHistory
        BottomBarItem.SETTINGS -> showBottomBarSettings
        BottomBarItem.REFRESH -> showBottomBarRefresh
    }

    fun withBottomBarItemEnabled(item: BottomBarItem, enabled: Boolean): DashboardSettings = when (item) {
        BottomBarItem.COUNT -> copy(showBottomBarCount = enabled)
        BottomBarItem.CLEAR_ALL -> copy(showBottomBarClearAll = enabled)
        BottomBarItem.RULES -> copy(showBottomBarRules = enabled)
        BottomBarItem.HISTORY -> copy(showBottomBarHistory = enabled)
        BottomBarItem.SETTINGS -> copy(showBottomBarSettings = enabled)
        BottomBarItem.REFRESH -> copy(showBottomBarRefresh = enabled)
    }

    fun moveBottomBarItem(item: BottomBarItem, delta: Int): DashboardSettings {
        val list = sanitized().bottomBarItemOrder.toMutableList()
        val idx = list.indexOf(item)
        val target = idx + delta
        if (idx < 0 || target !in list.indices) return this
        val moved = list.removeAt(idx)
        list.add(target, moved)
        return copy(bottomBarItemOrder = list)
    }
}

@Serializable
enum class WidgetPackageFilterMode(val label: String) {
    ALL("All apps"),
    INCLUDE_ONLY("Include only"),
    EXCLUDE("Exclude apps")
}

@Immutable
@Serializable
data class WidgetProfile(
    val showWeatherSection: Boolean? = null,
    val showCalendarSection: Boolean? = null,
    val showNotificationsSection: Boolean? = null,
    val showBottomBar: Boolean? = null,
    val pinWeatherCalendarToTop: Boolean? = null,
    val themeMode: WidgetThemeMode? = null,
    val maxVisibleNotifications: Int? = null,
    val packageFilterMode: WidgetPackageFilterMode = WidgetPackageFilterMode.ALL,
    val packageFilter: List<String> = emptyList(),
    val packageFilterLabels: Map<String, String> = emptyMap()
) {
    val effectivePackages: Set<String>
        get() = packageFilter.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toCollection(LinkedHashSet())

    val overrideCount: Int
        get() = (if (showWeatherSection != null) 1 else 0) +
            (if (showCalendarSection != null) 1 else 0) +
            (if (showNotificationsSection != null) 1 else 0) +
            (if (showBottomBar != null) 1 else 0) +
            (if (pinWeatherCalendarToTop != null) 1 else 0) +
            (if (themeMode != null) 1 else 0) +
            (if (maxVisibleNotifications != null) 1 else 0) +
            (if (packageFilterMode != WidgetPackageFilterMode.ALL) 1 else 0)

    val isCustomized: Boolean
        get() = overrideCount > 0 || effectivePackages.isNotEmpty()

    fun sanitized(): WidgetProfile {
        val cleanPkgs = packageFilter
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(200)
            .toList()
        val cleanSet = cleanPkgs.toHashSet()
        val cleanLabels = packageFilterLabels
            .filterKeys { it in cleanSet }
            .mapValues { it.value.trim() }
            .filterValues { it.isNotEmpty() }
        return copy(
            maxVisibleNotifications = maxVisibleNotifications?.coerceIn(
                DashboardDefaults.MIN_NOTIF_COUNT,
                DashboardDefaults.MAX_NOTIF_COUNT
            ),
            packageFilter = cleanPkgs,
            packageFilterLabels = cleanLabels
        )
    }

    fun resolveSettings(base: DashboardSettings): DashboardSettings = base.copy(
        showWeatherSection = showWeatherSection ?: base.showWeatherSection,
        showCalendarSection = showCalendarSection ?: base.showCalendarSection,
        showNotificationsSection = showNotificationsSection ?: base.showNotificationsSection,
        showBottomBar = showBottomBar ?: base.showBottomBar,
        pinWeatherCalendarToTop = pinWeatherCalendarToTop ?: base.pinWeatherCalendarToTop,
        themeMode = themeMode ?: base.themeMode,
        maxVisibleNotifications = maxVisibleNotifications ?: base.maxVisibleNotifications
    ).sanitized()
}

@Immutable
@Serializable
data class DashboardPersistedState(
    val settings: DashboardSettings = DashboardSettings(),
    val notificationRules: List<NotificationRule> = emptyList(),
    val widgetProfiles: Map<String, WidgetProfile> = emptyMap()
) {
    fun profileFor(appWidgetId: Int): WidgetProfile =
        if (appWidgetId <= 0) WidgetProfile()
        else widgetProfiles[appWidgetId.toString()] ?: WidgetProfile()

    fun effectiveSettings(appWidgetId: Int): DashboardSettings =
        profileFor(appWidgetId).resolveSettings(settings)

    fun anyWidgetShowsWeather(activeWidgetIds: IntArray): Boolean =
        if (activeWidgetIds.isEmpty()) settings.showWeatherSection
        else activeWidgetIds.any { effectiveSettings(it).showWeatherSection }

    fun anyWidgetShowsCalendar(activeWidgetIds: IntArray): Boolean =
        if (activeWidgetIds.isEmpty()) settings.showCalendarSection
        else activeWidgetIds.any { effectiveSettings(it).showCalendarSection }

    fun anyWidgetShowsNotifications(activeWidgetIds: IntArray): Boolean =
        if (activeWidgetIds.isEmpty()) settings.showNotificationsSection
        else activeWidgetIds.any { effectiveSettings(it).showNotificationsSection }

    fun explicitlyIncludedPackages(activeWidgetIds: IntArray): Set<String> {
        if (activeWidgetIds.isEmpty() || widgetProfiles.isEmpty()) return emptySet()
        val out = LinkedHashSet<String>()
        for (id in activeWidgetIds) {
            val profile = profileFor(id)
            if (profile.packageFilterMode == WidgetPackageFilterMode.INCLUDE_ONLY &&
                profile.resolveSettings(settings).showNotificationsSection
            ) {
                out.addAll(profile.effectivePackages)
            }
        }
        return out
    }
}

@Immutable
@Serializable
data class WeatherSnapshot(
    val locationName: String,
    val temperatureDisplay: String,
    val conditionText: String,
    val conditionType: String? = null,
    val isDaytime: Boolean = true,
    val feelsLikeDisplay: String? = null,
    val highDisplay: String? = null,
    val lowDisplay: String? = null,
    val humidityPercent: Int? = null,
    val precipitationChancePercent: Int? = null,
    val windDisplay: String? = null,
    val sunriseTime: String? = null,
    val sunsetTime: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault val fetchedAtMillis: Long = System.currentTimeMillis()
)

sealed interface WeatherUiState {
    data object Idle : WeatherUiState
    data class Loading(val previous: WeatherSnapshot? = null) : WeatherUiState
    data class Loaded(val snapshot: WeatherSnapshot) : WeatherUiState
    data class Error(val message: String, val previous: WeatherSnapshot? = null) : WeatherUiState
}

@Immutable
@Serializable
data class UpcomingCalendarEvent(
    val eventId: Long,
    val title: String,
    val beginMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val displayColor: Int
)

@Immutable
data class NotificationActionItem(
    val title: String,
    val actionIntent: PendingIntent,
    val remoteInputs: List<RemoteInput> = emptyList(),
    val replyPlaceholder: String? = null,
    val iconBitmap: Bitmap? = null,
    val iconIsMonochrome: Boolean = true
) {
    val hasRemoteInput: Boolean get() = remoteInputs.isNotEmpty()
}

@Immutable
data class NotificationMessageItem(
    val sender: String,
    val text: String,
    val timestampMillis: Long = 0L,
    val isFromSelf: Boolean = false,
    val senderAvatarBitmap: Bitmap? = null,
    val attachmentLabel: String? = null,
    val attachmentPreviewBitmap: Bitmap? = null
)

@Immutable
data class NotificationProgressSegment(
    val length: Int,
    val colorArgb: Int? = null
)

@Immutable
data class NotificationProgressPoint(
    val position: Int,
    val colorArgb: Int? = null
)

@Immutable
data class NotificationProgressInfo(
    val progress: Int,
    val max: Int,
    val indeterminate: Boolean = false,
    val isProgressStyle: Boolean = false,
    val styledByProgress: Boolean = true,
    val segments: List<NotificationProgressSegment> = emptyList(),
    val points: List<NotificationProgressPoint> = emptyList(),
    val renderedBarBitmap: Bitmap? = null
)

@Immutable
data class NotificationChronometerInfo(
    val baseWhenMillis: Long,
    val isCountDown: Boolean = false
)

@Immutable
data class MediaProgressInfo(
    val positionMs: Long,
    val durationMs: Long,
    val playbackSpeed: Float = 0f,
    val updateTimeElapsedMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isTimeBased: Boolean = true,
    val hasMediaController: Boolean = false,
    val supportedActions: Long = 0L
) {
    fun currentPositionMs(nowElapsedMs: Long): Long {
        if (!isTimeBased || durationMs <= 0L) return positionMs.coerceAtLeast(0L)
        if (!isPlaying || playbackSpeed <= 0f) return positionMs.coerceIn(0L, durationMs)
        val delta = ((nowElapsedMs - updateTimeElapsedMs).coerceAtLeast(0L) * playbackSpeed).toLong()
        return (positionMs + delta).coerceIn(0L, durationMs)
    }
}

@Immutable
data class NotificationCallInfo(
    val isVideo: Boolean = false,
    val callerName: String? = null,
    val answerIntent: PendingIntent? = null,
    val declineIntent: PendingIntent? = null,
    val hangUpIntent: PendingIntent? = null,
    val verificationText: String? = null,
    val answerColorArgb: Int? = null,
    val declineColorArgb: Int? = null
)

@Immutable
data class ActiveNotificationItem(
    val key: String,
    val packageName: String,
    val appName: String,
    val subText: String = "",
    val infoText: String = "",
    val shortCriticalText: String = "",
    val title: String,
    val text: String,
    val formattedText: CharSequence? = null,
    val postTime: Long,
    val showWhen: Boolean = true,
    val isClearable: Boolean,
    val isOngoing: Boolean,
    val isPromotedOngoing: Boolean = false,
    val isMedia: Boolean = false,
    val isColorized: Boolean = false,
    val isInboxStyle: Boolean = false,
    val category: String? = null,
    val contentIntent: PendingIntent? = null,
    val appIconBitmap: Bitmap? = null,
    val largeIconBitmap: Bitmap? = null,
    val bigPictureBitmap: Bitmap? = null,
    val accentColorArgb: Int? = null,
    val messages: List<NotificationMessageItem> = emptyList(),
    val isGroupConversation: Boolean = false,
    val totalMessageCount: Int = messages.size,
    val progress: NotificationProgressInfo? = null,
    val chronometer: NotificationChronometerInfo? = null,
    val mediaProgress: MediaProgressInfo? = null,
    val callInfo: NotificationCallInfo? = null,
    val actions: List<NotificationActionItem> = emptyList(),
    val smartReplies: List<String> = emptyList(),
    val isRulePinned: Boolean = false,
    val ruleHighlightColorArgb: Int? = null,
    val isRuleForceIncluded: Boolean = false,
    val isRuleHiddenFromWidget: Boolean = false,
    val contentView: NotificationContentView? = null
)

/** An app's own notification layout, plus the clicks that were rewired inside it. */
@Immutable
class NotificationContentView(
    val views: RemoteViews,
    val clicks: List<PendingIntent>,
    val isDecorated: Boolean = false,
    val parcelSizeBytes: Int = 0
)

@Immutable
@Serializable
data class NotificationHistoryEntry(
    val id: String,
    val notificationKey: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val dismissed: Boolean = false,
    val dismissedAtMillis: Long? = null,
    val matchedRuleName: String? = null,
    val matchedRuleActions: String? = null
)

@Immutable
@Serializable
data class SnoozedNotificationEntry(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val wakeAtMillis: Long
)

@Immutable
data class InstalledAppEntry(
    val packageName: String,
    val label: String
)
