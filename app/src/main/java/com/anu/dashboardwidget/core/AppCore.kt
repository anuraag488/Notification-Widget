package com.anu.dashboardwidget.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

val SharedMainHandler: Handler by lazy(LazyThreadSafetyMode.PUBLICATION) {
    Handler(Looper.getMainLooper())
}

object AppCoroutineScopes {
    private val uncaughtHandler = CoroutineExceptionHandler { _, throwable ->
        AppLogger.e("AppCoroutineScopes", "Uncaught coroutine exception", throwable)
    }
    val io: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + uncaughtHandler)
}

fun drawableToSquareBitmap(drawable: Drawable, sizePx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val prevBounds = drawable.copyBounds()
    try {
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
    } finally {
        drawable.bounds = prevBounds
    }
    return bmp
}

inline fun runQuietly(
    onFailure: (Throwable) -> Unit = {},
    block: () -> Unit
) {
    try {
        block()
    } catch (t: Throwable) {
        if (t is CancellationException) throw t
        onFailure(t)
    }
}

object AppLogger {
    fun d(tag: String, msg: String) {
        runQuietly { Log.d(tag, msg) }
    }

    fun i(tag: String, msg: String) {
        runQuietly { Log.i(tag, msg) }
    }

    fun w(tag: String, msg: String, err: Throwable? = null) {
        runQuietly { if (err != null) Log.w(tag, msg, err) else Log.w(tag, msg) }
    }

    fun e(tag: String, msg: String, err: Throwable? = null) {
        runQuietly { if (err != null) Log.e(tag, msg, err) else Log.e(tag, msg) }
    }
}

@OptIn(ExperimentalSerializationApi::class)
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
    explicitNulls = false
    coerceInputValues = true
    isLenient = true
}

class SerializedIoQueue(
    private val scope: CoroutineScope = AppCoroutineScopes.io
) {
    private val queue = ConcurrentLinkedQueue<() -> Unit>()
    private val draining = AtomicBoolean(false)

    fun execute(task: () -> Unit) {
        queue.add(task)
        scheduleDrain()
    }

    suspend fun executeAndAwait(task: () -> Unit) {
        val done = CompletableDeferred<Unit>()
        execute {
            try {
                task()
                done.complete(Unit)
            } catch (t: Throwable) {
                done.completeExceptionally(t)
                if (t is CancellationException) throw t
            }
        }
        done.await()
    }

    private fun scheduleDrain() {
        if (draining.compareAndSet(false, true)) {
            scope.launch { drain() }
        }
    }

    private fun drain() {
        try {
            while (true) {
                val next = queue.poll() ?: break
                runQuietly(block = next)
            }
        } finally {
            draining.set(false)
            if (!queue.isEmpty()) {
                scheduleDrain()
            }
        }
    }
}

object AtomicJsonFileStore {
    val ioScope: CoroutineScope get() = AppCoroutineScopes.io

    fun writeAtomicUtf8(
        targetFile: File,
        tempFile: File,
        payload: String,
        backupFile: File? = null
    ): Long {
        targetFile.parentFile?.mkdirs()
        tempFile.parentFile?.mkdirs()
        val bytes = payload.toByteArray(Charsets.UTF_8)
        FileOutputStream(tempFile).use { fos ->
            fos.write(bytes)
            fos.flush()
            runQuietly { fos.fd.sync() }
        }
        if (backupFile != null && targetFile.exists() && targetFile.length() > 0L) {
            runQuietly {
                val backupTmp = File("${backupFile.path}.tmp")
                targetFile.copyTo(backupTmp, overwrite = true)
                if (!backupTmp.renameTo(backupFile)) {
                    backupTmp.copyTo(backupFile, overwrite = true)
                    runQuietly { backupTmp.delete() }
                }
            }
        }
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            runQuietly { tempFile.delete() }
        }
        return targetFile.lastModified()
    }

    fun <T> readParsedWithBackup(
        primaryFile: File,
        backupFile: File? = null,
        onPrimaryError: ((Throwable) -> Unit)? = null,
        onBackupError: ((Throwable) -> Unit)? = null,
        parse: (String) -> T
    ): T? {
        if (primaryFile.exists()) {
            val primary = runCatching { parse(primaryFile.readText(Charsets.UTF_8)) }
                .onFailure { onPrimaryError?.invoke(it) }
                .getOrNull()
            if (primary != null) return primary
        }
        if (backupFile != null && backupFile.exists()) {
            val fallback = runCatching { parse(backupFile.readText(Charsets.UTF_8)) }
                .onFailure { onBackupError?.invoke(it) }
                .getOrNull()
            if (fallback != null) return fallback
        }
        return null
    }
}

internal class CoalescingDiskWriter<T : Any>(
    private val scope: CoroutineScope = AtomicJsonFileStore.ioScope,
    private val onWrite: (T) -> Unit,
    private val onError: (Throwable) -> Unit = {}
) {
    private val pendingValue = AtomicReference<T?>(null)
    private val drainScheduled = AtomicBoolean(false)
    private val debounceLock = Any()
    private var debounceJob: Job? = null
    private val writeLock = Any()

    fun enqueue(value: T, debounceMs: Long = 0L) {
        pendingValue.set(value)
        if (debounceMs > 0L) {
            synchronized(debounceLock) {
                debounceJob?.cancel()
                debounceJob = scope.launch {
                    delay(debounceMs)
                    triggerDrain()
                }
            }
            return
        }
        synchronized(debounceLock) {
            debounceJob?.cancel()
            debounceJob = null
        }
        triggerDrain()
    }

    private fun triggerDrain() {
        if (drainScheduled.compareAndSet(false, true)) {
            scope.launch { drainLoop() }
        }
    }

    private fun commitNextLocked(): Boolean {
        val next = pendingValue.getAndSet(null) ?: return false
        runQuietly(onFailure = onError) { onWrite(next) }
        return true
    }

    private fun drainLoop() {
        try {
            while (synchronized(writeLock) { commitNextLocked() }) {
                // Drain until latest value is written.
            }
        } finally {
            drainScheduled.set(false)
            if (pendingValue.get() != null) triggerDrain()
        }
    }
}
