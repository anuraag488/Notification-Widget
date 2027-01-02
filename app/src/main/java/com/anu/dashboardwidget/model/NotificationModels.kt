package com.anu.dashboardwidget.model

import android.app.PendingIntent
import android.app.RemoteInput
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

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
        get() {
            if (packageNames.isEmpty()) return emptyList()
            if (packageNames.size == 1) {
                return if (packageNames[0].isNotBlank()) packageNames else emptyList()
            }
            return packageNames.filter { it.isNotBlank() }.distinct()
        }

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

    fun sanitized(): NotificationRule = copy(
        name = name.trim().ifBlank { "Rule" }.take(80),
        packageNames = packageNames.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList(),
        appLabels = appLabels.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList(),
        startMinuteOfDay = startMinuteOfDay.coerceIn(0, 1439),
        endMinuteOfDay = endMinuteOfDay.coerceIn(0, 1439),
        snoozeDurationMinutes = snoozeDurationMinutes.coerceIn(
            DashboardDefaults.MIN_SNOOZE_MINUTES,
            DashboardDefaults.MAX_SNOOZE_MINUTES
        ),
        autoTapActionQuery = autoTapActionQuery.trim().take(80)
    )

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
