package com.anu.dashboardwidget.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.WeatherProviderOption
import java.util.Locale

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
    var manualCity by rememberSaveable(settings.manualLocation) { mutableStateOf(settings.manualLocation) }
    val googleKeyState = rememberTextFieldState(initialText = settings.googleWeatherApiKey)
    LaunchedEffect(settings.googleWeatherApiKey) {
        if (googleKeyState.text.toString() != settings.googleWeatherApiKey) {
            googleKeyState.setTextAndPlaceCursorAtEnd(settings.googleWeatherApiKey)
        }
    }
    val owmKeyState = rememberTextFieldState(initialText = settings.openWeatherApiKey)
    LaunchedEffect(settings.openWeatherApiKey) {
        if (owmKeyState.text.toString() != settings.openWeatherApiKey) {
            owmKeyState.setTextAndPlaceCursorAtEnd(settings.openWeatherApiKey)
        }
    }
    var showApiKey by remember { mutableStateOf(false) }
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
                OutlinedSecureTextField(
                    state = googleKeyState,
                    label = { Text("Google Weather API Key") },
                    shape = RoundedCornerShape(14.dp),
                    textObfuscationMode = if (showApiKey) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                    trailingIcon = {
                        TextButton(onClick = { showApiKey = !showApiKey }) {
                            Text(if (showApiKey) "Hide" else "Show")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (settings.weatherProvider == WeatherProviderOption.OPEN_WEATHER_MAP) {
                OutlinedSecureTextField(
                    state = owmKeyState,
                    label = { Text("OpenWeather API Key") },
                    shape = RoundedCornerShape(14.dp),
                    textObfuscationMode = if (showApiKey) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                    trailingIcon = {
                        TextButton(onClick = { showApiKey = !showApiKey }) {
                            Text(if (showApiKey) "Hide" else "Show")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = manualCity,
                onValueChange = { manualCity = it },
                label = { Text("Manual City (blank = use GPS)") },
                placeholder = { Text("e.g. Bhubaneswar, Mumbai, London") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onUpdateSettings {
                        copy(
                            manualLocation = manualCity.trim(),
                            googleWeatherApiKey = googleKeyState.text.toString().trim(),
                            openWeatherApiKey = owmKeyState.text.toString().trim()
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
                if (idx > 0) RowDivider()
                val enabled = settings.isWeatherInfoEnabled(field)
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 2.dp),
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
                    .thenBy { it.label.lowercase(Locale.ROOT) }
            )
    }

    val filtered = remember(mergedApps, search) {
        val q = search.trim()
        if (q.isEmpty()) mergedApps
        else mergedApps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search apps") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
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
                                    .selectable(
                                        selected = cleanSelected.isEmpty(),
                                        role = Role.RadioButton,
                                        onClick = { onSelect("") }
                                    )
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(
                                    selected = cleanSelected.isEmpty(),
                                    onClick = null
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
                                    .selectable(
                                        selected = selected,
                                        role = Role.RadioButton,
                                        onClick = { onSelect(app.packageName) }
                                    )
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = null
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
