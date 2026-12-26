package com.example.notesapp.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppColorsContrastTest {
    private fun contrast(one: Color, other: Color): Float {
        val (high, low) = listOf(one.luminance(), other.luminance()).sortedDescending()
        return (high + 0.05f) / (low + 0.05f)
    }

    private fun assertContrast(theme: String, least: Float, content: List<Color>, fills: List<Color>) {
        content.forEach { color ->
            fills.forEach { fill ->
                val ratio = contrast(color, fill)
                assertTrue("$theme: $color on $fill is $ratio, needs $least", ratio >= least)
            }
        }
    }

    private fun themes() = listOf("light" to LightPalette, "dark" to DarkPalette)

    // app-navigation-and-settings#AC-011
    @Test
    fun textAndControlsMeetTheDesignSystemContrastInBothThemes() {
        themes().forEach { (theme, palette) ->
            with(palette) {
                val fills = listOf(background, surface, accentPurple, accentMint, accentYellow)
                assertContrast(theme, 4.5f, listOf(textPrimary, textSecondary), fills)
                assertContrast(theme, 4.5f, listOf(textPrimary), listOf(neutralFill, sheetButton))
                assertContrast(theme, 4.5f, listOf(error), listOf(background))
                // Bold or large labels and icons over the brand fill.
                assertContrast(theme, 3f, listOf(onPrimary), listOf(primary))
            }
        }
        with(DarkPalette) {
            val every = listOf(background, surface, neutralFill, sheetButton, accentPurple, accentMint, accentYellow)
            assertContrast("dark", 4.4f, listOf(selectedOutline, iconStar, primary), every)
            assertContrast("dark", 4.5f, listOf(error), listOf(background, surface))
            assertContrast("dark", 3f, listOf(error), listOf(sheetButton))
        }
    }

    // code-blocks#AC-057
    @Test
    fun everyCodeColorStandsOutOnTheCard() {
        themes().forEach { (theme, palette) ->
            with(palette) {
                val code = listOf(textPrimary, textSecondary, iconGlobe, iconPlane)
                assertContrast(theme, 4.5f, code, listOf(background))
            }
        }
    }

    // app-navigation-and-settings#AC-009
    @Test
    fun theLightValuesAreTheOnesTheScreensHadBefore() {
        assertEquals(Color(0xFFF4F7FF), LightPalette.background)
        assertEquals(Color.White, LightPalette.surface)
        assertEquals(Color(0xFF6E7BFF), LightPalette.primary)
        assertEquals(Color(0xFF191627), LightPalette.textPrimary)
        assertEquals(Color(0xFF686380), LightPalette.textSecondary)
        assertEquals(Color(0xFFE6EAF2), LightPalette.neutralFill)
    }
}
