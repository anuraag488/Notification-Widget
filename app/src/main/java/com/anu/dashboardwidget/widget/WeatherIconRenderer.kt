package com.anu.dashboardwidget.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache

object WeatherIconRenderer {

    private val cacheLock = Any()
    private val bgCache = LruCache<String, Bitmap>(6)
    private val iconCache = LruCache<String, Bitmap>(24)

    fun clearCache() {
        synchronized(cacheLock) {
            bgCache.evictAll()
            iconCache.evictAll()
        }
    }

    fun renderWidgetBackgroundMask(
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        insetPx: Float
    ): Bitmap {
        val w = widthPx.coerceIn(64, 480)
        val h = heightPx.coerceIn(64, 480)
        val key = "fill:$w:$h:${(cornerRadiusPx * 10).toInt()}:${(insetPx * 10).toInt()}"
        synchronized(cacheLock) { bgCache.get(key)?.takeIf { !it.isRecycled }?.let { return it } }

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val safeInset = insetPx.coerceIn(0f, minOf(w, h) * 0.1f)
        val rect = RectF(safeInset, safeInset, w - safeInset, h - safeInset)
        val radius = (cornerRadiusPx - safeInset).coerceIn(0f, minOf(w, h) * 0.45f)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        synchronized(cacheLock) {
            bgCache.get(key)?.takeIf { !it.isRecycled }?.let { existing ->
                bmp.recycle()
                return existing
            }
            bgCache.put(key, bmp)
        }
        return bmp
    }

    fun renderWidgetBorderMask(
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        borderWidthPx: Float
    ): Bitmap {
        val w = widthPx.coerceIn(64, 480)
        val h = heightPx.coerceIn(64, 480)
        val key = "border:$w:$h:${(cornerRadiusPx * 10).toInt()}:${(borderWidthPx * 10).toInt()}"
        synchronized(cacheLock) { bgCache.get(key)?.takeIf { !it.isRecycled }?.let { return it } }

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (borderWidthPx > 0f) {
            val inset = borderWidthPx * 0.5f
            val rect = RectF(inset, inset, w - inset, h - inset)
            val radius = (cornerRadiusPx - inset).coerceIn(0f, minOf(w, h) * 0.45f)
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = borderWidthPx
                color = Color.WHITE
            }
            canvas.drawRoundRect(rect, radius, radius, strokePaint)
        }
        synchronized(cacheLock) {
            bgCache.get(key)?.takeIf { !it.isRecycled }?.let { existing ->
                bmp.recycle()
                return existing
            }
            bgCache.put(key, bmp)
        }
        return bmp
    }

    fun renderWeatherIcon(
        conditionType: String?,
        isDaytime: Boolean,
        isLightSurface: Boolean,
        sizePx: Int = 96
    ): Bitmap {
        val type = conditionType?.uppercase().orEmpty()
        val key = "$type:$isDaytime:$isLightSurface:$sizePx"
        synchronized(cacheLock) { iconCache.get(key)?.takeIf { !it.isRecycled }?.let { return it } }

        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = sizePx.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        val sunColor = if (isLightSurface) 0xFFD97706.toInt() else 0xFFFBBF24.toInt()
        val moonColor = if (isLightSurface) 0xFF4338CA.toInt() else 0xFFFDE68A.toInt()
        val cloudColor = if (isLightSurface) 0xFF64748B.toInt() else 0xFFE2E8F0.toInt()
        val rainColor = if (isLightSurface) 0xFF2563EB.toInt() else 0xFF60A5FA.toInt()
        val boltColor = 0xFFFACC15.toInt()
        val snowColor = if (isLightSurface) 0xFF0284C7.toInt() else 0xFFBAE6FD.toInt()

        fun drawSun(cx: Float, cy: Float, r: Float) {
            p.style = Paint.Style.FILL
            p.color = sunColor
            canvas.drawCircle(cx, cy, r, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = s * 0.055f
            p.strokeCap = Paint.Cap.ROUND
            for (deg in 0 until 360 step 45) {
                val rad = Math.toRadians(deg.toDouble())
                val x1 = cx + (r * 1.32f * kotlin.math.cos(rad)).toFloat()
                val y1 = cy + (r * 1.32f * kotlin.math.sin(rad)).toFloat()
                val x2 = cx + (r * 1.65f * kotlin.math.cos(rad)).toFloat()
                val y2 = cy + (r * 1.65f * kotlin.math.sin(rad)).toFloat()
                canvas.drawLine(x1, y1, x2, y2, p)
            }
        }

        fun drawMoon(cx: Float, cy: Float, r: Float) {
            p.style = Paint.Style.FILL
            p.color = moonColor
            val path = Path().apply {
                addCircle(cx, cy, r, Path.Direction.CW)
                val cutout = Path().apply { addCircle(cx + r * 0.42f, cy - r * 0.25f, r * 0.86f, Path.Direction.CW) }
                op(cutout, Path.Op.DIFFERENCE)
            }
            canvas.drawPath(path, p)
        }

        fun drawCloud(cx: Float, cy: Float, scale: Float, color: Int) {
            p.style = Paint.Style.FILL
            p.color = color
            val w = s * 0.62f * scale
            val h = s * 0.28f * scale
            canvas.drawRoundRect(RectF(cx - w * 0.5f, cy, cx + w * 0.5f, cy + h), h * 0.5f, h * 0.5f, p)
            canvas.drawCircle(cx - w * 0.16f, cy + h * 0.1f, h * 0.68f, p)
            canvas.drawCircle(cx + w * 0.16f, cy + h * 0.22f, h * 0.54f, p)
        }

        when {
            type.contains("THUNDER") -> {
                drawCloud(s * 0.50f, s * 0.30f, 1.05f, cloudColor)
                val bolt = Path().apply {
                    moveTo(s * 0.52f, s * 0.54f)
                    lineTo(s * 0.40f, s * 0.72f)
                    lineTo(s * 0.50f, s * 0.72f)
                    lineTo(s * 0.44f, s * 0.90f)
                    lineTo(s * 0.62f, s * 0.66f)
                    lineTo(s * 0.52f, s * 0.66f)
                    close()
                }
                p.style = Paint.Style.FILL
                p.color = boltColor
                canvas.drawPath(bolt, p)
            }
            type.contains("RAIN") || type.contains("DRIZZLE") -> {
                drawCloud(s * 0.50f, s * 0.28f, 1.05f, cloudColor)
                p.style = Paint.Style.STROKE
                p.strokeWidth = s * 0.06f
                p.strokeCap = Paint.Cap.ROUND
                p.color = rainColor
                canvas.drawLine(s * 0.34f, s * 0.66f, s * 0.29f, s * 0.82f, p)
                canvas.drawLine(s * 0.51f, s * 0.66f, s * 0.46f, s * 0.84f, p)
                canvas.drawLine(s * 0.68f, s * 0.66f, s * 0.63f, s * 0.82f, p)
            }
            type.contains("SNOW") -> {
                drawCloud(s * 0.50f, s * 0.28f, 1.05f, cloudColor)
                p.style = Paint.Style.FILL
                p.color = snowColor
                canvas.drawCircle(s * 0.34f, s * 0.75f, s * 0.055f, p)
                canvas.drawCircle(s * 0.50f, s * 0.80f, s * 0.055f, p)
                canvas.drawCircle(s * 0.66f, s * 0.75f, s * 0.055f, p)
            }
            type.contains("FOG") -> {
                drawCloud(s * 0.50f, s * 0.26f, 0.95f, cloudColor)
                p.style = Paint.Style.STROKE
                p.strokeWidth = s * 0.065f
                p.strokeCap = Paint.Cap.ROUND
                p.color = cloudColor
                canvas.drawLine(s * 0.22f, s * 0.68f, s * 0.78f, s * 0.68f, p)
                canvas.drawLine(s * 0.28f, s * 0.82f, s * 0.72f, s * 0.82f, p)
            }
            type.contains("PARTLY") || type.contains("MOSTLY_CLEAR") -> {
                if (isDaytime) drawSun(s * 0.36f, s * 0.36f, s * 0.18f) else drawMoon(s * 0.36f, s * 0.36f, s * 0.19f)
                drawCloud(s * 0.55f, s * 0.48f, 0.95f, cloudColor)
            }
            type.contains("CLOUD") -> {
                drawCloud(s * 0.50f, s * 0.40f, 1.12f, cloudColor)
            }
            else -> {
                if (isDaytime) drawSun(s * 0.50f, s * 0.50f, s * 0.23f) else drawMoon(s * 0.50f, s * 0.50f, s * 0.25f)
            }
        }
        synchronized(cacheLock) {
            iconCache.get(key)?.takeIf { !it.isRecycled }?.let { existing ->
                bmp.recycle()
                return existing
            }
            iconCache.put(key, bmp)
        }
        return bmp
    }
}
