package com.anu.dashboardwidget.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.anu.dashboardwidget.model.WidgetAccentOption
import com.anu.dashboardwidget.model.WidgetThemeMode

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun DashboardAppTheme(
    themeMode: WidgetThemeMode,
    accent: WidgetAccentOption,
    applySystemBarAppearance: Boolean = true,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        WidgetThemeMode.DARK, WidgetThemeMode.AMOLED -> true
        WidgetThemeMode.LIGHT -> false
        WidgetThemeMode.SYSTEM -> systemDark
    }
    val isAmoled = isDark && themeMode == WidgetThemeMode.AMOLED
    val view = LocalView.current
    if (!view.isInEditMode && applySystemBarAppearance) {
        LaunchedEffect(view, isDark) {
            val window = view.context.findActivity()?.window ?: return@LaunchedEffect
            val insets = WindowCompat.getInsetsController(window, view)
            insets.isAppearanceLightStatusBars = !isDark
            insets.isAppearanceLightNavigationBars = !isDark
        }
    }

    val scheme = remember(isDark, isAmoled, accent) {
        val primary = Color(accent.colorArgbFor(isLight = !isDark))
        val onPrimary = if (primary.luminance() > 0.30f) Color(0xFF0A0F1A) else Color.White
        if (isDark) {
            val bg = if (isAmoled) Color.Black else Color(0xFF0E121B)
            val surf = if (isAmoled) Color(0xFF090B10) else Color(0xFF141925)
            val surfLow = if (isAmoled) Color(0xFF07090D) else Color(0xFF121722)
            val surfMid = if (isAmoled) Color(0xFF0C0F16) else Color(0xFF171D2B)
            val surfHigh = if (isAmoled) Color(0xFF11151E) else Color(0xFF1D2434)
            val surfHighest = if (isAmoled) Color(0xFF171C28) else Color(0xFF242D40)
            val containerTint = primary.copy(alpha = 0.24f)
            darkColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = containerTint,
                onPrimaryContainer = Color(0xFFF8FAFC),
                secondary = primary,
                onSecondary = onPrimary,
                secondaryContainer = containerTint,
                onSecondaryContainer = Color(0xFFF8FAFC),
                tertiary = primary,
                onTertiary = onPrimary,
                background = bg,
                surface = surf,
                surfaceVariant = surfHigh,
                surfaceContainerLowest = bg,
                surfaceContainerLow = surfLow,
                surfaceContainer = surfMid,
                surfaceContainerHigh = surfHigh,
                surfaceContainerHighest = surfHighest,
                onBackground = Color(0xFFF8FAFC),
                onSurface = Color(0xFFF8FAFC),
                onSurfaceVariant = Color(0xFF94A3B8),
                outline = Color(0xFF2B3548),
                outlineVariant = Color(0xFF1E2636),
                error = Color(0xFFF87171),
                onError = Color(0xFF1F0A0A),
                errorContainer = Color(0xFF45161B),
                onErrorContainer = Color(0xFFFECACA)
            )
        } else {
            val containerTint = primary.copy(alpha = 0.16f)
            lightColorScheme(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = containerTint,
                onPrimaryContainer = Color(0xFF0F172A),
                secondary = primary,
                onSecondary = onPrimary,
                secondaryContainer = containerTint,
                onSecondaryContainer = Color(0xFF0F172A),
                tertiary = primary,
                onTertiary = onPrimary,
                background = Color(0xFFF4F7FC),
                surface = Color.White,
                surfaceVariant = Color(0xFFE7EEF9),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = Color(0xFFF8FAFD),
                surfaceContainer = Color(0xFFEEF3FA),
                surfaceContainerHigh = Color(0xFFE7EEF9),
                surfaceContainerHighest = Color(0xFFDFE8F5),
                onBackground = Color(0xFF0F172A),
                onSurface = Color(0xFF0F172A),
                onSurfaceVariant = Color(0xFF475569),
                outline = Color(0xFFCBD5E1),
                outlineVariant = Color(0xFFE2E8F0),
                error = Color(0xFFDC2626),
                onError = Color.White,
                errorContainer = Color(0xFFFEE2E2),
                onErrorContainer = Color(0xFF7F1D1D)
            )
        }
    }

    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
