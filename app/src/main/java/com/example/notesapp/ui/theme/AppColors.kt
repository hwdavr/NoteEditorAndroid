package com.example.notesapp.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** The color tokens of `UX/design-system/visual-rules.md`; one set per theme. */
internal data class AppPalette(
    val background: Color,
    val surface: Color,
    val primary: Color,
    val onPrimary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val border: Color,
    val neutralFill: Color,
    val sheetGrabber: Color,
    val sheetButton: Color,
    val searchIcon: Color,
    val error: Color,
    val accentPurple: Color,
    val accentMint: Color,
    val accentYellow: Color,
    val selectedOutline: Color,
    val avatar: Color,
    val iconStar: Color,
    val iconPlane: Color,
    val iconGlobe: Color,
    val selectedRow: Color
)

internal val LightPalette = AppPalette(
    background = Color(0xFFF4F7FF),
    surface = Color(0xFFFFFFFF),
    primary = Color(0xFF6E7BFF),
    onPrimary = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF191627),
    textSecondary = Color(0xFF686380),
    border = Color(0xFFE7E3F6),
    neutralFill = Color(0xFFE6EAF2),
    sheetGrabber = Color(0xFFC7CCD9),
    sheetButton = Color(0xFFE6E8F5),
    searchIcon = Color(0xFF8E959B),
    error = Color(0xFFB23A3A),
    accentPurple = Color(0xFFE7E4FF),
    accentMint = Color(0xFFDDF5EC),
    accentYellow = Color(0xFFFFF1CC),
    selectedOutline = Color(0xFF14906A),
    avatar = Color(0xFFE8C39D),
    iconStar = Color(0xFFD99A00),
    iconPlane = Color(0xFF9A3412),
    iconGlobe = Color(0xFF2563EB),
    selectedRow = Color(0xFFEDEFFF)
)

internal val DarkPalette = AppPalette(
    background = Color(0xFF121212),
    surface = Color(0xFF1E1E1E),
    primary = Color(0xFF9B8CFF),
    onPrimary = Color(0xFF121212),
    textPrimary = Color(0xFFE1E1E1),
    textSecondary = Color(0xFFB0B0B0),
    border = Color(0xFF333333),
    neutralFill = Color(0xFF2A2A2A),
    sheetGrabber = Color(0xFF55555A),
    sheetButton = Color(0xFF2E2E2E),
    searchIcon = Color(0xFFB0B0B0),
    error = Color(0xFFCF6679),
    accentPurple = Color(0xFF2D2946),
    accentMint = Color(0xFF1D3A2F),
    accentYellow = Color(0xFF3D3420),
    selectedOutline = Color(0xFF4CC79B),
    avatar = Color(0xFF7A5A3D),
    iconStar = Color(0xFFF2C14E),
    iconPlane = Color(0xFFF2A97E),
    iconGlobe = Color(0xFF8AB4F8),
    selectedRow = Color(0xFF2A2A2A)
)

/**
 * The colors of the theme in effect. They are read where they are drawn, so a screen follows a theme change without
 * being rebuilt. Whatever keeps a color beyond that keys what it keeps by [isDark].
 */
object AppColors {
    /** Set by the activity before the first frame and when the theme in effect changes. */
    var isDark by mutableStateOf(false)

    private val palette: AppPalette
        get() = if (isDark) DarkPalette else LightPalette

    val Background: Color get() = palette.background
    val Surface: Color get() = palette.surface
    val Primary: Color get() = palette.primary
    val OnPrimary: Color get() = palette.onPrimary
    val Text: Color get() = palette.textPrimary
    val Secondary: Color get() = palette.textSecondary
    val Search: Color get() = palette.neutralFill
    val SearchIcon: Color get() = palette.searchIcon
    val Purple: Color get() = palette.accentPurple
    val Mint: Color get() = palette.accentMint
    val Yellow: Color get() = palette.accentYellow
    val Gray: Color get() = palette.neutralFill
    val Border: Color get() = palette.border
    val Accent: Color get() = palette.primary
    val OnboardingBackground: Color get() = palette.background
    val OnboardingText: Color get() = palette.textPrimary
    val Tile: Color get() = palette.background
    val SignOutTile: Color get() = palette.background
    val Avatar: Color get() = palette.avatar
    val IllustrationDisc: Color get() = palette.background
    val IllustrationShadow: Color get() = palette.neutralFill
    val IllustrationTip: Color get() = palette.avatar
    val Error: Color get() = palette.error
    val SheetGrabber: Color get() = palette.sheetGrabber
    val SheetButton: Color get() = palette.sheetButton
    val SelectedRow: Color get() = palette.selectedRow
    val FolderHighlight: Color get() = palette.selectedOutline
    val Separator: Color get() = palette.searchIcon
    val IconNotebook: Color get() = palette.textSecondary
    val IconNote: Color get() = palette.selectedOutline
    val IconStar: Color get() = palette.iconStar
    val IconFolder: Color get() = palette.primary
    val IconBriefcase: Color get() = palette.iconGlobe
    val IconPlane: Color get() = palette.iconPlane
    val IconGlobe: Color get() = palette.iconGlobe
    val IconCart: Color get() = palette.selectedOutline
    val IconSignOut: Color get() = palette.primary

    /** A shimmer keeps the caller's colors in light; in dark it runs from the neutral fill to the border. */
    fun shimmer(base: Color, highlight: Color): Pair<Color, Color> =
        if (isDark) palette.neutralFill to palette.border else base to highlight
}
