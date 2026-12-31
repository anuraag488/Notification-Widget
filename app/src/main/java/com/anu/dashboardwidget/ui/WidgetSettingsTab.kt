package com.anu.dashboardwidget.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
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

    val root: ScrollView = ScrollView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    init {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16), context.dp(12), context.dp(16), context.dp(24))
        }

        fun addCard(view: View, topGapDp: Int = 12) {
            container.addView(view.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = context.dp(topGapDp) }
            })
        }

        addCard(buildWidgetFrameSection(), topGapDp = 0)
        addCard(buildNotificationsSection())
        addCard(buildWeatherCalendarSection())
        addCard(buildBottomBarSection())
        addCard(buildRulesAndHistorySection(onOpenRules))
        addCard(buildBackupAndResetSection(onExportBackup, onRestoreBackup))

        root.addView(container)
    }

    fun bind(settings: DashboardSettings) {
        latestSettings = settings
        binders.forEach { it(settings) }
    }

    private fun openColorDialog(target: ColorTarget) {
        val s = latestSettings
        showDualThemeColorDialog(
            context = context,
            palette = palette,
            title = target.label,
            darkColorArgb = target.read(s, false),
            lightColorArgb = target.read(s, true),
            presets = if (target.isSurface) Def.SURFACE_COLOR_PRESETS else Def.TEXT_COLOR_PRESETS,
            recentColors = s.recentColors,
            darkFallbackArgb = target.fallback(s, false),
            lightFallbackArgb = target.fallback(s, true)
        ) { d, l ->
            onUpdateSettings {
                val changedDark = d?.takeIf { it != target.read(this, false) }
                val changedLight = l?.takeIf { it != target.read(this, true) }
                target.write(target.write(this, false, d), true, l)
                    .recordRecentColors(changedLight, changedDark)
            }
        }
    }

    private fun confirmReset(action: ResetAction) {
        val msgTv = TextView(context).apply {
            text = action.message
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.onSurfaceVariant)
        }
        showThemedDialog(
            context = context,
            palette = palette,
            title = action.title,
            bodyView = msgTv,
            scrollable = false,
            positiveText = "Reset",
            onPositive = { dlg ->
                onUpdateSettings(action.apply)
                dlg.dismiss()
            }
        )
    }

    private fun addSlider(parent: LinearLayout, spec: SliderSpec): SliderRowHolder {
        val holder = SliderRowHolder(context, palette, spec, onUpdateSettings)
        parent.addView(holder.root)
        binders.add { holder.bind(it) }
        return holder
    }

    private fun addStyle(parent: LinearLayout, spec: StyleSpec): StyleRowHolder {
        val holder = StyleRowHolder(context, palette, spec, onUpdateSettings)
        parent.addView(holder.root)
        binders.add { holder.bind(it) }
        return holder
    }

    private fun addColor(parent: LinearLayout, target: ColorTarget): DualColorRowHolder {
        val holder = DualColorRowHolder(context, palette, target, { openColorDialog(target) }, onUpdateSettings)
        parent.addView(holder.root)
        binders.add { holder.bind(it) }
        return holder
    }

    private fun addSubHeader(parent: LinearLayout, title: String, topMarginDp: Int = 6) {
        parent.addView(createSubHeader(context, palette, title).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = context.dp(topMarginDp)
                bottomMargin = context.dp(6)
            }
        })
    }

    /* ---------------------- 1. Widget & Theme Section --------------------- */

    private fun buildWidgetFrameSection(): View {
        val key = "frame"
        val card = AccordionCardHolder(
            context, palette, "Widget & Theme", R.drawable.ic_palette,
            initiallyExpanded = expandedState[key] == true,
            onExpandedChanged = { expandedState[key] = it }
        )
        val b = card.body

        addSubHeader(b, "Theme & Accent", topMarginDp = 2)

        val themeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val themeTiles = LinkedHashMap<WidgetThemeMode, Triple<LinearLayout, View, TextView>>()
        WidgetThemeMode.entries.forEachIndexed { idx, mode ->
            val bg = when (mode) {
                WidgetThemeMode.LIGHT -> 0xFFF4F7FC.toInt()
                WidgetThemeMode.AMOLED -> Color.BLACK
                else -> 0xFF141822.toInt()
            }
            val cardCol = when (mode) {
                WidgetThemeMode.LIGHT -> Color.WHITE
                WidgetThemeMode.AMOLED -> 0xFF11141C.toInt()
                WidgetThemeMode.DARK -> 0xFF1E2534.toInt()
                WidgetThemeMode.SYSTEM -> 0xDDE2E8F0.toInt()
            }
            val barView = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(context.dp(28), context.dp(5)).apply {
                    bottomMargin = context.dp(3)
                }
            }
            val previewBox = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(32))
                background = roundedDrawable(context, bg, 8f, withAlpha(palette.outline, 0.4f), 0.75f)
                clipToOutline = true
                if (mode == WidgetThemeMode.SYSTEM) {
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        addView(View(context).apply {
                            setBackgroundColor(0xFF141822.toInt())
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                        })
                        addView(View(context).apply {
                            setBackgroundColor(0xFFF4F7FC.toInt())
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                        })
                    })
                }
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(context.dp(4), context.dp(4), context.dp(4), context.dp(4))
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    addView(barView)
                    addView(View(context).apply {
                        background = roundedDrawable(context, cardCol, 4f)
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                    })
                })
            }
            val lbl = TextView(context).apply {
                text = mode.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = context.dp(5)
                }
            }
            val tile = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(context.dp(5), context.dp(6), context.dp(5), context.dp(6))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = context.dp(6)
                }
                addView(previewBox)
                addView(lbl)
                setOnClickListener { onUpdateSettings { copy(themeMode = mode) } }
            }
            themeTiles[mode] = Triple(tile, barView, lbl)
            themeRow.addView(tile)
        }
        b.addView(themeRow)

        val accentRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(10)
            }
        }
        val accentHolders = LinkedHashMap<WidgetAccentOption, Pair<FrameLayout, ImageView>>()
        WidgetAccentOption.entries.forEach { opt ->
            val col = accentDisplayColorArgb(opt, !palette.isDark)
            val checkIv = ImageView(context).apply {
                setImageResource(R.drawable.ic_check)
                imageTintList = ColorStateList.valueOf(if (colorLuminance(col) > 0.45) 0xFF0A0F1A.toInt() else Color.WHITE)
                layoutParams = FrameLayout.LayoutParams(context.dp(16), context.dp(16), Gravity.CENTER)
                visibility = View.GONE
            }
            val innerDot = FrameLayout(context).apply {
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                background = circleDrawable(context, col, withAlpha(palette.outline, 0.5f), 1f)
                addView(checkIv)
            }
            val outerRing = FrameLayout(context).apply {
                val sz = context.dp(38)
                val pad = context.dp(3)
                layoutParams = LinearLayout.LayoutParams(sz, sz)
                setPadding(pad, pad, pad, pad)
                addView(innerDot)
                setOnClickListener { onUpdateSettings { copy(accentOption = opt) } }
            }
            val cell = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(outerRing, FrameLayout.LayoutParams(context.dp(38), context.dp(38), Gravity.CENTER))
            }
            accentHolders[opt] = outerRing to checkIv
            accentRow.addView(cell)
        }
        b.addView(accentRow)

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Typeface")

        val fontRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val fontTiles = LinkedHashMap<WidgetFontFamily, Triple<LinearLayout, TextView, TextView>>()
        WidgetFontFamily.entries.forEach { fam ->
            val aaTv = TextView(context).apply {
                text = "Aa"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                typeface = resolveWidgetTypeface(
                    fam,
                    if (fam == WidgetFontFamily.LIGHT) WidgetTextStyle.REGULAR else WidgetTextStyle.MEDIUM
                )
            }
            val nameTv = TextView(context).apply {
                text = fam.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val tile = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(8))
                layoutParams = LinearLayout.LayoutParams(context.dp(86), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = context.dp(8)
                }
                addView(aaTv)
                addView(nameTv)
                setOnClickListener { onUpdateSettings { copy(widgetFontFamily = fam) } }
            }
            fontTiles[fam] = Triple(tile, aaTv, nameTv)
            fontRow.addView(tile)
        }
        b.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(fontRow)
        })

        val sampleBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(context.dp(14), context.dp(8), context.dp(14), context.dp(8))
            background = roundedDrawable(context, palette.surfaceHigh, 12f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(8)
            }
        }
        val samplePairs = listOf(
            "Regular" to WidgetTextStyle.REGULAR,
            "Medium" to WidgetTextStyle.MEDIUM,
            "Bold" to WidgetTextStyle.BOLD,
            "Italic" to WidgetTextStyle.ITALIC
        ).map { (lbl, st) ->
            val tv = TextView(context).apply {
                text = lbl
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.onSurface)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            sampleBar.addView(tv)
            tv to st
        }
        b.addView(sampleBar)

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Visible Sections")
        val swWeather = SwitchRowHolder(context, palette, "Weather & Date Header") { onUpdateSettings { copy(showWeatherSection = it) } }
        val swCal = SwitchRowHolder(context, palette, "Upcoming Calendar Events") { onUpdateSettings { copy(showCalendarSection = it) } }
        val swPin = SwitchRowHolder(context, palette, "Pin Weather & Calendar at top", "Keep 50/50 card fixed while notifications scroll") { onUpdateSettings { copy(pinWeatherCalendarToTop = it) } }
        val swNotifs = SwitchRowHolder(context, palette, "Notifications List") { onUpdateSettings { copy(showNotificationsSection = it) } }
        b.addView(swWeather.root)
        b.addView(createDivider(context, palette, 2))
        b.addView(swCal.root)
        b.addView(createDivider(context, palette, 2))
        b.addView(swPin.root)
        b.addView(createDivider(context, palette, 2))
        b.addView(swNotifs.root)

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Background, Cards & Colors")
        val swBg = SwitchRowHolder(context, palette, "Show widget background", "Disable for floating cards directly on wallpaper") { onUpdateSettings { copy(showWidgetBackground = it) } }
        b.addView(swBg.root)

        val bgDetails = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        addColor(bgDetails, ColorTarget.WIDGET_BG)
        addSlider(bgDetails, FRAME_SLIDERS[0])
        addSlider(bgDetails, FRAME_SLIDERS[1])
        val swBorder = SwitchRowHolder(context, palette, "Show Subtle Border") { onUpdateSettings { copy(showWidgetBorder = it) } }
        bgDetails.addView(swBorder.root)
        b.addView(bgDetails)

        addColor(b, ColorTarget.CARD_BG)
        addSlider(b, FRAME_SLIDERS[2])
        addSlider(b, FRAME_SLIDERS[3])

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Outer Spacing")
        addSlider(b, FRAME_SLIDERS[4])
        addSlider(b, FRAME_SLIDERS[5])
        addSlider(b, FRAME_SLIDERS[6])

        binders.add { s ->
            val mods = FRAME_SLIDERS.count { it.isModified(s) } +
                (if (!s.showWidgetBackground) 1 else 0) +
                (if (!s.showWidgetBorder) 1 else 0) +
                (if (s.widgetFontFamily != WidgetFontFamily.SANS_SERIF) 1 else 0) +
                (if (ColorTarget.WIDGET_BG.hasCustom(s)) 1 else 0) +
                (if (ColorTarget.CARD_BG.hasCustom(s)) 1 else 0)
            card.bindHeader("${s.themeMode.label} • ${s.accentOption.label} • ${s.widgetFontFamily.label}", mods)

            themeTiles.forEach { (mode, triple) ->
                val (tile, barView, lbl) = triple
                val sel = s.themeMode == mode
                tile.background = roundedDrawable(
                    context,
                    if (sel) palette.primaryContainer else withAlpha(palette.surfaceHigh, 0.6f),
                    14f,
                    if (sel) palette.primary else withAlpha(palette.outlineVariant, 0.75f),
                    if (sel) 1.5f else 1f
                )
                barView.background = roundedDrawable(context, accentDisplayColorArgb(s.accentOption, mode == WidgetThemeMode.LIGHT), 3f)
                lbl.typeface = if (sel) Typeface.DEFAULT_BOLD else mediumTypeface()
                lbl.setTextColor(if (sel) palette.onPrimaryContainer else palette.onSurface)
            }
            accentHolders.forEach { (opt, pair) ->
                val sel = s.accentOption == opt
                pair.first.background = circleDrawable(context, Color.TRANSPARENT, if (sel) palette.onSurface else Color.TRANSPARENT, if (sel) 2f else 0f)
                pair.second.visibility = if (sel) View.VISIBLE else View.GONE
            }
            fontTiles.forEach { (fam, triple) ->
                val sel = s.widgetFontFamily == fam
                triple.first.background = roundedDrawable(
                    context,
                    if (sel) palette.primaryContainer else withAlpha(palette.surfaceHigh, 0.7f),
                    14f,
                    if (sel) palette.primary else withAlpha(palette.outlineVariant, 0.75f),
                    if (sel) 1.5f else 1f
                )
                triple.second.setTextColor(if (sel) palette.onPrimaryContainer else palette.onSurface)
                triple.third.setTextColor(if (sel) palette.onPrimaryContainer else palette.onSurfaceVariant)
                triple.third.typeface = if (sel) mediumTypeface() else Typeface.DEFAULT
            }
            samplePairs.forEach { (tv, st) ->
                tv.typeface = resolveWidgetTypeface(s.widgetFontFamily, st)
            }
            swWeather.bind(s.showWeatherSection)
            swCal.bind(s.showCalendarSection)
            swPin.bind(s.pinWeatherCalendarToTop)
            swNotifs.bind(s.showNotificationsSection)
            swBg.bind(s.showWidgetBackground)
            bgDetails.visibility = if (s.showWidgetBackground) View.VISIBLE else View.GONE
            swBorder.bind(s.showWidgetBorder)
        }
        return card.root
    }

    /* ---------------------- 2. Notifications Section ---------------------- */

    private fun buildNotificationsSection(): View {
        val key = "notif"
        val card = AccordionCardHolder(
            context, palette, "Notifications", R.drawable.ic_notifications,
            initiallyExpanded = expandedState[key] == true,
            onExpandedChanged = { expandedState[key] = it }
        )
        val b = card.body

        addSubHeader(b, "Display & Controls", topMarginDp = 2)
        val swFull = SwitchRowHolder(context, palette, "Show complete notification text", "Expand full multi-line body & chat messages") { onUpdateSettings { copy(showFullNotificationText = it) } }
        val swOngoing = SwitchRowHolder(context, palette, "Hide ongoing / persistent notifications", "Media, calls & 'Force show' rules still appear") { onUpdateSettings { copy(hideOngoingNotifications = it) } }
        val swActions = SwitchRowHolder(context, palette, "Show Reply, Media & Action buttons") { onUpdateSettings { copy(showNotificationActions = it) } }
        val swActIcons = SwitchRowHolder(context, palette, "Show action button icons", "Display button icons when provided by the app") { onUpdateSettings { copy(showNotificationActionIcons = it) } }
        val actIconsWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(createDivider(context, palette, 2))
            addView(swActIcons.root)
        }
        val swCustom = SwitchRowHolder(context, palette, "Show apps' custom notification layouts", "Render custom content views inside cards") { onUpdateSettings { copy(showCustomContentViews = it) } }
        val swSnooze = SwitchRowHolder(context, palette, "Show Snooze button") { onUpdateSettings { copy(showSnoozeButton = it) } }

        val pillPosRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(46)
            setPadding(0, context.dp(4), 0, context.dp(4))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = context.dp(10) }
                addView(TextView(context).apply {
                    text = "Snooze + Dismiss side"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(palette.onSurface)
                    typeface = mediumTypeface()
                })
                addView(TextView(context).apply {
                    text = "Placement in card header"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(palette.onSurfaceVariant)
                })
            })
        }
        val pillToggleBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(context.dp(3), context.dp(3), context.dp(3), context.dp(3))
            background = roundedDrawable(context, palette.surfaceHigh, 12f, withAlpha(palette.outlineVariant, 0.7f), 1f)
        }
        val pillCells = LinkedHashMap<QuickPillPosition, TextView>()
        QuickPillPosition.entries.forEach { pos ->
            val tv = TextView(context).apply {
                text = pos.label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                layoutParams = LinearLayout.LayoutParams(context.dp(56), context.dp(30)).apply {
                    marginStart = context.dp(1); marginEnd = context.dp(1)
                }
                setOnClickListener { onUpdateSettings { copy(quickPillPosition = pos) } }
            }
            pillCells[pos] = tv
            pillToggleBar.addView(tv)
        }
        pillPosRow.addView(pillToggleBar)

        val snoozeStepper = StepperRowHolder(
            context, palette, "Default snooze duration", Def.formatSnoozeLabel(Def.DEFAULT_SNOOZE_MINUTES),
            onDec = { onUpdateSettings { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes - 5).coerceAtLeast(Def.MIN_SNOOZE_MINUTES)) } },
            onInc = { onUpdateSettings { copy(defaultSnoozeMinutes = (defaultSnoozeMinutes + 5).coerceAtMost(Def.MAX_SNOOZE_MINUTES)) } }
        )
        val maxNotifStepper = StepperRowHolder(
            context, palette, "Max visible notifications", "${Def.DEFAULT_NOTIF_COUNT}",
            onDec = { onUpdateSettings { copy(maxVisibleNotifications = (maxVisibleNotifications - 1).coerceAtLeast(Def.MIN_NOTIF_COUNT)) } },
            onInc = { onUpdateSettings { copy(maxVisibleNotifications = (maxVisibleNotifications + 1).coerceAtMost(Def.MAX_NOTIF_COUNT)) } }
        )

        b.addView(swFull.root)
        b.addView(createDivider(context, palette, 2))
        b.addView(swOngoing.root)
        b.addView(createDivider(context, palette, 2))
        b.addView(swActions.root)
        b.addView(actIconsWrap)
        b.addView(createDivider(context, palette, 2))
        b.addView(swCustom.root)
        b.addView(createDivider(context, palette, 2))
        b.addView(swSnooze.root)
        b.addView(createDivider(context, palette, 2))
        b.addView(pillPosRow)
        b.addView(createDivider(context, palette, 2))
        b.addView(snoozeStepper.root)
        b.addView(createDivider(context, palette, 2))
        b.addView(maxNotifStepper.root)

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Chat & Messaging")
        val swHideSelf = SwitchRowHolder(context, palette, "Hide my own replies (\"You\")", "Focus chat cards on incoming unread messages") { onUpdateSettings { copy(hideSelfMessages = it) } }
        val swMsgTime = SwitchRowHolder(context, palette, "Show per-message timestamps", "Show send time beside each message") { onUpdateSettings { copy(showMessageTimestamps = it) } }
        b.addView(swHideSelf.root)
        b.addView(createDivider(context, palette, 2))
        b.addView(swMsgTime.root)

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Text, Style & Colors")
        addSlider(b, NOTIF_TITLE_SIZE); addStyle(b, NOTIF_TITLE_STYLE); addColor(b, ColorTarget.NOTIF_TITLE)
        b.addView(createDivider(context, palette, 4))
        addSlider(b, NOTIF_BODY_SIZE); addStyle(b, NOTIF_BODY_STYLE); addColor(b, ColorTarget.NOTIF_BODY)
        b.addView(createDivider(context, palette, 4))
        addSlider(b, NOTIF_META_SIZE); addStyle(b, NOTIF_META_STYLE); addColor(b, ColorTarget.NOTIF_META)
        b.addView(createDivider(context, palette, 4))
        addSlider(b, NOTIF_ACTION_SIZE); addStyle(b, NOTIF_ACTION_STYLE); addColor(b, ColorTarget.NOTIF_ACTION_TEXT)
        b.addView(createDivider(context, palette, 4))

        var updatingEmpty = false
        val emptyEdit = createStyledEditText(context, palette, "\"No Notifications\" Text (blank to hide)").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val resetEmptyBtn = createIconButton(
            context, palette, R.drawable.ic_reset, "Reset text", 28, 14, palette.onPrimaryContainer, palette.primaryContainer
        ) {
            onUpdateSettings { copy(emptyNotifsText = Def.DEFAULT_EMPTY_NOTIFS_TEXT) }
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = context.dp(8)
            visibility = View.GONE
        }
        emptyEdit.doAfterTextChanged { ed ->
            if (updatingEmpty) return@doAfterTextChanged
            val v = ed?.toString().orEmpty().take(60)
            if (v != latestSettings.emptyNotifsText) {
                onUpdateSettings { copy(emptyNotifsText = v) }
            }
        }
        b.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(4); bottomMargin = context.dp(4)
            }
            addView(emptyEdit)
            addView(resetEmptyBtn)
        })
        addSlider(b, NOTIF_EMPTY_SIZE); addStyle(b, NOTIF_EMPTY_STYLE); addColor(b, ColorTarget.EMPTY_NOTIFS)
        b.addView(createDivider(context, palette, 4))
        addSlider(b, NOTIF_MORE_SIZE); addStyle(b, NOTIF_MORE_STYLE); addColor(b, ColorTarget.MORE_NOTIFS)

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Icons & Media")
        NOTIF_ICON_SLIDERS.forEach { addSlider(b, it) }

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Card Padding")
        NOTIF_PADDING_SLIDERS.forEach { addSlider(b, it) }

        binders.add { s ->
            val mods = listOf(NOTIF_TITLE_SIZE, NOTIF_BODY_SIZE, NOTIF_META_SIZE, NOTIF_ACTION_SIZE, NOTIF_EMPTY_SIZE, NOTIF_MORE_SIZE).count { it.isModified(s) } +
                listOf(NOTIF_TITLE_STYLE, NOTIF_BODY_STYLE, NOTIF_META_STYLE, NOTIF_ACTION_STYLE, NOTIF_EMPTY_STYLE, NOTIF_MORE_STYLE).count { it.isModified(s) } +
                NOTIF_ICON_SLIDERS.count { it.isModified(s) } +
                NOTIF_PADDING_SLIDERS.count { it.isModified(s) } +
                listOf(ColorTarget.NOTIF_TITLE, ColorTarget.NOTIF_BODY, ColorTarget.NOTIF_META, ColorTarget.NOTIF_ACTION_TEXT, ColorTarget.EMPTY_NOTIFS, ColorTarget.MORE_NOTIFS).count { it.hasCustom(s) } +
                (if (s.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) 1 else 0)
            val sub = if (!s.showNotificationsSection) "Hidden from widget"
            else "Max ${s.maxVisibleNotifications} • Title ${s.notifTitleTextSp}sp • Icons ${s.notifAppIconSizeDp}dp"
            card.bindHeader(sub, mods)

            swFull.bind(s.showFullNotificationText)
            swOngoing.bind(s.hideOngoingNotifications)
            swActions.bind(s.showNotificationActions)
            actIconsWrap.visibility = if (s.showNotificationActions) View.VISIBLE else View.GONE
            swActIcons.bind(s.showNotificationActionIcons)
            swCustom.bind(s.showCustomContentViews)
            swSnooze.bind(s.showSnoozeButton)
            pillCells.forEach { (pos, tv) ->
                val sel = s.quickPillPosition == pos
                tv.setTextColor(if (sel) palette.onPrimary else palette.onSurfaceVariant)
                tv.typeface = if (sel) mediumTypeface() else Typeface.DEFAULT
                tv.background = roundedDrawable(context, if (sel) palette.primary else Color.TRANSPARENT, 9f)
            }
            snoozeStepper.bind(
                Def.formatSnoozeLabel(s.defaultSnoozeMinutes),
                s.defaultSnoozeMinutes > Def.MIN_SNOOZE_MINUTES,
                s.defaultSnoozeMinutes < Def.MAX_SNOOZE_MINUTES
            )
            maxNotifStepper.bind(
                "${s.maxVisibleNotifications}",
                s.maxVisibleNotifications > Def.MIN_NOTIF_COUNT,
                s.maxVisibleNotifications < Def.MAX_NOTIF_COUNT
            )
            swHideSelf.bind(s.hideSelfMessages)
            swMsgTime.bind(s.showMessageTimestamps)
            resetEmptyBtn.visibility = if (s.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) View.VISIBLE else View.GONE
            if (emptyEdit.text.toString() != s.emptyNotifsText && !emptyEdit.hasFocus()) {
                updatingEmpty = true
                emptyEdit.setText(s.emptyNotifsText)
                updatingEmpty = false
            }
        }
        return card.root
    }

    /* ------------------- 3. Weather & Calendar Section -------------------- */

    private fun buildWeatherCalendarSection(): View {
        val key = "wc"
        val card = AccordionCardHolder(
            context, palette, "Weather & Calendar", R.drawable.ic_weather,
            initiallyExpanded = expandedState[key] == true,
            onExpandedChanged = { expandedState[key] = it }
        )
        val b = card.body

        addSubHeader(b, "Weather", topMarginDp = 2)
        addSlider(b, WEATHER_TEMP_SIZE); addStyle(b, WEATHER_TEMP_STYLE); addColor(b, ColorTarget.WEATHER_TEMP)
        b.addView(createDivider(context, palette, 4))
        addSlider(b, WEATHER_INFO_SIZE); addStyle(b, WEATHER_LOC_STYLE); addStyle(b, WEATHER_INFO_STYLE); addColor(b, ColorTarget.WEATHER_INFO)
        b.addView(createDivider(context, palette, 4))
        addSlider(b, WEATHER_ICON_SIZE)

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Calendar")
        addSlider(b, CAL_DATE_SIZE); addStyle(b, CAL_DATE_STYLE); addColor(b, ColorTarget.CALENDAR_DATE)
        b.addView(createDivider(context, palette, 4))
        addSlider(b, CAL_EVENT_SIZE); addStyle(b, CAL_EVENT_STYLE); addStyle(b, CAL_TIME_STYLE); addColor(b, ColorTarget.CALENDAR_EVENT)
        b.addView(createDivider(context, palette, 4))
        addSlider(b, CAL_ICON_SIZE)

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Card Padding")
        WC_PADDING_SLIDERS.forEach { addSlider(b, it) }

        binders.add { s ->
            val mods = listOf(WEATHER_TEMP_SIZE, WEATHER_INFO_SIZE, WEATHER_ICON_SIZE, CAL_DATE_SIZE, CAL_EVENT_SIZE, CAL_ICON_SIZE).count { it.isModified(s) } +
                listOf(WEATHER_TEMP_STYLE, WEATHER_LOC_STYLE, WEATHER_INFO_STYLE, CAL_DATE_STYLE, CAL_EVENT_STYLE, CAL_TIME_STYLE).count { it.isModified(s) } +
                WC_PADDING_SLIDERS.count { it.isModified(s) } +
                listOf(ColorTarget.WEATHER_TEMP, ColorTarget.WEATHER_INFO, ColorTarget.CALENDAR_DATE, ColorTarget.CALENDAR_EVENT).count { it.hasCustom(s) }
            card.bindHeader("Temp ${s.weatherTempTextSp}sp • Events ${s.calendarEventTextSp}sp • Icons ${s.weatherIconSizeDp}dp", mods)
        }
        return card.root
    }

    /* --------------------- 4. Bottom Action Bar Section ------------------- */

    private fun buildBottomBarSection(): View {
        val key = "bb"
        val card = AccordionCardHolder(
            context, palette, "Bottom Action Bar", R.drawable.ic_widgets,
            initiallyExpanded = expandedState[key] == true,
            onExpandedChanged = { expandedState[key] = it }
        )
        val b = card.body

        val swShowBar = SwitchRowHolder(context, palette, "Show Bottom Action Bar", "Floating quick-action dock at the bottom") { onUpdateSettings { copy(showBottomBar = it) } }
        b.addView(swShowBar.root)

        val barDetails = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        barDetails.addView(createDivider(context, palette, 6))
        addSubHeader(barDetails, "Buttons")

        val swCount = SwitchRowHolder(context, palette, "Notification Count") { onUpdateSettings { copy(showBottomBarCount = it) } }
        val swClear = SwitchRowHolder(context, palette, "Clear All Button") { onUpdateSettings { copy(showBottomBarClearAll = it) } }
        val notifBtnsWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(swCount.root)
            addView(createDivider(context, palette, 2))
            addView(swClear.root)
            addView(createDivider(context, palette, 2))
        }
        val swHist = SwitchRowHolder(context, palette, "History Button") { onUpdateSettings { copy(showBottomBarHistory = it) } }
        val swSet = SwitchRowHolder(context, palette, "Settings Button") { onUpdateSettings { copy(showBottomBarSettings = it) } }
        val swRef = SwitchRowHolder(context, palette, "Refresh Button") { onUpdateSettings { copy(showBottomBarRefresh = it) } }
        barDetails.addView(notifBtnsWrap)
        barDetails.addView(swHist.root)
        barDetails.addView(createDivider(context, palette, 2))
        barDetails.addView(swSet.root)
        barDetails.addView(createDivider(context, palette, 2))
        barDetails.addView(swRef.root)

        barDetails.addView(createDivider(context, palette, 8))
        addSubHeader(barDetails, "Appearance, Size & Colors")
        addColor(barDetails, ColorTarget.BOTTOM_BAR_BG)
        addColor(barDetails, ColorTarget.BOTTOM_BAR_ICONS)
        addSlider(barDetails, BB_ICON_SIZE)
        addSlider(barDetails, BB_CORNER_RADIUS)
        addSlider(barDetails, BB_COUNT_SIZE)
        addStyle(barDetails, BB_COUNT_STYLE)
        addSlider(barDetails, BB_TOP_SPACING)
        addSlider(barDetails, BB_ICON_SPACING)
        b.addView(barDetails)

        binders.add { s ->
            val mods = listOf(BB_COUNT_SIZE, BB_ICON_SIZE, BB_CORNER_RADIUS, BB_TOP_SPACING, BB_ICON_SPACING).count { it.isModified(s) } +
                (if (BB_COUNT_STYLE.isModified(s)) 1 else 0) +
                (if (ColorTarget.BOTTOM_BAR_BG.hasCustom(s)) 1 else 0) +
                (if (ColorTarget.BOTTOM_BAR_ICONS.hasCustom(s)) 1 else 0)
            val activeItems = listOf(
                s.showNotificationsSection && s.showBottomBarCount,
                s.showNotificationsSection && s.showBottomBarClearAll,
                s.showBottomBarHistory,
                s.showBottomBarSettings,
                s.showBottomBarRefresh
            ).count { it }
            val rad = if (s.bottomBarCornerRadiusDp >= Def.MAX_CARD_CORNER_DP) "Pill" else "${s.bottomBarCornerRadiusDp}dp"
            val sub = if (!s.showBottomBar) "Disabled"
            else "$activeItems item${if (activeItems == 1) "" else "s"} • Icons ${s.bottomBarIconSizeDp}dp • $rad"
            card.bindHeader(sub, mods)

            swShowBar.bind(s.showBottomBar)
            barDetails.visibility = if (s.showBottomBar) View.VISIBLE else View.GONE
            notifBtnsWrap.visibility = if (s.showNotificationsSection) View.VISIBLE else View.GONE
            swCount.bind(s.showBottomBarCount)
            swClear.bind(s.showBottomBarClearAll)
            swHist.bind(s.showBottomBarHistory)
            swSet.bind(s.showBottomBarSettings)
            swRef.bind(s.showBottomBarRefresh)
        }
        return card.root
    }

    /* ---------------------- 5. Rules & History Section -------------------- */

    private fun buildRulesAndHistorySection(onOpenRules: (() -> Unit)?): View {
        val key = "rules_hist"
        val card = AccordionCardHolder(
            context, palette, "Rules & History", R.drawable.ic_rule,
            initiallyExpanded = expandedState[key] == true,
            onExpandedChanged = { expandedState[key] = it }
        )
        val b = card.body

        addSubHeader(b, "Notification Rules", topMarginDp = 2)
        val swRules = SwitchRowHolder(context, palette, "Enable Notification Rules", "") { onUpdateSettings { copy(notificationRulesEnabled = it) } }
        b.addView(swRules.root)
        if (onOpenRules != null) {
            b.addView(createTonalButton(context, palette, "Manage Notification Rules", R.drawable.ic_rule, onOpenRules).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = context.dp(6)
                }
            })
        }

        b.addView(createDivider(context, palette, 8))
        addSubHeader(b, "Notification History")
        val swHist = SwitchRowHolder(context, palette, "Record Notification History", "") { onUpdateSettings { copy(notificationHistoryEnabled = it) } }
        b.addView(swHist.root)
        val retStepper = StepperRowHolder(
            context, palette, "Retention limit", Def.formatRetentionDays(Def.DEFAULT_HISTORY_RETENTION_DAYS),
            onDec = { onUpdateSettings { copy(notificationHistoryRetentionDays = Def.stepRetentionDays(notificationHistoryRetentionDays, -1)) } },
            onInc = { onUpdateSettings { copy(notificationHistoryRetentionDays = Def.stepRetentionDays(notificationHistoryRetentionDays, +1)) } }
        )
        val retWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(createDivider(context, palette, 2))
            addView(retStepper.root)
        }
        b.addView(retWrap)

        binders.add { s ->
            val rulesPart = if (s.notificationRulesEnabled) "Rules On" else "Rules Paused"
            val histPart = if (s.notificationHistoryEnabled) "History ${Def.formatRetentionDays(s.notificationHistoryRetentionDays)}" else "History Off"
            card.bindHeader("$rulesPart • $histPart", 0)
            swRules.bind(
                s.notificationRulesEnabled,
                if (s.notificationRulesEnabled) "Active rules run on incoming notifications" else "All rules paused — notifications appear normally"
            )
            swHist.bind(
                s.notificationHistoryEnabled,
                if (s.notificationHistoryEnabled) "Keeping entries for ${Def.formatRetentionDays(s.notificationHistoryRetentionDays)}" else "Paused — new notifications won't be logged"
            )
            retWrap.visibility = if (s.notificationHistoryEnabled) View.VISIBLE else View.GONE
            retStepper.bind(
                Def.formatRetentionDays(s.notificationHistoryRetentionDays),
                s.notificationHistoryRetentionDays > Def.MIN_HISTORY_RETENTION_DAYS,
                s.notificationHistoryRetentionDays < Def.MAX_HISTORY_RETENTION_DAYS
            )
        }
        return card.root
    }

    /* ---------------------- 6. Backup & Reset Section --------------------- */

    private fun buildBackupAndResetSection(
        onExportBackup: (() -> Unit)?,
        onRestoreBackup: (() -> Unit)?
    ): View {
        val key = "backup"
        val hasBackup = onExportBackup != null && onRestoreBackup != null
        val card = AccordionCardHolder(
            context, palette,
            if (hasBackup) "Backup & Reset" else "Reset Defaults",
            if (hasBackup) R.drawable.ic_backup else R.drawable.ic_reset,
            initiallyExpanded = expandedState[key] == true,
            onExpandedChanged = { expandedState[key] = it }
        )
        val b = card.body

        if (onExportBackup != null && onRestoreBackup != null) {
            addSubHeader(b, "Backup & Restore", topMarginDp = 2)
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            row.addView(createPrimaryButton(context, palette, "Backup", R.drawable.ic_backup, radiusDp = 14f, onClick = onExportBackup).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = context.dp(5) }
            })
            row.addView(createOutlinedButton(context, palette, "Restore", R.drawable.ic_restore, radiusDp = 14f, onClick = onRestoreBackup).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dp(5) }
            })
            b.addView(row)
            b.addView(createDivider(context, palette, 8))
        }

        addSubHeader(b, "Reset Appearance", topMarginDp = 2)
        val chipTypo = ResetChipHolder(context, palette, ResetAction.TYPOGRAPHY) { confirmReset(ResetAction.TYPOGRAPHY) }
        val chipColor = ResetChipHolder(context, palette, ResetAction.COLORS) { confirmReset(ResetAction.COLORS) }
        val chipIcon = ResetChipHolder(context, palette, ResetAction.ICONS) { confirmReset(ResetAction.ICONS) }
        val chipSpace = ResetChipHolder(context, palette, ResetAction.SPACING) { confirmReset(ResetAction.SPACING) }

        b.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(chipTypo.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = context.dp(4) })
            addView(chipColor.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dp(4) })
        })
        b.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(8) }
            addView(chipIcon.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = context.dp(4) })
            addView(chipSpace.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dp(4) })
        })

        binders.add { s ->
            val typoMods = (if (s.widgetFontFamily != WidgetFontFamily.SANS_SERIF) 1 else 0) +
                (if (s.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) 1 else 0) +
                listOf(WEATHER_TEMP_SIZE, WEATHER_INFO_SIZE, CAL_DATE_SIZE, CAL_EVENT_SIZE, NOTIF_TITLE_SIZE, NOTIF_BODY_SIZE, NOTIF_META_SIZE, NOTIF_ACTION_SIZE, NOTIF_EMPTY_SIZE, NOTIF_MORE_SIZE, BB_COUNT_SIZE).count { it.isModified(s) } +
                listOf(WEATHER_TEMP_STYLE, WEATHER_LOC_STYLE, WEATHER_INFO_STYLE, CAL_DATE_STYLE, CAL_EVENT_STYLE, CAL_TIME_STYLE, NOTIF_TITLE_STYLE, NOTIF_BODY_STYLE, NOTIF_META_STYLE, NOTIF_ACTION_STYLE, NOTIF_EMPTY_STYLE, NOTIF_MORE_STYLE, BB_COUNT_STYLE).count { it.isModified(s) }
            val colorMods = ColorTarget.entries.count { it.hasCustom(s) }
            val iconMods = (listOf(WEATHER_ICON_SIZE, CAL_ICON_SIZE, BB_ICON_SIZE, BB_CORNER_RADIUS) + NOTIF_ICON_SLIDERS).count { it.isModified(s) }
            val spaceMods = (FRAME_SLIDERS.drop(4) + NOTIF_PADDING_SLIDERS + WC_PADDING_SLIDERS + listOf(BB_TOP_SPACING, BB_ICON_SPACING)).count { it.isModified(s) }
            val total = typoMods + colorMods + iconMods + spaceMods
            val sub = when {
                hasBackup && total > 0 -> "JSON backup • $total custom override${if (total == 1) "" else "s"}"
                hasBackup -> "Export or restore settings & rules as JSON"
                total > 0 -> "$total custom override${if (total == 1) "" else "s"} active"
                else -> "All appearance values at defaults"
            }
            card.bindHeader(sub, 0)
            chipTypo.bind(typoMods)
            chipColor.bind(colorMods)
            chipIcon.bind(iconMods)
            chipSpace.bind(spaceMods)
        }
        return card.root
    }
}
