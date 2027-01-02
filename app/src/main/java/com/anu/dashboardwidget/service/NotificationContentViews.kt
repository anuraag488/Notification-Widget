package com.anu.dashboardwidget.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Parcel
import android.os.Parcelable
import android.widget.RemoteViews
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.runQuietly
import com.anu.dashboardwidget.model.NotificationContentView
import com.anu.dashboardwidget.widget.DashboardWidgetProvider
import java.lang.reflect.Field
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Prepares an app's custom notification layout for use inside a widget list row.
 *
 * Collection items ignore PendingIntent clicks, so each one is recorded in
 * [NotificationContentView.clicks] and replaced with a fill-in intent that names it by index.
 * Walks landscape/portrait variants and API 31+ responsive size maps when present.
 */
internal object NotificationContentViews {
    private const val TAG = "NotificationContentViews"
    private const val CLICK_ACTION = "android.widget.RemoteViews\$SetOnClickResponse"
    private const val LEGACY_CLICK_ACTION = "android.widget.RemoteViews\$SetOnClickPendingIntent"
    private const val ADD_VIEW_ACTION = "android.widget.RemoteViews\$ViewGroupActionAdd"
    private const val REFLECTION_ACTION = "android.widget.RemoteViews\$ReflectionAction"
    private const val MAX_DEPTH = 8
    private const val MAX_PARCEL_BYTES = 250_000
    private const val MAX_FALLBACK_LINES = 6
    private const val MAX_REWIRED_CLICKS = 64

    private class FieldBox(val field: Field?)

    private val actionsField: Field? by lazy { lookupField(RemoteViews::class.java, "mActions") }
    private val landscapeField: Field? by lazy { lookupField(RemoteViews::class.java, "mLandscape") }
    private val portraitField: Field? by lazy { lookupField(RemoteViews::class.java, "mPortrait") }
    private val sizedRemoteViewsField: Field? by lazy { lookupField(RemoteViews::class.java, "mSizedRemoteViews") }
    private val sizeMapField: Field? by lazy { lookupField(RemoteViews::class.java, "mSizeMap") }
    private val actionFieldCache = ConcurrentHashMap<Pair<Class<*>, String>, FieldBox>()

    private fun lookupField(clazz: Class<*>, name: String): Field? =
        runCatching { clazz.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()

    private fun cachedActionField(clazz: Class<*>, name: String): Field? {
        val key = clazz to name
        return actionFieldCache.getOrPut(key) { FieldBox(lookupField(clazz, name)) }.field
    }

    fun hasContentView(notification: Notification): Boolean =
        @Suppress("DEPRECATION")
        (notification.bigContentView != null || notification.contentView != null || notification.headsUpContentView != null)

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
        val primary = notification.bigContentView ?: notification.contentView ?: notification.headsUpContentView
        if (primary != null) {
            val visited = Collections.newSetFromMap(IdentityHashMap<RemoteViews, Boolean>())
            runQuietly { collectActionText(primary, lines, visited, depth = 0) }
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
        val bigView = notification.bigContentView
        @Suppress("DEPRECATION")
        val normalView = notification.contentView
        @Suppress("DEPRECATION")
        val headsUpView = notification.headsUpContentView
        val candidates = buildList<RemoteViews> {
            if (bigView != null) add(bigView)
            if (normalView != null && normalView !== bigView) add(normalView)
            if (headsUpView != null && headsUpView !== bigView && headsUpView !== normalView) add(headsUpView)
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

        val field = actionsField ?: return
        val actions = (field.get(views) as? List<*>)?.toList() ?: return

        for (action in actions) {
            if (action == null || out.size >= MAX_FALLBACK_LINES) continue
            when (action.javaClass.name) {
                REFLECTION_ACTION -> {
                    val method = runCatching {
                        cachedActionField(action.javaClass, "methodName")?.get(action) as? String
                    }.getOrNull()
                    if (method == "setText") {
                        val value = runCatching {
                            cachedActionField(action.javaClass, "value")?.get(action) as? CharSequence
                        }.getOrNull()
                        val cleaned = value?.toString()?.trim().orEmpty()
                        if (cleaned.isNotEmpty()) out.add(cleaned)
                    }
                }
                ADD_VIEW_ACTION -> {
                    val nested = runCatching {
                        cachedActionField(action.javaClass, "mNestedViews")?.get(action) as? RemoteViews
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

        for (child in variantRemoteViews(views)) {
            rewireClicks(key, packageName, child, clicks, visited, depth + 1)
        }

        val field = actionsField ?: return
        val rawList = field.get(views) as? List<*> ?: return
        // Snapshot first because setOnClickFillInIntent appends to mActions.
        val snapshot = rawList.toList()
        val replacements = mutableListOf<Pair<Int, Intent>>()
        val removeIndices = mutableListOf<Int>()

        for ((idx, action) in snapshot.withIndex()) {
            if (action == null) continue
            when (action.javaClass.name) {
                CLICK_ACTION, LEGACY_CLICK_ACTION -> {
                    if (clicks.size >= MAX_REWIRED_CLICKS) continue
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
                        cachedActionField(action.javaClass, "mNestedViews")?.get(action) as? RemoteViews
                    }.getOrNull() ?: continue
                    rewireClicks(key, packageName, nested, clicks, visited, depth + 1)
                }
            }
        }

        if (replacements.isNotEmpty()) {
            val mutable = rawList as? MutableList<*>
            if (mutable != null) {
                runQuietly {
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
        val out = ArrayList<RemoteViews>(4)
        runCatching { landscapeField?.get(views) as? RemoteViews }.getOrNull()?.let(out::add)
        runCatching { portraitField?.get(views) as? RemoteViews }.getOrNull()?.let(out::add)
        runQuietly {
            val sized = sizedRemoteViewsField?.get(views) as? List<*>
            sized?.forEach { if (it is RemoteViews) out.add(it) }
        }
        runQuietly {
            val map = sizeMapField?.get(views) as? Map<*, *>
            map?.values?.forEach { if (it is RemoteViews) out.add(it) }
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
