package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.provider.OpenableColumns
import android.service.notification.StatusBarNotification
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.format.Formatter
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.NotificationActionItem
import com.anu.dashboardwidget.model.NotificationCallInfo
import com.anu.dashboardwidget.model.NotificationChronometerInfo
import com.anu.dashboardwidget.model.NotificationMessageItem
import com.anu.dashboardwidget.model.NotificationProgressInfo
import com.anu.dashboardwidget.model.NotificationProgressPoint
import com.anu.dashboardwidget.model.NotificationProgressSegment
import java.util.Locale
import kotlin.math.min

internal data class ParsedConversation(
    val messages: List<NotificationMessageItem>,
    val isGroup: Boolean,
    val conversationTitle: String,
    val hasMediaAttachment: Boolean = false,
    val latestSenderIcon: Icon? = null,
    val totalMessageCount: Int = messages.size
)

private inline fun <reified T : Parcelable> Bundle.parcelableCompat(key: String): T? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelable(key, T::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelable(key) as? T
    }
}.getOrNull()

private fun Bundle.parcelableArrayCompat(key: String): Array<out Parcelable>? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableArray(key, Parcelable::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableArray(key)
    }
}.getOrNull()

private inline fun <reified T : Parcelable> Bundle.parcelableArrayListCompat(key: String): ArrayList<T>? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableArrayList(key, T::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableArrayList(key)
    }
}.getOrNull()

internal object NotificationContentExtractor {
    const val FLAG_PROMOTED_ONGOING = 0x00040000
    const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"
    const val EXTRA_PROGRESS_SEGMENTS = "android.progressSegments"
    const val EXTRA_PROGRESS_POINTS = "android.progressPoints"
    const val EXTRA_PROGRESS_START_ICON = "android.progressStartIcon"
    const val EXTRA_PROGRESS_END_ICON = "android.progressEndIcon"
    const val EXTRA_PROGRESS_TRACKER_ICON = "android.progressTrackerIcon"
    const val EXTRA_STYLED_BY_PROGRESS = "android.styledByProgress"
    const val EXTRA_VERIFICATION_TEXT = "android.verificationText"
    const val EXTRA_ANSWER_COLOR = "android.answerColor"
    const val EXTRA_DECLINE_COLOR = "android.declineColor"
    const val EXTRA_LARGE_ICON_BIG = "android.largeIcon.big"
    const val EXTRA_COMPACT_ACTIONS = "android.compactActions"

    private const val MAX_PARSED_MESSAGES = 12
    private const val MAX_LARGE_ICON_PX = 96
    private const val MAX_BIG_PICTURE_PX = 400
    private const val MAX_CHAT_PHOTO_PX = 320
    private const val MAX_SENDER_AVATAR_PX = 48
    private const val MAX_INLINE_CHAT_PREVIEWS = 3
    private const val MAX_ACTION_ICON_PX = 56
    private const val MAX_MEDIA_ACTION_ICON_PX = 64
    private const val MAX_PROGRESS_ICON_PX = 32

    private val DOWNLOAD_PACKAGES = setOf(
        "com.android.providers.downloads",
        "com.android.providers.downloads.ui"
    )
    private val DOWNLOAD_KEYWORD_REGEX = Regex(
        "(?i)\\b(downloading|download\\s+in\\s+progress|download\\s+manager|fetching\\s+update|downloading\\s+update)\\b"
    )
    private val DOWNLOAD_WORD_REGEX = Regex("(?i)\\bdownloads?\\b")
    private val DOWNLOAD_COMPLETE_REGEX = Regex(
        "(?i)\\b(download\\s+complete|downloaded|download\\s+finished|download\\s+failed|download\\s+paused)\\b"
    )
    private val TRANSFER_SIZE_REGEX = Regex(
        "(?i)\\b\\d+(?:[.,]\\d+)?\\s*(?:b|kb|mb|gb|tb)(?:/s|\\s+of\\s+\\d|\\s*/\\s*\\d)"
    )
    private val NON_DOWNLOAD_TRANSFER_REGEX = Regex(
        "(?i)\\b(uploading|upload|backing\\s+up|backup|syncing|sending|restoring)\\b"
    )

    fun drawableToSquareBitmap(drawable: Drawable, sizePx: Int): Bitmap =
        NotificationBitmapLoader.drawableToSquareBitmap(drawable, sizePx)

    fun extractDominantColorFromBitmap(bitmap: Bitmap): Int? =
        NotificationBitmapLoader.extractDominantColorFromBitmap(bitmap)

    fun isGroupSummary(sbn: StatusBarNotification): Boolean =
        (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0

    fun isOngoingNotification(sbn: StatusBarNotification): Boolean =
        sbn.isOngoing || (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0

    fun isPromotedOngoing(sbn: StatusBarNotification): Boolean =
        (sbn.notification.flags and FLAG_PROMOTED_ONGOING) != 0

    fun isMediaNotification(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        val extras = n.extras
        val template = extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        return (extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) ||
            n.category == Notification.CATEGORY_TRANSPORT ||
            template.contains("MediaStyle", ignoreCase = true)
    }

    fun isProgressStyleNotification(extras: Bundle?): Boolean {
        if (extras == null) return false
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        return template.contains("ProgressStyle", ignoreCase = true) ||
            extras.containsKey(EXTRA_PROGRESS_SEGMENTS) ||
            extras.containsKey(EXTRA_PROGRESS_POINTS)
    }

    fun isProgressNotification(notif: Notification, extras: Bundle?, isMedia: Boolean): Boolean {
        if (isMedia) return false
        if (notif.category == Notification.CATEGORY_PROGRESS) return true
        if (extras == null) return false
        if (extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)) return true
        if (extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0) return true
        return isProgressStyleNotification(extras)
    }

    fun extractFormattedBody(extras: Bundle?, isInboxStyle: Boolean): CharSequence? {
        if (extras == null) return null
        if (isInboxStyle) {
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.filterNotNull()
                ?.filter { it.toString().isNotBlank() }
                .orEmpty()
            if (lines.isNotEmpty() && lines.any { it is Spanned }) {
                val sb = SpannableStringBuilder()
                lines.forEachIndexed { idx, line ->
                    if (idx > 0) sb.append('\n')
                    appendSanitizedCharSequence(sb, line)
                }
                return sb
            }
        }
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
        if (bigText is Spanned && bigText.toString().isNotBlank()) {
            return SpannableStringBuilder().also { appendSanitizedCharSequence(it, bigText) }
        }
        val plainText = extras.getCharSequence(Notification.EXTRA_TEXT)
        if (plainText is Spanned && plainText.toString().isNotBlank()) {
            return SpannableStringBuilder().also { appendSanitizedCharSequence(it, plainText) }
        }
        return null
    }

    private fun appendSanitizedCharSequence(out: SpannableStringBuilder, src: CharSequence) {
        val raw = src.toString()
        val trimmedStart = raw.indexOfFirst { !it.isWhitespace() }
        if (trimmedStart < 0) return
        val trimmedEnd = raw.indexOfLast { !it.isWhitespace() } + 1
        val baseOffset = out.length
        out.append(raw, trimmedStart, trimmedEnd)
        if (src !is Spanned) return
        val spans = src.getSpans(trimmedStart, trimmedEnd, Any::class.java)
        for (span in spans) {
            val s = (src.getSpanStart(span) - trimmedStart).coerceIn(0, trimmedEnd - trimmedStart)
            val e = (src.getSpanEnd(span) - trimmedStart).coerceIn(s, trimmedEnd - trimmedStart)
            if (s >= e) continue
            val copy: Any? = when (span) {
                is StyleSpan -> StyleSpan(span.style)
                is ForegroundColorSpan -> ForegroundColorSpan(span.foregroundColor)
                is UnderlineSpan -> UnderlineSpan()
                is StrikethroughSpan -> StrikethroughSpan()
                is RelativeSizeSpan -> RelativeSizeSpan(span.sizeChange)
                is TypefaceSpan -> span.family?.let { TypefaceSpan(it) }
                else -> null
            }
            if (copy != null) {
                out.setSpan(copy, baseOffset + s, baseOffset + e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    private fun matchesDownloadProgressText(
        packageName: String,
        title: String,
        body: String,
        subText: String,
        isCompletedDeterminate: Boolean
    ): Boolean {
        val combined = "$title\n$body\n$subText"
        if (isCompletedDeterminate && DOWNLOAD_COMPLETE_REGEX.containsMatchIn(combined)) {
            return false
        }
        if (packageName in DOWNLOAD_PACKAGES) return true
        if (DOWNLOAD_KEYWORD_REGEX.containsMatchIn(combined)) return true
        if (DOWNLOAD_WORD_REGEX.containsMatchIn(combined) && !DOWNLOAD_COMPLETE_REGEX.containsMatchIn(combined)) {
            return true
        }
        if (TRANSFER_SIZE_REGEX.containsMatchIn(combined) && !NON_DOWNLOAD_TRANSFER_REGEX.containsMatchIn(combined)) {
            return true
        }
        return false
    }

    fun isDownloadProgressNotification(
        packageName: String,
        notif: Notification,
        extras: Bundle?,
        isMedia: Boolean,
        title: String,
        body: String,
        subText: String
    ): Boolean {
        if (isMedia) return false
        if (!isProgressNotification(notif, extras, isMedia)) return false
        val indeterminate = extras?.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false) == true
        val maxVal = extras?.getInt(Notification.EXTRA_PROGRESS_MAX, 0) ?: 0
        val progVal = extras?.getInt(Notification.EXTRA_PROGRESS, 0) ?: 0
        val isCompletedDeterminate = !indeterminate && maxVal > 0 && progVal >= maxVal
        return matchesDownloadProgressText(packageName, title, body, subText, isCompletedDeterminate)
    }

    fun isDownloadProgressItem(item: ActiveNotificationItem): Boolean {
        if (item.isMedia) return false
        val hasProgress = item.progress != null || item.category == Notification.CATEGORY_PROGRESS
        if (!hasProgress) return false
        val prog = item.progress
        val isCompletedDeterminate = prog != null && !prog.indeterminate && prog.max > 0 && prog.progress >= prog.max
        return matchesDownloadProgressText(item.packageName, item.title, item.text, item.subText, isCompletedDeterminate)
    }

    fun groupIdOf(sbn: StatusBarNotification): Pair<String, String>? =
        sbn.groupKey?.let { sbn.packageName to it }

    fun getMediaTokenFromBundle(extras: Bundle?): MediaSession.Token? =
        extras?.parcelableCompat(Notification.EXTRA_MEDIA_SESSION)

    fun formatConversationMessages(
        messages: List<NotificationMessageItem>,
        title: String,
        isGroupConversation: Boolean,
        maxMessages: Int = messages.size
    ): String {
        if (messages.isEmpty()) return ""
        val slice = if (messages.size > maxMessages) messages.takeLast(maxMessages) else messages
        return slice.joinToString("\n") { msg ->
            val content = when {
                msg.text.isNotEmpty() && !msg.attachmentLabel.isNullOrBlank() -> "[${msg.attachmentLabel}] ${msg.text}"
                msg.text.isNotEmpty() -> msg.text
                !msg.attachmentLabel.isNullOrBlank() -> "[${msg.attachmentLabel}]"
                else -> ""
            }
            if (msg.sender.isNotBlank() &&
                (isGroupConversation || msg.isFromSelf || !msg.sender.equals(title, ignoreCase = true))
            ) {
                "${msg.sender}: $content"
            } else {
                content
            }
        }
    }

    fun extractRuleMatchText(
        messages: List<NotificationMessageItem>,
        fallbackBody: String
    ): String {
        if (messages.isEmpty()) return fallbackBody
        val latestIncoming = messages.lastOrNull { !it.isFromSelf } ?: messages.last()
        return latestIncoming.text.ifBlank { latestIncoming.attachmentLabel.orEmpty() }.ifBlank { fallbackBody }
    }

    private fun imageKindLabel(mime: String): String = when {
        mime == "image/gif" -> "GIF"
        mime == "image/webp" -> "Sticker"
        else -> "Photo"
    }

    private fun extractMessageUri(b: Bundle): Uri? =
        b.parcelableCompat<Uri>("uri")
            ?: b.getString("uri")?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun extractMessagingConversation(
        context: Context,
        extras: Bundle?,
        sourcePkg: String = "",
        decodeVisuals: Boolean = true,
        resolveMediaDuration: Boolean = decodeVisuals
    ): ParsedConversation {
        if (extras == null) return ParsedConversation(emptyList(), false, "")
        val currentRaw = extras.parcelableArrayCompat(Notification.EXTRA_MESSAGES)?.mapNotNull { it as? Bundle }.orEmpty()
        val historicRaw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            extras.parcelableArrayCompat(Notification.EXTRA_HISTORIC_MESSAGES)?.mapNotNull { it as? Bundle }.orEmpty()
        } else {
            emptyList()
        }
        if (currentRaw.isEmpty() && historicRaw.isEmpty()) return ParsedConversation(emptyList(), false, "")

        val selfPerson = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) extras.parcelableCompat<Person>(Notification.EXTRA_MESSAGING_PERSON) else null
        val selfName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            selfPerson?.name?.toString()?.trim().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME)?.toString()?.trim().orEmpty()
        }

        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val allBundles = if (historicRaw.isNotEmpty() && currentRaw.isNotEmpty()) {
            val seen = HashSet<String>(historicRaw.size + currentRaw.size)
            buildList(historicRaw.size + currentRaw.size) {
                for (b in historicRaw + currentRaw) {
                    val sig = "${b.getLong("time", 0L)}|${b.getCharSequence("sender")?.toString().orEmpty()}|${b.getCharSequence("text")?.toString().orEmpty()}"
                    if (seen.add(sig)) add(b)
                }
            }
        } else if (currentRaw.isNotEmpty()) {
            currentRaw
        } else {
            historicRaw
        }
        val totalRawCount = allBundles.size
        val bundles = allBundles.takeLast(MAX_PARSED_MESSAGES)
        val hasMediaAttachment = bundles.any { b ->
            extractMessageUri(b) != null || !b.getString("type").isNullOrBlank()
        }

        val decodedPreviewByIndex = HashMap<Int, Bitmap>()
        val decodedVideoDurationByIndex = HashMap<Int, Long>()
        if (decodeVisuals) {
            var decodedCount = 0
            for (idx in bundles.indices.reversed()) {
                if (decodedCount >= MAX_INLINE_CHAT_PREVIEWS) break
                val b = bundles[idx]
                val uri = extractMessageUri(b) ?: continue
                val mime = NotificationBitmapLoader.resolveAttachmentMime(context, b.getString("type")?.trim().orEmpty(), uri)
                if (mime.startsWith("image/") || mime == "image" || NotificationBitmapLoader.isGenericOrEmptyMime(mime)) {
                    val bmp = NotificationBitmapLoader.decodeSafeUriBitmap(context, uri, MAX_CHAT_PHOTO_PX, allowRgb565 = true)
                    if (bmp != null) {
                        decodedPreviewByIndex[idx] = bmp
                        decodedCount++
                        continue
                    }
                }
                if (mime.startsWith("video/") || mime == "video") {
                    val (thumb, durMs) = NotificationBitmapLoader.decodeVideoThumbnailAndDuration(context, uri, MAX_CHAT_PHOTO_PX)
                    if (durMs != null && durMs > 0L) decodedVideoDurationByIndex[idx] = durMs
                    if (thumb != null) {
                        decodedPreviewByIndex[idx] = thumb
                        decodedCount++
                    }
                }
            }
        }

        val explicitIsGroup = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)
        ) {
            extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        } else {
            null
        }

        val parsedRaw = ArrayList<Triple<NotificationMessageItem, Person?, String>>(bundles.size)
        val distinctNonSelfSenders = LinkedHashSet<String>()
        var latestSenderIcon: Icon? = null

        for ((idx, b) in bundles.withIndex()) {
            val text = b.getCharSequence("text")?.toString()?.trim().orEmpty()
            val rawMime = b.getString("type")?.trim().orEmpty()
            val uri = extractMessageUri(b)
            val mime = NotificationBitmapLoader.resolveAttachmentMime(context, rawMime, uri)
            val isImage = mime.startsWith("image/") || mime == "image"
            val isVideo = mime.startsWith("video/") || mime == "video"

            val msgPerson = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) b.parcelableCompat<Person>("sender_person") else null
            val rawSender = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) msgPerson?.name else null)
                ?.toString()?.trim()
                ?: b.getCharSequence("sender")?.toString()?.trim().orEmpty()

            val isFromSelf = (msgPerson == null && rawSender.isEmpty()) ||
                (selfPerson != null && msgPerson != null && isSamePerson(selfPerson, msgPerson)) ||
                (selfName.isNotEmpty() && rawSender.equals(selfName, ignoreCase = true))

            if (!isFromSelf) {
                if (rawSender.isNotEmpty()) distinctNonSelfSenders.add(rawSender.lowercase(Locale.ROOT))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    msgPerson?.icon?.let { latestSenderIcon = it }
                }
            }

            val previewBmp = decodedPreviewByIndex[idx]
            val attachLabel = when {
                isImage -> imageKindLabel(mime)
                isVideo -> {
                    val durMs = decodedVideoDurationByIndex[idx]
                        ?: if (resolveMediaDuration && previewBmp == null) uri?.let { NotificationBitmapLoader.extractMediaDurationMs(context, it) } else null
                    if (durMs != null && durMs > 0L) "Video (${DashboardDefaults.formatDurationMs(durMs)})" else "Video"
                }
                else -> formatCleanAttachmentLabel(context, mime, uri, resolveMediaDuration)
            }

            if (text.isEmpty() && attachLabel == null && previewBmp == null) continue

            parsedRaw.add(
                Triple(
                    NotificationMessageItem(
                        sender = if (isFromSelf) "You" else rawSender,
                        text = text,
                        timestampMillis = b.getLong("time", 0L).coerceAtLeast(0L),
                        isFromSelf = isFromSelf,
                        attachmentLabel = attachLabel,
                        attachmentPreviewBitmap = previewBmp
                    ),
                    msgPerson,
                    rawSender
                )
            )
        }

        val isGroup = explicitIsGroup ?: (
            distinctNonSelfSenders.size > 1 ||
                (convTitle.isNotEmpty() && distinctNonSelfSenders.any { !it.equals(convTitle, ignoreCase = true) })
            )

        val senderAvatarCache = HashMap<String, Bitmap?>()
        val messages = parsedRaw.map { (msg, person, rawSender) ->
            if (!decodeVisuals || !isGroup || msg.isFromSelf || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                msg
            } else {
                val icon = person?.icon
                if (icon == null) {
                    msg
                } else {
                    val cacheKey = person.key?.takeIf { it.isNotBlank() }
                        ?: person.uri?.takeIf { it.isNotBlank() }
                        ?: rawSender.lowercase(Locale.ROOT)
                    val avatarBmp = if (cacheKey.isNotEmpty()) {
                        senderAvatarCache.getOrPut(cacheKey) {
                            NotificationBitmapLoader.loadCircularAvatarBitmap(context, icon, sourcePkg, MAX_SENDER_AVATAR_PX)
                        }
                    } else {
                        NotificationBitmapLoader.loadCircularAvatarBitmap(context, icon, sourcePkg, MAX_SENDER_AVATAR_PX)
                    }
                    if (avatarBmp != null) msg.copy(senderAvatarBitmap = avatarBmp) else msg
                }
            }
        }

        return ParsedConversation(
            messages = messages,
            isGroup = isGroup,
            conversationTitle = convTitle,
            hasMediaAttachment = hasMediaAttachment,
            latestSenderIcon = latestSenderIcon,
            totalMessageCount = totalRawCount.coerceAtLeast(messages.size)
        )
    }

    private fun formatCleanAttachmentLabel(
        context: Context,
        mime: String,
        uri: Uri?,
        resolveMediaDuration: Boolean
    ): String? {
        if (mime.isEmpty() && uri == null) return null
        return when {
            mime.startsWith("image/") -> imageKindLabel(mime)
            mime.startsWith("video/") -> {
                val dur = if (resolveMediaDuration) uri?.let { NotificationBitmapLoader.extractMediaDurationMs(context, it) } else null
                if (dur != null) "Video (${DashboardDefaults.formatDurationMs(dur)})" else "Video"
            }
            mime.startsWith("audio/") -> {
                val dur = if (resolveMediaDuration) uri?.let { NotificationBitmapLoader.extractMediaDurationMs(context, it) } else null
                if (dur != null) "Audio (${DashboardDefaults.formatDurationMs(dur)})" else "Audio"
            }
            else -> {
                val (fileName, fileSize) = uri?.let { queryOpenableMetadata(context, it) } ?: (null to null)
                if (fileName != null) {
                    val sizeTag = fileSize?.let { " (${Formatter.formatShortFileSize(context, it)})" }.orEmpty()
                    "${fileName.take(32)}$sizeTag"
                } else {
                    when {
                        mime == "application/pdf" -> "PDF"
                        mime.contains("vcard") -> "Contact"
                        mime.contains("zip") || mime.contains("rar") || mime.contains("7z") || mime.contains("tar") || mime.contains("gzip") -> "Archive"
                        mime.contains("sheet") || mime.contains("excel") || mime.contains("csv") -> "Spreadsheet"
                        mime.contains("presentation") || mime.contains("powerpoint") -> "Presentation"
                        mime.contains("word") || mime.contains("document") || mime.startsWith("text/") -> "Document"
                        else -> "Attachment"
                    }
                }
            }
        }
    }

    private fun queryOpenableMetadata(context: Context, uri: Uri): Pair<String?, Long?> = runCatching {
        val projection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null to null
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() } else null
            val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx).takeIf { it > 0L } else null
            name to size
        } ?: (null to null)
    }.getOrDefault(null to null)

    fun extractNotificationProgress(
        context: Context,
        extras: Bundle?,
        sourcePkg: String = "",
        fallbackAccentColor: Int = 0xFF5B9BFF.toInt()
    ): NotificationProgressInfo? {
        if (extras == null) return null
        val isStyle = isProgressStyleNotification(extras)
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val styledByProgress = extras.getBoolean(EXTRA_STYLED_BY_PROGRESS, true)

        val segments = if (isStyle) {
            extras.parcelableArrayListCompat<Bundle>(EXTRA_PROGRESS_SEGMENTS)
                ?.mapNotNull { b ->
                    val len = b.getInt("length", 0)
                    if (len <= 0) null else {
                        val rawColor = b.getInt("color", Color.TRANSPARENT)
                        NotificationProgressSegment(
                            length = len,
                            colorArgb = rawColor.takeIf { Color.alpha(it) > 0 }
                        )
                    }
                }
                .orEmpty()
        } else {
            emptyList()
        }

        val points = if (isStyle) {
            extras.parcelableArrayListCompat<Bundle>(EXTRA_PROGRESS_POINTS)
                ?.mapNotNull { b ->
                    val pos = b.getInt("position", -1)
                    if (pos < 0) null else {
                        val rawColor = b.getInt("color", Color.TRANSPARENT)
                        NotificationProgressPoint(
                            position = pos,
                            colorArgb = rawColor.takeIf { Color.alpha(it) > 0 }
                        )
                    }
                }
                .orEmpty()
        } else {
            emptyList()
        }

        if (indeterminate) {
            return NotificationProgressInfo(
                progress = 0,
                max = 100,
                indeterminate = true,
                isProgressStyle = isStyle,
                styledByProgress = styledByProgress,
                segments = segments,
                points = points
            )
        }

        val segTotal = segments.sumOf { it.length }
        val maxVal = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0).let {
            if (it > 0) it else segTotal
        }
        val progVal = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        if (maxVal <= 0 || progVal < 0) return null
        val clampedProg = progVal.coerceIn(0, maxVal)

        val startIconBmp = if (isStyle) {
            extras.parcelableCompat<Icon>(EXTRA_PROGRESS_START_ICON)
                ?.let { NotificationBitmapLoader.loadIconBitmapScaled(context, it, sourcePkg, MAX_PROGRESS_ICON_PX) }
        } else null
        val endIconBmp = if (isStyle) {
            extras.parcelableCompat<Icon>(EXTRA_PROGRESS_END_ICON)
                ?.let { NotificationBitmapLoader.loadIconBitmapScaled(context, it, sourcePkg, MAX_PROGRESS_ICON_PX) }
        } else null
        val trackerIconBmp = if (isStyle) {
            extras.parcelableCompat<Icon>(EXTRA_PROGRESS_TRACKER_ICON)
                ?.let { NotificationBitmapLoader.loadIconBitmapScaled(context, it, sourcePkg, MAX_PROGRESS_ICON_PX) }
        } else null

        val renderedBar = try {
            if (isStyle && (segments.isNotEmpty() || points.isNotEmpty() || startIconBmp != null || endIconBmp != null || trackerIconBmp != null)) {
                NotificationBitmapLoader.renderProgressStyleBarBitmap(
                    progress = clampedProg,
                    max = maxVal,
                    styledByProgress = styledByProgress,
                    segments = segments,
                    points = points,
                    startIcon = startIconBmp,
                    endIcon = endIconBmp,
                    trackerIcon = trackerIconBmp,
                    fallbackColor = fallbackAccentColor
                )
            } else {
                null
            }
        } finally {
            startIconBmp?.let { if (!it.isRecycled) it.recycle() }
            endIconBmp?.let { if (!it.isRecycled) it.recycle() }
            trackerIconBmp?.let { if (!it.isRecycled) it.recycle() }
        }

        return NotificationProgressInfo(
            progress = clampedProg,
            max = maxVal,
            indeterminate = false,
            isProgressStyle = isStyle,
            styledByProgress = styledByProgress,
            segments = segments,
            points = points,
            renderedBarBitmap = renderedBar
        )
    }

    fun extractChronometerInfo(notification: Notification, extras: Bundle?): NotificationChronometerInfo? {
        if (extras == null || !extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) return null
        val baseWhen = notification.`when`
        if (baseWhen <= 0L) return null
        return NotificationChronometerInfo(
            baseWhenMillis = baseWhen,
            isCountDown = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)
        )
    }

    fun extractCallInfo(notification: Notification, extras: Bundle?): Pair<NotificationCallInfo?, Icon?> {
        if (extras == null) return null to null
        val isCall = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty().contains("CallStyle", ignoreCase = true) ||
            notification.category == Notification.CATEGORY_CALL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val answer = extras.parcelableCompat<PendingIntent>(Notification.EXTRA_ANSWER_INTENT)
            val decline = extras.parcelableCompat<PendingIntent>(Notification.EXTRA_DECLINE_INTENT)
            val hangUp = extras.parcelableCompat<PendingIntent>(Notification.EXTRA_HANG_UP_INTENT)
            val person = extras.parcelableCompat<Person>(Notification.EXTRA_CALL_PERSON)
            if (isCall || answer != null || decline != null || hangUp != null) {
                val verificationText = extras.getCharSequence(EXTRA_VERIFICATION_TEXT)
                    ?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                val answerColor = if (extras.containsKey(EXTRA_ANSWER_COLOR)) {
                    extras.getInt(EXTRA_ANSWER_COLOR, Color.TRANSPARENT).takeIf { Color.alpha(it) > 0 }
                } else null
                val declineColor = if (extras.containsKey(EXTRA_DECLINE_COLOR)) {
                    extras.getInt(EXTRA_DECLINE_COLOR, Color.TRANSPARENT).takeIf { Color.alpha(it) > 0 }
                } else null
                return NotificationCallInfo(
                    isVideo = extras.getBoolean(Notification.EXTRA_CALL_IS_VIDEO, false),
                    callerName = person?.name?.toString()?.trim()?.takeIf { it.isNotEmpty() },
                    answerIntent = answer,
                    declineIntent = decline,
                    hangUpIntent = hangUp,
                    verificationText = verificationText,
                    answerColorArgb = answerColor,
                    declineColorArgb = declineColor
                ) to person?.icon
            }
        } else if (isCall) {
            return NotificationCallInfo() to null
        }
        return null to null
    }

    fun extractLargeIconBitmap(
        context: Context,
        notif: Notification,
        callPersonIcon: Icon?,
        sourcePkg: String,
        mediaMetadata: MediaMetadata?,
        senderPersonIcon: Icon? = null,
        hasBigPicture: Boolean = false
    ): Bitmap? {
        val extras = notif.extras
        if (hasBigPicture && extras != null && extras.containsKey(EXTRA_LARGE_ICON_BIG)) {
            extras.parcelableCompat<Icon>(EXTRA_LARGE_ICON_BIG)?.let { icon ->
                NotificationBitmapLoader.loadIconBitmapScaled(context, icon, sourcePkg, MAX_LARGE_ICON_PX)?.let { return it }
            }
            extras.parcelableCompat<Bitmap>(EXTRA_LARGE_ICON_BIG)?.takeIf { !it.isRecycled }?.let { bmp ->
                NotificationBitmapLoader.scaleBitmapPreservingAspect(bmp, MAX_LARGE_ICON_PX)?.let { return it }
            }
            return null
        }
        callPersonIcon?.let { NotificationBitmapLoader.loadIconBitmapScaled(context, it, sourcePkg, MAX_LARGE_ICON_PX)?.let { bmp -> return bmp } }
        notif.getLargeIcon()?.let { NotificationBitmapLoader.loadIconBitmapScaled(context, it, sourcePkg, MAX_LARGE_ICON_PX)?.let { bmp -> return bmp } }
        senderPersonIcon?.let { NotificationBitmapLoader.loadIconBitmapScaled(context, it, sourcePkg, MAX_LARGE_ICON_PX)?.let { bmp -> return bmp } }
        mediaMetadata?.let { mm ->
            val art = mm.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: mm.getBitmap(MediaMetadata.METADATA_KEY_ART)
            if (art != null && !art.isRecycled) return NotificationBitmapLoader.scaleBitmapPreservingAspect(art, MAX_LARGE_ICON_PX)
        }
        return null
    }

    fun extractBigPictureBitmap(context: Context, extras: Bundle?, sourcePkg: String): Bitmap? {
        if (extras == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            extras.parcelableCompat<Icon>(Notification.EXTRA_PICTURE_ICON)?.let {
                NotificationBitmapLoader.loadIconBitmapScaled(context, it, sourcePkg, MAX_BIG_PICTURE_PX, allowRgb565 = true)?.let { bmp -> return bmp }
            }
        }
        extras.parcelableCompat<Bitmap>(Notification.EXTRA_PICTURE)?.takeIf { !it.isRecycled }?.let {
            return NotificationBitmapLoader.scaleBitmapPreservingAspect(it, MAX_BIG_PICTURE_PX, allowRgb565 = true)
        }
        extras.parcelableCompat<Icon>(Notification.EXTRA_PICTURE)?.let {
            return NotificationBitmapLoader.loadIconBitmapScaled(context, it, sourcePkg, MAX_BIG_PICTURE_PX, allowRgb565 = true)
        }
        extras.parcelableCompat<Uri>(Notification.EXTRA_PICTURE)?.let {
            return NotificationBitmapLoader.decodeSafeUriBitmap(context, it, MAX_BIG_PICTURE_PX, allowRgb565 = true)
        }
        extras.getString(Notification.EXTRA_PICTURE)?.trim()?.takeIf { it.isNotEmpty() }?.let { rawStr ->
            runCatching { Uri.parse(rawStr) }.getOrNull()?.let { uri ->
                return NotificationBitmapLoader.decodeSafeUriBitmap(context, uri, MAX_BIG_PICTURE_PX, allowRgb565 = true)
            }
        }
        return null
    }

    fun extractActions(
        context: Context,
        notif: Notification,
        sourcePkg: String,
        isMedia: Boolean,
        loadActionIcons: Boolean = true,
        extraActions: List<Notification.Action> = emptyList()
    ): List<NotificationActionItem> {
        val baseRaw = notif.actions?.toList().orEmpty()
        val orderedRaw = if (isMedia && baseRaw.size > 6) {
            val compactIndices = notif.extras?.getIntArray(EXTRA_COMPACT_ACTIONS)?.filter { it in baseRaw.indices }.orEmpty()
            if (compactIndices.isNotEmpty()) {
                val kept = LinkedHashSet<Int>(compactIndices)
                for (i in baseRaw.indices) {
                    if (kept.size >= 6) break
                    kept.add(i)
                }
                kept.sorted().map { baseRaw[it] }
            } else {
                baseRaw
            }
        } else {
            baseRaw
        }
        val combined = if (extraActions.isEmpty()) orderedRaw else {
            val existingTitles = orderedRaw.mapNotNullTo(HashSet()) { it.title?.toString()?.trim()?.lowercase(Locale.ROOT) }
            orderedRaw + extraActions.filter { sa ->
                val t = sa.title?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                t.isEmpty() || existingTitles.add(t)
            }
        }
        if (combined.isEmpty()) return emptyList()

        val maxDimPx = if (isMedia) MAX_MEDIA_ACTION_ICON_PX else MAX_ACTION_ICON_PX
        val result = ArrayList<NotificationActionItem>(min(combined.size, 6))
        for (act in combined) {
            if (result.size >= 6) break
            val pi = act.actionIntent ?: continue
            val title = act.title?.toString()?.trim().orEmpty()
            val remoteInputs = act.remoteInputs?.toList().orEmpty()
            var iconBmp: Bitmap? = null
            var isMonochrome = true
            if (loadActionIcons) {
                val decoded = act.getIcon()?.let { NotificationBitmapLoader.loadActionIconBitmap(context, it, sourcePkg, maxDimPx) }
                if (decoded != null) {
                    val analysis = NotificationBitmapLoader.inspectActionIconBitmap(decoded)
                    if (analysis.hasVisiblePixels) {
                        iconBmp = decoded
                        isMonochrome = analysis.isMonochrome
                    } else if (!decoded.isRecycled) {
                        decoded.recycle()
                    }
                }
            }
            if (title.isEmpty() && remoteInputs.isEmpty() && iconBmp == null) continue
            result.add(
                NotificationActionItem(
                    title = title.ifEmpty { if (remoteInputs.isNotEmpty()) "Reply" else "" },
                    actionIntent = pi,
                    remoteInputs = remoteInputs,
                    replyPlaceholder = remoteInputs.firstOrNull()?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() },
                    iconBitmap = iconBmp,
                    iconIsMonochrome = isMonochrome
                )
            )
        }
        return result
    }

    private fun isSamePerson(a: Person, b: Person): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val kA = a.key?.trim().orEmpty()
        val kB = b.key?.trim().orEmpty()
        if (kA.isNotEmpty() && kB.isNotEmpty()) return kA == kB
        val uA = a.uri?.trim().orEmpty()
        val uB = b.uri?.trim().orEmpty()
        if (uA.isNotEmpty() && uB.isNotEmpty()) return uA == uB
        val nA = a.name?.toString()?.trim().orEmpty()
        return nA.isNotEmpty() && nA.equals(b.name?.toString()?.trim().orEmpty(), ignoreCase = true)
    }
}
