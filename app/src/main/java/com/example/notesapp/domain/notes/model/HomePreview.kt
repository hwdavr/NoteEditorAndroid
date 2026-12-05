package com.example.notesapp.domain.notes.model

/** Account-scoped, read-only Home data. */
data class FolderPreview(val id: String, val name: String, val noteCount: Int)
data class HomePreview(val folders: List<FolderPreview>, val notes: List<NoteTitle>)

sealed interface HomePreviewResult {
    data class Loaded(val preview: HomePreview) : HomePreviewResult
    data object Failed : HomePreviewResult
    data object SessionEnded : HomePreviewResult
}
