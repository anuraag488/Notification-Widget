package com.anu.dashboardwidget.service

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import android.view.ContextThemeWrapper
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.model.NotificationProgressPoint
import com.anu.dashboardwidget.model.NotificationProgressSegment
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal data class ActionIconAnalysis(
    val hasVisiblePixels: Boolean,
    val isMonochrome: Boolean
)

internal object NotificationBitmapLoader {
    private const val PROGRESS_STYLE_BAR_W = 480
    private const val PROGRESS_STYLE_BAR_H = 38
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

    fun isGenericOrEmptyMime(mime: String): Boolean =
        mime.isEmpty() || mime == "*/*" || mime == "application/octet-stream"

    fun resolveAttachmentMime(context: Context, mime: String, uri: Uri?): String {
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

    fun loadCircularAvatarBitmap(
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

    fun renderProgressStyleBarBitmap(
        progress: Int,
        max: Int,
        styledByProgress: Boolean,
        segments: List<NotificationProgressSegment>,
        points: List<NotificationProgressPoint>,
        startIcon: Bitmap?,
        endIcon: Bitmap?,
        trackerIcon: Bitmap?,
        fallbackColor: Int
    ): Bitmap {
        val w = PROGRESS_STYLE_BAR_W
        val h = PROGRESS_STYLE_BAR_H
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val iconSize = 26f
        val iconGap = 8f
        val padL = if (startIcon != null) iconSize + iconGap else 10f
        val padR = if (endIcon != null) iconSize + iconGap else 10f
        val trackLeft = padL
        val trackRight = (w - padR).coerceAtLeast(trackLeft + 24f)
        val trackW = trackRight - trackLeft
        val cy = h * 0.5f
        val trackH = 10f
        val trackTop = cy - trackH * 0.5f
        val trackBottom = cy + trackH * 0.5f
        val radius = trackH * 0.5f

        val safeMax = max.coerceAtLeast(1).toFloat()
        val progressFrac = (progress.toFloat() / safeMax).coerceIn(0f, 1f)
        val progressX = trackLeft + trackW * progressFrac

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        val trackRect = RectF(trackLeft, trackTop, trackRight, trackBottom)
        val clipPath = Path().apply { addRoundRect(trackRect, radius, radius, Path.Direction.CW) }

        canvas.save()
        canvas.clipPath(clipPath)
        paint.color = 0x44888888
        canvas.drawRect(trackRect, paint)

        if (segments.isNotEmpty()) {
            val segTotal = segments.sumOf { it.length }.coerceAtLeast(max).toFloat()
            var cursor = 0f
            for (seg in segments) {
                val segStart = cursor
                val segEnd = (cursor + seg.length).coerceAtMost(segTotal)
                cursor = segEnd
                val x0 = trackLeft + (segStart / segTotal) * trackW
                val x1 = trackLeft + (segEnd / segTotal) * trackW
                val baseColor = (seg.colorArgb ?: fallbackColor) or (0xFF shl 24)
                val mutedColor = (baseColor and 0x00FFFFFF) or (0x59 shl 24)
                if (!styledByProgress) {
                    paint.color = baseColor
                    canvas.drawRect(x0, trackTop, x1, trackBottom, paint)
                } else {
                    if (progressX >= x1) {
                        paint.color = baseColor
                        canvas.drawRect(x0, trackTop, x1, trackBottom, paint)
                    } else if (progressX <= x0) {
                        paint.color = mutedColor
                        canvas.drawRect(x0, trackTop, x1, trackBottom, paint)
                    } else {
                        paint.color = baseColor
                        canvas.drawRect(x0, trackTop, progressX, trackBottom, paint)
                        paint.color = mutedColor
                        canvas.drawRect(progressX, trackTop, x1, trackBottom, paint)
                    }
                }
            }
        } else {
            paint.color = fallbackColor or (0xFF shl 24)
            canvas.drawRect(trackLeft, trackTop, progressX, trackBottom, paint)
        }
        canvas.restore()

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        for (pt in points) {
            val ptFrac = (pt.position.toFloat() / safeMax).coerceIn(0f, 1f)
            val px = trackLeft + ptFrac * trackW
            val ptColor = (pt.colorArgb ?: fallbackColor) or (0xFF shl 24)
            canvas.drawCircle(px, cy, 6.5f, ringPaint)
            paint.color = ptColor
            canvas.drawCircle(px, cy, 4.5f, paint)
        }

        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (startIcon != null && !startIcon.isRecycled) {
            val dst = RectF(0f, cy - iconSize * 0.5f, iconSize, cy + iconSize * 0.5f)
            canvas.drawBitmap(startIcon, null, dst, bmpPaint)
        }
        if (endIcon != null && !endIcon.isRecycled) {
            val dst = RectF(w - iconSize, cy - iconSize * 0.5f, w.toFloat(), cy + iconSize * 0.5f)
            canvas.drawBitmap(endIcon, null, dst, bmpPaint)
        }

        if (trackerIcon != null && !trackerIcon.isRecycled) {
            val tSize = 28f
            val tx = progressX.coerceIn(trackLeft + tSize * 0.35f, trackRight - tSize * 0.35f)
            val dst = RectF(tx - tSize * 0.5f, cy - tSize * 0.5f, tx + tSize * 0.5f, cy + tSize * 0.5f)
            canvas.drawBitmap(trackerIcon, null, dst, bmpPaint)
        } else {
            canvas.drawCircle(progressX, cy, 8f, ringPaint)
            paint.color = fallbackColor or (0xFF shl 24)
            canvas.drawCircle(progressX, cy, 5.5f, paint)
        }

        return bmp
    }

    fun inspectActionIconBitmap(bitmap: Bitmap): ActionIconAnalysis {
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

        val hasColor = coloredCount >= (visibleCount * 0.08f).toInt().coerceAtLeast(3)
        if (hasColor) {
            return ActionIconAnalysis(hasVisiblePixels = true, isMonochrome = false)
        }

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
        val prevBounds = drawable.copyBounds()
        try {
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
        } finally {
            drawable.bounds = prevBounds
        }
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

    fun decodeVideoThumbnailAndDuration(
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

    fun extractMediaDurationMs(context: Context, uri: Uri): Long? {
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

    fun loadActionIconBitmap(
        context: Context,
        icon: Icon,
        sourcePkg: String,
        maxDimPx: Int
    ): Bitmap? {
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

    fun loadIconBitmapScaled(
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

    fun decodeSafeUriBitmap(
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
        if (scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path ?: return null
            val ownDataDir = runCatching { File(context.applicationInfo.dataDir).canonicalPath }.getOrNull()
            val targetPath = runCatching { File(path).canonicalPath }.getOrNull() ?: return null
            if (ownDataDir != null && (targetPath == ownDataDir || targetPath.startsWith("$ownDataDir/"))) {
                return null
            }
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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val idBitmap = runCatching {
                    val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                    decodeWithImageDecoder(source, maxDimPx, allowRgb565)
                }.getOrNull()
                if (idBitmap != null && !idBitmap.isRecycled) return idBitmap
            }
        }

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

    fun drawableToBitmapPreservingAspect(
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
        val prevBounds = drawable.copyBounds()
        try {
            drawable.setBounds(0, 0, outW, outH)
            drawable.draw(canvas)
        } finally {
            drawable.bounds = prevBounds
        }
        return optimizeBitmapConfig(bmp, allowRgb565, recycleOriginal = true)
    }

    fun scaleBitmapPreservingAspect(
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

    fun optimizeBitmapConfig(bmp: Bitmap, allowRgb565: Boolean, recycleOriginal: Boolean): Bitmap {
        if (!allowRgb565 || bmp.config == Bitmap.Config.RGB_565 || bmp.hasAlpha()) return bmp
        val compact = bmp.copy(Bitmap.Config.RGB_565, false) ?: return bmp
        if (recycleOriginal && compact !== bmp && !bmp.isRecycled) bmp.recycle()
        return compact
    }
}
