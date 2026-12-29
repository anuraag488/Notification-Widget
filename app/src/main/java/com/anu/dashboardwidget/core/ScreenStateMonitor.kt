package com.anu.dashboardwidget.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean

object ScreenStateMonitor {
    private val registered = AtomicBoolean(false)

    @Volatile
    private var powerManager: PowerManager? = null

    fun register(
        context: Context,
        onScreenOn: () -> Unit,
        onScreenOff: () -> Unit
    ) {
        val appCtx = context.applicationContext
        if (powerManager == null) {
            powerManager = appCtx.getSystemService(PowerManager::class.java)
        }
        if (!registered.compareAndSet(false, true)) return

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> runQuietly(block = onScreenOn)
                    Intent.ACTION_SCREEN_OFF -> runQuietly(block = onScreenOff)
                }
            }
        }
        runQuietly {
            ContextCompat.registerReceiver(
                appCtx,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    fun isScreenOn(context: Context): Boolean {
        val pm = powerManager ?: context.applicationContext
            .getSystemService(PowerManager::class.java)
            ?.also { powerManager = it }
        return pm?.isInteractive ?: true
    }
}
