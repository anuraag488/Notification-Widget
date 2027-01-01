package com.anu.dashboardwidget.ui

import android.content.Context
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardSettings

internal class OverviewTabController(
    context: Context,
    palette: AppPalette,
    onPinWidget: () -> Unit,
    onRefreshAll: () -> Unit,
    onRequestNotificationAccess: () -> Unit,
    onRequestCalendarPermission: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    private lateinit var widgetCountTv: TextView
    private lateinit var notifPermRow: PermissionRowHolder
    private lateinit var calPermRow: PermissionRowHolder
    private lateinit var locPermRow: PermissionRowHolder
    private val previewController = NotificationPreviewController(context, palette)

    val root: ScrollView = context.vScroll {
        pad(16, 16, 16, 24)

        card(palette) {
            hBox {
                vBox(context.llp(0, WRAP, 1f, end = 8)) {
                    widgetCountTv = text("Add to Home Screen", sp = 16f, color = palette.onSurface, tf = mediumTypeface())
                    text("Resizable Weather + Calendar + Notifications widget", sp = 12f, color = palette.onSurfaceVariant)
                }
                add(createIconButton(context, palette, R.drawable.ic_refresh, "Refresh widget", 36, 19, palette.onSurfaceVariant, onClick = onRefreshAll), context.llp(context.dp(36), context.dp(36), end = 6))
                add(createPrimaryButton(context, palette, "Pin Widget", R.drawable.ic_widgets, onClick = onPinWidget))
            }
        }

        card(palette, top = 14) {
            sectionTitle(palette, "Permissions")
            notifPermRow = PermissionRowHolder(context, palette, "Notification Access", "Show, dismiss, snooze, reply & run rules", onRequestNotificationAccess)
            calPermRow = PermissionRowHolder(context, palette, "Calendar Access", "Display upcoming agenda events", onRequestCalendarPermission)
            locPermRow = PermissionRowHolder(context, palette, "Location Access (Optional)", "Auto-detect city (or set manual city in Weather tab)", onRequestLocationPermission)
            addView(notifPermRow.root)
            addView(calPermRow.root)
            addView(locPermRow.root)
        }

        add(previewController.root, context.llp(top = 14))
    }

    fun bind(
        settings: DashboardSettings,
        hasNotificationAccess: Boolean,
        hasCalendarPermission: Boolean,
        hasLocationPermission: Boolean,
        widgetCount: Int
    ) {
        widgetCountTv.text = if (widgetCount > 0) "$widgetCount widget${if (widgetCount == 1) "" else "s"} active" else "Add to Home Screen"
        notifPermRow.bind(hasNotificationAccess)
        calPermRow.bind(hasCalendarPermission)
        locPermRow.bind(hasLocationPermission)
        previewController.bind(settings)
    }

    private class PermissionRowHolder(
        context: Context,
        palette: AppPalette,
        title: String,
        subtitle: String,
        onRequest: () -> Unit
    ) {
        private lateinit var checkIcon: ImageView
        private lateinit var allowBtn: LinearLayout
        val root: LinearLayout = context.hBox(Gravity.CENTER_VERTICAL, context.llp(top = 10)) {
            vBox(context.llp(0, WRAP, 1f, end = 12)) {
                text(title, sp = 14f, color = palette.onSurface, tf = mediumTypeface())
                text(subtitle, sp = 12f, color = palette.onSurfaceVariant)
            }
            checkIcon = icon(R.drawable.ic_check, 22, palette.success, "Granted")
            allowBtn = add(createOutlinedButton(context, palette, "Allow", onClick = onRequest))
        }

        fun bind(granted: Boolean) {
            checkIcon.visible = granted
            allowBtn.visible = !granted
        }
    }
}
