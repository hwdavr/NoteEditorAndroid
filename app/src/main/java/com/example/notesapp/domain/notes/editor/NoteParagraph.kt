package com.example.notesapp.domain.notes.editor

import com.example.notesapp.domain.notes.editor.richtext.FormulaElement
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.MarkSpan
import com.example.notesapp.domain.notes.editor.richtext.StyledText

// One line of a note, or one code or diagram block. The id survives edits so anything attached to the block stays attached.
// spans are marks over this line's own text (offsets start at 0); no spans means plain text.
data class NoteParagraph(
    val id: String,
    val text: String,
    val spans: List<MarkSpan> = emptyList(),
    val formulas: List<FormulaElement> = emptyList(),
    val links: List<LinkSpan> = emptyList(),
    // The type of a line that is not body text, with its start at 0; null for body text.
    val block: LineBlock? = null,
    // Set for a code block, whose text is all its lines; it has none of the above.
    val code: ParagraphCode? = null
) {
    override fun toString(): String = "NoteParagraph(length=${text.length}, spans=${spans.size})"
}

interface NoteContentCodec {
    // The editable paragraphs of stored content, or null when the content must stay read-only.
    fun read(raw: String?): List<NoteParagraph>?

    // What to show, and never to save, of content that is read-only only because of its bookmarks: the other blocks
    // with a stand-in for each bookmark that cannot be kept. Null for any other content.
    fun readProtected(raw: String?): List<NoteParagraph>?

    fun write(paragraphs: List<NoteParagraph>): String
}

// The lines of a note as one text, with each line's marks moved to where the line sits in it.
fun List<NoteParagraph>.toStyledText(): StyledText {
    val spans = ArrayList<MarkSpan>()
    val formulas = ArrayList<FormulaElement>()
    val links = ArrayList<LinkSpan>()
    val blocks = ArrayList<LineBlock>()
    var offset = 0
    forEach { paragraph ->
        paragraph.links.forEach { links.add(LinkSpan(it.start + offset, it.end + offset, it.targetId)) }
        paragraph.spans.forEach { spans.add(MarkSpan(it.start + offset, it.end + offset, it.marks)) }
        paragraph.formulas.forEach { formulas.add(it.copy(offset = it.offset + offset)) }
        paragraph.block?.let { blocks.add(it.copy(start = offset)) }
        offset += paragraph.text.length + 1
    }
    return StyledText.of(joinToString("\n") { it.text }, spans, formulas, links, blocks, codeRanges())
}

private const val MAX_COMPARED_CELLS = 4_000_000

// Unchanged lines keep their id, edited lines keep it by position, new lines get new ids, removed lines drop theirs.
// A code block keeps its own identity; only the lines of text are matched against the earlier lines of text.
fun reconcileParagraphs(previous: List<NoteParagraph>, body: StyledText, newId: () -> String): List<NoteParagraph> {
    val lines = body.text.split("\n")
    val starts = lines.runningFold(0) { start, line -> start + line.length + 1 }
    val textLines = lines.indices.filter { body.codeAt(starts[it]) == null }
    val matched = reconcileLines(previous.filter { it.code == null }, body, lines, textLines, newId).iterator()
    return lines.indices.mapNotNull { index ->
        val code = body.codeAt(starts[index])
        when {
            code == null -> matched.next()
            code.start == starts[index] -> NoteParagraph(
                code.id,
                body.text.substring(code.start, code.end),
                code = ParagraphCode(code.language, code.diagram, code.bookmark)
            )
            else -> null
        }
    }
}

private fun reconcileLines(
    previous: List<NoteParagraph>,
    body: StyledText,
    allLines: List<String>,
    textLines: List<Int>,
    newId: () -> String
): List<NoteParagraph> {
    val lines = textLines.map { allLines[it] }
    val lineSpans = splitSpans(body, allLines).slice(textLines)
    val lineFormulas = splitFormulas(body, allLines).slice(textLines)
    val lineLinks = splitByLine(allLines, body.links, LinkSpan::start) { link, lineStart ->
        LinkSpan(link.start - lineStart, link.end - lineStart, link.targetId)
    }.slice(textLines)
    val lineBlocks = splitByLine(allLines, body.blocks, LineBlock::start) { block, _ -> block.copy(start = 0) }
        .slice(textLines)
    val anchors = unchangedPairs(previous.map { it.text }, lines) + (previous.size to lines.size)
    val result = ArrayList<NoteParagraph>(lines.size)
    var oldStart = 0
    var newStart = 0
    anchors.forEach { (oldAnchor, newAnchor) ->
        for (offset in 0 until newAnchor - newStart) {
            val old = previous.getOrNull(oldStart + offset).takeIf { oldStart + offset < oldAnchor }
            result.add(
                NoteParagraph(
                    old?.id ?: newId(),
                    lines[newStart + offset],
                    lineSpans[newStart + offset],
                    lineFormulas[newStart + offset],
                    lineLinks[newStart + offset],
                    lineBlocks[newStart + offset].firstOrNull()
                )
            )
        }
        if (newAnchor < lines.size) {
            result.add(
                NoteParagraph(
                    previous[oldAnchor].id,
                    lines[newAnchor],
                    lineSpans[newAnchor],
                    lineFormulas[newAnchor],
                    lineLinks[newAnchor],
                    lineBlocks[newAnchor].firstOrNull()
                )
            )
        }
        oldStart = oldAnchor + 1
        newStart = newAnchor + 1
    }
    return result
}

private fun splitFormulas(body: StyledText, lines: List<String>): List<List<FormulaElement>> {
    return splitByLine(lines, body.formulas, FormulaElement::offset) { formula, lineStart ->
        formula.copy(offset = formula.offset - lineStart)
    }
}

// The marks of each line, with offsets inside the line. Spans never cross a line break.
private fun splitSpans(body: StyledText, lines: List<String>): List<List<MarkSpan>> {
    return splitByLine(lines, body.spans, MarkSpan::start) { span, lineStart ->
        MarkSpan(span.start - lineStart, span.end - lineStart, span.marks)
    }
}

private fun <T, R> splitByLine(
    lines: List<String>,
    items: List<T>,
    offsetOf: (T) -> Int,
    relocate: (T, Int) -> R
): List<List<R>> {
    val result = List(lines.size) { ArrayList<R>() }
    var line = 0
    var lineStart = 0
    items.forEach { item ->
        while (line < lines.lastIndex && offsetOf(item) >= lineStart + lines[line].length + 1) {
            lineStart += lines[line++].length + 1
        }
        result[line].add(relocate(item, lineStart))
    }
    return result
}

// Longest common subsequence of equal lines as (old index, new index) pairs.
private fun unchangedPairs(old: List<String>, new: List<String>): List<Pair<Int, Int>> {
    if ((old.size + 1L) * (new.size + 1L) > MAX_COMPARED_CELLS) return emptyList()
    val length = Array(old.size + 1) { IntArray(new.size + 1) }
    for (i in old.indices.reversed()) {
        for (j in new.indices.reversed()) {
            length[i][j] = if (old[i] == new[j]) {
                length[i + 1][j + 1] + 1
            } else {
                maxOf(length[i + 1][j], length[i][j + 1])
            }
        }
    }
    val pairs = mutableListOf<Pair<Int, Int>>()
    var i = 0
    var j = 0
    while (i < old.size && j < new.size) {
        when {
            old[i] == new[j] -> pairs.add(i++ to j++)
            length[i + 1][j] >= length[i][j + 1] -> i++
            else -> j++
        }
    }
    return pairs
}
