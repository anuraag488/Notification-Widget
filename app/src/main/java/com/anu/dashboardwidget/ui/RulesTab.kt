package com.anu.dashboardwidget.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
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
    private var renderedRules: List<NotificationRule>? = null
    private var renderedRulesEnabled: Boolean? = null

    private lateinit var emptyBox: LinearLayout
    private lateinit var listScroll: ScrollView
    private lateinit var listContainer: LinearLayout
    private lateinit var pausedBanner: TextView
    private lateinit var fab: FrameLayout

    val root: FrameLayout = context.box(ViewGroup.LayoutParams(MATCH, MATCH)) {
        emptyBox = vBox(context.flp(MATCH, MATCH)) {
            gravity = Gravity.CENTER; pad(32)
            icon(R.drawable.ic_rule, 44, palette.primary)
            text("No notification rules yet", sp = 16f, color = palette.onSurface, tf = mediumTypeface(), gravity = Gravity.CENTER, lp = context.llp(WRAP, WRAP, top = 10))
            text("Hide noisy apps from the widget, pin VIP chats, highlight alerts, copy OTPs, or auto-snooze/dismiss notifications.", sp = 12.5f, color = palette.onSurfaceVariant, gravity = Gravity.CENTER, lp = context.llp(top = 6, bottom = 16))
            hBox(Gravity.CENTER, context.llp(WRAP, WRAP)) {
                add(createPrimaryButton(context, palette, "Create Rule", R.drawable.ic_add) {
                    openEditor(NotificationRule(id = UUID.randomUUID().toString(), name = ""))
                }, context.llp(WRAP, WRAP, end = 10))
                add(createOutlinedButton(context, palette, "Hide App") {
                    openEditor(NotificationRule(id = UUID.randomUUID().toString(), name = "Hide Apps", actionHideFromWidget = true))
                })
            }
        }

        pausedBanner = TextView(context).apply {
            text = "Notification rules are paused — enable them in Widget → Rules & History."
            textSize = 12.5f; setTextColor(palette.onSurfaceVariant)
            pad(12, 10); background = roundedDrawable(context, palette.surfaceHigh, 12f)
            layoutParams = context.llp(bottom = 10); visible = false
        }

        listScroll = add(ScrollView(context), context.flp(MATCH, MATCH)) {
            listContainer = vBox { pad(16, 16, 16, 88) }
        }

        fab = box(context.flp(context.dp(56), context.dp(56), Gravity.BOTTOM or Gravity.END, end = 20, bottom = 20)) {
            background = rippleOver(withAlpha(palette.onPrimary, 0.25f), roundedDrawable(context, palette.primary, 16f))
            elevation = context.dpF(6f); contentDescription = "Add Rule"
            isClickable = true; isFocusable = true
            icon(R.drawable.ic_add, 24, palette.onPrimary, lp = context.flp(context.dp(24), context.dp(24), Gravity.CENTER))
            setOnClickListener { openEditor(NotificationRule(id = UUID.randomUUID().toString(), name = "")) }
        }
    }

    fun bind(rules: List<NotificationRule>, rulesEnabled: Boolean, apps: List<InstalledAppEntry>, activeNotifs: List<ActiveNotificationItem>) {
        installedApps = apps; activeNotifications = activeNotifs
        if (renderedRules == rules && renderedRulesEnabled == rulesEnabled) return
        renderedRules = rules; renderedRulesEnabled = rulesEnabled
        val hasRules = rules.isNotEmpty()
        emptyBox.visible = !hasRules; listScroll.visible = hasRules; fab.visible = hasRules
        if (!hasRules) return

        listContainer.removeAllViews()
        pausedBanner.visible = !rulesEnabled
        if (!rulesEnabled) listContainer.addView(pausedBanner)

        rules.forEachIndexed { idx, rule ->
            listContainer.hBox(lp = context.llp(top = if (idx > 0) 10 else 0)) {
                pad(12)
                background = rippleOver(withAlpha(palette.primary, 0.12f), roundedDrawable(context, palette.surface, 14f, withAlpha(palette.outline, 0.5f), 1f))
                isClickable = true; isFocusable = true
                setOnClickListener { openEditor(rule) }

                vBox(context.llp(0, WRAP, 1f, end = 8)) {
                    alpha = if (rulesEnabled && rule.enabled) 1f else 0.5f
                    hBox {
                        if (rule.actionHighlight) {
                            add(View(context), context.llp(context.dp(8), context.dp(8), end = 6)) {
                                background = circleDrawable(context, rule.highlightColorArgb)
                            }
                        }
                        text(rule.name, sp = 14.5f, color = palette.onSurface, tf = mediumTypeface(), maxLines = 1)
                    }
                    val scopeDesc = buildList {
                        if (rule.effectiveAppLabels.isNotEmpty()) add(rule.effectiveAppLabels.take(2).joinToString(", "))
                        if (rule.categoryFilter != NotificationCategoryFilter.ANY) add(rule.categoryFilter.label)
                        if (rule.titlePattern.isNotBlank()) add("Title: ${rule.titlePattern}")
                        if (rule.textPattern.isNotBlank()) add("Text: ${rule.textPattern}")
                        if (rule.timeWindowEnabled) add("${DashboardDefaults.formatMinuteOfDay(rule.startMinuteOfDay)}–${DashboardDefaults.formatMinuteOfDay(rule.endMinuteOfDay)}")
                    }.joinToString(" • ").ifEmpty { "All notifications" }
                    text(scopeDesc, sp = 12f, color = palette.onSurfaceVariant, maxLines = 1, lp = context.llp(top = 2))
                    text(rule.actionSummary(), sp = 11.5f, color = palette.primary, maxLines = 1, lp = context.llp(top = 2))
                }
                add(Switch(context)) {
                    isChecked = rule.enabled; themeSwitch(this, palette)
                    setOnCheckedChangeListener { _, on -> onToggleRule(rule.id, on) }
                }
                add(createIconButton(context, palette, R.drawable.ic_delete, "Delete", 36, 19, palette.error) { onDeleteRule(rule.id) })
            }
        }
    }

    fun openEditor(initial: NotificationRule) {
        showRuleEditorDialog(context, palette, initial, installedApps, activeNotifications, onSaveRule)
    }
}

private fun isValidRegexOrNotNeeded(mode: NotificationTextMatchMode, pattern: String): Boolean {
    if (mode != NotificationTextMatchMode.REGEX) return true
    val t = pattern.trim()
    return t.isEmpty() || runCatching { Regex(t, RegexOption.IGNORE_CASE) }.isSuccess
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
    lateinit var refreshState: () -> Unit
    var saveBtnRef: LinearLayout? = null

    lateinit var appsSummaryTv: TextView
    lateinit var titleModeChips: Map<NotificationTextMatchMode, TextView>
    lateinit var titlePatEdit: android.widget.EditText
    lateinit var titleErrTv: TextView
    lateinit var textModeChips: Map<NotificationTextMatchMode, TextView>
    lateinit var textPatEdit: android.widget.EditText
    lateinit var textErrTv: TextView
    lateinit var flagChips: Map<NotificationFlagFilter, TextView>
    lateinit var catChips: Map<NotificationCategoryFilter, TextView>
    lateinit var swTime: SwitchRowHolder
    lateinit var startStepper: StepperRowHolder
    lateinit var endStepper: StepperRowHolder
    lateinit var timeBox: LinearLayout
    lateinit var swHide: SwitchRowHolder
    lateinit var swForce: SwitchRowHolder
    lateinit var swPin: SwitchRowHolder
    lateinit var swHighlight: SwitchRowHolder
    lateinit var highlightRow: LinearLayout
    val highlightDots = LinkedHashMap<Int, View>()
    lateinit var swOtp: SwitchRowHolder
    lateinit var swTap: SwitchRowHolder
    lateinit var tapQueryEdit: android.widget.EditText
    lateinit var swSnooze: SwitchRowHolder
    lateinit var snoozeStepper: StepperRowHolder
    lateinit var swDismiss: SwitchRowHolder
    lateinit var swSkipHist: SwitchRowHolder
    lateinit var liveMatchTv: TextView

    fun LinearLayout.label(t: String) = text(t, sp = 12.5f, color = palette.primary, tf = mediumTypeface(), lp = context.llp(top = 10, bottom = 4))

    fun <T> LinearLayout.chips(items: List<T>, labelOf: (T) -> String, onSelect: (T) -> Unit): Map<T, TextView> {
        val map = LinkedHashMap<T, TextView>()
        hScroll {
            items.forEach { item ->
                map[item] = add(createFilterChip(context, palette, labelOf(item), false) { onSelect(item); refreshState() }, context.llp(WRAP, WRAP, end = 6))
            }
        }
        return map
    }

    val body = context.vBox {
        add(createStyledEditText(context, palette, "Rule name (e.g. Auto-copy Bank OTPs)", draft.name)) {
            doAfterTextChanged { draft = draft.copy(name = it?.toString().orEmpty()) }
        }
        hBox(lp = context.llp(top = 10)) {
            appsSummaryTv = text("", sp = 12.5f, color = palette.onSurface, maxLines = 2, lp = context.llp(0, WRAP, 1f, end = 8))
            add(createOutlinedButton(context, palette, "Pick Apps") {
                showMultiAppPickerDialog(context, palette, draft, installedApps, activeNotifications) { pkgs, labels ->
                    draft = draft.copy(packageNames = pkgs, appLabels = labels); refreshState()
                }
            })
        }

        label("Title match")
        titleModeChips = chips(NotificationTextMatchMode.entries, { it.label }) { draft = draft.copy(titleMatchMode = it) }
        titlePatEdit = add(createStyledEditText(context, palette, "Title pattern", draft.titlePattern), context.llp(top = 6)) {
            doAfterTextChanged { draft = draft.copy(titlePattern = it?.toString().orEmpty()); refreshState() }
        }
        titleErrTv = text("Invalid regular expression", sp = 11.5f, color = palette.error) { visible = false }

        label("Body match")
        textModeChips = chips(NotificationTextMatchMode.entries, { it.label }) { draft = draft.copy(textMatchMode = it) }
        textPatEdit = add(createStyledEditText(context, palette, "Body pattern", draft.textPattern), context.llp(top = 6)) {
            doAfterTextChanged { draft = draft.copy(textPattern = it?.toString().orEmpty()); refreshState() }
        }
        textErrTv = text("Invalid regular expression", sp = 11.5f, color = palette.error) { visible = false }

        label("Notification type")
        flagChips = chips(NotificationFlagFilter.entries, { it.label }) { draft = draft.copy(flagFilter = it) }

        label("Category")
        catChips = chips(NotificationCategoryFilter.entries, { it.label }) { draft = draft.copy(categoryFilter = it) }

        swTime = SwitchRowHolder(context, palette, "Restrict to time window", initialChecked = draft.timeWindowEnabled) {
            draft = draft.copy(timeWindowEnabled = it); refreshState()
        }
        startStepper = StepperRowHolder(context, palette, "Start time", DashboardDefaults.formatMinuteOfDay(draft.startMinuteOfDay),
            { draft = draft.copy(startMinuteOfDay = (draft.startMinuteOfDay - 30 + 1440) % 1440); refreshState() },
            { draft = draft.copy(startMinuteOfDay = (draft.startMinuteOfDay + 30) % 1440); refreshState() })
        endStepper = StepperRowHolder(context, palette, "End time", DashboardDefaults.formatMinuteOfDay(draft.endMinuteOfDay),
            { draft = draft.copy(endMinuteOfDay = (draft.endMinuteOfDay - 30 + 1440) % 1440); refreshState() },
            { draft = draft.copy(endMinuteOfDay = (draft.endMinuteOfDay + 30) % 1440); refreshState() })
        add(swTime.root, context.llp(top = 6))
        timeBox = vBox { addView(startStepper.root); addView(endStepper.root) }

        divider(palette, 8); label("Actions")

        swHide = SwitchRowHolder(context, palette, "Hide from widget", "Exclude matching apps or alerts from the widget (keeps them in status bar & History)", draft.actionHideFromWidget) { on ->
            draft = draft.copy(actionHideFromWidget = on, actionIncludeInWidget = if (on) false else draft.actionIncludeInWidget, actionPinToTop = if (on) false else draft.actionPinToTop, actionHighlight = if (on) false else draft.actionHighlight)
            refreshState()
        }
        swForce = SwitchRowHolder(context, palette, "Force show (even if ongoing)", initialChecked = draft.actionIncludeInWidget) { on ->
            draft = draft.copy(actionIncludeInWidget = on, actionHideFromWidget = if (on) false else draft.actionHideFromWidget); refreshState()
        }
        swPin = SwitchRowHolder(context, palette, "Pin to top of widget", initialChecked = draft.actionPinToTop) { on ->
            draft = draft.copy(actionPinToTop = on, actionHideFromWidget = if (on) false else draft.actionHideFromWidget); refreshState()
        }
        swHighlight = SwitchRowHolder(context, palette, "Highlight with accent border", initialChecked = draft.actionHighlight) { on ->
            draft = draft.copy(actionHighlight = on, actionHideFromWidget = if (on) false else draft.actionHideFromWidget); refreshState()
        }
        swOtp = SwitchRowHolder(context, palette, "Auto-copy OTP to clipboard", initialChecked = draft.actionAutoCopyOtp) { draft = draft.copy(actionAutoCopyOtp = it); refreshState() }
        swTap = SwitchRowHolder(context, palette, "Auto-tap action button", initialChecked = draft.actionAutoTap) { draft = draft.copy(actionAutoTap = it); refreshState() }
        swSnooze = SwitchRowHolder(context, palette, "Auto-snooze", initialChecked = draft.actionSnooze) { on ->
            draft = draft.copy(actionSnooze = on, actionAutoDismiss = if (on) false else draft.actionAutoDismiss); refreshState()
        }
        snoozeStepper = StepperRowHolder(context, palette, "Snooze duration", DashboardDefaults.formatSnoozeLabel(draft.snoozeDurationMinutes),
            { draft = draft.copy(snoozeDurationMinutes = (draft.snoozeDurationMinutes - 5).coerceAtLeast(DashboardDefaults.MIN_SNOOZE_MINUTES)); refreshState() },
            { draft = draft.copy(snoozeDurationMinutes = (draft.snoozeDurationMinutes + 5).coerceAtMost(DashboardDefaults.MAX_SNOOZE_MINUTES)); refreshState() })
        swDismiss = SwitchRowHolder(context, palette, "Auto-dismiss", initialChecked = draft.actionAutoDismiss) { on ->
            draft = draft.copy(actionAutoDismiss = on, actionSnooze = if (on) false else draft.actionSnooze); refreshState()
        }
        swSkipHist = SwitchRowHolder(context, palette, "Exclude from History", initialChecked = draft.actionSkipHistory) { draft = draft.copy(actionSkipHistory = it); refreshState() }

        addView(swHide.root); addView(swForce.root); addView(swPin.root); addView(swHighlight.root)
        highlightRow = hBox {
            pad(0, 4)
            DashboardDefaults.HIGHLIGHT_PRESET_COLORS.forEach { c ->
                highlightDots[c] = add(View(context), context.llp(context.dp(28), context.dp(28), end = 10)) {
                    setOnClickListener { draft = draft.copy(highlightColorArgb = c); refreshState() }
                }
            }
        }
        addView(swOtp.root); addView(swTap.root)
        tapQueryEdit = add(createStyledEditText(context, palette, "Button label contains (e.g. Mark as read)", draft.autoTapActionQuery), context.llp(top = 4, bottom = 4)) {
            doAfterTextChanged { draft = draft.copy(autoTapActionQuery = it?.toString().orEmpty()); refreshState() }
        }
        addView(swSnooze.root); addView(snoozeStepper.root); addView(swDismiss.root); addView(swSkipHist.root)
        liveMatchTv = text("", sp = 12f, color = palette.primary, tf = mediumTypeface(), lp = context.llp(top = 8))
    }

    refreshState = {
        val labels = draft.effectiveAppLabels
        appsSummaryTv.text = if (labels.isEmpty()) "Apps: Any app" else "Apps: ${labels.take(2).joinToString(", ")}${if (labels.size > 2) " +${labels.size - 2}" else ""}"
        titleModeChips.forEach { (m, tv) -> applyFilterChipStyle(tv, palette, draft.titleMatchMode == m) }
        textModeChips.forEach { (m, tv) -> applyFilterChipStyle(tv, palette, draft.textMatchMode == m) }
        flagChips.forEach { (f, tv) -> applyFilterChipStyle(tv, palette, draft.flagFilter == f) }
        catChips.forEach { (c, tv) -> applyFilterChipStyle(tv, palette, draft.categoryFilter == c) }

        val titleValid = isValidRegexOrNotNeeded(draft.titleMatchMode, draft.titlePattern)
        val textValid = isValidRegexOrNotNeeded(draft.textMatchMode, draft.textPattern)
        titlePatEdit.visible = draft.titleMatchMode != NotificationTextMatchMode.IGNORE; titleErrTv.visible = !titleValid
        textPatEdit.visible = draft.textMatchMode != NotificationTextMatchMode.IGNORE; textErrTv.visible = !textValid

        swTime.bind(draft.timeWindowEnabled); timeBox.visible = draft.timeWindowEnabled
        startStepper.bind(DashboardDefaults.formatMinuteOfDay(draft.startMinuteOfDay))
        endStepper.bind(DashboardDefaults.formatMinuteOfDay(draft.endMinuteOfDay))

        swHide.bind(draft.actionHideFromWidget); swForce.bind(draft.actionIncludeInWidget)
        swPin.bind(draft.actionPinToTop); swHighlight.bind(draft.actionHighlight)
        highlightRow.visible = draft.actionHighlight
        highlightDots.forEach { (col, dot) ->
            val sel = draft.highlightColorArgb == col
            val sz = context.dp(if (sel) 30 else 24)
            dot.layoutParams = context.llp(sz, sz, end = 10)
            dot.background = circleDrawable(context, col, palette.onSurface, if (sel) 2f else 1f)
        }
        swOtp.bind(draft.actionAutoCopyOtp); swTap.bind(draft.actionAutoTap)
        tapQueryEdit.visible = draft.actionAutoTap
        swSnooze.bind(draft.actionSnooze); snoozeStepper.root.visible = draft.actionSnooze
        snoozeStepper.bind(DashboardDefaults.formatSnoozeLabel(draft.snoozeDurationMinutes), draft.snoozeDurationMinutes > DashboardDefaults.MIN_SNOOZE_MINUTES, draft.snoozeDurationMinutes < DashboardDefaults.MAX_SNOOZE_MINUTES)
        swDismiss.bind(draft.actionAutoDismiss); swSkipHist.bind(draft.actionSkipHistory)

        val probe = draft.copy(enabled = true)
        val matches = activeNotifications.count {
            NotificationRuleEngine.matches(probe, it.packageName, it.title, it.text, it.isOngoing, it.isMedia, it.category)
        }
        liveMatchTv.text = "Live test: matches $matches of ${activeNotifications.size} active notification${if (activeNotifications.size == 1) "" else "s"}"
        val canSave = draft.hasAnyAction && titleValid && textValid
        saveBtnRef?.isEnabled = canSave; saveBtnRef?.alpha = if (canSave) 1f else 0.4f
    }

    val handle = showThemedDialog(context, palette, if (initial.name.isBlank()) "Create Notification Rule" else "Edit Rule", bodyView = body, scrollable = true, positiveText = "Save", onPositive = { dlg ->
        if (draft.hasAnyAction && isValidRegexOrNotNeeded(draft.titleMatchMode, draft.titlePattern) && isValidRegexOrNotNeeded(draft.textMatchMode, draft.textPattern)) {
            onSave(draft.copy(name = draft.name.trim().ifBlank { "Notification Rule" }))
            dlg.dismiss()
        }
    })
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
    val byPkg = LinkedHashMap<String, String>(installedApps.size + 16).apply {
        installedApps.forEach { put(it.packageName, it.label) }
        activeNotifications.forEach { n -> if (n.packageName.isNotBlank()) putIfAbsent(n.packageName, n.appName.ifBlank { n.packageName }) }
        draft.effectivePackageNames.forEachIndexed { i, pkg -> putIfAbsent(pkg, draft.appLabels.getOrNull(i)?.takeIf { it.isNotBlank() } ?: pkg) }
    }
    val initialSel = draft.effectivePackageNames.toSet()
    val selectedPkgs = LinkedHashSet(initialSel)
    val merged = byPkg.entries.map { InstalledAppEntry(it.key, it.value) }
        .sortedWith(compareByDescending<InstalledAppEntry> { it.packageName in initialSel }.thenBy { it.label.lowercase() })
    var filtered = merged
    var applyBtnRef: LinearLayout? = null
    lateinit var emptyTv: TextView

    val adapter = object : BaseAdapter() {
        override fun getCount() = filtered.size
        override fun getItem(pos: Int) = filtered[pos]
        override fun getItemId(pos: Int) = pos.toLong()
        override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View {
            val app = filtered[pos]
            val row = (convertView as? LinearLayout) ?: context.hBox {
                pad(4, 5)
                add(CheckBox(context)) { isClickable = false; isFocusable = false; themeCheckBox(this, palette) }
                vBox(context.llp(0, WRAP, 1f, start = 8)) {
                    text("", sp = 14f, color = palette.onSurface, maxLines = 1)
                    text("", sp = 11.5f, color = palette.onSurfaceVariant, maxLines = 1)
                }
            }
            val cb = row.getChildAt(0) as CheckBox
            val col = row.getChildAt(1) as LinearLayout
            cb.isChecked = app.packageName in selectedPkgs
            (col.getChildAt(0) as TextView).text = app.label
            val pkgTv = col.getChildAt(1) as TextView
            pkgTv.visible = !app.label.equals(app.packageName, ignoreCase = true)
            pkgTv.text = app.packageName
            row.setOnClickListener {
                if (!selectedPkgs.remove(app.packageName)) selectedPkgs.add(app.packageName)
                cb.isChecked = app.packageName in selectedPkgs
                (applyBtnRef?.getChildAt(0) as? TextView)?.text = "Apply (${selectedPkgs.size})"
            }
            return row
        }
    }

    val body = context.vBox(context.llp(MATCH, context.dp(390))) {
        val search = add(createStyledEditText(context, palette, "Search apps or packages"))
        emptyTv = text(if (installedApps.isEmpty()) "Loading installed apps…" else "No matching apps", sp = 13f, color = palette.onSurfaceVariant, gravity = Gravity.CENTER) {
            pad(0, 24); visible = filtered.isEmpty()
        }
        add(ListView(context), context.llp(MATCH, 0, 1f, top = 8)) {
            divider = null; dividerHeight = 0; this.adapter = adapter
        }
        search.doAfterTextChanged { ed ->
            val q = ed?.toString()?.trim().orEmpty()
            filtered = if (q.isEmpty()) merged else merged.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
            emptyTv.visible = filtered.isEmpty()
            adapter.notifyDataSetChanged()
        }
    }

    applyBtnRef = showThemedDialog(
        context, palette, "Select Apps", bodyView = body, scrollable = false,
        positiveText = "Apply (${selectedPkgs.size})",
        onPositive = { dlg ->
            val sorted = selectedPkgs.sorted()
            onApply(sorted, sorted.map { byPkg[it] ?: it }); dlg.dismiss()
        },
        negativeText = "Any App",
        onNegative = { dlg -> onApply(emptyList(), emptyList()); dlg.dismiss() }
    ).positiveButton
}
