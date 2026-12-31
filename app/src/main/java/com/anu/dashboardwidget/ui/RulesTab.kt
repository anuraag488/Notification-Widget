package com.anu.dashboardwidget.ui

import android.content.Context
import android.content.res.ColorStateList
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.DashboardDefaults
import com.anu.dashboardwidget.model.InstalledAppEntry
import com.anu.dashboardwidget.model.NotificationCategoryFilter
import com.anu.dashboardwidget.model.NotificationFlagFilter
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.NotificationTextMatchMode
import java.util.UUID

internal class RulesTabController(
    private val context: Context,
    private val palette: AppPalette,
    private val onSaveRule: (NotificationRule) -> Unit,
    private val onToggleRule: (String, Boolean) -> Unit,
    private val onDeleteRule: (String) -> Unit
) {
    private var installedApps: List<InstalledAppEntry> = emptyList()
    private var activeNotifications: List<ActiveNotificationItem> = emptyList()

    private val emptyBox: LinearLayout
    private val listScroll: ScrollView
    private val listContainer: LinearLayout
    private val pausedBanner: TextView
    private val fab: FrameLayout

    val root: FrameLayout = FrameLayout(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    init {
        emptyBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(context.dp(32), context.dp(32), context.dp(32), context.dp(32))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_rule)
                imageTintList = ColorStateList.valueOf(palette.primary)
                layoutParams = LinearLayout.LayoutParams(context.dp(44), context.dp(44))
            })
            addView(TextView(context).apply {
                text = "No notification rules yet"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(palette.onSurface)
                typeface = mediumTypeface()
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = context.dp(10) }
            })
            addView(TextView(context).apply {
                text = "Hide noisy apps from the widget, pin VIP chats, highlight alerts, copy OTPs, or auto-snooze/dismiss notifications."
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.onSurfaceVariant)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = context.dp(6); bottomMargin = context.dp(16) }
            })
            val btnRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            btnRow.addView(createPrimaryButton(context, palette, "Create Rule", R.drawable.ic_add) {
                openEditor(NotificationRule(id = UUID.randomUUID().toString(), name = ""))
            }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = context.dp(10)
                }
            })
            btnRow.addView(createOutlinedButton(context, palette, "Hide App") {
                openEditor(
                    NotificationRule(
                        id = UUID.randomUUID().toString(),
                        name = "Hide Apps",
                        actionHideFromWidget = true
                    )
                )
            })
            addView(btnRow)
        }

        pausedBanner = TextView(context).apply {
            text = "Notification rules are paused — enable them in Widget → Rules & History."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.onSurfaceVariant)
            setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
            background = roundedDrawable(context, palette.surfaceHigh, 12f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = context.dp(10) }
            visibility = View.GONE
        }

        listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16), context.dp(16), context.dp(16), context.dp(88))
        }
        listScroll = ScrollView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(listContainer)
        }

        fab = FrameLayout(context).apply {
            val sz = context.dp(56)
            layoutParams = FrameLayout.LayoutParams(sz, sz, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = context.dp(20)
                bottomMargin = context.dp(20)
            }
            background = rippleOver(
                withAlpha(palette.onPrimary, 0.25f),
                roundedDrawable(context, palette.primary, 16f)
            )
            elevation = context.dpF(6f)
            contentDescription = "Add Rule"
            isClickable = true
            isFocusable = true
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_add)
                imageTintList = ColorStateList.valueOf(palette.onPrimary)
                layoutParams = FrameLayout.LayoutParams(context.dp(24), context.dp(24), Gravity.CENTER)
            })
            setOnClickListener {
                openEditor(NotificationRule(id = UUID.randomUUID().toString(), name = ""))
            }
        }

        root.addView(emptyBox)
        root.addView(listScroll)
        root.addView(fab)
    }

    fun bind(
        rules: List<NotificationRule>,
        rulesEnabled: Boolean,
        apps: List<InstalledAppEntry>,
        activeNotifs: List<ActiveNotificationItem>
    ) {
        installedApps = apps
        activeNotifications = activeNotifs

        if (rules.isEmpty()) {
            emptyBox.visibility = View.VISIBLE
            listScroll.visibility = View.GONE
            fab.visibility = View.GONE
            return
        }

        emptyBox.visibility = View.GONE
        listScroll.visibility = View.VISIBLE
        fab.visibility = View.VISIBLE

        listContainer.removeAllViews()
        pausedBanner.visibility = if (!rulesEnabled) View.VISIBLE else View.GONE
        if (!rulesEnabled) {
            listContainer.addView(pausedBanner)
        }

        rules.forEachIndexed { idx, rule ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
                background = rippleOver(
                    withAlpha(palette.primary, 0.12f),
                    roundedDrawable(context, palette.surface, 14f, withAlpha(palette.outline, 0.5f), 1f)
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (idx > 0) topMargin = context.dp(10) }
                isClickable = true
                isFocusable = true
                setOnClickListener { openEditor(rule) }
            }

            val infoCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                alpha = if (rulesEnabled && rule.enabled) 1f else 0.5f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = context.dp(8)
                }
            }

            val titleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            if (rule.actionHighlight) {
                titleRow.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(context.dp(8), context.dp(8)).apply {
                        marginEnd = context.dp(6)
                    }
                    background = circleDrawable(context, rule.highlightColorArgb)
                })
            }
            titleRow.addView(TextView(context).apply {
                text = rule.name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTextColor(palette.onSurface)
                typeface = mediumTypeface()
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            infoCol.addView(titleRow)

            val scopeDesc = buildList {
                if (rule.effectiveAppLabels.isNotEmpty()) add(rule.effectiveAppLabels.take(2).joinToString(", "))
                if (rule.categoryFilter != NotificationCategoryFilter.ANY) add(rule.categoryFilter.label)
                if (rule.titlePattern.isNotBlank()) add("Title: ${rule.titlePattern}")
                if (rule.textPattern.isNotBlank()) add("Text: ${rule.textPattern}")
                if (rule.timeWindowEnabled) {
                    add("${DashboardDefaults.formatMinuteOfDay(rule.startMinuteOfDay)}–${DashboardDefaults.formatMinuteOfDay(rule.endMinuteOfDay)}")
                }
            }.joinToString(" • ").ifEmpty { "All notifications" }

            infoCol.addView(TextView(context).apply {
                text = scopeDesc
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.onSurfaceVariant)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = context.dp(2)
                }
            })
            infoCol.addView(TextView(context).apply {
                text = rule.actionSummary()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(palette.primary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = context.dp(2)
                }
            })

            val sw = Switch(context).apply {
                isChecked = rule.enabled
                themeSwitch(this, palette)
                setOnCheckedChangeListener { _, isChecked -> onToggleRule(rule.id, isChecked) }
            }
            val delBtn = createIconButton(
                context, palette, R.drawable.ic_delete, "Delete", 36, 19, palette.error
            ) { onDeleteRule(rule.id) }

            row.addView(infoCol)
            row.addView(sw)
            row.addView(delBtn)
            listContainer.addView(row)
        }
    }

    fun openEditor(initial: NotificationRule) {
        showRuleEditorDialog(
            context = context,
            palette = palette,
            initial = initial,
            installedApps = installedApps,
            activeNotifications = activeNotifications,
            onSave = onSaveRule
        )
    }
}

private fun isValidRegexOrNotNeeded(mode: NotificationTextMatchMode, pattern: String): Boolean {
    if (mode != NotificationTextMatchMode.REGEX) return true
    val trimmed = pattern.trim()
    if (trimmed.isEmpty()) return true
    return runCatching { Regex(trimmed, RegexOption.IGNORE_CASE) }.isSuccess
}

private fun showRuleEditorDialog(
    context: Context,
    palette: AppPalette,
    initial: NotificationRule,
    installedApps: List<InstalledAppEntry>,
    activeNotifications: List<ActiveNotificationItem>,
    onSave: (NotificationRule) -> Unit
) {
    var draft = initial
    val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    lateinit var refreshState: () -> Unit
    var saveBtnRef: LinearLayout? = null

    val nameEdit = createStyledEditText(context, palette, "Rule name (e.g. Auto-copy Bank OTPs)", draft.name)
    nameEdit.doAfterTextChanged {
        draft = draft.copy(name = it?.toString().orEmpty())
    }
    body.addView(nameEdit)

    val appsSummaryTv = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        setTextColor(palette.onSurface)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = context.dp(8)
        }
    }
    val pickAppsBtn = createOutlinedButton(context, palette, "Pick Apps") {
        showMultiAppPickerDialog(context, palette, draft, installedApps, activeNotifications) { pkgs, labels ->
            draft = draft.copy(packageNames = pkgs, appLabels = labels)
            refreshState()
        }
    }
    body.addView(LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(10)
        }
        addView(appsSummaryTv)
        addView(pickAppsBtn)
    })

    fun addLabel(text: String) {
        body.addView(TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.primary)
            typeface = mediumTypeface()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(10); bottomMargin = context.dp(4)
            }
        })
    }

    fun <T> addChipRow(items: List<T>, labelOf: (T) -> String, onSelect: (T) -> Unit): Map<T, TextView> {
        val map = LinkedHashMap<T, TextView>()
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEach { item ->
            val chip = createFilterChip(context, palette, labelOf(item), false) {
                onSelect(item)
                refreshState()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = context.dp(6)
                }
            }
            map[item] = chip
            row.addView(chip)
        }
        body.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        })
        return map
    }

    addLabel("Title match")
    val titleModeChips = addChipRow(NotificationTextMatchMode.entries, { it.label }) {
        draft = draft.copy(titleMatchMode = it)
    }
    val titlePatEdit = createStyledEditText(context, palette, "Title pattern", draft.titlePattern).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(6)
        }
    }
    val titleErrTv = TextView(context).apply {
        text = "Invalid regular expression"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setTextColor(palette.error)
        visibility = View.GONE
    }
    titlePatEdit.doAfterTextChanged {
        draft = draft.copy(titlePattern = it?.toString().orEmpty())
        refreshState()
    }
    body.addView(titlePatEdit)
    body.addView(titleErrTv)

    addLabel("Body match")
    val textModeChips = addChipRow(NotificationTextMatchMode.entries, { it.label }) {
        draft = draft.copy(textMatchMode = it)
    }
    val textPatEdit = createStyledEditText(context, palette, "Body pattern", draft.textPattern).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(6)
        }
    }
    val textErrTv = TextView(context).apply {
        text = "Invalid regular expression"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setTextColor(palette.error)
        visibility = View.GONE
    }
    textPatEdit.doAfterTextChanged {
        draft = draft.copy(textPattern = it?.toString().orEmpty())
        refreshState()
    }
    body.addView(textPatEdit)
    body.addView(textErrTv)

    addLabel("Notification type")
    val flagChips = addChipRow(NotificationFlagFilter.entries, { it.label }) {
        draft = draft.copy(flagFilter = it)
    }

    addLabel("Category")
    val catChips = addChipRow(NotificationCategoryFilter.entries, { it.label }) {
        draft = draft.copy(categoryFilter = it)
    }

    val swTime = SwitchRowHolder(context, palette, "Restrict to time window", initialChecked = draft.timeWindowEnabled) { on ->
        draft = draft.copy(timeWindowEnabled = on)
        refreshState()
    }
    val startStepper = StepperRowHolder(
        context, palette, "Start time", DashboardDefaults.formatMinuteOfDay(draft.startMinuteOfDay),
        onDec = { draft = draft.copy(startMinuteOfDay = (draft.startMinuteOfDay - 30 + 1440) % 1440); refreshState() },
        onInc = { draft = draft.copy(startMinuteOfDay = (draft.startMinuteOfDay + 30) % 1440); refreshState() }
    )
    val endStepper = StepperRowHolder(
        context, palette, "End time", DashboardDefaults.formatMinuteOfDay(draft.endMinuteOfDay),
        onDec = { draft = draft.copy(endMinuteOfDay = (draft.endMinuteOfDay - 30 + 1440) % 1440); refreshState() },
        onInc = { draft = draft.copy(endMinuteOfDay = (draft.endMinuteOfDay + 30) % 1440); refreshState() }
    )
    val timeBox = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(startStepper.root)
        addView(endStepper.root)
    }
    body.addView(swTime.root.apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) }
    })
    body.addView(timeBox)

    body.addView(createDivider(context, palette, 8))
    addLabel("Actions")

    val swHide = SwitchRowHolder(
        context, palette, "Hide from widget",
        "Exclude matching apps or alerts from the widget (keeps them in status bar & History)",
        draft.actionHideFromWidget
    ) { on ->
        draft = draft.copy(
            actionHideFromWidget = on,
            actionIncludeInWidget = if (on) false else draft.actionIncludeInWidget,
            actionPinToTop = if (on) false else draft.actionPinToTop,
            actionHighlight = if (on) false else draft.actionHighlight
        )
        refreshState()
    }
    val swForce = SwitchRowHolder(context, palette, "Force show (even if ongoing)", initialChecked = draft.actionIncludeInWidget) { on ->
        draft = draft.copy(
            actionIncludeInWidget = on,
            actionHideFromWidget = if (on) false else draft.actionHideFromWidget
        )
        refreshState()
    }
    val swPin = SwitchRowHolder(context, palette, "Pin to top of widget", initialChecked = draft.actionPinToTop) { on ->
        draft = draft.copy(
            actionPinToTop = on,
            actionHideFromWidget = if (on) false else draft.actionHideFromWidget
        )
        refreshState()
    }
    val swHighlight = SwitchRowHolder(context, palette, "Highlight with accent border", initialChecked = draft.actionHighlight) { on ->
        draft = draft.copy(
            actionHighlight = on,
            actionHideFromWidget = if (on) false else draft.actionHideFromWidget
        )
        refreshState()
    }
    val highlightDots = LinkedHashMap<Int, View>()
    val highlightRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, context.dp(4), 0, context.dp(4))
    }
    DashboardDefaults.HIGHLIGHT_PRESET_COLORS.forEach { c ->
        val dot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(28), context.dp(28)).apply { marginEnd = context.dp(10) }
            setOnClickListener {
                draft = draft.copy(highlightColorArgb = c)
                refreshState()
            }
        }
        highlightDots[c] = dot
        highlightRow.addView(dot)
    }

    val swOtp = SwitchRowHolder(context, palette, "Auto-copy OTP to clipboard", initialChecked = draft.actionAutoCopyOtp) { on ->
        draft = draft.copy(actionAutoCopyOtp = on)
        refreshState()
    }
    val swTap = SwitchRowHolder(context, palette, "Auto-tap action button", initialChecked = draft.actionAutoTap) { on ->
        draft = draft.copy(actionAutoTap = on)
        refreshState()
    }
    val tapQueryEdit = createStyledEditText(context, palette, "Button label contains (e.g. Mark as read)", draft.autoTapActionQuery).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(4); bottomMargin = context.dp(4)
        }
    }
    tapQueryEdit.doAfterTextChanged {
        draft = draft.copy(autoTapActionQuery = it?.toString().orEmpty())
        refreshState()
    }
    val swSnooze = SwitchRowHolder(context, palette, "Auto-snooze", initialChecked = draft.actionSnooze) { on ->
        draft = draft.copy(actionSnooze = on, actionAutoDismiss = if (on) false else draft.actionAutoDismiss)
        refreshState()
    }
    val snoozeStepper = StepperRowHolder(
        context, palette, "Snooze duration", DashboardDefaults.formatSnoozeLabel(draft.snoozeDurationMinutes),
        onDec = { draft = draft.copy(snoozeDurationMinutes = (draft.snoozeDurationMinutes - 5).coerceAtLeast(DashboardDefaults.MIN_SNOOZE_MINUTES)); refreshState() },
        onInc = { draft = draft.copy(snoozeDurationMinutes = (draft.snoozeDurationMinutes + 5).coerceAtMost(DashboardDefaults.MAX_SNOOZE_MINUTES)); refreshState() }
    )
    val swDismiss = SwitchRowHolder(context, palette, "Auto-dismiss", initialChecked = draft.actionAutoDismiss) { on ->
        draft = draft.copy(actionAutoDismiss = on, actionSnooze = if (on) false else draft.actionSnooze)
        refreshState()
    }
    val swSkipHist = SwitchRowHolder(context, palette, "Exclude from History", initialChecked = draft.actionSkipHistory) { on ->
        draft = draft.copy(actionSkipHistory = on)
        refreshState()
    }
    val liveMatchTv = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(palette.primary)
        typeface = mediumTypeface()
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(8)
        }
    }

    body.addView(swHide.root)
    body.addView(swForce.root)
    body.addView(swPin.root)
    body.addView(swHighlight.root)
    body.addView(highlightRow)
    body.addView(swOtp.root)
    body.addView(swTap.root)
    body.addView(tapQueryEdit)
    body.addView(swSnooze.root)
    body.addView(snoozeStepper.root)
    body.addView(swDismiss.root)
    body.addView(swSkipHist.root)
    body.addView(liveMatchTv)

    refreshState = {
        val labels = draft.effectiveAppLabels
        appsSummaryTv.text = if (labels.isEmpty()) "Apps: Any app"
        else "Apps: ${labels.take(2).joinToString(", ")}${if (labels.size > 2) " +${labels.size - 2}" else ""}"

        titleModeChips.forEach { (m, tv) -> applyFilterChipStyle(tv, palette, draft.titleMatchMode == m) }
        textModeChips.forEach { (m, tv) -> applyFilterChipStyle(tv, palette, draft.textMatchMode == m) }
        flagChips.forEach { (f, tv) -> applyFilterChipStyle(tv, palette, draft.flagFilter == f) }
        catChips.forEach { (c, tv) -> applyFilterChipStyle(tv, palette, draft.categoryFilter == c) }

        val titleValid = isValidRegexOrNotNeeded(draft.titleMatchMode, draft.titlePattern)
        val textValid = isValidRegexOrNotNeeded(draft.textMatchMode, draft.textPattern)
        titlePatEdit.visibility = if (draft.titleMatchMode != NotificationTextMatchMode.IGNORE) View.VISIBLE else View.GONE
        titleErrTv.visibility = if (!titleValid) View.VISIBLE else View.GONE
        textPatEdit.visibility = if (draft.textMatchMode != NotificationTextMatchMode.IGNORE) View.VISIBLE else View.GONE
        textErrTv.visibility = if (!textValid) View.VISIBLE else View.GONE

        swTime.bind(draft.timeWindowEnabled)
        timeBox.visibility = if (draft.timeWindowEnabled) View.VISIBLE else View.GONE
        startStepper.bind(DashboardDefaults.formatMinuteOfDay(draft.startMinuteOfDay))
        endStepper.bind(DashboardDefaults.formatMinuteOfDay(draft.endMinuteOfDay))

        swHide.bind(draft.actionHideFromWidget)
        swForce.bind(draft.actionIncludeInWidget)
        swPin.bind(draft.actionPinToTop)
        swHighlight.bind(draft.actionHighlight)
        highlightRow.visibility = if (draft.actionHighlight) View.VISIBLE else View.GONE
        highlightDots.forEach { (col, dot) ->
            val sel = draft.highlightColorArgb == col
            val sz = context.dp(if (sel) 30 else 24)
            dot.layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = context.dp(10) }
            dot.background = circleDrawable(context, col, palette.onSurface, if (sel) 2f else 1f)
        }

        swOtp.bind(draft.actionAutoCopyOtp)
        swTap.bind(draft.actionAutoTap)
        tapQueryEdit.visibility = if (draft.actionAutoTap) View.VISIBLE else View.GONE
        swSnooze.bind(draft.actionSnooze)
        snoozeStepper.root.visibility = if (draft.actionSnooze) View.VISIBLE else View.GONE
        snoozeStepper.bind(
            DashboardDefaults.formatSnoozeLabel(draft.snoozeDurationMinutes),
            draft.snoozeDurationMinutes > DashboardDefaults.MIN_SNOOZE_MINUTES,
            draft.snoozeDurationMinutes < DashboardDefaults.MAX_SNOOZE_MINUTES
        )
        swDismiss.bind(draft.actionAutoDismiss)
        swSkipHist.bind(draft.actionSkipHistory)

        val probe = draft.copy(enabled = true)
        val matches = activeNotifications.count {
            NotificationRuleEngine.matches(
                rule = probe,
                packageName = it.packageName,
                title = it.title,
                text = it.text,
                isOngoing = it.isOngoing,
                isMedia = it.isMedia,
                category = it.category
            )
        }
        liveMatchTv.text = "Live test: matches $matches of ${activeNotifications.size} active notification${if (activeNotifications.size == 1) "" else "s"}"

        val canSave = draft.hasAnyAction && titleValid && textValid
        saveBtnRef?.isEnabled = canSave
        saveBtnRef?.alpha = if (canSave) 1f else 0.4f
    }

    val handle = showThemedDialog(
        context = context,
        palette = palette,
        title = if (initial.name.isBlank()) "Create Notification Rule" else "Edit Rule",
        bodyView = body,
        scrollable = true,
        positiveText = "Save",
        onPositive = { dlg ->
            if (draft.hasAnyAction &&
                isValidRegexOrNotNeeded(draft.titleMatchMode, draft.titlePattern) &&
                isValidRegexOrNotNeeded(draft.textMatchMode, draft.textPattern)
            ) {
                onSave(draft.copy(name = draft.name.trim().ifBlank { "Notification Rule" }))
                dlg.dismiss()
            }
        }
    )
    saveBtnRef = handle.positiveButton
    refreshState()
}

private fun showMultiAppPickerDialog(
    context: Context,
    palette: AppPalette,
    draft: NotificationRule,
    installedApps: List<InstalledAppEntry>,
    activeNotifications: List<ActiveNotificationItem>,
    onApply: (List<String>, List<String>) -> Unit
) {
    val byPkg = LinkedHashMap<String, String>(installedApps.size + 16)
    installedApps.forEach { byPkg[it.packageName] = it.label }
    activeNotifications.forEach { n ->
        if (n.packageName.isNotBlank() && !byPkg.containsKey(n.packageName)) {
            byPkg[n.packageName] = n.appName.ifBlank { n.packageName }
        }
    }
    draft.effectivePackageNames.forEachIndexed { idx, pkg ->
        if (!byPkg.containsKey(pkg)) {
            byPkg[pkg] = draft.appLabels.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: pkg
        }
    }
    val initialSel = draft.effectivePackageNames.toSet()
    val selectedPkgs = LinkedHashSet(initialSel)
    val merged = byPkg.entries
        .map { InstalledAppEntry(it.key, it.value) }
        .sortedWith(
            compareByDescending<InstalledAppEntry> { it.packageName in initialSel }
                .thenBy { it.label.lowercase() }
        )
    var filtered = merged
    var applyBtnRef: LinearLayout? = null

    fun updateApplyLabel() {
        (applyBtnRef?.getChildAt(0) as? TextView)?.text = "Apply (${selectedPkgs.size})"
    }

    val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(390))
    }
    val searchEdit = createStyledEditText(context, palette, "Search apps or packages")
    body.addView(searchEdit)

    val emptyTv = TextView(context).apply {
        text = if (installedApps.isEmpty()) "Loading installed apps…" else "No matching apps"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(palette.onSurfaceVariant)
        gravity = Gravity.CENTER
        setPadding(0, context.dp(24), 0, context.dp(24))
        visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }
    body.addView(emptyTv)

    val adapter = object : BaseAdapter() {
        override fun getCount(): Int = filtered.size
        override fun getItem(position: Int): InstalledAppEntry = filtered[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val app = filtered[position]
            val row = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(4), context.dp(5), context.dp(4), context.dp(5))
                val cb = CheckBox(context).apply {
                    isClickable = false
                    isFocusable = false
                    themeCheckBox(this, palette)
                }
                val col = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = context.dp(8)
                    }
                    addView(TextView(context).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        setTextColor(palette.onSurface)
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
                addView(cb)
                addView(col)
            }
            val cb = row.getChildAt(0) as CheckBox
            val col = row.getChildAt(1) as LinearLayout
            val lblTv = col.getChildAt(0) as TextView
            val pkgTv = col.getChildAt(1) as TextView

            val isChecked = app.packageName in selectedPkgs
            cb.isChecked = isChecked
            lblTv.text = app.label
            if (!app.label.equals(app.packageName, ignoreCase = true)) {
                pkgTv.text = app.packageName
                pkgTv.visibility = View.VISIBLE
            } else {
                pkgTv.visibility = View.GONE
            }
            row.setOnClickListener {
                if (!selectedPkgs.remove(app.packageName)) selectedPkgs.add(app.packageName)
                cb.isChecked = app.packageName in selectedPkgs
                updateApplyLabel()
            }
            return row
        }
    }

    val listView = ListView(context).apply {
        divider = null
        dividerHeight = 0
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = context.dp(8)
        }
        this.adapter = adapter
    }
    body.addView(listView)

    searchEdit.doAfterTextChanged { ed ->
        val q = ed?.toString()?.trim().orEmpty()
        filtered = if (q.isEmpty()) merged
        else merged.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
        emptyTv.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
    }

    val handle = showThemedDialog(
        context = context,
        palette = palette,
        title = "Select Apps",
        bodyView = body,
        scrollable = false,
        positiveText = "Apply (${selectedPkgs.size})",
        onPositive = { dlg ->
            val sortedPkgs = selectedPkgs.sorted()
            onApply(sortedPkgs, sortedPkgs.map { byPkg[it] ?: it })
            dlg.dismiss()
        },
        negativeText = "Any App",
        onNegative = { dlg ->
            onApply(emptyList(), emptyList())
            dlg.dismiss()
        }
    )
    applyBtnRef = handle.positiveButton
}
