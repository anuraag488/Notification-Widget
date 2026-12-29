package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Parcel
import android.os.Parcelable
import android.widget.RemoteViews
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.model.NotificationContentView
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Prepares an app's custom notification layout for use inside a widget list row.
 *
 * Collection items ignore PendingIntent clicks, so each one is recorded in
 * [NotificationContentView.clicks] and replaced with a fill-in intent that names it by index.
 * This reads private RemoteViews fields. If a platform release blocks that, the layout is still
 * shown, though any untouched child PendingIntent listeners inside it may consume taps instead of
 * bubbling to the row.
 */
internal object NotificationContentViews {
    private const val TAG = "NotificationContentViews"
    private const val CLICK_ACTION = "android.widget.RemoteViews\$SetOnClickResponse"
    private const val ADD_VIEW_ACTION = "android.widget.RemoteViews\$ViewGroupActionAdd"
    private const val REFLECTION_ACTION = "android.widget.RemoteViews\$ReflectionAction"
    private const val MAX_DEPTH = 8
    private const val MAX_PARCEL_BYTES = 250_000
    private const val MAX_FALLBACK_LINES = 6

    private val VARIANT_SINGLE_FIELDS = arrayOf("mLandscape", "mPortrait")

    fun hasContentView(notification: Notification): Boolean =
        @Suppress("DEPRECATION")
        (notification.bigContentView != null || notification.contentView != null)

    fun isDecoratedCustomView(notification: Notification): Boolean =
        notification.extras?.getString(Notification.EXTRA_TEMPLATE)
            .orEmpty()
            .contains("DecoratedCustomViewStyle", ignoreCase = true)

    fun copyRemoteViews(source: RemoteViews): RemoteViews =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RemoteViews(source)
        } else {
            @Suppress("DEPRECATION")
            source.clone()
        }

    /**
     * Extracts text strings for History and Rules without inflating Views on a background thread.
     * Falls back to [Notification.tickerText] if RemoteViews action inspection yields nothing.
     */
    fun extractFallbackLines(notification: Notification): List<String> {
        val lines = LinkedHashSet<String>()
        @Suppress("DEPRECATION")
        val primary = notification.bigContentView ?: notification.contentView
        if (primary != null) {
            val visited = Collections.newSetFromMap(IdentityHashMap<RemoteViews, Boolean>())
            runCatching { collectActionText(primary, lines, visited, depth = 0) }
        }
        if (lines.isEmpty()) {
            notification.tickerText?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { lines.add(it) }
        }
        return lines.toList()
    }

    fun extract(
        key: String,
        packageName: String,
        notification: Notification
    ): NotificationContentView? {
        @Suppress("DEPRECATION")
        val candidates = buildList {
            notification.bigContentView?.let(::add)
            notification.contentView?.let { cv ->
                if (none { it === cv }) add(cv)
            }
        }
        if (candidates.isEmpty()) return null

        val decorated = isDecoratedCustomView(notification)
        for (source in candidates) {
            val views = runCatching { copyRemoteViews(source) }
                .onFailure { AppLogger.w(TAG, "Could not copy content view", it) }
                .getOrNull() ?: continue

            val clicks = mutableListOf<PendingIntent>()
            val visited = Collections.newSetFromMap(IdentityHashMap<RemoteViews, Boolean>())
            runCatching { rewireClicks(key, packageName, views, clicks, visited, depth = 0) }
                .onFailure { AppLogger.w(TAG, "Could not rewire content view clicks", it) }

            val parcelBytes = measureParcelBytes(views)
            if (parcelBytes == null) {
                AppLogger.w(TAG, "Skipping unmeasurable content view for $key")
                continue
            }
            if (parcelBytes > MAX_PARCEL_BYTES) {
                AppLogger.w(TAG, "Skipping oversized content view ($parcelBytes bytes) for $key")
                continue
            }

            return NotificationContentView(
                views = views,
                clicks = clicks,
                isDecorated = decorated,
                parcelSizeBytes = parcelBytes
            )
        }
        return null
    }

    /** Fails closed (returns null) if parceling fails or yields non-positive size. */
    private fun measureParcelBytes(views: RemoteViews): Int? {
        val parcel = Parcel.obtain()
        return try {
            runCatching {
                views.writeToParcel(parcel, 0)
                parcel.dataSize().takeIf { it > 0 }
            }.getOrNull()
        } finally {
            parcel.recycle()
        }
    }

    private fun collectActionText(
        views: RemoteViews,
        out: MutableSet<String>,
        visited: MutableSet<RemoteViews>,
        depth: Int
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_FALLBACK_LINES || !visited.add(views)) return

        for (child in variantRemoteViews(views)) {
            if (out.size >= MAX_FALLBACK_LINES) return
            collectActionText(child, out, visited, depth + 1)
        }

        val actionsField = runCatching {
            RemoteViews::class.java.getDeclaredField("mActions").apply { isAccessible = true }
        }.getOrNull() ?: return
        val actions = (actionsField.get(views) as? List<*>)?.toList() ?: return

        for (action in actions) {
            if (action == null || out.size >= MAX_FALLBACK_LINES) continue
            when (action.javaClass.name) {
                REFLECTION_ACTION -> {
                    val method = runCatching {
                        action.javaClass.getDeclaredField("methodName")
                            .apply { isAccessible = true }
                            .get(action) as? String
                    }.getOrNull()
                    if (method == "setText") {
                        val value = runCatching {
                            action.javaClass.getDeclaredField("value")
                                .apply { isAccessible = true }
                                .get(action) as? CharSequence
                        }.getOrNull()
                        val cleaned = value?.toString()?.trim().orEmpty()
                        if (cleaned.isNotEmpty()) out.add(cleaned)
                    }
                }
                ADD_VIEW_ACTION -> {
                    val nested = runCatching {
                        action.javaClass.getDeclaredField("mNestedViews")
                            .apply { isAccessible = true }
                            .get(action) as? RemoteViews
                    }.getOrNull() ?: continue
                    collectActionText(nested, out, visited, depth + 1)
                }
            }
        }
    }

    private fun rewireClicks(
        key: String,
        packageName: String,
        views: RemoteViews,
        clicks: MutableList<PendingIntent>,
        visited: MutableSet<RemoteViews>,
        depth: Int
    ) {
        if (depth > MAX_DEPTH || !visited.add(views)) return

        // Walk API 31+ multi-layout variants (landscape/portrait or size-bucket maps) when present.
        for (child in variantRemoteViews(views)) {
            rewireClicks(key, packageName, child, clicks, visited, depth + 1)
        }

        val field = runCatching {
            RemoteViews::class.java.getDeclaredField("mActions").apply { isAccessible = true }
        }.getOrNull() ?: return

        val rawList = field.get(views) as? List<*> ?: return
        // Snapshot first because setOnClickFillInIntent appends to mActions.
        val snapshot = rawList.toList()
        val replacements = mutableListOf<Pair<Int, Intent>>()
        val removeIndices = mutableListOf<Int>()

        for ((idx, action) in snapshot.withIndex()) {
            if (action == null) continue
            when (action.javaClass.name) {
                CLICK_ACTION -> {
                    val (viewId, pendingIntent) = runCatching { readClick(action as Parcelable) }.getOrNull() ?: continue
                    val fillIn = Intent(DashboardWidgetProvider.ACTION_CONTENT_VIEW_CLICK)
                        .putExtra(DashboardWidgetProvider.EXTRA_NOTIF_KEY, key)
                        .putExtra(DashboardWidgetProvider.EXTRA_PACKAGE_NAME, packageName)
                        .putExtra(DashboardWidgetProvider.EXTRA_ACTION_INDEX, clicks.size)
                    clicks.add(pendingIntent)
                    replacements.add(viewId to fillIn)
                    removeIndices.add(idx)
                }
                ADD_VIEW_ACTION -> {
                    val nested = runCatching {
                        action.javaClass.getDeclaredField("mNestedViews")
                            .apply { isAccessible = true }
                            .get(action) as? RemoteViews
                    }.getOrNull() ?: continue
                    rewireClicks(key, packageName, nested, clicks, visited, depth + 1)
                }
            }
        }

        if (replacements.isNotEmpty()) {
            // Remove the original SetOnClickResponse entries so dead PendingIntents aren't parceled over Binder.
            val mutable = rawList as? MutableList<*>
            if (mutable != null) {
                runCatching {
                    for (i in removeIndices.asReversed()) {
                        if (i in mutable.indices) mutable.removeAt(i)
                    }
                }
            }
            for ((viewId, fillIn) in replacements) {
                views.setOnClickFillInIntent(viewId, fillIn)
            }
        }
    }

    private fun variantRemoteViews(views: RemoteViews): List<RemoteViews> {
        val out = mutableListOf<RemoteViews>()
        for (fieldName in VARIANT_SINGLE_FIELDS) {
            val child = runCatching {
                RemoteViews::class.java.getDeclaredField(fieldName)
                    .apply { isAccessible = true }
                    .get(views) as? RemoteViews
            }.getOrNull() ?: continue
            out.add(child)
        }
        val sizedList = runCatching {
            RemoteViews::class.java.getDeclaredField("mSizedRemoteViews")
                .apply { isAccessible = true }
                .get(views) as? List<*>
        }.getOrNull()
        if (sizedList != null) {
            for (entry in sizedList) {
                val child = entry as? RemoteViews ?: continue
                out.add(child)
            }
        }
        return out
    }

    /** SetOnClickResponse parcels as: view id, then the PendingIntent (or null). */
    private fun readClick(action: Parcelable): Pair<Int, PendingIntent>? {
        val parcel = Parcel.obtain()
        return try {
            action.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val viewId = parcel.readInt()
            PendingIntent.readPendingIntentOrNullFromParcel(parcel)?.let { viewId to it }
        } finally {
            parcel.recycle()
        }
    }
}
