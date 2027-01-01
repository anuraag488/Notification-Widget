package com.anu.dashboardwidget.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.util.LruCache
import com.anu.dashboardwidget.core.AppCoroutineScopes
import com.anu.dashboardwidget.core.SharedMainHandler
import com.anu.dashboardwidget.core.runQuietly
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

data class HistoryIconResult(
    val bitmap: Bitmap?,
    val isUninstalled: Boolean,
    internal val cachedAtElapsedMs: Long = SystemClock.elapsedRealtime()
)

object HistoryAppIconCache {
    private const val DIR_NAME = "history_app_icons"
    private const val ICON_SIZE_PX = 72
    private const val MAX_MEMORY_ENTRIES = 96
    private const val ICON_REFRESH_INTERVAL_MS = 7L * 24L * 60L * 60L * 1000L
    private const val UNINSTALLED_RECHECK_MS = 15_000L
    private const val HEX = "0123456789abcdef"

    private val cacheLock = Any()
    private val memoryCache = LruCache<String, HistoryIconResult>(MAX_MEMORY_ENTRIES)
    private val persistedPackages: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val loadLock = Any()
    private val pendingCallbacks = HashMap<String, MutableList<(HistoryIconResult) -> Unit>>()
    private val diskWriteLock = Any()

    fun getMemoryCached(packageName: String): HistoryIconResult? {
        if (packageName.isBlank()) return HistoryIconResult(null, isUninstalled = true)
        val now = SystemClock.elapsedRealtime()
        synchronized(cacheLock) {
            val cached = memoryCache.get(packageName) ?: return null
            if (cached.bitmap != null && cached.bitmap.isRecycled) {
                memoryCache.remove(packageName)
                return null
            }
            if (cached.isUninstalled && (now - cached.cachedAtElapsedMs) >= UNINSTALLED_RECHECK_MS) {
                memoryCache.remove(packageName)
                return null
            }
            return cached
        }
    }

    /**
     * Resolves an app icon asynchronously off the main thread and delivers the result on main.
     * Order: RAM cache -> live PackageManager (refreshes disk PNG) -> disk PNG (survives uninstall) -> null fallback.
     */
    fun loadAsync(
        context: Context,
        packageName: String,
        onResult: (HistoryIconResult) -> Unit
    ) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) {
            onResult(HistoryIconResult(null, isUninstalled = true))
            return
        }
        getMemoryCached(pkg)?.let {
            onResult(it)
            return
        }

        val appCtx = context.applicationContext
        val shouldStart: Boolean
        synchronized(loadLock) {
            val existing = pendingCallbacks[pkg]
            if (existing != null) {
                existing.add(onResult)
                shouldStart = false
            } else {
                pendingCallbacks[pkg] = mutableListOf(onResult)
                shouldStart = true
            }
        }
        if (!shouldStart) return

        AppCoroutineScopes.io.launch {
            val result = try {
                loadBlocking(appCtx, pkg)
            } catch (_: Throwable) {
                HistoryIconResult(null, isUninstalled = true)
            }
            val callbacks = synchronized(loadLock) {
                pendingCallbacks.remove(pkg).orEmpty()
            }
            if (callbacks.isNotEmpty()) {
                SharedMainHandler.post {
                    callbacks.forEach { cb -> runQuietly { cb(result) } }
                }
            }
        }
    }

    /**
     * Persists a 72x72 PNG for [packageName] while installed so History retains the real icon
     * even if the app is later uninstalled.
     */
    fun cacheForPackageAsync(
        context: Context,
        packageName: String,
        existingBitmap: Bitmap? = null
    ) {
        val pkg = packageName.trim()
        if (pkg.isEmpty() || pkg in persistedPackages) return
        val appCtx = context.applicationContext
        val safeCopy = existingBitmap
            ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            ?.let { runCatching { scaleToSquare(it, ICON_SIZE_PX) }.getOrNull() }

        AppCoroutineScopes.io.launch {
            if (pkg in persistedPackages) return@launch
            val target = iconFile(appCtx, pkg)
            val now = System.currentTimeMillis()
            if (target.isFile && target.length() > 0L && (now - target.lastModified()) < ICON_REFRESH_INTERVAL_MS) {
                persistedPackages.add(pkg)
                return@launch
            }
            val bmp = safeCopy ?: loadFromPackageManager(appCtx, pkg)
            if (bmp != null) {
                if (writePngAtomic(target, bmp)) {
                    persistedPackages.add(pkg)
                }
                synchronized(cacheLock) {
                    val cur = memoryCache.get(pkg)
                    if (cur == null || cur.bitmap == null || cur.isUninstalled) {
                        memoryCache.put(pkg, HistoryIconResult(bmp, isUninstalled = false))
                    }
                }
            }
        }
    }

    /**
     * Warms disk PNGs for existing History packages that are still installed so their icons
     * remain visible if any of them are uninstalled later.
     */
    fun warmInstalledIconsAsync(context: Context, packageNames: Collection<String>) {
        val unique = packageNames
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it !in persistedPackages }
            .distinct()
            .toList()
        if (unique.isEmpty()) return
        val appCtx = context.applicationContext
        AppCoroutineScopes.io.launch {
            val now = System.currentTimeMillis()
            for (pkg in unique) {
                val target = iconFile(appCtx, pkg)
                if (target.isFile && target.length() > 0L && (now - target.lastModified()) < ICON_REFRESH_INTERVAL_MS) {
                    persistedPackages.add(pkg)
                    continue
                }
                val bmp = loadFromPackageManager(appCtx, pkg) ?: continue
                if (writePngAtomic(target, bmp)) {
                    persistedPackages.add(pkg)
                }
            }
        }
    }

    /**
     * Removes cached PNG files for packages no longer referenced by History or Snoozed entries.
     */
    fun pruneUnusedIconsAsync(context: Context, activePackageNames: Set<String>) {
        val appCtx = context.applicationContext
        val cleanActive = activePackageNames
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        AppCoroutineScopes.io.launch {
            val dir = File(appCtx.filesDir, DIR_NAME)
            if (dir.isDirectory) {
                val keepFiles = cleanActive.mapTo(HashSet(cleanActive.size * 2 + 4)) { iconFileName(it) }
                synchronized(diskWriteLock) {
                    dir.listFiles()?.forEach { file ->
                        if (file.isFile && file.name !in keepFiles) {
                            runQuietly { file.delete() }
                        }
                    }
                }
            }
            persistedPackages.retainAll(cleanActive)
        }
    }

    fun clearUninstalledEntries() {
        synchronized(cacheLock) {
            val snapshot = memoryCache.snapshot()
            for ((pkg, entry) in snapshot) {
                if (entry.isUninstalled || entry.bitmap == null) {
                    memoryCache.remove(pkg)
                }
            }
        }
    }

    fun clearMemoryCache() {
        synchronized(cacheLock) {
            memoryCache.evictAll()
        }
    }

    private fun loadBlocking(appCtx: Context, packageName: String): HistoryIconResult {
        val liveBmp = loadFromPackageManager(appCtx, packageName)
        if (liveBmp != null) {
            val target = iconFile(appCtx, packageName)
            val now = System.currentTimeMillis()
            if (!target.isFile || target.length() == 0L || (now - target.lastModified()) >= ICON_REFRESH_INTERVAL_MS) {
                if (writePngAtomic(target, liveBmp)) {
                    persistedPackages.add(packageName)
                }
            } else {
                persistedPackages.add(packageName)
            }
            val result = HistoryIconResult(liveBmp, isUninstalled = false)
            synchronized(cacheLock) { memoryCache.put(packageName, result) }
            return result
        }

        val cachedBmp = readDiskIcon(appCtx, packageName)
        val result = HistoryIconResult(cachedBmp, isUninstalled = true)
        synchronized(cacheLock) { memoryCache.put(packageName, result) }
        return result
    }

    private fun loadFromPackageManager(appCtx: Context, packageName: String): Bitmap? = runCatching {
        val drawable = appCtx.packageManager.getApplicationIcon(packageName)
        drawableToSquareBitmap(drawable, ICON_SIZE_PX)
    }.getOrNull()

    private fun readDiskIcon(appCtx: Context, packageName: String): Bitmap? {
        val file = iconFile(appCtx, packageName)
        if (!file.isFile || file.length() <= 0L) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private fun writePngAtomic(target: File, bitmap: Bitmap): Boolean = synchronized(diskWriteLock) {
        runCatching {
            val parent = target.parentFile ?: return@runCatching false
            if (!parent.exists()) parent.mkdirs()
            val tmp = File(parent, "${target.name}.tmp")
            FileOutputStream(tmp).use { fos ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                    runQuietly { tmp.delete() }
                    return@runCatching false
                }
                fos.flush()
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                runQuietly { tmp.delete() }
            }
            true
        }.getOrDefault(false)
    }

    private fun drawableToSquareBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bmp
    }

    private fun scaleToSquare(src: Bitmap, sizePx: Int): Bitmap {
        val safe = if (src.config == Bitmap.Config.HARDWARE) {
            src.copy(Bitmap.Config.ARGB_8888, false) ?: return src
        } else {
            src
        }
        val out = if (safe.width == sizePx && safe.height == sizePx) {
            safe.copy(Bitmap.Config.ARGB_8888, false) ?: safe
        } else {
            Bitmap.createScaledBitmap(safe, sizePx, sizePx, true)
        }
        if (safe !== src && safe !== out && !safe.isRecycled) safe.recycle()
        return out
    }

    private fun iconFile(appCtx: Context, packageName: String): File =
        File(File(appCtx.filesDir, DIR_NAME), iconFileName(packageName))

    private fun iconFileName(packageName: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(packageName.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(28)
        for (i in 0 until 12) {
            val b = digest[i].toInt() and 0xFF
            sb.append(HEX[b ushr 4]).append(HEX[b and 0x0F])
        }
        sb.append(".png")
        return sb.toString()
    }
}
