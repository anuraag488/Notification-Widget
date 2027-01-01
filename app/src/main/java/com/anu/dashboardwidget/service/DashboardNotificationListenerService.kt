package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import android.widget.Toast
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.PendingIntentCompat
import com.anu.dashboardwidget.core.ScreenStateMonitor
import com.anu.dashboardwidget.core.SerializedIoQueue
import com.anu.dashboardwidget.core.SharedMainHandler
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationRuleEngine
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore
import com.anu.dashboardwidget.model.ActiveNotificationItem
import com.anu.dashboardwidget.model.MediaProgressInfo
import com.anu.dashboardwidget.model.NotificationRule
import com.anu.dashboardwidget.widget.DashboardWidgetUpdater
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

private sealed interface PendingDelta {
    data class Posted(val sbn: StatusBarNotification) : PendingDelta
    data class Removed(val groupId: Pair<String, String>? = null) : PendingDelta
}

private data class GroupEntryMeta(
    val key: String,
    val groupId: Pair<String, String>?,
    val isGroupSummary: Boolean
)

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

private class CachedColorBox(val colorArgb: Int?)

class DashboardNotificationListenerService : NotificationListenerService() {

    private val syncQueue = SerializedIoQueue()
    private val cacheLock = Any()
    private val appLabelCache = LruCache<String, String>(96)
    private val appIconCache = LruCache<String, Bitmap>(64)
    private val iconColorCache = LruCache<String, CachedColorBox>(96)

    // Lightweight metadata for all active notifications (avoids pinning full StatusBarNotification bitmaps in RAM)
    private val activeMetaByKey = LinkedHashMap<String, GroupEntryMeta>()
    // Full SBNs retained ONLY for group summaries (to re-parse if last child dismissed) and active media notifs
    private val retainedSbnByKey = LinkedHashMap<String, StatusBarNotification>()
    private val parsedByKey = LinkedHashMap<String, ParsedRecord>()
    private val pendingDeltas = ConcurrentHashMap<String, PendingDelta>()
    private val pendingMediaKeys: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val pendingCancelKeys = ConcurrentHashMap<String, Long>()
    private val processedFingerprints = ConcurrentHashMap<RuleActionFingerprint, Long>()
    private val mediaSessions = ConcurrentHashMap<String, ActiveMediaSessionHandle>()

    private val connectionEpoch = AtomicLong(0L)
    private val syncPending = AtomicBoolean(false)
    private val flushPending = AtomicBoolean(false)
    private val visualsDeferred = AtomicBoolean(false)
    private val mediaRefreshDeferred = AtomicBoolean(false)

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

    private fun scheduleMediaKeyUpdate(sbnKey: String, delayMs: Long = MEDIA_UPDATE_DEBOUNCE_MS) {
        pendingMediaKeys.add(sbnKey)
        if (!ScreenStateMonitor.isScreenOn(applicationContext)) {
            mediaRefreshDeferred.set(true)
            return
        }
        scheduleIncrementalFlush(delayMs)
    }

    private fun isProcessingNeeded(): Boolean {
        val persisted = SettingsStore.ensureLoaded(applicationContext)
        val settings = persisted.settings
        if (DashboardWidgetUpdater.anyWidgetShowsNotifications(applicationContext)) {
            return true
        }
        if (settings.notificationHistoryEnabled) return true
        if (settings.notificationRulesEnabled && persisted.notificationRules.any { it.enabled }) return true
        if (NotificationHub.isRulesPreviewActive) return true
        return false
    }

    private fun enterIdleLocked() {
        initialSyncDone = false
        visualsDeferred.set(false)
        mediaRefreshDeferred.set(false)
        clearAllMediaSessions()
        pendingDeltas.clear()
        pendingMediaKeys.clear()
        activeMetaByKey.clear()
        retainedSbnByKey.clear()
        parsedByKey.clear()
        synchronized(cacheLock) {
            appIconCache.evictAll()
            iconColorCache.evictAll()
        }
        if (NotificationHub.notifications.value.isNotEmpty()) {
            NotificationHub.publish(emptyList())
        } else {
            NotificationHub.clearBatchCache()
        }
    }

    internal fun checkIdleState() {
        if (isDestroyed || isProcessingNeeded()) return
        SharedMainHandler.removeCallbacks(syncTrigger)
        SharedMainHandler.removeCallbacks(flushTrigger)
        syncPending.set(false)
        flushPending.set(false)
        postSyncTask {
            if (!isDestroyed && !isProcessingNeeded()) {
                enterIdleLocked()
            }
        }
    }

    internal fun onScreenTurnedOn(): Boolean {
        if (!isConnected || isDestroyed || !isProcessingNeeded()) return false
        if (visualsDeferred.compareAndSet(true, false)) {
            mediaRefreshDeferred.set(false)
            scheduleSync(0L)
            return true
        }
        if (mediaRefreshDeferred.compareAndSet(true, false) || pendingMediaKeys.isNotEmpty()) {
            scheduleIncrementalFlush(0L)
            return true
        }
        return false
    }

    override fun onCreate() {
        super.onCreate()
        isDestroyed = false
        SettingsStore.ensureLoaded(applicationContext)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        syncPending.set(false)
        flushPending.set(false)
        pendingCancelKeys.clear()
        NotificationHub.activeService = this
        AppLogger.i(TAG, "Notification listener connected")
        scheduleSync(0L)
    }

    override fun onListenerDisconnected() {
        isConnected = false
        connectionEpoch.incrementAndGet()
        initialSyncDone = false
        syncPending.set(false)
        flushPending.set(false)
        visualsDeferred.set(false)
        mediaRefreshDeferred.set(false)
        clearAllMediaSessions()
        evictCaches()
        pendingDeltas.clear()
        pendingMediaKeys.clear()
        pendingCancelKeys.clear()
        SharedMainHandler.removeCallbacks(syncTrigger)
        SharedMainHandler.removeCallbacks(flushTrigger)
        if (NotificationHub.activeService === this) {
            NotificationHub.activeService = null
        }
        NotificationHub.publish(emptyList())
        val metaToClear = activeMetaByKey
        val sbnToClear = retainedSbnByKey
        val parsedToClear = parsedByKey
        syncQueue.execute {
            if (!isConnected) {
                metaToClear.clear()
                sbnToClear.clear()
                parsedToClear.clear()
            }
        }
        DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (!isConnected || isDestroyed || !isProcessingNeeded()) return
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
        if (!isProcessingNeeded()) {
            if (sbn != null) unregisterMediaSession(sbn.key)
            return
        }
        if (sbn == null) {
            scheduleSync(45L)
            return
        }
        pendingCancelKeys.remove(sbn.key)
        pendingMediaKeys.remove(sbn.key)
        unregisterMediaSession(sbn.key)
        val gid = if (!NotificationContentExtractor.isGroupSummary(sbn)) NotificationContentExtractor.groupIdOf(sbn) else null
        pendingDeltas[sbn.key] = PendingDelta.Removed(gid)
        scheduleIncrementalFlush(45L)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            evictCaches()
        }
    }

    override fun onDestroy() {
        isDestroyed = true
        isConnected = false
        syncPending.set(false)
        flushPending.set(false)
        visualsDeferred.set(false)
        mediaRefreshDeferred.set(false)
        connectionEpoch.incrementAndGet()
        clearAllMediaSessions()
        evictCaches()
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
        val metaToClear = activeMetaByKey
        val sbnToClear = retainedSbnByKey
        val parsedToClear = parsedByKey
        syncQueue.execute {
            metaToClear.clear()
            sbnToClear.clear()
            parsedToClear.clear()
        }
        super.onDestroy()
    }

    private fun evictCaches() {
        synchronized(cacheLock) {
            appLabelCache.evictAll()
            appIconCache.evictAll()
            iconColorCache.evictAll()
        }
    }

    internal fun onWidgetsDisabled() {
        visualsDeferred.set(false)
        mediaRefreshDeferred.set(false)
        clearAllMediaSessions()
        pendingMediaKeys.clear()
        synchronized(cacheLock) {
            appIconCache.evictAll()
            iconColorCache.evictAll()
        }
        postSyncTask {
            if (!isProcessingNeeded()) {
                enterIdleLocked()
                return@postSyncTask
            }
            retainedSbnByKey.entries.removeIf { !NotificationContentExtractor.isGroupSummary(it.value) }
            var strippedAny = false
            for ((key, rec) in parsedByKey.entries) {
                val it = rec.item
                val hasVisuals = it.appIconBitmap != null ||
                    it.largeIconBitmap != null ||
                    it.bigPictureBitmap != null ||
                    it.accentColorArgb != null ||
                    it.mediaProgress != null ||
                    it.progress != null ||
                    it.chronometer != null ||
                    it.contentView != null ||
                    it.messages.any { m -> m.senderAvatarBitmap != null || m.attachmentPreviewBitmap != null } ||
                    it.actions.any { act -> act.iconBitmap != null }
                if (hasVisuals) {
                    val lightActions = if (it.actions.any { act -> act.iconBitmap != null }) {
                        it.actions.map { act -> if (act.iconBitmap != null) act.copy(iconBitmap = null) else act }
                    } else {
                        it.actions
                    }
                    val lightMessages = if (it.messages.any { m -> m.senderAvatarBitmap != null || m.attachmentPreviewBitmap != null }) {
                        it.messages.map { m ->
                            if (m.senderAvatarBitmap != null || m.attachmentPreviewBitmap != null) {
                                m.copy(senderAvatarBitmap = null, attachmentPreviewBitmap = null)
                            } else {
                                m
                            }
                        }
                    } else {
                        it.messages
                    }
                    parsedByKey[key] = rec.copy(
                        item = it.copy(
                            formattedText = null,
                            appIconBitmap = null,
                            largeIconBitmap = null,
                            bigPictureBitmap = null,
                            accentColorArgb = null,
                            messages = lightMessages,
                            progress = null,
                            chronometer = null,
                            mediaProgress = null,
                            contentView = null,
                            actions = lightActions
                        )
                    )
                    strippedAny = true
                }
            }
            if (strippedAny && isConnected && !isDestroyed) {
                publishSnapshot()
            }
        }
    }

    internal fun findLiveContentIntent(key: String): PendingIntent? {
        mediaSessions[key]?.controller?.sessionActivity?.let { return it }
        val active = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
        val match = active.firstOrNull { it.key == key }
        match?.notification?.contentIntent?.let { return it }
        val gid = match?.let { NotificationContentExtractor.groupIdOf(it) }
        if (gid != null) {
            active.firstOrNull {
                NotificationContentExtractor.isGroupSummary(it) &&
                    NotificationContentExtractor.groupIdOf(it) == gid &&
                    it.notification?.contentIntent != null
            }?.notification?.contentIntent?.let { return it }
        }
        return null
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

    private fun purgeLocalKey(key: String) {
        activeMetaByKey.remove(key)
        retainedSbnByKey.remove(key)
        parsedByKey.remove(key)
        unregisterMediaSession(key)
    }

    private fun cancelOrphanedSummaries(
        groupIds: Set<Pair<String, String>>,
        liveList: List<StatusBarNotification>? = null
    ): Set<String> {
        if (groupIds.isEmpty()) return emptySet()
        val now = System.currentTimeMillis()
        val cancelled = linkedSetOf<String>()
        val source = liveList ?: retainedSbnByKey.values.toList()

        for (gid in groupIds) {
            val hasChild = if (liveList != null) {
                liveList.any { sbn ->
                    !pendingCancelKeys.containsKey(sbn.key) &&
                        !NotificationContentExtractor.isGroupSummary(sbn) &&
                        NotificationContentExtractor.groupIdOf(sbn) == gid
                }
            } else {
                hasActiveChild(gid)
            }
            if (hasChild) continue

            source.filter { sbn ->
                !pendingCancelKeys.containsKey(sbn.key) &&
                    NotificationContentExtractor.isGroupSummary(sbn) &&
                    NotificationContentExtractor.groupIdOf(sbn) == gid &&
                    sbn.isClearable &&
                    !NotificationContentExtractor.isOngoingNotification(sbn)
            }.forEach { summary ->
                pendingCancelKeys[summary.key] = now
                runQuietly { cancelNotification(summary.key) }
                purgeLocalKey(summary.key)
                cancelled.add(summary.key)
            }
        }
        return cancelled
    }

    internal fun dismissWithGroupCleanup(key: String) {
        pendingCancelKeys[key] = System.currentTimeMillis()
        NotificationHub.removeKeys(setOf(key))
        DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        postSyncTask {
            val rawList = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
            val target = rawList.firstOrNull { it.key == key }
            runQuietly { cancelNotification(key) }
            purgeLocalKey(key)

            val affected = linkedSetOf<Pair<String, String>>()
            if (target != null && !NotificationContentExtractor.isGroupSummary(target)) {
                NotificationContentExtractor.groupIdOf(target)?.let { affected.add(it) }
            }
            val orphaned = cancelOrphanedSummaries(affected, liveList = rawList)
            if (orphaned.isNotEmpty()) {
                NotificationHub.removeKeys(orphaned)
                DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
            }
        }
    }

    internal fun snoozeWithCleanup(key: String, durationMs: Long) {
        val safeMs = durationMs.coerceIn(60_000L, 24L * 60L * 60L * 1000L)
        pendingCancelKeys[key] = System.currentTimeMillis()
        NotificationHub.removeKeys(setOf(key))
        DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        postSyncTask {
            val rawList = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
            val target = rawList.firstOrNull { it.key == key }
            val ok = runCatching {
                snoozeNotification(key, safeMs)
                true
            }.onFailure { err ->
                AppLogger.w(TAG, "Failed to snooze $key", err)
                pendingCancelKeys.remove(key)
                scheduleSync(150L)
            }.getOrDefault(false)
            if (ok) {
                purgeLocalKey(key)
                val affected = linkedSetOf<Pair<String, String>>()
                if (target != null && !NotificationContentExtractor.isGroupSummary(target)) {
                    NotificationContentExtractor.groupIdOf(target)?.let { affected.add(it) }
                }
                val orphaned = cancelOrphanedSummaries(affected, liveList = rawList)
                if (orphaned.isNotEmpty()) {
                    NotificationHub.removeKeys(orphaned)
                    DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
                }
            }
        }
    }

    internal fun unsnoozeNow(key: String) {
        pendingCancelKeys.remove(key)
        postSyncTask {
            runQuietly { snoozeNotification(key, 100L) }
            scheduleSync(250L)
        }
    }

    internal fun clearAllClearableWithGroupCleanup(
        allowedPackages: Set<String>? = null,
        excludedPackages: Set<String> = emptySet()
    ) {
        postSyncTask {
            val now = System.currentTimeMillis()
            val rawList = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
            val keysToCancel = linkedSetOf<String>()
            val affectedGroups = linkedSetOf<Pair<String, String>>()
            rawList.forEach { sbn ->
                val matchesPkg = (allowedPackages == null || sbn.packageName in allowedPackages) &&
                    sbn.packageName !in excludedPackages
                if (matchesPkg &&
                    sbn.isClearable &&
                    !NotificationContentExtractor.isMediaNotification(sbn) &&
                    !NotificationContentExtractor.isOngoingNotification(sbn)
                ) {
                    keysToCancel.add(sbn.key)
                    pendingCancelKeys[sbn.key] = now
                    if (!NotificationContentExtractor.isGroupSummary(sbn)) {
                        NotificationContentExtractor.groupIdOf(sbn)?.let(affectedGroups::add)
                    }
                }
            }
            if (keysToCancel.isEmpty()) return@postSyncTask
            keysToCancel.forEach { k ->
                runQuietly { cancelNotification(k) }
                purgeLocalKey(k)
            }
            val orphanSummaries = if (affectedGroups.isNotEmpty()) {
                cancelOrphanedSummaries(affectedGroups, rawList)
            } else {
                emptySet()
            }
            NotificationHub.removeKeys(keysToCancel + orphanSummaries)
            DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        }
    }

    private fun trackSbn(sbn: StatusBarNotification, retainMediaSbn: Boolean = true) {
        val isSummary = NotificationContentExtractor.isGroupSummary(sbn)
        val isMedia = retainMediaSbn && NotificationContentExtractor.isMediaNotification(sbn)
        activeMetaByKey[sbn.key] = GroupEntryMeta(
            key = sbn.key,
            groupId = NotificationContentExtractor.groupIdOf(sbn),
            isGroupSummary = isSummary
        )
        if (isSummary || isMedia) {
            retainedSbnByKey[sbn.key] = sbn
        } else {
            retainedSbnByKey.remove(sbn.key)
        }
    }

    private fun syncAllInternal() {
        if (!isConnected || isDestroyed) return
        if (!isProcessingNeeded()) {
            enterIdleLocked()
            return
        }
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

        val persisted = SettingsStore.ensureLoaded(applicationContext)
        val settings = persisted.settings
        val rules = if (settings.notificationRulesEnabled) persisted.notificationRules else emptyList()
        val hasNotifWidget = DashboardWidgetUpdater.anyWidgetShowsNotifications(applicationContext)
        val includedPkgs = if (hasNotifWidget) DashboardWidgetUpdater.explicitlyIncludedPackages(applicationContext) else emptySet()
        val screenOn = ScreenStateMonitor.isScreenOn(applicationContext)
        val loadVisuals = hasNotifWidget && screenOn
        if (loadVisuals) {
            visualsDeferred.set(false)
            mediaRefreshDeferred.set(false)
        }
        val filtered = rawList.filterNot { pendingCancelKeys.containsKey(it.key) }
        activeMetaByKey.clear()
        retainedSbnByKey.clear()
        parsedByKey.clear()
        filtered.forEach { trackSbn(it, retainMediaSbn = hasNotifWidget) }

        val groupsWithChildren = filtered
            .asSequence()
            .filter { !NotificationContentExtractor.isGroupSummary(it) }
            .mapNotNull { NotificationContentExtractor.groupIdOf(it) }
            .toSet()
        val activeMediaKeys = HashSet<String>()
        val ruleHandledHistory = mutableListOf<ActiveNotificationItem>()
        val ruleMatchesByKey = HashMap<String, Pair<String, String>>()
        val ruleRemovedGroups = LinkedHashSet<Pair<String, String>>()

        filtered.forEach { sbn ->
            val gid = NotificationContentExtractor.groupIdOf(sbn)
            if (NotificationContentExtractor.isGroupSummary(sbn) && gid != null && gid in groupsWithChildren) return@forEach
            when (val outcome = parseSingle(sbn, settings.hideOngoingNotifications, rules, loadVisuals = loadVisuals, loadStandardActionIcons = settings.showNotificationActionIcons, showCustomContentViews = settings.showCustomContentViews, explicitlyIncludedPackages = includedPkgs)) {
                is ParseOutcome.Published -> {
                    parsedByKey[sbn.key] = outcome.record
                    if (hasNotifWidget && !screenOn) visualsDeferred.set(true)
                    if (outcome.record.item.isMedia && (!outcome.record.item.isRuleHiddenFromWidget || outcome.record.item.packageName in includedPkgs)) {
                        activeMediaKeys.add(sbn.key)
                    }
                    outcome.record.ruleMatch?.let { ruleMatchesByKey[sbn.key] = it }
                }
                is ParseOutcome.RuleHandled -> {
                    purgeLocalKey(sbn.key)
                    if (!NotificationContentExtractor.isGroupSummary(sbn) && gid != null) {
                        ruleRemovedGroups.add(gid)
                    }
                    outcome.ruleMatch?.let { ruleMatchesByKey[sbn.key] = it }
                    outcome.historyItem?.let { ruleHandledHistory.add(it) }
                }
                ParseOutcome.Ignore -> Unit
            }
        }
        if (ruleRemovedGroups.isNotEmpty()) {
            cancelOrphanedSummaries(ruleRemovedGroups)
        }
        initialSyncDone = true

        if (!hasNotifWidget) {
            clearAllMediaSessions()
        } else {
            mediaSessions.keys.toList().forEach { key ->
                if (key !in activeMediaKeys) unregisterMediaSession(key)
            }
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
            retentionDays = settings.notificationHistoryRetentionDays,
            allActiveKeys = activeKeys,
            ruleMatchesByKey = ruleMatchesByKey,
            dismissedItems = ruleHandledHistory
        )
        NotificationSnoozeStore.pruneExpiredOrReappeared(activeKeys, applicationContext)
        if (hasNotifWidget) {
            DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        }
    }

    private fun flushDeltasInternal() {
        if (!isConnected || isDestroyed) return
        if (!isProcessingNeeded()) {
            enterIdleLocked()
            return
        }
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
        pruneExpiredPendingCancels()
        if (posted.isEmpty() && removed.isEmpty() && drainedMedia.isEmpty()) return

        val persisted = SettingsStore.ensureLoaded(applicationContext)
        val settings = persisted.settings
        val rules = if (settings.notificationRulesEnabled) persisted.notificationRules else emptyList()
        val hasNotifWidget = DashboardWidgetUpdater.anyWidgetShowsNotifications(applicationContext)
        val includedPkgs = if (hasNotifWidget) DashboardWidgetUpdater.explicitlyIncludedPackages(applicationContext) else emptySet()
        val screenOn = ScreenStateMonitor.isScreenOn(applicationContext)
        val loadVisuals = hasNotifWidget && screenOn
        val affectedGroups = LinkedHashSet<Pair<String, String>>()
        val removedChildGroups = LinkedHashSet<Pair<String, String>>()
        val historyEligible = mutableListOf<ActiveNotificationItem>()
        val ruleHandledHistory = mutableListOf<ActiveNotificationItem>()
        val ruleMatchesByKey = HashMap<String, Pair<String, String>>()
        var changed = false

        removed.forEach { (key, gid) ->
            val oldMeta = activeMetaByKey.remove(key)
            retainedSbnByKey.remove(key)
            val oldParsed = parsedByKey.remove(key)
            unregisterMediaSession(key)
            if (oldMeta != null || oldParsed != null) changed = true
            val resolvedGid = gid ?: oldMeta?.takeIf { !it.isGroupSummary }?.groupId
            if (resolvedGid != null) {
                affectedGroups.add(resolvedGid)
                removedChildGroups.add(resolvedGid)
            }
        }

        posted.values.forEach { sbn ->
            val prevMeta = activeMetaByKey[sbn.key]
            trackSbn(sbn, retainMediaSbn = hasNotifWidget)
            val curGid = NotificationContentExtractor.groupIdOf(sbn)
            if (prevMeta != null && !prevMeta.isGroupSummary) {
                prevMeta.groupId?.takeIf { it != curGid }?.let {
                    affectedGroups.add(it)
                    removedChildGroups.add(it)
                }
            }
            if (!NotificationContentExtractor.isGroupSummary(sbn)) curGid?.let { affectedGroups.add(it) }
        }

        posted.values.forEach { sbn ->
            val gid = NotificationContentExtractor.groupIdOf(sbn)
            if (NotificationContentExtractor.isGroupSummary(sbn) && gid != null && hasActiveChild(gid)) {
                if (parsedByKey.remove(sbn.key) != null) changed = true
                unregisterMediaSession(sbn.key)
                return@forEach
            }
            when (val outcome = parseSingle(sbn, settings.hideOngoingNotifications, rules, loadVisuals = loadVisuals, loadStandardActionIcons = settings.showNotificationActionIcons, showCustomContentViews = settings.showCustomContentViews, explicitlyIncludedPackages = includedPkgs)) {
                is ParseOutcome.Published -> {
                    val rec = outcome.record
                    parsedByKey[sbn.key] = rec
                    if (hasNotifWidget && !screenOn) visualsDeferred.set(true)
                    if (!rec.item.isMedia || (rec.item.isRuleHiddenFromWidget && rec.item.packageName !in includedPkgs)) unregisterMediaSession(sbn.key)
                    rec.ruleMatch?.let { ruleMatchesByKey[sbn.key] = it }
                    if (!rec.skipHistory && !(settings.hideOngoingNotifications && (rec.item.isOngoing || !rec.item.isClearable))) {
                        historyEligible.add(rec.item)
                    }
                    changed = true
                }
                is ParseOutcome.RuleHandled -> {
                    val hadParsed = parsedByKey.containsKey(sbn.key)
                    purgeLocalKey(sbn.key)
                    if (hadParsed) changed = true
                    if (!NotificationContentExtractor.isGroupSummary(sbn) && gid != null) {
                        affectedGroups.add(gid)
                        removedChildGroups.add(gid)
                    }
                    outcome.ruleMatch?.let { ruleMatchesByKey[sbn.key] = it }
                    outcome.historyItem?.let { ruleHandledHistory.add(it) }
                }
                ParseOutcome.Ignore -> {
                    if (parsedByKey.remove(sbn.key) != null) changed = true
                    unregisterMediaSession(sbn.key)
                }
            }
        }

        // Clear any orphaned clearable group summaries left behind after their last child disappeared
        if (removedChildGroups.isNotEmpty()) {
            if (cancelOrphanedSummaries(removedChildGroups).isNotEmpty()) changed = true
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
                // Only non-clearable/ongoing summaries remain here (clearable orphans were cancelled above)
                retainedSbnByKey.values.filter { sbn ->
                    !pendingCancelKeys.containsKey(sbn.key) &&
                        NotificationContentExtractor.isGroupSummary(sbn) &&
                        NotificationContentExtractor.groupIdOf(sbn) == gid &&
                        sbn.key !in parsedByKey
                }.forEach { summarySbn ->
                    when (val outcome = parseSingle(summarySbn, settings.hideOngoingNotifications, rules, loadVisuals = loadVisuals, loadStandardActionIcons = settings.showNotificationActionIcons, showCustomContentViews = settings.showCustomContentViews, explicitlyIncludedPackages = includedPkgs)) {
                        is ParseOutcome.Published -> {
                            parsedByKey[summarySbn.key] = outcome.record
                            if (hasNotifWidget && !screenOn) visualsDeferred.set(true)
                            changed = true
                        }
                        is ParseOutcome.RuleHandled -> {
                            purgeLocalKey(summarySbn.key)
                            outcome.historyItem?.let { ruleHandledHistory.add(it) }
                        }
                        ParseOutcome.Ignore -> Unit
                    }
                }
            }
        }

        if (!hasNotifWidget) {
            clearAllMediaSessions()
        } else if (!screenOn) {
            if (drainedMedia.isNotEmpty()) {
                pendingMediaKeys.addAll(drainedMedia)
                mediaRefreshDeferred.set(true)
            }
        } else drainedMedia.forEach { key ->
            if (key in posted || key in removed) return@forEach
            val existing = parsedByKey[key] ?: return@forEach
            val rawSbn = retainedSbnByKey[key] ?: return@forEach
            if (!existing.item.isMedia) return@forEach
            val updatedProgress = extractMediaProgress(key, rawSbn.notification?.extras)
            val controllerMeta = mediaSessions[key]?.controller?.metadata
            val metaTitle = controllerMeta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
            val metaArtist = controllerMeta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty()
            val nextTitle = metaTitle.ifEmpty { existing.item.title }
            val nextText = metaArtist.ifEmpty { existing.item.text }
            val metadataChanged = nextTitle != existing.item.title || nextText != existing.item.text
            if (metadataChanged || hasSignificantMediaChange(existing.item.mediaProgress, updatedProgress)) {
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
                retentionDays = settings.notificationHistoryRetentionDays,
                allActiveKeys = activeKeys,
                ruleMatchesByKey = ruleMatchesByKey,
                dismissedItems = ruleHandledHistory
            )
        }
        if (posted.isNotEmpty()) {
            NotificationSnoozeStore.pruneExpiredOrReappeared(activeKeys, applicationContext)
        }
        if (changed && hasNotifWidget) {
            DashboardWidgetUpdater.requestNotificationsRefresh(applicationContext)
        }
    }

    private fun hasSignificantMediaChange(old: MediaProgressInfo?, new: MediaProgressInfo?): Boolean {
        if (old == null || new == null) return old != new
        if (old.isPlaying != new.isPlaying ||
            old.durationMs != new.durationMs ||
            old.isTimeBased != new.isTimeBased ||
            old.hasMediaController != new.hasMediaController ||
            old.supportedActions != new.supportedActions
        ) {
            return true
        }
        if (!new.isTimeBased) return old.positionMs != new.positionMs
        return abs(new.positionMs - old.positionMs) >= MEDIA_POSITION_REDRAW_THRESHOLD_MS
    }

    private fun parseSingle(
        sbn: StatusBarNotification,
        hideOngoingForHistory: Boolean,
        rules: List<NotificationRule>,
        loadVisuals: Boolean = true,
        loadStandardActionIcons: Boolean = true,
        showCustomContentViews: Boolean = true,
        explicitlyIncludedPackages: Set<String> = emptySet()
    ): ParseOutcome {
        if (sbn.packageName == packageName) return ParseOutcome.Ignore
        val notif = sbn.notification ?: return ParseOutcome.Ignore
        val extras = notif.extras

        // --- Phase 1: Lightweight metadata, text & rule evaluation (zero bitmap / codec work) ---
        val appName = getCachedAppLabel(sbn.packageName)
        val isOngoing = NotificationContentExtractor.isOngoingNotification(sbn)
        val isPromotedOngoing = NotificationContentExtractor.isPromotedOngoing(sbn)
        val isMedia = NotificationContentExtractor.isMediaNotification(sbn)
        val isColorized = extras?.getBoolean(Notification.EXTRA_COLORIZED, false) == true
        val showWhen = extras?.getBoolean(Notification.EXTRA_SHOW_WHEN, true) ?: true
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
            .ifEmpty { extras?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.trim().orEmpty() }
        val infoText = extras?.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()?.trim().orEmpty()
        val shortCriticalText = extras?.getCharSequence(NotificationContentExtractor.EXTRA_SHORT_CRITICAL_TEXT)
            ?.toString()?.trim().orEmpty()

        val ranking: android.service.notification.NotificationListenerService.Ranking? = runCatching {
            val map = currentRanking ?: return@runCatching null
            val r = android.service.notification.NotificationListenerService.Ranking()
            if (map.getRanking(sbn.key, r)) r else null
        }.getOrNull()
        val smartReplies = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ranking?.smartReplies
                ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                ?.distinct()
                ?.take(6)
                .orEmpty()
        } else {
            emptyList()
        }
        val smartActions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ranking?.smartActions.orEmpty()
        } else {
            emptyList()
        }

        val lightConversation = NotificationContentExtractor.extractMessagingConversation(
            context = applicationContext,
            extras = extras,
            sourcePkg = sbn.packageName,
            decodeVisuals = false,
            resolveMediaDuration = false
        )
        val (callInfo, callPersonIcon) = NotificationContentExtractor.extractCallInfo(notif, extras)
        val hasRawBigPic = extras != null && (
            extras.containsKey(Notification.EXTRA_PICTURE) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    extras.containsKey(Notification.EXTRA_PICTURE_ICON))
            )
        val isProgressStyle = !isMedia && NotificationContentExtractor.isProgressStyleNotification(extras)
        val hasRawProgress = !isMedia && extras != null && (
            extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false) ||
                extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0 ||
                isProgressStyle
            )
        val isProgressNotif = hasRawProgress || NotificationContentExtractor.isProgressNotification(notif, extras, isMedia)

        val hasCustomView = !isMedia && callInfo == null && NotificationContentViews.hasContentView(notif)
        // Media and calls keep their native rows.
        val useContentView = hasCustomView && showCustomContentViews

        val rawTitleExtra = extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim().orEmpty()
            .ifEmpty { extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty() }
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val plainText = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val textLines = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .orEmpty()
        val templateName = extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isInboxStyle = templateName.contains("InboxStyle", ignoreCase = true) || textLines.isNotEmpty()

        // Lightweight text fallback (RemoteViews setText actions / tickerText) so custom-view-only
        // notifications still populate History, keyword/OTP Rules, and budget-exhausted fallback rows.
        val fallbackLines = if (hasCustomView && rawTitleExtra.isBlank() && bigText.isBlank() && plainText.isBlank() && textLines.isEmpty() && lightConversation.messages.isEmpty()) {
            NotificationContentViews.extractFallbackLines(notif)
        } else {
            emptyList()
        }
        val rawTitle = rawTitleExtra.ifEmpty {
            if (fallbackLines.size > 1) fallbackLines.first() else ""
        }
        val fallbackBody = when {
            fallbackLines.size > 1 -> fallbackLines.drop(1).joinToString("\n")
            fallbackLines.size == 1 -> fallbackLines.first()
            else -> ""
        }

        val callerName = callInfo?.callerName?.takeIf { it.isNotBlank() }
        val resolvedTitle = when {
            lightConversation.conversationTitle.isNotBlank() -> lightConversation.conversationTitle
            rawTitle.isNotBlank() -> rawTitle
            callerName != null -> callerName
            else -> appName
        }

        fun resolveBodyText(conv: ParsedConversation): String = when {
            conv.messages.isNotEmpty() -> {
                NotificationContentExtractor.formatConversationMessages(
                    messages = conv.messages,
                    title = resolvedTitle,
                    isGroupConversation = conv.isGroup
                )
            }
            bigText.isNotBlank() -> bigText
            textLines.isNotEmpty() -> textLines.joinToString("\n")
            plainText.isNotBlank() -> plainText
            fallbackBody.isNotBlank() -> fallbackBody
            callInfo != null -> if (callInfo.isVideo) "Video call" else "Voice call"
            else -> ""
        }

        val lightBody = resolveBodyText(lightConversation)
        if (!useContentView && rawTitle.isBlank() && lightBody.isBlank() && !hasRawBigPic && !lightConversation.hasMediaAttachment && !isMedia && callInfo == null && !hasRawProgress) {
            return ParseOutcome.Ignore
        }

        val lightActions = NotificationContentExtractor.extractActions(
            context = applicationContext,
            notif = notif,
            sourcePkg = sbn.packageName,
            isMedia = isMedia,
            loadActionIcons = false,
            extraActions = smartActions
        )

        val safeTitle = resolvedTitle.ifBlank { appName }
        val ruleMatchBody = NotificationContentExtractor.extractRuleMatchText(lightConversation.messages, lightBody)
        val nowMs = System.currentTimeMillis()
        val matched = NotificationRuleEngine.matchingRules(
            rules = rules,
            packageName = sbn.packageName,
            title = safeTitle,
            text = ruleMatchBody,
            isOngoing = isOngoing,
            isMedia = isMedia,
            category = notif.category,
            nowMillis = nowMs
        )

        var forceInclude = false
        var hideFromWidget = false
        var pinned = false
        var highlightColor: Int? = null
        val isDownloadProgressNotif = isProgressNotif && NotificationContentExtractor.isDownloadProgressNotification(
            packageName = sbn.packageName,
            notif = notif,
            extras = extras,
            isMedia = isMedia,
            title = safeTitle,
            body = lightBody,
            subText = subText
        )
        var skipHistory = isDownloadProgressNotif
        var snoozeMins: Int? = null
        var autoDismiss = false
        val ruleSummary = matched.firstOrNull()?.let { r -> r.name to r.actionSummary() }

        for (rule in matched) {
            if (rule.actionIncludeInWidget) forceInclude = true
            if (rule.actionHideFromWidget) hideFromWidget = true
            if (rule.actionPinToTop) pinned = true
            if (rule.actionHighlight && highlightColor == null) highlightColor = rule.highlightColorArgb
            if (rule.actionSkipHistory) skipHistory = true

            if (rule.actionAutoCopyOtp) {
                val otp = NotificationRuleEngine.extractOtpCode(safeTitle, ruleMatchBody, allowBareDigitsFallback = true)
                if (otp != null && markFingerprintOnce(sbn.key, sbn.postTime, rule.id, "otp:$otp")) {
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
                val matchAction = lightActions.firstOrNull { !it.hasRemoteInput && it.title.contains(q, ignoreCase = true) }
                if (matchAction != null && markFingerprintOnce(sbn.key, sbn.postTime, rule.id, "tap:$q")) {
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

        val effectiveHidden = hideFromWidget && !forceInclude

        if (snoozeMins != null || autoDismiss) {
            val lightItem = ActiveNotificationItem(
                key = sbn.key,
                packageName = sbn.packageName,
                appName = appName,
                subText = subText,
                title = safeTitle,
                text = lightBody,
                postTime = sbn.postTime,
                isClearable = sbn.isClearable,
                isOngoing = isOngoing,
                isMedia = isMedia,
                category = notif.category,
                messages = lightConversation.messages,
                isGroupConversation = lightConversation.isGroup,
                callInfo = callInfo,
                actions = lightActions
            )
            if (snoozeMins != null) {
                val mins = snoozeMins
                val fp = matched.firstOrNull { it.actionSnooze }?.id ?: "snooze"
                if (markFingerprintOnce(lightItem.key, lightItem.postTime, fp, "snooze:$mins")) {
                    pendingCancelKeys[lightItem.key] = nowMs
                    runQuietly { snoozeNotification(lightItem.key, mins.toLong() * 60_000L) }
                    NotificationSnoozeStore.recordSnooze(lightItem, mins, applicationContext)
                }
                return ParseOutcome.RuleHandled(
                    historyItem = if (!skipHistory && !hideOngoingForHistory) lightItem
                    else lightItem.takeIf { !skipHistory && lightItem.isClearable && !lightItem.isOngoing },
                    ruleMatch = ruleSummary
                )
            }
            pendingCancelKeys[lightItem.key] = nowMs
            runQuietly { cancelNotification(lightItem.key) }
            return ParseOutcome.RuleHandled(
                historyItem = lightItem.takeIf { !skipHistory },
                ruleMatch = ruleSummary
            )
        }

        // --- Phase 2: Visual hydration ONLY if this notification will actually render on an active widget ---
        val willRenderOnWidget = loadVisuals && (!effectiveHidden || sbn.packageName in explicitlyIncludedPackages) && (
            !hideOngoingForHistory ||
                isMedia ||
                callInfo != null ||
                isPromotedOngoing ||
                (sbn.isClearable && !isOngoing) ||
                forceInclude
            )

        val extractedContentView = if (willRenderOnWidget && useContentView) {
            NotificationContentViews.extract(sbn.key, sbn.packageName, notif)
        } else {
            null
        }
        val usingCustomContent = extractedContentView != null
        // Preserve custom-view-only notifications arriving while screen is off so screen-on hydrates them.
        val deferredCustomContent = useContentView && !willRenderOnWidget

        val styleBigPic = if (willRenderOnWidget && !usingCustomContent && hasRawBigPic) {
            NotificationContentExtractor.extractBigPictureBitmap(applicationContext, extras, sbn.packageName)
        } else {
            null
        }
        val conversation = if (willRenderOnWidget && !usingCustomContent && lightConversation.messages.isNotEmpty()) {
            NotificationContentExtractor.extractMessagingConversation(
                context = applicationContext,
                extras = extras,
                sourcePkg = sbn.packageName,
                decodeVisuals = true,
                resolveMediaDuration = true
            )
        } else {
            lightConversation
        }
        val hasInlineChatPreview = conversation.messages.any { it.attachmentPreviewBitmap != null }
        val bigPictureBmp = if (hasInlineChatPreview) null else styleBigPic
        val body = if (conversation === lightConversation) lightBody else resolveBodyText(conversation)

        val chronometer = if (willRenderOnWidget) {
            NotificationContentExtractor.extractChronometerInfo(notif, extras)
        } else {
            null
        }
        val mediaProgress = if (willRenderOnWidget && isMedia) {
            extractMediaProgress(sbn.key, extras)
        } else {
            null
        }
        val mediaMeta = if (isMedia) mediaSessions[sbn.key]?.controller?.metadata else null
        val finalTitle = if (isMedia && rawTitle.isBlank()) {
            mediaMeta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty().ifBlank { safeTitle }
        } else {
            safeTitle
        }
        val finalBody = if (isMedia && body.isBlank()) {
            mediaMeta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty()
                .ifEmpty { mediaMeta?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty() }
        } else {
            body
        }
        if (!usingCustomContent && !deferredCustomContent && rawTitle.isBlank() && finalBody.isBlank() && conversation.messages.isEmpty() && bigPictureBmp == null && !isMedia && callInfo == null && !hasRawProgress) {
            return ParseOutcome.Ignore
        }

        val largeIconBmp = if (willRenderOnWidget && !usingCustomContent) {
            NotificationContentExtractor.extractLargeIconBitmap(
                context = applicationContext,
                notif = notif,
                callPersonIcon = callPersonIcon,
                sourcePkg = sbn.packageName,
                mediaMetadata = mediaMeta,
                senderPersonIcon = conversation.latestSenderIcon,
                hasBigPicture = bigPictureBmp != null
            )
        } else {
            null
        }

        val loadActionIconsForRow = isMedia || (loadStandardActionIcons && (extractedContentView == null || extractedContentView.isDecorated))
        val actions = if (willRenderOnWidget && loadActionIconsForRow && (!notif.actions.isNullOrEmpty() || smartActions.isNotEmpty())) {
            NotificationContentExtractor.extractActions(
                context = applicationContext,
                notif = notif,
                sourcePkg = sbn.packageName,
                isMedia = isMedia,
                loadActionIcons = true,
                extraActions = smartActions
            )
        } else {
            lightActions
        }
        val iconBmp = if (willRenderOnWidget) getCachedAppIconBitmap(sbn.packageName) else null

        val accentColorArgb: Int? = if (!willRenderOnWidget) {
            null
        } else {
            val rawNotifColor = notif.color
            if (rawNotifColor != Notification.COLOR_DEFAULT && Color.alpha(rawNotifColor) > 0) {
                0xFF000000.toInt() or (rawNotifColor and 0x00FFFFFF)
            } else {
                val mediaColor = if (isMedia) largeIconBmp?.let { NotificationContentExtractor.extractDominantColorFromBitmap(it) } else null
                mediaColor ?: getCachedIconColor(sbn.packageName, iconBmp)
            }
        }

        val progress = if (willRenderOnWidget && !usingCustomContent && hasRawProgress) {
            NotificationContentExtractor.extractNotificationProgress(
                context = applicationContext,
                extras = extras,
                sourcePkg = sbn.packageName,
                fallbackAccentColor = accentColorArgb ?: 0xFF5B9BFF.toInt()
            )
        } else {
            null
        }

        val formattedText = if (willRenderOnWidget && !usingCustomContent && conversation.messages.isEmpty()) {
            NotificationContentExtractor.extractFormattedBody(extras, isInboxStyle)
        } else {
            null
        }

        val item = ActiveNotificationItem(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            subText = subText,
            infoText = infoText,
            shortCriticalText = shortCriticalText,
            title = finalTitle,
            text = finalBody,
            formattedText = formattedText,
            postTime = sbn.postTime,
            showWhen = showWhen,
            isClearable = sbn.isClearable,
            isOngoing = isOngoing,
            isPromotedOngoing = isPromotedOngoing,
            isMedia = isMedia,
            isColorized = isColorized,
            isInboxStyle = isInboxStyle,
            category = notif.category,
            contentIntent = notif.contentIntent
                ?: (if (isMedia) runCatching { mediaSessions[sbn.key]?.controller?.sessionActivity }.getOrNull() else null)
                ?: NotificationContentExtractor.groupIdOf(sbn)?.let { gid ->
                    retainedSbnByKey.values.firstOrNull {
                        NotificationContentExtractor.isGroupSummary(it) &&
                            NotificationContentExtractor.groupIdOf(it) == gid &&
                            it.notification?.contentIntent != null
                    }?.notification?.contentIntent
                },
            appIconBitmap = iconBmp,
            largeIconBitmap = largeIconBmp,
            bigPictureBitmap = bigPictureBmp,
            accentColorArgb = accentColorArgb,
            messages = conversation.messages,
            isGroupConversation = conversation.isGroup,
            totalMessageCount = conversation.totalMessageCount,
            progress = progress,
            chronometer = chronometer,
            mediaProgress = mediaProgress,
            callInfo = callInfo,
            actions = actions,
            smartReplies = smartReplies,
            isRulePinned = pinned,
            ruleHighlightColorArgb = highlightColor,
            isRuleForceIncluded = forceInclude,
            isRuleHiddenFromWidget = effectiveHidden,
            contentView = extractedContentView
        )

        return ParseOutcome.Published(
            ParsedRecord(
                item = item,
                isGroupSummary = NotificationContentExtractor.isGroupSummary(sbn),
                groupId = NotificationContentExtractor.groupIdOf(sbn),
                skipHistory = skipHistory,
                ruleMatch = ruleSummary
            )
        )
    }

    private fun extractMediaProgress(sbnKey: String, extras: Bundle?): MediaProgressInfo? {
        val token = NotificationContentExtractor.getMediaTokenFromBundle(extras)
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
                        hasMediaController = true,
                        supportedActions = pb.actions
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
        val serviceRef = WeakReference(this)
        return runCatching {
            val controller = MediaController(applicationContext, token)
            val callback = object : MediaController.Callback() {
                private var lastState: Int = PlaybackState.STATE_NONE
                private var lastPosMs: Long = Long.MIN_VALUE
                private var lastDispatchedElapsedMs: Long = 0L

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    val svc = serviceRef.get() ?: return
                    val now = SystemClock.elapsedRealtime()
                    val newState = state?.state ?: PlaybackState.STATE_NONE
                    val newPos = state?.position ?: 0L
                    val stateChanged = newState != lastState
                    val posJumped = lastPosMs != Long.MIN_VALUE && abs(newPos - lastPosMs) >= MEDIA_POSITION_REDRAW_THRESHOLD_MS
                    val intervalElapsed = (now - lastDispatchedElapsedMs) >= MEDIA_POSITION_REDRAW_THRESHOLD_MS
                    if (stateChanged || posJumped || intervalElapsed) {
                        lastState = newState
                        lastPosMs = newPos
                        lastDispatchedElapsedMs = now
                        svc.scheduleMediaKeyUpdate(sbnKey, MEDIA_UPDATE_DEBOUNCE_MS)
                    }
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    serviceRef.get()?.scheduleMediaKeyUpdate(sbnKey, 150L)
                }

                override fun onSessionDestroyed() {
                    val svc = serviceRef.get() ?: return
                    svc.unregisterMediaSession(sbnKey)
                    svc.scheduleMediaKeyUpdate(sbnKey, 150L)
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

    private fun publishSnapshot(): List<ActiveNotificationItem> {
        val sorted = parsedByKey.values
            .asSequence()
            .filterNot { pendingCancelKeys.containsKey(it.item.key) }
            .map { it.item }
            .sortedWith(NotificationHub.NOTIFICATION_COMPARATOR)
            .toList()
        NotificationHub.publish(sorted)
        return sorted
    }

    private fun markFingerprintOnce(key: String, postTime: Long, ruleId: String, payload: String): Boolean {
        val now = System.currentTimeMillis()
        if (processedFingerprints.size > 128) {
            processedFingerprints.entries.removeIf { now - it.value > 15 * 60_000L }
        }
        val fp = RuleActionFingerprint(key, postTime, ruleId, payload)
        return processedFingerprints.putIfAbsent(fp, now) == null
    }

    private fun pruneExpiredPendingCancels() {
        val now = System.currentTimeMillis()
        pendingCancelKeys.entries.removeIf { now - it.value > 3_000L }
    }

    private fun hasActiveChild(gid: Pair<String, String>): Boolean =
        activeMetaByKey.values.any { !pendingCancelKeys.containsKey(it.key) && !it.isGroupSummary && it.groupId == gid }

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
            NotificationContentExtractor.drawableToSquareBitmap(d, 96)
        }.getOrNull() ?: return null
        synchronized(cacheLock) { appIconCache.put(pkg, bmp) }
        return bmp
    }

    private fun getCachedIconColor(pkg: String, iconBmp: Bitmap?): Int? {
        synchronized(cacheLock) { iconColorCache.get(pkg)?.let { return it.colorArgb } }
        val extracted = iconBmp?.let { NotificationContentExtractor.extractDominantColorFromBitmap(it) }
        synchronized(cacheLock) { iconColorCache.put(pkg, CachedColorBox(extracted)) }
        return extracted
    }

    companion object {
        private const val TAG = "DashboardNotifService"
        private const val MIN_SYNC_INTERVAL_MS = 120L
        private const val MEDIA_UPDATE_DEBOUNCE_MS = 400L
        private const val MEDIA_POSITION_REDRAW_THRESHOLD_MS = 10_000L
    }
}
