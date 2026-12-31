package com.anu.dashboardwidget

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.NotificationActionItem
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.ui.AppPalette
import com.anu.dashboardwidget.ui.createFilterChip
import com.anu.dashboardwidget.ui.createIconButton
import com.anu.dashboardwidget.ui.createStyledEditText
import com.anu.dashboardwidget.ui.dp
import com.anu.dashboardwidget.ui.mediumTypeface
import com.anu.dashboardwidget.ui.resolveAppPalette
import com.anu.dashboardwidget.ui.roundedCornersDrawable
import com.anu.dashboardwidget.ui.withAlpha
import kotlinx.coroutines.launch

class DirectReplyActivity : ComponentActivity() {

    private var targetKey: String = ""
    private var targetActionIndex: Int = -1
    private var currentItem: ActiveNotificationItem? = null
    private var currentAction: NotificationActionItem? = null
    private lateinit var palette: AppPalette

    private lateinit var sheetRoot: FrameLayout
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
        enableEdgeToEdge()
        val settings = SettingsStore.ensureLoaded(this).settings
        palette = resolveAppPalette(this, settings.themeMode, settings.accentOption)
        readTargetFromIntent(intent)

        buildSheet()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                NotificationHub.notifications.collect { list ->
                    bindTarget(list)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readTargetFromIntent(intent)
        replyEdit.setText("")
        bindTarget(NotificationHub.notifications.value)
    }

    private fun readTargetFromIntent(intent: Intent?) {
        targetKey = intent?.getStringExtra(EXTRA_NOTIF_KEY).orEmpty()
        targetActionIndex = intent?.getIntExtra(EXTRA_ACTION_INDEX, -1) ?: -1
    }

    private fun buildSheet() {
        sheetRoot = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { finish() }
        }

        headerTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(palette.onSurface)
            typeface = mediumTypeface()
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        val closeBtn = createIconButton(this, palette, R.drawable.ic_close, "Close", 30, 18, palette.onSurfaceVariant) {
            finish()
        }
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(headerTv)
            addView(closeBtn)
        }

        previewTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.onSurfaceVariant)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        chipsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chipsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            addView(chipsRow)
            visibility = View.GONE
        }

        replyEdit = createStyledEditText(this, palette, "Write a reply…", singleLine = false).apply {
            imeOptions = EditorInfo.IME_ACTION_SEND
            maxLines = 4
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendReply(text.toString())
                    true
                } else {
                    false
                }
            }
        }

        sendIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_send)
            imageTintList = ColorStateList.valueOf(withAlpha(palette.onSurface, 0.38f))
            layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
        }
        sendBtn = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            contentDescription = "Send"
            isEnabled = false
            addView(sendIcon)
            setOnClickListener { sendReply(replyEdit.text.toString()) }
        }

        replyEdit.doAfterTextChanged { ed ->
            val canSend = !ed.isNullOrBlank()
            sendBtn.isEnabled = canSend
            sendIcon.imageTintList = ColorStateList.valueOf(
                if (canSend) palette.primary else withAlpha(palette.onSurface, 0.38f)
            )
        }

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            addView(replyEdit)
            addView(sendBtn)
        }

        sheetCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedCornersDrawable(this@DirectReplyActivity, palette.surfaceHigh, 20f, 20f, 0f, 0f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
            addView(headerRow)
            addView(previewTv)
            addView(chipsScroll)
            addView(inputRow)
        }

        sheetRoot.addView(sheetCard)
        setContentView(sheetRoot)

        ViewCompat.setOnApplyWindowInsetsListener(sheetRoot) { _, insets ->
            val bottomInset = insets.getInsets(
                WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.navigationBars()
            ).bottom
            sheetCard.setPadding(dp(16), dp(14), dp(16), dp(14) + bottomInset)
            insets
        }

        replyEdit.post {
            runQuietly {
                replyEdit.requestFocus()
                val imm = getSystemService(InputMethodManager::class.java)
                imm?.showSoftInput(replyEdit, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun bindTarget(notifications: List<ActiveNotificationItem>) {
        val item = notifications.firstOrNull { it.key == targetKey }
        val action = item?.actions?.getOrNull(targetActionIndex)
        if (item == null || action == null || !action.hasRemoteInput) {
            finish()
            return
        }
        currentItem = item
        currentAction = action

        headerTv.text = "${item.appName} • ${item.title}"
        if (item.text.isNotBlank()) {
            previewTv.visibility = View.VISIBLE
            previewTv.text = item.text
        } else {
            previewTv.visibility = View.GONE
        }
        replyEdit.hint = action.replyPlaceholder ?: "Write a reply…"

        val inputChoices = action.remoteInputs
            .firstOrNull()
            ?.choices
            ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .orEmpty()
        val smartChoices = (inputChoices + item.smartReplies).distinct().take(6)

        chipsRow.removeAllViews()
        if (smartChoices.isNotEmpty()) {
            chipsScroll.visibility = View.VISIBLE
            smartChoices.forEach { choice ->
                chipsRow.addView(createFilterChip(this, palette, choice, false) {
                    sendReply(choice)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(8) }
                })
            }
        } else {
            chipsScroll.visibility = View.GONE
        }
    }

    private fun sendReply(raw: String) {
        val item = currentItem ?: return
        val action = currentAction ?: return
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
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
