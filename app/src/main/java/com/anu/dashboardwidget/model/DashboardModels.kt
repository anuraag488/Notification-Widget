package com.anu.dashboardwidget.model

import android.app.PendingIntent
import android.app.RemoteInput
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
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
enum class QuickPillPosition(val label: String) {
    LEFT("Left"),
    RIGHT("Right")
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
    EMAIL("Email", "email"),
    SOCIAL("Social", "social"),
    ALARM("Alarms", "alarm"),
    REMINDER("Reminders", "reminder"),
    PROMO("Promotions", "promo");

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
    const val MIN_HISTORY_LIMIT = 20
    const val MAX_HISTORY_LIMIT = 500
    const val DEFAULT_HISTORY_LIMIT = 150
    const val MIN_TEXT_SCALE_PERCENT = 75
    const val MAX_TEXT_SCALE_PERCENT = 150
    const val DEFAULT_TEXT_SCALE_PERCENT = 100
    const val MIN_IMAGE_SCALE_PERCENT = 70
    const val MAX_IMAGE_SCALE_PERCENT = 150
    const val DEFAULT_IMAGE_SCALE_PERCENT = 100
    const val DEFAULT_HIGHLIGHT_COLOR_ARGB: Int = 0xFF5B9BFF.toInt()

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

    fun formatMinuteOfDay(minuteOfDay: Int): String {
        val m = minuteOfDay.coerceIn(0, 1439)
        return "%02d:%02d".format(m / 60, m % 60)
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
        if (actionAutoCopyOtp) add("Copy OTP")
        if (actionAutoTap && autoTapActionQuery.isNotBlank()) add("Tap '${autoTapActionQuery.trim()}'")
        if (actionSnooze) add("Snooze ${DashboardDefaults.formatSnoozeLabel(snoozeDurationMinutes)}")
        if (actionAutoDismiss) add("Dismiss")
        if (actionSkipHistory) add("Skip history")
    }.joinToString(" • ").ifEmpty { "No actions" }
}

@Immutable
@Serializable
data class DashboardSettings(
    val showWeatherSection: Boolean = true,
    val showCalendarSection: Boolean = true,
    val showNotificationsSection: Boolean = true,
    val weatherProvider: WeatherProviderOption = WeatherProviderOption.OPEN_METEO,
    val googleWeatherApiKey: String = "",
    val openWeatherApiKey: String = "",
    val manualLocation: String = "",
    val useFahrenheit: Boolean = false,
    val weatherUpdateIntervalMinutes: Int = DashboardDefaults.DEFAULT_UPDATE_MINUTES,
    val showFeelsLike: Boolean = false,
    val showHighLow: Boolean = true,
    val showHumidity: Boolean = false,
    val showPrecipitation: Boolean = true,
    val showWind: Boolean = false,
    val showSunriseSunset: Boolean = false,
    val calendarEventCount: Int = DashboardDefaults.DEFAULT_CALENDAR_EVENTS,
    val hideOngoingNotifications: Boolean = true,
    val maxVisibleNotifications: Int = DashboardDefaults.DEFAULT_NOTIF_COUNT,
    val showNotificationActions: Boolean = true,
    val showSnoozeButton: Boolean = true,
    val defaultSnoozeMinutes: Int = DashboardDefaults.DEFAULT_SNOOZE_MINUTES,
    val notificationHistoryEnabled: Boolean = true,
    val notificationHistoryLimit: Int = DashboardDefaults.DEFAULT_HISTORY_LIMIT,
    val excludedPackages: List<String> = emptyList(),
    val themeMode: WidgetThemeMode = WidgetThemeMode.DARK,
    val accentOption: WidgetAccentOption = WidgetAccentOption.COBALT,
    val pinWeatherCalendarToTop: Boolean = false,
    val quickPillPosition: QuickPillPosition = QuickPillPosition.RIGHT,
    val widgetTextScalePercent: Int = DashboardDefaults.DEFAULT_TEXT_SCALE_PERCENT,
    val widgetImageScalePercent: Int = DashboardDefaults.DEFAULT_IMAGE_SCALE_PERCENT,
    val backgroundOpacityPercent: Int = 82,
    val cornerRadiusDp: Int = 20,
    val showWidgetBorder: Boolean = true
) {
    val activeApiKey: String
        get() = when (weatherProvider) {
            WeatherProviderOption.OPEN_METEO -> ""
            WeatherProviderOption.GOOGLE -> googleWeatherApiKey.trim()
            WeatherProviderOption.OPEN_WEATHER_MAP -> openWeatherApiKey.trim()
        }

    fun sanitized(): DashboardSettings = copy(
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
        notificationHistoryLimit = notificationHistoryLimit.coerceIn(
            DashboardDefaults.MIN_HISTORY_LIMIT,
            DashboardDefaults.MAX_HISTORY_LIMIT
        ),
        widgetTextScalePercent = widgetTextScalePercent.coerceIn(
            DashboardDefaults.MIN_TEXT_SCALE_PERCENT,
            DashboardDefaults.MAX_TEXT_SCALE_PERCENT
        ),
        widgetImageScalePercent = widgetImageScalePercent.coerceIn(
            DashboardDefaults.MIN_IMAGE_SCALE_PERCENT,
            DashboardDefaults.MAX_IMAGE_SCALE_PERCENT
        ),
        backgroundOpacityPercent = backgroundOpacityPercent.coerceIn(0, 100),
        cornerRadiusDp = cornerRadiusDp.coerceIn(0, 32),
        excludedPackages = excludedPackages.filter { it.isNotBlank() }.distinct()
    )
}

@Immutable
@Serializable
data class DashboardPersistedState(
    val settings: DashboardSettings = DashboardSettings(),
    val notificationRules: List<NotificationRule> = emptyList()
)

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
    val fetchedAtMillis: Long = System.currentTimeMillis()
)

@Immutable
data class HourlyForecastPoint(
    val timeLabel: String,
    val temperatureDisplay: String,
    val conditionText: String,
    val conditionType: String?,
    val isDaytime: Boolean,
    val precipitationPercent: Int? = null
)

@Immutable
data class DailyForecastPoint(
    val dayLabel: String,
    val highDisplay: String,
    val lowDisplay: String,
    val conditionText: String,
    val conditionType: String?,
    val precipitationPercent: Int? = null
)

@Immutable
data class WeatherExtendedForecast(
    val locationName: String,
    val hourly: List<HourlyForecastPoint>,
    val daily: List<DailyForecastPoint>,
    val fetchedAtMillis: Long = System.currentTimeMillis()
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
    val replyPlaceholder: String? = null
) {
    val hasRemoteInput: Boolean get() = remoteInputs.isNotEmpty()
}

@Immutable
data class ActiveNotificationItem(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val isClearable: Boolean,
    val isOngoing: Boolean,
    val isMedia: Boolean = false,
    val category: String? = null,
    val contentIntent: PendingIntent? = null,
    val appIconBitmap: Bitmap? = null,
    val accentColorArgb: Int? = null,
    val actions: List<NotificationActionItem> = emptyList(),
    val isRulePinned: Boolean = false,
    val ruleHighlightColorArgb: Int? = null,
    val isRuleForceIncluded: Boolean = false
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
