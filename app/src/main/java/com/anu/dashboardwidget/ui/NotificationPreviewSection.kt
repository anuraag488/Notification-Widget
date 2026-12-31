package com.anu.dashboardwidget.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.widget.WidgetTextStyler
import kotlin.math.min
import kotlin.math.roundToInt

private enum class NotificationPreviewStyle(val label: String) {
    STANDARD("Standard"),
    MESSAGING("Messaging"),
    BIG_PICTURE("Photo"),
    VIDEO_AUDIO("Video & Audio"),
    MEDIA("Media"),
    CALL("Call"),
    PROGRESS("Progress"),
    PINNED_RULE("Pinned Rule"),
    EMPTY("No Notifications")
}

private fun adjustPreviewBorderColor(colorArgb: Int, isLight: Boolean): Int {
    val hsv = FloatArray(3)
    Color.colorToHSV(colorArgb or (0xFF shl 24), hsv)
    if (isLight) {
        hsv[2] = hsv[2].coerceAtMost(0.76f)
        if (hsv[1] > 0.15f) hsv[1] = hsv[1].coerceAtLeast(0.45f)
    } else {
        hsv[2] = hsv[2].coerceAtLeast(0.56f)
        if (hsv[1] > 0.15f) hsv[1] = hsv[1].coerceAtLeast(0.38f)
    }
    return Color.HSVToColor(0xFF, hsv)
}

internal class NotificationPreviewController(
    private val context: Context,
    private val palette: AppPalette
) {
    private var selectedStyle = NotificationPreviewStyle.STANDARD
    private var previewLightInSystem = !isSystemDarkTheme(context)
    private var previewChatExpanded = false
    private var lastSettings: DashboardSettings? = null

    private val modeToggleBtn: TextView
    private val modeBadgeTv: TextView
    private val chipViews = LinkedHashMap<NotificationPreviewStyle, TextView>()
    private val backdropBox: FrameLayout
    val root: LinearLayout = createSectionCard(context, palette)

    init {
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(createSectionTitle(context, palette, "Notification Card Preview"))
            addView(TextView(context).apply {
                text = "Preview how your colors, sizes & layout look for each style"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.onSurfaceVariant)
            })
        }
        modeToggleBtn = createTextButton(context, palette, "Dark") {
            previewLightInSystem = !previewLightInSystem
            lastSettings?.let { renderPreview(it) }
        }
        modeBadgeTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.onSurfaceVariant)
            setPadding(context.dp(8), 0, 0, 0)
        }
        headerRow.addView(titleCol)
        headerRow.addView(modeToggleBtn)
        headerRow.addView(modeBadgeTv)
        root.addView(headerRow)

        val chipRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        NotificationPreviewStyle.entries.forEach { style ->
            val chip = createFilterChip(context, palette, style.label, style == selectedStyle) {
                selectedStyle = style
                previewChatExpanded = false
                updateChipStyles()
                lastSettings?.let { renderPreview(it) }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = context.dp(6) }
            }
            chipViews[style] = chip
            chipRow.addView(chip)
        }
        root.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = context.dp(10)
                bottomMargin = context.dp(10)
            }
            addView(chipRow)
        })

        backdropBox = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(backdropBox)
    }

    private fun updateChipStyles() {
        chipViews.forEach { (style, tv) ->
            applyFilterChipStyle(tv, palette, style == selectedStyle)
        }
    }

    fun bind(settings: DashboardSettings) {
        lastSettings = settings
        renderPreview(settings)
    }

    private fun renderPreview(settings: DashboardSettings) {
        val isLight = when (settings.themeMode) {
            WidgetThemeMode.LIGHT -> true
            WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> false
            WidgetThemeMode.SYSTEM -> previewLightInSystem
        }
        if (settings.themeMode == WidgetThemeMode.SYSTEM) {
            modeToggleBtn.visibility = View.VISIBLE
            modeToggleBtn.text = if (isLight) "Light" else "Dark"
            modeBadgeTv.visibility = View.GONE
        } else {
            modeToggleBtn.visibility = View.GONE
            modeBadgeTv.visibility = View.VISIBLE
            modeBadgeTv.text = settings.themeMode.label
        }

        val scheme = settings.activeColors(isLight)
        val accentColor = settings.accentOption.colorArgb
        val titleColor = scheme.notifTitleColorArgb ?: if (isLight) Color.BLACK else Color.WHITE
        val bodyColor = scheme.notifBodyColorArgb ?: if (isLight) Color.BLACK else Color.WHITE
        val metaColor = scheme.notifMetaColorArgb ?: if (isLight) Color.BLACK else Color.WHITE
        val actionColor = scheme.notifActionTextColorArgb ?: if (isLight) Color.BLACK else Color.WHITE
        val emptyColor = scheme.emptyNotifsColorArgb ?: if (isLight) Color.BLACK else Color.WHITE
        val cardFillColor = withAlpha(
            scheme.cardBgColorArgb
                ?: if (isLight) Color.WHITE else if (settings.themeMode == WidgetThemeMode.AMOLED) 0xFF11141C.toInt() else 0xFF1E2534.toInt(),
            settings.cardOpacityPercent.coerceIn(0, 100) / 100f
        )
        val widgetBaseBg = scheme.widgetBgColorArgb
            ?: if (isLight) 0xFFF4F7FC.toInt() else if (settings.themeMode == WidgetThemeMode.AMOLED) Color.BLACK else 0xFF141822.toInt()
        val widgetBgAlpha = settings.backgroundOpacityPercent.coerceIn(0, 100) / 100f

        val wallpaperGrad = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (isLight) intArrayOf(0xFFCBD5E1.toInt(), 0xFFE2E8F0.toInt())
            else intArrayOf(0xFF090D16.toInt(), 0xFF172033.toInt())
        ).apply {
            cornerRadius = context.dpF(settings.cornerRadiusDp.toFloat())
        }
        backdropBox.background = wallpaperGrad
        backdropBox.removeAllViews()

        val outerContainer = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            if (settings.showWidgetBackground) {
                val borderCol = if (settings.showWidgetBorder) {
                    withAlpha(if (isLight) 0xFF0F172A.toInt() else Color.WHITE, 0x36 / 255f)
                } else null
                background = roundedDrawable(
                    context = context,
                    fillColor = withAlpha(widgetBaseBg, widgetBgAlpha),
                    radiusDp = settings.cornerRadiusDp.toFloat(),
                    strokeColor = borderCol,
                    strokeWidthDp = 1f
                )
            }
            val padH = context.dp(settings.widgetPaddingHorizontalDp)
            val padV = context.dp(settings.widgetPaddingVerticalDp)
            setPadding(padH, padV, padH, padV)
        }

        if (selectedStyle == NotificationPreviewStyle.EMPTY) {
            val emptyMsg = settings.emptyNotifsText.trim()
            if (emptyMsg.isNotEmpty()) {
                outerContainer.addView(TextView(context).apply {
                    text = emptyMsg
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.emptyNotifsTextSp.toFloat())
                    typeface = resolveWidgetTypeface(settings.widgetFontFamily, settings.emptyNotifsStyle)
                    setTextColor(emptyColor)
                    gravity = Gravity.CENTER
                    setPadding(0, context.dp(18), 0, context.dp(18))
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                })
            } else {
                outerContainer.addView(View(context).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        context.dp(48)
                    )
                })
            }
        } else {
            outerContainer.addView(
                buildPreviewCard(
                    style = selectedStyle,
                    settings = settings,
                    isLight = isLight,
                    cardFillColor = cardFillColor,
                    accentColor = accentColor,
                    titleColor = titleColor,
                    bodyColor = bodyColor,
                    metaColor = metaColor,
                    actionColor = actionColor
                )
            )
        }

        backdropBox.addView(outerContainer)
    }

    private fun buildPreviewCard(
        style: NotificationPreviewStyle,
        settings: DashboardSettings,
        isLight: Boolean,
        cardFillColor: Int,
        accentColor: Int,
        titleColor: Int,
        bodyColor: Int,
        metaColor: Int,
        actionColor: Int
    ): LinearLayout {
        val fullText = settings.showFullNotificationText
        val font = settings.widgetFontFamily
        val isLeftPill = settings.quickPillPosition == QuickPillPosition.LEFT
        val hasCustomMeta = settings.activeColors(isLight).notifMetaColorArgb != null

        val sampleAccentArgb = when (style) {
            NotificationPreviewStyle.STANDARD -> 0xFFEA4335.toInt()
            NotificationPreviewStyle.MESSAGING -> 0xFF25D366.toInt()
            NotificationPreviewStyle.BIG_PICTURE -> 0xFF38BDF8.toInt()
            NotificationPreviewStyle.VIDEO_AUDIO -> 0xFF8B5CF6.toInt()
            NotificationPreviewStyle.MEDIA -> 0xFF1DB954.toInt()
            NotificationPreviewStyle.CALL -> 0xFF16A34A.toInt()
            NotificationPreviewStyle.PROGRESS -> settings.accentOption.colorArgb
            NotificationPreviewStyle.PINNED_RULE -> 0xFFF59E0B.toInt()
            NotificationPreviewStyle.EMPTY -> settings.accentOption.colorArgb
        }
        val borderColor = adjustPreviewBorderColor(sampleAccentArgb, isLight)
        val canDismiss = style != NotificationPreviewStyle.MEDIA &&
            style != NotificationPreviewStyle.CALL &&
            style != NotificationPreviewStyle.PROGRESS

        val appHeader = when (style) {
            NotificationPreviewStyle.STANDARD -> "Mail • Inbox"
            NotificationPreviewStyle.MESSAGING -> "Messages • 4 msgs"
            NotificationPreviewStyle.BIG_PICTURE -> "Photos • Shared"
            NotificationPreviewStyle.VIDEO_AUDIO -> "Chats"
            NotificationPreviewStyle.MEDIA -> "Music"
            NotificationPreviewStyle.CALL -> "Call • Phone"
            NotificationPreviewStyle.PROGRESS -> "Downloads"
            NotificationPreviewStyle.PINNED_RULE -> "★ Bank Alerts"
            NotificationPreviewStyle.EMPTY -> ""
        }
        val appHeaderColor = if (!hasCustomMeta && (style == NotificationPreviewStyle.PINNED_RULE || style == NotificationPreviewStyle.CALL)) {
            borderColor
        } else {
            metaColor
        }
        val headerTime = when (style) {
            NotificationPreviewStyle.CALL -> "00:18"
            NotificationPreviewStyle.PROGRESS -> "00:42"
            else -> "11:45"
        }
        val isChronoTime = style == NotificationPreviewStyle.CALL || style == NotificationPreviewStyle.PROGRESS

        val title = when (style) {
            NotificationPreviewStyle.STANDARD -> "Flight Confirmation — AI 472"
            NotificationPreviewStyle.MESSAGING -> "Weekend Trip"
            NotificationPreviewStyle.BIG_PICTURE -> "Riya"
            NotificationPreviewStyle.VIDEO_AUDIO -> "Dev"
            NotificationPreviewStyle.MEDIA -> "Midnight City"
            NotificationPreviewStyle.CALL -> "Aarav Sharma"
            NotificationPreviewStyle.PROGRESS -> "Downloading system-update.zip"
            NotificationPreviewStyle.PINNED_RULE -> "Verification Code"
            NotificationPreviewStyle.EMPTY -> ""
        }
        val body = when (style) {
            NotificationPreviewStyle.STANDARD -> "Boarding starts at 06:15 from Gate 4B. Web check-in is now open — tap to view your boarding pass."
            NotificationPreviewStyle.MESSAGING -> ""
            NotificationPreviewStyle.BIG_PICTURE -> "Sunset from the hilltop viewpoint!"
            NotificationPreviewStyle.VIDEO_AUDIO -> "▶ Video (0:18)\n\n♪ Audio (0:24)"
            NotificationPreviewStyle.MEDIA -> "M83 • Hurry Up, We're Dreaming"
            NotificationPreviewStyle.CALL -> "Incoming voice call"
            NotificationPreviewStyle.PROGRESS -> "142 MB of 210 MB • 12s remaining"
            NotificationPreviewStyle.PINNED_RULE -> "Your one-time login code is 482910. Valid for 5 minutes."
            NotificationPreviewStyle.EMPTY -> ""
        }
        val isMultiMessage = style == NotificationPreviewStyle.MESSAGING || style == NotificationPreviewStyle.VIDEO_AUDIO
        val standardActions: List<Pair<String, Int?>> = when (style) {
            NotificationPreviewStyle.STANDARD -> listOf("Reply" to R.drawable.ic_send, "Archive" to R.drawable.ic_delete, "Mark read" to R.drawable.ic_check)
            NotificationPreviewStyle.MESSAGING -> listOf("Reply" to R.drawable.ic_send, "Mark as read" to R.drawable.ic_check)
            NotificationPreviewStyle.BIG_PICTURE -> listOf("Reply" to R.drawable.ic_send, "Like" to R.drawable.ic_media_favorite)
            NotificationPreviewStyle.VIDEO_AUDIO -> listOf("Reply" to R.drawable.ic_send, "Mute" to R.drawable.ic_snooze)
            NotificationPreviewStyle.PROGRESS -> listOf("Pause" to R.drawable.ic_media_pause, "Cancel" to R.drawable.ic_close)
            NotificationPreviewStyle.PINNED_RULE -> listOf("Copy OTP" to R.drawable.ic_copy, "Mark read" to R.drawable.ic_check)
            else -> emptyList()
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            background = roundedDrawable(
                context = context,
                fillColor = cardFillColor,
                radiusDp = settings.cardCornerRadiusDp.toFloat(),
                strokeColor = borderColor,
                strokeWidthDp = 1.5f
            )
            val padH = context.dp(settings.notifCardPaddingHorizontalDp)
            val padV = context.dp(settings.notifCardPaddingVerticalDp)
            setPadding(padH, padV, padH, padV)
        }

        fun buildQuickPill(): LinearLayout {
            val pillBgColor = withAlpha(if (isLight) 0xFF0F172A.toInt() else Color.WHITE, 0x20 / 255f)
            val snoozeTint = if (isLight) 0xFF475569.toInt() else 0xFFCBD5E1.toInt()
            val dismissTint = if (isLight) 0xFFDC2626.toInt() else 0xFFFCA5A5.toInt()
            val btnPx = context.dp(settings.notifQuickPillIconSizeDp)
            val iconPx = context.dpF(settings.notifQuickPillIconSizeDp * 0.65f).roundToInt()

            fun iconSlot(res: Int, tint: Int): FrameLayout = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(btnPx, btnPx)
                addView(ImageView(context).apply {
                    setImageResource(res)
                    imageTintList = ColorStateList.valueOf(tint)
                    layoutParams = FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER)
                })
            }

            return LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(4), context.dp(2), context.dp(4), context.dp(2))
                background = roundedDrawable(context, pillBgColor, settings.notifQuickPillCornerRadiusDp.toFloat())
                if (isLeftPill) {
                    addView(iconSlot(R.drawable.ic_close, dismissTint))
                    if (settings.showSnoozeButton) addView(iconSlot(R.drawable.ic_snooze, snoozeTint))
                } else {
                    if (settings.showSnoozeButton) addView(iconSlot(R.drawable.ic_snooze, snoozeTint))
                    addView(iconSlot(R.drawable.ic_close, dismissTint))
                }
            }
        }

        // Header Row
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        if (isLeftPill && canDismiss) {
            headerRow.addView(buildQuickPill().apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = context.dp(6) }
            })
        }
        val appIconPx = context.dp(settings.notifAppIconSizeDp)
        val innerIconPx = context.dpF(settings.notifAppIconSizeDp * 0.62f).roundToInt()
        headerRow.addView(FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(appIconPx, appIconPx).apply {
                marginEnd = context.dp(6)
            }
            background = circleDrawable(context, withAlpha(borderColor, 0.22f))
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_notifications)
                imageTintList = ColorStateList.valueOf(borderColor)
                layoutParams = FrameLayout.LayoutParams(innerIconPx, innerIconPx, Gravity.CENTER)
            })
        })
        headerRow.addView(TextView(context).apply {
            text = appHeader
            setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.notifMetaTextSp.toFloat())
            typeface = resolveWidgetTypeface(font, settings.notifMetaStyle)
            setTextColor(appHeaderColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = context.dp(4)
            }
        })
        headerRow.addView(TextView(context).apply {
            text = headerTime
            setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.notifMetaTextSp.toFloat())
            typeface = resolveWidgetTypeface(font, settings.notifMetaStyle)
            setTextColor(if (isChronoTime && !hasCustomMeta) borderColor else metaColor)
            maxLines = 1
        })
        if (!isLeftPill && canDismiss) {
            headerRow.addView(buildQuickPill().apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = context.dp(6) }
            })
        }
        card.addView(headerRow)

        // Body Row + Optional Large Icon
        val bodyRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(4) }
        }
        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.notifTitleTextSp.toFloat())
            typeface = resolveWidgetTypeface(font, settings.notifTitleStyle)
            setTextColor(titleColor)
            maxLines = if (fullText) 6 else 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (style != NotificationPreviewStyle.MESSAGING && body.isNotBlank()) {
            textCol.addView(TextView(context).apply {
                text = body
                setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.notifBodyTextSp.toFloat())
                typeface = resolveWidgetTypeface(font, settings.notifBodyStyle)
                setTextColor(bodyColor)
                maxLines = if (fullText) 40 else if (isMultiMessage) 4 else 2
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(context.dpF(1.5f), 1f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = context.dp(2) }
            })
        }
        bodyRow.addView(textCol)
        if (style == NotificationPreviewStyle.MEDIA ||
            style == NotificationPreviewStyle.CALL ||
            style == NotificationPreviewStyle.BIG_PICTURE
        ) {
            bodyRow.addView(
                buildLargeAvatar(
                    sizeDp = settings.notifLargeIconSizeDp,
                    isMedia = style == NotificationPreviewStyle.MEDIA,
                    initials = if (style == NotificationPreviewStyle.BIG_PICTURE) "RI" else "AS",
                    accent = borderColor
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        context.dp(settings.notifLargeIconSizeDp),
                        context.dp(settings.notifLargeIconSizeDp)
                    ).apply { marginStart = context.dp(8) }
                }
            )
        }
        card.addView(bodyRow)

        // Chat bubbles for MessagingStyle
        if (style == NotificationPreviewStyle.MESSAGING) {
            card.addView(
                buildChatBubblesPreview(
                    settings = settings,
                    isLight = isLight,
                    expanded = fullText || previewChatExpanded,
                    bodyColor = bodyColor,
                    metaColor = metaColor,
                    accentColor = accentColor
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = context.dp(5) }
                }
            )
        }

        // Big Picture / Video Thumbnail
        if (style == NotificationPreviewStyle.BIG_PICTURE || style == NotificationPreviewStyle.VIDEO_AUDIO) {
            card.addView(
                BigPicturePreviewView(
                    context = context,
                    maxHeightDp = settings.notifBigPictureHeightDp,
                    showPlayBadge = style == NotificationPreviewStyle.VIDEO_AUDIO
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = context.dp(6) }
                }
            )
        }

        // Progress Bar (Media / Progress)
        if (style == NotificationPreviewStyle.MEDIA || style == NotificationPreviewStyle.PROGRESS) {
            val pct = if (style == NotificationPreviewStyle.MEDIA) 43 else 68
            val startLbl = if (style == NotificationPreviewStyle.MEDIA) "Playing • 1:42" else "68%"
            val endLbl = if (style == NotificationPreviewStyle.MEDIA) "3:58" else "68/100"
            val progCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = context.dp(6) }
            }
            progCol.addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = pct
                progressTintList = ColorStateList.valueOf(accentColor)
                progressBackgroundTintList = ColorStateList.valueOf(0x3394A3B8)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    context.dp(5)
                )
            })
            val lblSp = (settings.notifMetaTextSp - 0.5f).coerceAtLeast(8f)
            progCol.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = context.dp(2) }
                addView(TextView(context).apply {
                    text = startLbl
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, lblSp)
                    setTextColor(metaColor)
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(TextView(context).apply {
                    text = endLbl
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, lblSp)
                    setTextColor(metaColor)
                    maxLines = 1
                })
            })
            card.addView(progCol)
        }

        // Media Controls Bar
        if (style == NotificationPreviewStyle.MEDIA && settings.showNotificationActions) {
            val pillBg = if (isLight) 0x1A0F172A else 0x26FFFFFF
            val baseDp = settings.mediaControlIconSizeDp
            val playDp = (baseDp + 4).coerceIn(24, 48)
            val icons = listOf(
                R.drawable.ic_media_prev to baseDp,
                R.drawable.ic_media_pause to playDp,
                R.drawable.ic_media_next to baseDp,
                R.drawable.ic_media_favorite to baseDp,
                R.drawable.ic_media_shuffle to baseDp
            )
            val mediaRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = context.dp(6) }
            }
            icons.forEach { (resId, sz) ->
                val szPx = context.dp(sz)
                val inner = context.dpF(sz * 0.56f).roundToInt()
                mediaRow.addView(FrameLayout(context).apply {
                    layoutParams = LinearLayout.LayoutParams(szPx, szPx).apply { marginEnd = context.dp(6) }
                    background = circleDrawable(context, pillBg)
                    addView(ImageView(context).apply {
                        setImageResource(resId)
                        imageTintList = ColorStateList.valueOf(actionColor)
                        layoutParams = FrameLayout.LayoutParams(inner, inner, Gravity.CENTER)
                    })
                })
            }
            card.addView(mediaRow)
        }

        // CallStyle Buttons
        if (style == NotificationPreviewStyle.CALL) {
            val callRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = context.dp(6) }
            }
            fun callBtn(label: String, iconRes: Int, bgColor: Int): LinearLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(context.dp(8), context.dp(6), context.dp(8), context.dp(6))
                background = roundedDrawable(context, bgColor, 999f)
                addView(ImageView(context).apply {
                    setImageResource(iconRes)
                    imageTintList = ColorStateList.valueOf(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(context.dp(14), context.dp(14)).apply {
                        marginEnd = context.dp(5)
                    }
                })
                addView(TextView(context).apply {
                    text = label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.notifActionTextSp.toFloat())
                    typeface = resolveWidgetTypeface(font, settings.notifActionStyle)
                    setTextColor(Color.WHITE)
                    maxLines = 1
                })
            }
            callRow.addView(callBtn("Answer", R.drawable.ic_call_answer, 0xFF16A34A.toInt()).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = context.dp(3)
                }
            })
            callRow.addView(callBtn("Decline", R.drawable.ic_call_end, 0xFFDC2626.toInt()).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = context.dp(3)
                }
            })
            card.addView(callRow)
        }

        // Standard Actions Row
        if (settings.showNotificationActions && standardActions.isNotEmpty()) {
            card.addView(View(context).apply {
                setBackgroundColor(if (isLight) 0x220F172A else 0x26FFFFFF)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    context.dp(1).coerceAtLeast(1)
                ).apply {
                    topMargin = context.dp(5)
                    bottomMargin = context.dp(2)
                }
            })
            val actRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val actionIconPx = context.dp(settings.notifActionIconSizeDp)
            val padVPx = context.dp(settings.notifActionRowPaddingVerticalDp)
            standardActions.forEachIndexed { idx, (label, iconRes) ->
                if (idx > 0) {
                    actRow.addView(TextView(context).apply {
                        text = "•"
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.notifActionTextSp.toFloat())
                        setTextColor(withAlpha(metaColor, 0.60f))
                        setPadding(context.dp(3), 0, context.dp(3), 0)
                    })
                }
                actRow.addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(context.dp(6), padVPx, context.dp(6), padVPx)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    if (settings.showNotificationActionIcons && iconRes != null) {
                        addView(ImageView(context).apply {
                            setImageResource(iconRes)
                            imageTintList = ColorStateList.valueOf(actionColor)
                            layoutParams = LinearLayout.LayoutParams(actionIconPx, actionIconPx).apply {
                                marginEnd = context.dp(4)
                            }
                        })
                    }
                    addView(TextView(context).apply {
                        text = label
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.notifActionTextSp.toFloat())
                        typeface = resolveWidgetTypeface(font, settings.notifActionStyle)
                        setTextColor(actionColor)
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                })
            }
            card.addView(actRow)
        }

        return card
    }

    private fun buildChatBubblesPreview(
        settings: DashboardSettings,
        isLight: Boolean,
        expanded: Boolean,
        bodyColor: Int,
        metaColor: Int,
        accentColor: Int
    ): LinearLayout {
        data class SampleBubble(
            val sender: String,
            val text: String,
            val time: String,
            val isSelf: Boolean,
            val attachmentLabel: String? = null
        )
        val sample = listOf(
            SampleBubble("Riya", "Are we still leaving at 7 AM?", "11:41", false),
            SampleBubble("Riya", "I'll bring coffee for everyone", "11:42", false),
            SampleBubble("Dev", "Packed the tent and snacks", "11:44", false, attachmentLabel = "Photo"),
            SampleBubble("You", "Yep, see you both at the gate!", "11:45", true)
        )
        val filtered = if (settings.hideSelfMessages) sample.filterNot { it.isSelf }.ifEmpty { sample } else sample
        val hiddenCount = (filtered.size - 3).coerceAtLeast(0)
        val visible = if (expanded || hiddenCount == 0) filtered else filtered.takeLast(3)
        val font = settings.widgetFontFamily
        val headerSp = (settings.notifMetaTextSp - 0.5f).coerceAtLeast(9f)
        val timeSp = (settings.notifMetaTextSp - 1.5f).coerceAtLeast(8.5f)
        val chipFill = if (isLight) 0x162563EB else 0x245B9BFF
        val chipBorder = if (isLight) 0x4D2563EB else 0x5C5B9BFF
        val inFill = if (isLight) 0x120F172A else 0x1AFFFFFF
        val inBorder = if (isLight) 0x260F172A else 0x2AFFFFFF
        val outFill = if (isLight) 0x1F2563EB else 0x305B9BFF
        val outBorder = if (isLight) 0x592563EB else 0x6B5B9BFF
        val avatarDp = (settings.notifAppIconSizeDp * 0.95f).coerceIn(16f, 28f)
        val avatarPx = context.dpF(avatarDp).roundToInt()

        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        if (!settings.showFullNotificationText && hiddenCount > 0) {
            col.addView(TextView(context).apply {
                text = if (expanded) "Show fewer messages" else "Show $hiddenCount earlier message${if (hiddenCount == 1) "" else "s"}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, headerSp)
                typeface = resolveWidgetTypeface(font, settings.notifMetaStyle)
                setTextColor(accentColor)
                setPadding(context.dp(10), context.dp(3), context.dp(10), context.dp(3))
                background = roundedDrawable(context, chipFill, 999f, chipBorder, 0.75f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = context.dp(4) }
                setOnClickListener {
                    previewChatExpanded = !previewChatExpanded
                    lastSettings?.let { renderPreview(it) }
                }
            })
        }

        visible.forEachIndexed { idx, msg ->
            val prev = visible.getOrNull(idx - 1)
            val next = visible.getOrNull(idx + 1)
            val isCont = prev != null && prev.isSelf == msg.isSelf && prev.sender.equals(msg.sender, ignoreCase = true)
            val isLast = next == null || next.isSelf != msg.isSelf || !next.sender.equals(msg.sender, ignoreCase = true)
            val showTime = settings.showMessageTimestamps && (isLast || msg.time != next?.time)
            val senderColor = if (msg.isSelf) accentColor else WidgetTextStyler.senderColorForName(msg.sender, isLight)
            val topGapPx = when {
                idx == 0 -> 0
                isCont -> context.dp(3)
                else -> context.dp(6)
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = if (msg.isSelf) (Gravity.END or Gravity.TOP) else (Gravity.START or Gravity.TOP)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setPadding(
                    if (msg.isSelf) context.dp(24) else 0,
                    topGapPx,
                    if (msg.isSelf) 0 else context.dp(14),
                    0
                )
            }

            if (!msg.isSelf) {
                if (isCont) {
                    row.addView(View(context).apply {
                        layoutParams = LinearLayout.LayoutParams(avatarPx + context.dp(6), 1)
                    })
                } else {
                    row.addView(FrameLayout(context).apply {
                        layoutParams = LinearLayout.LayoutParams(avatarPx, avatarPx).apply {
                            topMargin = context.dp(2)
                            marginEnd = context.dp(6)
                        }
                        background = circleDrawable(context, withAlpha(senderColor, 0.22f))
                        addView(TextView(context).apply {
                            text = msg.sender.take(1).uppercase()
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, (avatarDp * 0.48f).coerceIn(8.5f, 13f))
                            typeface = Typeface.DEFAULT_BOLD
                            setTextColor(senderColor)
                            gravity = Gravity.CENTER
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        })
                    })
                }
            }

            val bubble = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = if (msg.isSelf) Gravity.END else Gravity.START
                setPadding(context.dp(9), context.dp(5), context.dp(9), context.dp(5))
                background = if (msg.isSelf) {
                    roundedCornersDrawable(context, outFill, 14f, if (isCont) 7f else 14f, 4f, 14f, outBorder, 0.75f)
                } else {
                    roundedCornersDrawable(context, inFill, if (isCont) 7f else 4f, 14f, 14f, 14f, inBorder, 0.75f)
                }
            }
            if (!isCont) {
                bubble.addView(TextView(context).apply {
                    text = if (msg.isSelf) "You" else msg.sender
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, headerSp)
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(senderColor)
                    maxLines = 1
                })
            }
            if (!msg.attachmentLabel.isNullOrBlank()) {
                bubble.addView(TextView(context).apply {
                    text = msg.attachmentLabel
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, headerSp)
                    typeface = resolveWidgetTypeface(font, settings.notifMetaStyle)
                    setTextColor(accentColor)
                    setPadding(context.dp(8), context.dp(2), context.dp(8), context.dp(2))
                    background = roundedDrawable(context, chipFill, 999f, chipBorder, 0.75f)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = context.dp(2) }
                })
            }
            if (msg.text.isNotBlank()) {
                bubble.addView(TextView(context).apply {
                    text = msg.text
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.notifBodyTextSp.toFloat())
                    typeface = resolveWidgetTypeface(font, settings.notifBodyStyle)
                    setTextColor(bodyColor)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = context.dp(1) }
                })
            }
            if (showTime) {
                bubble.addView(TextView(context).apply {
                    text = msg.time
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, timeSp)
                    typeface = resolveWidgetTypeface(font, settings.notifMetaStyle)
                    setTextColor(withAlpha(metaColor, 0.72f))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = context.dp(2) }
                })
            }
            row.addView(bubble)
            col.addView(row)
        }
        return col
    }

    private fun buildLargeAvatar(sizeDp: Int, isMedia: Boolean, initials: String, accent: Int): FrameLayout {
        val grad = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (isMedia) intArrayOf(0xFF1E1B4B.toInt(), accent)
            else intArrayOf(0xFF0F766E.toInt(), 0xFF2DD4BF.toInt())
        ).apply {
            cornerRadius = context.dpF(if (isMedia) 8f else 999f)
        }
        return FrameLayout(context).apply {
            background = grad
            if (isMedia) {
                val iconPx = context.dpF(sizeDp * 0.48f).roundToInt()
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_media_play)
                    imageTintList = ColorStateList.valueOf(withAlpha(Color.WHITE, 0.9f))
                    layoutParams = FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER)
                })
            } else {
                addView(TextView(context).apply {
                    text = initials
                    setTextColor(Color.WHITE)
                    typeface = Typeface.DEFAULT_BOLD
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, (sizeDp * 0.34f).coerceIn(10f, 20f))
                    gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                })
            }
        }
    }
}

private class BigPicturePreviewView(
    context: Context,
    private val maxHeightDp: Int,
    private val showPlayBadge: Boolean
) : View(context) {
    private val rect = RectF()
    private val clipPath = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ridgePath = Path()
    private val cornerPx = context.dpF(8f)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availW = MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(context.dp(120))
        val aspect = 16f / 9f
        val maxH = context.dp(maxHeightDp)
        val fitH = min((availW / aspect).roundToInt(), maxH).coerceAtLeast(context.dp(48))
        setMeasuredDimension(availW, fitH)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val totalW = width.toFloat()
        val h = height.toFloat()
        if (totalW <= 0f || h <= 0f) return
        val drawW = min(totalW, h * (16f / 9f))
        val left = (totalW - drawW) * 0.5f
        rect.set(left, 0f, left + drawW, h)
        clipPath.reset()
        clipPath.addRoundRect(rect, cornerPx, cornerPx, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(clipPath)
        paint.shader = LinearGradient(
            left, 0f, left, h,
            intArrayOf(0xFF1D4ED8.toInt(), 0xFF7C3AED.toInt(), 0xFFF97316.toInt()),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(rect, paint)
        paint.shader = null

        paint.color = 0xFFFDE047.toInt()
        canvas.drawCircle(left + drawW * 0.72f, h * 0.34f, min(drawW, h) * 0.16f, paint)

        ridgePath.reset()
        ridgePath.moveTo(left, h * 0.74f)
        ridgePath.lineTo(left + drawW * 0.28f, h * 0.48f)
        ridgePath.lineTo(left + drawW * 0.58f, h * 0.68f)
        ridgePath.lineTo(left + drawW * 0.85f, h * 0.52f)
        ridgePath.lineTo(left + drawW, h * 0.66f)
        ridgePath.lineTo(left + drawW, h)
        ridgePath.lineTo(left, h)
        ridgePath.close()
        paint.color = 0xFF312E81.toInt()
        canvas.drawPath(ridgePath, paint)

        ridgePath.reset()
        ridgePath.moveTo(left, h * 0.84f)
        ridgePath.lineTo(left + drawW * 0.38f, h * 0.66f)
        ridgePath.lineTo(left + drawW * 0.76f, h * 0.82f)
        ridgePath.lineTo(left + drawW, h * 0.72f)
        ridgePath.lineTo(left + drawW, h)
        ridgePath.lineTo(left, h)
        ridgePath.close()
        paint.color = 0xFF0F172A.toInt()
        canvas.drawPath(ridgePath, paint)

        if (showPlayBadge) {
            val cx = left + drawW * 0.5f
            val cy = h * 0.5f
            val r = (min(drawW, h) * 0.20f).coerceIn(context.dpF(14f), context.dpF(26f))
            paint.color = 0xAA000000.toInt()
            canvas.drawCircle(cx, cy, r, paint)
            ridgePath.reset()
            ridgePath.moveTo(cx - r * 0.28f, cy - r * 0.42f)
            ridgePath.lineTo(cx + r * 0.48f, cy)
            ridgePath.lineTo(cx - r * 0.28f, cy + r * 0.42f)
            ridgePath.close()
            paint.color = Color.WHITE
            canvas.drawPath(ridgePath, paint)
        }
        canvas.restore()
    }
}
