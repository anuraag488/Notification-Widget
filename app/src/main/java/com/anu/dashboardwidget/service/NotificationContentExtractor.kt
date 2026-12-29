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

    fun extractMessagingConversation(extras: Bundle?): ParsedConversation {
        if (extras == null) return ParsedConversation(emptyList(), false, "")
        val primary = getParcelableArrayCompat(extras, Notification.EXTRA_MESSAGES)
        val raw = if (!primary.isNullOrEmpty()) {
            primary
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getParcelableArrayCompat(extras, Notification.EXTRA_HISTORIC_MESSAGES)
        } else {
            null
        }
        if (raw.isNullOrEmpty()) return ParsedConversation(emptyList(), false, "")

        val selfPerson = getPersonFromBundle(extras, Notification.EXTRA_MESSAGING_PERSON)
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
                val mime = b.getString("type")?.trim().orEmpty()
                val uri = getUriFromBundle(b, "uri")
                val attachLabel = formatAttachmentLabel(mime, uri)
                val body = when {
                    text.isNotEmpty() && attachLabel != null -> "$text $attachLabel"
                    text.isNotEmpty() -> text
                    attachLabel != null -> attachLabel
                    else -> return@mapNotNull null
                }
                val msgPerson = getPersonFromBundle(b, "sender_person")
                val rawSender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    msgPerson?.name?.toString()?.trim()
                        ?: b.getCharSequence("sender")?.toString()?.trim()
                } else {
                    b.getCharSequence("sender")?.toString()?.trim()
                }.orEmpty()

                val isFromSelf = when {
                    msgPerson == null && rawSender.isEmpty() -> true
                    selfPerson != null && msgPerson != null && isSamePerson(selfPerson, msgPerson) -> true
                    selfName.isNotEmpty() && rawSender.equals(selfName, ignoreCase = true) -> true
                    else -> false
                }
                NotificationMessageItem(
                    sender = if (isFromSelf) "You" else rawSender,
                    text = body,
                    timestampMillis = b.getLong("time", 0L).coerceAtLeast(0L),
                    isFromSelf = isFromSelf
                )
            }
        return ParsedConversation(messages = messages, isGroup = isGroup, conversationTitle = convTitle)
    }

    fun extractNotificationProgress(extras: Bundle?): NotificationProgressInfo? {
        if (extras == null) return null
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val maxVal = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progVal = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        if (indeterminate) {
            return NotificationProgressInfo(progress = 0, max = 100, indeterminate = true)
        }
        if (maxVal > 0 && progVal >= 0) {
            return NotificationProgressInfo(progress = progVal.coerceIn(0, maxVal), max = maxVal, indeterminate = false)
        }
        return null
    }

    fun extractChronometerInfo(notification: Notification, extras: Bundle?): NotificationChronometerInfo? {
        if (extras == null) return null
        if (!extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) return null
        val baseWhen = notification.`when`
        if (baseWhen <= 0L) return null
        val isCountDown = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)
        return NotificationChronometerInfo(baseWhenMillis = baseWhen, isCountDown = isCountDown)
    }

    fun extractCallInfo(notification: Notification, extras: Bundle?): Pair<NotificationCallInfo?, Icon?> {
        if (extras == null) return null to null
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isCallStyle = template.contains("CallStyle", ignoreCase = true)
        val isCallCat = notification.category == Notification.CATEGORY_CALL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val answer = getPendingIntentFromBundle(extras, Notification.EXTRA_ANSWER_INTENT)
            val decline = getPendingIntentFromBundle(extras, Notification.EXTRA_DECLINE_INTENT)
            val hangUp = getPendingIntentFromBundle(extras, Notification.EXTRA_HANG_UP_INTENT)
            val person = getPersonFromBundle(extras, Notification.EXTRA_CALL_PERSON)
            val isVideo = extras.getBoolean(Notification.EXTRA_CALL_IS_VIDEO, false)
            if (isCallStyle || isCallCat || answer != null || decline != null || hangUp != null) {
                return NotificationCallInfo(
                    isVideo = isVideo,
                    callerName = person?.name?.toString()?.trim()?.takeIf { it.isNotEmpty() },
                    answerIntent = answer,
                    declineIntent = decline,
                    hangUpIntent = hangUp
                ) to person?.icon
            }
        } else if (isCallStyle || isCallCat) {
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
        if (callPersonIcon != null) {
            loadIconBitmapScaled(context, callPersonIcon, sourcePkg, MAX_LARGE_ICON_PX)?.let { return it }
        }
        notif.getLargeIcon()?.let { icon ->
            loadIconBitmapScaled(context, icon, sourcePkg, MAX_LARGE_ICON_PX)?.let { return it }
        }
        if (mediaMetadata != null) {
            val art = mediaMetadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: mediaMetadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            if (art != null && !art.isRecycled) {
                return scaleBitmapPreservingAspect(art, MAX_LARGE_ICON_PX)
            }
        }
        if (extras != null) {
            @Suppress("DEPRECATION")
            val legacy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_LARGE_ICON, Bitmap::class.java)
            } else {
                extras.getParcelable(Notification.EXTRA_LARGE_ICON) as? Bitmap
            }
            if (legacy != null && !legacy.isRecycled) {
                return scaleBitmapPreservingAspect(legacy, MAX_LARGE_ICON_PX)
            }
        }
        return null
    }

    fun extractBigPictureBitmap(context: Context, extras: Bundle?, sourcePkg: String): Bitmap? {
        if (extras == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val picIcon: Icon? = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    extras.getParcelable(Notification.EXTRA_PICTURE_ICON, Icon::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    extras.getParcelable(Notification.EXTRA_PICTURE_ICON) as? Icon
                }
            }.getOrNull()
            if (picIcon != null) {
                loadIconBitmapScaled(context, picIcon, sourcePkg, MAX_BIG_PICTURE_PX)?.let { return it }
            }
        }
        val rawPic: Any? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java)
                    ?: extras.getParcelable(Notification.EXTRA_PICTURE, Icon::class.java)
                    ?: extras.getParcelable(Notification.EXTRA_PICTURE, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.get(Notification.EXTRA_PICTURE)
            }
        }.getOrNull()
        return when (rawPic) {
            is Bitmap -> if (!rawPic.isRecycled) scaleBitmapPreservingAspect(rawPic, MAX_BIG_PICTURE_PX) else null
            is Icon -> loadIconBitmapScaled(context, rawPic, sourcePkg, MAX_BIG_PICTURE_PX)
            is Uri -> decodeSafeUriBitmap(context, rawPic, MAX_BIG_PICTURE_PX)
            else -> null
        }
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
            val actIcon = act.getIcon()
            val iconBmp = if (isMedia && actIcon != null) {
                loadIconBitmapScaled(context, actIcon, sourcePkg, 64)
            } else {
                null
            }
            if (title.isEmpty() && remoteInputs.isEmpty() && iconBmp == null) return@mapNotNull null
            val placeholder = remoteInputs.firstOrNull()?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            NotificationActionItem(
                title = title.ifEmpty { if (remoteInputs.isNotEmpty()) "Reply" else "" },
                actionIntent = pi,
                remoteInputs = remoteInputs,
                replyPlaceholder = placeholder,
                iconBitmap = iconBmp
            )
        }.take(6)
    }

    fun getMediaTokenFromBundle(extras: Bundle?): MediaSession.Token? {
        if (extras == null) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelable(Notification.EXTRA_MEDIA_SESSION) as? MediaSession.Token
            }
        }.getOrNull()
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
            val r = (bucketR[bestBucket] / bestWeight).toInt().coerceIn(0, 255)
            val g = (bucketG[bestBucket] / bestWeight).toInt().coerceIn(0, 255)
            val b = (bucketB[bestBucket] / bestWeight).toInt().coerceIn(0, 255)
            return Color.rgb(r, g, b)
        }

        if (fallbackCount > 0) {
            val r = (fallbackR / fallbackCount).toInt().coerceIn(0, 255)
            val g = (fallbackG / fallbackCount).toInt().coerceIn(0, 255)
            val b = (fallbackB / fallbackCount).toInt().coerceIn(0, 255)
            return Color.rgb(r, g, b)
        }
        return null
    }

    private fun loadIconBitmapScaled(context: Context, icon: Icon, sourcePkg: String, maxDimPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val type = runCatching { icon.type }.getOrDefault(-1)
            if (type == Icon.TYPE_URI || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && type == Icon.TYPE_URI_ADAPTIVE_BITMAP)) {
                val uri = runCatching { icon.uri }.getOrNull()
                if (uri != null) {
                    decodeSafeUriBitmap(context, uri, maxDimPx)?.let { return it }
                }
            }
            if (type == Icon.TYPE_RESOURCE) {
                val resId = runCatching { icon.resId }.getOrDefault(0)
                val resPkg = runCatching { icon.resPackage }.getOrNull().orEmpty().ifBlank { sourcePkg }
                if (resId != 0 && resPkg.isNotBlank()) {
                    val bmp = runCatching {
                        val res = context.packageManager.getResourcesForApplication(resPkg)
                        res.getDrawable(resId, null)?.let { drawableToBitmapPreservingAspect(it, maxDimPx) }
                    }.getOrNull()
                    if (bmp != null) return bmp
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
        while ((opts.outWidth / sample) > maxDimPx * 2 || (opts.outHeight / sample) > maxDimPx * 2) {
            sample *= 2
        }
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
        // minSdk is 26 (Oreo), so Bitmap.Config.HARDWARE is always available
        val safeSrc = if (src.config == Bitmap.Config.HARDWARE) {
            src.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        } else {
            src
        }
        val w = safeSrc.width
        val h = safeSrc.height
        if (w <= 0 || h <= 0) return null
        val longest = max(w, h)
        if (longest <= maxDimPx) {
            return if (safeSrc === src) safeSrc.copy(Bitmap.Config.ARGB_8888, false) else safeSrc
        }
        val scale = maxDimPx.toFloat() / longest.toFloat()
        val targetW = (w * scale).roundToInt().coerceAtLeast(1)
        val targetH = (h * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(safeSrc, targetW, targetH, true)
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
            mime.isNotEmpty() || uri != null -> "[Attachment]"
            else -> null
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
        val nB = b.name?.toString()?.trim().orEmpty()
        return nA.isNotEmpty() && nA.equals(nB, ignoreCase = true)
    }

    private fun getParcelableArrayCompat(extras: Bundle, key: String): Array<out Parcelable>? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(key, Parcelable::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(key)
        }
    }.getOrNull()

    private fun getPersonFromBundle(bundle: Bundle, key: String): Person? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                bundle.getParcelable(key, Person::class.java)
            } else {
                @Suppress("DEPRECATION")
                bundle.getParcelable(key) as? Person
            }
        }.getOrNull()
    }

    private fun getUriFromBundle(bundle: Bundle, key: String): Uri? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            bundle.getParcelable(key, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            bundle.getParcelable(key) as? Uri
        }
    }.getOrNull()

    private fun getPendingIntentFromBundle(extras: Bundle, key: String): PendingIntent? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(key, PendingIntent::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable(key) as? PendingIntent
        }
    }.getOrNull()
}
