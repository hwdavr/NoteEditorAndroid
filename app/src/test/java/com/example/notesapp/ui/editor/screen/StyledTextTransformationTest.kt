package com.example.notesapp.ui.editor.screen

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.FormulaImageTile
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
        val shown = StyledTextTransformation(styled, "Formula unavailable").filter(AnnotatedString(styled.text))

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

        val shown = StyledTextTransformation(styled, "Formula unavailable").filter(pasted)

        assertEquals(1, shown.text.spanStyles.size)
        assertNull(shown.text.spanStyles.single().item.fontStyle)
    }

    // note-editor#AC-049
    @Test
    fun aFieldOneChangeAheadOfTheModelNeverFailsAndKeepsEveryCharacter() {
        val ahead = AnnotatedString("Discuss road")

        val shown = StyledTextTransformation(styled, "Formula unavailable").filter(ahead)

        assertEquals("Discuss road", shown.text.text)
        assertEquals(12, shown.text.spanStyles.single().end)
    }

    // note-editor#AC-117: the first placeholder holds the width and the part above the baseline, the second the part
    // below it.
    @Test
    fun renderedFormulaReservesEachSideOfItsBaselineSeparately() {
        val formula = FormulaElement(1, "x^2", "payload")
        val body = StyledText.of("A\uFFFCB", emptyList(), listOf(formula))
        val image = FormulaImage(listOf(FormulaImageTile(0, ByteArray(0), 20)), 20, 50, 40)
        // One px is one text unit at this size.
        val transform = StyledTextTransformation(body, "Formula unavailable", mapOf(1 to image), 390, 14f)

        val shown = transform.filter(AnnotatedString(body.text))

        assertEquals("A\u202F\u202FB", shown.text.text)
        val (above, below) = shown.text.spanStyles.map { it.item }
        assertEquals(40f, above.fontSize.value)
        assertEquals(0.5f, above.textGeometricTransform?.scaleX)
        assertEquals(10f, below.fontSize.value)
        assertEquals(1, transform.formulaAt(1))
        assertEquals(1, transform.formulaAt(2))
        val mapping = shown.offsetMapping
        assertEquals(1, mapping.originalToTransformed(1))
        assertEquals(3, mapping.originalToTransformed(2))
        // Before the pair is before the formula; between or after the two is after it.
        assertEquals(listOf(0, 1, 2, 2, 3), (0..shown.text.length).map(mapping::transformedToOriginal))
    }

    // note-editor#AC-113
    @Test
    fun unavailableFormulaShowsItsSourceAndMapsSelectionToAtomicBoundaries() {
        val formula = FormulaElement(1, "a \\ll b", "payload")
        val body = StyledText.of("A\uFFFCB", emptyList(), listOf(formula))
        val transform = StyledTextTransformation(body, "Formula unavailable")
        val shown = transform.filter(AnnotatedString(body.text))
        assertEquals("A\nFormula unavailable\na \\ll b\nB", shown.text.text)
        assertEquals(1, transform.formulaAt(5))
        assertNull(transform.formulaAt(0))
        val mapping = shown.offsetMapping
        (0..body.length).forEach { original ->
            assertEquals(original, mapping.transformedToOriginal(mapping.originalToTransformed(original)))
        }
        val from = mapping.originalToTransformed(1)
        val to = mapping.originalToTransformed(2)
        for (position in from..to) assertTrue(mapping.transformedToOriginal(position) in 1..2)
    }

    @Test
    fun severalFormulaFallbacksKeepMonotonicMappingsAroundUnicodeText() {
        val body = StyledText.of(
            "\uFFFC😀x\uFFFC",
            emptyList(),
            listOf(FormulaElement(0, "x", "one"), FormulaElement(4, "y", "two"))
        )
        val shown = StyledTextTransformation(body, "Formula unavailable").filter(AnnotatedString(body.text))
        val mapping = shown.offsetMapping
        (0..body.length).forEach { original ->
            assertEquals(original, mapping.transformedToOriginal(mapping.originalToTransformed(original)))
        }
        val mapped = (0..shown.text.length).map(mapping::transformedToOriginal)
        assertTrue(mapped.zipWithNext().all { (left, right) -> left <= right })
        assertTrue(shown.text.text.contains("😀x"))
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
