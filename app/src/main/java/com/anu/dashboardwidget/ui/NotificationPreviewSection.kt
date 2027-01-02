package com.anu.dashboardwidget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.widget.NotificationRowBinder
import com.anu.dashboardwidget.widget.WidgetTextStyler
import java.util.Locale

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

@Immutable
private data class SamplePreviewBubble(
    val sender: String,
    val text: String,
    val time: String,
    val isSelf: Boolean,
    val attachmentLabel: String? = null
)

private val SAMPLE_PREVIEW_BUBBLES: List<SamplePreviewBubble> = listOf(
    SamplePreviewBubble("Riya", "Are we still leaving at 7 AM?", "11:41", false),
    SamplePreviewBubble("Riya", "I'll bring coffee for everyone", "11:42", false),
    SamplePreviewBubble("Dev", "Packed the tent and snacks", "11:44", false, attachmentLabel = "Photo"),
    SamplePreviewBubble("You", "Yep, see you both at the gate!", "11:45", true)
)

private val PREVIEW_SKY_BRUSH: Brush = Brush.verticalGradient(
    listOf(Color(0xFF1D4ED8), Color(0xFF7C3AED), Color(0xFFF97316))
)
private val PREVIEW_BACKDROP_LIGHT_BRUSH: Brush = Brush.linearGradient(
    listOf(Color(0xFFCBD5E1), Color(0xFFE2E8F0))
)
private val PREVIEW_BACKDROP_DARK_BRUSH: Brush = Brush.linearGradient(
    listOf(Color(0xFF090D16), Color(0xFF172033))
)
private val PREVIEW_AVATAR_CONTACT_BRUSH: Brush = Brush.linearGradient(
    listOf(Color(0xFF0F766E), Color(0xFF2DD4BF))
)

private fun adjustPreviewBorderColor(colorArgb: Int, isLight: Boolean): Color =
    Color(NotificationRowBinder.adjustBorderColorForContrast(colorArgb, isLight))

@Composable
internal fun NotificationCardPreviewSection(settings: DashboardSettings) {
    val systemDark = isSystemInDarkTheme()
    var selectedStyle by rememberSaveable { mutableStateOf(NotificationPreviewStyle.STANDARD) }
    var previewLightInSystem by remember(systemDark) { mutableStateOf(!systemDark) }

    val isLight = when (settings.themeMode) {
        WidgetThemeMode.LIGHT -> true
        WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> false
        WidgetThemeMode.SYSTEM -> previewLightInSystem
    }

    val scheme = settings.activeColors(isLight)
    val accentColor = Color(settings.accentOption.colorArgbFor(isLight))
    val cardCorner = settings.cardCornerRadiusDp.dp
    val titleColor = scheme.notifTitleColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF000000) else Color(0xFFFFFFFF)
    val bodyColor = scheme.notifBodyColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF000000) else Color(0xFFFFFFFF)
    val metaColor = scheme.notifMetaColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF000000) else Color(0xFFFFFFFF)
    val actionColor = scheme.notifActionTextColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF000000) else Color(0xFFFFFFFF)
    val emptyColor = scheme.emptyNotifsColorArgb?.let { Color(it) } ?: Color(0xFFFF0000)
    val cardFillColor = (scheme.cardBgColorArgb?.let { Color(it) }
        ?: if (isLight) Color.White else if (settings.themeMode == WidgetThemeMode.AMOLED) Color(0xFF11141C) else Color(0xFF1E2534))
        .copy(alpha = settings.cardOpacityPercent.coerceIn(0, 100) / 100f)

    val widgetBaseBg = scheme.widgetBgColorArgb?.let { Color(it) }
        ?: if (isLight) Color(0xFFF4F7FC) else if (settings.themeMode == WidgetThemeMode.AMOLED) Color.Black else Color(0xFF141822)
    val widgetBgAlpha = settings.backgroundOpacityPercent.coerceIn(0, 100) / 100f
    val backdropShape = RoundedCornerShape(settings.cornerRadiusDp.dp)

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Notification Card Preview",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Preview how your colors, sizes & layout look for each style",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (settings.themeMode == WidgetThemeMode.SYSTEM) {
                TextButton(onClick = { previewLightInSystem = !previewLightInSystem }) {
                    Text(if (isLight) "Light" else "Dark")
                }
            } else {
                Text(
                    text = settings.themeMode.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NotificationPreviewStyle.entries.forEach { style ->
                FilterChip(
                    selected = selectedStyle == style,
                    onClick = { selectedStyle = style },
                    label = { Text(style.label) }
                )
            }
        }

        // Compact wallpaper/widget-container backdrop so opacity, border & Light/Dark contrast match the real widget
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(backdropShape)
                .background(
                    if (isLight) PREVIEW_BACKDROP_LIGHT_BRUSH else PREVIEW_BACKDROP_DARK_BRUSH
                )
        ) {
            val containerMod = if (settings.showWidgetBackground) {
                Modifier
                    .fillMaxWidth()
                    .background(widgetBaseBg.copy(alpha = widgetBgAlpha), backdropShape)
                    .then(
                        if (settings.showWidgetBorder) {
                            Modifier.border(
                                width = 1.dp,
                                color = (if (isLight) Color(0xFF0F172A) else Color.White).copy(alpha = 0x36 / 255f),
                                shape = backdropShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .padding(
                        horizontal = settings.widgetPaddingHorizontalDp.dp,
                        vertical = settings.widgetPaddingVerticalDp.dp
                    )
            } else {
                Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = settings.widgetPaddingHorizontalDp.dp,
                        vertical = settings.widgetPaddingVerticalDp.dp
                    )
            }

            Box(modifier = containerMod) {
                if (selectedStyle == NotificationPreviewStyle.EMPTY) {
                    val emptyMsg = settings.emptyNotifsText.trim()
                    if (emptyMsg.isNotEmpty()) {
                        val font = settings.widgetFontFamily
                        Text(
                            text = emptyMsg,
                            fontSize = settings.emptyNotifsTextSp.sp,
                            fontFamily = font.toComposeFontFamily(),
                            fontWeight = settings.emptyNotifsStyle.toComposeWeight(font),
                            fontStyle = settings.emptyNotifsStyle.toComposeFontStyle(),
                            color = emptyColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.fillMaxWidth().height(48.dp))
                    }
                } else {
                    PreviewNotificationCard(
                        style = selectedStyle,
                        settings = settings,
                        isLight = isLight,
                        cardFillColor = cardFillColor,
                        cardCorner = cardCorner,
                        accentColor = accentColor,
                        titleColor = titleColor,
                        bodyColor = bodyColor,
                        metaColor = metaColor,
                        actionColor = actionColor
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewNotificationCard(
    style: NotificationPreviewStyle,
    settings: DashboardSettings,
    isLight: Boolean,
    cardFillColor: Color,
    cardCorner: androidx.compose.ui.unit.Dp,
    accentColor: Color,
    titleColor: Color,
    bodyColor: Color,
    metaColor: Color,
    actionColor: Color
) {
    val fullText = settings.showFullNotificationText
    val font = settings.widgetFontFamily
    val composeFont = font.toComposeFontFamily()
    val isLeftPill = settings.quickPillPosition == QuickPillPosition.LEFT
    val hasCustomMeta = settings.activeColors(isLight).notifMetaColorArgb != null

    val sampleAccentArgb = when (style) {
        NotificationPreviewStyle.STANDARD -> 0xFFEA4335.toInt()
        NotificationPreviewStyle.MESSAGING -> 0xFF25D366.toInt()
        NotificationPreviewStyle.BIG_PICTURE -> 0xFF38BDF8.toInt()
        NotificationPreviewStyle.VIDEO_AUDIO -> 0xFF8B5CF6.toInt()
        NotificationPreviewStyle.MEDIA -> 0xFF1DB954.toInt()
        NotificationPreviewStyle.CALL -> 0xFF16A34A.toInt()
        NotificationPreviewStyle.PROGRESS -> settings.accentOption.colorArgbFor(isLight)
        NotificationPreviewStyle.PINNED_RULE -> 0xFFF59E0B.toInt()
        NotificationPreviewStyle.EMPTY -> settings.accentOption.colorArgbFor(isLight)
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
        NotificationPreviewStyle.VIDEO_AUDIO -> listOf("▶ Video (0:18)", "♪ Audio (0:24)").joinToString("\n\n")
        NotificationPreviewStyle.MEDIA -> "M83 • Hurry Up, We're Dreaming"
        NotificationPreviewStyle.CALL -> "Incoming voice call"
        NotificationPreviewStyle.PROGRESS -> "142 MB of 210 MB • 12s remaining"
        NotificationPreviewStyle.PINNED_RULE -> "Your one-time login code is 482910. Valid for 5 minutes."
        NotificationPreviewStyle.EMPTY -> ""
    }
    var previewChatExpanded by remember(style) { mutableStateOf(false) }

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

    val quickPill: @Composable () -> Unit = {
        if (canDismiss) {
            val pillShape = RoundedCornerShape(settings.notifQuickPillCornerRadiusDp.dp)
            val pillBgColor = (if (isLight) Color(0xFF0F172A) else Color.White).copy(alpha = 0x20 / 255f)
            val snoozeTint = if (isLight) Color(0xFF475569) else Color(0xFFCBD5E1)
            val dismissTint = if (isLight) Color(0xFFDC2626) else Color(0xFFFCA5A5)
            val btnDp = settings.notifQuickPillIconSizeDp.dp
            val iconInnerDp = (settings.notifQuickPillIconSizeDp * 0.65f).dp

            val pillBorderColor = (if (isLight) Color(0xFF0F172A) else Color.White).copy(
                alpha = if (isLight) 0x22 / 255f else 0x2C / 255f
            )
            Row(
                modifier = Modifier
                    .clip(pillShape)
                    .background(pillBgColor)
                    .border(0.75.dp, pillBorderColor, pillShape)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (isLeftPill) {
                    Box(modifier = Modifier.size(btnDp), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Dismiss", tint = dismissTint, modifier = Modifier.size(iconInnerDp))
                    }
                    if (settings.showSnoozeButton) {
                        Box(modifier = Modifier.size(btnDp), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_snooze), contentDescription = "Snooze", tint = snoozeTint, modifier = Modifier.size(iconInnerDp))
                        }
                    }
                } else {
                    if (settings.showSnoozeButton) {
                        Box(modifier = Modifier.size(btnDp), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_snooze), contentDescription = "Snooze", tint = snoozeTint, modifier = Modifier.size(iconInnerDp))
                        }
                    }
                    Box(modifier = Modifier.size(btnDp), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Dismiss", tint = dismissTint, modifier = Modifier.size(iconInnerDp))
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardCorner))
            .background(cardFillColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(cardCorner))
            .padding(
                horizontal = settings.notifCardPaddingHorizontalDp.dp,
                vertical = settings.notifCardPaddingVerticalDp.dp
            )
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isLeftPill && canDismiss) {
                quickPill()
                Spacer(modifier = Modifier.width(6.dp))
            }
            Box(
                modifier = Modifier
                    .size(settings.notifAppIconSizeDp.dp)
                    .clip(CircleShape)
                    .background(borderColor.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.ic_notifications),
                    contentDescription = null,
                    tint = borderColor,
                    modifier = Modifier.size((settings.notifAppIconSizeDp * 0.62f).dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = appHeader,
                fontSize = settings.notifMetaTextSp.sp,
                fontFamily = composeFont,
                color = appHeaderColor,
                fontWeight = settings.notifMetaStyle.toComposeWeight(font),
                fontStyle = settings.notifMetaStyle.toComposeFontStyle(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = headerTime,
                fontSize = settings.notifMetaTextSp.sp,
                fontFamily = composeFont,
                color = if (isChronoTime && !hasCustomMeta) borderColor else metaColor,
                fontWeight = settings.notifMetaStyle.toComposeWeight(font),
                fontStyle = settings.notifMetaStyle.toComposeFontStyle(),
                maxLines = 1
            )
            if (!isLeftPill && canDismiss) {
                Spacer(modifier = Modifier.width(6.dp))
                quickPill()
            }
        }

        // Body Row + Optional Large Icon (Media Album Art / Call Avatar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = settings.notifTitleTextSp.sp,
                    fontFamily = composeFont,
                    color = titleColor,
                    fontWeight = settings.notifTitleStyle.toComposeWeight(font),
                    fontStyle = settings.notifTitleStyle.toComposeFontStyle(),
                    maxLines = if (fullText) 6 else 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (style != NotificationPreviewStyle.MESSAGING && body.isNotBlank()) {
                    Text(
                        text = body,
                        fontSize = settings.notifBodyTextSp.sp,
                        lineHeight = (settings.notifBodyTextSp + 3).sp,
                        fontFamily = composeFont,
                        fontWeight = settings.notifBodyStyle.toComposeWeight(font),
                        fontStyle = settings.notifBodyStyle.toComposeFontStyle(),
                        color = bodyColor,
                        maxLines = if (fullText) 40 else if (isMultiMessage) 4 else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            if (style == NotificationPreviewStyle.MEDIA ||
                style == NotificationPreviewStyle.CALL ||
                style == NotificationPreviewStyle.BIG_PICTURE
            ) {
                Spacer(modifier = Modifier.width(8.dp))
                PreviewLargeAvatar(
                    sizeDp = settings.notifLargeIconSizeDp,
                    isMedia = style == NotificationPreviewStyle.MEDIA,
                    initials = if (style == NotificationPreviewStyle.BIG_PICTURE) "RI" else "AS",
                    accent = borderColor
                )
            }
        }

        // Optional MessagingStyle Chat Bubbles Preview (mirrors anu-launcher & widget bubbles)
        if (style == NotificationPreviewStyle.MESSAGING) {
            PreviewChatBubblesSection(
                settings = settings,
                isLight = isLight,
                expanded = fullText || previewChatExpanded,
                onToggleExpanded = { previewChatExpanded = !previewChatExpanded },
                bodyColor = bodyColor,
                metaColor = metaColor,
                accentColor = accentColor,
                modifier = Modifier.padding(top = 5.dp)
            )
        }

        // Optional Big Picture / Video Thumbnail Preview
        if (style == NotificationPreviewStyle.BIG_PICTURE || style == NotificationPreviewStyle.VIDEO_AUDIO) {
            PreviewBigPictureBox(
                heightDp = settings.notifBigPictureHeightDp,
                showPlayBadge = style == NotificationPreviewStyle.VIDEO_AUDIO,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        // Optional Progress Bar (Media / Progress)
        if (style == NotificationPreviewStyle.MEDIA || style == NotificationPreviewStyle.PROGRESS) {
            val fraction = if (style == NotificationPreviewStyle.MEDIA) 0.43f else 0.68f
            val startLbl = if (style == NotificationPreviewStyle.MEDIA) "Playing • 1:42" else "68%"
            val endLbl = if (style == NotificationPreviewStyle.MEDIA) "3:58" else "68/100"
            Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                LinearProgressIndicator(
                    progress = { fraction },
                    color = accentColor,
                    trackColor = Color(0x3394A3B8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(99.dp))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = startLbl,
                        fontSize = (settings.notifMetaTextSp - 0.5f).coerceAtLeast(8f).sp,
                        fontFamily = composeFont,
                        fontWeight = settings.notifMetaStyle.toComposeWeight(font),
                        fontStyle = settings.notifMetaStyle.toComposeFontStyle(),
                        color = metaColor,
                        maxLines = 1
                    )
                    Text(
                        text = endLbl,
                        fontSize = (settings.notifMetaTextSp - 0.5f).coerceAtLeast(8f).sp,
                        fontFamily = composeFont,
                        fontWeight = settings.notifMetaStyle.toComposeWeight(font),
                        fontStyle = settings.notifMetaStyle.toComposeFontStyle(),
                        color = metaColor,
                        maxLines = 1
                    )
                }
            }
        }

        // Optional Media Controls Bar (Divider + Equal-Width Backgroundless Icons Separated by Dots)
        if (style == NotificationPreviewStyle.MEDIA && settings.showNotificationActions) {
            HorizontalDivider(
                color = if (isLight) Color(0x220F172A) else Color(0x26FFFFFF),
                modifier = Modifier.padding(top = 5.dp, bottom = 2.dp)
            )
            val baseDp = settings.mediaControlIconSizeDp
            val playDp = (baseDp + 4).coerceIn(24, 48)
            val icons = listOf(
                R.drawable.ic_media_prev to baseDp,
                R.drawable.ic_media_pause to playDp,
                R.drawable.ic_media_next to baseDp,
                R.drawable.ic_media_favorite to baseDp,
                R.drawable.ic_media_shuffle to baseDp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                icons.forEachIndexed { idx, (resId, sz) ->
                    if (idx > 0) {
                        Text(
                            text = "•",
                            fontSize = settings.notifActionTextSp.sp,
                            color = metaColor.copy(alpha = 0.60f),
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp, vertical = settings.notifActionRowPaddingVerticalDp.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painterResource(resId),
                            contentDescription = null,
                            tint = actionColor,
                            modifier = Modifier.size((sz - 8).coerceAtLeast(14).dp)
                        )
                    }
                }
            }
        }

        // Optional CallStyle Buttons
        if (style == NotificationPreviewStyle.CALL) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF16A34A))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(painterResource(R.drawable.ic_call_answer), contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Answer", fontSize = settings.notifActionTextSp.sp, fontFamily = composeFont, color = Color.White, fontWeight = settings.notifActionStyle.toComposeWeight(font), fontStyle = settings.notifActionStyle.toComposeFontStyle())
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFDC2626))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(painterResource(R.drawable.ic_call_end), contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Decline", fontSize = settings.notifActionTextSp.sp, fontFamily = composeFont, color = Color.White, fontWeight = settings.notifActionStyle.toComposeWeight(font), fontStyle = settings.notifActionStyle.toComposeFontStyle())
                }
            }
        }

        // Standard Bottom Action Buttons (Divider + Equal-Width Dot-Separated)
        if (settings.showNotificationActions && standardActions.isNotEmpty()) {
            HorizontalDivider(
                color = if (isLight) Color(0x220F172A) else Color(0x26FFFFFF),
                modifier = Modifier.padding(top = 5.dp, bottom = 2.dp)
            )
            val actionIconDp = settings.notifActionIconSizeDp.dp
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                standardActions.forEachIndexed { idx, (label, iconRes) ->
                    if (idx > 0) {
                        Text(
                            text = "•",
                            fontSize = settings.notifActionTextSp.sp,
                            color = metaColor.copy(alpha = 0.60f),
                            modifier = Modifier.padding(horizontal = 3.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp, vertical = settings.notifActionRowPaddingVerticalDp.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (settings.showNotificationActionIcons && iconRes != null) {
                            Icon(
                                painterResource(iconRes),
                                contentDescription = null,
                                tint = actionColor,
                                modifier = Modifier.size(actionIconDp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = label,
                            fontSize = settings.notifActionTextSp.sp,
                            fontFamily = composeFont,
                            color = actionColor,
                            fontWeight = settings.notifActionStyle.toComposeWeight(font),
                            fontStyle = settings.notifActionStyle.toComposeFontStyle(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewChatBubblesSection(
    settings: DashboardSettings,
    isLight: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    bodyColor: Color,
    metaColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val filtered = remember(settings.hideSelfMessages) {
        if (settings.hideSelfMessages) {
            SAMPLE_PREVIEW_BUBBLES.filterNot { it.isSelf }.ifEmpty { SAMPLE_PREVIEW_BUBBLES }
        } else {
            SAMPLE_PREVIEW_BUBBLES
        }
    }
    val hiddenCount = (filtered.size - 3).coerceAtLeast(0)
    val visible = if (expanded || hiddenCount == 0) filtered else filtered.takeLast(3)
    val font = settings.widgetFontFamily
    val composeFont = font.toComposeFontFamily()
    val headerSp = (settings.notifMetaTextSp - 0.5f).coerceAtLeast(9f).sp
    val timeSp = (settings.notifMetaTextSp - 1.5f).coerceAtLeast(8.5f).sp
    val chipFill = if (isLight) Color(0x162563EB) else Color(0x245B9BFF)
    val chipBorder = if (isLight) Color(0x4D2563EB) else Color(0x5C5B9BFF)
    val inFill = if (isLight) Color(0x120F172A) else Color(0x1AFFFFFF)
    val inBorder = if (isLight) Color(0x260F172A) else Color(0x2AFFFFFF)
    val outFill = if (isLight) Color(0x1F2563EB) else Color(0x305B9BFF)
    val outBorder = if (isLight) Color(0x592563EB) else Color(0x6B5B9BFF)
    val avatarDp = (settings.notifAppIconSizeDp * 0.95f).coerceIn(16f, 28f).dp

    Column(modifier = modifier.fillMaxWidth()) {
        if (!settings.showFullNotificationText && hiddenCount > 0) {
            Box(
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(chipFill)
                    .border(0.75.dp, chipBorder, RoundedCornerShape(999.dp))
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (expanded) "Show fewer messages" else "Show $hiddenCount earlier message${if (hiddenCount == 1) "" else "s"}",
                    fontSize = headerSp,
                    fontFamily = composeFont,
                    fontWeight = FontWeight.Medium,
                    color = accentColor
                )
            }
        }

        visible.forEachIndexed { idx, msg ->
            val prev = visible.getOrNull(idx - 1)
            val next = visible.getOrNull(idx + 1)
            val isCont = prev != null && prev.isSelf == msg.isSelf && prev.sender.equals(msg.sender, ignoreCase = true)
            val isLast = next == null || next.isSelf != msg.isSelf || !next.sender.equals(msg.sender, ignoreCase = true)
            val showTime = settings.showMessageTimestamps && (isLast || msg.time != next.time)
            val senderColor = if (msg.isSelf) accentColor else Color(WidgetTextStyler.senderColorForName(msg.sender, isLight))
            val shape = if (msg.isSelf) {
                RoundedCornerShape(14.dp, if (isCont) 7.dp else 14.dp, 4.dp, 14.dp)
            } else {
                RoundedCornerShape(if (isCont) 7.dp else 4.dp, 14.dp, 14.dp, 14.dp)
            }
            val topPad = when {
                idx == 0 -> 0.dp
                isCont -> 3.dp
                else -> 6.dp
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (msg.isSelf) 24.dp else 0.dp,
                        end = if (msg.isSelf) 0.dp else 14.dp,
                        top = topPad
                    ),
                horizontalArrangement = if (msg.isSelf) Arrangement.End else Arrangement.Start,
                verticalAlignment = Alignment.Top
            ) {
                if (!msg.isSelf) {
                    if (isCont) {
                        Spacer(modifier = Modifier.width(avatarDp + 6.dp))
                    } else {
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp, end = 6.dp)
                                .size(avatarDp)
                                .clip(CircleShape)
                                .background(senderColor.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = msg.sender.take(1).uppercase(Locale.ROOT),
                                fontSize = (avatarDp.value * 0.48f).coerceIn(8.5f, 13f).sp,
                                fontWeight = FontWeight.Bold,
                                color = senderColor
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .clip(shape)
                        .background(if (msg.isSelf) outFill else inFill)
                        .border(0.75.dp, if (msg.isSelf) outBorder else inBorder, shape)
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    horizontalAlignment = if (msg.isSelf) Alignment.End else Alignment.Start
                ) {
                    if (!isCont) {
                        Text(
                            text = if (msg.isSelf) "You" else msg.sender,
                            fontSize = headerSp,
                            fontFamily = composeFont,
                            fontWeight = FontWeight.Bold,
                            color = senderColor,
                            maxLines = 1
                        )
                    }
                    if (!msg.attachmentLabel.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(chipFill)
                                .border(0.75.dp, chipBorder, RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = msg.attachmentLabel,
                                fontSize = headerSp,
                                fontFamily = composeFont,
                                fontWeight = FontWeight.Medium,
                                color = accentColor
                            )
                        }
                    }
                    if (msg.text.isNotBlank()) {
                        Text(
                            text = msg.text,
                            fontSize = settings.notifBodyTextSp.sp,
                            lineHeight = (settings.notifBodyTextSp + 3).sp,
                            fontFamily = composeFont,
                            fontWeight = settings.notifBodyStyle.toComposeWeight(font),
                            fontStyle = settings.notifBodyStyle.toComposeFontStyle(),
                            color = bodyColor,
                            modifier = Modifier.padding(top = 1.dp)
                        )
                    }
                    if (showTime) {
                        Text(
                            text = msg.time,
                            fontSize = timeSp,
                            fontFamily = composeFont,
                            color = metaColor.copy(alpha = 0.72f),
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewLargeAvatar(sizeDp: Int, isMedia: Boolean, initials: String = "AS", accent: Color) {
    val avatarBrush = remember(isMedia, accent) {
        if (isMedia) Brush.linearGradient(listOf(Color(0xFF1E1B4B), accent))
        else PREVIEW_AVATAR_CONTACT_BRUSH
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(if (isMedia) 8.dp else 999.dp))
            .background(avatarBrush),
        contentAlignment = Alignment.Center
    ) {
        if (isMedia) {
            Icon(
                painterResource(R.drawable.ic_media_play),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size((sizeDp * 0.48f).dp)
            )
        } else {
            Text(
                text = initials,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (sizeDp * 0.34f).coerceIn(10f, 20f).sp
            )
        }
    }
}

@Composable
private fun PreviewBigPictureBox(
    heightDp: Int,
    showPlayBadge: Boolean,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val sampleAspect = 16f / 9f
        val availW = if (maxWidth.value.isFinite()) maxWidth else 280.dp
        val fitH = (availW / sampleAspect).coerceAtMost(heightDp.dp)
        val fitW = (fitH * sampleAspect).coerceAtMost(availW)
        val backHill = remember { Path() }
        val frontHill = remember { Path() }
        val playTri = remember { Path() }
        Canvas(
            modifier = Modifier
                .width(fitW)
                .height(fitH)
                .clip(RoundedCornerShape(8.dp))
        ) {
            drawRect(brush = PREVIEW_SKY_BRUSH)
            drawCircle(
                color = Color(0xFFFDE047),
                radius = size.minDimension * 0.16f,
                center = Offset(size.width * 0.72f, size.height * 0.34f)
            )
            backHill.reset()
            backHill.moveTo(0f, size.height * 0.74f)
            backHill.lineTo(size.width * 0.28f, size.height * 0.48f)
            backHill.lineTo(size.width * 0.58f, size.height * 0.68f)
            backHill.lineTo(size.width * 0.85f, size.height * 0.52f)
            backHill.lineTo(size.width, size.height * 0.66f)
            backHill.lineTo(size.width, size.height)
            backHill.lineTo(0f, size.height)
            backHill.close()
            drawPath(backHill, color = Color(0xFF312E81))

            frontHill.reset()
            frontHill.moveTo(0f, size.height * 0.84f)
            frontHill.lineTo(size.width * 0.38f, size.height * 0.66f)
            frontHill.lineTo(size.width * 0.76f, size.height * 0.82f)
            frontHill.lineTo(size.width, size.height * 0.72f)
            frontHill.lineTo(size.width, size.height)
            frontHill.lineTo(0f, size.height)
            frontHill.close()
            drawPath(frontHill, color = Color(0xFF0F172A))

            if (showPlayBadge) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val r = (size.minDimension * 0.20f).coerceIn(14.dp.toPx(), 26.dp.toPx())
                drawCircle(color = Color(0xAA000000), radius = r, center = Offset(cx, cy))
                playTri.reset()
                playTri.moveTo(cx - r * 0.28f, cy - r * 0.42f)
                playTri.lineTo(cx + r * 0.48f, cy)
                playTri.lineTo(cx - r * 0.28f, cy + r * 0.42f)
                playTri.close()
                drawPath(playTri, color = Color.White)
            }
        }
    }
}
