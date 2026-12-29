package com.anu.dashboardwidget.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.UpcomingCalendarEvent
import com.anu.dashboardwidget.model.WeatherProviderOption
import com.anu.dashboardwidget.model.WeatherUiState
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.NotificationContentExtractor
import com.anu.dashboardwidget.widget.WeatherCalendarBinder
import com.anu.dashboardwidget.widget.WeatherIconRenderer
import java.time.LocalDate

@Composable
fun OverviewTabContent(
    settings: DashboardSettings,
    weatherState: WeatherUiState,
    events: List<UpcomingCalendarEvent>,
    notifications: List<ActiveNotificationItem>,
    totalNotificationCount: Int,
    hiddenNotificationCount: Int,
    hasNotificationAccess: Boolean,
    hasCalendarPermission: Boolean,
    hasLocationPermission: Boolean,
    widgetCount: Int,
    onPinWidget: () -> Unit,
    onRefreshAll: () -> Unit,
    onOpenWeatherTarget: () -> Unit,
    onRequestNotificationAccess: () -> Unit,
    onRequestCalendarPermission: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onDismissNotification: (String) -> Unit,
    onSnoozeNotification: (String) -> Unit
) {
    val context = LocalContext.current
    val is24h = remember(context) { DateFormat.is24HourFormat(context) }
    val snap = when (weatherState) {
        is WeatherUiState.Loaded -> weatherState.snapshot
        is WeatherUiState.Loading -> weatherState.previous
        is WeatherUiState.Error -> weatherState.previous
        WeatherUiState.Idle -> null
    }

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
                horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                Button(onClick = onPinWidget) {
                    Icon(painterResource(R.drawable.ic_widgets), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pin Widget")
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

        // Live Preview matching the real widget layout, background, opacity, corners & border
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Live Widget Preview",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = onRefreshAll, modifier = Modifier.size(32.dp)) {
                    Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                }
            }

            val systemDark = isSystemInDarkTheme()
            val isLightPreview = when (settings.themeMode) {
                WidgetThemeMode.LIGHT -> true
                WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> false
                WidgetThemeMode.SYSTEM -> !systemDark
            }
            val scheme = settings.activeColors(isLightPreview)
            val cardCorner = settings.cardCornerRadiusDp.dp
            val redAccent = if (isLightPreview) Color(0xFFDC2626) else Color(0xFFF87171)

            val weatherTempColor = scheme.weatherTempColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
            val weatherInfoColor = scheme.weatherInfoColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant
            val calDateColor = scheme.calendarDateColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
            val calEventColor = scheme.calendarEventColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
            val notifTitleColor = scheme.notifTitleColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
            val notifBodyColor = scheme.notifBodyColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant
            val notifMetaColor = scheme.notifMetaColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant
            val actionTextColor = scheme.notifActionTextColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
            val barColor = scheme.bottomBarColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant
            val previewCardBg = scheme.cardBgColorArgb?.let { Color(it).copy(alpha = 0.88f) }
                ?: if (isLightPreview) Color(0xE0FFFFFF)
                else if (settings.themeMode == WidgetThemeMode.AMOLED) Color(0xE011141C) else Color(0xE01E2534)
            val previewBarBg = scheme.bottomBarBgColorArgb?.let { Color(it).copy(alpha = 0.88f) }
                ?: previewCardBg

            val widgetBgAlpha = (settings.backgroundOpacityPercent.coerceIn(0, 100) / 100f)
            val widgetBaseBg = scheme.widgetBgColorArgb?.let { Color(it) }
                ?: if (isLightPreview) Color(0xFFF4F7FC)
                else if (settings.themeMode == WidgetThemeMode.AMOLED) Color.Black else Color(0xFF141822)
            val widgetContainerShape = RoundedCornerShape(settings.cornerRadiusDp.dp)
            val widgetContainerModifier = if (settings.showWidgetBackground) {
                Modifier
                    .fillMaxWidth()
                    .clip(widgetContainerShape)
                    .background(widgetBaseBg.copy(alpha = widgetBgAlpha))
                    .then(
                        if (settings.showWidgetBorder) {
                            Modifier.border(
                                width = 1.dp,
                                color = (if (isLightPreview) Color(0xFF0F172A) else Color.White).copy(alpha = 0.21f),
                                shape = widgetContainerShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .padding(10.dp)
            } else {
                Modifier.fillMaxWidth()
            }

            Column(
                modifier = widgetContainerModifier,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (settings.showWeatherSection || settings.showCalendarSection) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(cardCorner))
                            .background(previewCardBg)
                            .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(cardCorner))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (settings.showWeatherSection) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(onClick = onOpenWeatherTarget)
                                    .padding(end = if (settings.showCalendarSection) 8.dp else 0.dp)
                            ) {
                                Text(
                                    text = snap?.locationName?.ifBlank { "Weather" } ?: "Weather",
                                    fontSize = settings.weatherInfoTextSp.sp,
                                    color = weatherInfoColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val iconBmp = remember(snap?.conditionType, snap?.isDaytime, isLightPreview) {
                                        WeatherIconRenderer.renderWeatherIcon(
                                            snap?.conditionType ?: "PARTLY_CLOUDY",
                                            snap?.isDaytime ?: true,
                                            isLightPreview,
                                            90
                                        ).asImageBitmap()
                                    }
                                    Image(bitmap = iconBmp, contentDescription = null, modifier = Modifier.size(settings.weatherIconSizeDp.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = snap?.temperatureDisplay ?: "--°",
                                        fontSize = settings.weatherTempTextSp.sp,
                                        color = weatherTempColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (snap != null) {
                                    val ordered = remember(
                                        snap,
                                        settings.weatherInfoOrder,
                                        settings.showCondition,
                                        settings.showFeelsLike,
                                        settings.showHighLow,
                                        settings.showPrecipitation,
                                        settings.showHumidity,
                                        settings.showWind,
                                        settings.showSunriseSunset
                                    ) {
                                        WeatherCalendarBinder.buildOrderedWeatherInfoItems(snap, settings)
                                    }
                                    ordered.take(4).forEach { (_, text) ->
                                        Text(
                                            text = text,
                                            fontSize = settings.weatherInfoTextSp.sp,
                                            color = weatherInfoColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                } else {
                                    Text(
                                        text = when (weatherState) {
                                            is WeatherUiState.Error -> weatherState.message
                                            is WeatherUiState.Loading -> "Updating…"
                                            else -> "Tap to open weather"
                                        },
                                        fontSize = settings.weatherInfoTextSp.sp,
                                        color = weatherInfoColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (settings.showWeatherSection && settings.showCalendarSection) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                            )
                        }

                        if (settings.showCalendarSection) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = if (settings.showWeatherSection) 8.dp else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        painterResource(R.drawable.ic_calendar),
                                        contentDescription = null,
                                        tint = scheme.calendarDateColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(settings.calendarIconSizeDp.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = CalendarRepository.formatDayMonthDay(LocalDate.now()),
                                        fontSize = settings.calendarDateTextSp.sp,
                                        color = calDateColor,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (events.isEmpty()) {
                                    Text(
                                        text = if (hasCalendarPermission) "No upcoming events" else "Allow Calendar",
                                        fontSize = settings.calendarEventTextSp.sp,
                                        color = calEventColor.copy(alpha = 0.72f)
                                    )
                                } else {
                                    events.take(settings.calendarEventCount).forEach { ev ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .width(3.dp)
                                                    .height((settings.calendarEventTextSp + 2).dp)
                                                    .clip(RoundedCornerShape(99.dp))
                                                    .background(Color(ev.displayColor or (0xFF shl 24)))
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = ev.title,
                                                fontSize = settings.calendarEventTextSp.sp,
                                                color = calEventColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = CalendarRepository.formatCompactEventSchedule(ev, is24h),
                                                fontSize = (settings.calendarEventTextSp - 1).coerceAtLeast(8).sp,
                                                color = calEventColor.copy(alpha = 0.72f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (settings.showNotificationsSection) {
                    if (notifications.isEmpty()) {
                        Text(
                            text = if (hasNotificationAccess) "All caught up" else "Enable Notification access above",
                            fontSize = settings.notifBodyTextSp.sp,
                            color = notifBodyColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            textAlign = TextAlign.Center
                        )
                    } else {
                        val isLeftPill = settings.quickPillPosition == QuickPillPosition.LEFT
                        notifications.take(5).forEach { item ->
                            val borderColor = Color(
                                (item.ruleHighlightColorArgb ?: item.accentColorArgb ?: settings.accentOption.colorArgb) or (0xFF shl 24)
                            )
                            val quickPill: @Composable () -> Unit = {
                                if (item.isClearable && !item.isOngoing) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(settings.notifQuickPillCornerRadiusDp.dp))
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        val pillBtnDp = settings.notifQuickPillIconSizeDp.dp
                                        val innerDp = (settings.notifQuickPillIconSizeDp * 0.65f).dp
                                        if (isLeftPill) {
                                            IconButton(onClick = { onDismissNotification(item.key) }, modifier = Modifier.size(pillBtnDp)) {
                                                Icon(painterResource(R.drawable.ic_close), contentDescription = "Dismiss", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(innerDp))
                                            }
                                            if (settings.showSnoozeButton) {
                                                IconButton(onClick = { onSnoozeNotification(item.key) }, modifier = Modifier.size(pillBtnDp)) {
                                                    Icon(painterResource(R.drawable.ic_snooze), contentDescription = "Snooze", modifier = Modifier.size(innerDp))
                                                }
                                            }
                                        } else {
                                            if (settings.showSnoozeButton) {
                                                IconButton(onClick = { onSnoozeNotification(item.key) }, modifier = Modifier.size(pillBtnDp)) {
                                                    Icon(painterResource(R.drawable.ic_snooze), contentDescription = "Snooze", modifier = Modifier.size(innerDp))
                                                }
                                            }
                                            IconButton(onClick = { onDismissNotification(item.key) }, modifier = Modifier.size(pillBtnDp)) {
                                                Icon(painterResource(R.drawable.ic_close), contentDescription = "Dismiss", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(innerDp))
                                            }
                                        }
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(cardCorner))
                                    .background(previewCardBg)
                                    .border(1.5.dp, borderColor.copy(alpha = 0.85f), RoundedCornerShape(cardCorner))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isLeftPill) {
                                        quickPill()
                                        if (item.isClearable && !item.isOngoing) Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = "${if (item.isRulePinned) "★ " else ""}${item.appName}",
                                        fontSize = settings.notifMetaTextSp.sp,
                                        color = scheme.notifMetaColorArgb?.let { Color(it) }
                                            ?: if (item.isRulePinned) borderColor else notifMetaColor,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!isLeftPill) {
                                        if (item.isClearable && !item.isOngoing) Spacer(modifier = Modifier.width(6.dp))
                                        quickPill()
                                    }
                                }
                                Text(
                                    text = item.title,
                                    fontSize = settings.notifTitleTextSp.sp,
                                    color = notifTitleColor,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = if (settings.showFullNotificationText) 6 else 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val previewBody = remember(item.messages, item.text, item.title, item.isGroupConversation, settings.showFullNotificationText) {
                                    if (item.messages.isNotEmpty()) {
                                        NotificationContentExtractor.formatConversationMessages(
                                            messages = item.messages,
                                            title = item.title,
                                            isGroupConversation = item.isGroupConversation,
                                            maxMessages = if (settings.showFullNotificationText) 8 else 2
                                        )
                                    } else {
                                        item.text
                                    }
                                }
                                if (previewBody.isNotBlank()) {
                                    Text(
                                        text = previewBody,
                                        fontSize = settings.notifBodyTextSp.sp,
                                        color = notifBodyColor,
                                        maxLines = if (settings.showFullNotificationText) 24 else if (item.messages.size > 1) 4 else 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val previewPhoto = item.bigPictureBitmap
                                if (previewPhoto != null && !previewPhoto.isRecycled) {
                                    val photoImg = remember(previewPhoto) { previewPhoto.asImageBitmap() }
                                    Image(
                                        bitmap = photoImg,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp)
                                            .height(settings.notifBigPictureHeightDp.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                }
                                val mp = item.mediaProgress
                                val sp = item.progress
                                if (item.isMedia && mp != null && mp.durationMs > 0L) {
                                    val frac = (mp.positionMs.toFloat() / mp.durationMs.toFloat()).coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(99.dp))
                                    )
                                } else if (sp != null && !sp.indeterminate && sp.max > 0) {
                                    val frac = (sp.progress.toFloat() / sp.max.toFloat()).coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(99.dp))
                                    )
                                }
                                if (item.isMedia && settings.showNotificationActions) {
                                    val mediaBtnSize = settings.mediaControlIconSizeDp.dp
                                    val mediaBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                    Row(
                                        modifier = Modifier.padding(top = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        listOf(
                                            R.drawable.ic_media_prev,
                                            if (mp?.isPlaying == true) R.drawable.ic_media_pause else R.drawable.ic_media_play,
                                            R.drawable.ic_media_next
                                        ).forEachIndexed { idx, resId ->
                                            val boxSize = if (idx == 1) (settings.mediaControlIconSizeDp + 4).coerceAtMost(48).dp else mediaBtnSize
                                            Box(
                                                modifier = Modifier
                                                    .size(boxSize)
                                                    .clip(CircleShape)
                                                    .background(mediaBg),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    painterResource(resId),
                                                    contentDescription = null,
                                                    tint = actionTextColor,
                                                    modifier = Modifier.size((boxSize.value * 0.56f).dp)
                                                )
                                            }
                                        }
                                    }
                                } else if (settings.showNotificationActions && !item.isMedia) {
                                    val previewActs = remember(item.actions) {
                                        buildList {
                                            item.actions.firstOrNull { it.hasRemoteInput }?.let { add("Reply") }
                                            item.actions
                                                .filter { !it.hasRemoteInput && it.title.isNotBlank() }
                                                .take(4 - size)
                                                .forEach { add(it.title) }
                                        }
                                    }
                                    if (previewActs.isNotEmpty()) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                            modifier = Modifier.padding(top = 3.dp, bottom = 1.dp)
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            previewActs.forEachIndexed { idx, label ->
                                                if (idx > 0) {
                                                    Text(
                                                        text = "•",
                                                        fontSize = settings.notifActionTextSp.sp,
                                                        color = notifMetaColor.copy(alpha = 0.65f),
                                                        modifier = Modifier.padding(horizontal = 4.dp)
                                                    )
                                                }
                                                Text(
                                                    text = label,
                                                    fontSize = settings.notifActionTextSp.sp,
                                                    color = actionTextColor,
                                                    fontWeight = FontWeight.Bold,
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (hiddenNotificationCount > 0) {
                            val moreColor = scheme.moreNotifsColorArgb?.let { Color(it) } ?: notifMetaColor
                            Text(
                                text = "$hiddenNotificationCount more notification${if (hiddenNotificationCount == 1) "" else "s"}",
                                fontSize = settings.moreNotifsTextSp.sp,
                                color = moreColor,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        }
                    }
                }

                // Centered Non-Full-Width Pill Bottom Bar Preview
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val barShape = RoundedCornerShape(
                        if (settings.bottomBarCornerRadiusDp >= 28) 999.dp else settings.bottomBarCornerRadiusDp.dp
                    )
                    val showBottomRefresh = !settings.showWeatherSection && !settings.showCalendarSection
                    Row(
                        modifier = Modifier
                            .clip(barShape)
                            .background(previewBarBg)
                            .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), barShape)
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (settings.showNotificationsSection) {
                            Text(
                                text = "$totalNotificationCount",
                                fontSize = settings.bottomBarTextSp.sp,
                                color = redAccent,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                painterResource(R.drawable.ic_clear_all),
                                contentDescription = "Clear all",
                                tint = redAccent,
                                modifier = Modifier.size(settings.bottomBarIconSizeDp.dp)
                            )
                        }
                        Icon(
                            painterResource(R.drawable.ic_history),
                            contentDescription = "History",
                            tint = barColor,
                            modifier = Modifier.size(settings.bottomBarIconSizeDp.dp)
                        )
                        Icon(
                            painterResource(R.drawable.ic_settings),
                            contentDescription = "Settings",
                            tint = barColor,
                            modifier = Modifier.size(settings.bottomBarIconSizeDp.dp)
                        )
                        if (showBottomRefresh) {
                            Icon(
                                painterResource(R.drawable.ic_refresh),
                                contentDescription = "Refresh",
                                tint = barColor,
                                modifier = Modifier.size(settings.bottomBarIconSizeDp.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WeatherAndCalendarTabContent(
    settings: DashboardSettings,
    hasWeatherSnapshot: Boolean,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onRefreshWeatherNow: () -> Unit,
    onOpenForecast: () -> Unit
) {
    var manualCity by remember(settings.manualLocation) { mutableStateOf(settings.manualLocation) }
    var googleKey by remember(settings.googleWeatherApiKey) { mutableStateOf(settings.googleWeatherApiKey) }
    var owmKey by remember(settings.openWeatherApiKey) { mutableStateOf(settings.openWeatherApiKey) }
    val orderedFields = remember(settings.weatherInfoOrder) { settings.sanitized().weatherInfoOrder }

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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Weather Provider",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (hasWeatherSnapshot) {
                    TextButton(onClick = onOpenForecast) {
                        Text("7-Day Forecast")
                    }
                }
            }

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
        }
    }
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
