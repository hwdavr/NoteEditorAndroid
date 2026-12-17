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

// One active entry of the My Notes tree or of the items shared with the account. A null parentId is a top-level item;
// sortKey orders siblings.
data class TreeItem(
    val id: String,
    val type: CollectionItemType,
    val name: String?,
    val parentId: String?,
    val sortKey: String,
    // Item version this device last synced; every change sends it. Null when the server did not return one.
    val version: Long? = null,
    val isFavorite: Boolean = false,
    // Folder description (the item content of a folder); empty for a note.
    val description: String = "",
    // Readable body text of a note, which search reads; empty for a folder.
    val body: String = "",
    // False for a shared item the account may only read.
    val editable: Boolean = true
)

// The three collections of one account, each most recently updated first, its owned notes tree and the items shared
// with it.
data class Collections(
    val allNotes: List<CollectionItem> = emptyList(),
    val favorites: List<CollectionItem> = emptyList(),
    val archive: List<CollectionItem> = emptyList(),
    val tree: List<TreeItem> = emptyList(),
    val shared: List<TreeItem> = emptyList()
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

sealed interface CreateItemResult {
    // The server created the item; the caller reloads the account's items.
    data class Created(val id: String) : CreateItemResult

    // The request was not applied (HTTP error, no response, bad configuration). Nothing changed on this device.
    data object Failed : CreateItemResult

    // The requesting session ended or was replaced; the caller discards the result.
    data object SessionEnded : CreateItemResult
}

// Sort key that places a new item after its siblings: the largest existing key with a "0" appended.
object SortKeys {
    const val FIRST = "a0"

    fun after(siblingKeys: List<String>): String = siblingKeys.maxOrNull()?.let { it + "0" } ?: FIRST
}
