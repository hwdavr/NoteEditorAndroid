package com.example.notesapp.domain.notes.repository

import com.example.notesapp.domain.notes.model.ItemChange
import com.example.notesapp.domain.notes.model.ItemChangeResult

interface ItemActionsRepository {
    // Sends one change for the item at the version this device last synced.
    suspend fun change(generation: Long, itemId: String, version: Long, change: ItemChange): ItemChangeResult
}
