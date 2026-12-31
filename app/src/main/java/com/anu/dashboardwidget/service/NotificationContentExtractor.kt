package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.ContentResolver
import android.content.Context
import android.view.ContextThemeWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.MediaMetadataRetriever
import android.media.session.MediaSession
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.provider.OpenableColumns
import android.service.notification.StatusBarNotification
import android.text.format.Formatter
import android.util.Size
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.NotificationActionItem
import com.anu.dashboardwidget.model.NotificationCallInfo
import com.anu.dashboardwidget.model.NotificationChronometerInfo
import com.anu.dashboardwidget.model.NotificationMessageItem
import com.anu.dashboardwidget.model.NotificationProgressInfo
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal data class ParsedConversation(
    val messages: List<NotificationMessageItem>,
    val isGroup: Boolean,
    val conversationTitle: String,
    val latestPhotoBitmap: Bitmap? = null,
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

internal object NotificationContentExtractor {
    private const val MAX_PARSED_MESSAGES = 12
    private const val MAX_LARGE_ICON_PX = 96
    private const val MAX_BIG_PICTURE_PX = 400
    private const val MAX_CHAT_PHOTO_PX = 320
    private const val MAX_SENDER_AVATAR_PX = 48
    private const val MAX_INLINE_CHAT_PREVIEWS = 3
    private const val MAX_ACTION_ICON_PX = 56
    private const val MAX_MEDIA_ACTION_ICON_PX = 64
    private const val MAX_URI_IMAGE_BYTES = 4 * 1024 * 1024

    private val BLOCKED_URI_AUTHORITIES = setOf(
        "com.android.contacts",
        "contacts",
        "com.android.calendar",
        "calendar",
        "settings",
        "com.android.settings",
        "call_log",
        "telephony",
        "sms",
        "mms",
        "mms-sms",
        "user_dictionary",
        "com.android.voicemail"
    )

    fun isGroupSummary(sbn: StatusBarNotification): Boolean =
        (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0

    fun isOngoingNotification(sbn: StatusBarNotification): Boolean =
        sbn.isOngoing || (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0

    fun isMediaNotification(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        val extras = n.extras
        val template = extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        return (extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) ||
            n.category == Notification.CATEGORY_TRANSPORT ||
            template.contains("MediaStyle", ignoreCase = true)
    }

    fun isProgressNotification(notif: Notification, extras: Bundle?, isMedia: Boolean): Boolean {
        if (isMedia) return false
        if (notif.category == Notification.CATEGORY_PROGRESS) return true
        if (extras == null) return false
        if (extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)) return true
        if (extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0) return true
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        return template.contains("ProgressStyle", ignoreCase = true)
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

    /**
     * Returns only the newest incoming (non-self) message text for Rules and OTP extraction,
     * preventing older messages sitting in EXTRA_MESSAGES from re-triggering rules.
     */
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

    private fun isGenericOrEmptyMime(mime: String): Boolean =
        mime.isEmpty() || mime == "*/*" || mime == "application/octet-stream"

    fun extractMessagingConversation(
        context: Context,
        extras: Bundle?,
        sourcePkg: String = "",
        decodeVisuals: Boolean = true,
        resolveMediaDuration: Boolean = decodeVisuals
    ): ParsedConversation {
        if (extras == null) return ParsedConversation(emptyList(), false, "")
        val raw = extras.parcelableArrayCompat(Notification.EXTRA_MESSAGES)?.takeIf { it.isNotEmpty() }
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) extras.parcelableArrayCompat(Notification.EXTRA_HISTORIC_MESSAGES) else null
        if (raw.isNullOrEmpty()) return ParsedConversation(emptyList(), false, "")

        val selfPerson = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) extras.parcelableCompat<Person>(Notification.EXTRA_MESSAGING_PERSON) else null
        val selfName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            selfPerson?.name?.toString()?.trim().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME)?.toString()?.trim().orEmpty()
        }

        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val allBundles = raw.mapNotNull { it as? Bundle }
        val totalRawCount = allBundles.size
        val bundles = allBundles.takeLast(MAX_PARSED_MESSAGES)
        val hasMediaAttachment = bundles.any { b ->
            extractMessageUri(b) != null || !b.getString("type").isNullOrBlank()
        }

        // First pass: decode inline visual previews for up to the latest MAX_INLINE_CHAT_PREVIEWS attachments
        val decodedPreviewByIndex = HashMap<Int, Bitmap>()
        val decodedVideoDurationByIndex = HashMap<Int, Long>()
        if (decodeVisuals) {
            var decodedCount = 0
            for (idx in bundles.indices.reversed()) {
                if (decodedCount >= MAX_INLINE_CHAT_PREVIEWS) break
                val b = bundles[idx]
                val uri = extractMessageUri(b) ?: continue
                val mime = resolveAttachmentMime(context, b.getString("type")?.trim().orEmpty(), uri)
                if (mime.startsWith("image/") || mime == "image" || isGenericOrEmptyMime(mime)) {
                    val bmp = decodeSafeUriBitmap(context, uri, MAX_CHAT_PHOTO_PX, allowRgb565 = true)
                    if (bmp != null) {
                        decodedPreviewByIndex[idx] = bmp
                        decodedCount++
                        continue
                    }
                }
                if (mime.startsWith("video/") || mime == "video") {
                    val (thumb, durMs) = decodeVideoThumbnailAndDuration(context, uri, MAX_CHAT_PHOTO_PX)
                    if (durMs != null && durMs > 0L) decodedVideoDurationByIndex[idx] = durMs
                    if (thumb != null) {
                        decodedPreviewByIndex[idx] = thumb
                        decodedCount++
                    }
                }
            }
        }

        // Determine group status (matches anu-launcher: explicit extra, or >1 distinct incoming sender)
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
            val mime = resolveAttachmentMime(context, rawMime, uri)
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
                        ?: if (resolveMediaDuration && previewBmp == null) uri?.let { extractMediaDurationMs(context, it) } else null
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

        // Hydrate circular group sender avatars (reusing Bitmap instance per sender so IPC budget counts once)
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
                            loadCircularAvatarBitmap(context, icon, sourcePkg, MAX_SENDER_AVATAR_PX)
                        }
                    } else {
                        loadCircularAvatarBitmap(context, icon, sourcePkg, MAX_SENDER_AVATAR_PX)
                    }
                    if (avatarBmp != null) msg.copy(senderAvatarBitmap = avatarBmp) else msg
                }
            }
        }

        return ParsedConversation(
            messages = messages,
            isGroup = isGroup,
            conversationTitle = convTitle,
            latestPhotoBitmap = null,
            hasMediaAttachment = hasMediaAttachment,
            latestSenderIcon = latestSenderIcon,
            totalMessageCount = totalRawCount.coerceAtLeast(messages.size)
        )
    }

    private fun loadCircularAvatarBitmap(
        context: Context,
        icon: Icon,
        sourcePkg: String,
        sizePx: Int
    ): Bitmap? {
        val raw = loadIconBitmapScaled(context, icon, sourcePkg, sizePx, allowRgb565 = false) ?: return null
        val circular = cropToCircleBitmap(raw, sizePx)
        if (circular !== raw && !raw.isRecycled) raw.recycle()
        return circular
    }

    private fun cropToCircleBitmap(src: Bitmap, sizePx: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return src
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = max(sizePx.toFloat() / w.toFloat(), sizePx.toFloat() / h.toFloat())
        val dx = (sizePx - w * scale) * 0.5f
        val dy = (sizePx - h * scale) * 0.5f
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
        }
        shader.setLocalMatrix(matrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = true
            this.shader = shader
        }
        val r = sizePx * 0.5f
        canvas.drawCircle(r, r, r, paint)
        return out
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
                val dur = if (resolveMediaDuration) uri?.let { extractMediaDurationMs(context, it) } else null
                if (dur != null) "Video (${DashboardDefaults.formatDurationMs(dur)})" else "Video"
            }
            mime.startsWith("audio/") -> {
                val dur = if (resolveMediaDuration) uri?.let { extractMediaDurationMs(context, it) } else null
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

    fun extractNotificationProgress(extras: Bundle?): NotificationProgressInfo? {
        if (extras == null) return null
        if (extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)) {
            return NotificationProgressInfo(progress = 0, max = 100, indeterminate = true)
        }
        val maxVal = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progVal = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        return if (maxVal > 0 && progVal >= 0) {
            NotificationProgressInfo(progress = progVal.coerceIn(0, maxVal), max = maxVal, indeterminate = false)
        } else {
            null
        }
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
                return NotificationCallInfo(
                    isVideo = extras.getBoolean(Notification.EXTRA_CALL_IS_VIDEO, false),
                    callerName = person?.name?.toString()?.trim()?.takeIf { it.isNotEmpty() },
                    answerIntent = answer,
                    declineIntent = decline,
                    hangUpIntent = hangUp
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
        senderPersonIcon: Icon? = null
    ): Bitmap? {
        callPersonIcon?.let { loadIconBitmapScaled(context, it, sourcePkg, MAX_LARGE_ICON_PX)?.let { bmp -> return bmp } }
        notif.getLargeIcon()?.let { loadIconBitmapScaled(context, it, sourcePkg, MAX_LARGE_ICON_PX)?.let { bmp -> return bmp } }
        senderPersonIcon?.let { loadIconBitmapScaled(context, it, sourcePkg, MAX_LARGE_ICON_PX)?.let { bmp -> return bmp } }
        mediaMetadata?.let { mm ->
            val art = mm.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: mm.getBitmap(MediaMetadata.METADATA_KEY_ART)
            if (art != null && !art.isRecycled) return scaleBitmapPreservingAspect(art, MAX_LARGE_ICON_PX)
        }
        return null
    }

    fun extractBigPictureBitmap(context: Context, extras: Bundle?, sourcePkg: String): Bitmap? {
        if (extras == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            extras.parcelableCompat<Icon>(Notification.EXTRA_PICTURE_ICON)?.let {
                loadIconBitmapScaled(context, it, sourcePkg, MAX_BIG_PICTURE_PX, allowRgb565 = true)?.let { bmp -> return bmp }
            }
        }
        extras.parcelableCompat<Bitmap>(Notification.EXTRA_PICTURE)?.takeIf { !it.isRecycled }?.let {
            return scaleBitmapPreservingAspect(it, MAX_BIG_PICTURE_PX, allowRgb565 = true)
        }
        extras.parcelableCompat<Icon>(Notification.EXTRA_PICTURE)?.let {
            return loadIconBitmapScaled(context, it, sourcePkg, MAX_BIG_PICTURE_PX, allowRgb565 = true)
        }
        extras.parcelableCompat<Uri>(Notification.EXTRA_PICTURE)?.let {
            return decodeSafeUriBitmap(context, it, MAX_BIG_PICTURE_PX, allowRgb565 = true)
        }
        extras.getString(Notification.EXTRA_PICTURE)?.trim()?.takeIf { it.isNotEmpty() }?.let { rawStr ->
            runCatching { Uri.parse(rawStr) }.getOrNull()?.let { uri ->
                return decodeSafeUriBitmap(context, uri, MAX_BIG_PICTURE_PX, allowRgb565 = true)
            }
        }
        return null
    }

    fun extractActions(
        context: Context,
        notif: Notification,
        sourcePkg: String,
        isMedia: Boolean,
        loadActionIcons: Boolean = true
    ): List<NotificationActionItem> {
        val raw = notif.actions ?: return emptyList()
        val maxDimPx = if (isMedia) MAX_MEDIA_ACTION_ICON_PX else MAX_ACTION_ICON_PX
        val result = ArrayList<NotificationActionItem>(min(raw.size, 6))
        for (act in raw) {
            if (result.size >= 6) break
            val pi = act.actionIntent ?: continue
            val title = act.title?.toString()?.trim().orEmpty()
            val remoteInputs = act.remoteInputs?.toList().orEmpty()
            var iconBmp: Bitmap? = null
            var isMonochrome = true
            if (loadActionIcons) {
                val decoded = act.getIcon()?.let { loadActionIconBitmap(context, it, sourcePkg, maxDimPx) }
                if (decoded != null) {
                    val analysis = inspectActionIconBitmap(decoded)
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

    private data class ActionIconAnalysis(
        val hasVisiblePixels: Boolean,
        val isMonochrome: Boolean
    )

    private fun inspectActionIconBitmap(bitmap: Bitmap): ActionIconAnalysis {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 4 || h < 4 || bitmap.isRecycled) return ActionIconAnalysis(false, false)
        val total = w * h
        val pixels = IntArray(total)
        try {
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return ActionIconAnalysis(false, false)
        }

        var visibleCount = 0
        var coloredCount = 0
        var opaqueCount = 0
        val lumBins = IntArray(16)
        val hsv = FloatArray(3)

        for (px in pixels) {
            val a = Color.alpha(px)
            if (a < 24) continue
            visibleCount++

            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)

            if (a >= 64) {
                val cMax = max(r, max(g, b))
                val cMin = min(r, min(g, b))
                if (cMax - cMin >= 36) {
                    Color.RGBToHSV(r, g, b, hsv)
                    if (hsv[1] >= 0.24f && hsv[2] >= 0.14f) {
                        coloredCount++
                    }
                }
            }

            if (a >= 200) {
                opaqueCount++
                val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val bin = (lum * 16f).toInt().coerceIn(0, 15)
                lumBins[bin]++
            }
        }

        if (visibleCount < (total / 256).coerceAtLeast(3)) {
            return ActionIconAnalysis(false, false)
        }

        // Preserve any icon with intentional color (single-hue brand/semantic colors or multi-color) untinted.
        val hasColor = coloredCount >= (visibleCount * 0.08f).toInt().coerceAtLeast(3)
        if (hasColor) {
            return ActionIconAnalysis(hasVisiblePixels = true, isMonochrome = false)
        }

        // Also preserve two-tone / shaded grayscale icons (e.g., white glyph inside a dark circle)
        // so SRC_ATOP tinting does not flatten them into a solid blob.
        var isFlatSingleShade = true
        if (opaqueCount >= 8) {
            val trim = (opaqueCount * 0.02f).toInt().coerceAtLeast(1)
            var acc = 0
            var loBin = 0
            for (bIdx in 0..15) {
                acc += lumBins[bIdx]
                if (acc >= trim) {
                    loBin = bIdx
                    break
                }
            }
            acc = 0
            var hiBin = 15
            for (bIdx in 15 downTo 0) {
                acc += lumBins[bIdx]
                if (acc >= trim) {
                    hiBin = bIdx
                    break
                }
            }
            isFlatSingleShade = (hiBin - loBin) <= 3
        }

        return ActionIconAnalysis(hasVisiblePixels = true, isMonochrome = isFlatSingleShade)
    }

    fun drawableToSquareBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bmp
    }

    fun extractDominantColorFromBitmap(bitmap: Bitmap): Int? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null

        val pixels = IntArray(w * h)
        try {
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return null
        }

        val bucketCount = 24
        val bucketWeight = FloatArray(bucketCount)
        val bucketR = FloatArray(bucketCount)
        val bucketG = FloatArray(bucketCount)
        val bucketB = FloatArray(bucketCount)
        var fallbackCount = 0
        var fallbackR = 0L
        var fallbackG = 0L
        var fallbackB = 0L

        val hsv = FloatArray(3)
        val step = if (pixels.size > 4096) 2 else 1
        var i = 0
        while (i < pixels.size) {
            val px = pixels[i]
            i += step
            if (Color.alpha(px) < 128) continue

            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)
            Color.RGBToHSV(r, g, b, hsv)
            val sat = hsv[1]
            val value = hsv[2]

            if (sat >= 0.22f && value in 0.14f..0.96f) {
                val bucket = ((hsv[0] / 360f) * bucketCount).toInt().coerceIn(0, bucketCount - 1)
                val weight = (sat * sat) * (1f - abs(value - 0.58f) * 0.7f)
                bucketWeight[bucket] += weight
                bucketR[bucket] += r * weight
                bucketG[bucket] += g * weight
                bucketB[bucket] += b * weight
            } else if (value in 0.12f..0.90f) {
                fallbackCount++
                fallbackR += r
                fallbackG += g
                fallbackB += b
            }
        }

        var bestBucket = -1
        var bestWeight = 0f
        for (bIdx in 0 until bucketCount) {
            if (bucketWeight[bIdx] > bestWeight) {
                bestWeight = bucketWeight[bIdx]
                bestBucket = bIdx
            }
        }
        if (bestBucket >= 0 && bestWeight > 0.05f) {
            return Color.rgb(
                (bucketR[bestBucket] / bestWeight).toInt().coerceIn(0, 255),
                (bucketG[bestBucket] / bestWeight).toInt().coerceIn(0, 255),
                (bucketB[bestBucket] / bestWeight).toInt().coerceIn(0, 255)
            )
        }
        if (fallbackCount > 0) {
            return Color.rgb(
                (fallbackR / fallbackCount).toInt().coerceIn(0, 255),
                (fallbackG / fallbackCount).toInt().coerceIn(0, 255),
                (fallbackB / fallbackCount).toInt().coerceIn(0, 255)
            )
        }
        return null
    }

    private fun resolveAttachmentMime(context: Context, mime: String, uri: Uri?): String {
        val clean = mime.lowercase(Locale.ROOT)
        if (clean.isNotEmpty() && !isGenericOrEmptyMime(clean)) return clean
        if (uri != null) {
            val resolved = runCatching { context.contentResolver.getType(uri) }
                .getOrNull().orEmpty().lowercase(Locale.ROOT)
            if (resolved.isNotEmpty() && !isGenericOrEmptyMime(resolved)) return resolved
            inferMimeFromUriPath(uri)?.let { return it }
        }
        return clean
    }

    private fun inferMimeFromUriPath(uri: Uri): String? {
        val path = (uri.lastPathSegment ?: uri.path)?.lowercase(Locale.ROOT) ?: return null
        val ext = path.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it != path } ?: return null
        return when (ext) {
            "jpg", "jpeg", "jfif" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic", "heif" -> "image/heif"
            "avif" -> "image/avif"
            "bmp" -> "image/bmp"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "3gp" -> "video/3gpp"
            "mp3", "m4a", "aac", "ogg", "opus", "wav" -> "audio/$ext"
            "pdf" -> "application/pdf"
            else -> null
        }
    }

    private fun decodeVideoThumbnailAndDuration(
        context: Context,
        uri: Uri,
        maxDimPx: Int
    ): Pair<Bitmap?, Long?> {
        var durationMs: Long? = null
        var rawFrame: Bitmap? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.takeIf { it > 0L }
            rawFrame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxDimPx,
                    maxDimPx
                ) ?: retriever.getFrameAtTime(-1L)
            } else {
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(-1L)
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
        } finally {
            runQuietly { retriever.release() }
        }

        // Fallbacks when MediaMetadataRetriever fails on content:// video URIs or preview-image URIs
        if (rawFrame == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            rawFrame = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(maxDimPx, maxDimPx), null)
            }.getOrNull()
        }
        if (rawFrame == null) {
            rawFrame = decodeSafeUriBitmap(context, uri, maxDimPx, allowRgb565 = false)
        }
        val frame = rawFrame ?: return null to durationMs

        val scaled = scaleBitmapPreservingAspect(frame, maxDimPx, allowRgb565 = false)
        if (scaled !== frame && !frame.isRecycled) frame.recycle()
        val badged = scaled?.let { drawPlayBadgeOverlay(it) }
        if (badged !== scaled && scaled != null && !scaled.isRecycled) scaled.recycle()
        val compact = badged?.let { optimizeBitmapConfig(it, allowRgb565 = true, recycleOriginal = true) }
        return compact to durationMs
    }

    private fun drawPlayBadgeOverlay(src: Bitmap): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true) ?: return src
        val canvas = Canvas(out)
        val cx = out.width * 0.5f
        val cy = out.height * 0.5f
        val r = (min(out.width, out.height) * 0.19f).coerceIn(14f, 34f)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xAA000000.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, r, bgPaint)

        val triPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val tri = Path().apply {
            moveTo(cx - r * 0.28f, cy - r * 0.42f)
            lineTo(cx + r * 0.48f, cy)
            lineTo(cx - r * 0.28f, cy + r * 0.42f)
            close()
        }
        canvas.drawPath(tri, triPaint)
        return out
    }

    private fun extractMediaDurationMs(context: Context, uri: Uri): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.takeIf { it > 0L }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            null
        } finally {
            runQuietly { retriever.release() }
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


    private fun loadActionIconBitmap(
        context: Context,
        icon: Icon,
        sourcePkg: String,
        maxDimPx: Int
    ): Bitmap? {
        // Match anu-launcher: for resource icons, prefer loading directly from the source package
        // (with themed fallback) before falling back to Icon.loadDrawable(context).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val type = runCatching { icon.type }.getOrDefault(-1)
            if (type == Icon.TYPE_RESOURCE) {
                val resId = runCatching { icon.resId }.getOrDefault(0)
                val resPkg = runCatching { icon.resPackage }.getOrNull().orEmpty().ifBlank { sourcePkg }
                if (resId != 0 && resPkg.isNotBlank()) {
                    loadPackageResourceDrawable(context, resPkg, resId)
                        ?.let { drawableToBitmapPreservingAspect(it, maxDimPx, allowRgb565 = false) }
                        ?.let { bmp ->
                            if (inspectActionIconBitmap(bmp).hasVisiblePixels) return bmp
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                }
            }
        }
        return loadIconBitmapScaled(context, icon, sourcePkg, maxDimPx, allowRgb565 = false)
    }

    private fun loadPackageResourceDrawable(context: Context, resPkg: String, resId: Int): Drawable? {
        runCatching {
            context.packageManager.getResourcesForApplication(resPkg)
                .getDrawable(resId, null)
        }.getOrNull()?.let { return it }

        return runCatching {
            val pkgCtx = context.createPackageContext(resPkg, 0)
            ContextThemeWrapper(pkgCtx, android.R.style.Theme_DeviceDefault).getDrawable(resId)
        }.getOrNull()
    }

    private fun loadIconBitmapScaled(
        context: Context,
        icon: Icon,
        sourcePkg: String,
        maxDimPx: Int,
        allowRgb565: Boolean = false
    ): Bitmap? {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { icon.type }.getOrDefault(-1)
        } else {
            -1
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            (type == Icon.TYPE_URI || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && type == Icon.TYPE_URI_ADAPTIVE_BITMAP))
        ) {
            runCatching { icon.uri }.getOrNull()?.let { uri ->
                decodeSafeUriBitmap(context, uri, maxDimPx, allowRgb565)?.let { return it }
            }
        }
        // Prefer icon.loadDrawable(context) first so any explicit Icon.setTint(...) set by the source app is preserved.
        runCatching {
            icon.loadDrawable(context)?.let { drawableToBitmapPreservingAspect(it, maxDimPx, allowRgb565) }
        }.getOrNull()?.let { return it }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && type == Icon.TYPE_RESOURCE) {
            val resId = runCatching { icon.resId }.getOrDefault(0)
            val resPkg = runCatching { icon.resPackage }.getOrNull().orEmpty().ifBlank { sourcePkg }
            if (resId != 0 && resPkg.isNotBlank()) {
                loadPackageResourceDrawable(context, resPkg, resId)
                    ?.let { drawableToBitmapPreservingAspect(it, maxDimPx, allowRgb565) }
                    ?.let { return it }
            }
        }
        return null
    }

    private fun readSafeUriBytesOnce(context: Context, uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > MAX_URI_IMAGE_BYTES) return@use null
                out.write(buf, 0, read)
            }
            out.toByteArray().takeIf { it.isNotEmpty() }
        }
    }.getOrNull()

    private fun decodeSafeUriBitmap(
        context: Context,
        uri: Uri,
        maxDimPx: Int,
        allowRgb565: Boolean = false
    ): Bitmap? {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != ContentResolver.SCHEME_CONTENT &&
            scheme != ContentResolver.SCHEME_ANDROID_RESOURCE &&
            scheme != ContentResolver.SCHEME_FILE
        ) {
            return null
        }
        if (scheme == ContentResolver.SCHEME_CONTENT) {
            val authority = uri.authority?.lowercase(Locale.ROOT).orEmpty()
            if (authority.isEmpty() || authority in BLOCKED_URI_AUTHORITIES) {
                return null
            }
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()?.lowercase(Locale.ROOT)
            if (mime != null &&
                !mime.startsWith("image/") &&
                !isGenericOrEmptyMime(mime) &&
                !mime.startsWith("video/")
            ) {
                return null
            }
        }

        // Tier 1 (matches anu-launcher): buffer openInputStream ONCE into memory, then decode with BitmapFactory
        val bytes = readSafeUriBytesOnce(context, uri)
        if (bytes != null) {
            val bfBitmap = runCatching {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
                val rawW = boundsOpts.outWidth
                val rawH = boundsOpts.outHeight
                if (rawW <= 0 || rawH <= 0) return@runCatching null

                var sample = 1
                while ((max(rawW, rawH) / (sample * 2)) >= maxDimPx) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                    ?: return@runCatching null
                val scaled = scaleBitmapPreservingAspect(decoded, maxDimPx, allowRgb565)
                if (scaled !== decoded && !decoded.isRecycled) decoded.recycle()
                scaled
            }.getOrNull()
            if (bfBitmap != null && !bfBitmap.isRecycled) return bfBitmap

            // Tier 2 (same buffered bytes, no second openInputStream): ImageDecoder for HEIF/AVIF/animated WebP
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val idBitmap = runCatching {
                    val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                    decodeWithImageDecoder(source, maxDimPx, allowRgb565)
                }.getOrNull()
                if (idBitmap != null && !idBitmap.isRecycled) return idBitmap
            }
        }

        // Tier 3 (only if openInputStream failed): ImageDecoder(ContentResolver, Uri) and loadThumbnail
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val crDecoded = runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                decodeWithImageDecoder(source, maxDimPx, allowRgb565)
            }.getOrNull()
            if (crDecoded != null && !crDecoded.isRecycled) return crDecoded
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && scheme == ContentResolver.SCHEME_CONTENT) {
            val thumb = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(maxDimPx, maxDimPx), null)
            }.getOrNull()
            if (thumb != null && !thumb.isRecycled) {
                val scaled = scaleBitmapPreservingAspect(thumb, maxDimPx, allowRgb565)
                if (scaled !== thumb && !thumb.isRecycled) thumb.recycle()
                if (scaled != null && !scaled.isRecycled) return scaled
            }
        }
        return null
    }

    private fun decodeWithImageDecoder(
        source: ImageDecoder.Source,
        maxDimPx: Int,
        allowRgb565: Boolean
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            if (w > 0 && h > 0) {
                val longest = max(w, h)
                if (longest > maxDimPx) {
                    val scale = maxDimPx.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        }
        return if (!decoded.isRecycled) {
            optimizeBitmapConfig(decoded, allowRgb565, recycleOriginal = true)
        } else {
            null
        }
    }

    private fun drawableToBitmapPreservingAspect(
        drawable: Drawable,
        maxDimPx: Int,
        allowRgb565: Boolean = false
    ): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return scaleBitmapPreservingAspect(drawable.bitmap, maxDimPx, allowRgb565)
        }
        val intrW = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxDimPx
        val intrH = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxDimPx
        val scale = (maxDimPx.toFloat() / max(intrW, intrH).toFloat()).coerceAtMost(1f)
        val outW = (intrW * scale).roundToInt().coerceAtLeast(1)
        val outH = (intrH * scale).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, outW, outH)
        drawable.draw(canvas)
        return optimizeBitmapConfig(bmp, allowRgb565, recycleOriginal = true)
    }

    private fun scaleBitmapPreservingAspect(
        src: Bitmap,
        maxDimPx: Int,
        allowRgb565: Boolean = false
    ): Bitmap? {
        val safeSrc = if (src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) ?: return null else src
        val w = safeSrc.width
        val h = safeSrc.height
        if (w <= 0 || h <= 0) return null
        val longest = max(w, h)
        if (longest <= maxDimPx) {
            val targetConfig = if (allowRgb565 && !safeSrc.hasAlpha()) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            val copied = if (safeSrc === src || safeSrc.config != targetConfig) {
                safeSrc.copy(targetConfig, false) ?: return null
            } else {
                safeSrc
            }
            if (safeSrc !== src && safeSrc !== copied && !safeSrc.isRecycled) safeSrc.recycle()
            return copied
        }
        val scale = maxDimPx.toFloat() / longest.toFloat()
        val scaled = Bitmap.createScaledBitmap(
            safeSrc,
            (w * scale).roundToInt().coerceAtLeast(1),
            (h * scale).roundToInt().coerceAtLeast(1),
            true
        )
        if (safeSrc !== src && safeSrc !== scaled && !safeSrc.isRecycled) safeSrc.recycle()
        return optimizeBitmapConfig(scaled, allowRgb565, recycleOriginal = scaled !== src)
    }

    private fun optimizeBitmapConfig(bmp: Bitmap, allowRgb565: Boolean, recycleOriginal: Boolean): Bitmap {
        if (!allowRgb565 || bmp.config == Bitmap.Config.RGB_565 || bmp.hasAlpha()) return bmp
        val compact = bmp.copy(Bitmap.Config.RGB_565, false) ?: return bmp
        if (recycleOriginal && compact !== bmp && !bmp.isRecycled) bmp.recycle()
        return compact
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
