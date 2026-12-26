package com.example.notesapp.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * Material components follow the theme in effect. Light keeps Material's own scheme and content color, so light
 * screens look as they did (app-navigation-and-settings#AC-009).
 */
@Composable
internal fun AppTheme(content: @Composable () -> Unit) {
    val dark = AppColors.isDark
    MaterialTheme(colorScheme = if (dark) darkScheme() else lightColorScheme()) {
        val contentColor = if (dark) AppColors.Text else LocalContentColor.current
        CompositionLocalProvider(LocalContentColor provides contentColor, content = content)
    }
}

internal fun darkScheme(palette: AppPalette = DarkPalette): ColorScheme = darkColorScheme(
    primary = palette.primary,
    onPrimary = palette.onPrimary,
    primaryContainer = palette.accentPurple,
    onPrimaryContainer = palette.textPrimary,
    secondary = palette.primary,
    onSecondary = palette.onPrimary,
    secondaryContainer = palette.neutralFill,
    onSecondaryContainer = palette.textPrimary,
    background = palette.background,
    onBackground = palette.textPrimary,
    surface = palette.surface,
    onSurface = palette.textPrimary,
    surfaceVariant = palette.neutralFill,
    onSurfaceVariant = palette.textSecondary,
    surfaceTint = palette.surface,
    surfaceBright = palette.surface,
    surfaceDim = palette.background,
    surfaceContainerLowest = palette.surface,
    surfaceContainerLow = palette.surface,
    surfaceContainer = palette.surface,
    surfaceContainerHigh = palette.surface,
    surfaceContainerHighest = palette.neutralFill,
    outline = palette.border,
    outlineVariant = palette.border,
    error = palette.error,
    onError = palette.onPrimary
)
