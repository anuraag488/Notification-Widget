package com.anu.dashboardwidget

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.app.Activity
import com.anu.dashboardwidget.ui.doAfterTextChanged
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.NotificationActionItem
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.ui.AppPalette
import com.anu.dashboardwidget.ui.MATCH
import com.anu.dashboardwidget.ui.WRAP
import com.anu.dashboardwidget.ui.add
import com.anu.dashboardwidget.ui.box
import com.anu.dashboardwidget.ui.createFilterChip
import com.anu.dashboardwidget.ui.createIconButton
import com.anu.dashboardwidget.ui.createStyledEditText
import com.anu.dashboardwidget.ui.dp
import com.anu.dashboardwidget.ui.flp
import com.anu.dashboardwidget.ui.hBox
import com.anu.dashboardwidget.ui.hScroll
import com.anu.dashboardwidget.ui.icon
import com.anu.dashboardwidget.ui.llp
import com.anu.dashboardwidget.ui.mediumTypeface
import com.anu.dashboardwidget.ui.pad
import com.anu.dashboardwidget.ui.resolveAppPalette
import com.anu.dashboardwidget.ui.roundedCornersDrawable
import com.anu.dashboardwidget.ui.text
import com.anu.dashboardwidget.ui.vBox
import com.anu.dashboardwidget.ui.visible
import com.anu.dashboardwidget.ui.withAlpha
import com.anu.dashboardwidget.ui.enableNativeEdgeToEdge
import com.anu.dashboardwidget.ui.onSystemBarInsets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DirectReplyActivity : Activity() {

    private var targetKey = ""
    private var targetActionIndex = -1
    private var currentItem: ActiveNotificationItem? = null
    private var currentAction: NotificationActionItem? = null
    private lateinit var palette: AppPalette
    private var startedScope: CoroutineScope? = null

    private lateinit var sheetCard: LinearLayout
    private lateinit var headerTv: TextView
    private lateinit var previewTv: TextView
    private lateinit var chipsScroll: HorizontalScrollView
    private lateinit var chipsRow: LinearLayout
    private lateinit var replyEdit: EditText
    private lateinit var sendBtn: FrameLayout
    private lateinit var sendIcon: ImageView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNativeEdgeToEdge(this)
        val settings = SettingsStore.ensureLoaded(this).settings
        palette = resolveAppPalette(this, settings.themeMode, settings.accentOption)
        readTarget(intent)
        buildSheet()

    }

    override fun onStart() {
        super.onStart()
        startedScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        startedScope = scope
        scope.launch {
            NotificationHub.notifications.collect { list -> bindTarget(list) }
        }
    }

    override fun onStop() {
        startedScope?.cancel()
        startedScope = null
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readTarget(intent)
        replyEdit.setText("")
        bindTarget(NotificationHub.notifications.value)
    }

    private fun readTarget(intent: Intent?) {
        targetKey = intent?.getStringExtra(EXTRA_NOTIF_KEY).orEmpty()
        targetActionIndex = intent?.getIntExtra(EXTRA_ACTION_INDEX, -1) ?: -1
    }

    private fun buildSheet() {
        val root = box(ViewGroup.LayoutParams(MATCH, MATCH)) {
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { finish() }
            sheetCard = vBox(flp(MATCH, WRAP, Gravity.BOTTOM)) {
                background = roundedCornersDrawable(this@DirectReplyActivity, palette.surfaceHigh, 20f, 20f, 0f, 0f)
                pad(16, 14); isClickable = true; isFocusable = true

                hBox {
                    headerTv = text("", sp = 15f, color = palette.onSurface, tf = mediumTypeface(), maxLines = 1, lp = llp(0, WRAP, 1f, end = 8))
                    add(createIconButton(this@DirectReplyActivity, palette, R.drawable.ic_close, "Close", 30, 18, palette.onSurfaceVariant) { finish() })
                }
                previewTv = text("", sp = 12.5f, color = palette.onSurfaceVariant, maxLines = 3, lp = llp(top = 6))
                chipsScroll = hScroll(llp(top = 8)) { chipsRow = this }.apply { visible = false }

                hBox(lp = llp(top = 10)) {
                    replyEdit = add(createStyledEditText(this@DirectReplyActivity, palette, "Write a reply…", singleLine = false), llp(0, WRAP, 1f, end = 8)) {
                        imeOptions = EditorInfo.IME_ACTION_SEND; maxLines = 4
                        setOnEditorActionListener { _, id, _ ->
                            if (id == EditorInfo.IME_ACTION_SEND) { sendReply(text.toString()); true } else false
                        }
                        doAfterTextChanged { ed ->
                            val canSend = !ed.isNullOrBlank()
                            sendBtn.isEnabled = canSend
                            sendIcon.imageTintList = ColorStateList.valueOf(if (canSend) palette.primary else withAlpha(palette.onSurface, 0.38f))
                        }
                    }
                    sendBtn = box(llp(dp(42), dp(42))) {
                        contentDescription = "Send"; isEnabled = false
                        sendIcon = icon(R.drawable.ic_send, 22, withAlpha(palette.onSurface, 0.38f), lp = flp(dp(22), dp(22), Gravity.CENTER))
                        setOnClickListener { sendReply(replyEdit.text.toString()) }
                    }
                }
            }
        }
        setContentView(root)

        root.onSystemBarInsets(includeIme = true) { ins ->
            sheetCard.setPadding(dp(16), dp(14), dp(16), dp(14) + ins.bottom)
        }
        replyEdit.post {
            runQuietly {
                replyEdit.requestFocus()
                getSystemService(InputMethodManager::class.java)?.showSoftInput(replyEdit, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun bindTarget(notifications: List<ActiveNotificationItem>) {
        val item = notifications.firstOrNull { it.key == targetKey }
        val action = item?.actions?.getOrNull(targetActionIndex)
        if (item == null || action == null || !action.hasRemoteInput) { finish(); return }
        currentItem = item; currentAction = action

        headerTv.text = "${item.appName} • ${item.title}"
        previewTv.visible = item.text.isNotBlank()
        previewTv.text = item.text
        replyEdit.hint = action.replyPlaceholder ?: "Write a reply…"

        val inputChoices = action.remoteInputs.firstOrNull()?.choices
            ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }.orEmpty()
        val smartChoices = (inputChoices + item.smartReplies).distinct().take(6)

        chipsRow.removeAllViews()
        chipsScroll.visible = smartChoices.isNotEmpty()
        smartChoices.forEach { choice ->
            chipsRow.add(createFilterChip(this, palette, choice, false) { sendReply(choice) }, llp(WRAP, WRAP, end = 8))
        }
    }

    private fun sendReply(raw: String) {
        val item = currentItem ?: return; val action = currentAction ?: return
        val trimmed = raw.trim(); if (trimmed.isEmpty()) return
        NotificationHub.sendDirectReply(this, item, action, trimmed)
        finish()
    }

    companion object {
        private const val EXTRA_NOTIF_KEY = "extra_notif_key"
        private const val EXTRA_ACTION_INDEX = "extra_action_index"

        fun createIntent(context: Context, key: String, actionIndex: Int): Intent =
            Intent(context, DirectReplyActivity::class.java).apply {
                putExtra(EXTRA_NOTIF_KEY, key)
                putExtra(EXTRA_ACTION_INDEX, actionIndex)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}
