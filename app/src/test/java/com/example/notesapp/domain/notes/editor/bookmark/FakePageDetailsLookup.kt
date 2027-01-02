package com.example.notesapp.domain.notes.editor.bookmark

import kotlinx.coroutines.CompletableDeferred

/**
 * A page lookup a test answers. With nothing set it finds nothing at once; [hold] keeps the next lookups waiting
 * until [answer] is called. [requested] lists every address asked for.
 */
class FakePageDetailsLookup : PageDetailsLookup {
    val requested = mutableListOf<String>()
    var found: PageDetails? = null
    private var held: CompletableDeferred<PageDetails?>? = null

    fun hold() {
        held = CompletableDeferred()
    }

    fun answer(details: PageDetails?) {
        checkNotNull(held).complete(details)
    }

    override suspend fun lookup(address: String): PageDetails? {
        requested += address
        return held?.await() ?: found
    }
}
