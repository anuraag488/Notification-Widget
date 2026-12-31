package com.anu.dashboardwidget.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.WeatherProviderOption
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.widget.WidgetTextStyler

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

private fun adjustPreviewBorderColor(colorArgb: Int, isLight: Boolean): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(colorArgb or (0xFF shl 24), hsv)
    if (isLight) {
        hsv[2] = hsv[2].coerceAtMost(0.76f)
        if (hsv[1] > 0.15f) hsv[1] = hsv[1].coerceAtLeast(0.45f)
    } else {
        hsv[2] = hsv[2].coerceAtLeast(0.56f)
        if (hsv[1] > 0.15f) hsv[1] = hsv[1].coerceAtLeast(0.38f)
    }
    return Color(AndroidColor.HSVToColor(0xFF, hsv))
}

@Composable
fun OverviewTabContent(
    settings: DashboardSettings,
    hasNotificationAccess: Boolean,
    hasCalendarPermission: Boolean,
    hasLocationPermission: Boolean,
    widgetCount: Int,
    onPinWidget: () -> Unit,
    onRefreshAll: () -> Unit,
    onRequestNotificationAccess: () -> Unit,
    onRequestCalendarPermission: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (widgetCount > 0) "$widgetCount widget${if (widgetCount == 1) "" else "s"} active" else "Add to Home Screen",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Resizable Weather + Calendar + Notifications widget",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefreshAll, modifier = Modifier.size(36.dp)) {
                    Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh widget", modifier = Modifier.size(19.dp))
                }
                Button(
                    onClick = onPinWidget,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_widgets), contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pin Widget", maxLines = 1, softWrap = false)
                }
            }
        }

        SectionCard {
            Text(
                text = "Permissions",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            PermissionRow(
                title = "Notification Access",
                subtitle = "Show, dismiss, snooze, reply & run rules",
                granted = hasNotificationAccess,
                onRequest = onRequestNotificationAccess
            )
            PermissionRow(
                title = "Calendar Access",
                subtitle = "Display upcoming agenda events",
                granted = hasCalendarPermission,
                onRequest = onRequestCalendarPermission
            )
            PermissionRow(
                title = "Location Access (Optional)",
                subtitle = "Auto-detect city (or set manual city in Weather tab)",
                granted = hasLocationPermission,
                onRequest = onRequestLocationPermission
            )
        }

        NotificationCardPreviewSection(settings = settings)
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun NotificationCardPreviewSection(settings: DashboardSettings) {
    val systemDark = isSystemInDarkTheme()
    var selectedStyle by remember { mutableStateOf(NotificationPreviewStyle.STANDARD) }
    var previewLightInSystem by remember(systemDark) { mutableStateOf(!systemDark) }

    val isLight = when (settings.themeMode) {
        WidgetThemeMode.LIGHT -> true
        WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> false
        WidgetThemeMode.SYSTEM -> previewLightInSystem
    }

    val scheme = settings.activeColors(isLight)
    val accentColor = Color(settings.accentOption.colorArgb)
    val cardCorner = settings.cardCornerRadiusDp.dp
    val titleColor = scheme.notifTitleColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF000000) else Color(0xFFFFFFFF)
    val bodyColor = scheme.notifBodyColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF000000) else Color(0xFFFFFFFF)
    val metaColor = scheme.notifMetaColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF000000) else Color(0xFFFFFFFF)
    val actionColor = scheme.notifActionTextColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF000000) else Color(0xFFFFFFFF)
    val emptyColor = scheme.emptyNotifsColorArgb?.let { Color(it) } ?: if (isLight) Color(0xFF000000) else Color(0xFFFFFFFF)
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
                    Brush.linearGradient(
                        if (isLight) listOf(Color(0xFFCBD5E1), Color(0xFFE2E8F0))
                        else listOf(Color(0xFF090D16), Color(0xFF172033))
                    )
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

            Row(
                modifier = Modifier
                    .clip(pillShape)
                    .background(pillBgColor)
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
                        color = metaColor,
                        maxLines = 1
                    )
                    Text(
                        text = endLbl,
                        fontSize = (settings.notifMetaTextSp - 0.5f).coerceAtLeast(8f).sp,
                        color = metaColor,
                        maxLines = 1
                    )
                }
            }
        }

        // Optional Media Controls Bar
        if (style == NotificationPreviewStyle.MEDIA && settings.showNotificationActions) {
            val pillBg = if (isLight) Color(0x1A0F172A) else Color(0x26FFFFFF)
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                icons.forEach { (resId, sz) ->
                    Box(
                        modifier = Modifier
                            .size(sz.dp)
                            .clip(CircleShape)
                            .background(pillBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painterResource(resId),
                            contentDescription = null,
                            tint = actionColor,
                            modifier = Modifier.size((sz * 0.56f).dp)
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
    data class SampleBubble(
        val sender: String,
        val text: String,
        val time: String,
        val isSelf: Boolean,
        val attachmentLabel: String? = null
    )
    val sample = remember {
        listOf(
            SampleBubble("Riya", "Are we still leaving at 7 AM?", "11:41", false),
            SampleBubble("Riya", "I'll bring coffee for everyone", "11:42", false),
            SampleBubble("Dev", "Packed the tent and snacks", "11:44", false, attachmentLabel = "Photo"),
            SampleBubble("You", "Yep, see you both at the gate!", "11:45", true)
        )
    }
    val filtered = remember(sample, settings.hideSelfMessages) {
        if (settings.hideSelfMessages) sample.filterNot { it.isSelf }.ifEmpty { sample } else sample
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
            val showTime = settings.showMessageTimestamps && (isLast || msg.time != next?.time)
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
                                text = msg.sender.take(1).uppercase(),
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
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(if (isMedia) 8.dp else 999.dp))
            .background(
                Brush.linearGradient(
                    if (isMedia) listOf(Color(0xFF1E1B4B), accent)
                    else listOf(Color(0xFF0F766E), Color(0xFF2DD4BF))
                )
            ),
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
        Canvas(
            modifier = Modifier
                .width(fitW)
                .height(fitH)
                .clip(RoundedCornerShape(8.dp))
        ) {
        // Scenic sunset sky gradient
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF1D4ED8), Color(0xFF7C3AED), Color(0xFFF97316))
            )
        )
        // Sun
        drawCircle(
            color = Color(0xFFFDE047),
            radius = size.minDimension * 0.16f,
            center = Offset(size.width * 0.72f, size.height * 0.34f)
        )
        // Back ridge
        val backHill = Path().apply {
            moveTo(0f, size.height * 0.74f)
            lineTo(size.width * 0.28f, size.height * 0.48f)
            lineTo(size.width * 0.58f, size.height * 0.68f)
            lineTo(size.width * 0.85f, size.height * 0.52f)
            lineTo(size.width, size.height * 0.66f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(backHill, color = Color(0xFF312E81))
        // Front ridge
        val frontHill = Path().apply {
            moveTo(0f, size.height * 0.84f)
            lineTo(size.width * 0.38f, size.height * 0.66f)
            lineTo(size.width * 0.76f, size.height * 0.82f)
            lineTo(size.width, size.height * 0.72f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(frontHill, color = Color(0xFF0F172A))

        if (showPlayBadge) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val r = (size.minDimension * 0.20f).coerceIn(14.dp.toPx(), 26.dp.toPx())
            drawCircle(color = Color(0xAA000000), radius = r, center = Offset(cx, cy))
            val tri = Path().apply {
                moveTo(cx - r * 0.28f, cy - r * 0.42f)
                lineTo(cx + r * 0.48f, cy)
                lineTo(cx - r * 0.28f, cy + r * 0.42f)
                close()
            }
            drawPath(tri, color = Color.White)
        }
        }
    }
}

private enum class LaunchAppTarget {
    WEATHER,
    CALENDAR
}

@Composable
fun WeatherAndCalendarTabContent(
    settings: DashboardSettings,
    installedApps: List<InstalledAppEntry> = emptyList(),
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onRefreshWeatherNow: () -> Unit
) {
    var manualCity by remember(settings.manualLocation) { mutableStateOf(settings.manualLocation) }
    var googleKey by remember(settings.googleWeatherApiKey) { mutableStateOf(settings.googleWeatherApiKey) }
    var owmKey by remember(settings.openWeatherApiKey) { mutableStateOf(settings.openWeatherApiKey) }
    val orderedFields = remember(settings.weatherInfoOrder) { settings.sanitized().weatherInfoOrder }
    var activeAppPicker by remember { mutableStateOf<LaunchAppTarget?>(null) }
    val appLabelByPkg = remember(installedApps) { installedApps.associate { it.packageName to it.label } }

    fun resolveSelectedAppLabel(pkg: String, defaultLabel: String): String {
        val clean = pkg.trim()
        if (clean.isEmpty()) return defaultLabel
        return appLabelByPkg[clean] ?: clean
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard {
            Text(
                text = "Weather Provider",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WeatherProviderOption.entries.forEach { option ->
                    FilterChip(
                        selected = settings.weatherProvider == option,
                        onClick = { onUpdateSettings { copy(weatherProvider = option) } },
                        label = { Text(option.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }

            if (settings.weatherProvider == WeatherProviderOption.GOOGLE) {
                OutlinedTextField(
                    value = googleKey,
                    onValueChange = { googleKey = it },
                    label = { Text("Google Weather API Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (settings.weatherProvider == WeatherProviderOption.OPEN_WEATHER_MAP) {
                OutlinedTextField(
                    value = owmKey,
                    onValueChange = { owmKey = it },
                    label = { Text("OpenWeather API Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = manualCity,
                onValueChange = { manualCity = it },
                label = { Text("Manual City (blank = use GPS)") },
                placeholder = { Text("e.g. Bhubaneswar, Mumbai, London") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onUpdateSettings {
                        copy(
                            manualLocation = manualCity.trim(),
                            googleWeatherApiKey = googleKey.trim(),
                            openWeatherApiKey = owmKey.trim()
                        )
                    }
                    onRefreshWeatherNow()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save & Refresh Weather")
            }
        }

        SectionCard {
            Text(
                text = "Weather Units & Refresh",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            ToggleSettingRow("Use Fahrenheit (°F)", settings.useFahrenheit) {
                onUpdateSettings { copy(useFahrenheit = it) }
            }
            StepperSettingRow(
                title = "Auto-refresh interval",
                valueLabel = "${settings.weatherUpdateIntervalMinutes} min",
                onDecrement = {
                    onUpdateSettings {
                        copy(weatherUpdateIntervalMinutes = (weatherUpdateIntervalMinutes - 15).coerceAtLeast(DashboardDefaults.MIN_UPDATE_MINUTES))
                    }
                },
                onIncrement = {
                    onUpdateSettings {
                        copy(weatherUpdateIntervalMinutes = (weatherUpdateIntervalMinutes + 15).coerceAtMost(DashboardDefaults.MAX_UPDATE_MINUTES))
                    }
                }
            )
            AppPickerSettingRow(
                title = "Weather app on tap",
                selectedLabel = resolveSelectedAppLabel(settings.weatherAppPackage, "Default (Google Weather)"),
                isCustom = settings.weatherAppPackage.isNotBlank(),
                onPick = { activeAppPicker = LaunchAppTarget.WEATHER },
                onReset = { onUpdateSettings { copy(weatherAppPackage = "") } }
            )
        }

        SectionCard {
            Text(
                text = "Weather Info & Display Order",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Toggle details and use arrows to reorder how they appear on the widget",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            orderedFields.forEachIndexed { idx, field ->
                val enabled = settings.isWeatherInfoEnabled(field)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onUpdateSettings { moveWeatherInfoField(field, -1) } },
                        enabled = idx > 0,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_up),
                            contentDescription = "Move up",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { onUpdateSettings { moveWeatherInfoField(field, +1) } },
                        enabled = idx < orderedFields.lastIndex,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_down),
                            contentDescription = "Move down",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Switch(
                        checked = enabled,
                        onCheckedChange = { on -> onUpdateSettings { withWeatherInfoEnabled(field, on) } }
                    )
                }
            }
        }

        SectionCard {
            Text(
                text = "Calendar Agenda",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            ToggleSettingRow("Show Calendar in Widget", settings.showCalendarSection) {
                onUpdateSettings { copy(showCalendarSection = it) }
            }
            StepperSettingRow(
                title = "Upcoming events shown",
                valueLabel = "${settings.calendarEventCount}",
                onDecrement = {
                    onUpdateSettings {
                        copy(calendarEventCount = (calendarEventCount - 1).coerceAtLeast(DashboardDefaults.MIN_CALENDAR_EVENTS))
                    }
                },
                onIncrement = {
                    onUpdateSettings {
                        copy(calendarEventCount = (calendarEventCount + 1).coerceAtMost(DashboardDefaults.MAX_CALENDAR_EVENTS))
                    }
                }
            )
            AppPickerSettingRow(
                title = "Calendar app on tap",
                selectedLabel = resolveSelectedAppLabel(settings.calendarAppPackage, "Default (System Calendar)"),
                isCustom = settings.calendarAppPackage.isNotBlank(),
                onPick = { activeAppPicker = LaunchAppTarget.CALENDAR },
                onReset = { onUpdateSettings { copy(calendarAppPackage = "") } }
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }

    activeAppPicker?.let { target ->
        val isWeather = target == LaunchAppTarget.WEATHER
        SingleAppPickerDialog(
            title = if (isWeather) "Choose Weather App" else "Choose Calendar App",
            defaultLabel = if (isWeather) "Default (Google Weather / Web)" else "Default (System Calendar)",
            selectedPackage = if (isWeather) settings.weatherAppPackage else settings.calendarAppPackage,
            installedApps = installedApps,
            onSelect = { pkg ->
                onUpdateSettings {
                    if (isWeather) copy(weatherAppPackage = pkg)
                    else copy(calendarAppPackage = pkg)
                }
                activeAppPicker = null
            },
            onDismiss = { activeAppPicker = null }
        )
    }
}

@Composable
private fun AppPickerSettingRow(
    title: String,
    selectedLabel: String,
    isCustom: Boolean,
    onPick: () -> Unit,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onPick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = selectedLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isCustom) {
            IconButton(onClick = onReset, modifier = Modifier.size(32.dp)) {
                Icon(
                    painterResource(R.drawable.ic_reset),
                    contentDescription = "Reset to default",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        OutlinedButton(
            onClick = onPick,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            modifier = Modifier.heightIn(min = 36.dp)
        ) {
            Text("Choose", maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun SingleAppPickerDialog(
    title: String,
    defaultLabel: String,
    selectedPackage: String,
    installedApps: List<InstalledAppEntry>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val cleanSelected = selectedPackage.trim()

    val mergedApps = remember(installedApps, cleanSelected) {
        val byPkg = LinkedHashMap<String, String>(installedApps.size + 2)
        installedApps.forEach { byPkg[it.packageName] = it.label }
        if (cleanSelected.isNotEmpty() && !byPkg.containsKey(cleanSelected)) {
            byPkg[cleanSelected] = cleanSelected
        }
        byPkg.entries
            .map { InstalledAppEntry(it.key, it.value) }
            .sortedWith(
                compareByDescending<InstalledAppEntry> { it.packageName == cleanSelected }
                    .thenBy { it.label.lowercase() }
            )
    }

    val filtered = remember(mergedApps, search) {
        val q = search.trim()
        if (q.isEmpty()) mergedApps
        else mergedApps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.weight(1f)) {
                    if (search.isBlank()) {
                        item(key = "__default__") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSelect("") }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(
                                    selected = cleanSelected.isEmpty(),
                                    onClick = { onSelect("") }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = defaultLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (cleanSelected.isEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (filtered.isEmpty()) {
                        item(key = "__empty__") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (installedApps.isEmpty()) "Loading installed apps…" else "No matching apps",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filtered, key = { it.packageName }) { app ->
                            val selected = app.packageName == cleanSelected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSelect(app.packageName) }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { onSelect(app.packageName) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!app.label.equals(app.packageName, ignoreCase = true)) {
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun SectionCard(
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content()
    }
}

@Composable
internal fun ToggleSettingRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun StepperSettingRow(
    title: String,
    valueLabel: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        OutlinedButton(
            onClick = onDecrement,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier.heightIn(min = 36.dp).widthIn(min = 40.dp)
        ) {
            Text("−")
        }
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 52.dp)
        )
        OutlinedButton(
            onClick = onIncrement,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier.heightIn(min = 36.dp).widthIn(min = 40.dp)
        ) {
            Text("+")
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onRequest: () -> Unit
) {
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = "Granted",
                tint = if (isDarkTheme) Color(0xFF34D399) else Color(0xFF059669),
                modifier = Modifier.size(22.dp)
            )
        } else {
            OutlinedButton(
                onClick = onRequest,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Text("Allow")
            }
        }
    }
}
