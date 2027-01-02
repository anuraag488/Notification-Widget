package com.anu.dashboardwidget.service

import android.app.RemoteInput
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.PendingIntentCompat
import com.anu.dashboardwidget.core.SharedMainHandler
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.NotificationActionItem
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.WidgetPackageFilterMode
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MediaTransportCommand {
    PREVIOUS,
    PLAY_PAUSE,
    NEXT
}

enum class CallActionKind {
    ANSWER,
    DECLINE,
    HANGUP
}

object NotificationHub {
    private const val TAG = "NotificationHub"

    internal val NOTIFICATION_COMPARATOR: Comparator<ActiveNotificationItem> =
        compareByDescending<ActiveNotificationItem> { it.callInfo != null }
            .thenByDescending { it.isRulePinned }
            .thenByDescending { it.isMedia }
            .thenByDescending { it.isPromotedOngoing }
            .thenByDescending { it.postTime }

    @Volatile
    internal var activeService: DashboardNotificationListenerService? = null
        set(value) {
            field = value
            _isConnected.value = value != null
        }

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val stateLock = Any()
    private val _notifications = MutableStateFlow<List<ActiveNotificationItem>>(emptyList())
    val notifications: StateFlow<List<ActiveNotificationItem>> = _notifications.asStateFlow()

    fun hasNotificationAccess(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val flat = ComponentName(context, DashboardNotificationListenerService::class.java).flattenToString()
        val shortFlat = ComponentName(context, DashboardNotificationListenerService::class.java).flattenToShortString()
        return enabled.split(':').any { it == flat || it == shortFlat }
    }

    private val expandedConversationKeys: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap())

    private val expandedAppStackPackages: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap())

    fun isConversationExpanded(key: String): Boolean = key in expandedConversationKeys

    fun toggleConversationExpanded(context: Context, key: String) {
        if (key.isBlank()) return
        if (!expandedConversationKeys.remove(key)) {
            expandedConversationKeys.add(key)
        }
        DashboardWidgetUpdater.updateAllWidgets(context.applicationContext, notifyListDataChanged = true)
    }

    fun isAppStackExpanded(packageName: String): Boolean = packageName in expandedAppStackPackages

    fun toggleAppStackExpanded(context: Context, packageName: String) {
        if (packageName.isBlank()) return
        if (!expandedAppStackPackages.remove(packageName)) {
            expandedAppStackPackages.add(packageName)
        }
        DashboardWidgetUpdater.updateAllWidgets(context.applicationContext, notifyListDataChanged = true)
    }

    internal fun publish(items: List<ActiveNotificationItem>) {
        synchronized(stateLock) {
            _notifications.value = items
            if (expandedConversationKeys.isNotEmpty()) {
                val activeKeys = items.mapTo(HashSet(items.size)) { it.key }
                expandedConversationKeys.retainAll(activeKeys)
            }
            if (expandedAppStackPackages.isNotEmpty()) {
                val pkgCounts = HashMap<String, Int>()
                items.forEach { pkgCounts[it.packageName] = (pkgCounts[it.packageName] ?: 0) + 1 }
                expandedAppStackPackages.retainAll { (pkgCounts[it] ?: 0) > 1 }
            }
            clearBatchCache()
        }
    }

    internal fun removeKeys(keys: Set<String>) {
        if (keys.isEmpty()) return
        synchronized(stateLock) {
            expandedConversationKeys.removeAll(keys)
            val current = _notifications.value
            val next = current.filterNot { it.key in keys }
            if (next.size != current.size) {
                _notifications.value = next
                if (expandedAppStackPackages.isNotEmpty()) {
                    val pkgCounts = HashMap<String, Int>()
                    next.forEach { pkgCounts[it.packageName] = (pkgCounts[it.packageName] ?: 0) + 1 }
                    expandedAppStackPackages.retainAll { (pkgCounts[it] ?: 0) > 1 }
                }
                clearBatchCache()
            }
        }
    }

    data class WidgetNotificationBatch(
        val visible: List<ActiveNotificationItem>,
        val totalCount: Int,
        val hiddenCount: Int,
        val hasClearable: Boolean
    )

    private data class CachedBatchKey(
        val appWidgetId: Int,
        val rawIdentity: List<ActiveNotificationItem>,
        val hideOngoing: Boolean,
        val maxVisible: Int,
        val rules: List<NotificationRule>,
        val minuteBucket: Long,
        val filterMode: WidgetPackageFilterMode,
        val filterPackages: List<String>
    )

    private val batchLock = Any()
    private val cachedBatches = HashMap<Int, Pair<CachedBatchKey, WidgetNotificationBatch>>()

    internal fun clearBatchCache() {
        synchronized(batchLock) {
            cachedBatches.clear()
        }
    }

    @Volatile
    internal var isRulesPreviewActive: Boolean = false
        private set

    internal fun setRulesPreviewActive(active: Boolean) {
        if (isRulesPreviewActive == active) return
        isRulesPreviewActive = active
        if (active) {
            activeService?.scheduleSync(0L)
        } else {
            activeService?.checkIdleState()
        }
    }

    internal fun onWidgetsDisabled() {
        clearBatchCache()
        activeService?.onWidgetsDisabled()
    }

    internal fun onLocaleChanged() {
        activeService?.evictAppLabelCache()
    }

    internal fun onScreenTurnedOn(): Boolean =
        activeService?.onScreenTurnedOn() == true

    fun widgetNotificationBatch(
        context: Context,
        appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    ): WidgetNotificationBatch {
        val persisted = SettingsStore.ensureLoaded(context)
        val profile = persisted.profileFor(appWidgetId)
        val settings = profile.resolveSettings(persisted.settings)
        val rules = if (settings.notificationRulesEnabled) persisted.notificationRules else emptyList()
        val raw = _notifications.value
        val nowMs = System.currentTimeMillis()
        val hasTimedRule = rules.any { it.enabled && it.timeWindowEnabled }
        val minuteBucket = if (hasTimedRule) nowMs / 60_000L else 0L

        synchronized(batchLock) {
            val cached = cachedBatches[appWidgetId]
            val prevKey = cached?.first
            if (prevKey != null &&
                prevKey.rawIdentity === raw &&
                prevKey.hideOngoing == settings.hideOngoingNotifications &&
                prevKey.maxVisible == settings.maxVisibleNotifications &&
                prevKey.rules == rules &&
                prevKey.minuteBucket == minuteBucket &&
                prevKey.filterMode == profile.packageFilterMode &&
                prevKey.filterPackages == profile.packageFilter
            ) {
                return cached.second
            }
        }

        val filterPkgs = profile.effectivePackages
        val allMatching = raw
            .asSequence()
            .map { notif ->
                if (rules.isEmpty()) {
                    if (notif.isRulePinned || notif.ruleHighlightColorArgb != null || notif.isRuleForceIncluded || notif.isRuleHiddenFromWidget) {
                        notif.copy(
                            isRulePinned = false,
                            ruleHighlightColorArgb = null,
                            isRuleForceIncluded = false,
                            isRuleHiddenFromWidget = false
                        )
                    } else {
                        notif
                    }
                } else {
                    val eval = NotificationRuleEngine.evaluateDisplay(notif, rules, nowMs)
                    if (notif.isRulePinned == eval.isPinned &&
                        notif.ruleHighlightColorArgb == eval.highlightColorArgb &&
                        notif.isRuleForceIncluded == eval.forceIncludeInWidget &&
                        notif.isRuleHiddenFromWidget == eval.hideFromWidget
                    ) {
                        notif
                    } else {
                        notif.copy(
                            isRulePinned = eval.isPinned,
                            ruleHighlightColorArgb = eval.highlightColorArgb,
                            isRuleForceIncluded = eval.forceIncludeInWidget,
                            isRuleHiddenFromWidget = eval.hideFromWidget
                        )
                    }
                }
            }
            .filter { notif ->
                val allowedByProfile = when (profile.packageFilterMode) {
                    WidgetPackageFilterMode.ALL -> !notif.isRuleHiddenFromWidget
                    // INCLUDE_ONLY explicitly overrides global hideFromWidget rules for included packages.
                    WidgetPackageFilterMode.INCLUDE_ONLY -> notif.packageName in filterPkgs
                    // EXCLUDE always hides excluded packages on this widget even if globally force-included.
                    WidgetPackageFilterMode.EXCLUDE -> notif.packageName !in filterPkgs && !notif.isRuleHiddenFromWidget
                }
                if (!allowedByProfile) {
                    false
                } else if (!settings.hideOngoingNotifications) {
                    true
                } else {
                    notif.isMedia ||
                        notif.callInfo != null ||
                        notif.isPromotedOngoing ||
                        (notif.isClearable && !notif.isOngoing) ||
                        notif.isRuleForceIncluded
                }
            }
            .sortedWith(NOTIFICATION_COMPARATOR)
            .toList()

        val visible = allMatching.take(settings.maxVisibleNotifications)
        val computed = WidgetNotificationBatch(
            visible = visible,
            totalCount = allMatching.size,
            hiddenCount = (allMatching.size - visible.size).coerceAtLeast(0),
            hasClearable = allMatching.any { it.isClearable && !it.isOngoing && !it.isMedia }
        )
        synchronized(batchLock) {
            if (cachedBatches.size >= 32 && !cachedBatches.containsKey(appWidgetId)) {
                cachedBatches.clear()
            }
            cachedBatches[appWidgetId] = CachedBatchKey(
                appWidgetId = appWidgetId,
                rawIdentity = raw,
                hideOngoing = settings.hideOngoingNotifications,
                maxVisible = settings.maxVisibleNotifications,
                rules = rules,
                minuteBucket = minuteBucket,
                filterMode = profile.packageFilterMode,
                filterPackages = profile.packageFilter
            ) to computed
        }
        return computed
    }

    fun findNotificationByKey(key: String): ActiveNotificationItem? =
        _notifications.value.firstOrNull { it.key == key }

    fun refresh() {
        activeService?.scheduleSync(0L)
    }

    fun dismiss(key: String) {
        activeService?.dismissWithGroupCleanup(key)
    }

    fun snooze(context: Context, key: String, minutes: Int): Boolean {
        val svc = activeService ?: return false
        val target = findNotificationByKey(key)
        val safeMinutes = minutes.coerceAtLeast(1)
        svc.snoozeWithCleanup(
            key = key,
            durationMs = safeMinutes.toLong() * 60_000L,
            itemForStore = target,
            minutesForStore = safeMinutes
        )
        return true
    }

    fun unsnooze(context: Context, key: String) {
        NotificationSnoozeStore.removeKey(key, context)
        activeService?.unsnoozeNow(key)
    }

    fun clearAllClearable(
        context: Context? = null,
        appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    ) {
        val allowedPackages: Set<String>?
        val excludedPackages: Set<String>
        if (context != null && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            val profile = SettingsStore.profileFor(context, appWidgetId)
            when (profile.packageFilterMode) {
                WidgetPackageFilterMode.INCLUDE_ONLY -> {
                    allowedPackages = profile.effectivePackages
                    excludedPackages = emptySet()
                }
                WidgetPackageFilterMode.EXCLUDE -> {
                    allowedPackages = null
                    excludedPackages = profile.effectivePackages
                }
                WidgetPackageFilterMode.ALL -> {
                    allowedPackages = null
                    excludedPackages = emptySet()
                }
            }
        } else {
            allowedPackages = null
            excludedPackages = emptySet()
        }
        activeService?.clearAllClearableWithGroupCleanup(allowedPackages, excludedPackages)
    }

    fun sendMediaTransport(context: Context, key: String, command: MediaTransportCommand) {
        val svc = activeService
        if (svc != null && svc.performMediaTransport(key, command)) {
            return
        }
        // Fallback: match notification action by title keywords
        val item = findNotificationByKey(key) ?: return
        val keywords = when (command) {
            MediaTransportCommand.PREVIOUS -> listOf("prev", "back", "rewind")
            MediaTransportCommand.PLAY_PAUSE -> listOf("pause", "play")
            MediaTransportCommand.NEXT -> listOf("next", "skip", "forward")
        }
        val idx = item.actions.indexOfFirst { act ->
            !act.hasRemoteInput && keywords.any { kw -> act.title.contains(kw, ignoreCase = true) }
        }
        if (idx >= 0) {
            triggerAction(context, key, idx)
        } else {
            openNotification(context, key)
        }
    }

    fun triggerCallAction(context: Context, key: String, kind: CallActionKind) {
        val item = findNotificationByKey(key) ?: return
        val call = item.callInfo
        val pi = when (kind) {
            CallActionKind.ANSWER -> call?.answerIntent
            CallActionKind.DECLINE -> call?.declineIntent
            CallActionKind.HANGUP -> call?.hangUpIntent ?: call?.declineIntent
        }
        if (pi != null) {
            try {
                PendingIntentCompat.send(pi, context)
                return
            } catch (err: Throwable) {
                AppLogger.w(TAG, "Call action $kind failed", err)
            }
        }
        openNotification(context, key)
    }

    fun openNotification(context: Context, key: String, fallbackPackageName: String? = null) {
        val item = if (key.isNotBlank()) findNotificationByKey(key) else null
        val pkg = item?.packageName ?: fallbackPackageName?.takeIf { it.isNotBlank() }
        val pending = item?.contentIntent ?: key.takeIf { it.isNotBlank() }?.let { activeService?.findLiveContentIntent(it) }
        if (pending != null) {
            try {
                PendingIntentCompat.send(pending, context)
                return
            } catch (err: Throwable) {
                AppLogger.w(TAG, "contentIntent failed for ${pkg ?: key}", err)
            }
        }
        if (pkg != null) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                runQuietly { context.startActivity(launch) }
            }
        }
    }

    fun triggerContentViewClick(
        context: Context,
        key: String,
        clickIndex: Int,
        fallbackPackageName: String? = null
    ) {
        val pi = findNotificationByKey(key)?.contentView?.clicks?.getOrNull(clickIndex)
            ?: return openNotification(context, key, fallbackPackageName)
        try {
            PendingIntentCompat.send(pi, context)
        } catch (err: Throwable) {
            AppLogger.w(TAG, "Content view click failed", err)
            openNotification(context, key, fallbackPackageName)
        }
    }

    fun triggerAction(context: Context, key: String, actionIndex: Int) {
        val item = findNotificationByKey(key) ?: return
        val action = item.actions.getOrNull(actionIndex) ?: return
        if (action.hasRemoteInput) {
            openNotification(context, key)
            return
        }
        try {
            PendingIntentCompat.send(action.actionIntent, context)
        } catch (err: Throwable) {
            AppLogger.w(TAG, "Action '${action.title}' failed", err)
            openNotification(context, key)
        }
    }

    fun sendDirectReply(
        context: Context,
        item: ActiveNotificationItem,
        action: NotificationActionItem,
        replyText: String
    ): Boolean {
        val trimmed = replyText.trim()
        if (trimmed.isEmpty() || action.remoteInputs.isEmpty()) return false
        val fillIn = Intent()
        val results = Bundle()
        action.remoteInputs.forEach { ri ->
            results.putCharSequence(ri.resultKey, trimmed)
        }
        RemoteInput.addResultsToIntent(action.remoteInputs.toTypedArray(), fillIn, results)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            RemoteInput.setResultsSource(fillIn, RemoteInput.SOURCE_FREE_FORM_INPUT)
        }
        return try {
            PendingIntentCompat.send(action.actionIntent, context, fillIn)
            showToastSafe(context, "Reply sent")
            true
        } catch (err: Throwable) {
            AppLogger.e(TAG, "Direct reply failed for ${item.packageName}", err)
            showToastSafe(context, "Unable to send reply")
            false
        }
    }

    private fun showToastSafe(context: Context, message: String) {
        val appCtx = context.applicationContext
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runQuietly { Toast.makeText(appCtx, message, Toast.LENGTH_SHORT).show() }
        } else {
            SharedMainHandler.post {
                runQuietly { Toast.makeText(appCtx, message, Toast.LENGTH_SHORT).show() }
            }
        }
    }
}
