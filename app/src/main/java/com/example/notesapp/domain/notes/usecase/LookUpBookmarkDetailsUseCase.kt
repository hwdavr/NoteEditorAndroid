package com.example.notesapp.domain.notes.usecase

import com.example.notesapp.domain.notes.editor.bookmark.BookmarkDetails
import com.example.notesapp.domain.notes.editor.bookmark.PAGE_DEADLINE_MILLIS
import com.example.notesapp.domain.notes.editor.bookmark.PageDetailsLookup
import com.example.notesapp.domain.notes.editor.bookmark.bookmarkHost
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What a bookmark shows for a new or changed address: the page's own words, and its host wherever there are none
 * (web-bookmarks#AC-003, AC-013, AC-015). It always answers within the deadline.
 */
class LookUpBookmarkDetailsUseCase(private val pages: PageDetailsLookup) {
    suspend operator fun invoke(address: String): BookmarkDetails {
        val found = withTimeoutOrNull(PAGE_DEADLINE_MILLIS) { pages.lookup(address) }
        return BookmarkDetails(found?.title ?: bookmarkHost(address), found?.description.orEmpty())
    }
}
