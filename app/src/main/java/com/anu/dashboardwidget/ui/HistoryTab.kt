package com.anu.dashboardwidget.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.HistoryAppIconCache
import com.anu.dashboardwidget.data.HistoryIconResult
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.model.NotificationHistoryEntry
import com.anu.dashboardwidget.model.SnoozedNotificationEntry
import com.anu.dashboardwidget.widget.WidgetTextStyler
import java.util.Locale

private enum class HistoryFilter(val label: String) {
    ALL("All"), ACTIVE("Active"), DISMISSED("Dismissed"), SNOOZED("Snoozed")
}

internal class HistoryTabController(
    private val context: Context,
    private val palette: AppPalette,
    private val onCreateRuleFromEntry: (NotificationHistoryEntry) -> Unit,
    private val onDeleteEntry: (String) -> Unit,
    private val onClearAllHistory: () -> Unit,
    private val onRestoreSnoozed: (String) -> Unit,
    private val onShowToast: (String) -> Unit
) {
    private val is24h = DateFormat.is24HourFormat(context)
    private var entries: List<NotificationHistoryEntry> = emptyList()
    private var snoozed: List<SnoozedNotificationEntry> = emptyList()
    private var historyEnabled = true
    private var filter = HistoryFilter.ALL
    private var searchQuery = ""
    private var compactMode = false
    private val expandedIds = HashSet<String>()
    private var visibleHistory: List<NotificationHistoryEntry> = emptyList()
    private var visibleSnoozed: List<SnoozedNotificationEntry> = emptyList()

    private lateinit var headerTitleTv: TextView
    private lateinit var compactBtn: TextView
    private lateinit var clearAllBtn: TextView
    private lateinit var searchEdit: EditText
    private lateinit var clearSearchBtn: FrameLayout
    private val filterChips = LinkedHashMap<HistoryFilter, TextView>()
    private lateinit var emptyBox: LinearLayout
    private lateinit var emptyIcon: ImageView
    private lateinit var emptyText: TextView
    private lateinit var listView: ListView

    private val listAdapter = object : BaseAdapter() {
        override fun getCount() = if (filter == HistoryFilter.SNOOZED) visibleSnoozed.size else visibleHistory.size
        override fun getItem(pos: Int): Any = if (filter == HistoryFilter.SNOOZED) visibleSnoozed[pos] else visibleHistory[pos]
        override fun getItemId(pos: Int) = pos.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(pos: Int) = if (filter == HistoryFilter.SNOOZED) 1 else 0
        override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View =
            if (filter == HistoryFilter.SNOOZED) bindSnoozedRow(visibleSnoozed[pos], convertView) else bindHistoryRow(visibleHistory[pos], convertView)
    }

    init {
        HistoryAppIconCache.clearUninstalledEntries()
    }

    val root: LinearLayout = context.vBox(ViewGroup.LayoutParams(MATCH, MATCH)) {
        pad(16, 16, 16, 12)
        hBox {
            headerTitleTv = text("History (0)", sp = 16f, color = palette.onSurface, tf = mediumTypeface(), maxLines = 1, lp = context.llp(0, WRAP, 1f))
            compactBtn = add(createTextButton(context, palette, "Compact") {
                compactMode = !compactMode; expandedIds.clear()
                compactBtn.text = if (compactMode) "Full Text" else "Compact"
                refreshList()
            })
            clearAllBtn = add(createTextButton(context, palette, "Clear All", palette.error) { confirmClearAll() })
        }

        box(context.llp(top = 10)) {
            searchEdit = add(createStyledEditText(context, palette, "Search notifications, apps, OTPs…"), context.flp(MATCH, WRAP)) {
                pad(36, 10, 36, 10)
                doAfterTextChanged { ed ->
                    searchQuery = ed?.toString().orEmpty()
                    clearSearchBtn.visible = searchQuery.isNotEmpty()
                    refreshList()
                }
            }
            icon(R.drawable.ic_search, 18, palette.onSurfaceVariant, lp = context.flp(context.dp(18), context.dp(18), Gravity.START or Gravity.CENTER_VERTICAL, start = 12))
            clearSearchBtn = add(createIconButton(context, palette, R.drawable.ic_close, "Clear search", 34, 16, palette.onSurfaceVariant) { searchEdit.setText("") }, context.flp(context.dp(34), context.dp(34), Gravity.END or Gravity.CENTER_VERTICAL, end = 4)) {
                visible = false
            }
        }

        hScroll(context.llp(top = 10, bottom = 10)) {
            HistoryFilter.entries.forEach { f ->
                filterChips[f] = add(createFilterChip(context, palette, f.label, f == filter) {
                    filter = f
                    if (f == HistoryFilter.SNOOZED) NotificationSnoozeStore.pruneExpired(context)
                    refreshList()
                }, context.llp(WRAP, WRAP, end = 6))
            }
        }

        emptyBox = vBox(context.llp(MATCH, 0, 1f)) {
            gravity = Gravity.CENTER
            emptyIcon = icon(R.drawable.ic_history, 36, withAlpha(palette.onSurfaceVariant, 0.7f))
            emptyText = text("No notifications recorded yet", sp = 14f, color = palette.onSurfaceVariant, lp = context.llp(WRAP, WRAP, top = 8))
        }

        listView = add(ListView(context), context.llp(MATCH, 0, 1f)) {
            divider = null; dividerHeight = context.dp(8); isVerticalScrollBarEnabled = false
            clipToPadding = false; pad(bottom = 16); adapter = listAdapter
        }
    }

    fun bind(newEntries: List<NotificationHistoryEntry>, newSnoozed: List<SnoozedNotificationEntry>, enabled: Boolean) {
        entries = newEntries; snoozed = newSnoozed; historyEnabled = enabled
        refreshList()
    }

    private fun refreshList() {
        headerTitleTv.text = if (historyEnabled) "History (${entries.size})" else "History (Paused)"
        clearAllBtn.visible = entries.isNotEmpty() && filter != HistoryFilter.SNOOZED

        val now = System.currentTimeMillis()
        val activeSnoozed = snoozed.filter { it.wakeAtMillis > now }
        filterChips.forEach { (f, tv) ->
            tv.text = if (f == HistoryFilter.SNOOZED && activeSnoozed.isNotEmpty()) "${f.label} (${activeSnoozed.size})" else f.label
            applyFilterChipStyle(tv, palette, filter == f)
        }

        val q = searchQuery.trim()
        if (filter == HistoryFilter.SNOOZED) {
            visibleSnoozed = if (q.isEmpty()) activeSnoozed else activeSnoozed.filter { it.appName.contains(q, true) || it.title.contains(q, true) || it.text.contains(q, true) }
            val empty = visibleSnoozed.isEmpty()
            emptyBox.visible = empty; listView.visible = !empty
            if (empty) {
                emptyIcon.setImageResource(R.drawable.ic_snooze)
                emptyText.text = if (activeSnoozed.isEmpty()) "No snoozed notifications" else "No matching snoozed entries"
            }
        } else {
            visibleHistory = entries.filter { e ->
                val modeOk = when (filter) {
                    HistoryFilter.ALL -> true; HistoryFilter.ACTIVE -> !e.dismissed; HistoryFilter.DISMISSED -> e.dismissed; HistoryFilter.SNOOZED -> false
                }
                modeOk && (q.isEmpty() || e.appName.contains(q, true) || e.title.contains(q, true) || e.text.contains(q, true))
            }
            val empty = visibleHistory.isEmpty()
            emptyBox.visible = empty; listView.visible = !empty
            if (empty) {
                emptyIcon.setImageResource(R.drawable.ic_history)
                emptyText.text = if (entries.isEmpty()) "No notifications recorded yet" else "No matching entries"
            }
        }
        listAdapter.notifyDataSetChanged()
    }

    private fun ViewGroup.createAppIconSlot(sizeDp: Int, endMarginDp: Int, letterSp: Float): FrameLayout =
        box(context.llp(context.dp(sizeDp), context.dp(sizeDp), end = endMarginDp)) {
            add(ImageView(context), context.flp(MATCH, MATCH)) {
                scaleType = ImageView.ScaleType.FIT_CENTER
                visible = false
            }
            text("", sp = letterSp, tf = Typeface.DEFAULT_BOLD, gravity = Gravity.CENTER, lp = context.flp(MATCH, MATCH)) {
                includeFontPadding = false
                visible = false
            }
        }

    private fun bindAppIcon(
        slot: FrameLayout,
        metaTv: TextView,
        packageName: String,
        appName: String,
        suffixText: String
    ) {
        val bindTag = "$packageName|$suffixText"
        slot.tag = bindTag
        val cached = HistoryAppIconCache.getMemoryCached(packageName)
        if (cached != null) {
            applyIconResult(slot, metaTv, appName, suffixText, cached)
            return
        }
        applyFallbackMonogram(slot, appName, isUninstalled = false)
        metaTv.text = "$appName • $suffixText"
        HistoryAppIconCache.loadAsync(context, packageName) { result ->
            if (slot.tag == bindTag) {
                applyIconResult(slot, metaTv, appName, suffixText, result)
            }
        }
    }

    private fun applyIconResult(
        slot: FrameLayout,
        metaTv: TextView,
        appName: String,
        suffixText: String,
        result: HistoryIconResult
    ) {
        val img = slot.getChildAt(0) as ImageView
        val badge = slot.getChildAt(1) as TextView
        val bmp = result.bitmap
        if (bmp != null && !bmp.isRecycled) {
            img.setImageBitmap(bmp)
            img.alpha = if (result.isUninstalled) 0.72f else 1f
            img.visible = true
            badge.visible = false
        } else {
            applyFallbackMonogram(slot, appName, result.isUninstalled)
        }
        metaTv.text = if (result.isUninstalled) {
            "$appName (Uninstalled) • $suffixText"
        } else {
            "$appName • $suffixText"
        }
    }

    private fun applyFallbackMonogram(slot: FrameLayout, appName: String, isUninstalled: Boolean) {
        val img = slot.getChildAt(0) as ImageView
        val badge = slot.getChildAt(1) as TextView
        img.visible = false
        img.setImageDrawable(null)
        val tint = if (isUninstalled) {
            palette.onSurfaceVariant
        } else {
            WidgetTextStyler.senderColorForName(appName.ifBlank { "?" }, !palette.isDark)
        }
        val initial = appName.firstOrNull { it.isLetterOrDigit() }?.uppercase(Locale.ROOT) ?: "?"
        badge.text = initial
        badge.setTextColor(tint)
        badge.background = circleDrawable(context, withAlpha(tint, 0.22f), withAlpha(tint, 0.45f), 0.75f)
        badge.visible = true
    }

    private fun bindSnoozedRow(s: SnoozedNotificationEntry, convertView: View?): View {
        val isExp = !compactMode || s.key in expandedIds
        val card = (convertView as? LinearLayout) ?: context.hBox {
            pad(12); background = roundedDrawable(context, palette.surface, 12f, withAlpha(palette.outline, 0.5f), 1f)
            createAppIconSlot(sizeDp = 28, endMarginDp = 10, letterSp = 12f)
            vBox(context.llp(0, WRAP, 1f, end = 10)) {
                text("", sp = 11.5f, color = palette.primary, maxLines = 1)
                text("", sp = 14f, color = palette.onSurface, tf = mediumTypeface(), maxLines = 2)
                text("", sp = 12.5f, color = palette.onSurfaceVariant, maxLines = 3)
            }
            add(createOutlinedButton(context, palette, "Restore") {})
        }
        val iconSlot = card.getChildAt(0) as FrameLayout
        val col = card.getChildAt(1) as LinearLayout
        val metaTv = col.getChildAt(0) as TextView
        bindAppIcon(iconSlot, metaTv, s.packageName, s.appName.ifBlank { s.packageName }, "wakes ${CalendarRepository.formatLocalTime(s.wakeAtMillis, is24h)}")
        (col.getChildAt(1) as TextView).apply { text = s.title; maxLines = if (isExp) Int.MAX_VALUE else 2 }
        (col.getChildAt(2) as TextView).apply { visible = s.text.isNotBlank(); text = s.text; maxLines = if (isExp) Int.MAX_VALUE else 3 }
        card.getChildAt(2).setOnClickListener { onRestoreSnoozed(s.key) }
        card.setOnClickListener(if (compactMode) View.OnClickListener { if (!expandedIds.remove(s.key)) expandedIds.add(s.key); listAdapter.notifyDataSetChanged() } else null)
        card.isClickable = compactMode
        return card
    }

    private fun bindHistoryRow(entry: NotificationHistoryEntry, convertView: View?): View {
        val isExp = !compactMode || entry.id in expandedIds
        val otp = NotificationRuleEngine.extractOtpCode(entry.title, entry.text)
        val card = (convertView as? LinearLayout) ?: context.vBox {
            pad(12, 12, 12, 8); background = roundedDrawable(context, palette.surface, 12f, withAlpha(palette.outline, 0.5f), 1f)
            hBox {
                createAppIconSlot(sizeDp = 22, endMarginDp = 8, letterSp = 10f)
                text("", sp = 11.5f, color = palette.onSurfaceVariant, maxLines = 1, lp = context.llp(0, WRAP, 1f, end = 8))
                text("", sp = 11.5f)
            }
            text("", sp = 14f, color = palette.onSurface, tf = mediumTypeface(), maxLines = 2, lp = context.llp(top = 4))
            text("", sp = 12.5f, color = palette.onSurfaceVariant, maxLines = 3, lp = context.llp(top = 2))
            text("", sp = 11.5f, color = palette.primary, lp = context.llp(top = 4))
            hBox(Gravity.END or Gravity.CENTER_VERTICAL, context.llp(top = 4)) {
                add(createTextButton(context, palette, "Copy OTP") {})
                add(createIconButton(context, palette, R.drawable.ic_copy, "Copy", 32, 16) {})
                add(createIconButton(context, palette, R.drawable.ic_rule, "Create Rule", 32, 16) {})
                add(createIconButton(context, palette, R.drawable.ic_delete, "Delete", 32, 16, palette.error) {})
            }
        }
        val topRow = card.getChildAt(0) as LinearLayout
        val iconSlot = topRow.getChildAt(0) as FrameLayout
        val appTimeTv = topRow.getChildAt(1) as TextView
        bindAppIcon(iconSlot, appTimeTv, entry.packageName, entry.appName.ifBlank { entry.packageName }, CalendarRepository.formatLocalTime(entry.postTime, is24h))
        (topRow.getChildAt(2) as TextView).apply { text = if (entry.dismissed) "Dismissed" else "Active"; setTextColor(if (entry.dismissed) palette.onSurfaceVariant else palette.primary) }
        (card.getChildAt(1) as TextView).apply { visible = entry.title.isNotBlank(); text = entry.title; maxLines = if (isExp) Int.MAX_VALUE else 2 }
        (card.getChildAt(2) as TextView).apply { visible = entry.text.isNotBlank(); text = entry.text; maxLines = if (isExp) Int.MAX_VALUE else 3 }
        (card.getChildAt(3) as TextView).apply { visible = !entry.matchedRuleName.isNullOrBlank(); text = "Rule: ${entry.matchedRuleName} (${entry.matchedRuleActions.orEmpty()})" }

        val actRow = card.getChildAt(4) as LinearLayout
        (actRow.getChildAt(0) as TextView).apply {
            visible = otp != null
            if (otp != null) {
                text = "Copy $otp"
                setOnClickListener { runQuietly { context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("OTP", otp)); onShowToast("Copied OTP $otp") } }
            }
        }
        actRow.getChildAt(1).setOnClickListener { runQuietly { context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Notification", "${entry.title}\n${entry.text}".trim())); onShowToast("Copied text") } }
        actRow.getChildAt(2).setOnClickListener { onCreateRuleFromEntry(entry) }
        actRow.getChildAt(3).setOnClickListener { onDeleteEntry(entry.id) }
        card.setOnClickListener(if (compactMode) View.OnClickListener { if (!expandedIds.remove(entry.id)) expandedIds.add(entry.id); listAdapter.notifyDataSetChanged() } else null)
        card.isClickable = compactMode
        return card
    }

    private fun confirmClearAll() {
        val msg = TextView(context).apply { text = "This will permanently remove all ${entries.size} recorded notification entries."; textSize = 14f; setTextColor(palette.onSurfaceVariant) }
        showThemedDialog(context, palette, "Clear notification history?", bodyView = msg, scrollable = false, positiveText = "Clear All", positiveDestructive = true, onPositive = { dlg ->
            onClearAllHistory(); dlg.dismiss()
        })
    }
}
