package com.anu.dashboardwidget.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.anu.dashboardwidget.R
import java.util.Locale

internal fun showDualThemeColorDialog(
    context: Context,
    palette: AppPalette,
    title: String,
    darkColorArgb: Int?,
    lightColorArgb: Int?,
    presets: List<Int>,
    recentColors: List<Int> = emptyList(),
    darkFallbackArgb: Int = 0xFFFFFFFF.toInt(),
    lightFallbackArgb: Int = 0xFF000000.toInt(),
    onSave: (darkColor: Int?, lightColor: Int?) -> Unit
) {
    var draftDark: Int? = darkColorArgb
    var draftLight: Int? = lightColorArgb
    var editingLight = false
    var hue = 210f
    var sat = 0.6f
    var value = 0.9f
    var updatingHex = false

    fun activeColor(): Int? = if (editingLight) draftLight else draftDark
    fun activeFallback(): Int = if (editingLight) lightFallbackArgb else darkFallbackArgb
    fun setActiveColor(c: Int?) {
        if (editingLight) draftLight = c else draftDark = c
    }

    val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    // Slot cards row (Dark / Light)
    val slotRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    lateinit var refreshUi: () -> Unit

    class SlotCard(
        val label: String,
        val fallbackArgb: Int,
        val onSelect: () -> Unit,
        val onReset: () -> Unit
    ) {
        val swatchBox = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(20), context.dp(20)).apply {
                marginEnd = context.dp(7)
            }
        }
        val autoMark = TextView(context).apply {
            text = "A"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val titleTv = TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxLines = 1
        }
        val hexTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val resetBtn = createIconButton(
            context = context,
            palette = palette,
            iconRes = R.drawable.ic_reset,
            contentDesc = "Reset $label",
            sizeDp = 22,
            iconDp = 13,
            tint = palette.onSurface,
            bgColor = withAlpha(palette.surface, 0.75f),
            onClick = onReset
        )
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(54)
            setPadding(context.dp(9), context.dp(8), context.dp(9), context.dp(8))
            isClickable = true
            isFocusable = true
            swatchBox.addView(autoMark)
            addView(swatchBox)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(titleTv)
                addView(hexTv)
            })
            addView(resetBtn)
            setOnClickListener { onSelect() }
        }

        fun bind(argb: Int?, selected: Boolean) {
            val effective = argb ?: fallbackArgb
            root.background = rippleOver(
                withAlpha(palette.primary, 0.16f),
                roundedDrawable(
                    context = context,
                    fillColor = if (selected) palette.primaryContainer else palette.surface,
                    radiusDp = 14f,
                    strokeColor = if (selected) palette.primary else withAlpha(palette.outline, 0.5f),
                    strokeWidthDp = if (selected) 1.5f else 1f
                )
            )
            swatchBox.background = circleDrawable(context, effective, palette.outline, 1f)
            autoMark.visibility = if (argb == null) View.VISIBLE else View.GONE
            autoMark.setTextColor(if (colorLuminance(effective) > 0.45) 0xFF0F172A.toInt() else Color.WHITE)
            titleTv.typeface = if (selected) Typeface.DEFAULT_BOLD else mediumTypeface()
            titleTv.setTextColor(if (selected) palette.onPrimaryContainer else palette.onSurface)
            hexTv.text = argb?.let(::formatHexColor) ?: "Auto"
            hexTv.typeface = if (argb != null) Typeface.MONOSPACE else Typeface.DEFAULT
            hexTv.setTextColor(if (selected) withAlpha(palette.onPrimaryContainer, 0.78f) else palette.onSurfaceVariant)
            resetBtn.visibility = if (argb != null) View.VISIBLE else View.GONE
        }
    }

    fun syncHsvFromActive() {
        val hsv = FloatArray(3)
        Color.colorToHSV(activeColor() ?: activeFallback(), hsv)
        if (hsv[1] > 0.01f && hsv[2] > 0.01f) hue = hsv[0]
        sat = hsv[1]
        value = hsv[2]
    }

    val darkSlot = SlotCard(
        label = "Dark",
        fallbackArgb = darkFallbackArgb,
        onSelect = {
            editingLight = false
            syncHsvFromActive()
            refreshUi()
        },
        onReset = {
            draftDark = null
            if (!editingLight) syncHsvFromActive()
            refreshUi()
        }
    )
    val lightSlot = SlotCard(
        label = "Light",
        fallbackArgb = lightFallbackArgb,
        onSelect = {
            editingLight = true
            syncHsvFromActive()
            refreshUi()
        },
        onReset = {
            draftLight = null
            if (editingLight) syncHsvFromActive()
            refreshUi()
        }
    )
    slotRow.addView(darkSlot.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
        marginEnd = context.dp(4)
    })
    slotRow.addView(lightSlot.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
        marginStart = context.dp(4)
    })
    body.addView(slotRow)

    // 2D Saturation-Value Canvas
    val svView = HsvSatValView(context, palette) { newSat, newVal ->
        sat = newSat
        value = newVal
        setActiveColor(Color.HSVToColor(0xFF, floatArrayOf(hue, sat, value)))
        refreshUi()
    }.apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.dp(144)
        ).apply { topMargin = context.dp(12) }
    }
    body.addView(svView)

    // 1D Hue Bar Canvas
    val hueBar = HsvHueBarView(context, palette) { newHue ->
        hue = newHue
        sat = sat.coerceAtLeast(0.15f)
        value = value.coerceAtLeast(0.20f)
        setActiveColor(Color.HSVToColor(0xFF, floatArrayOf(hue, sat, value)))
        refreshUi()
    }.apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.dp(24)
        ).apply { topMargin = context.dp(10) }
    }
    body.addView(hueBar)

    // Recent colors row
    val recentSwatches = mutableListOf<Pair<Int, FrameLayout>>()
    if (recentColors.isNotEmpty()) {
        body.addView(TextView(context).apply {
            text = "Recent"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(10); bottomMargin = context.dp(4) }
        })
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        recentColors.forEach { argb ->
            val holder = createSwatchDot(context, palette, argb) {
                setActiveColor(argb)
                syncHsvFromActive()
                refreshUi()
            }
            recentSwatches.add(argb to holder)
            row.addView(holder)
        }
        body.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        })
    }

    // Presets row (with Auto pill)
    body.addView(TextView(context).apply {
        text = "Presets"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setTextColor(palette.onSurfaceVariant)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(10); bottomMargin = context.dp(4) }
    })
    val presetRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val autoChip = TextView(context).apply {
        text = "Auto"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        gravity = Gravity.CENTER
        setPadding(context.dp(10), 0, context.dp(10), 0)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            context.dp(28)
        ).apply { marginEnd = context.dp(8) }
        setOnClickListener {
            setActiveColor(null)
            syncHsvFromActive()
            refreshUi()
        }
    }
    presetRow.addView(autoChip)
    val presetSwatches = mutableListOf<Pair<Int, FrameLayout>>()
    presets.forEach { argb ->
        val holder = createSwatchDot(context, palette, argb) {
            setActiveColor(argb)
            syncHsvFromActive()
            refreshUi()
        }
        presetSwatches.add(argb to holder)
        presetRow.addView(holder)
    }
    body.addView(HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        addView(presetRow)
    })

    // Preview Swatch + Hex Input
    val hexRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(12) }
    }
    val previewBox = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(context.dp(40), context.dp(40)).apply {
            marginEnd = context.dp(10)
        }
    }
    val previewAutoTv = TextView(context).apply {
        text = "Auto"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }
    previewBox.addView(previewAutoTv)
    val hexEdit = createStyledEditText(context, palette, "Hex (#RRGGBB)").apply {
        typeface = Typeface.MONOSPACE
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    hexEdit.doAfterTextChanged { editable ->
        if (updatingHex) return@doAfterTextChanged
        val raw = editable?.toString().orEmpty()
        val cleaned = raw.uppercase(Locale.US).filter { it == '#' || it in '0'..'9' || it in 'A'..'F' }.take(7)
        if (cleaned != raw) {
            updatingHex = true
            hexEdit.setText(cleaned)
            hexEdit.setSelection(cleaned.length)
            updatingHex = false
        }
        parseHexColor(cleaned)?.let { parsed ->
            setActiveColor(parsed)
            syncHsvFromActive()
            refreshUi()
        }
    }
    hexRow.addView(previewBox)
    hexRow.addView(hexEdit)
    body.addView(hexRow)

    // Copy Dark <-> Light button
    val copyBtn = createTonalButton(context, palette, "Copy Dark to Light", R.drawable.ic_copy) {
        if (editingLight) draftDark = draftLight else draftLight = draftDark
        refreshUi()
    }.apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(10) }
    }
    body.addView(copyBtn)

    refreshUi = {
        darkSlot.bind(draftDark, !editingLight)
        lightSlot.bind(draftLight, editingLight)
        svView.setHsv(hue, sat, value)
        hueBar.setHue(hue)

        val cur = activeColor()
        val eff = cur ?: activeFallback()
        val isAuto = cur == null
        autoChip.background = roundedDrawable(
            context = context,
            fillColor = if (isAuto) palette.primaryContainer else palette.surface,
            radiusDp = 999f,
            strokeColor = if (isAuto) palette.primary else withAlpha(palette.outline, 0.6f),
            strokeWidthDp = if (isAuto) 1.5f else 1f
        )
        autoChip.typeface = if (isAuto) Typeface.DEFAULT_BOLD else mediumTypeface()
        autoChip.setTextColor(if (isAuto) palette.onPrimaryContainer else palette.onSurfaceVariant)

        recentSwatches.forEach { (argb, holder) ->
            holder.background = circleDrawable(
                context,
                Color.TRANSPARENT,
                if (cur == argb) palette.primary else Color.TRANSPARENT,
                if (cur == argb) 2f else 0f
            )
        }
        presetSwatches.forEach { (argb, holder) ->
            holder.background = circleDrawable(
                context,
                Color.TRANSPARENT,
                if (cur == argb) palette.primary else Color.TRANSPARENT,
                if (cur == argb) 2f else 0f
            )
        }

        previewBox.background = roundedDrawable(context, eff, 12f, withAlpha(palette.outline, 0.75f), 1.25f)
        previewAutoTv.visibility = if (isAuto) View.VISIBLE else View.GONE
        previewAutoTv.setTextColor(if (colorLuminance(eff) > 0.45) 0xFF0F172A.toInt() else Color.WHITE)

        val targetHex = cur?.let(::formatHexColor).orEmpty()
        hexEdit.hint = "Auto (${formatHexColor(activeFallback())})"
        if (hexEdit.text.toString() != targetHex && (!hexEdit.hasFocus() || isAuto || parseHexColor(hexEdit.text.toString()) != cur)) {
            updatingHex = true
            hexEdit.setText(targetHex)
            hexEdit.setSelection(targetHex.length)
            updatingHex = false
        }

        val other = if (editingLight) draftDark else draftLight
        copyBtn.visibility = if (cur != other) View.VISIBLE else View.GONE
        val labelTv = copyBtn.getChildAt(1) as? TextView
        labelTv?.text = if (editingLight) "Copy Light to Dark" else "Copy Dark to Light"
    }

    syncHsvFromActive()
    refreshUi()

    showThemedDialog(
        context = context,
        palette = palette,
        title = title,
        subtitle = "Customize Dark & Light independently",
        bodyView = body,
        scrollable = true,
        positiveText = "Apply",
        onPositive = { dlg ->
            onSave(draftDark, draftLight)
            dlg.dismiss()
        }
    )
}

private fun createSwatchDot(
    context: Context,
    palette: AppPalette,
    argb: Int,
    onClick: () -> Unit
): FrameLayout = FrameLayout(context).apply {
    val outer = context.dp(30)
    val pad = context.dp(3)
    layoutParams = LinearLayout.LayoutParams(outer, outer).apply { marginEnd = context.dp(7) }
    setPadding(pad, pad, pad, pad)
    addView(View(context).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        background = circleDrawable(context, argb, withAlpha(palette.outline, 0.7f), 1f)
    })
    setOnClickListener { onClick() }
}

private class HsvSatValView(
    context: Context,
    private val palette: AppPalette,
    private val onChanged: (sat: Float, value: Float) -> Unit
) : View(context) {
    private var hue = 0f
    private var sat = 1f
    private var value = 1f
    private val rect = RectF()
    private val clipPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val radiusPx = context.dpF(14f)

    fun setHsv(h: Float, s: Float, v: Float) {
        hue = h
        sat = s
        value = v
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        rect.set(0f, 0f, w, h)
        clipPath.reset()
        clipPath.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(clipPath)
        val pureHue = Color.HSVToColor(0xFF, floatArrayOf(hue, 1f, 1f))
        fillPaint.shader = LinearGradient(0f, 0f, w, 0f, Color.WHITE, pureHue, Shader.TileMode.CLAMP)
        canvas.drawRect(rect, fillPaint)
        fillPaint.shader = LinearGradient(0f, 0f, 0f, h, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
        canvas.drawRect(rect, fillPaint)
        fillPaint.shader = null

        val cx = (sat * w).coerceIn(0f, w)
        val cy = ((1f - value) * h).coerceIn(0f, h)
        strokePaint.color = withAlpha(Color.BLACK, 0.65f)
        strokePaint.strokeWidth = context.dpF(3f)
        canvas.drawCircle(cx, cy, context.dpF(10f), strokePaint)
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = context.dpF(2f)
        canvas.drawCircle(cx, cy, context.dpF(8f), strokePaint)
        canvas.restore()

        strokePaint.color = withAlpha(palette.outline, 0.55f)
        strokePaint.strokeWidth = context.dpF(1f)
        canvas.drawRoundRect(rect, radiusPx, radiusPx, strokePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val s = (event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
                val v = 1f - (event.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
                onChanged(s, v)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

private class HsvHueBarView(
    context: Context,
    private val palette: AppPalette,
    private val onHueChanged: (Float) -> Unit
) : View(context) {
    private var hue = 0f
    private val rect = RectF()
    private val clipPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rainbow = intArrayOf(
        Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED
    )

    fun setHue(h: Float) {
        hue = h
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val rad = h * 0.5f
        rect.set(0f, 0f, w, h)
        clipPath.reset()
        clipPath.addRoundRect(rect, rad, rad, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(clipPath)
        fillPaint.shader = LinearGradient(0f, 0f, w, 0f, rainbow, null, Shader.TileMode.CLAMP)
        canvas.drawRect(rect, fillPaint)
        fillPaint.shader = null
        canvas.restore()

        strokePaint.color = withAlpha(palette.outline, 0.5f)
        strokePaint.strokeWidth = context.dpF(1f)
        canvas.drawRoundRect(rect, rad, rad, strokePaint)

        val pad = context.dpF(10f)
        val cx = ((hue / 360f) * w).coerceIn(pad, (w - pad).coerceAtLeast(pad))
        val cy = h * 0.5f
        fillPaint.color = Color.HSVToColor(0xFF, floatArrayOf(hue, 1f, 1f))
        canvas.drawCircle(cx, cy, context.dpF(8.5f), fillPaint)
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = context.dpF(2.5f)
        canvas.drawCircle(cx, cy, context.dpF(8.5f), strokePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val h = ((event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)) * 360f
                onHueChanged(h)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

private fun formatHexColor(argb: Int): String = String.format(Locale.US, "#%06X", argb and 0x00FFFFFF)
private fun parseHexColor(raw: String): Int? =
    raw.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { (0xFF shl 24) or it }
