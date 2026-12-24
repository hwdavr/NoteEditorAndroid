package com.example.notesapp.domain.notes.usecase

import com.example.notesapp.domain.notes.model.HomePreviewResult
import com.example.notesapp.domain.notes.model.NoteTitleResult
import com.example.notesapp.domain.notes.repository.HomePreviewRepository
import javax.inject.Inject

// The notes a link can point at: every non-archived note the account can open, shared ones included, except the
// note that holds the link.
class LoadLinkCandidatesUseCase @Inject constructor(
    private val previews: HomePreviewRepository
) {
    suspend operator fun invoke(currentNoteId: String, sessionGeneration: Long): NoteTitleResult =
        when (val result = previews.loadPreview(sessionGeneration)) {
            is HomePreviewResult.Loaded ->
                NoteTitleResult.Loaded(result.preview.notes.filter { it.id != currentNoteId })
            HomePreviewResult.Failed -> NoteTitleResult.Failed
            HomePreviewResult.SessionEnded -> NoteTitleResult.SessionEnded
        }
}
