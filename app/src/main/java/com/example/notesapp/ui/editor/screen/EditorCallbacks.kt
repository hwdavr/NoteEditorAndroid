package com.example.notesapp.ui.editor.screen

internal data class EditorCallbacks(
    val title: (String) -> Unit,
    val body: (String) -> Unit,
    val back: () -> Unit,
    val more: () -> Unit,
    val dismissMore: () -> Unit,
    val retryLoad: () -> Unit,
    val retryLeave: () -> Unit,
    val discard: () -> Unit
)
