package com.example.notesapp.ui.editor.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.example.notesapp.domain.notes.editor.bookmark.BookmarkDetails
import com.example.notesapp.domain.notes.editor.bookmark.bookmarkAddress
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.StyledEdit
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.codeText
import com.example.notesapp.domain.notes.editor.richtext.insertBookmark
import com.example.notesapp.domain.notes.editor.richtext.removeCodeBlock
import com.example.notesapp.domain.notes.editor.richtext.withBookmark
import com.example.notesapp.domain.notes.usecase.LookUpBookmarkDetailsUseCase
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * The address being added or edited, apart from the note until it is saved. [targetId] is the bookmark being edited;
 * [focus] is where the body had the cursor when Add was chosen, null when it had no focus. While [lookingUp] the saved
 * address's page is being looked up and the address cannot change.
 */
data class BookmarkSession(val targetId: String?, val draft: String, val focus: Int?, val lookingUp: Boolean = false) {
    /** What Save would store; null while it cannot. */
    val address: String? get() = bookmarkAddress(draft)

    val showsError: Boolean get() = draft.isNotBlank() && address == null

    override fun toString(): String = "BookmarkSession(editing=${targetId != null})"
}

sealed interface BookmarkPrompt {
    data class Actions(val id: String) : BookmarkPrompt
    data class ConfirmDelete(val id: String) : BookmarkPrompt
    data object BrowserError : BookmarkPrompt
}

/** Keeps an unfinished address over recreation of the editor, never in the note or its draft (AC-008). */
internal class BookmarkSessionKeeper(private val saved: SavedStateHandle) {
    fun keep(session: BookmarkSession?) {
        if (session == null) {
            listOf(TARGET, DRAFT, FOCUS).forEach { saved.remove<Any>(it) }
        } else {
            saved[TARGET] = session.targetId
            saved[DRAFT] = session.draft
            saved[FOCUS] = session.focus
        }
    }

    /** The kept session, unless the bookmark it was editing is no longer in [body]. */
    fun restore(body: StyledText): BookmarkSession? {
        val draft = saved.get<String>(DRAFT) ?: return null
        val target = saved.get<String>(TARGET)
        val gone = target != null && body.bookmark(target) == null
        return BookmarkSession(target, draft, saved.get<Int>(FOCUS)).takeUnless { gone }
    }

    private companion object {
        const val TARGET = "bookmark_target"
        const val DRAFT = "bookmark_draft"
        const val FOCUS = "bookmark_focus"
    }
}

/** The bookmark with this identity that can be acted on. */
internal fun StyledText.bookmark(id: String): CodeRange? =
    codes.firstOrNull { it.id == id && it.bookmark?.available == true }

/** The one page lookup that may be out. Dropping it cancels it before its result can be delivered. */
internal class BookmarkLookups(private val lookUp: LookUpBookmarkDetailsUseCase, private val scope: CoroutineScope) {
    private var pending: Job? = null

    fun start(address: String, done: (BookmarkDetails) -> Unit) {
        pending = scope.launch { done(lookUp(address)) }
    }

    /** True when a lookup was out. */
    fun drop(): Boolean {
        val lookup = pending?.takeIf { it.isActive }
        pending = null
        lookup?.cancel()
        return lookup != null
    }
}

/**
 * Bookmarks: the address session and its page lookup, the card's actions and the handoff to a browser. One lookup is
 * out at a time, and dropping it keeps its result from ever reaching the note (web-bookmarks#AC-017, AC-032).
 */
internal class EditorBookmarkActions(
    private val current: () -> EditorUiState,
    private val update: (EditorUiState) -> Unit,
    private val accepting: () -> Boolean,
    private val commit: (EditorUiState, StyledEdit) -> Unit,
    private val keeper: BookmarkSessionKeeper,
    private val lookups: BookmarkLookups
) {
    private val addresses = Channel<String>(Channel.BUFFERED)

    /** Addresses for the screen to hand to a browser. */
    val opened = addresses.receiveAsFlow()

    fun add(bodyFocused: Boolean) {
        val state = current()
        if (!accepting()) return
        val focus = state.selection.low.takeIf { bodyFocused }
        show(state.copy(blocksPanelOpen = false), BookmarkSession(null, "", focus))
    }

    fun draftChanged(draft: String) {
        val session = current().bookmarkSession?.takeUnless { it.lookingUp } ?: return
        show(current(), session.copy(draft = draft))
    }

    fun cancel() {
        dropLookup()
        show(current(), null)
    }

    /** A new or changed address is committed once its lookup is over; an unchanged one keeps its details (AC-004). */
    fun save() {
        val state = current()
        val session = state.bookmarkSession?.takeUnless { it.lookingUp } ?: return
        val address = session.address?.takeIf { accepting() } ?: return
        val unchanged = session.targetId?.let(state.body::bookmark)?.let(state.body::codeText) == address
        show(state, session.copy(lookingUp = true).takeUnless { unchanged })
        if (!unchanged) lookups.start(address) { commitBookmark(address, it) }
    }

    /** Leaves the lookup that is out, closing its address sheet; its result is never used. */
    fun dropLookup() {
        if (!lookups.drop()) return
        if (current().bookmarkSession?.lookingUp == true) show(current(), null)
    }

    // One step of history, in the session that asked and only while the note can still be changed.
    private fun commitBookmark(address: String, details: BookmarkDetails) {
        val session = current().bookmarkSession ?: return
        val allowed = accepting()
        show(current(), null)
        if (!allowed) return
        val closed = current()
        val target = session.targetId
        val edit = if (target == null) {
            closed.body.insertBookmark(session.focus, UUID.randomUUID().toString(), address, details)
        } else {
            closed.body.withBookmark(target, address, details)
        }
        edit?.let { commit(closed, it) }
    }

    fun showActions(id: String) = prompt(BookmarkPrompt.Actions(id).takeIf { canChange(id) })

    fun edit(id: String) {
        val range = current().body.bookmark(id)?.takeIf { canChange(id) }
        val session = range?.let { BookmarkSession(id, current().body.codeText(it), null) }
        show(current().copy(bookmarkPrompt = null), session)
    }

    fun requestDelete(id: String) = prompt(BookmarkPrompt.ConfirmDelete(id).takeIf { canChange(id) })

    fun confirmDelete() {
        val prompt = current().bookmarkPrompt as? BookmarkPrompt.ConfirmDelete ?: return
        prompt(null)
        val state = current()
        state.body.removeCodeBlock(prompt.id)?.takeIf { accepting() }?.let { commit(state, it) }
    }

    fun dismissPrompt() = prompt(null)

    /** A tap on a card, in any note that shows one. The address is checked again at the tap (AC-028). */
    fun open(id: String) {
        val body = current().shownBody
        val range = body.bookmark(id) ?: return
        bookmarkAddress(body.codeText(range))?.let { addresses.trySend(it) }
    }

    fun openFailed() = prompt(BookmarkPrompt.BrowserError)

    private fun canChange(id: String) = accepting() && current().body.bookmark(id) != null

    private fun prompt(prompt: BookmarkPrompt?) = update(current().copy(bookmarkPrompt = prompt))

    private fun show(state: EditorUiState, session: BookmarkSession?) {
        keeper.keep(session)
        update(state.copy(bookmarkSession = session))
    }
}
