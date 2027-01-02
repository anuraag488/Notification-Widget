package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import com.anu.dashboardwidget.core.ScreenStateMonitor
import com.anu.dashboardwidget.core.SharedMainHandler
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.model.MediaProgressInfo
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private data class ActiveMediaSessionHandle(
    val token: MediaSession.Token,
    val controller: MediaController,
    val callback: MediaController.Callback
)

internal class NotificationMediaSessionManager(
    private val appContext: Context,
    private val isActive: () -> Boolean,
    private val currentEpoch: () -> Long,
    private val onSessionUpdate: (sbnKey: String, delayMs: Long) -> Unit
) {
    private val sessions = ConcurrentHashMap<String, ActiveMediaSessionHandle>()

    fun sessionActivity(key: String): PendingIntent? =
        runCatching { sessions[key]?.controller?.sessionActivity }.getOrNull()

    fun metadata(key: String): MediaMetadata? =
        runCatching { sessions[key]?.controller?.metadata }.getOrNull()

    fun performTransport(key: String, command: MediaTransportCommand): Boolean {
        val handle = sessions[key] ?: return false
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
            onSessionUpdate(key, 150L)
            true
        }.getOrDefault(false)
    }

    fun extractMediaProgress(sbnKey: String, extras: Bundle?): MediaProgressInfo? {
        val token = NotificationContentExtractor.getMediaTokenFromBundle(extras)
        if (token != null) {
            val handle = ensureHandle(sbnKey, token)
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

    fun hasSignificantChange(old: MediaProgressInfo?, new: MediaProgressInfo?): Boolean {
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

    fun retainOnly(activeMediaKeys: Set<String>) {
        sessions.keys.toList().forEach { key ->
            if (key !in activeMediaKeys) unregister(key)
        }
    }

    fun unregister(key: String) {
        sessions.remove(key)?.let { handle ->
            runQuietly { handle.controller.unregisterCallback(handle.callback) }
        }
    }

    fun clearAll() {
        sessions.keys.toList().forEach { unregister(it) }
    }

    private fun ensureHandle(sbnKey: String, token: MediaSession.Token): ActiveMediaSessionHandle? {
        val epochAtStart = currentEpoch()
        if (!isActive()) return null
        val existing = sessions[sbnKey]
        if (existing != null && existing.token == token) return existing
        if (existing != null) {
            sessions.remove(sbnKey, existing)
            runQuietly { existing.controller.unregisterCallback(existing.callback) }
        }
        return runCatching {
            val controller = MediaController(appContext, token)
            val callback = object : MediaController.Callback() {
                private var lastState: Int = PlaybackState.STATE_NONE
                private var lastPosMs: Long = Long.MIN_VALUE
                private var lastDispatchedElapsedMs: Long = 0L

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (!isActive()) return
                    if (!ScreenStateMonitor.isScreenOn(appContext)) {
                        onSessionUpdate(sbnKey, MEDIA_UPDATE_DEBOUNCE_MS)
                        return
                    }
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
                        onSessionUpdate(sbnKey, MEDIA_UPDATE_DEBOUNCE_MS)
                    }
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    if (isActive()) onSessionUpdate(sbnKey, 150L)
                }

                override fun onSessionDestroyed() {
                    unregister(sbnKey)
                    if (isActive()) onSessionUpdate(sbnKey, 150L)
                }
            }
            controller.registerCallback(callback, SharedMainHandler)
            val created = ActiveMediaSessionHandle(token, controller, callback)
            val prev = sessions.put(sbnKey, created)
            if (prev != null && prev !== created) {
                runQuietly { prev.controller.unregisterCallback(prev.callback) }
            }
            if (!isActive() || currentEpoch() != epochAtStart) {
                if (sessions.remove(sbnKey, created)) {
                    runQuietly { controller.unregisterCallback(callback) }
                }
                return@runCatching null
            }
            created
        }.getOrNull()
    }

    companion object {
        internal const val MEDIA_UPDATE_DEBOUNCE_MS = 400L
        internal const val MEDIA_POSITION_REDRAW_THRESHOLD_MS = 10_000L
    }
}
