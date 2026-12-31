package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.view.ContextThemeWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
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
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.NotificationActionItem
import com.anu.dashboardwidget.model.NotificationCallInfo
import com.anu.dashboardwidget.model.NotificationChronometerInfo
import com.anu.dashboardwidget.model.NotificationMessageItem
import com.anu.dashboardwidget.model.NotificationProgressInfo
import kotlinx.coroutines.CancellationException
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal data class LoadedActionIcon(
    val bitmap: Bitmap,
    val isMonochrome: Boolean
)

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
    private const val MAX_BIG_PICTURE_PX = 320
    private const val MAX_ACTION_ICON_PX = 56
    private const val MAX_MEDIA_ACTION_ICON_PX = 64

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
        return slice.joinToString("\n\n") { msg ->
            if (msg.sender.isNotBlank() &&
                (isGroupConversation || msg.isFromSelf || !msg.sender.equals(title, ignoreCase = true))
            ) {
                "${msg.sender}: ${msg.text}"
            } else {
                msg.text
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
        return latestIncoming.text.ifBlank { fallbackBody }
    }

    private fun imageKindLabel(mime: String): String = when {
        mime == "image/gif" -> "GIF"
        mime == "image/webp" -> "Sticker"
        else -> "Photo"
    }

    private fun collapseConsecutiveImageBursts(
        items: List<Pair<NotificationMessageItem, String?>>
    ): List<NotificationMessageItem> {
        if (items.size <= 1) return items.map { it.first }
        val result = ArrayList<NotificationMessageItem>(items.size)
        var i = 0
        while (i < items.size) {
            val (msg, burstKind) = items[i]
            if (burstKind == null) {
                result.add(msg)
                i++
                continue
            }
            var j = i + 1
            while (j < items.size &&
                items[j].second == burstKind &&
                items[j].first.isFromSelf == msg.isFromSelf &&
                items[j].first.sender.equals(msg.sender, ignoreCase = true)
            ) {
                j++
            }
            val count = j - i
            if (count > 1) {
                val summary = when (burstKind) {
                    "GIF" -> "🎞 $count GIFs"
                    "Sticker" -> "✨ $count stickers"
                    else -> "📷 $count photos"
                }
                result.add(items[j - 1].first.copy(text = summary))
            } else {
                result.add(msg)
            }
            i = j
        }
        return result
    }

    fun extractMessagingConversation(
        context: Context,
        extras: Bundle?,
        decodeLatestPhoto: Boolean = true,
        resolveMediaDuration: Boolean = decodeLatestPhoto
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
        val isGroup = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, convTitle.isNotEmpty())
        } else {
            convTitle.isNotEmpty()
        }

        val allBundles = raw.mapNotNull { it as? Bundle }
        val totalRawCount = allBundles.size
        val bundles = allBundles.takeLast(MAX_PARSED_MESSAGES)
        val hasMediaAttachment = bundles.any { b ->
            b.parcelableCompat<Uri>("uri") != null || !b.getString("type").isNullOrBlank()
        }

        // Decode the most recent visual attachment (photo or video thumbnail) so the widget displays it directly
        var decodedMediaBmp: Bitmap? = null
        var decodedMediaBundleIndex = -1
        var decodedMediaIsVideo = false
        var decodedVideoDurationMs: Long? = null
        if (decodeLatestPhoto) {
            for (idx in bundles.indices.reversed()) {
                val b = bundles[idx]
                val uri = b.parcelableCompat<Uri>("uri") ?: continue
                val mime = resolveAttachmentMime(context, b.getString("type")?.trim().orEmpty(), uri)
                if (mime.startsWith("image/")) {
                    val bmp = decodeSafeUriBitmap(context, uri, MAX_BIG_PICTURE_PX, allowRgb565 = true)
                    if (bmp != null) {
                        decodedMediaBmp = bmp
                        decodedMediaBundleIndex = idx
                        decodedMediaIsVideo = false
                        break
                    }
                } else if (mime.startsWith("video/")) {
                    val (thumb, durMs) = decodeVideoThumbnailAndDuration(context, uri, MAX_BIG_PICTURE_PX)
                    if (thumb != null) {
                        decodedMediaBmp = thumb
                        decodedMediaBundleIndex = idx
                        decodedMediaIsVideo = true
                        decodedVideoDurationMs = durMs
                        break
                    }
                }
            }
        }

        var latestSenderIcon: Icon? = null
        val taggedMessages = ArrayList<Pair<NotificationMessageItem, String?>>(bundles.size)
        for ((idx, b) in bundles.withIndex()) {
            val text = b.getCharSequence("text")?.toString()?.trim().orEmpty()
            val rawMime = b.getString("type")?.trim().orEmpty()
            val uri = b.parcelableCompat<Uri>("uri")
            val mime = resolveAttachmentMime(context, rawMime, uri)
            val isImage = mime.startsWith("image/")

            val msgPerson = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) b.parcelableCompat<Person>("sender_person") else null
            val rawSender = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) msgPerson?.name else null)
                ?.toString()?.trim()
                ?: b.getCharSequence("sender")?.toString()?.trim().orEmpty()

            val isFromSelf = (msgPerson == null && rawSender.isEmpty()) ||
                (selfPerson != null && msgPerson != null && isSamePerson(selfPerson, msgPerson)) ||
                (selfName.isNotEmpty() && rawSender.equals(selfName, ignoreCase = true))

            if (!isFromSelf && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                msgPerson?.icon?.let { latestSenderIcon = it }
            }

            var burstKind: String? = null
            val body = when {
                idx == decodedMediaBundleIndex && !decodedMediaIsVideo -> {
                    val kind = imageKindLabel(mime)
                    when {
                        text.isNotEmpty() -> text
                        isGroup || isFromSelf -> when (kind) {
                            "GIF" -> "Sent a GIF"
                            "Sticker" -> "Sent a sticker"
                            else -> "Sent a photo"
                        }
                        else -> ""
                    }
                }
                idx == decodedMediaBundleIndex && decodedMediaIsVideo -> {
                    val durTag = decodedVideoDurationMs?.takeIf { it > 0L }
                        ?.let { " (${DashboardDefaults.formatDurationMs(it)})" }.orEmpty()
                    when {
                        text.isNotEmpty() -> text
                        durTag.isNotEmpty() -> "▶ Video$durTag"
                        isGroup || isFromSelf -> "Sent a video"
                        else -> ""
                    }
                }
                isImage -> {
                    val kind = imageKindLabel(mime)
                    if (text.isEmpty()) {
                        burstKind = kind
                        when (kind) {
                            "GIF" -> "🎞 GIF"
                            "Sticker" -> "✨ Sticker"
                            else -> "📷 Photo"
                        }
                    } else {
                        text
                    }
                }
                else -> {
                    val attachLabel = formatRichAttachmentLabel(context, mime, uri, resolveMediaDuration)
                    listOfNotNull(text.takeIf { it.isNotEmpty() }, attachLabel).joinToString(" ")
                }
            }

            if (body.isEmpty()) continue

            taggedMessages.add(
                NotificationMessageItem(
                    sender = if (isFromSelf) "You" else rawSender,
                    text = body,
                    timestampMillis = b.getLong("time", 0L).coerceAtLeast(0L),
                    isFromSelf = isFromSelf
                ) to burstKind
            )
        }
        val messages = collapseConsecutiveImageBursts(taggedMessages)
        return ParsedConversation(
            messages = messages,
            isGroup = isGroup,
            conversationTitle = convTitle,
            latestPhotoBitmap = decodedMediaBmp,
            hasMediaAttachment = hasMediaAttachment,
            latestSenderIcon = latestSenderIcon,
            totalMessageCount = totalRawCount.coerceAtLeast(messages.size)
        )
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
                val loaded = act.getIcon()?.let { loadActionIcon(context, it, sourcePkg, maxDimPx) }
                if (loaded != null) {
                    iconBmp = loaded.bitmap
                    isMonochrome = loaded.isMonochrome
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
        val hasColor = coloredCount >= (visibleCount * 0.04f).toInt().coerceAtLeast(3)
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
        if (clean.isNotEmpty()) return clean
        if (uri == null) return ""
        return runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase(Locale.ROOT)
    }

    private fun decodeVideoThumbnailAndDuration(
        context: Context,
        uri: Uri,
        maxDimPx: Int
    ): Pair<Bitmap?, Long?> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.takeIf { it > 0L }
            val rawFrame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxDimPx,
                    maxDimPx
                )
            } else {
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: return null to durationMs

            val scaled = scaleBitmapPreservingAspect(rawFrame, maxDimPx, allowRgb565 = false)
            if (scaled !== rawFrame && !rawFrame.isRecycled) rawFrame.recycle()
            val badged = scaled?.let { drawPlayBadgeOverlay(it) }
            if (badged !== scaled && scaled != null && !scaled.isRecycled) scaled.recycle()
            val compact = badged?.let { optimizeBitmapConfig(it, allowRgb565 = true, recycleOriginal = true) }
            compact to durationMs
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            null to null
        } finally {
            runQuietly { retriever.release() }
        }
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

    private fun formatRichAttachmentLabel(
        context: Context,
        mime: String,
        uri: Uri?,
        resolveMediaDuration: Boolean
    ): String? {
        if (mime.isEmpty() && uri == null) return null
        return when {
            mime.startsWith("image/") -> "Photo"
            mime.startsWith("video/") -> {
                val dur = if (resolveMediaDuration) uri?.let { extractMediaDurationMs(context, it) } else null
                if (dur != null) "▶ Video (${DashboardDefaults.formatDurationMs(dur)})" else "▶ Video"
            }
            mime.startsWith("audio/") -> {
                val dur = if (resolveMediaDuration) uri?.let { extractMediaDurationMs(context, it) } else null
                if (dur != null) "♪ Audio (${DashboardDefaults.formatDurationMs(dur)})" else "♪ Audio"
            }
            else -> {
                val (fileName, fileSize) = uri?.let { queryOpenableMetadata(context, it) } ?: (null to null)
                if (fileName != null) {
                    val sizeTag = fileSize?.let { " (${Formatter.formatShortFileSize(context, it)})" }.orEmpty()
                    "📎 ${fileName.take(36)}$sizeTag"
                } else {
                    when {
                        mime == "application/pdf" -> "📄 PDF"
                        mime.contains("vcard") -> "👤 Contact"
                        mime.contains("zip") || mime.contains("rar") || mime.contains("7z") || mime.contains("tar") || mime.contains("gzip") -> "🗜 Archive"
                        mime.contains("sheet") || mime.contains("excel") || mime.contains("csv") -> "📊 Spreadsheet"
                        mime.contains("presentation") || mime.contains("powerpoint") -> "📽 Presentation"
                        mime.contains("word") || mime.contains("document") || mime.startsWith("text/") -> "📄 Document"
                        else -> "📎 Attachment"
                    }
                }
            }
        }
    }

    fun loadAppDrawableIcon(
        context: Context,
        sourcePkg: String,
        resId: Int,
        maxDimPx: Int = MAX_MEDIA_ACTION_ICON_PX
    ): LoadedActionIcon? {
        if (resId == 0 || sourcePkg.isBlank()) return null
        val drawable = loadPackageResourceDrawable(context, sourcePkg, resId) ?: return null
        val bmp = drawableToBitmapPreservingAspect(drawable, maxDimPx, allowRgb565 = false) ?: return null
        val analysis = inspectActionIconBitmap(bmp)
        return if (analysis.hasVisiblePixels) {
            LoadedActionIcon(bmp, analysis.isMonochrome)
        } else {
            if (!bmp.isRecycled) bmp.recycle()
            null
        }
    }

    fun isMediaPlayPauseTitle(title: String): Boolean {
        val t = title.trim()
        return t.contains("play", true) ||
            t.contains("pause", true) ||
            t.contains("resume", true)
    }

    fun isMediaSkipPrevTitle(title: String): Boolean {
        val t = title.trim()
        return t.contains("prev", true) ||
            t.contains("skip back", true) ||
            t.contains("skip to prev", true) ||
            t.equals("back", true)
    }

    fun isMediaRewindTitle(title: String): Boolean {
        val t = title.trim()
        return t.contains("rewind", true) ||
            t.contains("replay", true) ||
            t.contains("backward", true) ||
            t.contains("seek back", true)
    }

    fun isMediaSkipNextTitle(title: String): Boolean {
        val t = title.trim()
        return t.contains("next", true) ||
            t.contains("skip forward", true) ||
            t.contains("skip to next", true) ||
            t.equals("skip", true)
    }

    fun isMediaFastForwardTitle(title: String): Boolean {
        val t = title.trim()
        return t.contains("fast forward", true) ||
            t.contains("fast-forward", true) ||
            t.contains("seek forward", true) ||
            t.equals("forward", true)
    }

    fun isMediaDismissOrStopTitle(title: String): Boolean {
        val t = title.trim()
        return t.equals("stop", true) ||
            t.equals("close", true) ||
            t.equals("dismiss", true) ||
            t.equals("cancel", true) ||
            t.equals("exit", true) ||
            t.contains("close player", true) ||
            t.contains("stop playback", true)
    }

    private fun loadActionIcon(
        context: Context,
        icon: Icon,
        sourcePkg: String,
        maxDimPx: Int
    ): LoadedActionIcon? {
        val primary = loadIconBitmapScaled(context, icon, sourcePkg, maxDimPx)
        if (primary != null) {
            val analysis = inspectActionIconBitmap(primary)
            if (analysis.hasVisiblePixels) {
                return LoadedActionIcon(primary, analysis.isMonochrome)
            }
            if (!primary.isRecycled) primary.recycle()
        }
        // Fallback for themed VectorDrawables whose ?attr/... resolved transparently under our context
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val type = runCatching { icon.type }.getOrDefault(-1)
            if (type == Icon.TYPE_RESOURCE) {
                val resId = runCatching { icon.resId }.getOrDefault(0)
                val resPkg = runCatching { icon.resPackage }.getOrNull().orEmpty().ifBlank { sourcePkg }
                if (resId != 0 && resPkg.isNotBlank()) {
                    return loadAppDrawableIcon(context, resPkg, resId, maxDimPx)
                }
            }
        }
        return null
    }

    private fun loadPackageResourceDrawable(context: Context, resPkg: String, resId: Int): Drawable? {
        runCatching {
            val pkgCtx = context.createPackageContext(resPkg, 0)
            ContextThemeWrapper(pkgCtx, android.R.style.Theme_DeviceDefault).getDrawable(resId)
        }.getOrNull()?.let { return it }

        runCatching {
            context.packageManager.getResourcesForApplication(resPkg)
                .getDrawable(resId, context.theme)
        }.getOrNull()?.let { return it }

        return runCatching {
            context.packageManager.getResourcesForApplication(resPkg)
                .getDrawable(resId, null)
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

    private fun decodeSafeUriBitmap(
        context: Context,
        uri: Uri,
        maxDimPx: Int,
        allowRgb565: Boolean = false
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decodedApi28 = runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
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
            }.getOrNull()
            if (decodedApi28 != null && !decodedApi28.isRecycled) {
                return optimizeBitmapConfig(decodedApi28, allowRgb565, recycleOriginal = true)
            }
        }
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching null
            var sample = 1
            while ((opts.outWidth / sample) > maxDimPx * 2 || (opts.outHeight / sample) > maxDimPx * 2) sample *= 2
            val decOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = if (allowRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decOpts) }
                ?: return@runCatching null
            val scaled = scaleBitmapPreservingAspect(decoded, maxDimPx, allowRgb565)
            if (scaled !== decoded && !decoded.isRecycled) decoded.recycle()
            scaled
        }.getOrNull()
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
