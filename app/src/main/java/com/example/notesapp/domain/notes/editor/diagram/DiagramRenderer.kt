package com.example.notesapp.domain.notes.editor.diagram

/** Draws Mermaid source on the device, without a network request (mermaid-diagrams#AC-013, AC-033). */
interface DiagramRenderer {
    suspend fun render(source: String, palette: DiagramPalette): DiagramRender
}
