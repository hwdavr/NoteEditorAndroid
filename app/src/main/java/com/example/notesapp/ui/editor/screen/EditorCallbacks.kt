package com.example.notesapp.ui.editor.screen

internal data class EditorCallbacks(
    val title: (String) -> Unit,
    val body: (String) -> Unit,
    val back: () -> Unit,
    val more: () -> Unit,
    val dismissMore: () -> Unit,
    val manage: (EditorManage) -> Unit = {},
    val retryLoad: () -> Unit,
    val retryLeave: () -> Unit,
    val discard: () -> Unit,
    val recover: (EditorRecovery) -> Unit = {}
)

// The choices offered after a failed save or a conflict.
internal enum class EditorRecovery { RETRY_SAVE, LEAVE, VIEW_DRAFT, VIEW_LATEST }

// The More rows that can run.
internal enum class EditorManage { FAVORITE, MOVE, RENAME, ARCHIVE }
