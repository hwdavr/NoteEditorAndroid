package com.example.notesapp.domain.notes.repository

import com.example.notesapp.domain.notes.model.NoteTitleResult

interface NoteTitleRepository {
    // Loads the titles for the signed-in session identified by [generation].
    suspend fun loadTitles(generation: Long): NoteTitleResult
}
