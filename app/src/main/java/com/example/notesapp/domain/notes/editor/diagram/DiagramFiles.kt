package com.example.notesapp.domain.notes.editor.diagram

/** Where a diagram's SVG is put for the app the user shares it with. */
interface DiagramFiles {
    /** The address that app can read [svg] from; null when it could not be written. */
    suspend fun export(svg: String): String?
}
