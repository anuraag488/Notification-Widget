package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.Person
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import android.widget.Toast
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.PendingIntentCompat
import com.anu.dashboardwidget.core.SerializedIoQueue
import com.anu.dashboardwidget.core.SharedMainHandler
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.NotificationActionItem
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

private sealed interface PendingDelta {
    data class Posted(val sbn: StatusBarNotification) : PendingDelta
    data class Removed(val groupId: Pair<String, String>? = null) : PendingDelta
}

private data class ParsedRecord(
    val item: ActiveNotificationItem,
    val isGroupSummary: Boolean,
    val groupId: Pair<String, String>?,
    val skipHistory: Boolean,
    val ruleMatch: Pair<String, String>?
)

private sealed interface ParseOutcome {
    data class Published(val record: ParsedRecord) : ParseOutcome
    data class RuleHandled(val historyItem: ActiveNotificationItem?, val ruleMatch: Pair<String, String>?) : ParseOutcome
    data object Ignore : ParseOutcome
}

private data class RuleActionFingerprint(
    val key: String,
    val postTime: Long,
    val ruleId: String,
    val payload: String
)

private class CachedColorBox(val colorArgb: Int?)

class DashboardNotificationListenerService : NotificationListenerService() {

    private val syncQueue = SerializedIoQueue()
    private val cacheLock = Any()
    private val appLabelCache = LruCache<String, String>(96)
    private val appIconCache = LruCache<String, Bitmap>(64)
    private val iconColorCache = LruCache<String, CachedColorBox>(96)

    private val rawActiveByKey = LinkedHashMap<String, StatusBarNotification>()
    private val parsedByKey = LinkedHashMap<String, ParsedRecord>()
    private val pendingDeltas = ConcurrentHashMap<String, PendingDelta>()
    private val pendingCancelKeys = ConcurrentHashMap<String, Long>()
    private val processedFingerprints = ConcurrentHashMap<RuleActionFingerprint, Long>()

    private val connectionEpoch = AtomicLong(0L)
    private val syncPending = AtomicBoolean(false)
    private val flushPending = AtomicBoolean(false)

    @Volatile
    private var isConnected = false
    @Volatile
    private var isDestroyed = false
    @Volatile
    private var initialSyncDone = false
    @Volatile
    private var lastSyncElapsedMs = 0L

    private val syncTask: () -> Unit = {
        if (syncPending.compareAndSet(true, false) && isConnected && !isDestroyed) {
            try {
                syncAllInternal()
            } finally {
                lastSyncElapsedMs = SystemClock.elapsedRealtime()
            }
        }
    }

    private val syncTrigger = Runnable {
        if (!isConnected || isDestroyed) {
            syncPending.set(false)
            return@Runnable
        }
        syncQueue.execute(syncTask)
    }

    private val flushTask: () -> Unit = {
        if (flushPending.compareAndSet(true, false) && isConnected && !isDestroyed) {
            if (!syncPending.get()) {
                try {
                    flushDeltasInternal()
                } finally {
                    lastSyncElapsedMs = SystemClock.elapsedRealtime()
                }
            }
        }
    }

    private val flushTrigger = Runnable {
        if (!isConnected || isDestroyed) {
            flushPending.set(false)
            return@Runnable
        }
        syncQueue.execute(flushTask)
    }

    private fun postSyncTask(block: () -> Unit) {
        if (isDestroyed) return
        syncQueue.execute {
            if (!isDestroyed) block()
        }
    }

    internal fun scheduleSync(delayMs: Long = 35L) {
        if (!isConnected || isDestroyed) return
        SharedMainHandler.removeCallbacks(flushTrigger)
        flushPending.set(false)
        if (delayMs <= 0L) {
            SharedMainHandler.removeCallbacks(syncTrigger)
            syncPending.set(true)
            syncQueue.execute(syncTask)
            return
        }
        if (!syncPending.compareAndSet(false, true)) return
        val elapsed = SystemClock.elapsedRealtime() - lastSyncElapsedMs
        val effective = if (elapsed in 0L until MIN_SYNC_INTERVAL_MS) {
            (MIN_SYNC_INTERVAL_MS - elapsed).coerceAtLeast(delayMs)
        } else {
            delayMs
        }
        SharedMainHandler.postDelayed(syncTrigger, effective)
    }

    private fun scheduleIncrementalFlush(delayMs: Long = 45L) {
        if (!isConnected || isDestroyed || syncPending.get()) return
        if (!flushPending.compareAndSet(false, true)) return
        val elapsed = SystemClock.elapsedRealtime() - lastSyncElapsedMs
        val effective = if (elapsed in 0L until MIN_SYNC_INTERVAL_MS) {
            (MIN_SYNC_INTERVAL_MS - elapsed).coerceAtLeast(delayMs)
        } else {
            delayMs
        }
        SharedMainHandler.postDelayed(flushTrigger, effective)
    }

    override fun onCreate() {
        super.onCreate()
        isDestroyed = false
        SettingsStore.ensureLoaded(applicationContext)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        pendingCancelKeys.clear()
        NotificationHub.activeService = this
        AppLogger.i(TAG, "Notification listener connected")
        scheduleSync(0L)
    }

    override fun onListenerDisconnected() {
        isConnected = false
        connectionEpoch.incrementAndGet()
        initialSyncDone = false
        pendingDeltas.clear()
        pendingCancelKeys.clear()
        SharedMainHandler.removeCallbacks(syncTrigger)
        SharedMainHandler.removeCallbacks(flushTrigger)
        if (NotificationHub.activeService === this) {
            NotificationHub.activeService = null
        }
        NotificationHub.publish(emptyList())
        DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (!isConnected || isDestroyed) return
        if (sbn == null) {
            scheduleSync(45L)
            return
        }
        pendingCancelKeys.remove(sbn.key)
        pendingDeltas[sbn.key] = PendingDelta.Posted(sbn)
        scheduleIncrementalFlush(45L)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (!isConnected || isDestroyed) return
        if (sbn == null) {
            scheduleSync(45L)
            return
        }
        pendingCancelKeys.remove(sbn.key)
        val gid = if (!isGroupSummary(sbn)) groupIdOf(sbn) else null
        pendingDeltas[sbn.key] = PendingDelta.Removed(gid)
        scheduleIncrementalFlush(45L)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            synchronized(cacheLock) {
                appLabelCache.evictAll()
                appIconCache.evictAll()
                iconColorCache.evictAll()
            }
        }
    }

    override fun onDestroy() {
        isDestroyed = true
        isConnected = false
        connectionEpoch.incrementAndGet()
        SharedMainHandler.removeCallbacks(syncTrigger)
        SharedMainHandler.removeCallbacks(flushTrigger)
        if (NotificationHub.activeService === this) {
            NotificationHub.activeService = null
            NotificationHub.publish(emptyList())
        }
        pendingDeltas.clear()
        pendingCancelKeys.clear()
        processedFingerprints.clear()
        syncQueue.execute {
            rawActiveByKey.clear()
            parsedByKey.clear()
        }
        super.onDestroy()
    }

    internal fun dismissWithGroupCleanup(key: String) {
        pendingCancelKeys[key] = System.currentTimeMillis()
        NotificationHub.removeKeys(setOf(key))
        DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        postSyncTask {
            val rawList = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
            val target = rawList.firstOrNull { it.key == key }
            val keysToCancel = linkedSetOf(key)
            if (target != null && !isGroupSummary(target) && !target.groupKey.isNullOrEmpty()) {
                val hasRemaining = rawList.any { sbn ->
                    !pendingCancelKeys.containsKey(sbn.key) &&
                        sbn.packageName == target.packageName &&
                        sbn.groupKey == target.groupKey &&
                        !isGroupSummary(sbn)
                }
                if (!hasRemaining) {
                    rawList.filter { sbn ->
                        !pendingCancelKeys.containsKey(sbn.key) &&
                            sbn.packageName == target.packageName &&
                            sbn.groupKey == target.groupKey &&
                            isGroupSummary(sbn) &&
                            sbn.isClearable &&
                            !isOngoingNotification(sbn)
                    }.forEach { summary ->
                        pendingCancelKeys[summary.key] = System.currentTimeMillis()
                        keysToCancel.add(summary.key)
                    }
                }
            }
            keysToCancel.forEach { k ->
                runQuietly { cancelNotification(k) }
                rawActiveByKey.remove(k)
                parsedByKey.remove(k)
            }
            NotificationHub.removeKeys(keysToCancel)
            DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        }
    }

    internal fun snoozeWithCleanup(key: String, durationMs: Long) {
        val safeMs = durationMs.coerceIn(60_000L, 24L * 60L * 60L * 1000L)
        pendingCancelKeys[key] = System.currentTimeMillis()
        NotificationHub.removeKeys(setOf(key))
        DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        postSyncTask {
            val ok = runCatching {
                snoozeNotification(key, safeMs)
                true
            }.onFailure { err ->
                AppLogger.w(TAG, "Failed to snooze $key", err)
                pendingCancelKeys.remove(key)
                scheduleSync(150L)
            }.getOrDefault(false)
            if (ok) {
                rawActiveByKey.remove(key)
                parsedByKey.remove(key)
            }
            DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        }
    }

    internal fun unsnoozeNow(key: String) {
        pendingCancelKeys.remove(key)
        postSyncTask {
            runQuietly { snoozeNotification(key, 100L) }
            scheduleSync(250L)
        }
    }

    internal fun clearAllClearableWithGroupCleanup() {
        postSyncTask {
            val now = System.currentTimeMillis()
            val rawList = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
            val keysToCancel = linkedSetOf<String>()
            rawList.forEach { sbn ->
                if (sbn.isClearable && !isMediaNotification(sbn) && !isOngoingNotification(sbn)) {
                    keysToCancel.add(sbn.key)
                    pendingCancelKeys[sbn.key] = now
                }
            }
            keysToCancel.forEach { k ->
                runQuietly { cancelNotification(k) }
                rawActiveByKey.remove(k)
                parsedByKey.remove(k)
            }
            NotificationHub.removeKeys(keysToCancel)
            DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        }
    }

    private fun syncAllInternal() {
        if (!isConnected || isDestroyed) return
        val epoch = connectionEpoch.get()
        pruneExpiredPendingCancels()
        pendingDeltas.clear()

        val rawList = runCatching { activeNotifications?.toList().orEmpty() }
            .onFailure { AppLogger.e(TAG, "Failed to query activeNotifications", it) }
            .getOrNull() ?: run {
            scheduleSync(500L)
            return
        }

        val filtered = rawList.filterNot { pendingCancelKeys.containsKey(it.key) }
        rawActiveByKey.clear()
        parsedByKey.clear()
        filtered.forEach { rawActiveByKey[it.key] = it }

        val groupsWithChildren = filtered
            .asSequence()
            .filter { !isGroupSummary(it) }
            .mapNotNull { groupIdOf(it) }
            .toSet()

        val persisted = SettingsStore.ensureLoaded(applicationContext)
        val settings = persisted.settings
        val rules = persisted.notificationRules
        val ruleHandledHistory = mutableListOf<ActiveNotificationItem>()
        val ruleMatchesByKey = HashMap<String, Pair<String, String>>()

        filtered.forEach { sbn ->
            val gid = groupIdOf(sbn)
            if (isGroupSummary(sbn) && gid != null && gid in groupsWithChildren) return@forEach
            when (val outcome = parseSingle(sbn, settings.hideOngoingNotifications, rules)) {
                is ParseOutcome.Published -> {
                    parsedByKey[sbn.key] = outcome.record
                    outcome.record.ruleMatch?.let { ruleMatchesByKey[sbn.key] = it }
                }
                is ParseOutcome.RuleHandled -> {
                    rawActiveByKey.remove(sbn.key)
                    outcome.ruleMatch?.let { ruleMatchesByKey[sbn.key] = it }
                    outcome.historyItem?.let { ruleHandledHistory.add(it) }
                }
                ParseOutcome.Ignore -> Unit
            }
        }
        initialSyncDone = true
        if (!isConnected || isDestroyed || connectionEpoch.get() != epoch) return

        val published = publishSnapshot()
        val activeKeys = published.mapTo(HashSet()) { it.key }
        val historyItems = parsedByKey.values
            .asSequence()
            .filterNot { pendingCancelKeys.containsKey(it.item.key) }
            .filter { !it.skipHistory && !(settings.hideOngoingNotifications && (it.item.isOngoing || !it.item.isClearable)) }
            .map { it.item }
            .toList()
        NotificationHistoryStore.syncActiveNotifications(
            context = applicationContext,
            activeItems = historyItems,
            enabled = settings.notificationHistoryEnabled,
            maxEntries = settings.notificationHistoryLimit,
            allActiveKeys = activeKeys,
            ruleMatchesByKey = ruleMatchesByKey,
            dismissedItems = ruleHandledHistory
        )
        NotificationSnoozeStore.pruneExpiredOrReappeared(activeKeys, applicationContext)
        DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
    }

    private fun flushDeltasInternal() {
        if (!isConnected || isDestroyed) return
        if (!initialSyncDone) {
            syncAllInternal()
            return
        }
        val epoch = connectionEpoch.get()
        pruneExpiredPendingCancels()

        val posted = LinkedHashMap<String, StatusBarNotification>()
        val removed = LinkedHashMap<String, Pair<String, String>?>()
        pendingDeltas.keys.toList().forEach { key ->
            when (val d = pendingDeltas.remove(key)) {
                is PendingDelta.Posted -> if (!pendingCancelKeys.containsKey(key)) posted[key] = d.sbn
                is PendingDelta.Removed -> removed[key] = d.groupId
                null -> Unit
            }
        }
        if (posted.isEmpty() && removed.isEmpty()) return

        val persisted = SettingsStore.ensureLoaded(applicationContext)
        val settings = persisted.settings
        val rules = persisted.notificationRules
        val affectedGroups = LinkedHashSet<Pair<String, String>>()
        val historyEligible = mutableListOf<ActiveNotificationItem>()
        val ruleHandledHistory = mutableListOf<ActiveNotificationItem>()
        val ruleMatchesByKey = HashMap<String, Pair<String, String>>()
        var changed = false

        removed.forEach { (key, gid) ->
            val oldRaw = rawActiveByKey.remove(key)
            val oldParsed = parsedByKey.remove(key)
            if (oldRaw != null || oldParsed != null) changed = true
            val resolvedGid = gid ?: oldRaw?.takeIf { !isGroupSummary(it) }?.let { groupIdOf(it) }
            if (resolvedGid != null) affectedGroups.add(resolvedGid)
        }

        posted.values.forEach { sbn ->
            val prev = rawActiveByKey.put(sbn.key, sbn)
            if (prev != null && !isGroupSummary(prev)) {
                groupIdOf(prev)?.takeIf { it != groupIdOf(sbn) }?.let { affectedGroups.add(it) }
            }
            if (!isGroupSummary(sbn)) groupIdOf(sbn)?.let { affectedGroups.add(it) }
        }

        posted.values.forEach { sbn ->
            val gid = groupIdOf(sbn)
            if (isGroupSummary(sbn) && gid != null && hasActiveChild(gid)) {
                if (parsedByKey.remove(sbn.key) != null) changed = true
                return@forEach
            }
            when (val outcome = parseSingle(sbn, settings.hideOngoingNotifications, rules)) {
                is ParseOutcome.Published -> {
                    val rec = outcome.record
                    parsedByKey[sbn.key] = rec
                    rec.ruleMatch?.let { ruleMatchesByKey[sbn.key] = it }
                    if (!rec.skipHistory && !(settings.hideOngoingNotifications && (rec.item.isOngoing || !rec.item.isClearable))) {
                        historyEligible.add(rec.item)
                    }
                    changed = true
                }
                is ParseOutcome.RuleHandled -> {
                    rawActiveByKey.remove(sbn.key)
                    if (parsedByKey.remove(sbn.key) != null) changed = true
                    outcome.ruleMatch?.let { ruleMatchesByKey[sbn.key] = it }
                    outcome.historyItem?.let { ruleHandledHistory.add(it) }
                }
                ParseOutcome.Ignore -> {
                    if (parsedByKey.remove(sbn.key) != null) changed = true
                }
            }
        }

        affectedGroups.forEach { gid ->
            if (hasActiveChild(gid)) {
                parsedByKey.entries
                    .filter { (_, rec) -> rec.isGroupSummary && rec.groupId == gid }
                    .map { it.key }
                    .forEach { k ->
                        if (parsedByKey.remove(k) != null) changed = true
                    }
            } else {
                rawActiveByKey.values.filter { sbn ->
                    !pendingCancelKeys.containsKey(sbn.key) &&
                        isGroupSummary(sbn) &&
                        groupIdOf(sbn) == gid &&
                        sbn.key !in parsedByKey
                }.forEach { summarySbn ->
                    when (val outcome = parseSingle(summarySbn, settings.hideOngoingNotifications, rules)) {
                        is ParseOutcome.Published -> {
                            parsedByKey[summarySbn.key] = outcome.record
                            changed = true
                        }
                        is ParseOutcome.RuleHandled -> {
                            rawActiveByKey.remove(summarySbn.key)
                            outcome.historyItem?.let { ruleHandledHistory.add(it) }
                        }
                        ParseOutcome.Ignore -> Unit
                    }
                }
            }
        }

        if (!isConnected || isDestroyed || connectionEpoch.get() != epoch) return
        if (changed) publishSnapshot()

        val activeKeys = parsedByKey.keys.filterNotTo(HashSet()) { pendingCancelKeys.containsKey(it) }
        if (historyEligible.isNotEmpty() || ruleHandledHistory.isNotEmpty() || removed.isNotEmpty()) {
            NotificationHistoryStore.syncActiveNotifications(
                context = applicationContext,
                activeItems = historyEligible,
                enabled = settings.notificationHistoryEnabled,
                maxEntries = settings.notificationHistoryLimit,
                allActiveKeys = activeKeys,
                ruleMatchesByKey = ruleMatchesByKey,
                dismissedItems = ruleHandledHistory
            )
        }
        if (posted.isNotEmpty()) {
            NotificationSnoozeStore.pruneExpiredOrReappeared(activeKeys, applicationContext)
        }
        if (changed || removed.isNotEmpty() || posted.isNotEmpty()) {
            DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        }
    }

    private fun parseSingle(
        sbn: StatusBarNotification,
        hideOngoingForHistory: Boolean,
        rules: List<NotificationRule>
    ): ParseOutcome {
        if (sbn.packageName == packageName) return ParseOutcome.Ignore
        val notif = sbn.notification ?: return ParseOutcome.Ignore
        val extras = notif.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val plainText = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val textLines = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .orEmpty()
        val messagingPreview = extractMessagingPreview(extras)
        val body = when {
            !messagingPreview.isNullOrBlank() -> messagingPreview
            bigText.isNotBlank() -> bigText
            textLines.isNotEmpty() -> textLines.takeLast(3).joinToString("\n")
            else -> plainText
        }
        if (title.isBlank() && body.isBlank()) return ParseOutcome.Ignore

        val appName = getCachedAppLabel(sbn.packageName)
        val isOngoing = isOngoingNotification(sbn)
        val isMedia = isMediaNotification(sbn)
        val actions = extractActions(notif)
        val iconBmp = getCachedAppIconBitmap(sbn.packageName)

        // Resolve notification color; fall back to extracting dominant color from app icon
        val rawNotifColor = notif.color
        val accentColorArgb: Int? = if (
            rawNotifColor != Notification.COLOR_DEFAULT &&
            Color.alpha(rawNotifColor) > 0
        ) {
            0xFF000000.toInt() or (rawNotifColor and 0x00FFFFFF)
        } else {
            getCachedIconColor(sbn.packageName, iconBmp)
        }

        val item = ActiveNotificationItem(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            title = title.ifBlank { appName },
            text = body,
            postTime = sbn.postTime,
            isClearable = sbn.isClearable,
            isOngoing = isOngoing,
            isMedia = isMedia,
            category = notif.category,
            contentIntent = notif.contentIntent,
            appIconBitmap = iconBmp,
            accentColorArgb = accentColorArgb,
            actions = actions
        )

        val nowMs = System.currentTimeMillis()
        val matched = NotificationRuleEngine.matchingRules(
            rules = rules,
            packageName = item.packageName,
            title = item.title,
            text = item.text,
            isOngoing = item.isOngoing,
            isMedia = item.isMedia,
            category = item.category,
            nowMillis = nowMs
        )

        var forceInclude = false
        var pinned = false
        var highlightColor: Int? = null
        var skipHistory = false
        var snoozeMins: Int? = null
        var autoDismiss = false
        val ruleSummary = matched.firstOrNull()?.let { r -> r.name to r.actionSummary() }

        for (rule in matched) {
            if (rule.actionIncludeInWidget) forceInclude = true
            if (rule.actionPinToTop) pinned = true
            if (rule.actionHighlight && highlightColor == null) highlightColor = rule.highlightColorArgb
            if (rule.actionSkipHistory) skipHistory = true

            if (rule.actionAutoCopyOtp) {
                val otp = NotificationRuleEngine.extractOtpCode(item.title, item.text, allowBareDigitsFallback = true)
                if (otp != null && markFingerprintOnce(item.key, item.postTime, rule.id, "otp:$otp")) {
                    SharedMainHandler.post {
                        runQuietly {
                            val cm = applicationContext.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("OTP Code", otp))
                            Toast.makeText(applicationContext, "Copied OTP: $otp", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            if (rule.actionAutoTap && rule.autoTapActionQuery.isNotBlank()) {
                val q = rule.autoTapActionQuery.trim()
                val matchAction = actions.firstOrNull { !it.hasRemoteInput && it.title.contains(q, ignoreCase = true) }
                if (matchAction != null && markFingerprintOnce(item.key, item.postTime, rule.id, "tap:$q")) {
                    SharedMainHandler.post {
                        runQuietly { PendingIntentCompat.send(matchAction.actionIntent, applicationContext) }
                    }
                }
            }

            if (rule.actionSnooze && snoozeMins == null && !isMedia) {
                snoozeMins = rule.snoozeDurationMinutes
            }
            if (rule.actionAutoDismiss && sbn.isClearable && !isOngoing && !isMedia) {
                autoDismiss = true
            }
        }

        if (snoozeMins != null) {
            val mins = snoozeMins
            val fp = matched.firstOrNull { it.actionSnooze }?.id ?: "snooze"
            if (markFingerprintOnce(item.key, item.postTime, fp, "snooze:$mins")) {
                pendingCancelKeys[item.key] = nowMs
                runQuietly { snoozeNotification(item.key, mins.toLong() * 60_000L) }
                NotificationSnoozeStore.recordSnooze(item, mins, applicationContext)
            }
            return ParseOutcome.RuleHandled(
                historyItem = if (!skipHistory && !hideOngoingForHistory) item else item.takeIf { !skipHistory && item.isClearable && !item.isOngoing },
                ruleMatch = ruleSummary
            )
        }

        if (autoDismiss) {
            pendingCancelKeys[item.key] = nowMs
            runQuietly { cancelNotification(item.key) }
            return ParseOutcome.RuleHandled(
                historyItem = item.takeIf { !skipHistory },
                ruleMatch = ruleSummary
            )
        }

        val decorated = item.copy(
            isRulePinned = pinned,
            ruleHighlightColorArgb = highlightColor,
            isRuleForceIncluded = forceInclude
        )
        return ParseOutcome.Published(
            ParsedRecord(
                item = decorated,
                isGroupSummary = isGroupSummary(sbn),
                groupId = groupIdOf(sbn),
                skipHistory = skipHistory,
                ruleMatch = ruleSummary
            )
        )
    }

    private fun extractMessagingPreview(extras: Bundle?): String? = runCatching {
        if (extras == null) return@runCatching null
        val parcels: Array<out Parcelable>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        }
        if (parcels.isNullOrEmpty()) return@runCatching null
        parcels
            .mapNotNull { it as? Bundle }
            .takeLast(2)
            .mapNotNull { msgBundle ->
                val msgText = msgBundle.getCharSequence("text")?.toString()?.trim().orEmpty()
                if (msgText.isEmpty()) return@mapNotNull null
                val sender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val person = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        msgBundle.getParcelable("sender_person", Person::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        msgBundle.getParcelable("sender_person")
                    }
                    person?.name?.toString()?.trim()
                        ?: msgBundle.getCharSequence("sender")?.toString()?.trim()
                } else {
                    msgBundle.getCharSequence("sender")?.toString()?.trim()
                }
                if (!sender.isNullOrBlank()) "$sender: $msgText" else msgText
            }
            .joinToString("\n")
            .takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun extractActions(notif: Notification): List<NotificationActionItem> {
        val raw = notif.actions ?: return emptyList()
        return raw.mapNotNull { act ->
            val pi = act.actionIntent ?: return@mapNotNull null
            val title = act.title?.toString()?.trim().orEmpty()
            val remoteInputs = act.remoteInputs?.toList().orEmpty()
            if (title.isEmpty() && remoteInputs.isEmpty()) return@mapNotNull null
            val placeholder = remoteInputs.firstOrNull()?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            NotificationActionItem(
                title = title.ifEmpty { "Reply" },
                actionIntent = pi,
                remoteInputs = remoteInputs,
                replyPlaceholder = placeholder
            )
        }.take(4)
    }

    private fun publishSnapshot(): List<ActiveNotificationItem> {
        val sorted = parsedByKey.values
            .asSequence()
            .filterNot { pendingCancelKeys.containsKey(it.item.key) }
            .map { it.item }
            .sortedWith(
                compareByDescending<ActiveNotificationItem> { it.isRulePinned }
                    .thenByDescending { it.isMedia }
                    .thenByDescending { it.postTime }
            )
            .toList()
        NotificationHub.publish(sorted)
        return sorted
    }

    private fun markFingerprintOnce(key: String, postTime: Long, ruleId: String, payload: String): Boolean {
        val now = System.currentTimeMillis()
        if (processedFingerprints.size > 256) {
            processedFingerprints.entries.removeIf { now - it.value > 15 * 60_000L }
        }
        val fp = RuleActionFingerprint(key, postTime, ruleId, payload)
        return processedFingerprints.putIfAbsent(fp, now) == null
    }

    private fun pruneExpiredPendingCancels() {
        val now = System.currentTimeMillis()
        pendingCancelKeys.entries.removeIf { now - it.value > 3_000L }
    }

    private fun isGroupSummary(sbn: StatusBarNotification): Boolean =
        (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0

    private fun isOngoingNotification(sbn: StatusBarNotification): Boolean =
        sbn.isOngoing || (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0

    private fun isMediaNotification(sbn: StatusBarNotification): Boolean {
        val extras = sbn.notification.extras ?: return false
        return extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
    }

    private fun groupIdOf(sbn: StatusBarNotification): Pair<String, String>? =
        sbn.groupKey?.let { sbn.packageName to it }

    private fun hasActiveChild(gid: Pair<String, String>): Boolean =
        rawActiveByKey.values.any { !pendingCancelKeys.containsKey(it.key) && !isGroupSummary(it) && groupIdOf(it) == gid }

    private fun getCachedAppLabel(pkg: String): String {
        synchronized(cacheLock) { appLabelCache.get(pkg)?.let { return it } }
        val loaded = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg)
        synchronized(cacheLock) { appLabelCache.put(pkg, loaded) }
        return loaded
    }

    private fun getCachedAppIconBitmap(pkg: String): Bitmap? {
        synchronized(cacheLock) { appIconCache.get(pkg)?.let { return it } }
        val bmp = runCatching {
            val d = packageManager.getApplicationIcon(pkg)
            drawableToBitmap(d, 72)
        }.getOrNull() ?: return null
        synchronized(cacheLock) { appIconCache.put(pkg, bmp) }
        return bmp
    }

    private fun getCachedIconColor(pkg: String, iconBmp: Bitmap?): Int? {
        synchronized(cacheLock) { iconColorCache.get(pkg)?.let { return it.colorArgb } }
        val extracted = iconBmp?.let { extractDominantColorFromBitmap(it) }
        synchronized(cacheLock) { iconColorCache.put(pkg, CachedColorBox(extracted)) }
        return extracted
    }

    private fun extractDominantColorFromBitmap(bitmap: Bitmap): Int? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null

        val pixels = IntArray(w * h)
        try {
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            return null
        }

        val bucketCount = 24
        val bucketWeight = FloatArray(bucketCount)
        val bucketR = FloatArray(bucketCount)
        val bucketG = FloatArray(bucketCount)
        val bucketB = FloatArray(bucketCount)

        var fallbackCount = 0
        var fallbackR = 0L
        var fallbackG = 0L
        var fallbackB = 0L

        val hsv = FloatArray(3)
        val step = if (pixels.size > 4096) 2 else 1

        var i = 0
        while (i < pixels.size) {
            val px = pixels[i]
            i += step
            if (Color.alpha(px) < 128) continue

            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)

            Color.RGBToHSV(r, g, b, hsv)
            val sat = hsv[1]
            val value = hsv[2]

            if (sat >= 0.22f && value in 0.14f..0.96f) {
                val bucket = ((hsv[0] / 360f) * bucketCount).toInt().coerceIn(0, bucketCount - 1)
                val weight = (sat * sat) * (1f - abs(value - 0.58f) * 0.7f)
                bucketWeight[bucket] += weight
                bucketR[bucket] += r * weight
                bucketG[bucket] += g * weight
                bucketB[bucket] += b * weight
            } else if (value in 0.12f..0.90f) {
                fallbackCount++
                fallbackR += r
                fallbackG += g
                fallbackB += b
            }
        }

        var bestBucket = -1
        var bestWeight = 0f
        for (bIdx in 0 until bucketCount) {
            if (bucketWeight[bIdx] > bestWeight) {
                bestWeight = bucketWeight[bIdx]
                bestBucket = bIdx
            }
        }

        if (bestBucket >= 0 && bestWeight > 0.05f) {
            val r = (bucketR[bestBucket] / bestWeight).toInt().coerceIn(0, 255)
            val g = (bucketG[bestBucket] / bestWeight).toInt().coerceIn(0, 255)
            val b = (bucketB[bestBucket] / bestWeight).toInt().coerceIn(0, 255)
            return Color.rgb(r, g, b)
        }

        if (fallbackCount > 0) {
            val r = (fallbackR / fallbackCount).toInt().coerceIn(0, 255)
            val g = (fallbackG / fallbackCount).toInt().coerceIn(0, 255)
            val b = (fallbackB / fallbackCount).toInt().coerceIn(0, 255)
            return Color.rgb(r, g, b)
        }
        return null
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bmp
    }

    companion object {
        private const val TAG = "DashboardNotifService"
        private const val MIN_SYNC_INTERVAL_MS = 120L
    }
}
