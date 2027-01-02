package com.anu.dashboardwidget

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.ui.DashboardAppTheme

class DirectReplyActivity : ComponentActivity() {

    private var targetKey by mutableStateOf("")
    private var targetActionIndex by mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SettingsStore.ensureLoaded(this)
        readTargetFromIntent(intent)

        setContent {
            val persisted by SettingsStore.stateFlow.collectAsStateWithLifecycle()
            val settings = persisted.settings
            val notifications by NotificationHub.notifications.collectAsStateWithLifecycle()

            val item = remember(notifications, targetKey) {
                notifications.firstOrNull { it.key == targetKey }
            }
            val action = remember(item, targetActionIndex) {
                item?.actions?.getOrNull(targetActionIndex)
            }

            if (item == null || action == null || !action.hasRemoteInput) {
                LaunchedEffect(targetKey, targetActionIndex) { finish() }
                return@setContent
            }

            val smartChoices = remember(item, action) {
                val inputChoices = action.remoteInputs
                    .firstOrNull()
                    ?.choices
                    ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                    .orEmpty()
                (inputChoices + item.smartReplies)
                    .distinct()
                    .take(6)
            }

            val systemDark = isSystemInDarkTheme()
            val isDarkSurface = when (settings.themeMode) {
                WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> true
                WidgetThemeMode.LIGHT -> false
                WidgetThemeMode.SYSTEM -> systemDark
            }
            val decorView = LocalView.current
            LaunchedEffect(decorView, isDarkSurface) {
                val insets = WindowCompat.getInsetsController(window, decorView)
                insets.isAppearanceLightStatusBars = false
                insets.isAppearanceLightNavigationBars = !isDarkSurface
            }

            DashboardAppTheme(
                themeMode = settings.themeMode,
                accent = settings.accentOption,
                applySystemBarAppearance = false
            ) {
                var draft by rememberSaveable(targetKey, targetActionIndex) { mutableStateOf("") }
                val focusRequester = remember { FocusRequester() }
                val canSend = draft.isNotBlank()

                LaunchedEffect(targetKey, targetActionIndex) {
                    runQuietly { focusRequester.requestFocus() }
                }

                val sendText: (String) -> Unit = { raw ->
                    val text = raw.trim()
                    if (text.isNotEmpty()) {
                        val sent = NotificationHub.sendDirectReply(this@DirectReplyActivity, item, action, text)
                        if (sent) finish()
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { finish() }
                        )
                        .imePadding(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${item.appName} • ${item.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { finish() },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_close),
                                        contentDescription = "Close",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (item.text.isNotBlank()) {
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (smartChoices.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    smartChoices.forEach { choice ->
                                        AssistChip(
                                            onClick = { sendText(choice) },
                                            label = {
                                                Text(
                                                    text = choice,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    placeholder = { Text(action.replyPlaceholder ?: "Write a reply…") },
                                    shape = RoundedCornerShape(14.dp),
                                    maxLines = 4,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { sendText(draft) }),
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(focusRequester)
                                )
                                IconButton(
                                    onClick = { sendText(draft) },
                                    enabled = canSend
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_send),
                                        contentDescription = "Send",
                                        tint = if (canSend) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                        },
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readTargetFromIntent(intent)
    }

    private fun readTargetFromIntent(intent: Intent?) {
        targetKey = intent?.getStringExtra(EXTRA_NOTIF_KEY).orEmpty()
        targetActionIndex = intent?.getIntExtra(EXTRA_ACTION_INDEX, -1) ?: -1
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
