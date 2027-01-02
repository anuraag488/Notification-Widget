package com.anu.dashboardwidget.widget

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.WidgetTextStyle
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.NotificationHub
import java.util.Locale
import kotlin.math.roundToInt

internal object NotificationChatBubbleBinder {

    private const val COLLAPSED_CHAT_MESSAGE_LIMIT = 3

    fun resolveChatChipBgRes(mode: WidgetThemeMode): Int = when (mode) {
        WidgetThemeMode.SYSTEM -> R.drawable.widget_chat_chip_bg_sys
        WidgetThemeMode.LIGHT -> R.drawable.widget_chat_chip_bg_light
        WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> R.drawable.widget_chat_chip_bg_dark
    }

    private fun resolveChatBubbleBgRes(
        isSelf: Boolean,
        isContinuation: Boolean,
        mode: WidgetThemeMode
    ): Int = when {
        isSelf && !isContinuation -> when (mode) {
            WidgetThemeMode.SYSTEM -> R.drawable.widget_chat_bubble_out_first_sys
            WidgetThemeMode.LIGHT -> R.drawable.widget_chat_bubble_out_first_light
            WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> R.drawable.widget_chat_bubble_out_first_dark
        }
        isSelf -> when (mode) {
            WidgetThemeMode.SYSTEM -> R.drawable.widget_chat_bubble_out_cont_sys
            WidgetThemeMode.LIGHT -> R.drawable.widget_chat_bubble_out_cont_light
            WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> R.drawable.widget_chat_bubble_out_cont_dark
        }
        !isContinuation -> when (mode) {
            WidgetThemeMode.SYSTEM -> R.drawable.widget_chat_bubble_in_first_sys
            WidgetThemeMode.LIGHT -> R.drawable.widget_chat_bubble_in_first_light
            WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> R.drawable.widget_chat_bubble_in_first_dark
        }
        else -> when (mode) {
            WidgetThemeMode.SYSTEM -> R.drawable.widget_chat_bubble_in_cont_sys
            WidgetThemeMode.LIGHT -> R.drawable.widget_chat_bubble_in_cont_light
            WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> R.drawable.widget_chat_bubble_in_cont_dark
        }
    }

    fun bind(
        context: Context,
        parentRv: RemoteViews,
        item: ActiveNotificationItem,
        settings: DashboardSettings,
        isLight: Boolean,
        is24h: Boolean,
        lBody: Int,
        dBody: Int,
        lMeta: Int,
        dMeta: Int,
        lightAccentColor: Int,
        darkAccentColor: Int,
        budget: CollectionBitmapBudget?
    ) {
        val filtered = if (settings.hideSelfMessages) {
            item.messages.filterNot { it.isFromSelf }.ifEmpty { item.messages }
        } else {
            item.messages
        }
        if (filtered.isEmpty()) {
            parentRv.setViewVisibility(R.id.row_messages_container, View.GONE)
            return
        }

        val mode = settings.themeMode
        val font = settings.widgetFontFamily
        val density = context.resources.displayMetrics.density
        val bodySp = settings.notifBodyTextSp.toFloat()
        val headerSp = (settings.notifMetaTextSp - 0.5f).coerceAtLeast(9f)
        val timeSp = (settings.notifMetaTextSp - 1.5f).coerceAtLeast(8.5f)
        val chipBgRes = resolveChatChipBgRes(mode)
        val lAccent = NotificationRowBinder.adjustBorderColorForContrast(lightAccentColor, isLight = true)
        val dAccent = NotificationRowBinder.adjustBorderColorForContrast(darkAccentColor, isLight = false)
        val lMutedTime = (lMeta and 0x00FFFFFF) or (0xB8 shl 24)
        val dMutedTime = (dMeta and 0x00FFFFFF) or (0xB8 shl 24)
        val inlinePhotoMaxHeightPx = (settings.notifBigPictureHeightDp * 0.85f * density).roundToInt()
            .coerceIn((80f * density).roundToInt(), (220f * density).roundToInt())

        val hiddenCount = (filtered.size - COLLAPSED_CHAT_MESSAGE_LIMIT).coerceAtLeast(0)
        val isExpanded = settings.showFullNotificationText || NotificationHub.isConversationExpanded(item.key)
        val visibleMessages = if (isExpanded || hiddenCount == 0) {
            filtered
        } else {
            filtered.takeLast(COLLAPSED_CHAT_MESSAGE_LIMIT)
        }

        val showExpandChip = !settings.showFullNotificationText && hiddenCount > 0
        if (showExpandChip) {
            val chipRv = RemoteViews(context.packageName, R.layout.widget_chat_expand_chip)
            val chipLabel = if (isExpanded) {
                "Show fewer messages"
            } else {
                "Show $hiddenCount earlier message${if (hiddenCount == 1) "" else "s"}"
            }
            chipRv.setInt(R.id.chat_expand_chip, "setBackgroundResource", chipBgRes)
            WidgetTextStyler.setText(chipRv, R.id.chat_expand_chip, chipLabel, font, settings.notifMetaStyle)
            WidgetThemeColor.setTextColor(chipRv, R.id.chat_expand_chip, mode, isLight, lAccent, dAccent)
            WidgetScaleHelper.setTextSp(chipRv, R.id.chat_expand_chip, headerSp)
            chipRv.setOnClickFillInIntent(
                R.id.chat_expand_chip,
                Intent().apply {
                    action = DashboardWidgetProvider.ACTION_TOGGLE_CHAT_EXPANDED
                    putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, item.key)
                }
            )
            parentRv.addView(R.id.row_messages_container, chipRv)
        }

        val padInEndPx = (14f * density).roundToInt()
        val padOutStartPx = (24f * density).roundToInt()
        val gapContPx = (3f * density).roundToInt()
        val gapNewRunPx = (6f * density).roundToInt()
        val avatarSizeDp = (settings.notifAppIconSizeDp * 0.95f).coerceIn(16f, 28f)

        visibleMessages.forEachIndexed { idx, msg ->
            val prev = visibleMessages.getOrNull(idx - 1)
            val next = visibleMessages.getOrNull(idx + 1)
            val isContinuation = prev != null &&
                prev.isFromSelf == msg.isFromSelf &&
                prev.sender.equals(msg.sender, ignoreCase = true)
            val isLastInRun = next == null ||
                next.isFromSelf != msg.isFromSelf ||
                !next.sender.equals(msg.sender, ignoreCase = true)

            val showSenderHeader = !isContinuation && when {
                msg.isFromSelf -> true
                item.isGroupConversation -> msg.sender.isNotBlank()
                else -> msg.sender.isNotBlank() && !msg.sender.equals(item.title, ignoreCase = true)
            }

            val timestampText = if (settings.showMessageTimestamps && msg.timestampMillis > 0L) {
                val curTime = CalendarRepository.formatLocalTime(msg.timestampMillis, is24h)
                val nextTime = next?.timestampMillis?.takeIf { it > 0L }
                    ?.let { CalendarRepository.formatLocalTime(it, is24h) }.orEmpty()
                if (isLastInRun || curTime != nextTime) curTime else null
            } else {
                null
            }

            val layoutRes = if (msg.isFromSelf) {
                R.layout.widget_chat_bubble_outgoing
            } else {
                R.layout.widget_chat_bubble_incoming
            }
            val bubbleRv = RemoteViews(context.packageName, layoutRes)

            val topGapPx = when {
                idx == 0 -> 0
                isContinuation -> gapContPx
                else -> gapNewRunPx
            }
            if (msg.isFromSelf) {
                bubbleRv.setViewPadding(R.id.chat_row_root, padOutStartPx, topGapPx, 0, 0)
            } else {
                bubbleRv.setViewPadding(R.id.chat_row_root, 0, topGapPx, padInEndPx, 0)
            }

            bubbleRv.setInt(
                R.id.chat_bubble_box,
                "setBackgroundResource",
                resolveChatBubbleBgRes(msg.isFromSelf, isContinuation, mode)
            )

            val lSenderColor = if (msg.isFromSelf) lAccent else WidgetTextStyler.senderColorForName(msg.sender, isLight = true)
            val dSenderColor = if (msg.isFromSelf) dAccent else WidgetTextStyler.senderColorForName(msg.sender, isLight = false)

            // Group chat sender avatar (incoming only)
            if (!msg.isFromSelf) {
                if (item.isGroupConversation) {
                    WidgetScaleHelper.setSquareDp(bubbleRv, R.id.chat_avatar_slot, avatarSizeDp)
                    if (isContinuation) {
                        bubbleRv.setViewVisibility(R.id.chat_avatar_slot, View.INVISIBLE)
                    } else {
                        bubbleRv.setViewVisibility(R.id.chat_avatar_slot, View.VISIBLE)
                        val avatarBmp = if (budget != null) budget.tryTake(msg.senderAvatarBitmap) else msg.senderAvatarBitmap
                        if (avatarBmp != null) {
                            bubbleRv.setViewVisibility(R.id.chat_avatar_img, View.VISIBLE)
                            bubbleRv.setViewVisibility(R.id.chat_avatar_circle_bg, View.GONE)
                            bubbleRv.setViewVisibility(R.id.chat_avatar_initial, View.GONE)
                            bubbleRv.setImageViewBitmap(R.id.chat_avatar_img, avatarBmp)
                            WidgetScaleHelper.setSquareDp(bubbleRv, R.id.chat_avatar_img, avatarSizeDp)
                        } else {
                            bubbleRv.setViewVisibility(R.id.chat_avatar_img, View.GONE)
                            bubbleRv.setViewVisibility(R.id.chat_avatar_circle_bg, View.VISIBLE)
                            bubbleRv.setViewVisibility(R.id.chat_avatar_initial, View.VISIBLE)
                            WidgetThemeColor.setColorFilter(bubbleRv, R.id.chat_avatar_circle_bg, mode, isLight, lSenderColor, dSenderColor)
                            bubbleRv.setInt(R.id.chat_avatar_circle_bg, "setImageAlpha", 0x3A)
                            WidgetScaleHelper.setSquareDp(bubbleRv, R.id.chat_avatar_circle_bg, avatarSizeDp)
                            val initial = msg.sender.trim().take(1).uppercase(Locale.ROOT).ifEmpty { "?" }
                            WidgetTextStyler.setText(bubbleRv, R.id.chat_avatar_initial, initial, font, WidgetTextStyle.BOLD)
                            WidgetThemeColor.setTextColor(bubbleRv, R.id.chat_avatar_initial, mode, isLight, lSenderColor, dSenderColor)
                            WidgetScaleHelper.setSquareDp(bubbleRv, R.id.chat_avatar_initial, avatarSizeDp)
                            WidgetScaleHelper.setTextSp(bubbleRv, R.id.chat_avatar_initial, (avatarSizeDp * 0.48f).coerceIn(8.5f, 13f))
                        }
                    }
                } else {
                    bubbleRv.setViewVisibility(R.id.chat_avatar_slot, View.GONE)
                }
            }

            if (showSenderHeader) {
                bubbleRv.setViewVisibility(R.id.chat_sender, View.VISIBLE)
                val senderLabel = if (msg.isFromSelf) "You" else msg.sender
                WidgetTextStyler.setText(bubbleRv, R.id.chat_sender, senderLabel, font, WidgetTextStyle.BOLD)
                WidgetThemeColor.setTextColor(bubbleRv, R.id.chat_sender, mode, isLight, lSenderColor, dSenderColor)
                WidgetScaleHelper.setTextSp(bubbleRv, R.id.chat_sender, headerSp)
            } else {
                bubbleRv.setViewVisibility(R.id.chat_sender, View.GONE)
            }

            val attachBmp = if (budget != null) budget.tryTake(msg.attachmentPreviewBitmap) else msg.attachmentPreviewBitmap
            if (attachBmp != null) {
                bubbleRv.setViewVisibility(R.id.chat_attach_preview, View.VISIBLE)
                bubbleRv.setViewVisibility(R.id.chat_attach_pill, View.GONE)
                bubbleRv.setInt(R.id.chat_attach_preview, "setMaxHeight", inlinePhotoMaxHeightPx)
                bubbleRv.setImageViewBitmap(R.id.chat_attach_preview, attachBmp)
            } else if (!msg.attachmentLabel.isNullOrBlank()) {
                bubbleRv.setViewVisibility(R.id.chat_attach_preview, View.GONE)
                bubbleRv.setViewVisibility(R.id.chat_attach_pill, View.VISIBLE)
                bubbleRv.setInt(R.id.chat_attach_pill, "setBackgroundResource", chipBgRes)
                WidgetTextStyler.setText(bubbleRv, R.id.chat_attach_pill, msg.attachmentLabel, font, settings.notifMetaStyle)
                WidgetThemeColor.setTextColor(bubbleRv, R.id.chat_attach_pill, mode, isLight, lAccent, dAccent)
                WidgetScaleHelper.setTextSp(bubbleRv, R.id.chat_attach_pill, headerSp)
            } else {
                bubbleRv.setViewVisibility(R.id.chat_attach_preview, View.GONE)
                bubbleRv.setViewVisibility(R.id.chat_attach_pill, View.GONE)
            }

            if (msg.text.isNotBlank()) {
                bubbleRv.setViewVisibility(R.id.chat_text, View.VISIBLE)
                WidgetTextStyler.setText(bubbleRv, R.id.chat_text, msg.text, font, settings.notifBodyStyle)
                WidgetThemeColor.setTextColor(bubbleRv, R.id.chat_text, mode, isLight, lBody, dBody)
                WidgetScaleHelper.setTextSp(bubbleRv, R.id.chat_text, bodySp)
                bubbleRv.setInt(R.id.chat_text, "setMaxLines", if (settings.showFullNotificationText) 20 else 6)
            } else {
                bubbleRv.setViewVisibility(R.id.chat_text, View.GONE)
            }

            if (!timestampText.isNullOrBlank()) {
                bubbleRv.setViewVisibility(R.id.chat_time, View.VISIBLE)
                WidgetTextStyler.setText(bubbleRv, R.id.chat_time, timestampText, font, settings.notifMetaStyle)
                WidgetThemeColor.setTextColor(bubbleRv, R.id.chat_time, mode, isLight, lMutedTime, dMutedTime)
                WidgetScaleHelper.setTextSp(bubbleRv, R.id.chat_time, timeSp)
            } else {
                bubbleRv.setViewVisibility(R.id.chat_time, View.GONE)
            }

            parentRv.addView(R.id.row_messages_container, bubbleRv)
        }
    }
}
