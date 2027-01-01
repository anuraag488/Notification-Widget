package com.anu.dashboardwidget.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class WeatherSnapshot(
    val locationName: String,
    val temperatureDisplay: String,
    val conditionText: String,
    val conditionType: String? = null,
    val isDaytime: Boolean = true,
    val feelsLikeDisplay: String? = null,
    val highDisplay: String? = null,
    val lowDisplay: String? = null,
    val humidityPercent: Int? = null,
    val precipitationChancePercent: Int? = null,
    val windDisplay: String? = null,
    val sunriseTime: String? = null,
    val sunsetTime: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault val fetchedAtMillis: Long = System.currentTimeMillis()
)

sealed interface WeatherUiState {
    data object Idle : WeatherUiState
    data class Loading(val previous: WeatherSnapshot? = null) : WeatherUiState
    data class Loaded(val snapshot: WeatherSnapshot) : WeatherUiState
    data class Error(val message: String, val previous: WeatherSnapshot? = null) : WeatherUiState
}

@Immutable
@Serializable
data class UpcomingCalendarEvent(
    val eventId: Long,
    val title: String,
    val beginMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val displayColor: Int
)

@Immutable
data class InstalledAppEntry(
    val packageName: String,
    val label: String
)
