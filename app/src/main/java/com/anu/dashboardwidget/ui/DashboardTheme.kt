package com.anu.dashboardwidget.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.anu.dashboardwidget.model.WidgetAccentOption
import com.anu.dashboardwidget.model.WidgetThemeMode

@Composable
fun DashboardAppTheme(
    themeMode: WidgetThemeMode,
    accent: WidgetAccentOption,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> true
        WidgetThemeMode.LIGHT -> false
        WidgetThemeMode.SYSTEM -> systemDark
    }
    val isAmoled = isDark && themeMode == WidgetThemeMode.AMOLED
    val primary = if (!isDark && accent == WidgetAccentOption.MONO) {
        Color(0xFF334155)
    } else {
        Color(accent.colorArgb)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insets = WindowCompat.getInsetsController(window, view)
            insets.isAppearanceLightStatusBars = !isDark
            insets.isAppearanceLightNavigationBars = !isDark
        }
    }

    val scheme = if (isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = Color(0xFF0A0F1A),
            primaryContainer = primary.copy(alpha = 0.24f),
            onPrimaryContainer = Color(0xFFF8FAFC),
            background = if (isAmoled) Color.Black else Color(0xFF0E121B),
            surface = if (isAmoled) Color.Black else Color(0xFF141925),
            surfaceVariant = if (isAmoled) Color(0xFF11141B) else Color(0xFF1D2434),
            onBackground = Color(0xFFF8FAFC),
            onSurface = Color(0xFFF8FAFC),
            onSurfaceVariant = Color(0xFF94A3B8),
            outline = Color(0xFF2B3548),
            error = Color(0xFFF87171)
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.16f),
            onPrimaryContainer = Color(0xFF0F172A),
            background = Color(0xFFF4F7FC),
            surface = Color.White,
            surfaceVariant = Color(0xFFE7EEF9),
            onBackground = Color(0xFF0F172A),
            onSurface = Color(0xFF0F172A),
            onSurfaceVariant = Color(0xFF475569),
            outline = Color(0xFFCBD5E1),
            error = Color(0xFFDC2626)
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
