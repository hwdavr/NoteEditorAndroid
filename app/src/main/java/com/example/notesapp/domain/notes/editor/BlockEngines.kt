package com.example.notesapp.domain.notes.editor

import com.example.notesapp.domain.notes.editor.diagram.DiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.DiagramRenderer
import com.example.notesapp.domain.notes.editor.highlight.CodeHighlighter
import javax.inject.Inject

/** What code and diagram blocks need: coloring code, drawing a diagram and writing its SVG for another app. */
class BlockEngines @Inject constructor(
    val highlighter: CodeHighlighter,
    val diagrams: DiagramRenderer,
    val files: DiagramFiles
)
