package com.example.notesapp.domain.notes.editor

/** The starter sources a diagram can be filled with (mermaid-diagrams#AC-002). Both apps use the same text. */
enum class MermaidTemplate(val source: String) {
    FLOWCHART("flowchart TD\nA[Start]\nB[Finish]\nA --> B"),
    SEQUENCE("sequenceDiagram\nparticipant A\nparticipant B\nA->>B: Hello"),
    CLASS("classDiagram\nclass A\nclass B\nA --> B"),
    STATE("stateDiagram-v2\nstate A\nstate B\n[*] --> A\nA --> B");

    companion object {
        /** True when replacing [source] loses nothing the user wrote: it is empty or still a starter. */
        fun replaceableWithoutAsking(source: String): Boolean = source.isEmpty() || entries.any { it.source == source }
    }
}
