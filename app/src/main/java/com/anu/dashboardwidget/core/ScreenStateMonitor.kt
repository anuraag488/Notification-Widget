package com.anu.dashboardwidget.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager

object ScreenStateMonitor {
    private val lock = Any()
    private var receiver: BroadcastReceiver? = null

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
        synchronized(lock) {
            if (receiver != null) return
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            val created = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    when (intent?.action) {
                        Intent.ACTION_SCREEN_ON -> runQuietly(block = onScreenOn)
                        Intent.ACTION_SCREEN_OFF -> runQuietly(block = onScreenOff)
                    }
                }
            }
            val ok = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    appCtx.registerReceiver(created, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    appCtx.registerReceiver(created, filter)
                }
                true
            }.getOrDefault(false)
            if (ok) receiver = created
        }
    }

    fun unregister(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            val current = receiver ?: return
            receiver = null
            runQuietly { appCtx.unregisterReceiver(current) }
        }
    }

    fun isScreenOn(context: Context): Boolean {
        val pm = powerManager ?: context.applicationContext
            .getSystemService(PowerManager::class.java)
            ?.also { powerManager = it }
        return pm?.isInteractive ?: true
    }
}
