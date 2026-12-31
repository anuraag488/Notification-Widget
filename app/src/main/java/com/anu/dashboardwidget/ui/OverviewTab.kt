package com.anu.dashboardwidget.ui

import android.content.Context
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardSettings

internal class OverviewTabController(
    private val context: Context,
    private val palette: AppPalette,
    onPinWidget: () -> Unit,
    onRefreshAll: () -> Unit,
    onRequestNotificationAccess: () -> Unit,
    onRequestCalendarPermission: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    private val widgetCountTv: TextView
    private val notifPermRow: PermissionRowHolder
    private val calPermRow: PermissionRowHolder
    private val locPermRow: PermissionRowHolder
    private val previewController = NotificationPreviewController(context, palette)

    val root: ScrollView = ScrollView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    init {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val p = context.dp(16)
            setPadding(p, p, p, context.dp(24))
        }

        // Card 1: Widget Status & Pin
        val statusCard = createSectionCard(context, palette)
        val statusRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        widgetCountTv = TextView(context).apply {
            text = "Add to Home Screen"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(palette.onSurface)
            typeface = mediumTypeface()
        }
        val statusTextCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = context.dp(8)
            }
            addView(widgetCountTv)
            addView(TextView(context).apply {
                text = "Resizable Weather + Calendar + Notifications widget"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.onSurfaceVariant)
            })
        }
        val refreshBtn = createIconButton(
            context = context,
            palette = palette,
            iconRes = R.drawable.ic_refresh,
            contentDesc = "Refresh widget",
            sizeDp = 36,
            iconDp = 19,
            tint = palette.onSurfaceVariant,
            onClick = onRefreshAll
        ).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = context.dp(6)
        }
        val pinBtn = createPrimaryButton(
            context = context,
            palette = palette,
            label = "Pin Widget",
            iconRes = R.drawable.ic_widgets,
            onClick = onPinWidget
        )
        statusRow.addView(statusTextCol)
        statusRow.addView(refreshBtn)
        statusRow.addView(pinBtn)
        statusCard.addView(statusRow)
        container.addView(statusCard)

        // Card 2: Permissions
        val permCard = createSectionCard(context, palette).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = context.dp(14)
        }
        permCard.addView(createSectionTitle(context, palette, "Permissions"))
        notifPermRow = PermissionRowHolder(
            context, palette,
            "Notification Access",
            "Show, dismiss, snooze, reply & run rules",
            onRequestNotificationAccess
        )
        calPermRow = PermissionRowHolder(
            context, palette,
            "Calendar Access",
            "Display upcoming agenda events",
            onRequestCalendarPermission
        )
        locPermRow = PermissionRowHolder(
            context, palette,
            "Location Access (Optional)",
            "Auto-detect city (or set manual city in Weather tab)",
            onRequestLocationPermission
        )
        permCard.addView(notifPermRow.root)
        permCard.addView(calPermRow.root)
        permCard.addView(locPermRow.root)
        container.addView(permCard)

        // Card 3: Live Notification Card Preview
        previewController.root.apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = context.dp(14)
        }
        container.addView(previewController.root)

        root.addView(container)
    }

    fun bind(
        settings: DashboardSettings,
        hasNotificationAccess: Boolean,
        hasCalendarPermission: Boolean,
        hasLocationPermission: Boolean,
        widgetCount: Int
    ) {
        widgetCountTv.text = if (widgetCount > 0) {
            "$widgetCount widget${if (widgetCount == 1) "" else "s"} active"
        } else {
            "Add to Home Screen"
        }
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
        private val checkIcon: ImageView
        private val allowBtn: LinearLayout
        val root: LinearLayout

        init {
            checkIcon = ImageView(context).apply {
                setImageResource(R.drawable.ic_check)
                imageTintList = ColorStateList.valueOf(palette.success)
                contentDescription = "Granted"
                layoutParams = LinearLayout.LayoutParams(context.dp(22), context.dp(22))
            }
            allowBtn = createOutlinedButton(context, palette, "Allow", onClick = onRequest)
            root = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = context.dp(10) }
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = context.dp(12)
                    }
                    addView(TextView(context).apply {
                        text = title
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        setTextColor(palette.onSurface)
                        typeface = mediumTypeface()
                    })
                    addView(TextView(context).apply {
                        text = subtitle
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setTextColor(palette.onSurfaceVariant)
                    })
                })
                addView(checkIcon)
                addView(allowBtn)
            }
        }

        fun bind(granted: Boolean) {
            checkIcon.visibility = if (granted) View.VISIBLE else View.GONE
            allowBtn.visibility = if (granted) View.GONE else View.VISIBLE
        }
    }
}
