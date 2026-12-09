package com.example.notesapp.domain.notes.model

enum class CollectionKind { ALL_NOTES, FAVORITES, ARCHIVE }

enum class CollectionItemType { NOTE, FOLDER }

// One read-only entry of a collection. A null name renders the localized untitled label; preview is note body text only.
data class CollectionItem(
    val id: String,
    val type: CollectionItemType,
    val name: String?,
    val preview: String? = null
)

// The three collections of one account, each most recently updated first.
data class Collections(
    val allNotes: List<CollectionItem> = emptyList(),
    val favorites: List<CollectionItem> = emptyList(),
    val archive: List<CollectionItem> = emptyList()
) {
    fun items(kind: CollectionKind): List<CollectionItem> = when (kind) {
        CollectionKind.ALL_NOTES -> allNotes
        CollectionKind.FAVORITES -> favorites
        CollectionKind.ARCHIVE -> archive
    }
}

sealed interface CollectionsResult {
    data class Loaded(val collections: Collections) : CollectionsResult

    // The load failed but the user stays signed in, so Folders offers Retry.
    data object Failed : CollectionsResult

    // The requesting session ended or was replaced; the caller discards the result.
    data object SessionEnded : CollectionsResult
}
