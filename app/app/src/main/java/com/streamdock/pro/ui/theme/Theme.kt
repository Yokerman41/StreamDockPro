package com.streamdock.pro.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
fun StreamDockTheme(
    uiStyle: AppUiStyle = AppUiStyle.MAC_STUDIO,
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val isDark = AppThemeMode.resolveIsDark(themeMode, isSystemInDarkTheme())
    val sdColors = streamDockColorsFor(uiStyle, isDark)

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = sdColors.accent,
            secondary = sdColors.accentPurple,
            tertiary = sdColors.accentGreen,
            background = sdColors.windowBg,
            surface = sdColors.cardBg,
            surfaceVariant = sdColors.cardElevatedBg,
            outline = sdColors.subtleBorder,
            onPrimary = Color.White,
            onBackground = sdColors.textPrimary,
            onSurface = sdColors.textPrimary,
            onSurfaceVariant = sdColors.textSecondary,
        )
    } else {
        lightColorScheme(
            primary = sdColors.accent,
            secondary = sdColors.accentPurple,
            tertiary = sdColors.accentGreen,
            background = sdColors.windowBg,
            surface = sdColors.cardBg,
            surfaceVariant = sdColors.sidebarBg,
            outline = sdColors.subtleBorder,
            onPrimary = Color.White,
            onBackground = sdColors.textPrimary,
            onSurface = sdColors.textPrimary,
            onSurfaceVariant = sdColors.textSecondary,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    CompositionLocalProvider(
        LocalStreamDockColors provides sdColors,
        LocalAppUiStyle provides uiStyle,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}
