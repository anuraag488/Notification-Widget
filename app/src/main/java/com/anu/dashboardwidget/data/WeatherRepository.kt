package com.anu.dashboardwidget.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import com.anu.dashboardwidget.core.AppJson
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.model.DailyForecastPoint
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.HourlyForecastPoint
import com.anu.dashboardwidget.model.WeatherExtendedForecast
import com.anu.dashboardwidget.model.WeatherProviderOption
import com.anu.dashboardwidget.model.WeatherSnapshot
import com.anu.dashboardwidget.model.WeatherUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

private data class ResolvedCoords(
    val latitude: Double,
    val longitude: Double,
    val label: String
)

@Serializable
private data class OpenMeteoGeoResp(
    val results: List<OpenMeteoGeoItem>? = null
)

@Serializable
private data class OpenMeteoGeoItem(
    val name: String? = null,
    val admin1: String? = null,
    val country: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null
)

@Serializable
private data class OpenMeteoResp(
    val current: OpenMeteoCurrent? = null,
    val hourly: OpenMeteoHourly? = null,
    val daily: OpenMeteoDaily? = null
)

@Serializable
private data class OpenMeteoCurrent(
    val temperature_2m: Double? = null,
    val relative_humidity_2m: Double? = null,
    val apparent_temperature: Double? = null,
    val is_day: Int? = null,
    val weather_code: Int? = null,
    val wind_speed_10m: Double? = null
)

@Serializable
private data class OpenMeteoHourly(
    val time: List<String>? = null,
    val temperature_2m: List<Double?>? = null,
    val precipitation_probability: List<Int?>? = null,
    val weather_code: List<Int?>? = null,
    val is_day: List<Int?>? = null
)

@Serializable
private data class OpenMeteoDaily(
    val time: List<String>? = null,
    val weather_code: List<Int?>? = null,
    val temperature_2m_max: List<Double?>? = null,
    val temperature_2m_min: List<Double?>? = null,
    val sunrise: List<String>? = null,
    val sunset: List<String>? = null,
    val precipitation_probability_max: List<Int?>? = null
)

@Serializable
private data class GoogleWeatherResp(
    val isDaytime: Boolean? = null,
    val weatherCondition: GoogleConditionDto? = null,
    val temperature: GoogleTempDto? = null,
    val feelsLikeTemperature: GoogleTempDto? = null,
    val relativeHumidity: Int? = null,
    val precipitation: GooglePrecipDto? = null,
    val wind: GoogleWindDto? = null,
    val currentConditionsHistory: GoogleHistoryDto? = null
)

@Serializable
private data class GoogleConditionDto(
    val type: String? = null,
    val description: GoogleLocalizedTextDto? = null
)

@Serializable
private data class GoogleLocalizedTextDto(val text: String? = null)

@Serializable
private data class GoogleTempDto(val degrees: Double? = null)

@Serializable
private data class GooglePrecipDto(val probability: GoogleProbDto? = null)

@Serializable
private data class GoogleProbDto(val percent: Int? = null)

@Serializable
private data class GoogleWindDto(val speed: GoogleWindSpeedDto? = null)

@Serializable
private data class GoogleWindSpeedDto(val value: Double? = null, val unit: String? = null)

@Serializable
private data class GoogleHistoryDto(
    val maxTemperature: GoogleTempDto? = null,
    val minTemperature: GoogleTempDto? = null
)

@Serializable
private data class OwmCurrentResp(
    val weather: List<OwmWeatherDesc>? = null,
    val main: OwmMainDto? = null,
    val wind: OwmWindDto? = null,
    val sys: OwmSysDto? = null,
    val name: String? = null
)

@Serializable
private data class OwmWeatherDesc(
    val id: Int? = null,
    val main: String? = null,
    val description: String? = null,
    val icon: String? = null
)

@Serializable
private data class OwmMainDto(
    val temp: Double? = null,
    val feels_like: Double? = null,
    val temp_min: Double? = null,
    val temp_max: Double? = null,
    val humidity: Int? = null
)

@Serializable
private data class OwmWindDto(val speed: Double? = null)

@Serializable
private data class OwmSysDto(val sunrise: Long? = null, val sunset: Long? = null)

object WeatherRepository {
    private const val TAG = "WeatherRepository"
    private const val PREFS_NAME = "dashboard_weather_geo_cache"
    private const val KEY_LAT = "lat"
    private const val KEY_LON = "lon"
    private const val KEY_NAME = "name"
    private const val KEY_QUERY = "query"
    private const val MAX_HTTP_BYTES = 1024 * 1024
    private const val REVERSE_GEOCODE_REUSE_DELTA_DEG = 0.01
    private const val IN_FLIGHT_COALESCE_WINDOW_MS = 3_000L
    private val fetchMutex = Mutex()
    @Volatile
    private var lastFetchSignature: String? = null

    private data class WeatherFormatters(
        val localeTag: String,
        val hour24: DateTimeFormatter,
        val hour12: DateTimeFormatter,
        val time24: DateTimeFormatter,
        val time12: DateTimeFormatter,
        val dayMonthDay: DateTimeFormatter
    )

    @Volatile
    private var cachedFormatters: WeatherFormatters? = null

    private fun currentFormatters(): WeatherFormatters {
        val locale = Locale.getDefault()
        val tag = locale.toLanguageTag()
        cachedFormatters?.takeIf { it.localeTag == tag }?.let { return it }
        return WeatherFormatters(
            localeTag = tag,
            hour24 = DateTimeFormatter.ofPattern("HH:mm", locale),
            hour12 = DateTimeFormatter.ofPattern("h a", locale),
            time24 = DateTimeFormatter.ofPattern("HH:mm", locale),
            time12 = DateTimeFormatter.ofPattern("h:mm a", locale),
            dayMonthDay = DateTimeFormatter.ofPattern("EEE, MMM d", locale)
        ).also { cachedFormatters = it }
    }

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun fetchCurrentWeather(
        context: Context,
        settings: DashboardSettings
    ): WeatherUiState = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val signature = "${settings.weatherProvider.name}|${settings.manualLocation.trim().lowercase(Locale.ROOT)}|${settings.useFahrenheit}"
        fetchMutex.withLock {
            val previous = DashboardSnapshotStore.currentWeatherSnapshot()
            if (previous != null &&
                lastFetchSignature == signature &&
                (System.currentTimeMillis() - previous.fetchedAtMillis) in 0L..IN_FLIGHT_COALESCE_WINDOW_MS
            ) {
                return@withLock WeatherUiState.Loaded(previous)
            }
            if (!isNetworkAvailable(appCtx)) {
                return@withLock WeatherUiState.Error("Offline — showing cached weather", previous)
            }
            val provider = settings.weatherProvider
            val apiKey = settings.activeApiKey
            if (provider.requiresApiKey && apiKey.isBlank()) {
                return@withLock WeatherUiState.Error("Add ${provider.label} API key in settings", previous)
            }
            val coords = resolveCoordinates(appCtx, settings.manualLocation)
                ?: return@withLock WeatherUiState.Error(
                    if (settings.manualLocation.isBlank() && !hasLocationPermission(appCtx)) {
                        "Allow Location or enter a city in Weather settings"
                    } else {
                        "Could not resolve location"
                    },
                    previous
                )

            val is24h = DateFormat.is24HourFormat(appCtx)
            val result = runCatching {
                when (provider) {
                    WeatherProviderOption.OPEN_METEO -> fetchOpenMeteo(coords, settings.useFahrenheit, is24h)
                    WeatherProviderOption.GOOGLE -> fetchGoogleWeather(coords, apiKey, settings.useFahrenheit)
                    WeatherProviderOption.OPEN_WEATHER_MAP -> fetchOpenWeather(coords, apiKey, settings.useFahrenheit, is24h)
                }
            }
            result.fold(
                onSuccess = { snap ->
                    lastFetchSignature = signature
                    DashboardSnapshotStore.setWeatherState(appCtx, WeatherUiState.Loaded(snap))
                    WeatherUiState.Loaded(snap)
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    AppLogger.w(TAG, "Weather fetch failed", err)
                    val msg = err.message?.takeIf { it.isNotBlank() } ?: "Unable to fetch weather"
                    val state = WeatherUiState.Error(msg, previous)
                    DashboardSnapshotStore.setWeatherState(appCtx, state)
                    state
                }
            )
        }
    }

    suspend fun fetchExtendedForecast(
        context: Context,
        snapshot: WeatherSnapshot,
        useFahrenheit: Boolean
    ): Result<WeatherExtendedForecast> = withContext(Dispatchers.IO) {
        val lat = snapshot.latitude
        val lon = snapshot.longitude
        if (lat == null || lon == null) {
            return@withContext Result.failure(IllegalStateException("Location coordinates unavailable"))
        }
        if (!isNetworkAvailable(context.applicationContext)) {
            return@withContext Result.failure(IllegalStateException("Offline — connect to load forecast"))
        }
        val result = runCatching {
            val unitParam = if (useFahrenheit) "fahrenheit" else "celsius"
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$lat&longitude=$lon" +
                "&hourly=temperature_2m,precipitation_probability,weather_code,is_day" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&temperature_unit=$unitParam&forecast_days=7&timezone=auto"
            val raw = httpGet(url) ?: error("Forecast request failed")
            val dto = AppJson.decodeFromString<OpenMeteoResp>(raw)
            val is24h = DateFormat.is24HourFormat(context)
            val unitSym = if (useFahrenheit) "°F" else "°C"
            val nowLocal = LocalDateTime.now()
            val fmts = currentFormatters()
            val hourFmt = if (is24h) fmts.hour24 else fmts.hour12
            val dayFmt = fmts.dayMonthDay

            val hourlyPoints = buildList {
                val times = dto.hourly?.time.orEmpty()
                val temps = dto.hourly?.temperature_2m.orEmpty()
                val probs = dto.hourly?.precipitation_probability.orEmpty()
                val codes = dto.hourly?.weather_code.orEmpty()
                val days = dto.hourly?.is_day.orEmpty()
                for (i in times.indices) {
                    val ldt = runCatching { LocalDateTime.parse(times[i]) }.getOrNull() ?: continue
                    if (ldt.isBefore(nowLocal.minusMinutes(30))) continue
                    val temp = temps.getOrNull(i) ?: continue
                    val (desc, ctype) = mapWmoWeatherCode(codes.getOrNull(i))
                    add(
                        HourlyForecastPoint(
                            timeLabel = ldt.format(hourFmt),
                            temperatureDisplay = "${temp.roundToInt()}°",
                            conditionText = desc,
                            conditionType = ctype,
                            isDaytime = (days.getOrNull(i) ?: 1) != 0,
                            precipitationPercent = probs.getOrNull(i)
                        )
                    )
                    if (size >= 18) break
                }
            }

            val dailyPoints = buildList {
                val times = dto.daily?.time.orEmpty()
                val highs = dto.daily?.temperature_2m_max.orEmpty()
                val lows = dto.daily?.temperature_2m_min.orEmpty()
                val codes = dto.daily?.weather_code.orEmpty()
                val probs = dto.daily?.precipitation_probability_max.orEmpty()
                val today = LocalDate.now()
                for (i in times.indices) {
                    val ld = runCatching { LocalDate.parse(times[i]) }.getOrNull() ?: continue
                    val hi = highs.getOrNull(i) ?: continue
                    val lo = lows.getOrNull(i) ?: continue
                    val (desc, ctype) = mapWmoWeatherCode(codes.getOrNull(i))
                    val label = when (ld) {
                        today -> "Today"
                        today.plusDays(1) -> "Tomorrow"
                        else -> ld.format(dayFmt)
                    }
                    add(
                        DailyForecastPoint(
                            dayLabel = label,
                            highDisplay = "${hi.roundToInt()}$unitSym",
                            lowDisplay = "${lo.roundToInt()}°",
                            conditionText = desc,
                            conditionType = ctype,
                            precipitationPercent = probs.getOrNull(i)
                        )
                    )
                }
            }

            WeatherExtendedForecast(
                locationName = snapshot.locationName,
                hourly = hourlyPoints,
                daily = dailyPoints
            )
        }
        result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        result
    }

    private fun fetchOpenMeteo(
        coords: ResolvedCoords,
        useFahrenheit: Boolean,
        is24h: Boolean
    ): WeatherSnapshot {
        val tempUnit = if (useFahrenheit) "fahrenheit" else "celsius"
        val windUnit = if (useFahrenheit) "mph" else "kmh"
        val windLabel = if (useFahrenheit) "mph" else "km/h"
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=${coords.latitude}&longitude=${coords.longitude}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m" +
            "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset,precipitation_probability_max" +
            "&temperature_unit=$tempUnit&wind_speed_unit=$windUnit&forecast_days=1&timezone=auto"
        val raw = httpGet(url) ?: error("Open-Meteo unavailable")
        val dto = AppJson.decodeFromString<OpenMeteoResp>(raw)
        val cur = dto.current ?: error("Empty Open-Meteo response")
        val temp = cur.temperature_2m ?: error("Missing temperature")
        val unitSym = if (useFahrenheit) "°F" else "°C"
        val (condText, condType) = mapWmoWeatherCode(cur.weather_code)
        val hi = dto.daily?.temperature_2m_max?.firstOrNull()
        val lo = dto.daily?.temperature_2m_min?.firstOrNull()
        val precip = dto.daily?.precipitation_probability_max?.firstOrNull()
        val fmts = currentFormatters()
        val timeFmt = if (is24h) fmts.time24 else fmts.time12
        val sunriseStr = dto.daily?.sunrise?.firstOrNull()?.let {
            runCatching { LocalDateTime.parse(it).format(timeFmt) }.getOrNull()
        }
        val sunsetStr = dto.daily?.sunset?.firstOrNull()?.let {
            runCatching { LocalDateTime.parse(it).format(timeFmt) }.getOrNull()
        }
        return WeatherSnapshot(
            locationName = coords.label,
            temperatureDisplay = "${temp.roundToInt()}$unitSym",
            conditionText = condText,
            conditionType = condType,
            isDaytime = (cur.is_day ?: 1) != 0,
            feelsLikeDisplay = cur.apparent_temperature?.let { "${it.roundToInt()}°" },
            highDisplay = hi?.let { "${it.roundToInt()}°" },
            lowDisplay = lo?.let { "${it.roundToInt()}°" },
            humidityPercent = cur.relative_humidity_2m?.roundToInt(),
            precipitationChancePercent = precip,
            windDisplay = cur.wind_speed_10m?.let { "${it.roundToInt()} $windLabel" },
            sunriseTime = sunriseStr,
            sunsetTime = sunsetStr,
            latitude = coords.latitude,
            longitude = coords.longitude
        )
    }

    private fun fetchGoogleWeather(
        coords: ResolvedCoords,
        apiKey: String,
        useFahrenheit: Boolean
    ): WeatherSnapshot {
        val units = if (useFahrenheit) "IMPERIAL" else "METRIC"
        val url = "https://weather.googleapis.com/v1/currentConditions:lookup" +
            "?key=${Uri.encode(apiKey)}&location.latitude=${coords.latitude}" +
            "&location.longitude=${coords.longitude}&unitsSystem=$units"
        val raw = httpGet(url) ?: error("Google Weather request failed")
        val dto = AppJson.decodeFromString<GoogleWeatherResp>(raw)
        val deg = dto.temperature?.degrees ?: error("Missing temperature from Google Weather")
        val unitSym = if (useFahrenheit) "°F" else "°C"
        val windVal = dto.wind?.speed?.value
        val windUnit = if (useFahrenheit) "mph" else "km/h"
        return WeatherSnapshot(
            locationName = coords.label,
            temperatureDisplay = "${deg.roundToInt()}$unitSym",
            conditionText = dto.weatherCondition?.description?.text?.takeIf { it.isNotBlank() } ?: "Clear",
            conditionType = dto.weatherCondition?.type,
            isDaytime = dto.isDaytime ?: true,
            feelsLikeDisplay = dto.feelsLikeTemperature?.degrees?.let { "${it.roundToInt()}°" },
            highDisplay = dto.currentConditionsHistory?.maxTemperature?.degrees?.let { "${it.roundToInt()}°" },
            lowDisplay = dto.currentConditionsHistory?.minTemperature?.degrees?.let { "${it.roundToInt()}°" },
            humidityPercent = dto.relativeHumidity,
            precipitationChancePercent = dto.precipitation?.probability?.percent,
            windDisplay = windVal?.let { "${it.roundToInt()} $windUnit" },
            latitude = coords.latitude,
            longitude = coords.longitude
        )
    }

    private fun fetchOpenWeather(
        coords: ResolvedCoords,
        apiKey: String,
        useFahrenheit: Boolean,
        is24h: Boolean
    ): WeatherSnapshot {
        val units = if (useFahrenheit) "imperial" else "metric"
        val windLabel = if (useFahrenheit) "mph" else "km/h"
        val url = "https://api.openweathermap.org/data/2.5/weather" +
            "?lat=${coords.latitude}&lon=${coords.longitude}&appid=${Uri.encode(apiKey)}&units=$units"
        val raw = httpGet(url) ?: error("OpenWeather request failed")
        val dto = AppJson.decodeFromString<OwmCurrentResp>(raw)
        val temp = dto.main?.temp ?: error("Missing temperature from OpenWeather")
        val unitSym = if (useFahrenheit) "°F" else "°C"
        val w = dto.weather?.firstOrNull()
        val isDay = w?.icon?.endsWith("n") != true
        val windDisplay = dto.wind?.speed?.let { spd ->
            val v = if (useFahrenheit) spd else spd * 3.6
            "${v.roundToInt()} $windLabel"
        }
        val fmts = currentFormatters()
        val fmt = if (is24h) fmts.time24 else fmts.time12
        val zone = ZoneId.systemDefault()
        val sunrise = dto.sys?.sunrise?.let { Instant.ofEpochSecond(it).atZone(zone).format(fmt) }
        val sunset = dto.sys?.sunset?.let { Instant.ofEpochSecond(it).atZone(zone).format(fmt) }
        val desc = w?.description?.replaceFirstChar { it.titlecase(Locale.getDefault()) } ?: (w?.main ?: "Clear")
        return WeatherSnapshot(
            locationName = dto.name?.takeIf { it.isNotBlank() } ?: coords.label,
            temperatureDisplay = "${temp.roundToInt()}$unitSym",
            conditionText = desc,
            conditionType = mapOwmConditionType(w?.id, w?.main),
            isDaytime = isDay,
            feelsLikeDisplay = dto.main.feels_like?.let { "${it.roundToInt()}°" },
            highDisplay = dto.main.temp_max?.let { "${it.roundToInt()}°" },
            lowDisplay = dto.main.temp_min?.let { "${it.roundToInt()}°" },
            humidityPercent = dto.main.humidity,
            windDisplay = windDisplay,
            sunriseTime = sunrise,
            sunsetTime = sunset,
            latitude = coords.latitude,
            longitude = coords.longitude
        )
    }

    private suspend fun resolveCoordinates(context: Context, manualLocation: String): ResolvedCoords? {
        val query = manualLocation.trim()
        if (query.isNotEmpty()) {
            loadCachedCoordsForQuery(context, query)?.let { return it }
            forwardGeocodeOpenMeteo(query)?.let {
                saveCachedCoords(context, it, query)
                return it
            }
            forwardGeocodeAndroid(context, query)?.let {
                saveCachedCoords(context, it, query)
                return it
            }
        }
        if (hasLocationPermission(context)) {
            getLastKnownDeviceLocation(context)?.let { loc ->
                val cached = loadCachedCoords(context)
                val reusableLabel = cached?.takeIf {
                    abs(loc.latitude - it.latitude) < REVERSE_GEOCODE_REUSE_DELTA_DEG &&
                        abs(loc.longitude - it.longitude) < REVERSE_GEOCODE_REUSE_DELTA_DEG &&
                        it.label.isNotBlank() &&
                        it.label != "Local"
                }?.label
                val label = reusableLabel
                    ?: reverseGeocodeAndroid(context, loc.latitude, loc.longitude)
                    ?: "%.2f, %.2f".format(Locale.US, loc.latitude, loc.longitude)
                val resolved = ResolvedCoords(loc.latitude, loc.longitude, label)
                if (reusableLabel == null) {
                    saveCachedCoords(context, resolved, "")
                }
                return resolved
            }
        }
        return loadCachedCoords(context)
    }

    private fun forwardGeocodeOpenMeteo(query: String): ResolvedCoords? {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(query)}&count=1&language=en&format=json"
        val raw = httpGet(url) ?: return null
        val item = runCatching { AppJson.decodeFromString<OpenMeteoGeoResp>(raw).results?.firstOrNull() }.getOrNull()
            ?: return null
        val lat = item.latitude ?: return null
        val lon = item.longitude ?: return null
        val label = listOfNotNull(
            item.name?.takeIf { it.isNotBlank() },
            item.admin1?.takeIf { it.isNotBlank() && it != item.name }
        ).joinToString(", ").ifBlank { query }
        return ResolvedCoords(lat, lon, label)
    }

    private suspend fun awaitGeocode(
        context: Context,
        api33Call: (Geocoder, Geocoder.GeocodeListener) -> Unit,
        legacyCall: (Geocoder) -> List<Address>?
    ): Address? = runCatching {
        if (!Geocoder.isPresent()) return@runCatching null
        val geocoder = Geocoder(context, Locale.getDefault())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(4_000L) {
                suspendCancellableCoroutine<Address?> { cont ->
                    api33Call(geocoder, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (cont.isActive) cont.resume(addresses.firstOrNull())
                        }
                        override fun onError(errorMessage: String?) {
                            if (cont.isActive) cont.resume(null)
                        }
                    })
                }
            }
        } else {
            legacyCall(geocoder)?.firstOrNull()
        }
    }.getOrNull()

    private suspend fun forwardGeocodeAndroid(context: Context, query: String): ResolvedCoords? {
        val addr = awaitGeocode(
            context = context,
            api33Call = { g, listener ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) g.getFromLocationName(query, 1, listener)
            },
            legacyCall = { g ->
                @Suppress("DEPRECATION")
                g.getFromLocationName(query, 1)
            }
        ) ?: return null
        val label = addr.locality ?: addr.subAdminArea ?: addr.adminArea ?: query
        return ResolvedCoords(addr.latitude, addr.longitude, label)
    }

    private suspend fun reverseGeocodeAndroid(context: Context, lat: Double, lon: Double): String? {
        val addr = awaitGeocode(
            context = context,
            api33Call = { g, listener ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) g.getFromLocation(lat, lon, 1, listener)
            },
            legacyCall = { g ->
                @Suppress("DEPRECATION")
                g.getFromLocation(lat, lon, 1)
            }
        ) ?: return null
        return addr.locality ?: addr.subAdminArea ?: addr.adminArea
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownDeviceLocation(context: Context): Location? {
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        return providers.mapNotNull { p ->
            runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    private fun saveCachedCoords(context: Context, coords: ResolvedCoords, query: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAT, coords.latitude.toString())
            .putString(KEY_LON, coords.longitude.toString())
            .putString(KEY_NAME, coords.label)
            .putString(KEY_QUERY, query.lowercase(Locale.ROOT))
            .apply()
    }

    private fun loadCachedCoordsForQuery(context: Context, query: String): ResolvedCoords? {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedQuery = p.getString(KEY_QUERY, null) ?: return null
        if (!savedQuery.equals(query, ignoreCase = true)) return null
        return loadCachedCoords(context)
    }

    private fun loadCachedCoords(context: Context): ResolvedCoords? {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lat = p.getString(KEY_LAT, null)?.toDoubleOrNull() ?: return null
        val lon = p.getString(KEY_LON, null)?.toDoubleOrNull() ?: return null
        val name = p.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() } ?: "Local"
        return ResolvedCoords(lat, lon, name)
    }

    private fun httpGet(urlString: String): String? {
        val conn = (URL(urlString).openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 10_000
            conn.readTimeout = 12_000
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "AnuDashboardWidget/1.0")
            if (conn.responseCode !in 200..299) return null
            readBounded(conn.inputStream, MAX_HTTP_BYTES)?.toString(Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): ByteArray? = stream.use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        out.toByteArray()
    }

    fun mapWmoWeatherCode(code: Int?): Pair<String, String?> = when (code) {
        0 -> "Clear" to "CLEAR"
        1 -> "Mostly clear" to "MOSTLY_CLEAR"
        2 -> "Partly cloudy" to "PARTLY_CLOUDY"
        3 -> "Overcast" to "CLOUDY"
        45, 48 -> "Foggy" to "FOG"
        51, 53, 55, 56, 57 -> "Drizzle" to "LIGHT_RAIN"
        61, 63, 66, 80, 81 -> "Rain" to "RAIN"
        65, 67, 82 -> "Heavy rain" to "HEAVY_RAIN"
        71, 73, 75, 77, 85, 86 -> "Snow" to "SNOW"
        95, 96, 99 -> "Thunderstorm" to "THUNDERSTORM"
        else -> "Partly cloudy" to "PARTLY_CLOUDY"
    }

    fun mapOwmConditionType(id: Int?, main: String?): String = when {
        id == null -> main?.uppercase(Locale.ROOT) ?: "CLEAR"
        id in 200..299 -> "THUNDERSTORM"
        id in 300..399 -> "LIGHT_RAIN"
        id in 500..531 -> if (id >= 502) "HEAVY_RAIN" else "RAIN"
        id in 600..699 -> "SNOW"
        id in 700..799 -> "FOG"
        id == 800 -> "CLEAR"
        id in 801..802 -> "PARTLY_CLOUDY"
        else -> "CLOUDY"
    }
}
