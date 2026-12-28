package com.anu.dashboardwidget

import android.app.Application
import com.anu.dashboardwidget.data.DashboardSnapshotStore
import com.anu.dashboardwidget.data.NotificationHistoryStore
import com.anu.dashboardwidget.data.NotificationSnoozeStore
import com.anu.dashboardwidget.data.SettingsStore

class DashboardWidgetApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsStore.ensureLoaded(this)
        DashboardSnapshotStore.ensureLoaded(this)
        NotificationHistoryStore.ensureLoaded(this)
        NotificationSnoozeStore.ensureLoaded(this)
    }
}
