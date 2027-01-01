package com.example.notesapp.domain.notes.editor.diagram

/** Keeps each SVG it was given and answers with an address for it, or with null while [fails]. */
class FakeDiagramFiles(var fails: Boolean = false) : DiagramFiles {
    val exported = mutableListOf<String>()

    override suspend fun export(svg: String): String? {
        if (fails) return null
        exported += svg
        return "content://test/diagram-${exported.size}.svg"
    }
}
