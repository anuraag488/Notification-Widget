package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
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
import com.anu.dashboardwidget.model.MediaProgressInfo
import com.anu.dashboardwidget.model.NotificationActionItem
import com.anu.dashboardwidget.model.NotificationCallInfo
import com.anu.dashboardwidget.model.NotificationChronometerInfo
import com.anu.dashboardwidget.model.NotificationMessageItem
import com.anu.dashboardwidget.model.NotificationProgressInfo
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.model.WidgetThemeMode
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import kotlinx.coroutines.CancellationException
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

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

private data class ActiveMediaSessionHandle(
    val token: MediaSession.Token,
    val controller: MediaController,
    val callback: MediaController.Callback
)

private data class ParsedConversation(
    val messages: List<NotificationMessageItem>,
    val isGroup: Boolean,
    val conversationTitle: String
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
    private val pendingMediaKeys: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val pendingCancelKeys = ConcurrentHashMap<String, Long>()
    private val processedFingerprints = ConcurrentHashMap<RuleActionFingerprint, Long>()
    private val mediaSessions = ConcurrentHashMap<String, ActiveMediaSessionHandle>()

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
    private var lastNightMode: Int = Configuration.UI_MODE_NIGHT_UNDEFINED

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

    private fun scheduleMediaKeyUpdate(sbnKey: String, delayMs: Long = 120L) {
        pendingMediaKeys.add(sbnKey)
        scheduleIncrementalFlush(delayMs)
    }

    override fun onCreate() {
        super.onCreate()
        isDestroyed = false
        lastNightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        DashboardWidgetProvider.updateObservedSystemNightMode(lastNightMode)
        SettingsStore.ensureLoaded(applicationContext)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val currentNight = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (currentNight != lastNightMode) {
            lastNightMode = currentNight
            DashboardWidgetProvider.updateObservedSystemNightMode(currentNight)
            val settings = SettingsStore.ensureLoaded(applicationContext).settings
            if (settings.themeMode == WidgetThemeMode.SYSTEM) {
                DashboardWidgetUpdater.updateAllWidgets(applicationContext, notifyListDataChanged = true)
            }
        }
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
        clearAllMediaSessions()
        pendingDeltas.clear()
        pendingMediaKeys.clear()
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
        pendingMediaKeys.remove(sbn.key)
        unregisterMediaSession(sbn.key)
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
        clearAllMediaSessions()
        SharedMainHandler.removeCallbacks(syncTrigger)
        SharedMainHandler.removeCallbacks(flushTrigger)
        if (NotificationHub.activeService === this) {
            NotificationHub.activeService = null
            NotificationHub.publish(emptyList())
        }
        pendingDeltas.clear()
        pendingMediaKeys.clear()
        pendingCancelKeys.clear()
        processedFingerprints.clear()
        syncQueue.execute {
            rawActiveByKey.clear()
            parsedByKey.clear()
        }
        super.onDestroy()
    }

    internal fun performMediaTransport(key: String, command: MediaTransportCommand): Boolean {
        val handle = mediaSessions[key] ?: return false
        return runCatching {
            val controls = handle.controller.transportControls
            when (command) {
                MediaTransportCommand.PREVIOUS -> controls.skipToPrevious()
                MediaTransportCommand.NEXT -> controls.skipToNext()
                MediaTransportCommand.PLAY_PAUSE -> {
                    val state = handle.controller.playbackState?.state
                    if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
                        controls.pause()
                    } else {
                        controls.play()
                    }
                }
            }
            scheduleMediaKeyUpdate(key, 150L)
            true
        }.getOrDefault(false)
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
                unregisterMediaSession(k)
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
                unregisterMediaSession(key)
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
                unregisterMediaSession(k)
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
        pendingMediaKeys.clear()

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
        val activeMediaKeys = HashSet<String>()
        val ruleHandledHistory = mutableListOf<ActiveNotificationItem>()
        val ruleMatchesByKey = HashMap<String, Pair<String, String>>()

        filtered.forEach { sbn ->
            val gid = groupIdOf(sbn)
            if (isGroupSummary(sbn) && gid != null && gid in groupsWithChildren) return@forEach
            when (val outcome = parseSingle(sbn, settings.hideOngoingNotifications, rules)) {
                is ParseOutcome.Published -> {
                    parsedByKey[sbn.key] = outcome.record
                    if (outcome.record.item.isMedia) activeMediaKeys.add(sbn.key)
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

        mediaSessions.keys.toList().forEach { key ->
            if (key !in activeMediaKeys) unregisterMediaSession(key)
        }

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
        val drainedMedia = LinkedHashSet<String>()
        pendingMediaKeys.toList().forEach { key ->
            if (pendingMediaKeys.remove(key)) drainedMedia.add(key)
        }
        if (posted.isEmpty() && removed.isEmpty() && drainedMedia.isEmpty()) return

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
            unregisterMediaSession(key)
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
                unregisterMediaSession(sbn.key)
                return@forEach
            }
            when (val outcome = parseSingle(sbn, settings.hideOngoingNotifications, rules)) {
                is ParseOutcome.Published -> {
                    val rec = outcome.record
                    parsedByKey[sbn.key] = rec
                    if (!rec.item.isMedia) unregisterMediaSession(sbn.key)
                    rec.ruleMatch?.let { ruleMatchesByKey[sbn.key] = it }
                    if (!rec.skipHistory && !(settings.hideOngoingNotifications && (rec.item.isOngoing || !rec.item.isClearable))) {
                        historyEligible.add(rec.item)
                    }
                    changed = true
                }
                is ParseOutcome.RuleHandled -> {
                    rawActiveByKey.remove(sbn.key)
                    if (parsedByKey.remove(sbn.key) != null) changed = true
                    unregisterMediaSession(sbn.key)
                    outcome.ruleMatch?.let { ruleMatchesByKey[sbn.key] = it }
                    outcome.historyItem?.let { ruleHandledHistory.add(it) }
                }
                ParseOutcome.Ignore -> {
                    if (parsedByKey.remove(sbn.key) != null) changed = true
                    unregisterMediaSession(sbn.key)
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
                        unregisterMediaSession(k)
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

        // Refresh MediaProgressInfo & metadata for live media updates
        drainedMedia.forEach { key ->
            if (key in posted || key in removed) return@forEach
            val existing = parsedByKey[key] ?: return@forEach
            val rawSbn = rawActiveByKey[key] ?: return@forEach
            if (!existing.item.isMedia) return@forEach
            val updatedProgress = extractMediaProgress(key, rawSbn.notification?.extras)
            val controllerMeta = mediaSessions[key]?.controller?.metadata
            val metaTitle = controllerMeta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
            val metaArtist = controllerMeta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty()
            val nextTitle = metaTitle.ifEmpty { existing.item.title }
            val nextText = metaArtist.ifEmpty { existing.item.text }
            if (updatedProgress != existing.item.mediaProgress || nextTitle != existing.item.title || nextText != existing.item.text) {
                parsedByKey[key] = existing.copy(
                    item = existing.item.copy(
                        title = nextTitle,
                        text = nextText,
                        mediaProgress = updatedProgress
                    )
                )
                changed = true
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
        if (changed || removed.isNotEmpty() || posted.isNotEmpty() || drainedMedia.isNotEmpty()) {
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

        val appName = getCachedAppLabel(sbn.packageName)
        val isOngoing = isOngoingNotification(sbn)
        val isMedia = isMediaNotification(sbn)
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
            .ifEmpty { extras?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.trim().orEmpty() }

        val conversation = extractMessagingConversation(extras)
        val (callInfo, callPersonIcon) = extractCallInfo(notif, extras)
        val progress = if (!isMedia) extractNotificationProgress(extras) else null
        val chronometer = extractChronometerInfo(notif, extras)
        val mediaProgress = if (isMedia) extractMediaProgress(sbn.key, extras) else null

        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim().orEmpty()
            .ifEmpty { extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty() }
        val resolvedTitle = when {
            conversation.conversationTitle.isNotBlank() -> conversation.conversationTitle
            rawTitle.isNotBlank() -> rawTitle
            !callInfo?.callerName.isNullOrBlank() -> callInfo!!.callerName!!
            else -> appName
        }

        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val plainText = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val textLines = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .orEmpty()

        val body = when {
            conversation.messages.isNotEmpty() -> {
                conversation.messages.joinToString("\n") { msg ->
                    if (msg.sender.isNotBlank() && (conversation.isGroup || msg.isFromSelf || !msg.sender.equals(resolvedTitle, true))) {
                        "${msg.sender}: ${msg.text}"
                    } else {
                        msg.text
                    }
                }
            }
            bigText.isNotBlank() -> bigText
            textLines.isNotEmpty() -> textLines.joinToString("\n")
            plainText.isNotBlank() -> plainText
            callInfo != null -> if (callInfo.isVideo) "Video call" else "Voice call"
            else -> ""
        }

        val bigPictureBmp = extractBigPictureBitmap(extras, sbn.packageName, MAX_BIG_PICTURE_PX)
        val largeIconBmp = extractLargeIconBitmap(notif, extras, callPersonIcon, sbn.packageName, isMedia, sbn.key)
            ?.takeIf { bigPictureBmp == null }

        if (rawTitle.isBlank() && body.isBlank() && bigPictureBmp == null && !isMedia && callInfo == null && progress == null) {
            return ParseOutcome.Ignore
        }

        val actions = extractActions(notif, sbn.packageName, isMedia)
        val iconBmp = getCachedAppIconBitmap(sbn.packageName)

        // Resolve notification color; fall back to media album art or app icon dominant color
        val rawNotifColor = notif.color
        val accentColorArgb: Int? = if (
            rawNotifColor != Notification.COLOR_DEFAULT &&
            Color.alpha(rawNotifColor) > 0
        ) {
            0xFF000000.toInt() or (rawNotifColor and 0x00FFFFFF)
        } else {
            val mediaColor = if (isMedia) largeIconBmp?.let { extractDominantColorFromBitmap(it) } else null
            mediaColor ?: getCachedIconColor(sbn.packageName, iconBmp)
        }

        val item = ActiveNotificationItem(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            subText = subText,
            title = resolvedTitle.ifBlank { appName },
            text = body,
            postTime = sbn.postTime,
            isClearable = sbn.isClearable,
            isOngoing = isOngoing,
            isMedia = isMedia,
            category = notif.category,
            contentIntent = notif.contentIntent,
            appIconBitmap = iconBmp,
            largeIconBitmap = largeIconBmp,
            bigPictureBitmap = bigPictureBmp,
            accentColorArgb = accentColorArgb,
            messages = conversation.messages,
            isGroupConversation = conversation.isGroup,
            progress = progress,
            chronometer = chronometer,
            mediaProgress = mediaProgress,
            callInfo = callInfo,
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

            if (rule.actionSnooze && snoozeMins == null && !isMedia && callInfo == null) {
                snoozeMins = rule.snoozeDurationMinutes
            }
            if (rule.actionAutoDismiss && sbn.isClearable && !isOngoing && !isMedia && callInfo == null) {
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

    private fun extractMessagingConversation(extras: Bundle?): ParsedConversation {
        if (extras == null) return ParsedConversation(emptyList(), false, "")
        val primary = getParcelableArrayCompat(extras, Notification.EXTRA_MESSAGES)
        val raw = if (!primary.isNullOrEmpty()) {
            primary
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getParcelableArrayCompat(extras, Notification.EXTRA_HISTORIC_MESSAGES)
        } else {
            null
        }
        if (raw.isNullOrEmpty()) return ParsedConversation(emptyList(), false, "")

        val selfPerson = getPersonFromBundle(extras, Notification.EXTRA_MESSAGING_PERSON)
        val selfName = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            selfPerson?.name?.toString()?.trim().orEmpty()
        } else {
            ""
        }).ifEmpty {
            @Suppress("DEPRECATION")
            extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME)?.toString()?.trim().orEmpty()
        }

        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val isGroup = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, convTitle.isNotEmpty())
        } else {
            convTitle.isNotEmpty()
        }

        val messages = raw
            .mapNotNull { it as? Bundle }
            .takeLast(MAX_PARSED_MESSAGES)
            .mapNotNull { b ->
                val text = b.getCharSequence("text")?.toString()?.trim().orEmpty()
                val mime = b.getString("type")?.trim().orEmpty()
                val uri = getUriFromBundle(b, "uri")
                val attachLabel = formatAttachmentLabel(mime, uri)
                val body = when {
                    text.isNotEmpty() && attachLabel != null -> "$text $attachLabel"
                    text.isNotEmpty() -> text
                    attachLabel != null -> attachLabel
                    else -> return@mapNotNull null
                }
                val msgPerson = getPersonFromBundle(b, "sender_person")
                val rawSender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    msgPerson?.name?.toString()?.trim()
                        ?: b.getCharSequence("sender")?.toString()?.trim()
                } else {
                    b.getCharSequence("sender")?.toString()?.trim()
                }.orEmpty()

                val isFromSelf = when {
                    msgPerson == null && rawSender.isEmpty() -> true
                    selfPerson != null && msgPerson != null && isSamePerson(selfPerson, msgPerson) -> true
                    selfName.isNotEmpty() && rawSender.equals(selfName, ignoreCase = true) -> true
                    else -> false
                }
                NotificationMessageItem(
                    sender = if (isFromSelf) "You" else rawSender,
                    text = body,
                    timestampMillis = b.getLong("time", 0L).coerceAtLeast(0L),
                    isFromSelf = isFromSelf
                )
            }
        return ParsedConversation(messages = messages, isGroup = isGroup, conversationTitle = convTitle)
    }

    private fun formatAttachmentLabel(mime: String, uri: Uri?): String? {
        if (mime.isEmpty() && uri == null) return null
        val lower = mime.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("image/") -> "[Photo]"
            lower.startsWith("video/") -> "[Video]"
            lower.startsWith("audio/") -> "[Audio]"
            mime.isNotEmpty() || uri != null -> "[Attachment]"
            else -> null
        }
    }

    private fun isSamePerson(a: Person, b: Person): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val kA = a.key?.trim().orEmpty()
        val kB = b.key?.trim().orEmpty()
        if (kA.isNotEmpty() && kB.isNotEmpty()) return kA == kB
        val uA = a.uri?.trim().orEmpty()
        val uB = b.uri?.trim().orEmpty()
        if (uA.isNotEmpty() && uB.isNotEmpty()) return uA == uB
        val nA = a.name?.toString()?.trim().orEmpty()
        val nB = b.name?.toString()?.trim().orEmpty()
        return nA.isNotEmpty() && nA.equals(nB, ignoreCase = true)
    }

    private fun extractNotificationProgress(extras: Bundle?): NotificationProgressInfo? {
        if (extras == null) return null
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val maxVal = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val progVal = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        if (indeterminate) {
            return NotificationProgressInfo(progress = 0, max = 100, indeterminate = true)
        }
        if (maxVal > 0 && progVal >= 0) {
            return NotificationProgressInfo(progress = progVal.coerceIn(0, maxVal), max = maxVal, indeterminate = false)
        }
        return null
    }

    private fun extractChronometerInfo(notification: Notification, extras: Bundle?): NotificationChronometerInfo? {
        if (extras == null) return null
        if (!extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) return null
        val baseWhen = notification.`when`
        if (baseWhen <= 0L) return null
        val isCountDown = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)
        return NotificationChronometerInfo(baseWhenMillis = baseWhen, isCountDown = isCountDown)
    }

    private fun extractCallInfo(notification: Notification, extras: Bundle?): Pair<NotificationCallInfo?, Icon?> {
        if (extras == null) return null to null
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isCallStyle = template.contains("CallStyle", ignoreCase = true)
        val isCallCat = notification.category == Notification.CATEGORY_CALL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val answer = getPendingIntentFromBundle(extras, Notification.EXTRA_ANSWER_INTENT)
            val decline = getPendingIntentFromBundle(extras, Notification.EXTRA_DECLINE_INTENT)
            val hangUp = getPendingIntentFromBundle(extras, Notification.EXTRA_HANG_UP_INTENT)
            val person = getPersonFromBundle(extras, Notification.EXTRA_CALL_PERSON)
            val isVideo = extras.getBoolean(Notification.EXTRA_CALL_IS_VIDEO, false)
            if (isCallStyle || isCallCat || answer != null || decline != null || hangUp != null) {
                return NotificationCallInfo(
                    isVideo = isVideo,
                    callerName = person?.name?.toString()?.trim()?.takeIf { it.isNotEmpty() },
                    answerIntent = answer,
                    declineIntent = decline,
                    hangUpIntent = hangUp
                ) to person?.icon
            }
        } else if (isCallStyle || isCallCat) {
            return NotificationCallInfo() to null
        }
        return null to null
    }

    private fun extractMediaProgress(sbnKey: String, extras: Bundle?): MediaProgressInfo? {
        val token = getMediaTokenFromBundle(extras)
        if (token != null) {
            val handle = ensureMediaSessionHandle(sbnKey, token)
            if (handle != null) {
                val duration = runCatching {
                    handle.controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                }.getOrDefault(0L).coerceAtLeast(0L)
                val pb = runCatching { handle.controller.playbackState }.getOrNull()
                if (pb != null) {
                    val isPlaying = pb.state == PlaybackState.STATE_PLAYING || pb.state == PlaybackState.STATE_BUFFERING
                    val hasDuration = duration > 0L && pb.position >= 0L
                    val speed = if (hasDuration && pb.state == PlaybackState.STATE_PLAYING) {
                        pb.playbackSpeed.takeIf { it > 0f } ?: 1f
                    } else {
                        0f
                    }
                    val updateTime = pb.lastPositionUpdateTime.takeIf { it > 0L } ?: SystemClock.elapsedRealtime()
                    return MediaProgressInfo(
                        positionMs = if (hasDuration) pb.position.coerceIn(0L, duration) else 0L,
                        durationMs = if (hasDuration) duration else 0L,
                        playbackSpeed = speed,
                        updateTimeElapsedMs = updateTime,
                        isPlaying = isPlaying,
                        isTimeBased = hasDuration,
                        hasMediaController = true
                    )
                }
                return MediaProgressInfo(
                    positionMs = 0L,
                    durationMs = duration,
                    isPlaying = false,
                    isTimeBased = duration > 0L,
                    hasMediaController = true
                )
            }
        }
        if (extras != null) {
            val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
            val maxVal = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
            val progVal = extras.getInt(Notification.EXTRA_PROGRESS, -1)
            if (!indeterminate && maxVal > 0 && progVal in 0..maxVal) {
                return MediaProgressInfo(
                    positionMs = progVal.toLong(),
                    durationMs = maxVal.toLong(),
                    isPlaying = false,
                    isTimeBased = false,
                    hasMediaController = false
                )
            }
        }
        return null
    }

    private fun ensureMediaSessionHandle(sbnKey: String, token: MediaSession.Token): ActiveMediaSessionHandle? {
        val epochAtStart = connectionEpoch.get()
        if (isDestroyed || NotificationHub.activeService !== this) return null
        val existing = mediaSessions[sbnKey]
        if (existing != null && existing.token == token) return existing
        if (existing != null) {
            mediaSessions.remove(sbnKey, existing)
            runQuietly { existing.controller.unregisterCallback(existing.callback) }
        }
        return runCatching {
            val controller = MediaController(applicationContext, token)
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    scheduleMediaKeyUpdate(sbnKey, 120L)
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    scheduleMediaKeyUpdate(sbnKey, 120L)
                }

                override fun onSessionDestroyed() {
                    unregisterMediaSession(sbnKey)
                    scheduleMediaKeyUpdate(sbnKey, 120L)
                }
            }
            controller.registerCallback(callback, SharedMainHandler)
            val created = ActiveMediaSessionHandle(token, controller, callback)
            val prev = mediaSessions.put(sbnKey, created)
            if (prev != null && prev !== created) {
                runQuietly { prev.controller.unregisterCallback(prev.callback) }
            }
            if (isDestroyed || NotificationHub.activeService !== this || connectionEpoch.get() != epochAtStart) {
                if (mediaSessions.remove(sbnKey, created)) {
                    runQuietly { controller.unregisterCallback(callback) }
                }
                return@runCatching null
            }
            created
        }.getOrNull()
    }

    private fun unregisterMediaSession(key: String) {
        mediaSessions.remove(key)?.let { handle ->
            runQuietly { handle.controller.unregisterCallback(handle.callback) }
        }
    }

    private fun clearAllMediaSessions() {
        mediaSessions.keys.toList().forEach { unregisterMediaSession(it) }
    }

    private fun extractLargeIconBitmap(
        notif: Notification,
        extras: Bundle?,
        callPersonIcon: Icon?,
        sourcePkg: String,
        isMedia: Boolean,
        sbnKey: String
    ): Bitmap? {
        if (callPersonIcon != null) {
            loadIconBitmapScaled(callPersonIcon, sourcePkg, MAX_LARGE_ICON_PX)?.let { return it }
        }
        notif.getLargeIcon()?.let { icon ->
            loadIconBitmapScaled(icon, sourcePkg, MAX_LARGE_ICON_PX)?.let { return it }
        }
        if (isMedia) {
            val meta = mediaSessions[sbnKey]?.controller?.metadata
            val art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            if (art != null && !art.isRecycled) {
                return scaleBitmapPreservingAspect(art, MAX_LARGE_ICON_PX)
            }
        }
        if (extras != null) {
            @Suppress("DEPRECATION")
            val legacy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_LARGE_ICON, Bitmap::class.java)
            } else {
                extras.getParcelable(Notification.EXTRA_LARGE_ICON) as? Bitmap
            }
            if (legacy != null && !legacy.isRecycled) {
                return scaleBitmapPreservingAspect(legacy, MAX_LARGE_ICON_PX)
            }
        }
        return null
    }

    private fun extractBigPictureBitmap(extras: Bundle?, sourcePkg: String, maxDimPx: Int): Bitmap? {
        if (extras == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val picIcon: Icon? = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    extras.getParcelable(Notification.EXTRA_PICTURE_ICON, Icon::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    extras.getParcelable(Notification.EXTRA_PICTURE_ICON) as? Icon
                }
            }.getOrNull()
            if (picIcon != null) {
                loadIconBitmapScaled(picIcon, sourcePkg, maxDimPx)?.let { return it }
            }
        }
        val rawPic: Any? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java)
                    ?: extras.getParcelable(Notification.EXTRA_PICTURE, Icon::class.java)
                    ?: extras.getParcelable(Notification.EXTRA_PICTURE, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.get(Notification.EXTRA_PICTURE)
            }
        }.getOrNull()
        return when (rawPic) {
            is Bitmap -> if (!rawPic.isRecycled) scaleBitmapPreservingAspect(rawPic, maxDimPx) else null
            is Icon -> loadIconBitmapScaled(rawPic, sourcePkg, maxDimPx)
            is Uri -> decodeSafeUriBitmap(rawPic, maxDimPx)
            else -> null
        }
    }

    private fun loadIconBitmapScaled(icon: Icon, sourcePkg: String, maxDimPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val type = runCatching { icon.type }.getOrDefault(-1)
            if (type == Icon.TYPE_URI || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && type == Icon.TYPE_URI_ADAPTIVE_BITMAP)) {
                val uri = runCatching { icon.uri }.getOrNull()
                if (uri != null) {
                    decodeSafeUriBitmap(uri, maxDimPx)?.let { return it }
                }
            }
            if (type == Icon.TYPE_RESOURCE) {
                val resId = runCatching { icon.resId }.getOrDefault(0)
                val resPkg = runCatching { icon.resPackage }.getOrNull().orEmpty().ifBlank { sourcePkg }
                if (resId != 0 && resPkg.isNotBlank()) {
                    val bmp = runCatching {
                        val res = packageManager.getResourcesForApplication(resPkg)
                        res.getDrawable(resId, null)?.let { drawableToBitmapPreservingAspect(it, maxDimPx) }
                    }.getOrNull()
                    if (bmp != null) return bmp
                }
            }
        }
        return runCatching {
            icon.loadDrawable(applicationContext)?.let { drawableToBitmapPreservingAspect(it, maxDimPx) }
        }.getOrNull()
    }

    private fun decodeSafeUriBitmap(uri: Uri, maxDimPx: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching null
        var sample = 1
        while ((opts.outWidth / sample) > maxDimPx * 2 || (opts.outHeight / sample) > maxDimPx * 2) {
            sample *= 2
        }
        val decOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decOpts) }
            ?: return@runCatching null
        val scaled = scaleBitmapPreservingAspect(decoded, maxDimPx)
        if (scaled !== decoded && !decoded.isRecycled) decoded.recycle()
        scaled
    }.getOrNull()

    private fun drawableToBitmapPreservingAspect(drawable: Drawable, maxDimPx: Int): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return scaleBitmapPreservingAspect(drawable.bitmap, maxDimPx)
        }
        val intrW = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxDimPx
        val intrH = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxDimPx
        val scale = (maxDimPx.toFloat() / max(intrW, intrH).toFloat()).coerceAtMost(1f)
        val outW = (intrW * scale).roundToInt().coerceAtLeast(1)
        val outH = (intrH * scale).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, outW, outH)
        drawable.draw(canvas)
        return bmp
    }

    private fun scaleBitmapPreservingAspect(src: Bitmap, maxDimPx: Int): Bitmap? {
        val safeSrc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && src.config == Bitmap.Config.HARDWARE) {
            src.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        } else {
            src
        }
        val w = safeSrc.width
        val h = safeSrc.height
        if (w <= 0 || h <= 0) return null
        val longest = max(w, h)
        if (longest <= maxDimPx) {
            return if (safeSrc === src) safeSrc.copy(Bitmap.Config.ARGB_8888, false) else safeSrc
        }
        val scale = maxDimPx.toFloat() / longest.toFloat()
        val targetW = (w * scale).roundToInt().coerceAtLeast(1)
        val targetH = (h * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(safeSrc, targetW, targetH, true)
        if (safeSrc !== src && safeSrc !== scaled && !safeSrc.isRecycled) safeSrc.recycle()
        return scaled
    }

    private fun getParcelableArrayCompat(extras: Bundle, key: String): Array<out Parcelable>? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(key, Parcelable::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(key)
        }
    }.getOrNull()

    private fun getPersonFromBundle(bundle: Bundle, key: String): Person? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                bundle.getParcelable(key, Person::class.java)
            } else {
                @Suppress("DEPRECATION")
                bundle.getParcelable(key) as? Person
            }
        }.getOrNull()
    }

    private fun getUriFromBundle(bundle: Bundle, key: String): Uri? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            bundle.getParcelable(key, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            bundle.getParcelable(key) as? Uri
        }
    }.getOrNull()

    private fun getPendingIntentFromBundle(extras: Bundle, key: String): PendingIntent? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(key, PendingIntent::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable(key) as? PendingIntent
        }
    }.getOrNull()

    private fun getMediaTokenFromBundle(extras: Bundle?): MediaSession.Token? {
        if (extras == null) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelable(Notification.EXTRA_MEDIA_SESSION) as? MediaSession.Token
            }
        }.getOrNull()
    }

    private fun extractActions(
        notif: Notification,
        sourcePkg: String,
        isMedia: Boolean
    ): List<NotificationActionItem> {
        val raw = notif.actions ?: return emptyList()
        return raw.mapNotNull { act ->
            val pi = act.actionIntent ?: return@mapNotNull null
            val title = act.title?.toString()?.trim().orEmpty()
            val remoteInputs = act.remoteInputs?.toList().orEmpty()
            val actIcon = act.getIcon()
            val iconBmp = if (isMedia && actIcon != null) {
                loadIconBitmapScaled(actIcon, sourcePkg, 64)
            } else {
                null
            }
            if (title.isEmpty() && remoteInputs.isEmpty() && iconBmp == null) return@mapNotNull null
            val placeholder = remoteInputs.firstOrNull()?.label?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            NotificationActionItem(
                title = title.ifEmpty { if (remoteInputs.isNotEmpty()) "Reply" else "" },
                actionIntent = pi,
                remoteInputs = remoteInputs,
                replyPlaceholder = placeholder,
                iconBitmap = iconBmp
            )
        }.take(6)
    }

    private fun publishSnapshot(): List<ActiveNotificationItem> {
        val sorted = parsedByKey.values
            .asSequence()
            .filterNot { pendingCancelKeys.containsKey(it.item.key) }
            .map { it.item }
            .sortedWith(
                compareByDescending<ActiveNotificationItem> { it.callInfo != null }
                    .thenByDescending { it.isRulePinned }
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
        val n = sbn.notification ?: return false
        val extras = n.extras
        val template = extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        return (extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) ||
            n.category == Notification.CATEGORY_TRANSPORT ||
            template.contains("MediaStyle", ignoreCase = true)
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
            drawableToBitmap(d, 96)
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
        private const val MAX_PARSED_MESSAGES = 12
        private const val MAX_LARGE_ICON_PX = 96
        private const val MAX_BIG_PICTURE_PX = 360
    }
}
