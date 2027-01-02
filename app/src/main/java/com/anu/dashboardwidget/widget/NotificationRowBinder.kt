package com.anu.dashboardwidget.widget

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.service.NotificationContentViews
import java.util.Locale
import kotlin.math.roundToInt

internal object NotificationRowBinder {

    private val DUPLICATE_CALL_LABELS = setOf("answer", "decline", "hang up", "end call", "reject", "accept")

    fun bind(
        context: Context,
        snap: WidgetListSnapshot,
        item: ActiveNotificationItem,
        isLight: Boolean,
        budget: CollectionBitmapBudget?,
        hasNextRow: Boolean,
        stackCount: Int = 1,
        stackExpanded: Boolean = false,
        allowCustomContentViews: Boolean = true
    ): RemoteViews {
        val settings = snap.settings
        val candidateCustom = if (allowCustomContentViews) {
            item.contentView?.takeIf { settings.showCustomContentViews && it.parcelSizeBytes > 0 }
        } else {
            null
        }
        val useCompactLayout = !item.isMedia && item.callInfo == null && candidateCustom == null
        val layoutRes = if (useCompactLayout) {
            R.layout.widget_notification_row_compact
        } else {
            R.layout.widget_notification_row
        }
        val rv = RemoteViews(context.packageName, layoutRes)

        val density = context.resources.displayMetrics.density
        val bottomGapPx = if (hasNextRow) (settings.cardSpacingDp * density).roundToInt() else 0
        rv.setViewPadding(R.id.row_outer_wrapper, 0, 0, 0, bottomGapPx)

        val cardPadHPx = (settings.notifCardPaddingHorizontalDp * density).roundToInt()
        val cardPadVPx = (settings.notifCardPaddingVerticalDp * density).roundToInt()
        rv.setViewPadding(R.id.row_card_content, cardPadHPx, cardPadVPx, cardPadHPx, cardPadVPx)

        val mode = settings.themeMode
        val font = settings.widgetFontFamily
        val lightScheme = settings.lightColors
        val darkScheme = settings.darkColors
        val lAccentColor = settings.accentOption.colorArgbFor(isLight = true)
        val dAccentColor = settings.accentOption.colorArgbFor(isLight = false)

        val lTitle = lightScheme.notifTitleColorArgb ?: 0xFF000000.toInt()
        val dTitle = darkScheme.notifTitleColorArgb ?: 0xFFFFFFFF.toInt()
        val lBody = lightScheme.notifBodyColorArgb ?: 0xFF000000.toInt()
        val dBody = darkScheme.notifBodyColorArgb ?: 0xFFFFFFFF.toInt()
        val lMeta = lightScheme.notifMetaColorArgb ?: 0xFF000000.toInt()
        val dMeta = darkScheme.notifMetaColorArgb ?: 0xFFFFFFFF.toInt()
        val lAction = lightScheme.notifActionTextColorArgb ?: 0xFF000000.toInt()
        val dAction = darkScheme.notifActionTextColorArgb ?: 0xFFFFFFFF.toInt()

        val titleSp = settings.notifTitleTextSp.toFloat()
        val bodySp = settings.notifBodyTextSp.toFloat()
        val metaSp = settings.notifMetaTextSp.toFloat()
        val actionSp = settings.notifActionTextSp.toFloat()
        val appIconDp = settings.notifAppIconSizeDp.toFloat()
        val pillIconDp = settings.notifQuickPillIconSizeDp.toFloat()
        val largeIconDp = settings.notifLargeIconSizeDp.toFloat()
        val bigPicHeightDp = settings.notifBigPictureHeightDp.toFloat()

        // Card fill & contrast-adjusted colored border
        WidgetCardDrawables.applyCardFill(rv, R.id.row_card_bg, settings.cardCornerRadiusDp, settings, isLight)
        rv.setImageViewResource(R.id.row_card_border, WidgetCardDrawables.notifBorder(settings.cardCornerRadiusDp))

        val lBorder = adjustBorderColorForContrast(
            item.ruleHighlightColorArgb ?: item.accentColorArgb ?: lAccentColor,
            isLight = true
        )
        val dBorder = adjustBorderColorForContrast(
            item.ruleHighlightColorArgb ?: item.accentColorArgb ?: dAccentColor,
            isLight = false
        )
        WidgetThemeColor.setColorFilter(rv, R.id.row_card_border, mode, isLight, lBorder, dBorder)

        val appIcon = if (budget != null) budget.tryTake(item.appIconBitmap) else item.appIconBitmap
        if (appIcon != null) {
            WidgetThemeColor.clearColorFilter(rv, R.id.row_app_icon)
            rv.setImageViewBitmap(R.id.row_app_icon, appIcon)
        } else {
            rv.setImageViewResource(R.id.row_app_icon, R.drawable.ic_notifications)
            WidgetThemeColor.setColorFilter(rv, R.id.row_app_icon, mode, isLight, lMeta, dMeta)
        }
        WidgetScaleHelper.setSquareDp(rv, R.id.row_app_icon, appIconDp)

        val msgCount = maxOf(item.totalMessageCount, item.messages.size)
        val appHeader = buildString {
            if (item.isRulePinned) append("★ ")
            if (item.callInfo != null) append(if (item.callInfo.isVideo) "Video • " else "Call • ")
            append(item.appName)
            if (item.shortCriticalText.isNotBlank()) {
                append(" • ")
                append(item.shortCriticalText)
            }
            val verifyText = item.callInfo?.verificationText
            if (!verifyText.isNullOrBlank()) {
                append(" • ✓ ")
                append(verifyText)
            }
            if (item.subText.isNotBlank() && !item.subText.equals(item.appName, ignoreCase = true)) {
                append(" • ")
                append(item.subText)
            }
            if (item.infoText.isNotBlank() &&
                !item.infoText.equals(item.subText, ignoreCase = true) &&
                !item.infoText.equals(item.appName, ignoreCase = true)
            ) {
                append(" • ")
                append(item.infoText)
            }
            if (msgCount > 1 && item.callInfo == null && !item.isMedia) {
                append(" • ")
                append(msgCount)
                append(" msgs")
            }
        }
        val accentHeader = item.isRulePinned || item.callInfo != null || item.isPromotedOngoing || item.isColorized
        WidgetTextStyler.setText(rv, R.id.row_app_name, appHeader, font, settings.notifMetaStyle)
        WidgetThemeColor.setTextColor(
            rv, R.id.row_app_name, mode, isLight,
            lightScheme.notifMetaColorArgb ?: if (accentHeader) lBorder else 0xFF000000.toInt(),
            darkScheme.notifMetaColorArgb ?: if (accentHeader) dBorder else 0xFFFFFFFF.toInt()
        )
        WidgetScaleHelper.setTextSp(rv, R.id.row_app_name, metaSp)

        // Live Chronometer or formatted timestamp (respects EXTRA_SHOW_WHEN)
        val chrono = item.chronometer
        if (chrono != null) {
            val baseElapsed = SystemClock.elapsedRealtime() + (chrono.baseWhenMillis - System.currentTimeMillis())
            rv.setViewVisibility(R.id.row_chronometer, View.VISIBLE)
            rv.setViewVisibility(R.id.row_time, View.GONE)
            rv.setChronometer(R.id.row_chronometer, baseElapsed, null, true)
            rv.setChronometerCountDown(R.id.row_chronometer, chrono.isCountDown)
            WidgetThemeColor.setTextColor(
                rv, R.id.row_chronometer, mode, isLight,
                lightScheme.notifMetaColorArgb ?: lBorder,
                darkScheme.notifMetaColorArgb ?: dBorder
            )
            WidgetScaleHelper.setTextSp(rv, R.id.row_chronometer, metaSp)
        } else if (item.showWhen && item.postTime > 0L) {
            rv.setViewVisibility(R.id.row_chronometer, View.GONE)
            rv.setViewVisibility(R.id.row_time, View.VISIBLE)
            WidgetTextStyler.setText(rv, R.id.row_time, CalendarRepository.formatLocalTime(item.postTime, snap.is24h), font, settings.notifMetaStyle)
            WidgetThemeColor.setTextColor(rv, R.id.row_time, mode, isLight, lMeta, dMeta)
            WidgetScaleHelper.setTextSp(rv, R.id.row_time, metaSp)
        } else {
            rv.setViewVisibility(R.id.row_chronometer, View.GONE)
            rv.setViewVisibility(R.id.row_time, View.GONE)
        }

        // Configurable top-left or top-right Snooze + Dismiss pill
        val canDismiss = item.isClearable && !item.isOngoing
        val showSnooze = settings.showSnoozeButton && canDismiss
        val isLeft = settings.quickPillPosition == QuickPillPosition.LEFT

        if (canDismiss) {
            val activePill = if (isLeft) R.id.row_quick_pill_left else R.id.row_quick_pill_right
            val activePillBg = if (isLeft) R.id.row_quick_pill_left_bg else R.id.row_quick_pill_right_bg
            val activePillBorder = if (isLeft) R.id.row_quick_pill_left_border else R.id.row_quick_pill_right_border
            val inactivePill = if (isLeft) R.id.row_quick_pill_right else R.id.row_quick_pill_left
            val activeSnooze = if (isLeft) R.id.row_btn_snooze_left else R.id.row_btn_snooze_right
            val activeDismiss = if (isLeft) R.id.row_btn_dismiss_left else R.id.row_btn_dismiss_right

            rv.setViewVisibility(inactivePill, View.GONE)
            rv.setViewVisibility(activePill, View.VISIBLE)
            rv.setImageViewResource(activePillBg, WidgetCardDrawables.bottomBarSolid(settings.notifQuickPillCornerRadiusDp))
            WidgetThemeColor.setColorFilter(rv, activePillBg, mode, isLight, 0xFF0F172A.toInt(), Color.WHITE)
            rv.setInt(activePillBg, "setImageAlpha", if (isLight) 0x1E else 0x26)

            rv.setImageViewResource(activePillBorder, WidgetCardDrawables.bottomBarBorder(settings.notifQuickPillCornerRadiusDp))
            WidgetThemeColor.setColorFilter(rv, activePillBorder, mode, isLight, 0xFF0F172A.toInt(), Color.WHITE)
            rv.setInt(activePillBorder, "setImageAlpha", if (isLight) 0x22 else 0x2C)

            if (showSnooze) {
                rv.setViewVisibility(activeSnooze, View.VISIBLE)
                WidgetThemeColor.setColorFilter(rv, activeSnooze, mode, isLight, 0xFF475569.toInt(), 0xFFCBD5E1.toInt())
                WidgetScaleHelper.setSquareDp(rv, activeSnooze, pillIconDp)
                rv.setOnClickFillInIntent(
                    activeSnooze,
                    Intent().apply {
                        action = DashboardWidgetProvider.ACTION_SNOOZE_NOTIFICATION
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    }
                )
            } else {
                rv.setViewVisibility(activeSnooze, View.GONE)
            }

            rv.setViewVisibility(activeDismiss, View.VISIBLE)
            WidgetThemeColor.setColorFilter(rv, activeDismiss, mode, isLight, 0xFFDC2626.toInt(), 0xFFFCA5A5.toInt())
            WidgetScaleHelper.setSquareDp(rv, activeDismiss, pillIconDp)
            rv.setOnClickFillInIntent(
                activeDismiss,
                Intent().apply {
                    action = DashboardWidgetProvider.ACTION_DISMISS_NOTIFICATION
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                }
            )
        } else {
            rv.setViewVisibility(R.id.row_quick_pill_left, View.GONE)
            rv.setViewVisibility(R.id.row_quick_pill_right, View.GONE)
        }

        // Custom layout replaces the rebuilt title, body, images and progress bar.
        val copiedCustomViews = candidateCustom?.let { cv ->
            if (budget == null || budget.canFitBytes(cv.parcelSizeBytes)) {
                runCatching { NotificationContentViews.copyRemoteViews(cv.views) }.getOrNull()?.also {
                    budget?.tryTakeBytes(cv.parcelSizeBytes)
                }
            } else {
                null
            }
        }
        val custom = if (copiedCustomViews != null) candidateCustom else null
        val mediaProg = item.mediaProgress
        val stdProg = item.progress

        if (!useCompactLayout) {
            rv.removeAllViews(R.id.row_content_view)
        }
        rv.removeAllViews(R.id.row_messages_container)

        if (copiedCustomViews != null) {
            rv.setViewVisibility(R.id.row_main_body, View.GONE)
            rv.setViewVisibility(R.id.row_messages_container, View.GONE)
            rv.setViewVisibility(R.id.row_big_picture, View.GONE)
            rv.setViewVisibility(R.id.row_progress_section, View.GONE)
            rv.setViewVisibility(R.id.row_content_view, View.VISIBLE)
            rv.addView(R.id.row_content_view, copiedCustomViews)
        } else {
            if (!useCompactLayout) {
                rv.setViewVisibility(R.id.row_content_view, View.GONE)
            }
            rv.setViewVisibility(R.id.row_main_body, View.VISIBLE)
            rv.setViewVisibility(R.id.row_title, View.VISIBLE)

            val fullText = settings.showFullNotificationText
            WidgetTextStyler.setText(rv, R.id.row_title, item.title, font, settings.notifTitleStyle)
            WidgetThemeColor.setTextColor(rv, R.id.row_title, mode, isLight, lTitle, dTitle)
            WidgetScaleHelper.setTextSp(rv, R.id.row_title, titleSp)
            rv.setInt(R.id.row_title, "setMaxLines", if (fullText) 6 else 1)

            if (item.messages.isNotEmpty()) {
                rv.setViewVisibility(R.id.row_text, View.GONE)
                rv.setViewVisibility(R.id.row_messages_container, View.VISIBLE)
                NotificationChatBubbleBinder.bind(
                    context = context,
                    parentRv = rv,
                    item = item,
                    settings = settings,
                    isLight = isLight,
                    is24h = snap.is24h,
                    lBody = lBody,
                    dBody = dBody,
                    lMeta = lMeta,
                    dMeta = dMeta,
                    lightAccentColor = lAccentColor,
                    darkAccentColor = dAccentColor,
                    budget = budget
                )
            } else {
                rv.setViewVisibility(R.id.row_messages_container, View.GONE)
                val styledBody: CharSequence = item.formattedText
                    ?.let { WidgetTextStyler.formatRich(it, font, settings.notifBodyStyle) }
                    ?: WidgetTextStyler.format(item.text, font, settings.notifBodyStyle)
                if (styledBody.isNotBlank()) {
                    rv.setViewVisibility(R.id.row_text, View.VISIBLE)
                    rv.setTextViewText(R.id.row_text, styledBody)
                    WidgetThemeColor.setTextColor(rv, R.id.row_text, mode, isLight, lBody, dBody)
                    WidgetScaleHelper.setTextSp(rv, R.id.row_text, bodySp)
                    rv.setInt(R.id.row_text, "setMaxLines", if (fullText) 40 else if (item.isInboxStyle) 6 else 2)
                } else {
                    rv.setViewVisibility(R.id.row_text, View.GONE)
                }
            }

            // Large icon / album art / contact avatar
            val largeIcon = if (budget != null) budget.tryTake(item.largeIconBitmap) else item.largeIconBitmap
            if (largeIcon != null) {
                rv.setViewVisibility(R.id.row_large_icon, View.VISIBLE)
                rv.setImageViewBitmap(R.id.row_large_icon, largeIcon)
                WidgetScaleHelper.setSquareDp(rv, R.id.row_large_icon, largeIconDp)
            } else {
                rv.setViewVisibility(R.id.row_large_icon, View.GONE)
            }

            // BigPictureStyle image preview
            val bigPic = if (budget != null) budget.tryTake(item.bigPictureBitmap) else item.bigPictureBitmap
            if (bigPic != null) {
                val maxHeightPx = (bigPicHeightDp * density).roundToInt().coerceAtLeast(1)
                rv.setViewVisibility(R.id.row_big_picture, View.VISIBLE)
                rv.setInt(R.id.row_big_picture, "setMaxHeight", maxHeightPx)
                rv.setImageViewBitmap(R.id.row_big_picture, bigPic)
            } else {
                rv.setViewVisibility(R.id.row_big_picture, View.GONE)
            }

            // Progress Bar
            if (item.isMedia && mediaProg != null && mediaProg.durationMs > 0L) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val currentPos = mediaProg.currentPositionMs(nowElapsed)
                val maxScaled = 1000
                val curScaled = ((currentPos.toDouble() / mediaProg.durationMs.toDouble()) * maxScaled).toInt().coerceIn(0, maxScaled)
                rv.setViewVisibility(R.id.row_progress_section, View.VISIBLE)
                rv.setViewVisibility(R.id.row_progress_style_bar, View.GONE)
                rv.setViewVisibility(R.id.row_progress_bar, View.VISIBLE)
                rv.setProgressBar(R.id.row_progress_bar, maxScaled, curScaled, false)
                tintProgressBar(rv, mode, isLight, lAccentColor, dAccentColor)

                rv.setViewVisibility(R.id.row_progress_labels, View.VISIBLE)
                WidgetThemeColor.setTextColor(rv, R.id.row_progress_start_label, mode, isLight, lMeta, dMeta)
                WidgetThemeColor.setTextColor(rv, R.id.row_progress_end_label, mode, isLight, lMeta, dMeta)
                WidgetScaleHelper.setTextSp(rv, R.id.row_progress_start_label, (metaSp - 0.5f).coerceAtLeast(8f))
                WidgetScaleHelper.setTextSp(rv, R.id.row_progress_end_label, (metaSp - 0.5f).coerceAtLeast(8f))
                if (mediaProg.isTimeBased) {
                    val stateTag = if (mediaProg.isPlaying) "Playing • " else "Paused • "
                    WidgetTextStyler.setText(rv, R.id.row_progress_start_label, "$stateTag${DashboardDefaults.formatDurationMs(currentPos)}", font, settings.notifMetaStyle)
                    WidgetTextStyler.setText(rv, R.id.row_progress_end_label, DashboardDefaults.formatDurationMs(mediaProg.durationMs), font, settings.notifMetaStyle)
                } else {
                    val pct = ((currentPos * 100L) / mediaProg.durationMs).toInt().coerceIn(0, 100)
                    WidgetTextStyler.setText(rv, R.id.row_progress_start_label, "$pct%", font, settings.notifMetaStyle)
                    rv.setTextViewText(R.id.row_progress_end_label, "")
                }
            } else if (stdProg != null) {
                rv.setViewVisibility(R.id.row_progress_section, View.VISIBLE)
                val styleBarBmp = stdProg.renderedBarBitmap?.let { if (budget != null) budget.tryTake(it) else it }
                if (styleBarBmp != null) {
                    rv.setViewVisibility(R.id.row_progress_bar, View.GONE)
                    rv.setViewVisibility(R.id.row_progress_style_bar, View.VISIBLE)
                    rv.setImageViewBitmap(R.id.row_progress_style_bar, styleBarBmp)
                } else {
                    rv.setViewVisibility(R.id.row_progress_style_bar, View.GONE)
                    rv.setViewVisibility(R.id.row_progress_bar, View.VISIBLE)
                    rv.setProgressBar(R.id.row_progress_bar, stdProg.max.coerceAtLeast(1), stdProg.progress, stdProg.indeterminate)
                    tintProgressBar(rv, mode, isLight, lAccentColor, dAccentColor)
                }

                rv.setViewVisibility(R.id.row_progress_labels, View.VISIBLE)
                WidgetThemeColor.setTextColor(rv, R.id.row_progress_start_label, mode, isLight, lMeta, dMeta)
                WidgetThemeColor.setTextColor(rv, R.id.row_progress_end_label, mode, isLight, lMeta, dMeta)
                WidgetScaleHelper.setTextSp(rv, R.id.row_progress_start_label, (metaSp - 0.5f).coerceAtLeast(8f))
                WidgetScaleHelper.setTextSp(rv, R.id.row_progress_end_label, (metaSp - 0.5f).coerceAtLeast(8f))
                if (stdProg.indeterminate) {
                    WidgetTextStyler.setText(rv, R.id.row_progress_start_label, "In progress…", font, settings.notifMetaStyle)
                    rv.setTextViewText(R.id.row_progress_end_label, "")
                } else {
                    val pct = ((stdProg.progress * 100L) / stdProg.max.coerceAtLeast(1)).toInt().coerceIn(0, 100)
                    WidgetTextStyler.setText(rv, R.id.row_progress_start_label, "$pct%", font, settings.notifMetaStyle)
                    WidgetTextStyler.setText(rv, R.id.row_progress_end_label, "${stdProg.progress}/${stdProg.max}", font, settings.notifMetaStyle)
                }
            } else {
                rv.setViewVisibility(R.id.row_progress_section, View.GONE)
            }
        }

        // Media Playback Controls Bar (only present in full layout)
        if (!useCompactLayout) {
            if (item.isMedia && settings.showNotificationActions) {
                bindMediaControls(
                    rv = rv,
                    item = item,
                    settings = settings,
                    density = density,
                    isLight = isLight,
                    lAction = lAction,
                    dAction = dAction,
                    lMeta = lMeta,
                    dMeta = dMeta,
                    actionSp = actionSp,
                    budget = budget
                )
            } else {
                rv.setViewVisibility(R.id.row_media_divider, View.GONE)
                rv.setViewVisibility(R.id.row_media_controls_bar, View.GONE)
            }
        }

        // CallStyle Actions Bar (only present in full layout)
        val activeCall = item.callInfo?.takeIf {
            it.answerIntent != null || it.declineIntent != null || it.hangUpIntent != null
        }
        if (!useCompactLayout) {
            if (activeCall != null) {
                rv.setViewVisibility(R.id.row_call_actions_bar, View.VISIBLE)
                val showCallGap = activeCall.answerIntent != null &&
                    (activeCall.declineIntent != null || activeCall.hangUpIntent != null)
                rv.setViewVisibility(R.id.row_call_gap, if (showCallGap) View.VISIBLE else View.GONE)
                if (activeCall.answerIntent != null) {
                    rv.setViewVisibility(R.id.row_call_answer, View.VISIBLE)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val tint = activeCall.answerColorArgb?.let { ColorStateList.valueOf(it) }
                        rv.setColorStateList(R.id.row_call_answer, "setBackgroundTintList", tint)
                    }
                    WidgetTextStyler.setText(rv, R.id.row_call_answer_label, if (activeCall.isVideo) "Video" else "Answer", font, settings.notifActionStyle)
                    WidgetScaleHelper.setTextSp(rv, R.id.row_call_answer_label, actionSp)
                    rv.setOnClickFillInIntent(R.id.row_call_answer, Intent().apply {
                        action = DashboardWidgetProvider.ACTION_CALL_ANSWER
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    })
                } else {
                    rv.setViewVisibility(R.id.row_call_answer, View.GONE)
                }

                if (activeCall.declineIntent != null || activeCall.hangUpIntent != null) {
                    val isHangUp = activeCall.hangUpIntent != null && activeCall.declineIntent == null
                    rv.setViewVisibility(R.id.row_call_decline, View.VISIBLE)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val tint = activeCall.declineColorArgb?.let { ColorStateList.valueOf(it) }
                        rv.setColorStateList(R.id.row_call_decline, "setBackgroundTintList", tint)
                    }
                    WidgetTextStyler.setText(rv, R.id.row_call_decline_label, if (isHangUp) "Hang up" else "Decline", font, settings.notifActionStyle)
                    WidgetScaleHelper.setTextSp(rv, R.id.row_call_decline_label, actionSp)
                    rv.setOnClickFillInIntent(R.id.row_call_decline, Intent().apply {
                        action = if (isHangUp) DashboardWidgetProvider.ACTION_CALL_HANGUP else DashboardWidgetProvider.ACTION_CALL_DECLINE
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    })
                } else {
                    rv.setViewVisibility(R.id.row_call_decline, View.GONE)
                }
            } else {
                rv.setViewVisibility(R.id.row_call_actions_bar, View.GONE)
            }
        }

        // Tap card body -> open notification
        val openFillIn = Intent().apply {
            action = DashboardWidgetProvider.ACTION_OPEN_NOTIFICATION
            putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
            putExtra(DashboardWidgetProvider.EXTRA_PACKAGE_NAME, item.packageName)
        }
        rv.setOnClickFillInIntent(R.id.row_outer_wrapper, openFillIn)
        rv.setOnClickFillInIntent(R.id.row_root, openFillIn)

        if (stackCount > 1) {
            val extraCount = stackCount - 1
            val stackLabel = if (stackExpanded) {
                "Collapse $stackCount from ${item.appName} ▴"
            } else {
                "+$extraCount more from ${item.appName} ▾"
            }
            rv.setViewVisibility(R.id.row_stack_bar, View.VISIBLE)
            rv.setInt(R.id.row_stack_chip, "setBackgroundResource", NotificationChatBubbleBinder.resolveChatChipBgRes(mode))
            WidgetTextStyler.setText(rv, R.id.row_stack_chip, stackLabel, font, settings.notifMetaStyle)
            WidgetThemeColor.setTextColor(rv, R.id.row_stack_chip, mode, isLight, lBorder, dBorder)
            WidgetScaleHelper.setTextSp(rv, R.id.row_stack_chip, (metaSp - 0.5f).coerceAtLeast(9f))
            rv.setOnClickFillInIntent(
                R.id.row_stack_chip,
                Intent().apply {
                    action = DashboardWidgetProvider.ACTION_TOGGLE_APP_STACK
                    putExtra(DashboardWidgetProvider.EXTRA_PACKAGE_NAME, item.packageName)
                }
            )
        } else {
            rv.setViewVisibility(R.id.row_stack_bar, View.GONE)
        }

        // Bottom standard action buttons
        val showStandardActions = settings.showNotificationActions && !item.isMedia && (custom == null || custom.isDecorated)
        val resolvedActions: List<Pair<Int, String>> = if (showStandardActions) {
            buildList {
                val replyIdx = item.actions.indexOfFirst { it.hasRemoteInput }
                if (replyIdx >= 0) add(replyIdx to "Reply")
                item.actions.indices
                    .filter { idx ->
                        val a = item.actions[idx]
                        val isDupCallAction = activeCall != null && (
                            a.actionIntent == activeCall.answerIntent ||
                                a.actionIntent == activeCall.declineIntent ||
                                a.actionIntent == activeCall.hangUpIntent ||
                                a.title.trim().lowercase(Locale.ROOT) in DUPLICATE_CALL_LABELS
                            )
                        !a.hasRemoteInput &&
                            !isDupCallAction &&
                            (a.title.isNotBlank() || (settings.showNotificationActionIcons && a.iconBitmap != null))
                    }
                    .take(4 - size)
                    .forEach { idx -> add(idx to item.actions[idx].title) }
            }
        } else {
            emptyList()
        }

        if (resolvedActions.isEmpty()) {
            rv.setViewVisibility(R.id.row_actions_divider, View.GONE)
            rv.setViewVisibility(R.id.row_actions_bar, View.GONE)
        } else {
            rv.setViewVisibility(R.id.row_actions_divider, View.VISIBLE)
            WidgetThemeColor.setBackgroundColor(rv, R.id.row_actions_divider, mode, isLight, 0x220F172A, 0x26FFFFFF)
            rv.setViewVisibility(R.id.row_actions_bar, View.VISIBLE)

            val slotIds = intArrayOf(R.id.row_action_0, R.id.row_action_1, R.id.row_action_2, R.id.row_action_3)
            val iconIds = intArrayOf(R.id.row_action_icon_0, R.id.row_action_icon_1, R.id.row_action_icon_2, R.id.row_action_icon_3)
            val labelIds = intArrayOf(R.id.row_action_label_0, R.id.row_action_label_1, R.id.row_action_label_2, R.id.row_action_label_3)
            val dotIds = intArrayOf(R.id.row_action_dot_0, R.id.row_action_dot_1, R.id.row_action_dot_2)
            val lDot = (lMeta and 0x00FFFFFF) or (0x99 shl 24)
            val dDot = (dMeta and 0x00FFFFFF) or (0x99 shl 24)
            val actionIconDp = settings.notifActionIconSizeDp.toFloat()
            val actionPadHPx = (6f * density).roundToInt()
            val actionPadVPx = (settings.notifActionRowPaddingVerticalDp * density).roundToInt()

            for (slot in slotIds.indices) {
                val entry = resolvedActions.getOrNull(slot)
                if (entry != null) {
                    val (actIdx, label) = entry
                    val actItem = item.actions.getOrNull(actIdx)
                    rv.setViewVisibility(slotIds[slot], View.VISIBLE)
                    rv.setViewPadding(slotIds[slot], actionPadHPx, actionPadVPx, actionPadHPx, actionPadVPx)

                    val rawBmp = if (settings.showNotificationActionIcons) actItem?.iconBitmap else null
                    val actBmp = if (budget != null) budget.tryTake(rawBmp) else rawBmp
                    if (actBmp != null) {
                        rv.setViewVisibility(iconIds[slot], View.VISIBLE)
                        rv.setImageViewBitmap(iconIds[slot], actBmp)
                        WidgetScaleHelper.setSquareDp(rv, iconIds[slot], actionIconDp)
                        if (actItem?.iconIsMonochrome == true) {
                            WidgetThemeColor.setColorFilter(rv, iconIds[slot], mode, isLight, lAction, dAction)
                        } else {
                            WidgetThemeColor.clearColorFilter(rv, iconIds[slot])
                        }
                    } else {
                        rv.setViewVisibility(iconIds[slot], View.GONE)
                    }

                    if (label.isNotBlank()) {
                        rv.setViewVisibility(labelIds[slot], View.VISIBLE)
                        WidgetTextStyler.setText(rv, labelIds[slot], label, font, settings.notifActionStyle)
                        WidgetThemeColor.setTextColor(rv, labelIds[slot], mode, isLight, lAction, dAction)
                        WidgetScaleHelper.setTextSp(rv, labelIds[slot], actionSp)
                    } else {
                        rv.setViewVisibility(labelIds[slot], View.GONE)
                    }

                    rv.setOnClickFillInIntent(slotIds[slot], Intent().apply {
                        action = DashboardWidgetProvider.ACTION_TRIGGER_NOTIF_ACTION
                        putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                        putExtra(DashboardWidgetProvider.EXTRA_ACTION_INDEX, actIdx)
                    })
                } else {
                    rv.setViewVisibility(slotIds[slot], View.GONE)
                }
            }
            for (d in dotIds.indices) {
                if (d + 1 < resolvedActions.size) {
                    rv.setViewVisibility(dotIds[d], View.VISIBLE)
                    WidgetThemeColor.setTextColor(rv, dotIds[d], mode, isLight, lDot, dDot)
                    WidgetScaleHelper.setTextSp(rv, dotIds[d], actionSp)
                } else {
                    rv.setViewVisibility(dotIds[d], View.GONE)
                }
            }
        }

        return rv
    }

    private fun bindMediaControls(
        rv: RemoteViews,
        item: ActiveNotificationItem,
        settings: com.anu.dashboardwidget.model.DashboardSettings,
        density: Float,
        isLight: Boolean,
        lAction: Int,
        dAction: Int,
        lMeta: Int,
        dMeta: Int,
        actionSp: Float,
        budget: CollectionBitmapBudget?
    ) {
        val mode = settings.themeMode
        val mediaProg = item.mediaProgress
        val mediaBtnDp = settings.mediaControlIconSizeDp.toFloat()
        val playBtnDp = (settings.mediaControlIconSizeDp + 4).coerceIn(24, 48).toFloat()
        val slotIds = intArrayOf(
            R.id.row_media_slot_0, R.id.row_media_slot_1, R.id.row_media_slot_2,
            R.id.row_media_slot_3, R.id.row_media_slot_4, R.id.row_media_slot_5
        )
        val iconIds = intArrayOf(
            R.id.row_media_icon_0, R.id.row_media_icon_1, R.id.row_media_icon_2,
            R.id.row_media_icon_3, R.id.row_media_icon_4, R.id.row_media_icon_5
        )
        val dotIds = intArrayOf(
            R.id.row_media_dot_0, R.id.row_media_dot_1, R.id.row_media_dot_2,
            R.id.row_media_dot_3, R.id.row_media_dot_4
        )
        for (slot in slotIds.indices) {
            rv.setViewVisibility(slotIds[slot], View.GONE)
        }
        for (d in dotIds.indices) {
            rv.setViewVisibility(dotIds[d], View.GONE)
        }

        val mediaPadHPx = (4f * density).roundToInt()
        val mediaPadVPx = (settings.notifActionRowPaddingVerticalDp * density).roundToInt()

        var renderedCount = 0
        if (item.actions.isNotEmpty()) {
            val isPlaying = mediaProg?.isPlaying
            val maxSlots = slotIds.size
            for (actIdx in item.actions.indices) {
                if (renderedCount >= maxSlots) break
                val act = item.actions[actIdx]
                val mapped = resolveMediaActionIcon(act.title, isPlaying)
                val actBmp = if (mapped == null) {
                    if (budget != null) budget.tryTake(act.iconBitmap) else act.iconBitmap
                } else {
                    null
                }
                val fillIn = Intent().apply {
                    action = DashboardWidgetProvider.ACTION_TRIGGER_NOTIF_ACTION
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                    putExtra(DashboardWidgetProvider.EXTRA_ACTION_INDEX, actIdx)
                }
                when {
                    mapped != null -> {
                        val (iconRes, isPrimary) = mapped
                        val slotId = slotIds[renderedCount]
                        val iconId = iconIds[renderedCount]
                        rv.setViewVisibility(slotId, View.VISIBLE)
                        rv.setViewPadding(slotId, mediaPadHPx, mediaPadVPx, mediaPadHPx, mediaPadVPx)
                        rv.setImageViewResource(iconId, iconRes)
                        WidgetThemeColor.setColorFilter(rv, iconId, mode, isLight, lAction, dAction)
                        WidgetScaleHelper.setSquareDp(rv, iconId, if (isPrimary) playBtnDp else mediaBtnDp)
                        rv.setOnClickFillInIntent(slotId, fillIn)
                        renderedCount++
                    }
                    actBmp != null -> {
                        val slotId = slotIds[renderedCount]
                        val iconId = iconIds[renderedCount]
                        rv.setViewVisibility(slotId, View.VISIBLE)
                        rv.setViewPadding(slotId, mediaPadHPx, mediaPadVPx, mediaPadHPx, mediaPadVPx)
                        rv.setImageViewBitmap(iconId, actBmp)
                        if (act.iconIsMonochrome) {
                            WidgetThemeColor.setColorFilter(rv, iconId, mode, isLight, lAction, dAction)
                        } else {
                            WidgetThemeColor.clearColorFilter(rv, iconId)
                        }
                        WidgetScaleHelper.setSquareDp(rv, iconId, mediaBtnDp)
                        rv.setOnClickFillInIntent(slotId, fillIn)
                        renderedCount++
                    }
                }
            }
        } else if (mediaProg?.hasMediaController == true) {
            val flags = mediaProg.supportedActions
            val fallbackButtons = buildList {
                if ((flags and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L) {
                    add(Triple(R.drawable.ic_media_prev, false, DashboardWidgetProvider.ACTION_MEDIA_PREV))
                }
                val canPlayPause = flags == 0L || (flags and (PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)) != 0L
                if (canPlayPause) {
                    add(Triple(if (mediaProg.isPlaying) R.drawable.ic_media_pause else R.drawable.ic_media_play, true, DashboardWidgetProvider.ACTION_MEDIA_PLAY_PAUSE))
                }
                if ((flags and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L) {
                    add(Triple(R.drawable.ic_media_next, false, DashboardWidgetProvider.ACTION_MEDIA_NEXT))
                }
            }
            for ((iconRes, isPrimary, broadcastAction) in fallbackButtons) {
                if (renderedCount >= slotIds.size) break
                val slotId = slotIds[renderedCount]
                val iconId = iconIds[renderedCount]
                rv.setViewVisibility(slotId, View.VISIBLE)
                rv.setViewPadding(slotId, mediaPadHPx, mediaPadVPx, mediaPadHPx, mediaPadVPx)
                rv.setImageViewResource(iconId, iconRes)
                WidgetThemeColor.setColorFilter(rv, iconId, mode, isLight, lAction, dAction)
                WidgetScaleHelper.setSquareDp(rv, iconId, if (isPrimary) playBtnDp else mediaBtnDp)
                rv.setOnClickFillInIntent(slotId, Intent().apply {
                    action = broadcastAction
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                })
                renderedCount++
            }
        }

        if (renderedCount > 0) {
            rv.setViewVisibility(R.id.row_media_divider, View.VISIBLE)
            WidgetThemeColor.setBackgroundColor(rv, R.id.row_media_divider, mode, isLight, 0x220F172A, 0x26FFFFFF)
            rv.setViewVisibility(R.id.row_media_controls_bar, View.VISIBLE)
            val lDot = (lMeta and 0x00FFFFFF) or (0x99 shl 24)
            val dDot = (dMeta and 0x00FFFFFF) or (0x99 shl 24)
            for (d in dotIds.indices) {
                if (d + 1 < renderedCount) {
                    rv.setViewVisibility(dotIds[d], View.VISIBLE)
                    WidgetThemeColor.setTextColor(rv, dotIds[d], mode, isLight, lDot, dDot)
                    WidgetScaleHelper.setTextSp(rv, dotIds[d], actionSp)
                } else {
                    rv.setViewVisibility(dotIds[d], View.GONE)
                }
            }
        } else {
            rv.setViewVisibility(R.id.row_media_divider, View.GONE)
            rv.setViewVisibility(R.id.row_media_controls_bar, View.GONE)
        }
    }

    internal fun resolveMediaActionIcon(title: String, isPlaying: Boolean?): Pair<Int, Boolean>? {
        val norm = title.trim().lowercase(Locale.ROOT)
        if (norm.isEmpty()) return null
        return when {
            norm.contains("play") && norm.contains("pause") -> {
                val icon = if (isPlaying == true) R.drawable.ic_media_pause else R.drawable.ic_media_play
                icon to true
            }
            norm.contains("rewind") ||
                norm.contains("replay") ||
                norm.contains("seek back") ||
                norm.contains("backward") ||
                norm.contains("back 10") ||
                norm.contains("back 15") ||
                norm.contains("back 30") ||
                norm.contains("-10") ||
                norm.contains("-15") ||
                norm.contains("-30") -> R.drawable.ic_media_replay to false
            norm.contains("fast forward") ||
                norm.contains("fast-forward") ||
                norm.contains("seek forward") ||
                norm.contains("forward") ||
                norm.contains("+10") ||
                norm.contains("+15") ||
                norm.contains("+30") -> R.drawable.ic_media_forward to false
            norm.contains("previous") || norm == "prev" || norm.startsWith("prev ") || norm == "back" ->
                R.drawable.ic_media_prev to false
            norm.contains("next") || norm == "skip" ->
                R.drawable.ic_media_next to false
            norm.contains("pause") || norm.contains("suspend") ->
                R.drawable.ic_media_pause to true
            (norm == "play" || norm.startsWith("play ") || norm.contains("resume")) && !norm.contains("playlist") ->
                R.drawable.ic_media_play to true
            norm == "stop" || norm.startsWith("stop ") ->
                R.drawable.ic_media_stop to false
            norm.contains("shuffle") -> R.drawable.ic_media_shuffle to false
            norm.contains("repeat") || norm.contains("loop") -> R.drawable.ic_media_repeat to false
            (norm.contains("like") && !norm.contains("dislike")) ||
                norm.contains("favorite") ||
                norm.contains("favourite") ||
                norm.contains("love") ||
                norm.contains("heart") -> R.drawable.ic_media_favorite to false
            norm == "close" || norm == "dismiss" || norm == "cancel" || norm == "exit" ->
                R.drawable.ic_close to false
            else -> null
        }
    }

    private fun tintProgressBar(
        rv: RemoteViews,
        mode: com.anu.dashboardwidget.model.WidgetThemeMode,
        isLight: Boolean,
        lightColorArgb: Int,
        darkColorArgb: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val lTint = ColorStateList.valueOf(lightColorArgb or (0xFF shl 24))
            val dTint = ColorStateList.valueOf(darkColorArgb or (0xFF shl 24))
            if (mode == com.anu.dashboardwidget.model.WidgetThemeMode.SYSTEM) {
                rv.setColorStateList(R.id.row_progress_bar, "setProgressTintList", lTint, dTint)
            } else {
                val fixed = if (isLight) lTint else dTint
                rv.setColorStateList(R.id.row_progress_bar, "setProgressTintList", fixed, fixed)
            }
        }
    }

    internal fun adjustBorderColorForContrast(colorArgb: Int, isLight: Boolean): Int {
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
}
