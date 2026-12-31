package com.anu.dashboardwidget.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.WeatherProviderOption

internal class WeatherAndCalendarTabController(
    private val context: Context,
    private val palette: AppPalette,
    private val onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    private val onRefreshWeatherNow: () -> Unit
) {
    private var latestSettings: DashboardSettings = DashboardSettings()
    private var installedApps: List<InstalledAppEntry> = emptyList()
    private var lastSyncedCity = ""
    private var lastSyncedGoogleKey = ""
    private var lastSyncedOwmKey = ""

    private val providerChips = LinkedHashMap<WeatherProviderOption, TextView>()
    private val googleKeyInput: EditText
    private val owmKeyInput: EditText
    private val manualCityInput: EditText
    private val fahrenheitRow: SwitchRowHolder
    private val intervalStepper: StepperRowHolder
    private val weatherAppRow: AppPickerRowHolder
    private val orderListContainer: LinearLayout
    private val showCalendarRow: SwitchRowHolder
    private val calCountStepper: StepperRowHolder
    private val calendarAppRow: AppPickerRowHolder

    val root: ScrollView = ScrollView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    init {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val p = context.dp(16)
            setPadding(p, p, p, context.dp(24))
        }

        // Card 1: Weather Provider
        val providerCard = createSectionCard(context, palette)
        providerCard.addView(createSectionTitle(context, palette, "Weather Provider"))

        val chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        WeatherProviderOption.entries.forEach { opt ->
            val chip = createFilterChip(context, palette, opt.label, false) {
                onUpdateSettings { copy(weatherProvider = opt) }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = context.dp(8) }
            }
            providerChips[opt] = chip
            chipRow.addView(chip)
        }
        providerCard.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(10) }
            addView(chipRow)
        })

        googleKeyInput = createStyledEditText(context, palette, "Google Weather API Key").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(10) }
            visibility = View.GONE
        }
        owmKeyInput = createStyledEditText(context, palette, "OpenWeather API Key").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(10) }
            visibility = View.GONE
        }
        manualCityInput = createStyledEditText(context, palette, "Manual City (blank = GPS, e.g. Mumbai)").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(10) }
        }
        val saveBtn = createPrimaryButton(context, palette, "Save & Refresh Weather", radiusDp = 14f) {
            val city = manualCityInput.text.toString().trim()
            val gKey = googleKeyInput.text.toString().trim()
            val oKey = owmKeyInput.text.toString().trim()
            onUpdateSettings {
                copy(
                    manualLocation = city,
                    googleWeatherApiKey = gKey,
                    openWeatherApiKey = oKey
                )
            }
            onRefreshWeatherNow()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(10) }
        }
        providerCard.addView(googleKeyInput)
        providerCard.addView(owmKeyInput)
        providerCard.addView(manualCityInput)
        providerCard.addView(saveBtn)
        container.addView(providerCard)

        // Card 2: Weather Units & Refresh
        val unitsCard = createSectionCard(context, palette).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = context.dp(14)
        }
        unitsCard.addView(createSectionTitle(context, palette, "Weather Units & Refresh"))
        fahrenheitRow = SwitchRowHolder(context, palette, "Use Fahrenheit (°F)") { on ->
            onUpdateSettings { copy(useFahrenheit = on) }
        }
        intervalStepper = StepperRowHolder(
            context, palette,
            "Auto-refresh interval",
            "${DashboardDefaults.DEFAULT_UPDATE_MINUTES} min",
            onDec = {
                onUpdateSettings {
                    copy(weatherUpdateIntervalMinutes = (weatherUpdateIntervalMinutes - 15).coerceAtLeast(DashboardDefaults.MIN_UPDATE_MINUTES))
                }
            },
            onInc = {
                onUpdateSettings {
                    copy(weatherUpdateIntervalMinutes = (weatherUpdateIntervalMinutes + 15).coerceAtMost(DashboardDefaults.MAX_UPDATE_MINUTES))
                }
            }
        )
        weatherAppRow = AppPickerRowHolder(
            context, palette,
            title = "Weather app on tap",
            onPick = { openAppPicker(isWeather = true) },
            onReset = { onUpdateSettings { copy(weatherAppPackage = "") } }
        )
        unitsCard.addView(fahrenheitRow.root.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) }
        })
        unitsCard.addView(intervalStepper.root)
        unitsCard.addView(weatherAppRow.root)
        container.addView(unitsCard)

        // Card 3: Weather Info & Display Order
        val orderCard = createSectionCard(context, palette).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = context.dp(14)
        }
        orderCard.addView(createSectionTitle(context, palette, "Weather Info & Display Order"))
        orderCard.addView(TextView(context).apply {
            text = "Toggle details and use arrows to reorder how they appear on the widget"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(4); bottomMargin = context.dp(6) }
        })
        orderListContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        orderCard.addView(orderListContainer)
        container.addView(orderCard)

        // Card 4: Calendar Agenda
        val calCard = createSectionCard(context, palette).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = context.dp(14)
        }
        calCard.addView(createSectionTitle(context, palette, "Calendar Agenda"))
        showCalendarRow = SwitchRowHolder(context, palette, "Show Calendar in Widget") { on ->
            onUpdateSettings { copy(showCalendarSection = on) }
        }
        calCountStepper = StepperRowHolder(
            context, palette,
            "Upcoming events shown",
            "${DashboardDefaults.DEFAULT_CALENDAR_EVENTS}",
            onDec = {
                onUpdateSettings {
                    copy(calendarEventCount = (calendarEventCount - 1).coerceAtLeast(DashboardDefaults.MIN_CALENDAR_EVENTS))
                }
            },
            onInc = {
                onUpdateSettings {
                    copy(calendarEventCount = (calendarEventCount + 1).coerceAtMost(DashboardDefaults.MAX_CALENDAR_EVENTS))
                }
            }
        )
        calendarAppRow = AppPickerRowHolder(
            context, palette,
            title = "Calendar app on tap",
            onPick = { openAppPicker(isWeather = false) },
            onReset = { onUpdateSettings { copy(calendarAppPackage = "") } }
        )
        calCard.addView(showCalendarRow.root.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) }
        })
        calCard.addView(calCountStepper.root)
        calCard.addView(calendarAppRow.root)
        container.addView(calCard)

        root.addView(container)
    }

    fun bind(settings: DashboardSettings, apps: List<InstalledAppEntry>) {
        latestSettings = settings
        installedApps = apps

        providerChips.forEach { (opt, tv) ->
            applyFilterChipStyle(tv, palette, settings.weatherProvider == opt)
        }
        googleKeyInput.visibility = if (settings.weatherProvider == WeatherProviderOption.GOOGLE) View.VISIBLE else View.GONE
        owmKeyInput.visibility = if (settings.weatherProvider == WeatherProviderOption.OPEN_WEATHER_MAP) View.VISIBLE else View.GONE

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
        fun resolveAppLabel(pkg: String, defaultLbl: String): String {
            val clean = pkg.trim()
            return if (clean.isEmpty()) defaultLbl else appLabelByPkg[clean] ?: clean
        }

        weatherAppRow.bind(
            resolveAppLabel(settings.weatherAppPackage, "Default (Google Weather)"),
            settings.weatherAppPackage.isNotBlank()
        )
        showCalendarRow.bind(settings.showCalendarSection)
        calCountStepper.bind(
            "${settings.calendarEventCount}",
            settings.calendarEventCount > DashboardDefaults.MIN_CALENDAR_EVENTS,
            settings.calendarEventCount < DashboardDefaults.MAX_CALENDAR_EVENTS
        )
        calendarAppRow.bind(
            resolveAppLabel(settings.calendarAppPackage, "Default (System Calendar)"),
            settings.calendarAppPackage.isNotBlank()
        )

        rebuildOrderRows(settings)
    }

    private fun rebuildOrderRows(settings: DashboardSettings) {
        val ordered = settings.sanitized().weatherInfoOrder
        orderListContainer.removeAllViews()
        ordered.forEachIndexed { idx, field ->
            val enabled = settings.isWeatherInfoEnabled(field)
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = context.dp(40)
                setPadding(0, context.dp(2), 0, context.dp(2))
            }
            row.addView(TextView(context).apply {
                text = field.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(palette.onSurface)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            val upBtn = createIconButton(context, palette, R.drawable.ic_arrow_up, "Move up", 32, 18) {
                onUpdateSettings { moveWeatherInfoField(field, -1) }
            }.apply {
                isEnabled = idx > 0
                alpha = if (idx > 0) 1f else 0.3f
            }
            val downBtn = createIconButton(context, palette, R.drawable.ic_arrow_down, "Move down", 32, 18) {
                onUpdateSettings { moveWeatherInfoField(field, +1) }
            }.apply {
                isEnabled = idx < ordered.lastIndex
                alpha = if (idx < ordered.lastIndex) 1f else 0.3f
                (layoutParams as LinearLayout.LayoutParams).marginEnd = context.dp(6)
            }
            val sw = Switch(context).apply {
                isChecked = enabled
                themeSwitch(this, palette)
                setOnCheckedChangeListener { _, isChecked ->
                    onUpdateSettings { withWeatherInfoEnabled(field, isChecked) }
                }
            }
            row.addView(upBtn)
            row.addView(downBtn)
            row.addView(sw)
            orderListContainer.addView(row)
        }
    }

    private fun openAppPicker(isWeather: Boolean) {
        showSingleAppPickerDialog(
            context = context,
            palette = palette,
            title = if (isWeather) "Choose Weather App" else "Choose Calendar App",
            defaultLabel = if (isWeather) "Default (Google Weather / Web)" else "Default (System Calendar)",
            selectedPackage = if (isWeather) latestSettings.weatherAppPackage else latestSettings.calendarAppPackage,
            installedApps = installedApps
        ) { pkg ->
            onUpdateSettings {
                if (isWeather) copy(weatherAppPackage = pkg) else copy(calendarAppPackage = pkg)
            }
        }
    }

    private class AppPickerRowHolder(
        context: Context,
        palette: AppPalette,
        title: String,
        onPick: () -> Unit,
        onReset: () -> Unit
    ) {
        private val selectedTv: TextView
        private val resetBtn: View
        val root: LinearLayout

        init {
            selectedTv = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.onSurfaceVariant)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            resetBtn = createIconButton(
                context, palette, R.drawable.ic_reset, "Reset to default", 32, 16, palette.primary, onClick = onReset
            ).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = context.dp(4)
            }
            val chooseBtn = createOutlinedButton(context, palette, "Choose", onClick = onPick)
            root = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = context.dp(44)
                setPadding(0, context.dp(4), 0, context.dp(4))
                background = rippleOver(withAlpha(palette.primary, 0.1f), roundedDrawable(context, Color.TRANSPARENT, 8f))
                isClickable = true
                isFocusable = true
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = context.dp(8)
                    }
                    addView(TextView(context).apply {
                        text = title
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        setTextColor(palette.onSurface)
                        typeface = mediumTypeface()
                    })
                    addView(selectedTv)
                })
                addView(resetBtn)
                addView(chooseBtn)
                setOnClickListener { onPick() }
            }
        }

        fun bind(label: String, isCustom: Boolean) {
            selectedTv.text = label
            resetBtn.visibility = if (isCustom) View.VISIBLE else View.GONE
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
    val cleanSelected = selectedPackage.trim()
    val byPkg = LinkedHashMap<String, String>(installedApps.size + 2)
    installedApps.forEach { byPkg[it.packageName] = it.label }
    if (cleanSelected.isNotEmpty() && !byPkg.containsKey(cleanSelected)) {
        byPkg[cleanSelected] = cleanSelected
    }
    val allApps = byPkg.entries
        .map { InstalledAppEntry(it.key, it.value) }
        .sortedWith(
            compareByDescending<InstalledAppEntry> { it.packageName == cleanSelected }
                .thenBy { it.label.lowercase() }
        )

    var visibleRows: List<InstalledAppEntry?> = listOf(null) + allApps
    lateinit var dialogRef: android.app.Dialog

    val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.dp(400)
        )
    }
    val searchEdit = createStyledEditText(context, palette, "Search apps")
    body.addView(searchEdit)

    val emptyTv = TextView(context).apply {
        text = if (installedApps.isEmpty()) "Loading installed apps…" else "No matching apps"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(palette.onSurfaceVariant)
        gravity = Gravity.CENTER
        setPadding(0, context.dp(24), 0, context.dp(24))
        visibility = View.GONE
    }
    body.addView(emptyTv)

    val adapter = object : BaseAdapter() {
        override fun getCount(): Int = visibleRows.size
        override fun getItem(position: Int): InstalledAppEntry? = visibleRows[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = visibleRows[position]
            val row = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(4), context.dp(6), context.dp(4), context.dp(6))
                val rb = RadioButton(context).apply {
                    isClickable = false
                    isFocusable = false
                    themeRadioButton(this, palette)
                }
                val textCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = context.dp(8)
                    }
                    addView(TextView(context).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    addView(TextView(context).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setTextColor(palette.onSurfaceVariant)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                }
                addView(rb)
                addView(textCol)
            }
            val rb = row.getChildAt(0) as RadioButton
            val textCol = row.getChildAt(1) as LinearLayout
            val titleTv = textCol.getChildAt(0) as TextView
            val pkgTv = textCol.getChildAt(1) as TextView

            val sel = if (item == null) cleanSelected.isEmpty() else item.packageName == cleanSelected
            rb.isChecked = sel
            titleTv.text = item?.label ?: defaultLabel
            titleTv.setTextColor(palette.onSurface)
            titleTv.typeface = if (sel) mediumTypeface() else Typeface.DEFAULT
            if (item != null && !item.label.equals(item.packageName, ignoreCase = true)) {
                pkgTv.text = item.packageName
                pkgTv.visibility = View.VISIBLE
            } else {
                pkgTv.visibility = View.GONE
            }
            row.setOnClickListener {
                onSelect(item?.packageName ?: "")
                dialogRef.dismiss()
            }
            return row
        }
    }

    val listView = ListView(context).apply {
        divider = null
        dividerHeight = 0
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ).apply { topMargin = context.dp(8) }
        this.adapter = adapter
    }
    body.addView(listView)

    searchEdit.doAfterTextChanged { ed ->
        val q = ed?.toString()?.trim().orEmpty()
        visibleRows = if (q.isEmpty()) {
            listOf(null) + allApps
        } else {
            allApps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
        }
        emptyTv.visibility = if (visibleRows.isEmpty()) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
    }

    dialogRef = showThemedDialog(
        context = context,
        palette = palette,
        title = title,
        bodyView = body,
        scrollable = false,
        positiveText = null,
        negativeText = "Cancel"
    ).dialog
}
