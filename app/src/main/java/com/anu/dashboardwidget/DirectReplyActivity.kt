package com.anu.dashboardwidget

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.service.NotificationHub
import com.anu.dashboardwidget.ui.DashboardAppTheme

class DirectReplyActivity : ComponentActivity() {

    private var targetKey by mutableStateOf("")
    private var targetActionIndex by mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

            DashboardAppTheme(themeMode = settings.themeMode, accent = settings.accentOption) {
                var draft by remember(targetKey, targetActionIndex) { mutableStateOf("") }
                val focusRequester = remember { FocusRequester() }

                LaunchedEffect(targetKey, targetActionIndex) {
                    runQuietly { focusRequester.requestFocus() }
                }

                val submit = {
                    val text = draft.trim()
                    if (text.isNotEmpty()) {
                        NotificationHub.sendDirectReply(this@DirectReplyActivity, item, action, text)
                        finish()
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
                        .imePadding()
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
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
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${item.appName} • ${item.title}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.text.isNotBlank()) {
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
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
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { submit() }),
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(focusRequester)
                                )
                                IconButton(
                                    onClick = submit,
                                    enabled = draft.isNotBlank()
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_send),
                                        contentDescription = "Send",
                                        tint = MaterialTheme.colorScheme.primary,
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
