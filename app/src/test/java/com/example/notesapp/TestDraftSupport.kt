package com.example.notesapp

import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.DraftStore
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import com.example.notesapp.domain.notes.usecase.EditorDraftUseCase
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow

internal fun emptyDraftsUseCase(
    currentIdentity: () -> DraftAccountIdentity? = { DraftAccountIdentity("test-account", 1L) }
): EditorDraftUseCase {
    val identity = DraftAccountIdentity("test-account", 1L)
    val account = mockk<VerifiedDraftAccount>()
    every { account.currentIdentity() } answers { currentIdentity() }
    every { account.identityChanges } returns MutableStateFlow(identity)

    val store = mockk<DraftStore>()
    coEvery { store.list(any()) } returns emptyList()
    return EditorDraftUseCase(store, account)
}
