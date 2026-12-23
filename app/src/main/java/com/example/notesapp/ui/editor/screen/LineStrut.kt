package com.example.notesapp.ui.editor.screen

import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle

// The system font behind a blank strut font, which sets how short a line of it may be.
internal class LineStrut(resources: Resources, strut: Int) {
    private val family = FontFamily.Builder(Font.Builder(resources, strut).build()).build()

    fun typeface(bold: Boolean, italic: Boolean): Typeface {
        val weight = if (bold) FontStyle.FONT_WEIGHT_BOLD else FontStyle.FONT_WEIGHT_NORMAL
        val slant = if (italic) FontStyle.FONT_SLANT_ITALIC else FontStyle.FONT_SLANT_UPRIGHT
        return Typeface.CustomFallbackBuilder(family)
            .setSystemFallback("sans-serif")
            .setStyle(FontStyle(weight, slant))
            .build()
    }
}
