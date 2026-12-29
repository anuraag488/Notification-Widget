package com.anu.dashboardwidget.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.WeatherIconRenderer
import java.time.LocalDate

@Composable
fun OverviewTabContent(
    settings: DashboardSettings,
    weatherState: WeatherUiState,
    events: List<UpcomingCalendarEvent>,
    notifications: List<ActiveNotificationItem>,
    hasNotificationAccess: Boolean,
    hasCalendarPermission: Boolean,
    hasLocationPermission: Boolean,
    widgetCount: Int,
    onPinWidget: () -> Unit,
    onRefreshAll: () -> Unit,
    onOpenForecast: () -> Unit,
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
                horizontalArrangement = Arrangement.SpaceBetween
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
                Spacer(modifier = Modifier.width(8.dp))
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

        // Live Preview matching the real 50/50 Weather-Calendar + bordered Notifications + top-right pill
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

            val cardCorner = settings.cardCornerRadiusDp.dp

            if (settings.showWeatherSection || settings.showCalendarSection) {
                val isLightPreview = DashboardWidgetProvider.resolveIsLight(context, settings.themeMode)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .clip(RoundedCornerShape(cardCorner))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(cardCorner))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (settings.showWeatherSection) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = snap != null, onClick = onOpenForecast)
                                .padding(end = if (settings.showCalendarSection) 8.dp else 0.dp)
                        ) {
                            Text(
                                text = snap?.locationName?.ifBlank { "Weather" } ?: "Weather",
                                fontSize = settings.weatherInfoTextSp.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = when {
                                    snap != null -> snap.conditionText
                                    weatherState is WeatherUiState.Error -> weatherState.message
                                    weatherState is WeatherUiState.Loading -> "Updating…"
                                    else -> "Configure Weather"
                                },
                                fontSize = settings.weatherInfoTextSp.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(settings.calendarIconSizeDp.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = CalendarRepository.formatDayMonthDay(LocalDate.now()),
                                    fontSize = settings.calendarDateTextSp.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (events.isEmpty()) {
                                Text(
                                    text = if (hasCalendarPermission) "No upcoming events" else "Allow Calendar",
                                    fontSize = settings.calendarEventTextSp.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = CalendarRepository.formatCompactEventSchedule(ev, is24h),
                                            fontSize = (settings.calendarEventTextSp - 1).coerceAtLeast(8).sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (settings.showNotificationsSection) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Text(
                    text = "Active Notifications (${notifications.size})",
                    fontSize = (settings.notifMetaTextSp + 1).sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (notifications.isEmpty()) {
                    Text(
                        text = if (hasNotificationAccess) "All caught up" else "Enable Notification access above",
                        fontSize = settings.notifBodyTextSp.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                        .clip(RoundedCornerShape(999.dp))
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
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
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
                                    color = if (item.isRulePinned) borderColor else MaterialTheme.colorScheme.onSurfaceVariant,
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
                                fontWeight = FontWeight.SemiBold,
                                maxLines = if (settings.showFullNotificationText) 6 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.text.isNotBlank()) {
                                Text(
                                    text = item.text,
                                    fontSize = settings.notifBodyTextSp.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = if (settings.showFullNotificationText) 20 else 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val mp = item.mediaProgress
                            val sp = item.progress
                            if (item.isMedia && mp != null && mp.durationMs > 0L) {
                                val frac = (mp.positionMs.toFloat() / mp.durationMs.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = borderColor,
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(99.dp))
                                )
                            } else if (sp != null && !sp.indeterminate && sp.max > 0) {
                                val frac = (sp.progress.toFloat() / sp.max.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = borderColor,
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(99.dp))
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (settings.showNotificationsSection) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_clear_all), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(settings.bottomBarIconSizeDp.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear all", fontSize = settings.bottomBarTextSp.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_history), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(settings.bottomBarIconSizeDp.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("History", fontSize = settings.bottomBarTextSp.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_settings), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(settings.bottomBarIconSizeDp.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Settings", fontSize = settings.bottomBarTextSp.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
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
                text = "Weather Display",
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
            ToggleSettingRow("Show High / Low", settings.showHighLow) { onUpdateSettings { copy(showHighLow = it) } }
            ToggleSettingRow("Show Feels Like", settings.showFeelsLike) { onUpdateSettings { copy(showFeelsLike = it) } }
            ToggleSettingRow("Show Precipitation %", settings.showPrecipitation) { onUpdateSettings { copy(showPrecipitation = it) } }
            ToggleSettingRow("Show Humidity %", settings.showHumidity) { onUpdateSettings { copy(showHumidity = it) } }
            ToggleSettingRow("Show Wind Speed", settings.showWind) { onUpdateSettings { copy(showWind = it) } }
            ToggleSettingRow("Show Sunrise / Sunset", settings.showSunriseSunset) { onUpdateSettings { copy(showSunriseSunset = it) } }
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
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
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
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = onDecrement, modifier = Modifier.height(34.dp)) {
            Text("−")
        }
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        OutlinedButton(onClick = onIncrement, modifier = Modifier.height(34.dp)) {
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
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = "Granted",
                tint = Color(0xFF10B981),
                modifier = Modifier.size(22.dp)
            )
        } else {
            OutlinedButton(onClick = onRequest, modifier = Modifier.height(34.dp)) {
                Text("Allow")
            }
        }
    }
}
