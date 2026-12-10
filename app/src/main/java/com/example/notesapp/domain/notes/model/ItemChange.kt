package com.example.notesapp.domain.notes.model

// One change to an owned folder or note, sent to the server as a single request.
sealed interface ItemChange {
    data class Favorite(val isFavorite: Boolean) : ItemChange

    data class Rename(val name: String) : ItemChange

    // The folder description; empty clears it.
    data class Description(val text: String) : ItemChange

    // A null parentId moves the item to the top level (My Notes).
    data class Move(val parentId: String?) : ItemChange

    // The server's item removal (archive).
    data object Archive : ItemChange
}

sealed interface ItemChangeResult {
    // The server merged the change; the caller reloads the account's items.
    data object Applied : ItemChangeResult

    // The request was not applied (HTTP error, no response, conflict, bad configuration). Nothing changed here.
    data object Failed : ItemChangeResult

    // The requesting session ended or was replaced; the caller discards the result.
    data object SessionEnded : ItemChangeResult
}
