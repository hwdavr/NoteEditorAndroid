package com.example.notesapp.domain.notes.editor

// One line of an unformatted note. The id survives edits so anything attached to the block stays attached.
data class NoteParagraph(val id: String, val text: String)

interface NoteContentCodec {
    // The editable paragraphs of stored content, or null when the content must stay read-only.
    fun read(raw: String?): List<NoteParagraph>?

    fun write(paragraphs: List<NoteParagraph>): String
}

private const val MAX_COMPARED_CELLS = 4_000_000

// Unchanged lines keep their id, edited lines keep it by position, new lines get new ids, removed lines drop theirs.
fun reconcileParagraphs(previous: List<NoteParagraph>, body: String, newId: () -> String): List<NoteParagraph> {
    val lines = body.split("\n")
    val anchors = unchangedPairs(previous.map { it.text }, lines) + (previous.size to lines.size)
    val result = ArrayList<NoteParagraph>(lines.size)
    var oldStart = 0
    var newStart = 0
    anchors.forEach { (oldAnchor, newAnchor) ->
        for (offset in 0 until newAnchor - newStart) {
            val old = previous.getOrNull(oldStart + offset).takeIf { oldStart + offset < oldAnchor }
            result.add(NoteParagraph(old?.id ?: newId(), lines[newStart + offset]))
        }
        if (newAnchor < lines.size) result.add(NoteParagraph(previous[oldAnchor].id, lines[newAnchor]))
        oldStart = oldAnchor + 1
        newStart = newAnchor + 1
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
