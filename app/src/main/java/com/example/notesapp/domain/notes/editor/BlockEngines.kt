package com.example.notesapp.domain.notes.editor

import com.example.notesapp.domain.notes.editor.bookmark.PageDetailsLookup
import com.example.notesapp.domain.notes.editor.diagram.DiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.DiagramRenderer
import com.example.notesapp.domain.notes.editor.highlight.CodeHighlighter
import javax.inject.Inject

/**
 * What blocks need from outside the editor: coloring code, drawing a diagram, writing its SVG for another app and
 * looking up a bookmark's page.
 */
class BlockEngines @Inject constructor(
    val highlighter: CodeHighlighter,
    val diagrams: DiagramRenderer,
    val files: DiagramFiles,
    val pages: PageDetailsLookup
)
