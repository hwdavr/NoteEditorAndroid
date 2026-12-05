package com.example.notesapp.domain.notes.repository

import com.example.notesapp.domain.notes.model.HomePreviewResult

interface HomePreviewRepository {
    suspend fun loadPreview(generation: Long): HomePreviewResult
}
