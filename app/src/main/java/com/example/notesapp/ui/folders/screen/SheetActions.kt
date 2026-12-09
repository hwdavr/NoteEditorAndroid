package com.example.notesapp.ui.folders.screen

import com.example.notesapp.domain.notes.model.CollectionItemType

// What the sheets report to the Folders view model.
class SheetActions(
    val onChooseKind: (CollectionItemType) -> Unit = {},
    val onNameChange: (String) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onDismiss: () -> Unit = {}
)
