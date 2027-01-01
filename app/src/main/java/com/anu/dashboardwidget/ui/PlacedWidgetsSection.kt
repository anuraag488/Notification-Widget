package com.anu.dashboardwidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anu.dashboardwidget.R
import com.anu.dashboardwidget.model.DashboardSettings
import com.anu.dashboardwidget.model.WidgetPackageFilterMode
import com.anu.dashboardwidget.model.WidgetProfile

@Composable
internal fun PlacedWidgetsSection(
    settings: DashboardSettings,
    widgetIds: List<Int>,
    widgetProfiles: Map<String, WidgetProfile>,
    onConfigureWidget: (Int) -> Unit,
    onPinWidget: () -> Unit,
    onRefreshAll: () -> Unit
) {
    val cs = MaterialTheme.colorScheme

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (widgetIds.isNotEmpty()) "Placed Widgets (${widgetIds.size})" else "Placed Widgets",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (widgetIds.isNotEmpty()) {
                        "Tap a widget to edit sections, theme & app filter"
                    } else {
                        "Add a resizable Weather, Calendar & Notifications widget"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
            IconButton(onClick = onRefreshAll, modifier = Modifier.size(36.dp)) {
                Icon(
                    painterResource(R.drawable.ic_refresh),
                    contentDescription = "Refresh widgets",
                    modifier = Modifier.size(19.dp)
                )
            }
            Button(
                onClick = onPinWidget,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_widgets),
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Pin Widget", maxLines = 1, softWrap = false)
            }
        }

        if (widgetIds.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                widgetIds.forEachIndexed { index, widgetId ->
                    val profile = widgetProfiles[widgetId.toString()] ?: WidgetProfile()
                    val effective = remember(settings, profile) { profile.resolveSettings(settings) }
                    val sectionsSummary = remember(effective, profile) {
                        val parts = buildList {
                            if (effective.showWeatherSection) add("Weather")
                            if (effective.showCalendarSection) add("Calendar")
                            if (effective.showNotificationsSection) add("Notifications")
                        }.joinToString(" • ").ifEmpty { "No sections enabled" }
                        if (profile.themeMode != null) "$parts • ${profile.themeMode.label}" else parts
                    }
                    val (filterSummary, isFilterWarning) = remember(effective, profile) {
                        summarizeAppFilter(effective, profile)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.surfaceContainerHigh.copy(alpha = 0.65f))
                            .border(0.75.dp, cs.outlineVariant.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                            .clickable { onConfigureWidget(widgetId) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Widget ${index + 1}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                WidgetMetaBadge(
                                    text = "#$widgetId",
                                    highlighted = false
                                )
                                if (profile.isCustomized) {
                                    WidgetMetaBadge(
                                        text = "Custom",
                                        highlighted = true
                                    )
                                }
                            }
                            Text(
                                text = sectionsSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = filterSummary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (profile.packageFilterMode != WidgetPackageFilterMode.ALL && effective.showNotificationsSection) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                                color = when {
                                    isFilterWarning -> cs.error
                                    profile.packageFilterMode != WidgetPackageFilterMode.ALL && effective.showNotificationsSection -> cs.primary
                                    else -> cs.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = { onConfigureWidget(widgetId) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 34.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_settings),
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("Edit", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetMetaBadge(
    text: String,
    highlighted: Boolean
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (highlighted) cs.primaryContainer else cs.surfaceContainerHighest)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) cs.onPrimaryContainer else cs.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun summarizeAppFilter(
    effective: DashboardSettings,
    profile: WidgetProfile
): Pair<String, Boolean> {
    if (!effective.showNotificationsSection) {
        return "App filter: Notifications hidden" to false
    }
    val pkgs = profile.effectivePackages.toList()
    val previewNames = pkgs.take(2).map { pkg ->
        profile.packageFilterLabels[pkg]?.takeIf { it.isNotBlank() } ?: pkg
    }
    val suffix = if (pkgs.size > 2) " +${pkgs.size - 2}" else ""
    return when (profile.packageFilterMode) {
        WidgetPackageFilterMode.ALL ->
            "App filter: All apps (global rules)" to false
        WidgetPackageFilterMode.INCLUDE_ONLY ->
            if (pkgs.isEmpty()) {
                "Include only: No apps selected" to true
            } else {
                "Include only: ${previewNames.joinToString(", ")}$suffix" to false
            }
        WidgetPackageFilterMode.EXCLUDE ->
            if (pkgs.isEmpty()) {
                "Exclude: None (all apps shown)" to false
            } else {
                "Exclude: ${previewNames.joinToString(", ")}$suffix" to false
            }
    }
}
