package com.example.notesapp.ui.editor.screen

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StyledTextTransformationTest {
    private val styled = StyledText.of(
        "Discuss roadmap now",
        listOf(MarkSpan(8, 15, MarkSet.of(Mark.BOLD, Mark.UNDERLINE, Mark.STRIKETHROUGH)))
    )

    // note-editor#AC-049
    @Test
    fun theTransformationDrawsMarksWithoutChangingTextOrOffsets() {
        val shown = StyledTextTransformation(styled).filter(AnnotatedString(styled.text))

        assertEquals(styled.text, shown.text.text)
        (0..styled.length).forEach {
            assertEquals(it, shown.offsetMapping.originalToTransformed(it))
            assertEquals(it, shown.offsetMapping.transformedToOriginal(it))
        }
        val span = shown.text.spanStyles.single()
        assertEquals(8, span.start)
        assertEquals(15, span.end)
        assertEquals(FontWeight.Bold, span.item.fontWeight)
        assertTrue(TextDecoration.Underline in span.item.textDecoration!!)
        assertTrue(TextDecoration.LineThrough in span.item.textDecoration!!)
    }

    // note-editor#AC-049
    @Test
    fun pastedStylingOnTheFieldTextIsNotDrawnOnlyTheModelsMarksAre() {
        val pasted = AnnotatedString.Builder("Discuss roadmap now").apply {
            addStyle(styleOf(MarkSet.of(Mark.ITALIC)), 0, 7)
        }.toAnnotatedString()

        val shown = StyledTextTransformation(styled).filter(pasted)

        assertEquals(1, shown.text.spanStyles.size)
        assertNull(shown.text.spanStyles.single().item.fontStyle)
    }

    // note-editor#AC-049
    @Test
    fun aFieldOneChangeAheadOfTheModelNeverFailsAndKeepsEveryCharacter() {
        val ahead = AnnotatedString("Discuss road")

        val shown = StyledTextTransformation(styled).filter(ahead)

        assertEquals("Discuss road", shown.text.text)
        assertEquals(12, shown.text.spanStyles.single().end)
    }

    // note-editor#AC-049
    @Test
    fun everyMarkHasItsOwnLookAndCodeIsMonospace() {
        assertEquals(FontWeight.Bold, styleOf(MarkSet.of(Mark.BOLD)).fontWeight)
        assertEquals(FontStyle.Italic, styleOf(MarkSet.of(Mark.ITALIC)).fontStyle)
        assertEquals(TextDecoration.Underline, styleOf(MarkSet.of(Mark.UNDERLINE)).textDecoration)
        assertEquals(TextDecoration.LineThrough, styleOf(MarkSet.of(Mark.STRIKETHROUGH)).textDecoration)
        assertEquals(FontFamily.Monospace, styleOf(MarkSet.of(Mark.CODE)).fontFamily)
    }
}
