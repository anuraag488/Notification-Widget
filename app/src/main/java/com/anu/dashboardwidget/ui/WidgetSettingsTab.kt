package com.anu.dashboardwidget.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardDefaults as Def
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.QuickPillPosition
import com.anu.dashboardwidget.model.WidgetAccentOption
import com.anu.dashboardwidget.model.WidgetFontFamily
import com.anu.dashboardwidget.model.WidgetTextStyle
import com.anu.dashboardwidget.model.WidgetThemeMode

internal class WidgetSettingsTabController(
    private val context: Context,
    private val palette: AppPalette,
    private val onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onOpenRules: (() -> Unit)? = null,
    onExportBackup: (() -> Unit)? = null,
    onRestoreBackup: (() -> Unit)? = null,
    private val expandedState: MutableMap<String, Boolean> = HashMap()
) {
    private var latestSettings = DashboardSettings()
    private val binders = mutableListOf<(DashboardSettings) -> Unit>()

    val root: ScrollView = context.vScroll {
        pad(16, 12, 16, 24)
        add(buildWidgetFrameSection())
        add(buildNotificationsSection(), context.llp(top = 12))
        add(buildWeatherCalendarSection(), context.llp(top = 12))
        add(buildBottomBarSection(), context.llp(top = 12))
        add(buildRulesAndHistorySection(onOpenRules), context.llp(top = 12))
        add(buildBackupAndResetSection(onExportBackup, onRestoreBackup), context.llp(top = 12))
    }

    fun bind(settings: DashboardSettings) {
        latestSettings = settings
        binders.forEach { it(settings) }
    }

    private fun openColorDialog(target: ColorTarget) {
        val s = latestSettings
        showDualThemeColorDialog(
            context, palette, target.label,
            target.read(s, false), target.read(s, true),
            if (target.isSurface) Def.SURFACE_COLOR_PRESETS else Def.TEXT_COLOR_PRESETS,
            s.recentColors, target.fallback(s, false), target.fallback(s, true)
        ) { d, l ->
            onUpdateSettings {
                val changedD = d?.takeIf { it != target.read(this, false) }
                val changedL = l?.takeIf { it != target.read(this, true) }
                target.write(target.write(this, false, d), true, l).recordRecentColors(changedL, changedD)
            }
        }
    }

    private fun confirmReset(action: ResetAction) {
        val msg = TextView(context).apply { text = action.message; setTextColor(palette.onSurfaceVariant); textSize = 14f }
        showThemedDialog(context, palette, action.title, bodyView = msg, scrollable = false, positiveText = "Reset", onPositive = { dlg ->
            onUpdateSettings(action.apply); dlg.dismiss()
        })
    }

    private fun LinearLayout.slider(spec: SliderSpec) {
        val h = SliderRowHolder(context, palette, spec, onUpdateSettings)
        addView(h.root); binders.add { h.bind(it) }
    }

    private fun LinearLayout.style(spec: StyleSpec) {
        val h = StyleRowHolder(context, palette, spec, onUpdateSettings)
        addView(h.root); binders.add { h.bind(it) }
    }

    private fun LinearLayout.color(target: ColorTarget) {
        val h = DualColorRowHolder(context, palette, target, { openColorDialog(target) }, onUpdateSettings)
        addView(h.root); binders.add { h.bind(it) }
    }

    private fun LinearLayout.sw(
        title: String,
        subtitle: String? = null,
        read: (DashboardSettings) -> Boolean,
        write: DashboardSettings.(Boolean) -> DashboardSettings
    ): SwitchRowHolder {
        val h = SwitchRowHolder(context, palette, title, subtitle) { on -> onUpdateSettings { write(on) } }
        addView(h.root); binders.add { h.bind(read(it)) }
        return h
    }

    private fun section(key: String, title: String, iconRes: Int, block: AccordionCardHolder.(LinearLayout) -> Unit): View {
        val card = AccordionCardHolder(context, palette, title, iconRes, expandedState[key] == true) { expandedState[key] = it }
        card.block(card.body)
        return card.root
    }

    /* ---------------------- 1. Widget & Theme Section --------------------- */

    private fun buildWidgetFrameSection(): View = section("frame", "Widget & Theme", R.drawable.ic_palette) { b ->
        b.subHeader(palette, "Theme & Accent", top = 2)

        val themeTiles = LinkedHashMap<WidgetThemeMode, Triple<LinearLayout, View, TextView>>()
        b.hBox {
            WidgetThemeMode.entries.forEachIndexed { idx, mode ->
                val bg = when (mode) { WidgetThemeMode.LIGHT -> 0xFFF4F7FC.toInt(); WidgetThemeMode.AMOLED -> Color.BLACK; else -> 0xFF141822.toInt() }
                val cardCol = when (mode) { WidgetThemeMode.LIGHT -> Color.WHITE; WidgetThemeMode.AMOLED -> 0xFF11141C.toInt(); WidgetThemeMode.DARK -> 0xFF1E2534.toInt(); WidgetThemeMode.SYSTEM -> 0xDDE2E8F0.toInt() }
                lateinit var barView: View
                lateinit var lbl: TextView
                val tile = vBox(context.llp(0, WRAP, 1f, start = if (idx > 0) 6 else 0)) {
                    gravity = Gravity.CENTER_HORIZONTAL; pad(5, 6)
                    box(context.llp(MATCH, context.dp(32))) {
                        background = roundedDrawable(context, bg, 8f, withAlpha(palette.outline, 0.4f), 0.75f)
                        clipToOutline = true
                        if (mode == WidgetThemeMode.SYSTEM) {
                            hBox(lp = context.flp(MATCH, MATCH)) {
                                add(View(context), context.llp(0, MATCH, 1f)) { setBackgroundColor(0xFF141822.toInt()) }
                                add(View(context), context.llp(0, MATCH, 1f)) { setBackgroundColor(0xFFF4F7FC.toInt()) }
                            }
                        }
                        vBox(context.flp(MATCH, MATCH)) {
                            pad(4)
                            barView = add(View(context), context.llp(context.dp(28), context.dp(5), bottom = 3))
                            add(View(context), context.llp(MATCH, 0, 1f)) { background = roundedDrawable(context, cardCol, 4f) }
                        }
                    }
                    lbl = text(mode.label, sp = 11f, maxLines = 1, gravity = Gravity.CENTER, lp = context.llp(WRAP, WRAP, top = 5))
                    setOnClickListener { onUpdateSettings { copy(themeMode = mode) } }
                }
                themeTiles[mode] = Triple(tile, barView, lbl)
            }
        }

        val accentHolders = LinkedHashMap<WidgetAccentOption, Pair<FrameLayout, ImageView>>()
        b.hBox(lp = context.llp(top = 10)) {
            WidgetAccentOption.entries.forEach { opt ->
                val col = accentDisplayColorArgb(opt, !palette.isDark)
                box(context.llp(0, WRAP, 1f)) {
                    lateinit var checkIv: ImageView
                    val ring = box(context.flp(context.dp(38), context.dp(38), Gravity.CENTER)) {
                        pad(3)
                        box(context.flp(MATCH, MATCH)) {
                            background = circleDrawable(context, col, withAlpha(palette.outline, 0.5f), 1f)
                            checkIv = icon(R.drawable.ic_check, 16, if (colorLuminance(col) > 0.45) 0xFF0A0F1A.toInt() else Color.WHITE, lp = context.flp(context.dp(16), context.dp(16), Gravity.CENTER)) { visible = false }
                        }
                        setOnClickListener { onUpdateSettings { copy(accentOption = opt) } }
                    }
                    accentHolders[opt] = ring to checkIv
                }
            }
        }

        b.divider(palette, 8)
        b.subHeader(palette, "Typeface")

        val fontTiles = LinkedHashMap<WidgetFontFamily, Triple<LinearLayout, TextView, TextView>>()
        b.hScroll {
            WidgetFontFamily.entries.forEach { fam ->
                lateinit var aaTv: TextView
                lateinit var nameTv: TextView
                val tile = vBox(context.llp(context.dp(86), WRAP, end = 8)) {
                    gravity = Gravity.CENTER; pad(8)
                    aaTv = text("Aa", sp = 17f, tf = resolveWidgetTypeface(fam, if (fam == WidgetFontFamily.LIGHT) WidgetTextStyle.REGULAR else WidgetTextStyle.MEDIUM))
                    nameTv = text(fam.label, sp = 11f, maxLines = 1)
                    setOnClickListener { onUpdateSettings { copy(widgetFontFamily = fam) } }
                }
                fontTiles[fam] = Triple(tile, aaTv, nameTv)
            }
        }

        val samplePairs = mutableListOf<Pair<TextView, WidgetTextStyle>>()
        b.hBox(lp = context.llp(top = 8)) {
            pad(14, 8); background = roundedDrawable(context, palette.surfaceHigh, 12f)
            listOf("Regular" to WidgetTextStyle.REGULAR, "Medium" to WidgetTextStyle.MEDIUM, "Bold" to WidgetTextStyle.BOLD, "Italic" to WidgetTextStyle.ITALIC).forEach { (l, st) ->
                samplePairs.add(text(l, sp = 12f, color = palette.onSurface, gravity = Gravity.CENTER, lp = context.llp(0, WRAP, 1f)) to st)
            }
        }

        b.divider(palette, 8); b.subHeader(palette, "Visible Sections")
        b.sw("Weather & Date Header", null, { it.showWeatherSection }) { copy(showWeatherSection = it) }
        b.divider(palette, 2)
        b.sw("Upcoming Calendar Events", null, { it.showCalendarSection }) { copy(showCalendarSection = it) }
        b.divider(palette, 2)
        b.sw("Pin Weather & Calendar at top", "Keep 50/50 card fixed while notifications scroll", { it.pinWeatherCalendarToTop }) { copy(pinWeatherCalendarToTop = it) }
        b.divider(palette, 2)
        b.sw("Notifications List", null, { it.showNotificationsSection }) { copy(showNotificationsSection = it) }

        b.divider(palette, 8); b.subHeader(palette, "Background, Cards & Colors")
        b.sw("Show widget background", "Disable for floating cards directly on wallpaper", { it.showWidgetBackground }) { copy(showWidgetBackground = it) }
        val bgDetails = b.vBox {
            color(ColorTarget.WIDGET_BG); slider(FRAME_SLIDERS[0]); slider(FRAME_SLIDERS[1])
            sw("Show Subtle Border", null, { it.showWidgetBorder }) { copy(showWidgetBorder = it) }
        }
        b.color(ColorTarget.CARD_BG); b.slider(FRAME_SLIDERS[2]); b.slider(FRAME_SLIDERS[3])

        b.divider(palette, 8); b.subHeader(palette, "Outer Spacing")
        FRAME_SLIDERS.drop(4).forEach { b.slider(it) }

        binders.add { s ->
            val mods = FRAME_SLIDERS.count { it.isModified(s) } +
                (if (!s.showWidgetBackground) 1 else 0) + (if (!s.showWidgetBorder) 1 else 0) +
                (if (s.widgetFontFamily != WidgetFontFamily.SANS_SERIF) 1 else 0) +
                (if (ColorTarget.WIDGET_BG.hasCustom(s)) 1 else 0) + (if (ColorTarget.CARD_BG.hasCustom(s)) 1 else 0)
            bindHeader("${s.themeMode.label} • ${s.accentOption.label} • ${s.widgetFontFamily.label}", mods)

            themeTiles.forEach { (mode, t) ->
                val sel = s.themeMode == mode
                t.first.background = roundedDrawable(context, if (sel) palette.primaryContainer else withAlpha(palette.surfaceHigh, 0.6f), 14f, if (sel) palette.primary else withAlpha(palette.outlineVariant, 0.75f), if (sel) 1.5f else 1f)
                t.second.background = roundedDrawable(context, accentDisplayColorArgb(s.accentOption, mode == WidgetThemeMode.LIGHT), 3f)
                t.third.typeface = if (sel) Typeface.DEFAULT_BOLD else mediumTypeface()
                t.third.setTextColor(if (sel) palette.onPrimaryContainer else palette.onSurface)
            }
            accentHolders.forEach { (opt, p) ->
                val sel = s.accentOption == opt
                p.first.background = circleDrawable(context, Color.TRANSPARENT, if (sel) palette.onSurface else Color.TRANSPARENT, if (sel) 2f else 0f)
                p.second.visible = sel
            }
            fontTiles.forEach { (fam, t) ->
                val sel = s.widgetFontFamily == fam
                t.first.background = roundedDrawable(context, if (sel) palette.primaryContainer else withAlpha(palette.surfaceHigh, 0.7f), 14f, if (sel) palette.primary else withAlpha(palette.outlineVariant, 0.75f), if (sel) 1.5f else 1f)
                t.second.setTextColor(if (sel) palette.onPrimaryContainer else palette.onSurface)
                t.third.setTextColor(if (sel) palette.onPrimaryContainer else palette.onSurfaceVariant)
                t.third.typeface = if (sel) mediumTypeface() else Typeface.DEFAULT
            }
            samplePairs.forEach { (tv, st) -> tv.typeface = resolveWidgetTypeface(s.widgetFontFamily, st) }
            bgDetails.visible = s.showWidgetBackground
        }
    }

    /* ---------------------- 2. Notifications Section ---------------------- */

    private fun buildNotificationsSection(): View = section("notif", "Notifications", R.drawable.ic_notifications) { b ->
        b.subHeader(palette, "Display & Controls", top = 2)
        b.sw("Show complete notification text", "Expand full multi-line body & chat messages", { it.showFullNotificationText }) { copy(showFullNotificationText = it) }
        b.divider(palette, 2)
        b.sw("Hide ongoing / persistent notifications", "Media, calls & 'Force show' rules still appear", { it.hideOngoingNotifications }) { copy(hideOngoingNotifications = it) }
        b.divider(palette, 2)
        b.sw("Show Reply, Media & Action buttons", null, { it.showNotificationActions }) { copy(showNotificationActions = it) }
        val actIconsWrap = b.vBox {
            divider(palette, 2)
            sw("Show action button icons", "Display button icons when provided by the app", { it.showNotificationActionIcons }) { copy(showNotificationActionIcons = it) }
        }
        b.divider(palette, 2)
        b.sw("Show apps' custom notification layouts", "Render custom content views inside cards", { it.showCustomContentViews }) { copy(showCustomContentViews = it) }
        b.divider(palette, 2)
        b.sw("Show Snooze button", null, { it.showSnoozeButton }) { copy(showSnoozeButton = it) }
        b.divider(palette, 2)

        val pillCells = LinkedHashMap<QuickPillPosition, TextView>()
        b.hBox {
            minimumHeight = context.dp(46); pad(0, 4)
            vBox(context.llp(0, WRAP, 1f, end = 10)) {
                text("Snooze + Dismiss side", sp = 14f, color = palette.onSurface, tf = mediumTypeface())
                text("Placement in card header", sp = 12f, color = palette.onSurfaceVariant)
            }
            hBox(Gravity.CENTER_VERTICAL, context.llp(WRAP, WRAP)) {
                pad(3); background = roundedDrawable(context, palette.surfaceHigh, 12f, withAlpha(palette.outlineVariant, 0.7f), 1f)
                QuickPillPosition.entries.forEach { pos ->
                    pillCells[pos] = text(pos.label, sp = 12f, gravity = Gravity.CENTER, lp = context.llp(context.dp(56), context.dp(30), start = 1, end = 1)) {
                        setOnClickListener { onUpdateSettings { copy(quickPillPosition = pos) } }
                    }
                }
            }
        }
        b.divider(palette, 2)
        val snoozeStepper = StepperRowHolder(
            context, palette, "Default snooze duration", Def.formatSnoozeLabel(Def.DEFAULT_SNOOZE_MINUTES),
            { onUpdateSettings { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes - 5).coerceAtLeast(Def.MIN_SNOOZE_MINUTES)) } },
            { onUpdateSettings { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes + 5).coerceAtMost(Def.MAX_SNOOZE_MINUTES)) } }
        )
        val maxStepper = StepperRowHolder(
            context, palette, "Max visible notifications", "${Def.DEFAULT_NOTIF_COUNT}",
            { onUpdateSettings { copy(maxVisibleNotifications = (maxVisibleNotifications - 1).coerceAtLeast(Def.MIN_NOTIF_COUNT)) } },
            { onUpdateSettings { copy(maxVisibleNotifications = (maxVisibleNotifications + 1).coerceAtMost(Def.MAX_NOTIF_COUNT)) } }
        )
        b.addView(snoozeStepper.root); b.divider(palette, 2); b.addView(maxStepper.root)

        b.divider(palette, 8); b.subHeader(palette, "Chat & Messaging")
        b.sw("Hide my own replies (\"You\")", "Focus chat cards on incoming unread messages", { it.hideSelfMessages }) { copy(hideSelfMessages = it) }
        b.divider(palette, 2)
        b.sw("Show per-message timestamps", "Show send time beside each message", { it.showMessageTimestamps }) { copy(showMessageTimestamps = it) }

        b.divider(palette, 8); b.subHeader(palette, "Text, Style & Colors")
        b.slider(NOTIF_TITLE_SIZE); b.style(NOTIF_TITLE_STYLE); b.color(ColorTarget.NOTIF_TITLE); b.divider(palette, 4)
        b.slider(NOTIF_BODY_SIZE); b.style(NOTIF_BODY_STYLE); b.color(ColorTarget.NOTIF_BODY); b.divider(palette, 4)
        b.slider(NOTIF_META_SIZE); b.style(NOTIF_META_STYLE); b.color(ColorTarget.NOTIF_META); b.divider(palette, 4)
        b.slider(NOTIF_ACTION_SIZE); b.style(NOTIF_ACTION_STYLE); b.color(ColorTarget.NOTIF_ACTION_TEXT); b.divider(palette, 4)

        var updatingEmpty = false
        lateinit var emptyEdit: android.widget.EditText
        lateinit var resetEmptyBtn: FrameLayout
        b.hBox(lp = context.llp(top = 4, bottom = 4)) {
            emptyEdit = add(createStyledEditText(context, palette, "\"No Notifications\" Text (blank to hide)"), context.llp(0, WRAP, 1f)) {
                doAfterTextChanged { ed ->
                    if (updatingEmpty) return@doAfterTextChanged
                    val v = ed?.toString().orEmpty().take(60)
                    if (v != latestSettings.emptyNotifsText) onUpdateSettings { copy(emptyNotifsText = v) }
                }
            }
            resetEmptyBtn = add(createIconButton(context, palette, R.drawable.ic_reset, "Reset text", 28, 14, palette.onPrimaryContainer, palette.primaryContainer) {
                onUpdateSettings { copy(emptyNotifsText = Def.DEFAULT_EMPTY_NOTIFS_TEXT) }
            }, context.llp(context.dp(28), context.dp(28), start = 8)) { visible = false }
        }
        b.slider(NOTIF_EMPTY_SIZE); b.style(NOTIF_EMPTY_STYLE); b.color(ColorTarget.EMPTY_NOTIFS); b.divider(palette, 4)
        b.slider(NOTIF_MORE_SIZE); b.style(NOTIF_MORE_STYLE); b.color(ColorTarget.MORE_NOTIFS)

        b.divider(palette, 8); b.subHeader(palette, "Icons & Media")
        NOTIF_ICON_SLIDERS.forEach { b.slider(it) }

        b.divider(palette, 8); b.subHeader(palette, "Card Padding")
        NOTIF_PADDING_SLIDERS.forEach { b.slider(it) }

        binders.add { s ->
            val mods = listOf(NOTIF_TITLE_SIZE, NOTIF_BODY_SIZE, NOTIF_META_SIZE, NOTIF_ACTION_SIZE, NOTIF_EMPTY_SIZE, NOTIF_MORE_SIZE).count { it.isModified(s) } +
                listOf(NOTIF_TITLE_STYLE, NOTIF_BODY_STYLE, NOTIF_META_STYLE, NOTIF_ACTION_STYLE, NOTIF_EMPTY_STYLE, NOTIF_MORE_STYLE).count { it.isModified(s) } +
                NOTIF_ICON_SLIDERS.count { it.isModified(s) } + NOTIF_PADDING_SLIDERS.count { it.isModified(s) } +
                listOf(ColorTarget.NOTIF_TITLE, ColorTarget.NOTIF_BODY, ColorTarget.NOTIF_META, ColorTarget.NOTIF_ACTION_TEXT, ColorTarget.EMPTY_NOTIFS, ColorTarget.MORE_NOTIFS).count { it.hasCustom(s) } +
                (if (s.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) 1 else 0)
            bindHeader(if (!s.showNotificationsSection) "Hidden from widget" else "Max ${s.maxVisibleNotifications} • Title ${s.notifTitleTextSp}sp • Icons ${s.notifAppIconSizeDp}dp", mods)
            actIconsWrap.visible = s.showNotificationActions
            pillCells.forEach { (pos, tv) ->
                val sel = s.quickPillPosition == pos
                tv.setTextColor(if (sel) palette.onPrimary else palette.onSurfaceVariant)
                tv.typeface = if (sel) mediumTypeface() else Typeface.DEFAULT
                tv.background = roundedDrawable(context, if (sel) palette.primary else Color.TRANSPARENT, 9f)
            }
            snoozeStepper.bind(Def.formatSnoozeLabel(s.defaultSnoozeMinutes), s.defaultSnoozeMinutes > Def.MIN_SNOOZE_MINUTES, s.defaultSnoozeMinutes < Def.MAX_SNOOZE_MINUTES)
            maxStepper.bind("${s.maxVisibleNotifications}", s.maxVisibleNotifications > Def.MIN_NOTIF_COUNT, s.maxVisibleNotifications < Def.MAX_NOTIF_COUNT)
            resetEmptyBtn.visible = s.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT
            if (emptyEdit.text.toString() != s.emptyNotifsText && !emptyEdit.hasFocus()) {
                updatingEmpty = true; emptyEdit.setText(s.emptyNotifsText); updatingEmpty = false
            }
        }
    }

    /* ------------------- 3. Weather & Calendar Section -------------------- */

    private fun buildWeatherCalendarSection(): View = section("wc", "Weather & Calendar", R.drawable.ic_weather) { b ->
        b.subHeader(palette, "Weather", top = 2)
        b.slider(WEATHER_TEMP_SIZE); b.style(WEATHER_TEMP_STYLE); b.color(ColorTarget.WEATHER_TEMP); b.divider(palette, 4)
        b.slider(WEATHER_INFO_SIZE); b.style(WEATHER_LOC_STYLE); b.style(WEATHER_INFO_STYLE); b.color(ColorTarget.WEATHER_INFO); b.divider(palette, 4)
        b.slider(WEATHER_ICON_SIZE)

        b.divider(palette, 8); b.subHeader(palette, "Calendar")
        b.slider(CAL_DATE_SIZE); b.style(CAL_DATE_STYLE); b.color(ColorTarget.CALENDAR_DATE); b.divider(palette, 4)
        b.slider(CAL_EVENT_SIZE); b.style(CAL_EVENT_STYLE); b.style(CAL_TIME_STYLE); b.color(ColorTarget.CALENDAR_EVENT); b.divider(palette, 4)
        b.slider(CAL_ICON_SIZE)

        b.divider(palette, 8); b.subHeader(palette, "Card Padding")
        WC_PADDING_SLIDERS.forEach { b.slider(it) }

        binders.add { s ->
            val mods = listOf(WEATHER_TEMP_SIZE, WEATHER_INFO_SIZE, WEATHER_ICON_SIZE, CAL_DATE_SIZE, CAL_EVENT_SIZE, CAL_ICON_SIZE).count { it.isModified(s) } +
                listOf(WEATHER_TEMP_STYLE, WEATHER_LOC_STYLE, WEATHER_INFO_STYLE, CAL_DATE_STYLE, CAL_EVENT_STYLE, CAL_TIME_STYLE).count { it.isModified(s) } +
                WC_PADDING_SLIDERS.count { it.isModified(s) } +
                listOf(ColorTarget.WEATHER_TEMP, ColorTarget.WEATHER_INFO, ColorTarget.CALENDAR_DATE, ColorTarget.CALENDAR_EVENT).count { it.hasCustom(s) }
            bindHeader("Temp ${s.weatherTempTextSp}sp • Events ${s.calendarEventTextSp}sp • Icons ${s.weatherIconSizeDp}dp", mods)
        }
    }

    /* --------------------- 4. Bottom Action Bar Section ------------------- */

    private fun buildBottomBarSection(): View = section("bb", "Bottom Action Bar", R.drawable.ic_widgets) { b ->
        b.sw("Show Bottom Action Bar", "Floating quick-action dock at the bottom", { it.showBottomBar }) { copy(showBottomBar = it) }
        lateinit var notifBtnsWrap: LinearLayout
        val barDetails = b.vBox {
            divider(palette, 6); subHeader(palette, "Buttons")
            notifBtnsWrap = vBox {
                sw("Notification Count", null, { it.showBottomBarCount }) { copy(showBottomBarCount = it) }; divider(palette, 2)
                sw("Clear All Button", null, { it.showBottomBarClearAll }) { copy(showBottomBarClearAll = it) }; divider(palette, 2)
            }
            sw("History Button", null, { it.showBottomBarHistory }) { copy(showBottomBarHistory = it) }; divider(palette, 2)
            sw("Settings Button", null, { it.showBottomBarSettings }) { copy(showBottomBarSettings = it) }; divider(palette, 2)
            sw("Refresh Button", null, { it.showBottomBarRefresh }) { copy(showBottomBarRefresh = it) }

            divider(palette, 8); subHeader(palette, "Appearance, Size & Colors")
            color(ColorTarget.BOTTOM_BAR_BG); color(ColorTarget.BOTTOM_BAR_ICONS)
            slider(BB_ICON_SIZE); slider(BB_CORNER_RADIUS); slider(BB_COUNT_SIZE); style(BB_COUNT_STYLE)
            slider(BB_TOP_SPACING); slider(BB_ICON_SPACING)
        }

        binders.add { s ->
            val mods = listOf(BB_COUNT_SIZE, BB_ICON_SIZE, BB_CORNER_RADIUS, BB_TOP_SPACING, BB_ICON_SPACING).count { it.isModified(s) } +
                (if (BB_COUNT_STYLE.isModified(s)) 1 else 0) + (if (ColorTarget.BOTTOM_BAR_BG.hasCustom(s)) 1 else 0) + (if (ColorTarget.BOTTOM_BAR_ICONS.hasCustom(s)) 1 else 0)
            val cnt = listOf(s.showNotificationsSection && s.showBottomBarCount, s.showNotificationsSection && s.showBottomBarClearAll, s.showBottomBarHistory, s.showBottomBarSettings, s.showBottomBarRefresh).count { it }
            val rad = if (s.bottomBarCornerRadiusDp >= Def.MAX_CARD_CORNER_DP) "Pill" else "${s.bottomBarCornerRadiusDp}dp"
            bindHeader(if (!s.showBottomBar) "Disabled" else "$cnt item${if (cnt == 1) "" else "s"} • Icons ${s.bottomBarIconSizeDp}dp • $rad", mods)
            barDetails.visible = s.showBottomBar
            notifBtnsWrap.visible = s.showNotificationsSection
        }
    }

    /* ---------------------- 5. Rules & History Section -------------------- */

    private fun buildRulesAndHistorySection(onOpenRules: (() -> Unit)?): View = section("rules_hist", "Rules & History", R.drawable.ic_rule) { b ->
        b.subHeader(palette, "Notification Rules", top = 2)
        val swRules = SwitchRowHolder(context, palette, "Enable Notification Rules", "") { onUpdateSettings { copy(notificationRulesEnabled = it) } }
        b.addView(swRules.root)
        if (onOpenRules != null) b.add(createTonalButton(context, palette, "Manage Notification Rules", R.drawable.ic_rule, onOpenRules), context.llp(MATCH, WRAP, top = 6))

        b.divider(palette, 8); b.subHeader(palette, "Notification History")
        val swHist = SwitchRowHolder(context, palette, "Record Notification History", "") { onUpdateSettings { copy(notificationHistoryEnabled = it) } }
        b.addView(swHist.root)
        val retStepper = StepperRowHolder(
            context, palette, "Retention limit", Def.formatRetentionDays(Def.DEFAULT_HISTORY_RETENTION_DAYS),
            { onUpdateSettings { copy(notificationHistoryRetentionDays = Def.stepRetentionDays(notificationHistoryRetentionDays, -1)) } },
            { onUpdateSettings { copy(notificationHistoryRetentionDays = Def.stepRetentionDays(notificationHistoryRetentionDays, +1)) } }
        )
        val retWrap = b.vBox { divider(palette, 2); addView(retStepper.root) }

        binders.add { s ->
            val rPart = if (s.notificationRulesEnabled) "Rules On" else "Rules Paused"
            val hPart = if (s.notificationHistoryEnabled) "History ${Def.formatRetentionDays(s.notificationHistoryRetentionDays)}" else "History Off"
            bindHeader("$rPart • $hPart", 0)
            swRules.bind(s.notificationRulesEnabled, if (s.notificationRulesEnabled) "Active rules run on incoming notifications" else "All rules paused — notifications appear normally")
            swHist.bind(s.notificationHistoryEnabled, if (s.notificationHistoryEnabled) "Keeping entries for ${Def.formatRetentionDays(s.notificationHistoryRetentionDays)}" else "Paused — new notifications won't be logged")
            retWrap.visible = s.notificationHistoryEnabled
            retStepper.bind(Def.formatRetentionDays(s.notificationHistoryRetentionDays), s.notificationHistoryRetentionDays > Def.MIN_HISTORY_RETENTION_DAYS, s.notificationHistoryRetentionDays < Def.MAX_HISTORY_RETENTION_DAYS)
        }
    }

    /* ---------------------- 6. Backup & Reset Section --------------------- */

    private fun buildBackupAndResetSection(onExportBackup: (() -> Unit)?, onRestoreBackup: (() -> Unit)?): View {
        val hasBackup = onExportBackup != null && onRestoreBackup != null
        return section("backup", if (hasBackup) "Backup & Reset" else "Reset Defaults", if (hasBackup) R.drawable.ic_backup else R.drawable.ic_reset) { b ->
            if (onExportBackup != null && onRestoreBackup != null) {
                b.subHeader(palette, "Backup & Restore", top = 2)
                b.hBox {
                    add(createPrimaryButton(context, palette, "Backup", R.drawable.ic_backup, radiusDp = 14f, onClick = onExportBackup), context.llp(0, WRAP, 1f, end = 5))
                    add(createOutlinedButton(context, palette, "Restore", R.drawable.ic_restore, radiusDp = 14f, onClick = onRestoreBackup), context.llp(0, WRAP, 1f, start = 5))
                }
                b.divider(palette, 8)
            }
            b.subHeader(palette, "Reset Appearance", top = 2)
            val chipTypo = ResetChipHolder(context, palette, ResetAction.TYPOGRAPHY) { confirmReset(ResetAction.TYPOGRAPHY) }
            val chipColor = ResetChipHolder(context, palette, ResetAction.COLORS) { confirmReset(ResetAction.COLORS) }
            val chipIcon = ResetChipHolder(context, palette, ResetAction.ICONS) { confirmReset(ResetAction.ICONS) }
            val chipSpace = ResetChipHolder(context, palette, ResetAction.SPACING) { confirmReset(ResetAction.SPACING) }
            b.hBox {
                add(chipTypo.root, context.llp(0, WRAP, 1f, end = 4))
                add(chipColor.root, context.llp(0, WRAP, 1f, start = 4))
            }
            b.hBox(lp = context.llp(top = 8)) {
                add(chipIcon.root, context.llp(0, WRAP, 1f, end = 4))
                add(chipSpace.root, context.llp(0, WRAP, 1f, start = 4))
            }

            binders.add { s ->
                val typoMods = (if (s.widgetFontFamily != WidgetFontFamily.SANS_SERIF) 1 else 0) +
                    (if (s.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) 1 else 0) +
                    listOf(WEATHER_TEMP_SIZE, WEATHER_INFO_SIZE, CAL_DATE_SIZE, CAL_EVENT_SIZE, NOTIF_TITLE_SIZE, NOTIF_BODY_SIZE, NOTIF_META_SIZE, NOTIF_ACTION_SIZE, NOTIF_EMPTY_SIZE, NOTIF_MORE_SIZE, BB_COUNT_SIZE).count { it.isModified(s) } +
                    listOf(WEATHER_TEMP_STYLE, WEATHER_LOC_STYLE, WEATHER_INFO_STYLE, CAL_DATE_STYLE, CAL_EVENT_STYLE, CAL_TIME_STYLE, NOTIF_TITLE_STYLE, NOTIF_BODY_STYLE, NOTIF_META_STYLE, NOTIF_ACTION_STYLE, NOTIF_EMPTY_STYLE, NOTIF_MORE_STYLE, BB_COUNT_STYLE).count { it.isModified(s) }
                val colorMods = ColorTarget.entries.count { it.hasCustom(s) }
                val iconMods = (listOf(WEATHER_ICON_SIZE, CAL_ICON_SIZE, BB_ICON_SIZE, BB_CORNER_RADIUS) + NOTIF_ICON_SLIDERS).count { it.isModified(s) }
                val spaceMods = (FRAME_SLIDERS.drop(4) + NOTIF_PADDING_SLIDERS + WC_PADDING_SLIDERS + listOf(BB_TOP_SPACING, BB_ICON_SPACING)).count { it.isModified(s) }
                val total = typoMods + colorMods + iconMods + spaceMods
                bindHeader(when {
                    hasBackup && total > 0 -> "JSON backup • $total custom override${if (total == 1) "" else "s"}"
                    hasBackup -> "Export or restore settings & rules as JSON"
                    total > 0 -> "$total custom override${if (total == 1) "" else "s"} active"
                    else -> "All appearance values at defaults"
                })
                chipTypo.bind(typoMods); chipColor.bind(colorMods); chipIcon.bind(iconMods); chipSpace.bind(spaceMods)
            }
        }
    }
}
