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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import com.anu.dashboardwidget.model.WidgetAccentOption
import com.anu.dashboardwidget.model.WidgetFontFamily
import com.anu.dashboardwidget.model.WidgetTextStyle
import com.anu.dashboardwidget.model.WidgetThemeMode
import kotlin.math.roundToInt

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

fun colorLuminance(argb: Int): Double = ColorUtils.calculateLuminance(argb)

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
    val primary = if (!isDark && accent == WidgetAccentOption.MONO) {
        0xFF334155.toInt()
    } else {
        accent.colorArgb
    }
    val onPrimary = if (colorLuminance(primary) > 0.30) 0xFF0A0F1A.toInt() else Color.WHITE

    return if (isDark) {
        val bg = if (isAmoled) Color.BLACK else 0xFF0E121B.toInt()
        val surf = if (isAmoled) 0xFF090B10.toInt() else 0xFF141925.toInt()
        val surfLow = if (isAmoled) 0xFF07090D.toInt() else 0xFF121722.toInt()
        val surfMid = if (isAmoled) 0xFF0C0F16.toInt() else 0xFF171D2B.toInt()
        val surfHigh = if (isAmoled) 0xFF11151E.toInt() else 0xFF1D2434.toInt()
        val surfHighest = if (isAmoled) 0xFF171C28.toInt() else 0xFF242D40.toInt()
        AppPalette(
            isDark = true,
            isAmoled = isAmoled,
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = ColorUtils.compositeColors(withAlpha(primary, 0.24f), surf),
            onPrimaryContainer = 0xFFF8FAFC.toInt(),
            background = bg,
            surface = surf,
            surfaceLow = surfLow,
            surfaceMid = surfMid,
            surfaceHigh = surfHigh,
            surfaceHighest = surfHighest,
            onBackground = 0xFFF8FAFC.toInt(),
            onSurface = 0xFFF8FAFC.toInt(),
            onSurfaceVariant = 0xFF94A3B8.toInt(),
            outline = 0xFF2B3548.toInt(),
            outlineVariant = 0xFF1E2636.toInt(),
            error = 0xFFF87171.toInt(),
            onError = 0xFF1F0A0A.toInt(),
            errorContainer = 0xFF45161B.toInt(),
            onErrorContainer = 0xFFFECACA.toInt(),
            success = 0xFF34D399.toInt()
        )
    } else {
        val bg = 0xFFF4F7FC.toInt()
        val surf = Color.WHITE
        AppPalette(
            isDark = false,
            isAmoled = false,
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = ColorUtils.compositeColors(withAlpha(primary, 0.16f), surf),
            onPrimaryContainer = 0xFF0F172A.toInt(),
            background = bg,
            surface = surf,
            surfaceLow = 0xFFF8FAFD.toInt(),
            surfaceMid = 0xFFEEF3FA.toInt(),
            surfaceHigh = 0xFFE7EEF9.toInt(),
            surfaceHighest = 0xFFDFE8F5.toInt(),
            onBackground = 0xFF0F172A.toInt(),
            onSurface = 0xFF0F172A.toInt(),
            onSurfaceVariant = 0xFF475569.toInt(),
            outline = 0xFFCBD5E1.toInt(),
            outlineVariant = 0xFFE2E8F0.toInt(),
            error = 0xFFDC2626.toInt(),
            onError = Color.WHITE,
            errorContainer = 0xFFFEE2E2.toInt(),
            onErrorContainer = 0xFF7F1D1D.toInt(),
            success = 0xFF059669.toInt()
        )
    }
}

fun applySystemBarAppearance(activity: Activity, isDark: Boolean) {
    val window = activity.window ?: return
    val insets = WindowCompat.getInsetsController(window, window.decorView)
    insets.isAppearanceLightStatusBars = !isDark
    insets.isAppearanceLightNavigationBars = !isDark
}

internal fun Context.dp(value: Int): Int =
    (value * resources.displayMetrics.density).roundToInt()

internal fun Context.dpF(value: Float): Float =
    value * resources.displayMetrics.density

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
    val tl = context.dpF(tlDp)
    val tr = context.dpF(trDp)
    val br = context.dpF(brDp)
    val bl = context.dpF(blDp)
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

internal fun resolveWidgetTypeface(
    fontFamily: WidgetFontFamily,
    style: WidgetTextStyle
): Typeface {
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
    sw.thumbTintList = ColorStateList(
        states,
        intArrayOf(palette.onPrimary, if (palette.isDark) 0xFFCBD5E1.toInt() else Color.WHITE)
    )
    sw.trackTintList = ColorStateList(
        states,
        intArrayOf(palette.primary, withAlpha(palette.outline, 0.9f))
    )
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

internal fun createDivider(context: Context, palette: AppPalette, vMarginDp: Int = 4): View =
    View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.dp(1).coerceAtLeast(1)
        ).apply {
            topMargin = context.dp(vMarginDp)
            bottomMargin = context.dp(vMarginDp)
        }
        setBackgroundColor(withAlpha(palette.outlineVariant, 0.7f))
    }

internal fun createSectionCard(context: Context, palette: AppPalette, cornerDp: Float = 16f): LinearLayout =
    LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        background = roundedDrawable(
            context = context,
            fillColor = palette.surface,
            radiusDp = cornerDp,
            strokeColor = withAlpha(palette.outline, 0.5f),
            strokeWidthDp = 1f
        )
        val p = context.dp(14)
        setPadding(p, p, p, p)
    }

internal fun createSectionTitle(context: Context, palette: AppPalette, title: String): TextView =
    TextView(context).apply {
        text = title
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTextColor(palette.primary)
        typeface = mediumTypeface()
    }

internal fun createSubHeader(context: Context, palette: AppPalette, title: String): TextView =
    TextView(context).apply {
        text = title.uppercase()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        letterSpacing = 0.06f
        setTextColor(palette.primary)
        setTypeface(Typeface.DEFAULT_BOLD)
    }

internal fun createPrimaryButton(
    context: Context,
    palette: AppPalette,
    label: String,
    iconRes: Int? = null,
    bgColor: Int = palette.primary,
    fgColor: Int = palette.onPrimary,
    radiusDp: Float = 20f,
    onClick: () -> Unit
): LinearLayout = LinearLayout(context).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER
    minimumHeight = context.dp(40)
    setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
    background = rippleOver(
        withAlpha(fgColor, 0.22f),
        roundedDrawable(context, bgColor, radiusDp)
    )
    isClickable = true
    isFocusable = true
    if (iconRes != null) {
        addView(ImageView(context).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(fgColor)
            layoutParams = LinearLayout.LayoutParams(context.dp(17), context.dp(17)).apply {
                marginEnd = context.dp(6)
            }
        })
    }
    addView(TextView(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        setTextColor(fgColor)
        typeface = mediumTypeface()
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    })
    setOnClickListener { onClick() }
}

internal fun createTonalButton(
    context: Context,
    palette: AppPalette,
    label: String,
    iconRes: Int? = null,
    onClick: () -> Unit
): LinearLayout = createPrimaryButton(
    context = context,
    palette = palette,
    label = label,
    iconRes = iconRes,
    bgColor = palette.primaryContainer,
    fgColor = palette.onPrimaryContainer,
    radiusDp = 14f,
    onClick = onClick
)

internal fun createOutlinedButton(
    context: Context,
    palette: AppPalette,
    label: String,
    iconRes: Int? = null,
    radiusDp: Float = 20f,
    onClick: () -> Unit
): LinearLayout = LinearLayout(context).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER
    minimumHeight = context.dp(36)
    setPadding(context.dp(14), context.dp(6), context.dp(14), context.dp(6))
    background = rippleOver(
        withAlpha(palette.primary, 0.16f),
        roundedDrawable(context, Color.TRANSPARENT, radiusDp, strokeColor = palette.outline, strokeWidthDp = 1f)
    )
    isClickable = true
    isFocusable = true
    if (iconRes != null) {
        addView(ImageView(context).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(palette.primary)
            layoutParams = LinearLayout.LayoutParams(context.dp(16), context.dp(16)).apply {
                marginEnd = context.dp(6)
            }
        })
    }
    addView(TextView(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(palette.primary)
        typeface = mediumTypeface()
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    })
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
    setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
    background = rippleOver(withAlpha(textColor, 0.16f), roundedDrawable(context, Color.TRANSPARENT, 12f))
    maxLines = 1
    isClickable = true
    isFocusable = true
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
): FrameLayout = FrameLayout(context).apply {
    val sz = context.dp(sizeDp)
    layoutParams = LinearLayout.LayoutParams(sz, sz)
    background = rippleOver(withAlpha(tint, 0.2f), circleDrawable(context, bgColor))
    contentDescription = contentDesc
    isClickable = true
    isFocusable = true
    addView(ImageView(context).apply {
        setImageResource(iconRes)
        imageTintList = ColorStateList.valueOf(tint)
        layoutParams = FrameLayout.LayoutParams(context.dp(iconDp), context.dp(iconDp), Gravity.CENTER)
    })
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
    setPadding(context.dp(12), context.dp(5), context.dp(12), context.dp(5))
    applyFilterChipStyle(this, palette, selected)
    isClickable = true
    isFocusable = true
    setOnClickListener { onClick() }
}

internal fun applyFilterChipStyle(tv: TextView, palette: AppPalette, selected: Boolean) {
    val ctx = tv.context
    tv.typeface = if (selected) mediumTypeface() else Typeface.DEFAULT
    tv.setTextColor(if (selected) palette.onPrimaryContainer else palette.onSurfaceVariant)
    tv.background = rippleOver(
        withAlpha(palette.primary, 0.18f),
        roundedDrawable(
            context = ctx,
            fillColor = if (selected) palette.primaryContainer else Color.TRANSPARENT,
            radiusDp = 10f,
            strokeColor = if (selected) palette.primary else palette.outline,
            strokeWidthDp = if (selected) 1.25f else 1f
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
    setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
    minimumHeight = context.dp(44)
    val normalBg = roundedDrawable(context, palette.surfaceLow, 12f, palette.outline, 1f)
    val focusedBg = roundedDrawable(context, palette.surfaceLow, 12f, palette.primary, 1.5f)
    background = normalBg
    setOnFocusChangeListener { _, hasFocus ->
        background = if (hasFocus) focusedBg else normalBg
    }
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
    val titleView: TextView
    val subtitleView: TextView?
    val switchView: Switch
    val root: LinearLayout

    init {
        titleView = TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.onSurface)
            typeface = mediumTypeface()
        }
        subtitleView = if (subtitle != null) {
            TextView(context).apply {
                text = subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.onSurfaceVariant)
                visibility = if (subtitle.isBlank()) View.GONE else View.VISIBLE
            }
        } else null
        switchView = Switch(context).apply {
            isChecked = initialChecked
            themeSwitch(this, palette)
            setOnCheckedChangeListener { _, isChecked ->
                if (!binding) onToggle(isChecked)
            }
        }
        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = context.dp(10)
            }
            addView(titleView)
            subtitleView?.let { addView(it) }
        }
        root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(42)
            setPadding(0, context.dp(3), 0, context.dp(3))
            background = rippleOver(withAlpha(palette.primary, 0.10f), roundedDrawable(context, Color.TRANSPARENT, 8f))
            isClickable = true
            isFocusable = true
            addView(textCol)
            addView(switchView)
            setOnClickListener { switchView.toggle() }
        }
    }

    fun bind(checked: Boolean, subtitleText: String? = null) {
        if (switchView.isChecked != checked) {
            binding = true
            switchView.isChecked = checked
            binding = false
        }
        if (subtitleText != null && subtitleView != null) {
            subtitleView.text = subtitleText
            subtitleView.visibility = if (subtitleText.isBlank()) View.GONE else View.VISIBLE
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
        decBtn = TextView(context).apply {
            text = "−"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.onSurface)
            layoutParams = LinearLayout.LayoutParams(context.dp(32), context.dp(32))
            background = rippleOver(withAlpha(palette.primary, 0.16f), roundedDrawable(context, Color.TRANSPARENT, 8f))
            setOnClickListener { onDec() }
        }
        valueTv = TextView(context).apply {
            text = valueLabel
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = mediumTypeface()
            setTextColor(palette.onSurface)
            minWidth = context.dp(50)
            setPadding(context.dp(4), 0, context.dp(4), 0)
            maxLines = 1
        }
        incBtn = TextView(context).apply {
            text = "+"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.onSurface)
            layoutParams = LinearLayout.LayoutParams(context.dp(32), context.dp(32))
            background = rippleOver(withAlpha(palette.primary, 0.16f), roundedDrawable(context, Color.TRANSPARENT, 8f))
            setOnClickListener { onInc() }
        }
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(3), context.dp(3), context.dp(3), context.dp(3))
            background = roundedDrawable(context, palette.surfaceHigh, 12f, withAlpha(palette.outlineVariant, 0.8f), 1f)
            addView(decBtn)
            addView(valueTv)
            addView(incBtn)
        }
        root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(42)
            setPadding(0, context.dp(3), 0, context.dp(3))
            addView(TextView(context).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(palette.onSurface)
                typeface = mediumTypeface()
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = context.dp(10)
                }
            })
            addView(pill)
        }
    }

    fun bind(label: String, canDec: Boolean = true, canInc: Boolean = true) {
        valueTv.text = label
        decBtn.isEnabled = canDec
        decBtn.alpha = if (canDec) 1f else 0.35f
        incBtn.isEnabled = canInc
        incBtn.alpha = if (canInc) 1f else 0.35f
    }
}

internal data class ThemedDialogHandle(
    val dialog: Dialog,
    val positiveButton: LinearLayout?
)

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
    val dialog = Dialog(context)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

    val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedDrawable(
            context = context,
            fillColor = palette.surfaceHigh,
            radiusDp = 22f,
            strokeColor = withAlpha(palette.outline, 0.55f),
            strokeWidthDp = 1f
        )
        setPadding(context.dp(18), context.dp(18), context.dp(18), context.dp(14))
    }

    card.addView(TextView(context).apply {
        text = title
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setTextColor(palette.onSurface)
        typeface = mediumTypeface()
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    })
    if (!subtitle.isNullOrBlank()) {
        card.addView(TextView(context).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(2) }
        })
    }

    val bodyContainer: View = if (scrollable) {
        ScrollView(context).apply {
            isFillViewport = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                topMargin = context.dp(12)
                bottomMargin = context.dp(12)
            }
            addView(bodyView)
        }
    } else {
        FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = context.dp(12)
                bottomMargin = context.dp(12)
            }
            addView(bodyView)
        }
    }
    card.addView(bodyContainer)

    var posBtn: LinearLayout? = null
    if (negativeText != null || positiveText != null) {
        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        if (negativeText != null) {
            btnRow.addView(createTextButton(context, palette, negativeText) {
                if (onNegative != null) onNegative(dialog) else dialog.dismiss()
            })
        }
        if (positiveText != null) {
            posBtn = createPrimaryButton(
                context = context,
                palette = palette,
                label = positiveText,
                bgColor = if (positiveDestructive) palette.error else palette.primary,
                fgColor = if (positiveDestructive) palette.onError else palette.onPrimary,
                radiusDp = 12f
            ) {
                if (onPositive != null) onPositive(dialog) else dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = context.dp(8) }
            }
            btnRow.addView(posBtn)
        }
        card.addView(btnRow)
    }

    dialog.setContentView(card)
    if (onDismiss != null) {
        dialog.setOnDismissListener { onDismiss() }
    }
    dialog.show()
    val maxW = (context.resources.displayMetrics.widthPixels * 0.92f).roundToInt()
    val maxH = if (scrollable) {
        (context.resources.displayMetrics.heightPixels * 0.84f).roundToInt()
    } else {
        ViewGroup.LayoutParams.WRAP_CONTENT
    }
    dialog.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT)
        if (scrollable) {
            decorView.post {
                if (decorView.height > maxH) {
                    setLayout(maxW, maxH)
                }
            }
        }
    }
    return ThemedDialogHandle(dialog, posBtn)
}
