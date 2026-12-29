package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.StatusBarNotification
import com.anu.dashboardwidget.model.NotificationActionItem
import com.anu.dashboardwidget.model.NotificationCallInfo
import com.anu.dashboardwidget.model.NotificationChronometerInfo
import com.anu.dashboardwidget.model.NotificationMessageItem
import com.anu.dashboardwidget.model.NotificationProgressInfo
import kotlinx.coroutines.CancellationException
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

internal data class ParsedConversation(
    val messages: List<NotificationMessageItem>,
    val isGroup: Boolean,
    val conversationTitle: String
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
    private const val MAX_BIG_PICTURE_PX = 360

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

    fun extractMessagingConversation(extras: Bundle?): ParsedConversation {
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

        val messages = raw
            .mapNotNull { it as? Bundle }
            .takeLast(MAX_PARSED_MESSAGES)
            .mapNotNull { b ->
                val text = b.getCharSequence("text")?.toString()?.trim().orEmpty()
                val attachLabel = formatAttachmentLabel(b.getString("type")?.trim().orEmpty(), b.parcelableCompat("uri"))
                val body = listOfNotNull(text.takeIf { it.isNotEmpty() }, attachLabel).joinToString(" ")
                if (body.isEmpty()) return@mapNotNull null

                val msgPerson = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) b.parcelableCompat<Person>("sender_person") else null
                val rawSender = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) msgPerson?.name else null)
                    ?.toString()?.trim()
                    ?: b.getCharSequence("sender")?.toString()?.trim().orEmpty()

                val isFromSelf = (msgPerson == null && rawSender.isEmpty()) ||
                    (selfPerson != null && msgPerson != null && isSamePerson(selfPerson, msgPerson)) ||
                    (selfName.isNotEmpty() && rawSender.equals(selfName, ignoreCase = true))

                NotificationMessageItem(
                    sender = if (isFromSelf) "You" else rawSender,
                    text = body,
                    timestampMillis = b.getLong("time", 0L).coerceAtLeast(0L),
                    isFromSelf = isFromSelf
                )
            }
        return ParsedConversation(messages, isGroup, convTitle)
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
        extras: Bundle?,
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
        @Suppress("DEPRECATION")
        val legacy = extras?.parcelableCompat<Bitmap>(Notification.EXTRA_LARGE_ICON)
        if (legacy != null && !legacy.isRecycled) return scaleBitmapPreservingAspect(legacy, MAX_LARGE_ICON_PX)
        return null
    }

    fun extractBigPictureBitmap(context: Context, extras: Bundle?, sourcePkg: String): Bitmap? {
        if (extras == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            extras.parcelableCompat<Icon>(Notification.EXTRA_PICTURE_ICON)?.let {
                loadIconBitmapScaled(context, it, sourcePkg, MAX_BIG_PICTURE_PX)?.let { bmp -> return bmp }
            }
        }
        extras.parcelableCompat<Bitmap>(Notification.EXTRA_PICTURE)?.takeIf { !it.isRecycled }?.let {
            return scaleBitmapPreservingAspect(it, MAX_BIG_PICTURE_PX)
        }
        extras.parcelableCompat<Icon>(Notification.EXTRA_PICTURE)?.let {
            return loadIconBitmapScaled(context, it, sourcePkg, MAX_BIG_PICTURE_PX)
        }
        extras.parcelableCompat<Uri>(Notification.EXTRA_PICTURE)?.let {
            return decodeSafeUriBitmap(context, it, MAX_BIG_PICTURE_PX)
        }
        return null
    }

    fun extractActions(
        context: Context,
        notif: Notification,
        sourcePkg: String,
        isMedia: Boolean
    ): List<NotificationActionItem> {
        val raw = notif.actions ?: return emptyList()
        return raw.mapNotNull { act ->
            val pi = act.actionIntent ?: return@mapNotNull null
            val title = act.title?.toString()?.trim().orEmpty()
            val remoteInputs = act.remoteInputs?.toList().orEmpty()
            val iconBmp = if (isMedia) act.getIcon()?.let { loadIconBitmapScaled(context, it, sourcePkg, 64) } else null
            if (title.isEmpty() && remoteInputs.isEmpty() && iconBmp == null) return@mapNotNull null
            NotificationActionItem(
                title = title.ifEmpty { if (remoteInputs.isNotEmpty()) "Reply" else "" },
                actionIntent = pi,
                remoteInputs = remoteInputs,
                replyPlaceholder = remoteInputs.firstOrNull()?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() },
                iconBitmap = iconBmp
            )
        }.take(6)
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

    private fun loadIconBitmapScaled(context: Context, icon: Icon, sourcePkg: String, maxDimPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val type = runCatching { icon.type }.getOrDefault(-1)
            if (type == Icon.TYPE_URI || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && type == Icon.TYPE_URI_ADAPTIVE_BITMAP)) {
                runCatching { icon.uri }.getOrNull()?.let { uri ->
                    decodeSafeUriBitmap(context, uri, maxDimPx)?.let { return it }
                }
            }
            if (type == Icon.TYPE_RESOURCE) {
                val resId = runCatching { icon.resId }.getOrDefault(0)
                val resPkg = runCatching { icon.resPackage }.getOrNull().orEmpty().ifBlank { sourcePkg }
                if (resId != 0 && resPkg.isNotBlank()) {
                    runCatching {
                        context.packageManager.getResourcesForApplication(resPkg)
                            .getDrawable(resId, null)
                            ?.let { drawableToBitmapPreservingAspect(it, maxDimPx) }
                    }.getOrNull()?.let { return it }
                }
            }
        }
        return runCatching {
            icon.loadDrawable(context)?.let { drawableToBitmapPreservingAspect(it, maxDimPx) }
        }.getOrNull()
    }

    private fun decodeSafeUriBitmap(context: Context, uri: Uri, maxDimPx: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching null
        var sample = 1
        while ((opts.outWidth / sample) > maxDimPx * 2 || (opts.outHeight / sample) > maxDimPx * 2) sample *= 2
        val decOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decOpts) }
            ?: return@runCatching null
        val scaled = scaleBitmapPreservingAspect(decoded, maxDimPx)
        if (scaled !== decoded && !decoded.isRecycled) decoded.recycle()
        scaled
    }.getOrNull()

    private fun drawableToBitmapPreservingAspect(drawable: Drawable, maxDimPx: Int): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return scaleBitmapPreservingAspect(drawable.bitmap, maxDimPx)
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
        return bmp
    }

    private fun scaleBitmapPreservingAspect(src: Bitmap, maxDimPx: Int): Bitmap? {
        val safeSrc = if (src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) ?: return null else src
        val w = safeSrc.width
        val h = safeSrc.height
        if (w <= 0 || h <= 0) return null
        val longest = max(w, h)
        if (longest <= maxDimPx) return if (safeSrc === src) safeSrc.copy(Bitmap.Config.ARGB_8888, false) else safeSrc
        val scale = maxDimPx.toFloat() / longest.toFloat()
        val scaled = Bitmap.createScaledBitmap(safeSrc, (w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1), true)
        if (safeSrc !== src && safeSrc !== scaled && !safeSrc.isRecycled) safeSrc.recycle()
        return scaled
    }

    private fun formatAttachmentLabel(mime: String, uri: Uri?): String? {
        if (mime.isEmpty() && uri == null) return null
        val lower = mime.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("image/") -> "[Photo]"
            lower.startsWith("video/") -> "[Video]"
            lower.startsWith("audio/") -> "[Audio]"
            else -> "[Attachment]"
        }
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
