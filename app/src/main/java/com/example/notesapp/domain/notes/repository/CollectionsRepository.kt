package com.example.notesapp.domain.notes.repository

import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.CollectionsResult
import com.example.notesapp.domain.notes.model.CreateItemResult

interface CollectionsRepository {
    suspend fun loadCollections(generation: Long): CollectionsResult

    // Creates a folder, or a note with empty content, under parentId (null for the top level). A note uses clientId,
    // so repeating an unanswered create cannot make a second note.
    suspend fun createItem(
        generation: Long,
        type: CollectionItemType,
        parentId: String?,
        name: String,
        sortKey: String,
        clientId: String
    ): CreateItemResult
}
