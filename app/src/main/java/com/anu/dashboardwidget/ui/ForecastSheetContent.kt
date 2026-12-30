package com.anu.dashboardwidget.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.WeatherRepository
import com.anu.dashboardwidget.model.WeatherExtendedForecast
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.widget.WeatherIconRenderer

@Composable
fun ForecastSheetContent(
    snapshot: WeatherSnapshot,
    useFahrenheit: Boolean,
    isLightSurface: Boolean,
    onRefresh: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var refreshNonce by remember { mutableIntStateOf(0) }
    var forecast by remember(snapshot.latitude, snapshot.longitude, useFahrenheit) {
        mutableStateOf<WeatherExtendedForecast?>(null)
    }
    var errorMsg by remember(snapshot.latitude, snapshot.longitude, useFahrenheit) {
        mutableStateOf<String?>(null)
    }
    var loading by remember(snapshot.latitude, snapshot.longitude, useFahrenheit) {
        mutableStateOf(true)
    }

    LaunchedEffect(snapshot.latitude, snapshot.longitude, useFahrenheit, refreshNonce) {
        loading = true
        errorMsg = null
        WeatherRepository.fetchExtendedForecast(context, snapshot, useFahrenheit)
            .onSuccess { forecast = it }
            .onFailure { errorMsg = it.message ?: "Unable to load forecast" }
        loading = false
    }

    val currentIconRes = remember(snapshot.conditionType, snapshot.isDaytime, isLightSurface) {
        WeatherIconRenderer.resolveWeatherIconRes(snapshot.conditionType, snapshot.isDaytime, isLightSurface)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(currentIconRes),
                contentDescription = snapshot.conditionText,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${snapshot.temperatureDisplay} • ${snapshot.conditionText}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = snapshot.locationName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = {
                refreshNonce++
                onRefresh()
            }) {
                Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh")
            }
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Close")
            }
        }

        val detailChips = buildList {
            snapshot.feelsLikeDisplay?.let { add("Feels $it") }
            if (snapshot.highDisplay != null && snapshot.lowDisplay != null) {
                add("H ${snapshot.highDisplay} / L ${snapshot.lowDisplay}")
            }
            snapshot.humidityPercent?.let { add("Humidity $it%") }
            snapshot.precipitationChancePercent?.let { add("Rain $it%") }
            snapshot.windDisplay?.let { add("Wind $it") }
            if (snapshot.sunriseTime != null && snapshot.sunsetTime != null) {
                add("↑${snapshot.sunriseTime} ↓${snapshot.sunsetTime}")
            }
        }
        if (detailChips.isNotEmpty()) {
            Text(
                text = detailChips.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        when {
            loading -> {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
            errorMsg != null -> {
                Text(
                    text = errorMsg ?: "Forecast unavailable",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            forecast != null -> {
                val fc = forecast!!
                if (fc.hourly.isNotEmpty()) {
                    Text(
                        text = "Hourly",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(fc.hourly) { pt ->
                            val iconRes = remember(pt.conditionType, pt.isDaytime, isLightSurface) {
                                WeatherIconRenderer.resolveWeatherIconRes(pt.conditionType, pt.isDaytime, isLightSurface)
                            }
                            Column(
                                modifier = Modifier
                                    .widthIn(min = 64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(pt.timeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                Image(painter = painterResource(iconRes), contentDescription = null, modifier = Modifier.size(26.dp))
                                Text(pt.temperatureDisplay, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    text = pt.precipitationPercent?.takeIf { it > 0 }?.let { "$it%" } ?: " ",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                if (fc.daily.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "7-Day Forecast",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    fc.daily.forEach { day ->
                        val iconRes = remember(day.conditionType, isLightSurface) {
                            WeatherIconRenderer.resolveWeatherIconRes(day.conditionType, true, isLightSurface)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = day.dayLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (day.precipitationPercent != null && day.precipitationPercent > 0) {
                                Text(
                                    text = "${day.precipitationPercent}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            }
                            Image(painter = painterResource(iconRes), contentDescription = null, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "${day.lowDisplay} / ${day.highDisplay}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}
