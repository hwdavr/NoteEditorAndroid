package com.example.notesapp.domain.notes

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

// Announces that the server merged a change to an owned item, so Home and Folders reload what they show.
// expandFolderId is the folder the Folders tree should open afterwards (the target of a move), or null.
data class ItemsChanged(val expandFolderId: String? = null)

@Singleton
class ItemChangeBus @Inject constructor() {
    private val mutableChanges = MutableSharedFlow<ItemsChanged>(extraBufferCapacity = 8)
    val changes: SharedFlow<ItemsChanged> = mutableChanges.asSharedFlow()

    fun announce(change: ItemsChanged) {
        mutableChanges.tryEmit(change)
    }
}
