package com.anu.dashboardwidget.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class WidgetPackageFilterMode(val label: String) {
    ALL("All apps"),
    INCLUDE_ONLY("Include only"),
    EXCLUDE("Exclude apps")
}

@Immutable
@Serializable
data class WidgetProfile(
    val showWeatherSection: Boolean? = null,
    val showCalendarSection: Boolean? = null,
    val showNotificationsSection: Boolean? = null,
    val showBottomBar: Boolean? = null,
    val pinWeatherCalendarToTop: Boolean? = null,
    val themeMode: WidgetThemeMode? = null,
    val maxVisibleNotifications: Int? = null,
    val packageFilterMode: WidgetPackageFilterMode = WidgetPackageFilterMode.ALL,
    val packageFilter: List<String> = emptyList(),
    val packageFilterLabels: Map<String, String> = emptyMap()
) {
    val effectivePackages: Set<String>
        get() {
            if (packageFilter.isEmpty()) return emptySet()
            val out = LinkedHashSet<String>(packageFilter.size)
            for (pkg in packageFilter) {
                val trimmed = pkg.trim()
                if (trimmed.isNotEmpty()) out.add(trimmed)
            }
            return out
        }

    val overrideCount: Int
        get() = (if (showWeatherSection != null) 1 else 0) +
            (if (showCalendarSection != null) 1 else 0) +
            (if (showNotificationsSection != null) 1 else 0) +
            (if (showBottomBar != null) 1 else 0) +
            (if (pinWeatherCalendarToTop != null) 1 else 0) +
            (if (themeMode != null) 1 else 0) +
            (if (maxVisibleNotifications != null) 1 else 0) +
            (if (packageFilterMode != WidgetPackageFilterMode.ALL) 1 else 0)

    val isCustomized: Boolean
        get() = overrideCount > 0 || effectivePackages.isNotEmpty()

    fun sanitized(): WidgetProfile {
        val cleanPkgs = packageFilter
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(200)
            .toList()
        val cleanSet = cleanPkgs.toHashSet()
        val cleanLabels = packageFilterLabels
            .filterKeys { it in cleanSet }
            .mapValues { it.value.trim() }
            .filterValues { it.isNotEmpty() }
        return copy(
            maxVisibleNotifications = maxVisibleNotifications?.coerceIn(
                DashboardDefaults.MIN_NOTIF_COUNT,
                DashboardDefaults.MAX_NOTIF_COUNT
            ),
            packageFilter = cleanPkgs,
            packageFilterLabels = cleanLabels
        )
    }

    fun resolveSettings(base: DashboardSettings): DashboardSettings {
        if (showWeatherSection == null &&
            showCalendarSection == null &&
            showNotificationsSection == null &&
            showBottomBar == null &&
            pinWeatherCalendarToTop == null &&
            themeMode == null &&
            maxVisibleNotifications == null
        ) {
            return base
        }
        return base.copy(
            showWeatherSection = showWeatherSection ?: base.showWeatherSection,
            showCalendarSection = showCalendarSection ?: base.showCalendarSection,
            showNotificationsSection = showNotificationsSection ?: base.showNotificationsSection,
            showBottomBar = showBottomBar ?: base.showBottomBar,
            pinWeatherCalendarToTop = pinWeatherCalendarToTop ?: base.pinWeatherCalendarToTop,
            themeMode = themeMode ?: base.themeMode,
            maxVisibleNotifications = (maxVisibleNotifications ?: base.maxVisibleNotifications)
                .coerceIn(DashboardDefaults.MIN_NOTIF_COUNT, DashboardDefaults.MAX_NOTIF_COUNT)
        )
    }
}
