package com.anu.dashboardwidget.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.CalendarRepository
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.model.NotificationHistoryEntry
import com.anu.dashboardwidget.model.SnoozedNotificationEntry

private enum class HistoryFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    DISMISSED("Dismissed"),
    SNOOZED("Snoozed")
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

    private val headerTitleTv: TextView
    private val compactBtn: TextView
    private val clearAllBtn: TextView
    private val searchEdit: EditText
    private val clearSearchBtn: FrameLayout
    private val filterChips = LinkedHashMap<HistoryFilter, TextView>()
    private val emptyBox: LinearLayout
    private val emptyIcon: ImageView
    private val emptyText: TextView
    private val listView: ListView
    private val listAdapter: BaseAdapter

    val root: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(16), context.dp(16), context.dp(16), context.dp(12))
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    init {
        headerTitleTv = TextView(context).apply {
            text = "History (0)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(palette.onSurface)
            typeface = mediumTypeface()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        compactBtn = createTextButton(context, palette, "Compact") {
            compactMode = !compactMode
            expandedIds.clear()
            compactBtn.text = if (compactMode) "Full Text" else "Compact"
            refreshList()
        }
        clearAllBtn = createTextButton(context, palette, "Clear All", palette.error) {
            confirmClearAll()
        }
        root.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(headerTitleTv)
            addView(compactBtn)
            addView(clearAllBtn)
        })

        searchEdit = createStyledEditText(context, palette, "Search notifications, apps, OTPs…").apply {
            setPadding(context.dp(36), context.dp(10), context.dp(36), context.dp(10))
        }
        clearSearchBtn = createIconButton(
            context, palette, R.drawable.ic_close, "Clear search", 34, 16, palette.onSurfaceVariant
        ) {
            searchEdit.setText("")
        }.apply {
            layoutParams = FrameLayout.LayoutParams(context.dp(34), context.dp(34), Gravity.END or Gravity.CENTER_VERTICAL).apply {
                marginEnd = context.dp(4)
            }
            visibility = View.GONE
        }
        searchEdit.doAfterTextChanged { ed ->
            searchQuery = ed?.toString().orEmpty()
            clearSearchBtn.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
            refreshList()
        }
        val searchFrame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(10) }
            addView(searchEdit, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_search)
                imageTintList = ColorStateList.valueOf(palette.onSurfaceVariant)
                layoutParams = FrameLayout.LayoutParams(context.dp(18), context.dp(18), Gravity.START or Gravity.CENTER_VERTICAL).apply {
                    marginStart = context.dp(12)
                }
            })
            addView(clearSearchBtn)
        }
        root.addView(searchFrame)

        val chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        HistoryFilter.entries.forEach { f ->
            val chip = createFilterChip(context, palette, f.label, f == filter) {
                filter = f
                if (f == HistoryFilter.SNOOZED) {
                    NotificationSnoozeStore.pruneExpired(context)
                }
                refreshList()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = context.dp(6)
                }
            }
            filterChips[f] = chip
            chipRow.addView(chip)
        }
        root.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(10); bottomMargin = context.dp(10) }
            addView(chipRow)
        })

        emptyIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_history)
            imageTintList = ColorStateList.valueOf(withAlpha(palette.onSurfaceVariant, 0.7f))
            layoutParams = LinearLayout.LayoutParams(context.dp(36), context.dp(36))
        }
        emptyText = TextView(context).apply {
            text = "No notifications recorded yet"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(8)
            }
        }
        emptyBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(emptyIcon)
            addView(emptyText)
        }
        root.addView(emptyBox)

        listAdapter = object : BaseAdapter() {
            override fun getCount(): Int =
                if (filter == HistoryFilter.SNOOZED) visibleSnoozed.size else visibleHistory.size

            override fun getItem(position: Int): Any =
                if (filter == HistoryFilter.SNOOZED) visibleSnoozed[position] else visibleHistory[position]

            override fun getItemId(position: Int): Long = position.toLong()

            override fun getViewTypeCount(): Int = 2

            override fun getItemViewType(position: Int): Int =
                if (filter == HistoryFilter.SNOOZED) 1 else 0

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                if (filter == HistoryFilter.SNOOZED) {
                    bindSnoozedRow(visibleSnoozed[position], convertView)
                } else {
                    bindHistoryRow(visibleHistory[position], convertView)
                }
        }
        listView = ListView(context).apply {
            divider = null
            dividerHeight = context.dp(8)
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, 0, 0, context.dp(16))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            adapter = listAdapter
        }
        root.addView(listView)
    }

    fun bind(
        newEntries: List<NotificationHistoryEntry>,
        newSnoozed: List<SnoozedNotificationEntry>,
        enabled: Boolean
    ) {
        entries = newEntries
        snoozed = newSnoozed
        historyEnabled = enabled
        refreshList()
    }

    private fun refreshList() {
        headerTitleTv.text = if (historyEnabled) "History (${entries.size})" else "History (Paused)"
        clearAllBtn.visibility = if (entries.isNotEmpty() && filter != HistoryFilter.SNOOZED) View.VISIBLE else View.GONE

        val now = System.currentTimeMillis()
        val activeSnoozed = snoozed.filter { it.wakeAtMillis > now }
        filterChips.forEach { (f, tv) ->
            tv.text = if (f == HistoryFilter.SNOOZED && activeSnoozed.isNotEmpty()) "${f.label} (${activeSnoozed.size})" else f.label
            applyFilterChipStyle(tv, palette, filter == f)
        }

        val q = searchQuery.trim()
        if (filter == HistoryFilter.SNOOZED) {
            visibleSnoozed = if (q.isEmpty()) activeSnoozed else activeSnoozed.filter { s ->
                s.appName.contains(q, true) || s.title.contains(q, true) || s.text.contains(q, true)
            }
            if (visibleSnoozed.isEmpty()) {
                emptyBox.visibility = View.VISIBLE
                listView.visibility = View.GONE
                emptyIcon.setImageResource(R.drawable.ic_snooze)
                emptyText.text = if (activeSnoozed.isEmpty()) "No snoozed notifications" else "No matching snoozed entries"
            } else {
                emptyBox.visibility = View.GONE
                listView.visibility = View.VISIBLE
            }
        } else {
            visibleHistory = entries.filter { e ->
                val modeOk = when (filter) {
                    HistoryFilter.ALL -> true
                    HistoryFilter.ACTIVE -> !e.dismissed
                    HistoryFilter.DISMISSED -> e.dismissed
                    HistoryFilter.SNOOZED -> false
                }
                val queryOk = q.isEmpty() ||
                    e.appName.contains(q, true) ||
                    e.title.contains(q, true) ||
                    e.text.contains(q, true)
                modeOk && queryOk
            }
            if (visibleHistory.isEmpty()) {
                emptyBox.visibility = View.VISIBLE
                listView.visibility = View.GONE
                emptyIcon.setImageResource(R.drawable.ic_history)
                emptyText.text = if (entries.isEmpty()) "No notifications recorded yet" else "No matching entries"
            } else {
                emptyBox.visibility = View.GONE
                listView.visibility = View.VISIBLE
            }
        }
        listAdapter.notifyDataSetChanged()
    }

    private fun bindSnoozedRow(s: SnoozedNotificationEntry, convertView: View?): View {
        val isExpanded = !compactMode || s.key in expandedIds
        val card = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
            background = roundedDrawable(context, palette.surface, 12f, withAlpha(palette.outline, 0.5f), 1f)
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = context.dp(10)
                }
                addView(TextView(context).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); setTextColor(palette.primary) })
                addView(TextView(context).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTextColor(palette.onSurface); typeface = mediumTypeface(); ellipsize = TextUtils.TruncateAt.END })
                addView(TextView(context).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f); setTextColor(palette.onSurfaceVariant); ellipsize = TextUtils.TruncateAt.END })
            }
            addView(col)
            addView(createOutlinedButton(context, palette, "Restore") {})
        }
        val col = card.getChildAt(0) as LinearLayout
        val metaTv = col.getChildAt(0) as TextView
        val titleTv = col.getChildAt(1) as TextView
        val bodyTv = col.getChildAt(2) as TextView
        val restoreBtn = card.getChildAt(1)

        metaTv.text = "${s.appName} • wakes ${CalendarRepository.formatLocalTime(s.wakeAtMillis, is24h)}"
        titleTv.text = s.title
        titleTv.maxLines = if (isExpanded) Int.MAX_VALUE else 2
        if (s.text.isNotBlank()) {
            bodyTv.visibility = View.VISIBLE
            bodyTv.text = s.text
            bodyTv.maxLines = if (isExpanded) Int.MAX_VALUE else 3
        } else {
            bodyTv.visibility = View.GONE
        }
        restoreBtn.setOnClickListener { onRestoreSnoozed(s.key) }
        card.setOnClickListener(if (compactMode) View.OnClickListener {
            if (!expandedIds.remove(s.key)) expandedIds.add(s.key)
            listAdapter.notifyDataSetChanged()
        } else null)
        return card
    }

    private fun bindHistoryRow(entry: NotificationHistoryEntry, convertView: View?): View {
        val isExpanded = !compactMode || entry.id in expandedIds
        val otp = NotificationRuleEngine.extractOtpCode(entry.title, entry.text)

        val card = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(8))
            background = roundedDrawable(context, palette.surface, 12f, withAlpha(palette.outline, 0.5f), 1f)

            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTextColor(palette.onSurfaceVariant)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = context.dp(8) }
                })
                addView(TextView(context).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                })
            }
            val titleTv = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(palette.onSurface)
                typeface = mediumTypeface()
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(4) }
            }
            val bodyTv = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.onSurfaceVariant)
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(2) }
            }
            val ruleTv = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(palette.primary)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(4) }
            }
            val actRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(4) }
                addView(createTextButton(context, palette, "Copy OTP") {})
                addView(createIconButton(context, palette, R.drawable.ic_copy, "Copy", 32, 16) {})
                addView(createIconButton(context, palette, R.drawable.ic_rule, "Create Rule", 32, 16) {})
                addView(createIconButton(context, palette, R.drawable.ic_delete, "Delete", 32, 16, palette.error) {})
            }
            addView(topRow)
            addView(titleTv)
            addView(bodyTv)
            addView(ruleTv)
            addView(actRow)
        }

        val topRow = card.getChildAt(0) as LinearLayout
        val appTimeTv = topRow.getChildAt(0) as TextView
        val statusTv = topRow.getChildAt(1) as TextView
        val titleTv = card.getChildAt(1) as TextView
        val bodyTv = card.getChildAt(2) as TextView
        val ruleTv = card.getChildAt(3) as TextView
        val actRow = card.getChildAt(4) as LinearLayout
        val otpBtn = actRow.getChildAt(0) as TextView
        val copyBtn = actRow.getChildAt(1)
        val ruleBtn = actRow.getChildAt(2)
        val delBtn = actRow.getChildAt(3)

        appTimeTv.text = "${entry.appName} • ${CalendarRepository.formatLocalTime(entry.postTime, is24h)}"
        statusTv.text = if (entry.dismissed) "Dismissed" else "Active"
        statusTv.setTextColor(if (entry.dismissed) palette.onSurfaceVariant else palette.primary)

        if (entry.title.isNotBlank()) {
            titleTv.visibility = View.VISIBLE
            titleTv.text = entry.title
            titleTv.maxLines = if (isExpanded) Int.MAX_VALUE else 2
        } else {
            titleTv.visibility = View.GONE
        }

        if (entry.text.isNotBlank()) {
            bodyTv.visibility = View.VISIBLE
            bodyTv.text = entry.text
            bodyTv.maxLines = if (isExpanded) Int.MAX_VALUE else 3
        } else {
            bodyTv.visibility = View.GONE
        }

        if (!entry.matchedRuleName.isNullOrBlank()) {
            ruleTv.visibility = View.VISIBLE
            ruleTv.text = "Rule: ${entry.matchedRuleName} (${entry.matchedRuleActions.orEmpty()})"
        } else {
            ruleTv.visibility = View.GONE
        }

        if (otp != null) {
            otpBtn.visibility = View.VISIBLE
            otpBtn.text = "Copy $otp"
            otpBtn.setOnClickListener {
                runQuietly {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm?.setPrimaryClip(ClipData.newPlainText("OTP", otp))
                    onShowToast("Copied OTP $otp")
                }
            }
        } else {
            otpBtn.visibility = View.GONE
        }

        copyBtn.setOnClickListener {
            runQuietly {
                val cm = context.getSystemService(ClipboardManager::class.java)
                cm?.setPrimaryClip(ClipData.newPlainText("Notification", "${entry.title}\n${entry.text}".trim()))
                onShowToast("Copied text")
            }
        }
        ruleBtn.setOnClickListener { onCreateRuleFromEntry(entry) }
        delBtn.setOnClickListener { onDeleteEntry(entry.id) }

        card.setOnClickListener(if (compactMode) View.OnClickListener {
            if (!expandedIds.remove(entry.id)) expandedIds.add(entry.id)
            listAdapter.notifyDataSetChanged()
        } else null)

        return card
    }

    private fun confirmClearAll() {
        val msg = TextView(context).apply {
            text = "This will permanently remove all ${entries.size} recorded notification entries."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.onSurfaceVariant)
        }
        showThemedDialog(
            context = context,
            palette = palette,
            title = "Clear notification history?",
            bodyView = msg,
            scrollable = false,
            positiveText = "Clear All",
            positiveDestructive = true,
            onPositive = { dlg ->
                onClearAllHistory()
                dlg.dismiss()
            }
        )
    }
}
