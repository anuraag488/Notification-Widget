package com.anu.dashboardwidget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.WidgetProfile

@Composable
fun OverviewTabContent(
    settings: DashboardSettings,
    hasNotificationAccess: Boolean,
    hasCalendarPermission: Boolean,
    hasLocationPermission: Boolean,
    widgetCount: Int,
    widgetIds: List<Int> = emptyList(),
    widgetProfiles: Map<String, WidgetProfile> = emptyMap(),
    onConfigureWidget: (Int) -> Unit = {},
    onPinWidget: () -> Unit,
    onRefreshAll: () -> Unit,
    onRequestNotificationAccess: () -> Unit,
    onRequestCalendarPermission: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (widgetCount > 0) "$widgetCount widget${if (widgetCount == 1) "" else "s"} active" else "Add to Home Screen",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Resizable Weather + Calendar + Notifications widget",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefreshAll, modifier = Modifier.size(36.dp)) {
                    Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh widget", modifier = Modifier.size(19.dp))
                }
                Button(
                    onClick = onPinWidget,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_widgets), contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pin Widget", maxLines = 1, softWrap = false)
                }
            }
        }

        PlacedWidgetsSection(
            settings = settings,
            widgetIds = widgetIds,
            widgetProfiles = widgetProfiles,
            onConfigureWidget = onConfigureWidget
        )

        SectionCard {
            Text(
                text = "Permissions",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            PermissionRow(
                title = "Notification Access",
                subtitle = "Show, dismiss, snooze, reply & run rules",
                granted = hasNotificationAccess,
                onRequest = onRequestNotificationAccess
            )
            PermissionRow(
                title = "Calendar Access",
                subtitle = "Display upcoming agenda events",
                granted = hasCalendarPermission,
                onRequest = onRequestCalendarPermission
            )
            PermissionRow(
                title = "Location Access (Optional)",
                subtitle = "Auto-detect city (or set manual city in Weather tab)",
                granted = hasLocationPermission,
                onRequest = onRequestLocationPermission
            )
        }

        NotificationCardPreviewSection(settings = settings)
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onRequest: () -> Unit
) {
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = "Granted",
                tint = if (isDarkTheme) Color(0xFF34D399) else Color(0xFF059669),
                modifier = Modifier.size(22.dp)
            )
        } else {
            OutlinedButton(
                onClick = onRequest,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Text("Allow")
            }
        }
    }
}
