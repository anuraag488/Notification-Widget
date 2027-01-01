package com.anu.dashboardwidget.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import com.anu.dashboardwidget.model.DashboardDefaults as Def
import com.anu.dashboardwidget.model.*

@Composable
fun WidgetSettingsTabContent(
    settings: DashboardSettings,
    onUpdateSettings: (DashboardSettings.() -> DashboardSettings) -> Unit,
    onOpenRules: (() -> Unit)? = null,
    onOpenHistory: (() -> Unit)? = null,
    onExportBackup: (() -> Unit)? = null,
    onRestoreBackup: (() -> Unit)? = null
) {
    var activeColorDialog by remember { mutableStateOf<ColorTarget?>(null) }
    var pendingReset by remember { mutableStateOf<ResetAction?>(null) }
    val cs = MaterialTheme.colorScheme

    val frameMods = remember(settings) {
        FRAME_SLIDERS.count { it.isModified(settings) } +
            (if (!settings.showWidgetBackground) 1 else 0) +
            (if (!settings.showWidgetBorder) 1 else 0) +
            (if (settings.widgetFontFamily != WidgetFontFamily.SANS_SERIF) 1 else 0) +
            (if (ColorTarget.WIDGET_BG.hasCustom(settings)) 1 else 0) +
            (if (ColorTarget.CARD_BG.hasCustom(settings)) 1 else 0)
    }

    val notifMods = remember(settings) {
        listOf(NOTIF_TITLE_SIZE, NOTIF_BODY_SIZE, NOTIF_META_SIZE, NOTIF_ACTION_SIZE, NOTIF_EMPTY_SIZE, NOTIF_MORE_SIZE).count { it.isModified(settings) } +
            listOf(NOTIF_TITLE_STYLE, NOTIF_BODY_STYLE, NOTIF_META_STYLE, NOTIF_ACTION_STYLE, NOTIF_EMPTY_STYLE, NOTIF_MORE_STYLE).count { it.isModified(settings) } +
            NOTIF_ICON_SLIDERS.count { it.isModified(settings) } +
            NOTIF_PADDING_SLIDERS.count { it.isModified(settings) } +
            listOf(ColorTarget.NOTIF_TITLE, ColorTarget.NOTIF_BODY, ColorTarget.NOTIF_META, ColorTarget.NOTIF_ACTION_TEXT, ColorTarget.EMPTY_NOTIFS, ColorTarget.MORE_NOTIFS).count { it.hasCustom(settings) } +
            (if (settings.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) 1 else 0)
    }

    val wcMods = remember(settings) {
        listOf(WEATHER_TEMP_SIZE, WEATHER_INFO_SIZE, WEATHER_ICON_SIZE, CAL_DATE_SIZE, CAL_EVENT_SIZE, CAL_ICON_SIZE).count { it.isModified(settings) } +
            listOf(WEATHER_TEMP_STYLE, WEATHER_LOC_STYLE, WEATHER_INFO_STYLE, CAL_DATE_STYLE, CAL_EVENT_STYLE, CAL_TIME_STYLE).count { it.isModified(settings) } +
            WC_PADDING_SLIDERS.count { it.isModified(settings) } +
            listOf(ColorTarget.WEATHER_TEMP, ColorTarget.WEATHER_INFO, ColorTarget.CALENDAR_DATE, ColorTarget.CALENDAR_EVENT).count { it.hasCustom(settings) }
    }

    val barMods = remember(settings) {
        listOf(BB_COUNT_SIZE, BB_ICON_SIZE, BB_CORNER_RADIUS, BB_TOP_SPACING, BB_ICON_SPACING).count { it.isModified(settings) } +
            (if (BB_COUNT_STYLE.isModified(settings)) 1 else 0) +
            (if (ColorTarget.BOTTOM_BAR_BG.hasCustom(settings)) 1 else 0) +
            (if (ColorTarget.BOTTOM_BAR_ICONS.hasCustom(settings)) 1 else 0) +
            (if (settings.bottomBarItemOrder != BottomBarItem.entries.toList()) 1 else 0)
    }

    val typographyMods = remember(settings) {
        (if (settings.widgetFontFamily != WidgetFontFamily.SANS_SERIF) 1 else 0) +
            (if (settings.emptyNotifsText != Def.DEFAULT_EMPTY_NOTIFS_TEXT) 1 else 0) +
            listOf(WEATHER_TEMP_SIZE, WEATHER_INFO_SIZE, CAL_DATE_SIZE, CAL_EVENT_SIZE, NOTIF_TITLE_SIZE, NOTIF_BODY_SIZE, NOTIF_META_SIZE, NOTIF_ACTION_SIZE, NOTIF_EMPTY_SIZE, NOTIF_MORE_SIZE, BB_COUNT_SIZE).count { it.isModified(settings) } +
            listOf(WEATHER_TEMP_STYLE, WEATHER_LOC_STYLE, WEATHER_INFO_STYLE, CAL_DATE_STYLE, CAL_EVENT_STYLE, CAL_TIME_STYLE, NOTIF_TITLE_STYLE, NOTIF_BODY_STYLE, NOTIF_META_STYLE, NOTIF_ACTION_STYLE, NOTIF_EMPTY_STYLE, NOTIF_MORE_STYLE, BB_COUNT_STYLE).count { it.isModified(settings) }
    }
    val colorMods = remember(settings) { ColorTarget.entries.count { it.hasCustom(settings) } }
    val iconMods = remember(settings) {
        (listOf(WEATHER_ICON_SIZE, CAL_ICON_SIZE, BB_ICON_SIZE, BB_CORNER_RADIUS) + NOTIF_ICON_SLIDERS).count { it.isModified(settings) }
    }
    val spacingMods = remember(settings) {
        (FRAME_SLIDERS.drop(4) + NOTIF_PADDING_SLIDERS + WC_PADDING_SLIDERS + listOf(BB_TOP_SPACING, BB_ICON_SPACING)).count { it.isModified(settings) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        WidgetFrameSection(
            settings = settings,
            badgeCount = frameMods,
            onEditColor = { activeColorDialog = it },
            onUpdate = onUpdateSettings
        )

        NotificationsSection(
            settings = settings,
            badgeCount = notifMods,
            onEditColor = { activeColorDialog = it },
            onUpdate = onUpdateSettings
        )

        WeatherCalendarSection(
            settings = settings,
            badgeCount = wcMods,
            onEditColor = { activeColorDialog = it },
            onUpdate = onUpdateSettings
        )

        BottomBarSection(
            settings = settings,
            badgeCount = barMods,
            onEditColor = { activeColorDialog = it },
            onUpdate = onUpdateSettings
        )

        RulesAndHistorySection(
            settings = settings,
            onOpenRules = onOpenRules,
            onOpenHistory = onOpenHistory,
            onUpdate = onUpdateSettings
        )

        BackupAndResetSection(
            typographyMods = typographyMods,
            colorMods = colorMods,
            iconMods = iconMods,
            spacingMods = spacingMods,
            onExportBackup = onExportBackup,
            onRestoreBackup = onRestoreBackup,
            onRequestReset = { pendingReset = it }
        )

        Spacer(Modifier.height(8.dp))
    }

    activeColorDialog?.let { t ->
        DualThemeColorDialog(
            title = t.label,
            darkColorArgb = t.read(settings, false),
            lightColorArgb = t.read(settings, true),
            presets = if (t.isSurface) Def.SURFACE_COLOR_PRESETS else Def.TEXT_COLOR_PRESETS,
            recentColors = settings.recentColors,
            darkFallbackArgb = t.fallback(settings, false),
            lightFallbackArgb = t.fallback(settings, true),
            onSave = { d, l ->
                onUpdateSettings {
                    val changedDark = d?.takeIf { it != t.read(this, false) }
                    val changedLight = l?.takeIf { it != t.read(this, true) }
                    t.write(t.write(this, false, d), true, l)
                        .recordRecentColors(changedLight, changedDark)
                }
                activeColorDialog = null
            },
            onDismiss = { activeColorDialog = null }
        )
    }

    pendingReset?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingReset = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = cs.surfaceContainerHigh,
            titleContentColor = cs.onSurface,
            textContentColor = cs.onSurfaceVariant,
            title = { Text(action.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) },
            text = { Text(action.message, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) },
            dismissButton = { TextButton(onClick = { pendingReset = null }) { Text("Cancel") } },
            confirmButton = { Button(onClick = { onUpdateSettings(action.apply); pendingReset = null }, shape = RoundedCornerShape(12.dp)) { Text("Reset") } }
        )
    }
}
