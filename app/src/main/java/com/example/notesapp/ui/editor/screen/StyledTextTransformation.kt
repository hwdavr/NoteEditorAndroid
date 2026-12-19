package com.example.notesapp.ui.editor.screen

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText

// The look of a set of marks: bold, italic, underline and strikethrough as the type system has them, code monospace.
internal fun styleOf(marks: MarkSet): SpanStyle {
    val decorations = buildList {
        if (Mark.UNDERLINE in marks) add(TextDecoration.Underline)
        if (Mark.STRIKETHROUGH in marks) add(TextDecoration.LineThrough)
    }
    return SpanStyle(
        fontWeight = if (Mark.BOLD in marks) FontWeight.Bold else null,
        fontStyle = if (Mark.ITALIC in marks) FontStyle.Italic else null,
        fontFamily = if (Mark.CODE in marks) FontFamily.Monospace else null,
        textDecoration = decorations.takeIf { it.isNotEmpty() }?.let { TextDecoration.combine(it) }
    )
}

// The marked text for display. Spans past the end of the text (the field can be one change ahead of the model for a
// frame) are cut so drawing never fails.
internal fun StyledText.toAnnotatedString(): AnnotatedString = annotate(text, spans)

private fun annotate(text: String, spans: List<MarkSpan>) = AnnotatedString.Builder(text).apply {
    spans.forEach { span ->
        val end = minOf(span.end, text.length)
        if (span.start < end) addStyle(styleOf(span.marks), span.start, end)
    }
}.toAnnotatedString()

// Draws the marks over the field's own text. The mapping is the identity: no character is added, removed or moved, so
// the input connection's composing range and the selection handles keep working on the text as typed.
internal class StyledTextTransformation(private val styled: StyledText) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val drawn = annotate(text.text, styled.spans)
        return TransformedText(drawn, OffsetMapping.Identity)
    }
}
