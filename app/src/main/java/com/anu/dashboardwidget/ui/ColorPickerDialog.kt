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
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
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
    var draftDark = darkColorArgb
    var draftLight = lightColorArgb
    var editingLight = false
    var hue = 210f; var sat = 0.6f; var value = 0.9f
    var updatingHex = false

    fun activeColor() = if (editingLight) draftLight else draftDark
    fun activeFallback() = if (editingLight) lightFallbackArgb else darkFallbackArgb
    fun setActive(c: Int?) { if (editingLight) draftLight = c else draftDark = c }
    fun syncHsv() {
        val hsv = FloatArray(3)
        Color.colorToHSV(activeColor() ?: activeFallback(), hsv)
        if (hsv[1] > 0.01f && hsv[2] > 0.01f) hue = hsv[0]
        sat = hsv[1]; value = hsv[2]
    }

    lateinit var refreshUi: () -> Unit

    class SlotCard(val label: String, val fallback: Int, onSelect: () -> Unit, onReset: () -> Unit) {
        lateinit var swatchBox: FrameLayout
        lateinit var autoMark: TextView
        lateinit var titleTv: TextView
        lateinit var hexTv: TextView
        val resetBtn = createIconButton(context, palette, R.drawable.ic_reset, "Reset $label", 22, 13, palette.onSurface, withAlpha(palette.surface, 0.75f), onReset)
        val root = context.hBox(Gravity.CENTER_VERTICAL) {
            minimumHeight = context.dp(54); pad(9, 8)
            isClickable = true; isFocusable = true
            swatchBox = box(context.llp(context.dp(20), context.dp(20), end = 7)) {
                autoMark = text("A", sp = 9.5f, tf = Typeface.DEFAULT_BOLD, gravity = Gravity.CENTER, lp = context.flp(MATCH, MATCH))
            }
            vBox(context.llp(0, WRAP, 1f)) {
                titleTv = text(label, sp = 12.5f, maxLines = 1)
                hexTv = text("", sp = 10.5f, maxLines = 1)
            }
            addView(resetBtn)
            setOnClickListener { onSelect() }
        }

        fun bind(argb: Int?, selected: Boolean) {
            val eff = argb ?: fallback
            root.background = rippleOver(
                withAlpha(palette.primary, 0.16f),
                roundedDrawable(context, if (selected) palette.primaryContainer else palette.surface, 14f, if (selected) palette.primary else withAlpha(palette.outline, 0.5f), if (selected) 1.5f else 1f)
            )
            swatchBox.background = circleDrawable(context, eff, palette.outline, 1f)
            autoMark.visible = argb == null
            autoMark.setTextColor(if (colorLuminance(eff) > 0.45) 0xFF0F172A.toInt() else Color.WHITE)
            titleTv.typeface = if (selected) Typeface.DEFAULT_BOLD else mediumTypeface()
            titleTv.setTextColor(if (selected) palette.onPrimaryContainer else palette.onSurface)
            hexTv.text = argb?.let(::formatHexColor) ?: "Auto"
            hexTv.typeface = if (argb != null) Typeface.MONOSPACE else Typeface.DEFAULT
            hexTv.setTextColor(if (selected) withAlpha(palette.onPrimaryContainer, 0.78f) else palette.onSurfaceVariant)
            resetBtn.visible = argb != null
        }
    }

    val darkSlot = SlotCard("Dark", darkFallbackArgb, { editingLight = false; syncHsv(); refreshUi() }, { draftDark = null; if (!editingLight) syncHsv(); refreshUi() })
    val lightSlot = SlotCard("Light", lightFallbackArgb, { editingLight = true; syncHsv(); refreshUi() }, { draftLight = null; if (editingLight) syncHsv(); refreshUi() })

    val recentSwatches = mutableListOf<Pair<Int, FrameLayout>>()
    val presetSwatches = mutableListOf<Pair<Int, FrameLayout>>()
    lateinit var svView: HsvSatValView
    lateinit var hueBar: HsvHueBarView
    lateinit var autoChip: TextView
    lateinit var previewBox: FrameLayout
    lateinit var previewAutoTv: TextView
    lateinit var hexEdit: android.widget.EditText
    lateinit var copyBtn: LinearLayout

    fun LinearLayout.addSwatchDot(argb: Int, list: MutableList<Pair<Int, FrameLayout>>) {
        val holder = box(context.llp(context.dp(30), context.dp(30), end = 7)) {
            pad(3)
            add(View(context), context.flp(MATCH, MATCH)) {
                background = circleDrawable(context, argb, withAlpha(palette.outline, 0.7f), 1f)
            }
            setOnClickListener { setActive(argb); syncHsv(); refreshUi() }
        }
        list.add(argb to holder)
    }

    val body = context.vBox {
        hBox {
            add(darkSlot.root, context.llp(0, WRAP, 1f, end = 4))
            add(lightSlot.root, context.llp(0, WRAP, 1f, start = 4))
        }
        svView = add(HsvSatValView(context, palette) { s, v ->
            sat = s; value = v
            setActive(Color.HSVToColor(0xFF, floatArrayOf(hue, sat, value)))
            refreshUi()
        }, context.llp(MATCH, context.dp(144), top = 12))

        hueBar = add(HsvHueBarView(context, palette) { h ->
            hue = h; sat = sat.coerceAtLeast(0.15f); value = value.coerceAtLeast(0.20f)
            setActive(Color.HSVToColor(0xFF, floatArrayOf(hue, sat, value)))
            refreshUi()
        }, context.llp(MATCH, context.dp(24), top = 10))

        if (recentColors.isNotEmpty()) {
            text("Recent", sp = 11.5f, color = palette.onSurfaceVariant, lp = context.llp(WRAP, WRAP, top = 10, bottom = 4))
            hScroll { recentColors.forEach { addSwatchDot(it, recentSwatches) } }
        }

        text("Presets", sp = 11.5f, color = palette.onSurfaceVariant, lp = context.llp(WRAP, WRAP, top = 10, bottom = 4))
        hScroll {
            autoChip = text("Auto", sp = 11.5f, gravity = Gravity.CENTER, lp = context.llp(WRAP, context.dp(28), end = 8)) {
                pad(10, 0)
                setOnClickListener { setActive(null); syncHsv(); refreshUi() }
            }
            presets.forEach { addSwatchDot(it, presetSwatches) }
        }

        hBox(Gravity.CENTER_VERTICAL, context.llp(top = 12)) {
            previewBox = box(context.llp(context.dp(40), context.dp(40), end = 10)) {
                previewAutoTv = text("Auto", sp = 9f, tf = Typeface.DEFAULT_BOLD, gravity = Gravity.CENTER, lp = context.flp(MATCH, MATCH))
            }
            hexEdit = add(createStyledEditText(context, palette, "Hex (#RRGGBB)"), context.llp(0, WRAP, 1f)) {
                typeface = Typeface.MONOSPACE
                doAfterTextChanged { ed ->
                    if (updatingHex) return@doAfterTextChanged
                    val raw = ed?.toString().orEmpty()
                    val cleaned = raw.uppercase(Locale.US).filter { it == '#' || it in '0'..'9' || it in 'A'..'F' }.take(7)
                    if (cleaned != raw) {
                        updatingHex = true; setText(cleaned); setSelection(cleaned.length); updatingHex = false
                    }
                    parseHexColor(cleaned)?.let { parsed -> setActive(parsed); syncHsv(); refreshUi() }
                }
            }
        }

        copyBtn = add(createTonalButton(context, palette, "Copy Dark to Light", R.drawable.ic_copy) {
            if (editingLight) draftDark = draftLight else draftLight = draftDark
            refreshUi()
        }, context.llp(MATCH, WRAP, top = 10))
    }

    refreshUi = {
        darkSlot.bind(draftDark, !editingLight)
        lightSlot.bind(draftLight, editingLight)
        svView.setHsv(hue, sat, value)
        hueBar.setHue(hue)

        val cur = activeColor(); val eff = cur ?: activeFallback(); val isAuto = cur == null
        autoChip.background = roundedDrawable(context, if (isAuto) palette.primaryContainer else palette.surface, 999f, if (isAuto) palette.primary else withAlpha(palette.outline, 0.6f), if (isAuto) 1.5f else 1f)
        autoChip.typeface = if (isAuto) Typeface.DEFAULT_BOLD else mediumTypeface()
        autoChip.setTextColor(if (isAuto) palette.onPrimaryContainer else palette.onSurfaceVariant)

        (recentSwatches + presetSwatches).forEach { (argb, holder) ->
            holder.background = circleDrawable(context, Color.TRANSPARENT, if (cur == argb) palette.primary else Color.TRANSPARENT, if (cur == argb) 2f else 0f)
        }

        previewBox.background = roundedDrawable(context, eff, 12f, withAlpha(palette.outline, 0.75f), 1.25f)
        previewAutoTv.visible = isAuto
        previewAutoTv.setTextColor(if (colorLuminance(eff) > 0.45) 0xFF0F172A.toInt() else Color.WHITE)

        val targetHex = cur?.let(::formatHexColor).orEmpty()
        hexEdit.hint = "Auto (${formatHexColor(activeFallback())})"
        if (hexEdit.text.toString() != targetHex && (!hexEdit.hasFocus() || isAuto || parseHexColor(hexEdit.text.toString()) != cur)) {
            updatingHex = true; hexEdit.setText(targetHex); hexEdit.setSelection(targetHex.length); updatingHex = false
        }

        copyBtn.visible = cur != (if (editingLight) draftDark else draftLight)
        (copyBtn.getChildAt(1) as? TextView)?.text = if (editingLight) "Copy Light to Dark" else "Copy Dark to Light"
    }

    syncHsv(); refreshUi()
    showThemedDialog(context, palette, title, "Customize Dark & Light independently", body, true, "Apply", onPositive = { dlg ->
        onSave(draftDark, draftLight); dlg.dismiss()
    })
}

private class HsvSatValView(
    context: Context,
    private val palette: AppPalette,
    private val onChanged: (Float, Float) -> Unit
) : View(context) {
    private var hue = 0f; private var sat = 1f; private var value = 1f
    private val rect = RectF(); private val clipPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val radiusPx = context.dpF(14f)

    fun setHsv(h: Float, s: Float, v: Float) { hue = h; sat = s; value = v; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f || h <= 0f) return
        rect.set(0f, 0f, w, h); clipPath.reset(); clipPath.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)
        canvas.save(); canvas.clipPath(clipPath)
        fillPaint.shader = LinearGradient(0f, 0f, w, 0f, Color.WHITE, Color.HSVToColor(0xFF, floatArrayOf(hue, 1f, 1f)), Shader.TileMode.CLAMP)
        canvas.drawRect(rect, fillPaint)
        fillPaint.shader = LinearGradient(0f, 0f, 0f, h, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
        canvas.drawRect(rect, fillPaint); fillPaint.shader = null
        val cx = (sat * w).coerceIn(0f, w); val cy = ((1f - value) * h).coerceIn(0f, h)
        strokePaint.color = withAlpha(Color.BLACK, 0.65f); strokePaint.strokeWidth = context.dpF(3f)
        canvas.drawCircle(cx, cy, context.dpF(10f), strokePaint)
        strokePaint.color = Color.WHITE; strokePaint.strokeWidth = context.dpF(2f)
        canvas.drawCircle(cx, cy, context.dpF(8f), strokePaint)
        canvas.restore()
        strokePaint.color = withAlpha(palette.outline, 0.55f); strokePaint.strokeWidth = context.dpF(1f)
        canvas.drawRoundRect(rect, radiusPx, radiusPx, strokePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
            parent?.requestDisallowInterceptTouchEvent(true)
            onChanged((event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f), 1f - (event.y / height.coerceAtLeast(1)).coerceIn(0f, 1f))
            return true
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
    private val rect = RectF(); private val clipPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rainbow = intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED)

    fun setHue(h: Float) { hue = h; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f || h <= 0f) return
        val rad = h * 0.5f
        rect.set(0f, 0f, w, h); clipPath.reset(); clipPath.addRoundRect(rect, rad, rad, Path.Direction.CW)
        canvas.save(); canvas.clipPath(clipPath)
        fillPaint.shader = LinearGradient(0f, 0f, w, 0f, rainbow, null, Shader.TileMode.CLAMP)
        canvas.drawRect(rect, fillPaint); fillPaint.shader = null
        canvas.restore()
        strokePaint.color = withAlpha(palette.outline, 0.5f); strokePaint.strokeWidth = context.dpF(1f)
        canvas.drawRoundRect(rect, rad, rad, strokePaint)
        val pad = context.dpF(10f)
        val cx = ((hue / 360f) * w).coerceIn(pad, (w - pad).coerceAtLeast(pad)); val cy = h * 0.5f
        fillPaint.color = Color.HSVToColor(0xFF, floatArrayOf(hue, 1f, 1f))
        canvas.drawCircle(cx, cy, context.dpF(8.5f), fillPaint)
        strokePaint.color = Color.WHITE; strokePaint.strokeWidth = context.dpF(2.5f)
        canvas.drawCircle(cx, cy, context.dpF(8.5f), strokePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
            parent?.requestDisallowInterceptTouchEvent(true)
            onHueChanged(((event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)) * 360f)
            return true
        }
        return super.onTouchEvent(event)
    }
}

private fun formatHexColor(argb: Int): String = String.format(Locale.US, "#%06X", argb and 0x00FFFFFF)
private fun parseHexColor(raw: String): Int? =
    raw.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { (0xFF shl 24) or it }
