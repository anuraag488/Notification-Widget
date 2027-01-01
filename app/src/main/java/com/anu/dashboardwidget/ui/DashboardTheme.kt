package com.anu.dashboardwidget.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.text.Editable
import android.text.TextWatcher
import android.view.WindowInsets
import android.view.WindowInsetsController
import com.anu.dashboardwidget.model.WidgetAccentOption
import com.anu.dashboardwidget.model.WidgetFontFamily
import com.anu.dashboardwidget.model.WidgetTextStyle
import com.anu.dashboardwidget.model.WidgetThemeMode
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.roundToInt

internal const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
internal const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

data class AppPalette(
    val isDark: Boolean,
    val isAmoled: Boolean,
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val background: Int,
    val surface: Int,
    val surfaceLow: Int,
    val surfaceMid: Int,
    val surfaceHigh: Int,
    val surfaceHighest: Int,
    val onBackground: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val outline: Int,
    val outlineVariant: Int,
    val error: Int,
    val onError: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val success: Int
)

fun colorLuminance(argb: Int): Double = Color.luminance(argb).toDouble()

private fun compositeOver(fg: Int, bg: Int): Int {
    val fgA = Color.alpha(fg) / 255f
    val bgA = Color.alpha(bg) / 255f
    val outA = fgA + bgA * (1f - fgA)
    if (outA <= 0f) return Color.TRANSPARENT
    fun mix(fc: Int, bc: Int) = ((fc * fgA + bc * bgA * (1f - fgA)) / outA).roundToInt().coerceIn(0, 255)
    return Color.argb(
        (outA * 255f).roundToInt().coerceIn(0, 255),
        mix(Color.red(fg), Color.red(bg)),
        mix(Color.green(fg), Color.green(bg)),
        mix(Color.blue(fg), Color.blue(bg))
    )
}

fun withAlpha(argb: Int, alphaFraction: Float): Int {
    val a = (alphaFraction.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    return (argb and 0x00FFFFFF) or (a shl 24)
}

fun isSystemDarkTheme(context: Context): Boolean =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES

fun resolveAppPalette(
    context: Context,
    themeMode: WidgetThemeMode,
    accent: WidgetAccentOption
): AppPalette {
    val isDark = when (themeMode) {
        WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> true
        WidgetThemeMode.LIGHT -> false
        WidgetThemeMode.SYSTEM -> isSystemDarkTheme(context)
    }
    val isAmoled = isDark && themeMode == WidgetThemeMode.AMOLED
    val primary = if (!isDark && accent == WidgetAccentOption.MONO) 0xFF334155.toInt() else accent.colorArgb
    val onPrimary = if (colorLuminance(primary) > 0.30) 0xFF0A0F1A.toInt() else Color.WHITE

    return if (isDark) {
        val bg = if (isAmoled) Color.BLACK else 0xFF0E121B.toInt()
        val surf = if (isAmoled) 0xFF090B10.toInt() else 0xFF141925.toInt()
        AppPalette(
            isDark = true, isAmoled = isAmoled, primary = primary, onPrimary = onPrimary,
            primaryContainer = compositeOver(withAlpha(primary, 0.24f), surf),
            onPrimaryContainer = 0xFFF8FAFC.toInt(),
            background = bg, surface = surf,
            surfaceLow = if (isAmoled) 0xFF07090D.toInt() else 0xFF121722.toInt(),
            surfaceMid = if (isAmoled) 0xFF0C0F16.toInt() else 0xFF171D2B.toInt(),
            surfaceHigh = if (isAmoled) 0xFF11151E.toInt() else 0xFF1D2434.toInt(),
            surfaceHighest = if (isAmoled) 0xFF171C28.toInt() else 0xFF242D40.toInt(),
            onBackground = 0xFFF8FAFC.toInt(), onSurface = 0xFFF8FAFC.toInt(),
            onSurfaceVariant = 0xFF94A3B8.toInt(), outline = 0xFF2B3548.toInt(),
            outlineVariant = 0xFF1E2636.toInt(), error = 0xFFF87171.toInt(),
            onError = 0xFF1F0A0A.toInt(), errorContainer = 0xFF45161B.toInt(),
            onErrorContainer = 0xFFFECACA.toInt(), success = 0xFF34D399.toInt()
        )
    } else {
        AppPalette(
            isDark = false, isAmoled = false, primary = primary, onPrimary = onPrimary,
            primaryContainer = compositeOver(withAlpha(primary, 0.16f), Color.WHITE),
            onPrimaryContainer = 0xFF0F172A.toInt(),
            background = 0xFFF4F7FC.toInt(), surface = Color.WHITE,
            surfaceLow = 0xFFF8FAFD.toInt(), surfaceMid = 0xFFEEF3FA.toInt(),
            surfaceHigh = 0xFFE7EEF9.toInt(), surfaceHighest = 0xFFDFE8F5.toInt(),
            onBackground = 0xFF0F172A.toInt(), onSurface = 0xFF0F172A.toInt(),
            onSurfaceVariant = 0xFF475569.toInt(), outline = 0xFFCBD5E1.toInt(),
            outlineVariant = 0xFFE2E8F0.toInt(), error = 0xFFDC2626.toInt(),
            onError = Color.WHITE, errorContainer = 0xFFFEE2E2.toInt(),
            onErrorContainer = 0xFF7F1D1D.toInt(), success = 0xFF059669.toInt()
        )
    }
}

fun enableNativeEdgeToEdge(activity: Activity) {
    val window = activity.window ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        window.setDecorFitsSystemWindows(false)
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            window.decorView.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
    }
    @Suppress("DEPRECATION")
    if (Build.VERSION.SDK_INT < 35) {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
    }
}

fun applySystemBarAppearance(activity: Activity, isDark: Boolean) {
    val window = activity.window ?: return
    val decor = window.decorView
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val ctrl = window.insetsController ?: decor.windowInsetsController ?: return
        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        ctrl.setSystemBarsAppearance(if (isDark) 0 else mask, mask)
    } else {
        @Suppress("DEPRECATION")
        val lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        @Suppress("DEPRECATION")
        decor.systemUiVisibility = if (isDark) {
            decor.systemUiVisibility and lightFlags.inv()
        } else {
            decor.systemUiVisibility or lightFlags
        }
    }
}

internal data class EdgeInsets(val left: Int, val top: Int, val right: Int, val bottom: Int)

internal fun View.onWindowInsets(
    onApply: (bars: EdgeInsets, ime: EdgeInsets) -> Unit
) {
    setOnApplyWindowInsetsListener { _, insets ->
        val bars: EdgeInsets
        val ime: EdgeInsets
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = insets.getInsets(WindowInsets.Type.systemBars())
            val k = insets.getInsets(WindowInsets.Type.ime())
            bars = EdgeInsets(b.left, b.top, b.right, b.bottom)
            ime = EdgeInsets(k.left, k.top, k.right, k.bottom)
        } else {
            @Suppress("DEPRECATION")
            val legacy = EdgeInsets(
                insets.systemWindowInsetLeft,
                insets.systemWindowInsetTop,
                insets.systemWindowInsetRight,
                insets.systemWindowInsetBottom
            )
            bars = legacy
            ime = EdgeInsets(0, 0, 0, 0)
        }
        onApply(bars, ime)
        insets
    }
    if (isAttachedToWindow) {
        requestApplyInsets()
    } else {
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.removeOnAttachStateChangeListener(this)
                v.requestApplyInsets()
            }
            override fun onViewDetachedFromWindow(v: View) = Unit
        })
    }
}

internal fun View.onSystemBarInsets(
    includeIme: Boolean = false,
    onApply: (EdgeInsets) -> Unit
) = onWindowInsets { bars, ime ->
    onApply(
        if (includeIme) {
            EdgeInsets(
                maxOf(bars.left, ime.left),
                maxOf(bars.top, ime.top),
                maxOf(bars.right, ime.right),
                maxOf(bars.bottom, ime.bottom)
            )
        } else {
            bars
        }
    )
}

internal fun TextView.doAfterTextChanged(action: (Editable?) -> Unit): TextWatcher {
    val watcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) = action(s)
    }
    addTextChangedListener(watcher)
    return watcher
}

/* =========================== LIGHTWEIGHT VIEW DSL =========================== */

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
internal fun Context.dpF(value: Float): Float = value * resources.displayMetrics.density

internal fun Context.llp(
    w: Int = MATCH,
    h: Int = WRAP,
    weight: Float = 0f,
    top: Int = 0,
    bottom: Int = 0,
    start: Int = 0,
    end: Int = 0,
    gravity: Int = -1
): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, weight).apply {
    topMargin = dp(top)
    bottomMargin = dp(bottom)
    marginStart = dp(start)
    marginEnd = dp(end)
    if (gravity != -1) this.gravity = gravity
}

internal fun Context.flp(
    w: Int = MATCH,
    h: Int = WRAP,
    gravity: Int = -1,
    top: Int = 0,
    bottom: Int = 0,
    start: Int = 0,
    end: Int = 0
): FrameLayout.LayoutParams = FrameLayout.LayoutParams(w, h).apply {
    if (gravity != -1) this.gravity = gravity
    topMargin = dp(top)
    bottomMargin = dp(bottom)
    marginStart = dp(start)
    marginEnd = dp(end)
}

internal var View.visible: Boolean
    get() = visibility == View.VISIBLE
    set(value) { visibility = if (value) View.VISIBLE else View.GONE }

internal fun <T : View> T.pad(all: Int): T = apply { val p = context.dp(all); setPadding(p, p, p, p) }
internal fun <T : View> T.pad(h: Int = 0, v: Int = 0): T = apply { setPadding(context.dp(h), context.dp(v), context.dp(h), context.dp(v)) }
internal fun <T : View> T.pad(start: Int = 0, top: Int = 0, end: Int = 0, bottom: Int = 0): T = apply {
    setPadding(context.dp(start), context.dp(top), context.dp(end), context.dp(bottom))
}

internal fun <T : View> T.margins(top: Int = 0, bottom: Int = 0, start: Int = 0, end: Int = 0): T = apply {
    val lp = (layoutParams as? ViewGroup.MarginLayoutParams) ?: context.llp()
    lp.topMargin = context.dp(top)
    lp.bottomMargin = context.dp(bottom)
    lp.marginStart = context.dp(start)
    lp.marginEnd = context.dp(end)
    layoutParams = lp
}

internal fun <T : View> T.lp(lp: ViewGroup.LayoutParams): T = apply { layoutParams = lp }

internal inline fun <T : View> ViewGroup.add(
    view: T,
    lp: ViewGroup.LayoutParams? = null,
    block: T.() -> Unit = {}
): T {
    if (lp != null) view.layoutParams = lp
    view.block()
    addView(view)
    return view
}

internal inline fun Context.vBox(
    lp: ViewGroup.LayoutParams = llp(),
    block: LinearLayout.() -> Unit = {}
): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    layoutParams = lp
    block()
}

internal inline fun Context.hBox(
    gravity: Int = Gravity.CENTER_VERTICAL,
    lp: ViewGroup.LayoutParams = llp(),
    block: LinearLayout.() -> Unit = {}
): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    this.gravity = gravity
    layoutParams = lp
    block()
}

internal inline fun Context.box(
    lp: ViewGroup.LayoutParams = llp(),
    block: FrameLayout.() -> Unit = {}
): FrameLayout = FrameLayout(this).apply {
    layoutParams = lp
    block()
}

internal inline fun Context.vScroll(
    lp: ViewGroup.LayoutParams = ViewGroup.LayoutParams(MATCH, MATCH),
    block: LinearLayout.() -> Unit
): ScrollView = ScrollView(this).apply {
    layoutParams = lp
    addView(vBox(block = block))
}

internal inline fun ViewGroup.vBox(
    lp: ViewGroup.LayoutParams? = null,
    block: LinearLayout.() -> Unit = {}
): LinearLayout = add(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }, lp, block)

internal inline fun ViewGroup.hBox(
    gravity: Int = Gravity.CENTER_VERTICAL,
    lp: ViewGroup.LayoutParams? = null,
    block: LinearLayout.() -> Unit = {}
): LinearLayout = add(LinearLayout(context).apply {
    orientation = LinearLayout.HORIZONTAL
    this.gravity = gravity
}, lp, block)

internal inline fun ViewGroup.box(
    lp: ViewGroup.LayoutParams? = null,
    block: FrameLayout.() -> Unit = {}
): FrameLayout = add(FrameLayout(context), lp, block)

internal inline fun ViewGroup.hScroll(
    lp: ViewGroup.LayoutParams? = null,
    block: LinearLayout.() -> Unit
): HorizontalScrollView = add(HorizontalScrollView(context).apply {
    isHorizontalScrollBarEnabled = false
    addView(context.hBox(lp = context.llp(WRAP, WRAP), block = block))
}, lp)

internal inline fun ViewGroup.card(
    palette: AppPalette,
    cornerDp: Float = 16f,
    top: Int = 0,
    block: LinearLayout.() -> Unit
): LinearLayout = vBox(context.llp(top = top)) {
    background = roundedDrawable(context, palette.surface, cornerDp, withAlpha(palette.outline, 0.5f), 1f)
    pad(14)
    block()
}

internal inline fun ViewGroup.text(
    text: CharSequence = "",
    sp: Float = 14f,
    color: Int? = null,
    tf: Typeface? = null,
    maxLines: Int = 0,
    gravity: Int = Gravity.START,
    lp: ViewGroup.LayoutParams? = null,
    block: TextView.() -> Unit = {}
): TextView = add(TextView(context).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    if (color != null) setTextColor(color)
    if (tf != null) typeface = tf
    if (maxLines > 0) {
        this.maxLines = maxLines
        ellipsize = TextUtils.TruncateAt.END
    }
    this.gravity = gravity
}, lp, block)

internal inline fun ViewGroup.icon(
    resId: Int,
    sizeDp: Int,
    tint: Int? = null,
    desc: String? = null,
    lp: ViewGroup.LayoutParams? = null,
    block: ImageView.() -> Unit = {}
): ImageView = add(ImageView(context).apply {
    setImageResource(resId)
    if (tint != null) imageTintList = ColorStateList.valueOf(tint)
    if (desc != null) contentDescription = desc
}, lp ?: context.llp(context.dp(sizeDp), context.dp(sizeDp)), block)

internal fun ViewGroup.divider(palette: AppPalette, vMarginDp: Int = 4): View =
    add(View(context), context.llp(MATCH, context.dp(1).coerceAtLeast(1), top = vMarginDp, bottom = vMarginDp)) {
        setBackgroundColor(withAlpha(palette.outlineVariant, 0.7f))
    }

internal fun ViewGroup.sectionTitle(palette: AppPalette, title: String): TextView =
    text(title, sp = 14f, color = palette.primary, tf = mediumTypeface())

internal fun ViewGroup.subHeader(palette: AppPalette, title: String, top: Int = 6, bottom: Int = 6): TextView =
    text(title.uppercase(), sp = 11f, color = palette.primary, tf = Typeface.DEFAULT_BOLD, lp = context.llp(top = top, bottom = bottom)) {
        letterSpacing = 0.06f
    }

/* ========================= DRAWABLES & TYPOGRAPHY ========================= */

internal fun roundedDrawable(
    context: Context,
    fillColor: Int,
    radiusDp: Float,
    strokeColor: Int? = null,
    strokeWidthDp: Float = 1f
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = context.dpF(radiusDp)
    setColor(fillColor)
    if (strokeColor != null && strokeWidthDp > 0f) {
        setStroke(context.dpF(strokeWidthDp).roundToInt().coerceAtLeast(1), strokeColor)
    }
}

internal fun roundedCornersDrawable(
    context: Context,
    fillColor: Int,
    tlDp: Float,
    trDp: Float,
    brDp: Float,
    blDp: Float,
    strokeColor: Int? = null,
    strokeWidthDp: Float = 1f
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    val tl = context.dpF(tlDp); val tr = context.dpF(trDp); val br = context.dpF(brDp); val bl = context.dpF(blDp)
    cornerRadii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
    setColor(fillColor)
    if (strokeColor != null && strokeWidthDp > 0f) {
        setStroke(context.dpF(strokeWidthDp).roundToInt().coerceAtLeast(1), strokeColor)
    }
}

internal fun circleDrawable(
    context: Context,
    fillColor: Int,
    strokeColor: Int? = null,
    strokeWidthDp: Float = 1f
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(fillColor)
    if (strokeColor != null && strokeWidthDp > 0f) {
        setStroke(context.dpF(strokeWidthDp).roundToInt().coerceAtLeast(1), strokeColor)
    }
}

internal fun rippleOver(rippleColor: Int, background: Drawable?): Drawable =
    RippleDrawable(ColorStateList.valueOf(rippleColor), background, null)

internal fun resolveWidgetTypeface(fontFamily: WidgetFontFamily, style: WidgetTextStyle): Typeface {
    val (familyName, tfStyle) = when (style) {
        WidgetTextStyle.REGULAR -> fontFamily.androidFamily to Typeface.NORMAL
        WidgetTextStyle.MEDIUM -> when {
            fontFamily.mediumAndroidFamily != null -> fontFamily.mediumAndroidFamily to Typeface.NORMAL
            fontFamily == WidgetFontFamily.SYSTEM -> "sans-serif-medium" to Typeface.NORMAL
            else -> fontFamily.androidFamily to Typeface.BOLD
        }
        WidgetTextStyle.BOLD -> fontFamily.androidFamily to Typeface.BOLD
        WidgetTextStyle.ITALIC -> fontFamily.androidFamily to Typeface.ITALIC
        WidgetTextStyle.BOLD_ITALIC -> fontFamily.androidFamily to Typeface.BOLD_ITALIC
    }
    val base = if (familyName != null) Typeface.create(familyName, tfStyle) else Typeface.defaultFromStyle(tfStyle)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
        style == WidgetTextStyle.MEDIUM &&
        fontFamily.mediumAndroidFamily == null &&
        fontFamily != WidgetFontFamily.SERIF &&
        fontFamily != WidgetFontFamily.MONOSPACE
    ) {
        return Typeface.create(base, 500, false)
    }
    return base
}

internal fun mediumTypeface(): Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

internal fun themeSwitch(sw: Switch, palette: AppPalette) {
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    sw.thumbTintList = ColorStateList(states, intArrayOf(palette.onPrimary, if (palette.isDark) 0xFFCBD5E1.toInt() else Color.WHITE))
    sw.trackTintList = ColorStateList(states, intArrayOf(palette.primary, withAlpha(palette.outline, 0.9f)))
}

internal fun themeCheckBox(cb: CheckBox, palette: AppPalette) {
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    cb.buttonTintList = ColorStateList(states, intArrayOf(palette.primary, palette.onSurfaceVariant))
}

internal fun themeRadioButton(rb: RadioButton, palette: AppPalette) {
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    rb.buttonTintList = ColorStateList(states, intArrayOf(palette.primary, palette.onSurfaceVariant))
}

internal fun themeSeekBar(sb: SeekBar, palette: AppPalette) {
    sb.progressTintList = ColorStateList.valueOf(palette.primary)
    sb.thumbTintList = ColorStateList.valueOf(palette.primary)
    sb.progressBackgroundTintList = ColorStateList.valueOf(withAlpha(palette.onSurfaceVariant, 0.3f))
}

/* =========================== SHARED UI CONTROLS =========================== */

internal fun createPrimaryButton(
    context: Context,
    palette: AppPalette,
    label: String,
    iconRes: Int? = null,
    bgColor: Int = palette.primary,
    fgColor: Int = palette.onPrimary,
    radiusDp: Float = 20f,
    onClick: () -> Unit
): LinearLayout = context.hBox(Gravity.CENTER, context.llp(WRAP, WRAP)) {
    minimumHeight = context.dp(40)
    pad(16, 8)
    background = rippleOver(withAlpha(fgColor, 0.22f), roundedDrawable(context, bgColor, radiusDp))
    isClickable = true; isFocusable = true
    if (iconRes != null) icon(iconRes, 17, fgColor, lp = context.llp(context.dp(17), context.dp(17), end = 6))
    text(label, sp = 13.5f, color = fgColor, tf = mediumTypeface(), maxLines = 1)
    setOnClickListener { onClick() }
}

internal fun createTonalButton(
    context: Context,
    palette: AppPalette,
    label: String,
    iconRes: Int? = null,
    onClick: () -> Unit
): LinearLayout = createPrimaryButton(context, palette, label, iconRes, palette.primaryContainer, palette.onPrimaryContainer, 14f, onClick)

internal fun createOutlinedButton(
    context: Context,
    palette: AppPalette,
    label: String,
    iconRes: Int? = null,
    radiusDp: Float = 20f,
    onClick: () -> Unit
): LinearLayout = context.hBox(Gravity.CENTER, context.llp(WRAP, WRAP)) {
    minimumHeight = context.dp(36)
    pad(14, 6)
    background = rippleOver(withAlpha(palette.primary, 0.16f), roundedDrawable(context, Color.TRANSPARENT, radiusDp, palette.outline, 1f))
    isClickable = true; isFocusable = true
    if (iconRes != null) icon(iconRes, 16, palette.primary, lp = context.llp(context.dp(16), context.dp(16), end = 6))
    text(label, sp = 13f, color = palette.primary, tf = mediumTypeface(), maxLines = 1)
    setOnClickListener { onClick() }
}

internal fun createTextButton(
    context: Context,
    palette: AppPalette,
    label: String,
    textColor: Int = palette.primary,
    onClick: () -> Unit
): TextView = TextView(context).apply {
    text = label
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
    setTextColor(textColor)
    typeface = mediumTypeface()
    gravity = Gravity.CENTER
    minimumHeight = context.dp(34)
    pad(10, 6)
    background = rippleOver(withAlpha(textColor, 0.16f), roundedDrawable(context, Color.TRANSPARENT, 12f))
    maxLines = 1
    isClickable = true; isFocusable = true
    setOnClickListener { onClick() }
}

internal fun createIconButton(
    context: Context,
    palette: AppPalette,
    iconRes: Int,
    contentDesc: String,
    sizeDp: Int = 36,
    iconDp: Int = 18,
    tint: Int = palette.onSurfaceVariant,
    bgColor: Int = Color.TRANSPARENT,
    onClick: () -> Unit
): FrameLayout = context.box(context.llp(context.dp(sizeDp), context.dp(sizeDp))) {
    background = rippleOver(withAlpha(tint, 0.2f), circleDrawable(context, bgColor))
    contentDescription = contentDesc
    isClickable = true; isFocusable = true
    icon(iconRes, iconDp, tint, lp = context.flp(context.dp(iconDp), context.dp(iconDp), Gravity.CENTER))
    setOnClickListener { onClick() }
}

internal fun createFilterChip(
    context: Context,
    palette: AppPalette,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
): TextView = TextView(context).apply {
    text = label
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
    gravity = Gravity.CENTER
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
    minimumHeight = context.dp(32)
    pad(12, 5)
    applyFilterChipStyle(this, palette, selected)
    isClickable = true; isFocusable = true
    setOnClickListener { onClick() }
}

internal fun applyFilterChipStyle(tv: TextView, palette: AppPalette, selected: Boolean) {
    tv.typeface = if (selected) mediumTypeface() else Typeface.DEFAULT
    tv.setTextColor(if (selected) palette.onPrimaryContainer else palette.onSurfaceVariant)
    tv.background = rippleOver(
        withAlpha(palette.primary, 0.18f),
        roundedDrawable(
            tv.context,
            if (selected) palette.primaryContainer else Color.TRANSPARENT,
            10f,
            if (selected) palette.primary else palette.outline,
            if (selected) 1.25f else 1f
        )
    )
}

internal fun createStyledEditText(
    context: Context,
    palette: AppPalette,
    hintText: String,
    initialText: String = "",
    singleLine: Boolean = true
): EditText = EditText(context).apply {
    hint = hintText
    setText(initialText)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    setTextColor(palette.onSurface)
    setHintTextColor(withAlpha(palette.onSurfaceVariant, 0.72f))
    isSingleLine = singleLine
    if (!singleLine) maxLines = 4
    pad(12, 10)
    minimumHeight = context.dp(44)
    val normalBg = roundedDrawable(context, palette.surfaceLow, 12f, palette.outline, 1f)
    val focusedBg = roundedDrawable(context, palette.surfaceLow, 12f, palette.primary, 1.5f)
    background = normalBg
    setOnFocusChangeListener { _, hasFocus -> background = if (hasFocus) focusedBg else normalBg }
}

internal class SwitchRowHolder(
    context: Context,
    palette: AppPalette,
    title: String,
    subtitle: String? = null,
    initialChecked: Boolean = false,
    onToggle: (Boolean) -> Unit
) {
    private var binding = false
    private val subtitleView: TextView?
    val switchView: Switch
    val root: LinearLayout

    init {
        var subTv: TextView? = null
        switchView = Switch(context).apply {
            isChecked = initialChecked
            themeSwitch(this, palette)
            setOnCheckedChangeListener { _, checked -> if (!binding) onToggle(checked) }
        }
        root = context.hBox(Gravity.CENTER_VERTICAL) {
            minimumHeight = context.dp(42)
            pad(0, 3)
            background = rippleOver(withAlpha(palette.primary, 0.10f), roundedDrawable(context, Color.TRANSPARENT, 8f))
            isClickable = true; isFocusable = true
            vBox(context.llp(0, WRAP, 1f, end = 10)) {
                text(title, sp = 14f, color = palette.onSurface, tf = mediumTypeface())
                if (subtitle != null) {
                    subTv = text(subtitle, sp = 12f, color = palette.onSurfaceVariant) { visible = subtitle.isNotBlank() }
                }
            }
            addView(switchView)
            setOnClickListener { switchView.toggle() }
        }
        subtitleView = subTv
    }

    fun bind(checked: Boolean, subtitleText: String? = null) {
        if (switchView.isChecked != checked) {
            binding = true; switchView.isChecked = checked; binding = false
        }
        if (subtitleText != null && subtitleView != null) {
            subtitleView.text = subtitleText
            subtitleView.visible = subtitleText.isNotBlank()
        }
    }
}

internal class StepperRowHolder(
    context: Context,
    palette: AppPalette,
    title: String,
    valueLabel: String,
    onDec: () -> Unit,
    onInc: () -> Unit
) {
    private val decBtn: TextView
    private val incBtn: TextView
    private val valueTv: TextView
    val root: LinearLayout

    init {
        fun stepBtn(glyph: String, onClick: () -> Unit) = TextView(context).apply {
            text = glyph; gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.DEFAULT_BOLD; setTextColor(palette.onSurface)
            layoutParams = context.llp(context.dp(32), context.dp(32))
            background = rippleOver(withAlpha(palette.primary, 0.16f), roundedDrawable(context, Color.TRANSPARENT, 8f))
            setOnClickListener { onClick() }
        }
        decBtn = stepBtn("−", onDec)
        incBtn = stepBtn("+", onInc)
        valueTv = TextView(context).apply {
            text = valueLabel; gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = mediumTypeface(); setTextColor(palette.onSurface)
            minWidth = context.dp(50); pad(4, 0); maxLines = 1
        }
        root = context.hBox(Gravity.CENTER_VERTICAL) {
            minimumHeight = context.dp(42); pad(0, 3)
            text(title, sp = 14f, color = palette.onSurface, tf = mediumTypeface(), lp = context.llp(0, WRAP, 1f, end = 10))
            hBox(Gravity.CENTER_VERTICAL, context.llp(WRAP, WRAP)) {
                pad(3)
                background = roundedDrawable(context, palette.surfaceHigh, 12f, withAlpha(palette.outlineVariant, 0.8f), 1f)
                addView(decBtn); addView(valueTv); addView(incBtn)
            }
        }
    }

    fun bind(label: String, canDec: Boolean = true, canInc: Boolean = true) {
        valueTv.text = label
        decBtn.isEnabled = canDec; decBtn.alpha = if (canDec) 1f else 0.35f
        incBtn.isEnabled = canInc; incBtn.alpha = if (canInc) 1f else 0.35f
    }
}

internal data class ThemedDialogHandle(val dialog: Dialog, val positiveButton: LinearLayout?)

private val activeDialogsByActivity = WeakHashMap<Activity, MutableSet<Dialog>>()

internal fun dismissActiveDialogs(activity: Activity) {
    val open = activeDialogsByActivity.remove(activity)?.toList().orEmpty()
    open.forEach { dlg ->
        if (dlg.isShowing) runCatching { dlg.dismiss() }
    }
}

private class MaxHeightScrollView(
    context: Context,
    private val maxHeightPx: Int
) : ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val capped = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.makeMeasureSpec(
                MeasureSpec.getSize(heightMeasureSpec).coerceAtMost(maxHeightPx),
                MeasureSpec.EXACTLY
            )
        } else {
            MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
        }
        super.onMeasure(widthMeasureSpec, capped)
    }
}

internal fun showThemedDialog(
    context: Context,
    palette: AppPalette,
    title: String,
    subtitle: String? = null,
    bodyView: View,
    scrollable: Boolean = true,
    positiveText: String? = null,
    positiveDestructive: Boolean = false,
    onPositive: ((Dialog) -> Unit)? = null,
    negativeText: String? = "Cancel",
    onNegative: ((Dialog) -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
): ThemedDialogHandle {
    val dialog = Dialog(context).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
    var posBtn: LinearLayout? = null
    val hostActivity = context as? Activity
    val maxBodyH = (context.resources.displayMetrics.heightPixels * 0.62f).roundToInt().coerceAtLeast(context.dp(220))

    val card = context.vBox {
        background = roundedDrawable(context, palette.surfaceHigh, 22f, withAlpha(palette.outline, 0.55f), 1f)
        pad(18, 18, 18, 14)
        text(title, sp = 17f, color = palette.onSurface, tf = mediumTypeface(), maxLines = 2)
        if (!subtitle.isNullOrBlank()) {
            text(subtitle, sp = 12f, color = palette.onSurfaceVariant, lp = context.llp(top = 2))
        }
        if (scrollable) {
            add(MaxHeightScrollView(context, maxBodyH), context.llp(MATCH, WRAP, top = 12, bottom = 12)) {
                addView(bodyView)
            }
        } else {
            box(context.llp(top = 12, bottom = 12)) { addView(bodyView) }
        }
        if (negativeText != null || positiveText != null) {
            hBox(Gravity.END or Gravity.CENTER_VERTICAL) {
                if (negativeText != null) {
                    add(createTextButton(context, palette, negativeText) {
                        if (onNegative != null) onNegative(dialog) else dialog.dismiss()
                    })
                }
                if (positiveText != null) {
                    posBtn = add(
                        createPrimaryButton(
                            context, palette, positiveText,
                            bgColor = if (positiveDestructive) palette.error else palette.primary,
                            fgColor = if (positiveDestructive) palette.onError else palette.onPrimary,
                            radiusDp = 12f
                        ) { if (onPositive != null) onPositive(dialog) else dialog.dismiss() },
                        context.llp(WRAP, WRAP, start = 8)
                    )
                }
            }
        }
    }

    dialog.setContentView(card)
    dialog.setOnDismissListener {
        hostActivity?.let { activeDialogsByActivity[it]?.remove(dialog) }
        onDismiss?.invoke()
    }
    if (hostActivity == null || (!hostActivity.isFinishing && !hostActivity.isDestroyed)) {
        hostActivity?.let { act ->
            activeDialogsByActivity.getOrPut(act) { Collections.newSetFromMap(WeakHashMap()) }.add(dialog)
        }
        dialog.show()
        val maxW = (context.resources.displayMetrics.widthPixels * 0.92f).roundToInt()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(maxW, WRAP)
        }
    }
    return ThemedDialogHandle(dialog, posBtn)
}
