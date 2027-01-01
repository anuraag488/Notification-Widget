package com.anu.dashboardwidget.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.WeatherProviderOption

internal class WeatherAndCalendarTabController(
    private val context: Context,
    private val palette: AppPalette,
    private val onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onRefreshWeatherNow: () -> Unit
) {
    private var latestSettings = DashboardSettings()
    private var installedApps: List<InstalledAppEntry> = emptyList()
    private var lastSyncedCity = ""
    private var lastSyncedGoogleKey = ""
    private var lastSyncedOwmKey = ""
    private var lastRenderedOrderSig: String = ""

    private val providerChips = LinkedHashMap<WeatherProviderOption, TextView>()
    private lateinit var googleKeyInput: EditText
    private lateinit var owmKeyInput: EditText
    private lateinit var manualCityInput: EditText
    private lateinit var fahrenheitRow: SwitchRowHolder
    private lateinit var intervalStepper: StepperRowHolder
    private lateinit var weatherAppRow: AppPickerRowHolder
    private lateinit var orderListContainer: LinearLayout
    private lateinit var showCalendarRow: SwitchRowHolder
    private lateinit var calCountStepper: StepperRowHolder
    private lateinit var calendarAppRow: AppPickerRowHolder

    val root: ScrollView = context.vScroll {
        pad(16, 16, 16, 24)

        card(palette) {
            sectionTitle(palette, "Weather Provider")
            hScroll(context.llp(top = 10)) {
                WeatherProviderOption.entries.forEach { opt ->
                    providerChips[opt] = add(createFilterChip(context, palette, opt.label, false) {
                        onUpdateSettings { copy(weatherProvider = opt) }
                    }, context.llp(WRAP, WRAP, end = 8))
                }
            }
            googleKeyInput = add(createStyledEditText(context, palette, "Google Weather API Key"), context.llp(top = 10)) { visible = false }
            owmKeyInput = add(createStyledEditText(context, palette, "OpenWeather API Key"), context.llp(top = 10)) { visible = false }
            manualCityInput = add(createStyledEditText(context, palette, "Manual City (blank = GPS, e.g. Mumbai)"), context.llp(top = 10))
            add(createPrimaryButton(context, palette, "Save & Refresh Weather", radiusDp = 14f) {
                onUpdateSettings {
                    copy(
                        manualLocation = manualCityInput.text.toString().trim(),
                        googleWeatherApiKey = googleKeyInput.text.toString().trim(),
                        openWeatherApiKey = owmKeyInput.text.toString().trim()
                    )
                }
                onRefreshWeatherNow()
            }, context.llp(MATCH, WRAP, top = 10))
        }

        card(palette, top = 14) {
            sectionTitle(palette, "Weather Units & Refresh")
            fahrenheitRow = SwitchRowHolder(context, palette, "Use Fahrenheit (°F)") { onUpdateSettings { copy(useFahrenheit = it) } }
            intervalStepper = StepperRowHolder(
                context, palette, "Auto-refresh interval", "${DashboardDefaults.DEFAULT_UPDATE_MINUTES} min",
                { onUpdateSettings { copy(weatherUpdateIntervalMinutes = (weatherUpdateIntervalMinutes - 15).coerceAtLeast(DashboardDefaults.MIN_UPDATE_MINUTES)) } },
                { onUpdateSettings { copy(weatherUpdateIntervalMinutes = (weatherUpdateIntervalMinutes + 15).coerceAtMost(DashboardDefaults.MAX_UPDATE_MINUTES)) } }
            )
            weatherAppRow = AppPickerRowHolder(context, palette, "Weather app on tap", { openAppPicker(true) }) {
                onUpdateSettings { copy(weatherAppPackage = "") }
            }
            add(fahrenheitRow.root, context.llp(top = 6))
            addView(intervalStepper.root)
            addView(weatherAppRow.root)
        }

        card(palette, top = 14) {
            sectionTitle(palette, "Weather Info & Display Order")
            text("Toggle details and use arrows to reorder how they appear on the widget", sp = 12f, color = palette.onSurfaceVariant, lp = context.llp(top = 4, bottom = 6))
            orderListContainer = vBox()
        }

        card(palette, top = 14) {
            sectionTitle(palette, "Calendar Agenda")
            showCalendarRow = SwitchRowHolder(context, palette, "Show Calendar in Widget") { onUpdateSettings { copy(showCalendarSection = it) } }
            calCountStepper = StepperRowHolder(
                context, palette, "Upcoming events shown", "${DashboardDefaults.DEFAULT_CALENDAR_EVENTS}",
                { onUpdateSettings { copy(calendarEventCount = (calendarEventCount - 1).coerceAtLeast(DashboardDefaults.MIN_CALENDAR_EVENTS)) } },
                { onUpdateSettings { copy(calendarEventCount = (calendarEventCount + 1).coerceAtMost(DashboardDefaults.MAX_CALENDAR_EVENTS)) } }
            )
            calendarAppRow = AppPickerRowHolder(context, palette, "Calendar app on tap", { openAppPicker(false) }) {
                onUpdateSettings { copy(calendarAppPackage = "") }
            }
            add(showCalendarRow.root, context.llp(top = 6))
            addView(calCountStepper.root)
            addView(calendarAppRow.root)
        }
    }

    fun bind(settings: DashboardSettings, apps: List<InstalledAppEntry>) {
        latestSettings = settings
        installedApps = apps

        providerChips.forEach { (opt, tv) -> applyFilterChipStyle(tv, palette, settings.weatherProvider == opt) }
        googleKeyInput.visible = settings.weatherProvider == WeatherProviderOption.GOOGLE
        owmKeyInput.visible = settings.weatherProvider == WeatherProviderOption.OPEN_WEATHER_MAP

        if (settings.manualLocation != lastSyncedCity) {
            lastSyncedCity = settings.manualLocation
            if (!manualCityInput.hasFocus()) manualCityInput.setText(settings.manualLocation)
        }
        if (settings.googleWeatherApiKey != lastSyncedGoogleKey) {
            lastSyncedGoogleKey = settings.googleWeatherApiKey
            if (!googleKeyInput.hasFocus()) googleKeyInput.setText(settings.googleWeatherApiKey)
        }
        if (settings.openWeatherApiKey != lastSyncedOwmKey) {
            lastSyncedOwmKey = settings.openWeatherApiKey
            if (!owmKeyInput.hasFocus()) owmKeyInput.setText(settings.openWeatherApiKey)
        }

        fahrenheitRow.bind(settings.useFahrenheit)
        intervalStepper.bind(
            "${settings.weatherUpdateIntervalMinutes} min",
            settings.weatherUpdateIntervalMinutes > DashboardDefaults.MIN_UPDATE_MINUTES,
            settings.weatherUpdateIntervalMinutes < DashboardDefaults.MAX_UPDATE_MINUTES
        )

        val appLabelByPkg = apps.associate { it.packageName to it.label }
        fun resolveLbl(pkg: String, def: String) = pkg.trim().let { if (it.isEmpty()) def else appLabelByPkg[it] ?: it }

        weatherAppRow.bind(resolveLbl(settings.weatherAppPackage, "Default (Google Weather)"), settings.weatherAppPackage.isNotBlank())
        showCalendarRow.bind(settings.showCalendarSection)
        calCountStepper.bind(
            "${settings.calendarEventCount}",
            settings.calendarEventCount > DashboardDefaults.MIN_CALENDAR_EVENTS,
            settings.calendarEventCount < DashboardDefaults.MAX_CALENDAR_EVENTS
        )
        calendarAppRow.bind(resolveLbl(settings.calendarAppPackage, "Default (System Calendar)"), settings.calendarAppPackage.isNotBlank())

        rebuildOrderRows(settings)
    }

    private fun rebuildOrderRows(settings: DashboardSettings) {
        val ordered = settings.sanitized().weatherInfoOrder
        val sig = ordered.joinToString(",") { "${it.name}:${settings.isWeatherInfoEnabled(it)}" }
        if (sig == lastRenderedOrderSig) return
        lastRenderedOrderSig = sig
        orderListContainer.removeAllViews()
        ordered.forEachIndexed { idx, field ->
            orderListContainer.hBox {
                minimumHeight = context.dp(40); pad(0, 2)
                text(field.label, sp = 14f, color = palette.onSurface, lp = context.llp(0, WRAP, 1f))
                add(createIconButton(context, palette, R.drawable.ic_arrow_up, "Move up", 32, 18) {
                    onUpdateSettings { moveWeatherInfoField(field, -1) }
                }) { isEnabled = idx > 0; alpha = if (idx > 0) 1f else 0.3f }
                add(createIconButton(context, palette, R.drawable.ic_arrow_down, "Move down", 32, 18) {
                    onUpdateSettings { moveWeatherInfoField(field, +1) }
                }, context.llp(context.dp(32), context.dp(32), end = 6)) {
                    isEnabled = idx < ordered.lastIndex; alpha = if (idx < ordered.lastIndex) 1f else 0.3f
                }
                add(Switch(context)) {
                    isChecked = settings.isWeatherInfoEnabled(field)
                    themeSwitch(this, palette)
                    setOnCheckedChangeListener { _, on -> onUpdateSettings { withWeatherInfoEnabled(field, on) } }
                }
            }
        }
    }

    private fun openAppPicker(isWeather: Boolean) {
        showSingleAppPickerDialog(
            context, palette,
            title = if (isWeather) "Choose Weather App" else "Choose Calendar App",
            defaultLabel = if (isWeather) "Default (Google Weather / Web)" else "Default (System Calendar)",
            selectedPackage = if (isWeather) latestSettings.weatherAppPackage else latestSettings.calendarAppPackage,
            installedApps = installedApps
        ) { pkg ->
            onUpdateSettings { if (isWeather) copy(weatherAppPackage = pkg) else copy(calendarAppPackage = pkg) }
        }
    }

    private class AppPickerRowHolder(
        context: Context,
        palette: AppPalette,
        title: String,
        onPick: () -> Unit,
        onReset: () -> Unit
    ) {
        private lateinit var selectedTv: TextView
        private lateinit var resetBtn: View
        val root: LinearLayout = context.hBox {
            minimumHeight = context.dp(44); pad(0, 4)
            background = rippleOver(withAlpha(palette.primary, 0.1f), roundedDrawable(context, Color.TRANSPARENT, 8f))
            isClickable = true; isFocusable = true
            vBox(context.llp(0, WRAP, 1f, end = 8)) {
                text(title, sp = 14f, color = palette.onSurface, tf = mediumTypeface())
                selectedTv = text("", sp = 12f, color = palette.onSurfaceVariant, maxLines = 1)
            }
            resetBtn = add(createIconButton(context, palette, R.drawable.ic_reset, "Reset to default", 32, 16, palette.primary, onClick = onReset), context.llp(context.dp(32), context.dp(32), end = 4))
            add(createOutlinedButton(context, palette, "Choose", onClick = onPick))
            setOnClickListener { onPick() }
        }

        fun bind(label: String, isCustom: Boolean) {
            selectedTv.text = label
            resetBtn.visible = isCustom
        }
    }
}

private fun showSingleAppPickerDialog(
    context: Context,
    palette: AppPalette,
    title: String,
    defaultLabel: String,
    selectedPackage: String,
    installedApps: List<InstalledAppEntry>,
    onSelect: (String) -> Unit
) {
    val cleanSel = selectedPackage.trim()
    val byPkg = LinkedHashMap<String, String>(installedApps.size + 2).apply {
        installedApps.forEach { put(it.packageName, it.label) }
        if (cleanSel.isNotEmpty() && !containsKey(cleanSel)) put(cleanSel, cleanSel)
    }
    val allApps = byPkg.entries.map { InstalledAppEntry(it.key, it.value) }
        .sortedWith(compareByDescending<InstalledAppEntry> { it.packageName == cleanSel }.thenBy { it.label.lowercase() })

    var visibleRows: List<InstalledAppEntry?> = listOf(null) + allApps
    lateinit var dialogRef: Dialog
    lateinit var emptyTv: TextView

    val adapter = object : BaseAdapter() {
        override fun getCount() = visibleRows.size
        override fun getItem(pos: Int) = visibleRows[pos]
        override fun getItemId(pos: Int) = pos.toLong()
        override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View {
            val item = visibleRows[pos]
            val row = (convertView as? LinearLayout) ?: context.hBox {
                pad(4, 6)
                add(RadioButton(context)) { isClickable = false; isFocusable = false; themeRadioButton(this, palette) }
                vBox(context.llp(0, WRAP, 1f, start = 8)) {
                    text("", sp = 14f, color = palette.onSurface, maxLines = 1)
                    text("", sp = 11.5f, color = palette.onSurfaceVariant, maxLines = 1)
                }
            }
            val rb = row.getChildAt(0) as RadioButton
            val col = row.getChildAt(1) as LinearLayout
            val titleTv = col.getChildAt(0) as TextView
            val pkgTv = col.getChildAt(1) as TextView

            val sel = if (item == null) cleanSel.isEmpty() else item.packageName == cleanSel
            rb.isChecked = sel
            titleTv.text = item?.label ?: defaultLabel
            titleTv.typeface = if (sel) mediumTypeface() else Typeface.DEFAULT
            pkgTv.visible = item != null && !item.label.equals(item.packageName, ignoreCase = true)
            if (item != null) pkgTv.text = item.packageName
            row.setOnClickListener { onSelect(item?.packageName ?: ""); dialogRef.dismiss() }
            return row
        }
    }

    val body = context.vBox(context.llp(MATCH, context.dp(400))) {
        val search = add(createStyledEditText(context, palette, "Search apps"))
        emptyTv = text(if (installedApps.isEmpty()) "Loading installed apps…" else "No matching apps", sp = 13f, color = palette.onSurfaceVariant, gravity = Gravity.CENTER) {
            pad(0, 24); visible = false
        }
        add(ListView(context), context.llp(MATCH, 0, 1f, top = 8)) {
            divider = null; dividerHeight = 0; this.adapter = adapter
        }
        search.doAfterTextChanged { ed ->
            val q = ed?.toString()?.trim().orEmpty()
            visibleRows = if (q.isEmpty()) listOf(null) + allApps else allApps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
            emptyTv.visible = visibleRows.isEmpty()
            adapter.notifyDataSetChanged()
        }
    }

    dialogRef = showThemedDialog(context, palette, title, bodyView = body, scrollable = false, positiveText = null, negativeText = "Cancel").dialog
}
