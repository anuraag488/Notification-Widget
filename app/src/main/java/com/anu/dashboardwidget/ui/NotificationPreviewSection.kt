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
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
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

    private lateinit var modeToggleBtn: TextView
    private lateinit var modeBadgeTv: TextView
    private val chipViews = LinkedHashMap<NotificationPreviewStyle, TextView>()
    private lateinit var backdropBox: FrameLayout

    val root: LinearLayout = context.vBox {
        background = roundedDrawable(context, palette.surface, 16f, withAlpha(palette.outline, 0.5f), 1f)
        pad(14)
        hBox {
            vBox(context.llp(0, WRAP, 1f)) {
                sectionTitle(palette, "Notification Card Preview")
                text("Preview how your colors, sizes & layout look for each style", sp = 12f, color = palette.onSurfaceVariant)
            }
            modeToggleBtn = add(createTextButton(context, palette, "Dark") {
                previewLightInSystem = !previewLightInSystem
                lastSettings?.let(::renderPreview)
            })
            modeBadgeTv = text("", sp = 11.5f, color = palette.onSurfaceVariant) { pad(start = 8) }
        }
        hScroll(context.llp(top = 10, bottom = 10)) {
            NotificationPreviewStyle.entries.forEach { style ->
                chipViews[style] = add(createFilterChip(context, palette, style.label, style == selectedStyle) {
                    selectedStyle = style; previewChatExpanded = false
                    chipViews.forEach { (st, tv) -> applyFilterChipStyle(tv, palette, st == selectedStyle) }
                    lastSettings?.let(::renderPreview)
                }, context.llp(WRAP, WRAP, end = 6))
            }
        }
        backdropBox = box()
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
        modeToggleBtn.visible = settings.themeMode == WidgetThemeMode.SYSTEM
        modeToggleBtn.text = if (isLight) "Light" else "Dark"
        modeBadgeTv.visible = settings.themeMode != WidgetThemeMode.SYSTEM
        modeBadgeTv.text = settings.themeMode.label

        val scheme = settings.activeColors(isLight)
        val accentColor = settings.accentOption.colorArgb
        val defFg = if (isLight) Color.BLACK else Color.WHITE
        val titleColor = scheme.notifTitleColorArgb ?: defFg
        val bodyColor = scheme.notifBodyColorArgb ?: defFg
        val metaColor = scheme.notifMetaColorArgb ?: defFg
        val actionColor = scheme.notifActionTextColorArgb ?: defFg
        val emptyColor = scheme.emptyNotifsColorArgb ?: defFg
        val cardFillColor = withAlpha(
            scheme.cardBgColorArgb ?: if (isLight) Color.WHITE else if (settings.themeMode == WidgetThemeMode.AMOLED) 0xFF11141C.toInt() else 0xFF1E2534.toInt(),
            settings.cardOpacityPercent.coerceIn(0, 100) / 100f
        )
        val widgetBaseBg = scheme.widgetBgColorArgb
            ?: if (isLight) 0xFFF4F7FC.toInt() else if (settings.themeMode == WidgetThemeMode.AMOLED) Color.BLACK else 0xFF141822.toInt()

        backdropBox.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (isLight) intArrayOf(0xFFCBD5E1.toInt(), 0xFFE2E8F0.toInt()) else intArrayOf(0xFF090D16.toInt(), 0xFF172033.toInt())
        ).apply { cornerRadius = context.dpF(settings.cornerRadiusDp.toFloat()) }
        backdropBox.removeAllViews()

        backdropBox.box(context.flp(MATCH, WRAP)) {
            if (settings.showWidgetBackground) {
                val borderCol = if (settings.showWidgetBorder) withAlpha(if (isLight) 0xFF0F172A.toInt() else Color.WHITE, 0x36 / 255f) else null
                background = roundedDrawable(context, withAlpha(widgetBaseBg, settings.backgroundOpacityPercent.coerceIn(0, 100) / 100f), settings.cornerRadiusDp.toFloat(), borderCol, 1f)
            }
            pad(settings.widgetPaddingHorizontalDp, settings.widgetPaddingVerticalDp)
            if (selectedStyle == NotificationPreviewStyle.EMPTY) {
                val msg = settings.emptyNotifsText.trim()
                if (msg.isNotEmpty()) {
                    text(msg, sp = settings.emptyNotifsTextSp.toFloat(), color = emptyColor, tf = resolveWidgetTypeface(settings.widgetFontFamily, settings.emptyNotifsStyle), gravity = Gravity.CENTER, lp = context.flp(MATCH, WRAP)) { pad(0, 18) }
                } else {
                    add(View(context), context.flp(MATCH, context.dp(48)))
                }
            } else {
                addView(buildPreviewCard(selectedStyle, settings, isLight, cardFillColor, accentColor, titleColor, bodyColor, metaColor, actionColor))
            }
        }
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
            NotificationPreviewStyle.PINNED_RULE -> 0xFFF59E0B.toInt()
            else -> settings.accentOption.colorArgb
        }
        val borderColor = adjustPreviewBorderColor(sampleAccentArgb, isLight)
        val canDismiss = style !in setOf(NotificationPreviewStyle.MEDIA, NotificationPreviewStyle.CALL, NotificationPreviewStyle.PROGRESS)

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
        val appHeaderColor = if (!hasCustomMeta && (style == NotificationPreviewStyle.PINNED_RULE || style == NotificationPreviewStyle.CALL)) borderColor else metaColor
        val headerTime = when (style) { NotificationPreviewStyle.CALL -> "00:18"; NotificationPreviewStyle.PROGRESS -> "00:42"; else -> "11:45" }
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
            NotificationPreviewStyle.BIG_PICTURE -> "Sunset from the hilltop viewpoint!"
            NotificationPreviewStyle.VIDEO_AUDIO -> "▶ Video (0:18)\n\n♪ Audio (0:24)"
            NotificationPreviewStyle.MEDIA -> "M83 • Hurry Up, We're Dreaming"
            NotificationPreviewStyle.CALL -> "Incoming voice call"
            NotificationPreviewStyle.PROGRESS -> "142 MB of 210 MB • 12s remaining"
            NotificationPreviewStyle.PINNED_RULE -> "Your one-time login code is 482910. Valid for 5 minutes."
            else -> ""
        }
        val standardActions = when (style) {
            NotificationPreviewStyle.STANDARD -> listOf("Reply" to R.drawable.ic_send, "Archive" to R.drawable.ic_delete, "Mark read" to R.drawable.ic_check)
            NotificationPreviewStyle.MESSAGING -> listOf("Reply" to R.drawable.ic_send, "Mark as read" to R.drawable.ic_check)
            NotificationPreviewStyle.BIG_PICTURE -> listOf("Reply" to R.drawable.ic_send, "Like" to R.drawable.ic_media_favorite)
            NotificationPreviewStyle.VIDEO_AUDIO -> listOf("Reply" to R.drawable.ic_send, "Mute" to R.drawable.ic_snooze)
            NotificationPreviewStyle.PROGRESS -> listOf("Pause" to R.drawable.ic_media_pause, "Cancel" to R.drawable.ic_close)
            NotificationPreviewStyle.PINNED_RULE -> listOf("Copy OTP" to R.drawable.ic_copy, "Mark read" to R.drawable.ic_check)
            else -> emptyList()
        }

        fun LinearLayout.addQuickPill(start: Int = 0, end: Int = 0) {
            val pillBg = withAlpha(if (isLight) 0xFF0F172A.toInt() else Color.WHITE, 0x20 / 255f)
            val snoozeTint = if (isLight) 0xFF475569.toInt() else 0xFFCBD5E1.toInt()
            val dismissTint = if (isLight) 0xFFDC2626.toInt() else 0xFFFCA5A5.toInt()
            val btnPx = context.dp(settings.notifQuickPillIconSizeDp)
            val iconPx = context.dpF(settings.notifQuickPillIconSizeDp * 0.65f).roundToInt()
            hBox(Gravity.CENTER_VERTICAL, context.llp(WRAP, WRAP, start = start, end = end)) {
                pad(4, 2)
                background = roundedDrawable(context, pillBg, settings.notifQuickPillCornerRadiusDp.toFloat())
                fun slot(res: Int, tint: Int) = box(context.llp(btnPx, btnPx)) {
                    icon(res, 14, tint, lp = context.flp(iconPx, iconPx, Gravity.CENTER))
                }
                if (isLeftPill) {
                    slot(R.drawable.ic_close, dismissTint)
                    if (settings.showSnoozeButton) slot(R.drawable.ic_snooze, snoozeTint)
                } else {
                    if (settings.showSnoozeButton) slot(R.drawable.ic_snooze, snoozeTint)
                    slot(R.drawable.ic_close, dismissTint)
                }
            }
        }

        return context.vBox(context.flp(MATCH, WRAP)) {
            background = roundedDrawable(context, cardFillColor, settings.cardCornerRadiusDp.toFloat(), borderColor, 1.5f)
            pad(settings.notifCardPaddingHorizontalDp, settings.notifCardPaddingVerticalDp)

            // Header row
            hBox {
                if (isLeftPill && canDismiss) addQuickPill(end = 6)
                val appIconPx = context.dp(settings.notifAppIconSizeDp)
                val innerPx = context.dpF(settings.notifAppIconSizeDp * 0.62f).roundToInt()
                box(context.llp(appIconPx, appIconPx, end = 6)) {
                    background = circleDrawable(context, withAlpha(borderColor, 0.22f))
                    icon(R.drawable.ic_notifications, 14, borderColor, lp = context.flp(innerPx, innerPx, Gravity.CENTER))
                }
                text(appHeader, sp = settings.notifMetaTextSp.toFloat(), color = appHeaderColor, tf = resolveWidgetTypeface(font, settings.notifMetaStyle), maxLines = 1, lp = context.llp(0, WRAP, 1f, end = 4))
                text(headerTime, sp = settings.notifMetaTextSp.toFloat(), color = if (isChronoTime && !hasCustomMeta) borderColor else metaColor, tf = resolveWidgetTypeface(font, settings.notifMetaStyle), maxLines = 1)
                if (!isLeftPill && canDismiss) addQuickPill(start = 6)
            }

            // Body row + optional large icon
            hBox(Gravity.TOP, context.llp(top = 4)) {
                vBox(context.llp(0, WRAP, 1f)) {
                    text(title, sp = settings.notifTitleTextSp.toFloat(), color = titleColor, tf = resolveWidgetTypeface(font, settings.notifTitleStyle), maxLines = if (fullText) 6 else 1)
                    if (style != NotificationPreviewStyle.MESSAGING && body.isNotBlank()) {
                        val maxL = if (fullText) 40 else if (style == NotificationPreviewStyle.VIDEO_AUDIO) 4 else 2
                        text(body, sp = settings.notifBodyTextSp.toFloat(), color = bodyColor, tf = resolveWidgetTypeface(font, settings.notifBodyStyle), maxLines = maxL, lp = context.llp(top = 2)) {
                            setLineSpacing(context.dpF(1.5f), 1f)
                        }
                    }
                }
                if (style in setOf(NotificationPreviewStyle.MEDIA, NotificationPreviewStyle.CALL, NotificationPreviewStyle.BIG_PICTURE)) {
                    val sz = settings.notifLargeIconSizeDp
                    val isMedia = style == NotificationPreviewStyle.MEDIA
                    box(context.llp(context.dp(sz), context.dp(sz), start = 8)) {
                        background = GradientDrawable(
                            GradientDrawable.Orientation.TL_BR,
                            if (isMedia) intArrayOf(0xFF1E1B4B.toInt(), borderColor) else intArrayOf(0xFF0F766E.toInt(), 0xFF2DD4BF.toInt())
                        ).apply { cornerRadius = context.dpF(if (isMedia) 8f else 999f) }
                        if (isMedia) {
                            val iconPx = context.dpF(sz * 0.48f).roundToInt()
                            icon(R.drawable.ic_media_play, 16, withAlpha(Color.WHITE, 0.9f), lp = context.flp(iconPx, iconPx, Gravity.CENTER))
                        } else {
                            text(if (style == NotificationPreviewStyle.BIG_PICTURE) "RI" else "AS", sp = (sz * 0.34f).coerceIn(10f, 20f), color = Color.WHITE, tf = Typeface.DEFAULT_BOLD, gravity = Gravity.CENTER, lp = context.flp(MATCH, MATCH))
                        }
                    }
                }
            }

            if (style == NotificationPreviewStyle.MESSAGING) {
                addView(buildChatBubblesPreview(settings, isLight, fullText || previewChatExpanded, bodyColor, metaColor, accentColor), context.llp(top = 5))
            }

            if (style == NotificationPreviewStyle.BIG_PICTURE || style == NotificationPreviewStyle.VIDEO_AUDIO) {
                add(BigPicturePreviewView(context, settings.notifBigPictureHeightDp, style == NotificationPreviewStyle.VIDEO_AUDIO), context.llp(top = 6))
            }

            if (style == NotificationPreviewStyle.MEDIA || style == NotificationPreviewStyle.PROGRESS) {
                val pct = if (style == NotificationPreviewStyle.MEDIA) 43 else 68
                val lblSp = (settings.notifMetaTextSp - 0.5f).coerceAtLeast(8f)
                vBox(context.llp(top = 6)) {
                    add(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal), context.llp(MATCH, context.dp(5))) {
                        max = 100; progress = pct
                        progressTintList = ColorStateList.valueOf(accentColor)
                        progressBackgroundTintList = ColorStateList.valueOf(0x3394A3B8)
                    }
                    hBox(lp = context.llp(top = 2)) {
                        text(if (style == NotificationPreviewStyle.MEDIA) "Playing • 1:42" else "68%", sp = lblSp, color = metaColor, maxLines = 1, lp = context.llp(0, WRAP, 1f))
                        text(if (style == NotificationPreviewStyle.MEDIA) "3:58" else "68/100", sp = lblSp, color = metaColor, maxLines = 1)
                    }
                }
            }

            if (style == NotificationPreviewStyle.MEDIA && settings.showNotificationActions) {
                val pillBg = if (isLight) 0x1A0F172A else 0x26FFFFFF
                val baseDp = settings.mediaControlIconSizeDp
                val playDp = (baseDp + 4).coerceIn(24, 48)
                hBox(lp = context.llp(top = 6)) {
                    listOf(R.drawable.ic_media_prev to baseDp, R.drawable.ic_media_pause to playDp, R.drawable.ic_media_next to baseDp, R.drawable.ic_media_favorite to baseDp, R.drawable.ic_media_shuffle to baseDp).forEach { (res, sz) ->
                        val szPx = context.dp(sz); val inner = context.dpF(sz * 0.56f).roundToInt()
                        box(context.llp(szPx, szPx, end = 6)) {
                            background = circleDrawable(context, pillBg)
                            icon(res, 16, actionColor, lp = context.flp(inner, inner, Gravity.CENTER))
                        }
                    }
                }
            }

            if (style == NotificationPreviewStyle.CALL) {
                hBox(lp = context.llp(top = 6)) {
                    fun callBtn(lbl: String, res: Int, bg: Int, start: Int = 0, end: Int = 0) = hBox(Gravity.CENTER, context.llp(0, WRAP, 1f, start = start, end = end)) {
                        pad(8, 6); background = roundedDrawable(context, bg, 999f)
                        icon(res, 14, Color.WHITE, lp = context.llp(context.dp(14), context.dp(14), end = 5))
                        text(lbl, sp = settings.notifActionTextSp.toFloat(), color = Color.WHITE, tf = resolveWidgetTypeface(font, settings.notifActionStyle), maxLines = 1)
                    }
                    callBtn("Answer", R.drawable.ic_call_answer, 0xFF16A34A.toInt(), end = 3)
                    callBtn("Decline", R.drawable.ic_call_end, 0xFFDC2626.toInt(), start = 3)
                }
            }

            if (settings.showNotificationActions && standardActions.isNotEmpty()) {
                add(View(context), context.llp(MATCH, context.dp(1).coerceAtLeast(1), top = 5, bottom = 2)) {
                    setBackgroundColor(if (isLight) 0x220F172A else 0x26FFFFFF)
                }
                val iconPx = context.dp(settings.notifActionIconSizeDp)
                hBox {
                    standardActions.forEachIndexed { idx, (label, iconRes) ->
                        if (idx > 0) text("•", sp = settings.notifActionTextSp.toFloat(), color = withAlpha(metaColor, 0.60f)) { pad(3, 0) }
                        hBox(Gravity.CENTER, context.llp(0, WRAP, 1f)) {
                            pad(6, settings.notifActionRowPaddingVerticalDp)
                            if (settings.showNotificationActionIcons && iconRes != null) {
                                icon(iconRes, settings.notifActionIconSizeDp, actionColor, lp = context.llp(iconPx, iconPx, end = 4))
                            }
                            text(label, sp = settings.notifActionTextSp.toFloat(), color = actionColor, tf = resolveWidgetTypeface(font, settings.notifActionStyle), maxLines = 1, gravity = Gravity.CENTER)
                        }
                    }
                }
            }
        }
    }

    private fun buildChatBubblesPreview(
        settings: DashboardSettings,
        isLight: Boolean,
        expanded: Boolean,
        bodyColor: Int,
        metaColor: Int,
        accentColor: Int
    ): LinearLayout {
        data class Bubble(val sender: String, val text: String, val time: String, val isSelf: Boolean, val attach: String? = null)
        val sample = listOf(
            Bubble("Riya", "Are we still leaving at 7 AM?", "11:41", false),
            Bubble("Riya", "I'll bring coffee for everyone", "11:42", false),
            Bubble("Dev", "Packed the tent and snacks", "11:44", false, "Photo"),
            Bubble("You", "Yep, see you both at the gate!", "11:45", true)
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

        return context.vBox {
            if (!settings.showFullNotificationText && hiddenCount > 0) {
                text(
                    if (expanded) "Show fewer messages" else "Show $hiddenCount earlier message${if (hiddenCount == 1) "" else "s"}",
                    sp = headerSp, color = accentColor, tf = resolveWidgetTypeface(font, settings.notifMetaStyle),
                    lp = context.llp(WRAP, WRAP, bottom = 4)
                ) {
                    pad(10, 3); background = roundedDrawable(context, chipFill, 999f, chipBorder, 0.75f)
                    setOnClickListener { previewChatExpanded = !previewChatExpanded; lastSettings?.let(::renderPreview) }
                }
            }

            visible.forEachIndexed { idx, msg ->
                val prev = visible.getOrNull(idx - 1)
                val next = visible.getOrNull(idx + 1)
                val isCont = prev != null && prev.isSelf == msg.isSelf && prev.sender.equals(msg.sender, ignoreCase = true)
                val isLast = next == null || next.isSelf != msg.isSelf || !next.sender.equals(msg.sender, ignoreCase = true)
                val showTime = settings.showMessageTimestamps && (isLast || msg.time != next?.time)
                val senderCol = if (msg.isSelf) accentColor else WidgetTextStyler.senderColorForName(msg.sender, isLight)
                val topGap = when { idx == 0 -> 0; isCont -> 3; else -> 6 }

                hBox(if (msg.isSelf) (Gravity.END or Gravity.TOP) else (Gravity.START or Gravity.TOP)) {
                    pad(if (msg.isSelf) 24 else 0, topGap, if (msg.isSelf) 0 else 14, 0)
                    if (!msg.isSelf) {
                        if (isCont) {
                            add(View(context), context.llp(avatarPx + context.dp(6), 1))
                        } else {
                            box(context.llp(avatarPx, avatarPx, top = 2, end = 6)) {
                                background = circleDrawable(context, withAlpha(senderCol, 0.22f))
                                text(msg.sender.take(1).uppercase(), sp = (avatarDp * 0.48f).coerceIn(8.5f, 13f), color = senderCol, tf = Typeface.DEFAULT_BOLD, gravity = Gravity.CENTER, lp = context.flp(MATCH, MATCH))
                            }
                        }
                    }
                    vBox(context.llp(WRAP, WRAP)) {
                        gravity = if (msg.isSelf) Gravity.END else Gravity.START
                        pad(9, 5)
                        background = if (msg.isSelf) {
                            roundedCornersDrawable(context, outFill, 14f, if (isCont) 7f else 14f, 4f, 14f, outBorder, 0.75f)
                        } else {
                            roundedCornersDrawable(context, inFill, if (isCont) 7f else 4f, 14f, 14f, 14f, inBorder, 0.75f)
                        }
                        if (!isCont) text(if (msg.isSelf) "You" else msg.sender, sp = headerSp, color = senderCol, tf = Typeface.DEFAULT_BOLD, maxLines = 1)
                        if (!msg.attach.isNullOrBlank()) {
                            text(msg.attach, sp = headerSp, color = accentColor, tf = resolveWidgetTypeface(font, settings.notifMetaStyle), lp = context.llp(WRAP, WRAP, top = 2)) {
                                pad(8, 2); background = roundedDrawable(context, chipFill, 999f, chipBorder, 0.75f)
                            }
                        }
                        if (msg.text.isNotBlank()) text(msg.text, sp = settings.notifBodyTextSp.toFloat(), color = bodyColor, tf = resolveWidgetTypeface(font, settings.notifBodyStyle), lp = context.llp(WRAP, WRAP, top = 1))
                        if (showTime) text(msg.time, sp = timeSp, color = withAlpha(metaColor, 0.72f), tf = resolveWidgetTypeface(font, settings.notifMetaStyle), lp = context.llp(WRAP, WRAP, top = 2))
                    }
                }
            }
        }
    }
}

private class BigPicturePreviewView(
    context: Context,
    private val maxHeightDp: Int,
    private val showPlayBadge: Boolean
) : View(context) {
    private val rect = RectF(); private val clipPath = Path(); private val ridgePath = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cornerPx = context.dpF(8f)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availW = MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(context.dp(120))
        val fitH = min((availW / (16f / 9f)).roundToInt(), context.dp(maxHeightDp)).coerceAtLeast(context.dp(48))
        setMeasuredDimension(availW, fitH)
    }

    override fun onDraw(canvas: Canvas) {
        val totalW = width.toFloat(); val h = height.toFloat(); if (totalW <= 0f || h <= 0f) return
        val drawW = min(totalW, h * (16f / 9f)); val left = (totalW - drawW) * 0.5f
        rect.set(left, 0f, left + drawW, h); clipPath.reset(); clipPath.addRoundRect(rect, cornerPx, cornerPx, Path.Direction.CW)
        canvas.save(); canvas.clipPath(clipPath)
        paint.shader = LinearGradient(left, 0f, left, h, intArrayOf(0xFF1D4ED8.toInt(), 0xFF7C3AED.toInt(), 0xFFF97316.toInt()), null, Shader.TileMode.CLAMP)
        canvas.drawRect(rect, paint); paint.shader = null
        paint.color = 0xFFFDE047.toInt(); canvas.drawCircle(left + drawW * 0.72f, h * 0.34f, min(drawW, h) * 0.16f, paint)
        fun drawRidge(col: Int, pts: List<Pair<Float, Float>>) {
            ridgePath.reset(); ridgePath.moveTo(left + drawW * pts[0].first, h * pts[0].second)
            pts.drop(1).forEach { (fx, fy) -> ridgePath.lineTo(left + drawW * fx, h * fy) }
            ridgePath.lineTo(left + drawW, h); ridgePath.lineTo(left, h); ridgePath.close()
            paint.color = col; canvas.drawPath(ridgePath, paint)
        }
        drawRidge(0xFF312E81.toInt(), listOf(0f to 0.74f, 0.28f to 0.48f, 0.58f to 0.68f, 0.85f to 0.52f, 1f to 0.66f))
        drawRidge(0xFF0F172A.toInt(), listOf(0f to 0.84f, 0.38f to 0.66f, 0.76f to 0.82f, 1f to 0.72f))
        if (showPlayBadge) {
            val cx = left + drawW * 0.5f; val cy = h * 0.5f
            val r = (min(drawW, h) * 0.20f).coerceIn(context.dpF(14f), context.dpF(26f))
            paint.color = 0xAA000000.toInt(); canvas.drawCircle(cx, cy, r, paint)
            ridgePath.reset(); ridgePath.moveTo(cx - r * 0.28f, cy - r * 0.42f); ridgePath.lineTo(cx + r * 0.48f, cy); ridgePath.lineTo(cx - r * 0.28f, cy + r * 0.42f); ridgePath.close()
            paint.color = Color.WHITE; canvas.drawPath(ridgePath, paint)
        }
        canvas.restore()
    }
}
