package com.example.notesapp.ui.editor.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Typeface
import com.example.notesapp.R

// Room between lines of 14 pt text, as iOS sets it. A line height would force every line to one height and squash a
// tall formula; a blank first font only sets how short a line may be, and the system font behind it draws the text.
internal enum class LineSpacing(val strut: Int, val extraEm: Float) {
    EDITOR(R.font.line_strut_4, 4f / 14f),
    RECOVERY(R.font.line_strut_7, 7f / 14f)
}

// The spaced body font in each weight and slant. A font family made from a typeface is drawn exactly as given, so bold
// and italic text need their own.
internal class SpacedFont(private val strut: LineStrut) {
    private val variants = mutableMapOf<Pair<Int, Boolean>, FontFamily>()

    fun family(weight: FontWeight = FontWeight.Normal, italic: Boolean = false): FontFamily =
        variants.getOrPut(weight.weight to italic) { FontFamily(Typeface(strut.typeface(weight.weight, italic))) }
}

@Composable
internal fun rememberSpacedFont(spacing: LineSpacing): SpacedFont {
    val resources = LocalContext.current.resources
    return remember(resources, spacing) { SpacedFont(LineStrut(resources, spacing.strut)) }
}
