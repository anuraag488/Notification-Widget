package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Context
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

internal data class ParsedConversation(
    val messages: List<NotificationMessageItem>,
    val isGroup: Boolean,
    val conversationTitle: String,
    val latestPhotoBitmap: Bitmap? = null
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

        val bundles = raw.mapNotNull { it as? Bundle }.takeLast(MAX_PARSED_MESSAGES)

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

        val messages = bundles.mapIndexedNotNull { idx, b ->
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

            val body = when {
                idx == decodedMediaBundleIndex && !decodedMediaIsVideo -> {
                    // Photo itself is shown in row_big_picture — omit "[Photo]" label
                    when {
                        text.isNotEmpty() -> text
                        isGroup || isFromSelf -> "Sent a photo"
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
                    text.ifEmpty { "Photo" }
                }
                else -> {
                    val attachLabel = formatRichAttachmentLabel(context, mime, uri, resolveMediaDuration)
                    listOfNotNull(text.takeIf { it.isNotEmpty() }, attachLabel).joinToString(" ")
                }
            }

            if (body.isEmpty()) return@mapIndexedNotNull null

            NotificationMessageItem(
                sender = if (isFromSelf) "You" else rawSender,
                text = body,
                timestampMillis = b.getLong("time", 0L).coerceAtLeast(0L),
                isFromSelf = isFromSelf
            )
        }
        return ParsedConversation(
            messages = messages,
            isGroup = isGroup,
            conversationTitle = convTitle,
            latestPhotoBitmap = decodedMediaBmp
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
        mediaMetadata: MediaMetadata?
    ): Bitmap? {
        callPersonIcon?.let { loadIconBitmapScaled(context, it, sourcePkg, MAX_LARGE_ICON_PX)?.let { bmp -> return bmp } }
        notif.getLargeIcon()?.let { loadIconBitmapScaled(context, it, sourcePkg, MAX_LARGE_ICON_PX)?.let { bmp -> return bmp } }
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
                val decoded = act.getIcon()?.let { loadIconBitmapScaled(context, it, sourcePkg, maxDimPx) }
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
        if (w < 4 || h < 4 || bitmap.isRecycled) return ActionIconAnalysis(false, true)
        val total = w * h
        val pixels = IntArray(total)
        try {
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return ActionIconAnalysis(false, true)
        }

        var visibleCount = 0
        var colorfulCount = 0
        var minHue = 360f
        var maxHue = 0f
        var hasHighSat = false
        val hsv = FloatArray(3)
        val step = if (total > 1600) 2 else 1
        var i = 0
        while (i < total) {
            val px = pixels[i]
            i += step
            val a = Color.alpha(px)
            if (a < 32) continue
            visibleCount++
            if (a < 96) continue
            Color.RGBToHSV(Color.red(px), Color.green(px), Color.blue(px), hsv)
            if (hsv[1] >= 0.22f && hsv[2] >= 0.15f) {
                colorfulCount++
                hasHighSat = true
                if (hsv[0] < minHue) minHue = hsv[0]
                if (hsv[0] > maxHue) maxHue = hsv[0]
            }
        }

        val sampledTotal = (total + step - 1) / step
        if (visibleCount < (sampledTotal / 120).coerceAtLeast(3)) {
            return ActionIconAnalysis(false, true)
        }

        // Treat grayscale / near-neutral / single-hue icons as tintable monochrome so they stay legible in Light & Dark modes.
        val multiColor = hasHighSat &&
            colorfulCount > visibleCount * 0.12f &&
            ((maxHue - minHue) > 28f && (360f - (maxHue - minHue)) > 28f)
        return ActionIconAnalysis(hasVisiblePixels = true, isMonochrome = !multiColor)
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
            runCatching { retriever.release() }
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
            runCatching { retriever.release() }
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

    private fun loadIconBitmapScaled(
        context: Context,
        icon: Icon,
        sourcePkg: String,
        maxDimPx: Int,
        allowRgb565: Boolean = false
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val type = runCatching { icon.type }.getOrDefault(-1)
            if (type == Icon.TYPE_URI || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && type == Icon.TYPE_URI_ADAPTIVE_BITMAP)) {
                runCatching { icon.uri }.getOrNull()?.let { uri ->
                    decodeSafeUriBitmap(context, uri, maxDimPx, allowRgb565)?.let { return it }
                }
            }
            if (type == Icon.TYPE_RESOURCE) {
                val resId = runCatching { icon.resId }.getOrDefault(0)
                val resPkg = runCatching { icon.resPackage }.getOrNull().orEmpty().ifBlank { sourcePkg }
                if (resId != 0 && resPkg.isNotBlank()) {
                    runCatching {
                        context.packageManager.getResourcesForApplication(resPkg)
                            .getDrawable(resId, null)
                            ?.let { drawableToBitmapPreservingAspect(it, maxDimPx, allowRgb565) }
                    }.getOrNull()?.let { return it }
                }
            }
        }
        return runCatching {
            icon.loadDrawable(context)?.let { drawableToBitmapPreservingAspect(it, maxDimPx, allowRgb565) }
        }.getOrNull()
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
