package com.example.notesapp.domain.notes.repository

import com.example.notesapp.domain.notes.model.CollectionsResult

interface CollectionsRepository {
    suspend fun loadCollections(generation: Long): CollectionsResult
}
