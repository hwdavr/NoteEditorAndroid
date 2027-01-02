package com.example.notesapp.domain.notes.editor.bookmark

/** The one deadline of a lookup, from Save, covering resolving, connecting, redirects and reading. */
const val PAGE_DEADLINE_MILLIS = 3_000L

/** Plain text a page says about itself, already cleaned and cut; null where it says nothing usable. */
data class PageDetails(val title: String?, val description: String?) {
    override fun toString(): String = "PageDetails(title=${title != null}, description=${description != null})"
}

/** Looks up a saved address's page. */
interface PageDetailsLookup {
    /** Null when the address may not be requested or the page gave no answer to use. */
    suspend fun lookup(address: String): PageDetails?
}
