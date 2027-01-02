package com.example.notesapp.domain.notes.editor.bookmark

/**
 * What a bookmark block shows besides its address. [description] is null when the stored block has none. A bookmark
 * that is not [available] stands in for stored data that cannot be kept on a save, so it is shown and never written.
 */
data class BookmarkDetails(val title: String, val description: String? = null, val available: Boolean = true) {
    override fun toString(): String = "BookmarkDetails(available=$available)"

    companion object {
        /** The details of a bookmark whose page was not looked up. */
        fun hostOnly(address: String) = BookmarkDetails(bookmarkHost(address), "")

        val UNAVAILABLE = BookmarkDetails("", null, available = false)
    }
}
