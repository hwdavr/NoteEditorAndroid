package com.example.notesapp.ui.theme

import androidx.compose.ui.graphics.Color

/** The artwork stays light in dark theme (frame onboarding-ready-dark); only what surrounds it goes dark. */
object IllustrationColors {
    val Shadow: Color
        get() = if (AppColors.isDark) LightPalette.neutralFill.copy(alpha = 0.4f) else AppColors.IllustrationShadow
    val Book: Color get() = LightPalette.surface
    val Pencil: Color get() = LightPalette.primary
    val PencilTip: Color get() = LightPalette.avatar
    val Spine: Color get() = if (AppColors.isDark) LightPalette.neutralFill else AppColors.Background
}
