package com.anu.dashboardwidget.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.anu.dashboardwidget.core.AppLogger
import com.anu.dashboardwidget.core.SerializedIoQueue
import com.anu.dashboardwidget.core.drawableToSquareBitmap
import com.anu.dashboardwidget.core.runQuietly
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class HistoryAppIconState(
    val bitmap: Bitmap?,
    val isInstalled: Boolean
)

/**
 * Caches app icons to filesDir/history_app_icons so Notification History and Snoozed entries
 * keep displaying an app's icon even after the app is uninstalled. Unused files are pruned
 * whenever history/snooze entries expire or are cleared.
 */
object AppIconCacheStore {
    private const val TAG = "AppIconCacheStore"
    private const val DIR_NAME = "history_app_icons"
    private const val ICON_SIZE_PX = 72
    private const val REFRESH_INTERVAL_MS = 7L * 24L * 60L * 60L * 1000L
    private const val CHECK_COOLDOWN_MS = 6L * 60L * 60L * 1000L

    private val ioQueue = SerializedIoQueue()
    private val cacheLock = Any()
    private val memoryCache = LruCache<String, HistoryAppIconState>(96)
    private val lastCheckedAtMs = ConcurrentHashMap<String, Long>()
    private val inFlightLocks = ConcurrentHashMap<String, Any>()

    private fun iconDir(context: Context): File =
        File(context.applicationContext.filesDir, DIR_NAME).apply {
            if (!exists()) runQuietly { mkdirs() }
        }

    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    private fun fileNameFor(packageName: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(packageName.toByteArray(Charsets.UTF_8))
        val chars = CharArray(digest.size * 2 + 4)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        chars[digest.size * 2] = '.'
        chars[digest.size * 2 + 1] = 'p'
        chars[digest.size * 2 + 2] = 'n'
        chars[digest.size * 2 + 3] = 'g'
        return String(chars)
    }

    private fun iconFile(context: Context, packageName: String): File =
        File(iconDir(context), fileNameFor(packageName))

    fun peekMemory(packageName: String): HistoryAppIconState? {
        if (packageName.isBlank()) return null
        return synchronized(cacheLock) { memoryCache.get(packageName) }
    }

    fun clearMemoryCache() {
        synchronized(cacheLock) { memoryCache.evictAll() }
    }

    /**
     * Loads the app icon for History / Snoozed display on a background thread.
     * - Installed app: renders fresh icon from PackageManager and persists it to disk if needed.
     * - Uninstalled app: falls back to the persisted PNG icon on disk with isInstalled = false.
     */
    fun loadForHistory(context: Context, packageName: String): HistoryAppIconState {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return HistoryAppIconState(bitmap = null, isInstalled = false)
        peekMemory(pkg)?.let { return it }

        val pkgLock = inFlightLocks.computeIfAbsent(pkg) { Any() }
        try {
            synchronized(pkgLock) {
                peekMemory(pkg)?.let { return it }
                val appCtx = context.applicationContext
                val pm = appCtx.packageManager
                val state = try {
                    val drawable = pm.getApplicationIcon(pkg)
                    val bmp = drawableToSquareBitmap(drawable, ICON_SIZE_PX)
                    val target = iconFile(appCtx, pkg)
                    val now = System.currentTimeMillis()
                    if (!target.exists() || (now - target.lastModified()) > REFRESH_INTERVAL_MS) {
                        ioQueue.execute { writeBitmapAtomic(target, bmp) }
                    }
                    HistoryAppIconState(bitmap = bmp, isInstalled = true)
                } catch (_: PackageManager.NameNotFoundException) {
                    val diskBmp = readCachedBitmap(appCtx, pkg)
                    HistoryAppIconState(bitmap = diskBmp, isInstalled = false)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: Throwable) {
                    AppLogger.w(TAG, "Failed to load icon for $pkg", err)
                    val diskBmp = readCachedBitmap(appCtx, pkg)
                    HistoryAppIconState(bitmap = diskBmp, isInstalled = false)
                }
                synchronized(cacheLock) { memoryCache.put(pkg, state) }
                return state
            }
        } finally {
            inFlightLocks.remove(pkg, pkgLock)
        }
    }

    fun ensureCachedAsync(context: Context, packageNames: Collection<String>) {
        if (packageNames.isEmpty()) return
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val toCheck = packageNames
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .filter { pkg ->
                val prev = lastCheckedAtMs[pkg]
                prev == null || (now - prev) >= CHECK_COOLDOWN_MS
            }
            .toList()
        if (toCheck.isEmpty()) return

        ioQueue.execute {
            val pm = appCtx.packageManager
            val ts = System.currentTimeMillis()
            if (lastCheckedAtMs.size > 192) {
                lastCheckedAtMs.entries.removeIf { (ts - it.value) >= CHECK_COOLDOWN_MS }
            }
            for (pkg in toCheck) {
                lastCheckedAtMs[pkg] = ts
                val target = iconFile(appCtx, pkg)
                if (target.exists() && target.length() > 0L && (ts - target.lastModified()) < REFRESH_INTERVAL_MS) {
                    continue
                }
                try {
                    val drawable = pm.getApplicationIcon(pkg)
                    val bmp = drawableToSquareBitmap(drawable, ICON_SIZE_PX)
                    try {
                        writeBitmapAtomic(target, bmp)
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                } catch (_: PackageManager.NameNotFoundException) {
                    // Already uninstalled; preserve any existing cached icon on disk.
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: Throwable) {
                    AppLogger.w(TAG, "Failed to cache icon for $pkg", err)
                }
            }
        }
    }

    fun pruneUnusedAsync(context: Context, keepPackages: Set<String>) {
        val appCtx = context.applicationContext
        ioQueue.execute {
            val dir = File(appCtx.filesDir, DIR_NAME)
            if (!dir.isDirectory) return@execute
            val cleanKeep = keepPackages
                .asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toHashSet()
            val keepFiles = cleanKeep.mapTo(HashSet()) { fileNameFor(it) }
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name !in keepFiles) {
                    runQuietly { file.delete() }
                }
            }
            lastCheckedAtMs.keys.retainAll(cleanKeep)
        }
    }

    private fun readCachedBitmap(context: Context, packageName: String): Bitmap? {
        val file = iconFile(context, packageName)
        if (!file.isFile || file.length() <= 0L) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private fun writeBitmapAtomic(target: File, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        runQuietly(onFailure = { err -> AppLogger.w(TAG, "Failed to write cached icon ${target.name}", err) }) {
            FileOutputStream(tmp).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                fos.flush()
                runQuietly { fos.fd.sync() }
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                runQuietly { tmp.delete() }
            }
        }
    }

}
