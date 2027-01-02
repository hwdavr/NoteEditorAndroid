package com.example.notesapp.ui.editor.viewmodel

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.notes.editor.BlockEngines
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.DraftSync
import com.example.notesapp.domain.notes.editor.EditorContentAccess
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.EditorNote
import com.example.notesapp.domain.notes.editor.EditorNoteLoadException
import com.example.notesapp.domain.notes.editor.highlight.CodeHighlight
import com.example.notesapp.domain.notes.editor.richtext.EditHistory
import com.example.notesapp.domain.notes.editor.richtext.FormulaService
import com.example.notesapp.domain.notes.editor.richtext.LinkSpan
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.domain.notes.editor.richtext.MarkSet
import com.example.notesapp.domain.notes.editor.richtext.StyledEdit
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.TextSelection
import com.example.notesapp.domain.notes.editor.richtext.canLink
import com.example.notesapp.domain.notes.editor.richtext.isChecklist
import com.example.notesapp.domain.notes.editor.richtext.linkAt
import com.example.notesapp.domain.notes.editor.richtext.revealing
import com.example.notesapp.domain.notes.editor.richtext.textSelection
import com.example.notesapp.domain.notes.editor.styledBody
import com.example.notesapp.domain.notes.editor.toStyledText
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.repository.RemoteNote
import com.example.notesapp.domain.notes.repository.RemoteRead
import com.example.notesapp.domain.notes.usecase.BoundEditorDraftUseCase
import com.example.notesapp.domain.notes.usecase.LoadEditorNoteUseCase
import com.example.notesapp.domain.notes.usecase.LookUpBookmarkDetailsUseCase
import com.example.notesapp.domain.notes.usecase.NoteSyncUseCase
import com.example.notesapp.domain.notes.usecase.SyncOutcome
import com.example.notesapp.ui.items.viewmodel.ItemTarget
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "NotesApp/EditorViewModel"

enum class EditorAccess { EDITABLE, READ_ONLY, UNSUPPORTED }

enum class EditorSource { REMOTE, LOCAL }

data class EditorInitialNote(
    val id: String,
    val title: String? = null,
    val body: String? = null,
    val access: EditorAccess,
    val isNew: Boolean,
    val source: EditorSource = if (isNew) EditorSource.LOCAL else EditorSource.REMOTE
)

enum class DraftStatus { NONE, WRITING, SAVED, ERROR }

enum class FormulaValidation { EMPTY, CHECKING, VALID, INVALID }

data class FormulaSheetState(
    val source: String,
    val selection: TextSelection,
    val editingOffset: Int? = null,
    val validation: FormulaValidation = FormulaValidation.EMPTY
) {
    override fun toString(): String = "FormulaSheetState(editing=${editingOffset != null}, validation=$validation)"
}

data class EditorUiState(
    val title: String = "",
    // The text with its marks; the plain text is body.text.
    val body: StyledText = StyledText.EMPTY,
    // Where the cursor or selection is, and the marks the next typing gets when they differ from its surroundings.
    val selection: TextSelection = TextSelection.cursor(0),
    val typingOverride: MarkSet? = null,
    // Changes whenever the model replaces the text itself (load, latest version), so the field resets its value.
    val replaceToken: Long = 0,
    val formatRowOpen: Boolean = false,
    // The blocks panel below the toolbar, as the user left it; see blocksPanelShown.
    val blocksPanelOpen: Boolean = false,
    val formulaSheet: FormulaSheetState? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val access: EditorAccess = EditorAccess.READ_ONLY,
    val loading: Boolean = true,
    val loadError: Boolean = false,
    val sessionEnded: Boolean = false,
    val linkNotice: LinkNotice? = null,
    val status: DraftStatus = DraftStatus.NONE,
    val leaveError: Boolean = false,
    val more: Boolean = false,
    val saveError: Boolean = false,
    val conflict: ConflictUi? = null,
    // The saved note the More actions act on; null while any of them would be unsafe.
    val actionTarget: ItemTarget? = null,
    val isFavorite: Boolean = false,
    val actionRunning: Boolean = false,
    // True once the note is known to exist remotely with nothing waiting to be sent.
    val synced: Boolean = false,
    // True while the favorite or archive failure dialog is up; like any dialog it hides the passive status.
    val actionFailureShown: Boolean = false,
    // The block whose options sheet is open, and the one whose card says Copied.
    val codeSheet: String? = null,
    val copiedBlock: String? = null,
    // The block whose language choice is open, and the colors of the shown blocks by identity.
    val languageSheet: String? = null,
    val highlights: Map<String, CodeHighlight> = emptyMap(),
    // The field the screen is asked to move the cursor to.
    val focusRequest: FocusRequest? = null,
    // The starter waiting for the user to agree that it replaces an edited diagram source.
    val pendingTemplate: PendingTemplate? = null,
    val diagrams: DiagramsState = DiagramsState(),
    val bookmarkSession: BookmarkSession? = null,
    val bookmarkPrompt: BookmarkPrompt? = null
) {
    // The top-bar status and the draft banner, derived from the fields above.
    val display: EditorStatusDisplay get() = deriveEditorStatus(this)

    // What the code cards on screen come from: the kept draft while it is shown.
    val shownBody: StyledText get() = conflict?.takeIf { it.view == ConflictView.DRAFT }?.draftBody ?: body

    // Code takes no formatting and nothing is added inside it; only Undo and Redo work there.
    val textToolsEnabled: Boolean get() = formatEnabled && body.codeAt(selection.low) == null

    // Link needs an editable note and a place a link can go: one line, no formula or other link in the range.
    val linkEnabled: Boolean get() = textToolsEnabled && body.canLink(selection)

    // The link the cursor is in, offered for Open and Remove while the note can be changed.
    val linkAtCursor: LinkSpan?
        get() = if (textToolsEnabled && selection.start == selection.end) body.linkAt(selection.start) else null

    // The Checklist tool shows as active while every line the cursor or selection touches is an item.
    val checklistActive: Boolean get() = textToolsEnabled && body.isChecklist(selection)

    // Nothing is added inside code; a bookmark has no field, so a cursor left at one does not stop Add.
    val addEnabled: Boolean get() = formatEnabled && body.codeAt(selection.low)?.let { it.bookmark != null } != false

    // The address editor, while the note can still be changed.
    val addressSession: BookmarkSession? get() = bookmarkSession?.takeIf { formatEnabled }

    // A note that stops being changeable has no panel to offer.
    val blocksPanelShown: Boolean get() = blocksPanelOpen && addEnabled

    // The marks shown as active: those new typing would receive at a cursor, those every selected character has.
    val activeMarks: MarkSet get() = body.activeMarks(selection, typingOverride)

    // Formatting controls work only on an editable note that is not busy and not showing a conflict for recovery.
    val formatEnabled: Boolean
        get() {
            val recovering = conflict?.view.let { it != null && it != ConflictView.LATEST }
            return !loading && !actionRunning && !recovering && access == EditorAccess.EDITABLE
        }
}

// PROMPT is the dialog, DRAFT the conflicting text, LATEST the saved version, ERROR a failed load of that version.
enum class ConflictView { PROMPT, DRAFT, LATEST, ERROR }

data class ConflictUi(val view: ConflictView, val draftTitle: String, val draftBody: StyledText) {
    // What Copy draft puts on the clipboard: plain text, never marks, with each formula as its source.
    val copyText: String
        get() {
            val body = StringBuilder(draftBody.text)
            draftBody.formulas.asReversed().forEach { body.replace(it.offset, it.offset + 1, it.source) }
            return "$draftTitle\n$body"
        }
}

class EditorViewModel(
    private val initial: EditorInitialNote,
    private val drafts: BoundEditorDraftUseCase,
    private val loadNote: LoadEditorNoteUseCase,
    private val syncer: NoteSyncUseCase,
    private val formulaService: FormulaService,
    engines: BlockEngines,
    saved: SavedStateHandle = SavedStateHandle()
) : ViewModel() {
    private val bookmarkKeeper = BookmarkSessionKeeper(saved)
    private val mutableState = MutableStateFlow(EditorUiState())
    val state = mutableState.asStateFlow()
    private val events = Channel<Unit>(Channel.BUFFERED)
    val backEvents = events.receiveAsFlow()
    private val mutex = Mutex()
    private var revision = 0L
    private var savedRevision = 0L
    private var abandoning = false
    private var loadStarted = false
    private var seed = DraftSync()
    private var note: EditorNote? = null
    private var latest: RemoteNote? = null
    private var refreshing = false
    private var replacements = 0L
    private val history = EditHistory()

    // A change the model makes to the text itself: the field is reset and it is one step of history.
    private val commit: (EditorUiState, StyledEdit) -> Unit = { current, result ->
        if (result.text == current.body) {
            mutableState.value = current.copy(formulaSheet = null)
        } else {
            edit(
                current.copy(
                    body = result.text,
                    selection = result.selection,
                    typingOverride = result.typingOverride,
                    formulaSheet = null,
                    replaceToken = ++replacements
                ),
                EditHistory.Kind.REPLACE
            )
        }
    }

    internal val formulaActions by lazy(LazyThreadSafetyMode.NONE) {
        EditorFormulaActions(
            current = { mutableState.value },
            update = { mutableState.value = it },
            accepting = { accepting },
            service = formulaService,
            scope = viewModelScope,
            commit = commit
        )
    }

    internal val linkActions by lazy(LazyThreadSafetyMode.NONE) {
        EditorLinkActions(
            current = { mutableState.value },
            update = { mutableState.value = it },
            accepting = { accepting },
            commit = commit,
            load = { loadNote(it, drafts.sessionGeneration) },
            scope = viewModelScope
        )
    }

    internal val checklistActions by lazy(LazyThreadSafetyMode.NONE) {
        EditorChecklistActions(
            current = { mutableState.value },
            accepting = { accepting },
            update = { mutableState.value = it },
            apply = { current, body -> edit(current.copy(body = body), EditHistory.Kind.FORMAT) },
            commit = commit
        )
    }

    internal val codeActions by lazy(LazyThreadSafetyMode.NONE) {
        EditorCodeActions(
            current = { mutableState.value },
            update = { mutableState.value = it },
            accepting = { accepting },
            changes = BodyChanges(
                type = ::bodyEdited,
                commit = commit,
                restyle = { current, body -> edit(current.copy(body = body), EditHistory.Kind.FORMAT) }
            ),
            scope = viewModelScope
        )
    }

    internal val bookmarkActions by lazy(LazyThreadSafetyMode.NONE) {
        EditorBookmarkActions(
            current = { mutableState.value },
            update = { mutableState.value = it },
            accepting = { accepting },
            commit = commit,
            keeper = bookmarkKeeper,
            lookups = BookmarkLookups(LookUpBookmarkDetailsUseCase(engines.pages), viewModelScope)
        )
    }

    internal val diagramActions by lazy(LazyThreadSafetyMode.NONE) {
        EditorDiagramActions(
            current = { mutableState.value },
            update = { mutableState.value = it },
            files = engines.files,
            scope = viewModelScope
        )
    }

    init {
        viewModelScope.launch { mutableState.highlightCode(engines.highlighter) }
        viewModelScope.launch { mutableState.renderDiagrams(engines.diagrams) }
        // A note that stops being changeable takes no late page details.
        viewModelScope.launch { mutableState.collect { if (!it.formatEnabled) bookmarkActions.dropLookup() } }
        viewModelScope.launch {
            drafts.identityChanges.collect {
                if (!drafts.isBoundSessionCurrent()) showSessionEnded()
            }
        }
        load()
    }

    fun load() {
        if (mutableState.value.loading && loadStarted) return
        bookmarkActions.dropLookup()
        history.clear()
        loadStarted = true
        mutableState.value = EditorUiState()
        viewModelScope.launch {
            try {
                val remote = if (initial.source == EditorSource.REMOTE) {
                    loadNote(initial.id, drafts.sessionGeneration)
                } else {
                    null
                }
                if (!drafts.isBoundSessionCurrent()) return@launch
                val draft = drafts.load(initial.id)
                if (!drafts.isBoundSessionCurrent()) return@launch
                show(remote, draft)
            } catch (error: DraftStoreException) {
                showLoadFailure(error)
            } catch (error: EditorNoteLoadException) {
                showLoadFailure(error)
            } finally {
                loadStarted = false
            }
        }
    }

    // Unsent or conflicting draft text wins over the loaded note; an acknowledged record does not.
    private fun show(remote: EditorNote?, draft: EditorDraft?) {
        history.clear()
        note = remote
        seed = DraftSync(remote?.version, remote?.paragraphs.orEmpty(), dirty = false)
        val unsent = draft?.takeIf { it.sync.dirty || it.sync.conflict }
        val access = when (remote?.access) {
            EditorContentAccess.EDITABLE -> EditorAccess.EDITABLE
            EditorContentAccess.READ_ONLY -> EditorAccess.READ_ONLY
            EditorContentAccess.UNSUPPORTED -> EditorAccess.UNSUPPORTED
            null -> initial.access
        }
        val remoteBody = remote?.let {
            if (it.paragraphs.isEmpty()) StyledText.plain(it.rawContent.orEmpty()) else it.paragraphs.toStyledText()
        }
        val kept = draft?.sync?.kept
        val conflict = when {
            draft?.sync?.conflict == true -> ConflictUi(ConflictView.PROMPT, draft.title, draft.styledBody)
            kept != null -> ConflictUi(ConflictView.LATEST, kept.title, kept.styledBody)
            else -> null
        }
        val body = unsent?.styledBody ?: remoteBody ?: StyledText.plain(initial.body.orEmpty())
        mutableState.value = EditorUiState(
            title = unsent?.title ?: remote?.title ?: initial.title.orEmpty(),
            body = body,
            selection = body.textSelection(TextSelection.cursor(0)),
            bookmarkSession = bookmarkKeeper.restore(body),
            replaceToken = ++replacements,
            access = access,
            loading = false,
            status = if (unsent != null) DraftStatus.SAVED else DraftStatus.NONE,
            conflict = conflict,
            isFavorite = remote?.isFavorite == true,
            actionFailureShown = mutableState.value.actionFailureShown
        )
        publishTarget()
        if (unsent != null && !unsent.sync.conflict && access == EditorAccess.EDITABLE) synchronize()
    }

    private fun showLoadFailure(error: Exception) {
        Log.w(TAG, "Unable to load editor: ${error.javaClass.simpleName}")
        if (drafts.isBoundSessionCurrent()) {
            mutableState.value = EditorUiState(loading = false, loadError = true)
        } else {
            showSessionEnded()
        }
    }

    private fun showSessionEnded() {
        history.clear()
        bookmarkActions.dropLookup()
        bookmarkKeeper.keep(null)
        note = null
        latest = null
        seed = DraftSync()
        mutableState.value = EditorUiState(loading = false, sessionEnded = true)
    }

    fun titleChanged(value: String) {
        val current = mutableState.value
        edit(current.copy(title = value))
    }

    // The body field reports its value and selection after each change. A new selection with the same text only moves
    // the cursor and ends a pending toggle; a changed text is an edit and the marks follow it (data-model.md section 2).
    fun bodyEdited(text: String, selection: TextSelection, pasted: Boolean = false) {
        val current = mutableState.value
        if (!accepting || checklistActions.revealInstead(text, selection)) return
        if (!pasted && checklistActions.endBlock(text, selection)) return
        val result = current.body.applyEdit(current.selection, text, selection, current.typingOverride, pasted)
        if (current.body == result.text && current.selection != selection) history.breakTypingRun()
        val kind = when {
            pasted -> EditHistory.Kind.PASTE
            text.length < current.body.text.length -> EditHistory.Kind.DELETE
            else -> EditHistory.Kind.TYPING
        }
        val next = current.copy(
            body = result.text,
            selection = result.selection,
            typingOverride = result.typingOverride
        )
        edit(next, kind)
    }

    // A toggle on a selection changes the marks and is an edit; at a cursor it only chooses what typing gets.
    fun toggleMark(mark: Mark) {
        val current = mutableState.value
        if (!accepting) return
        val result = current.body.toggle(mark, current.selection, current.typingOverride)
        edit(current.copy(body = result.text, typingOverride = result.typingOverride), EditHistory.Kind.FORMAT)
    }

    // Body style: removes the marks of a selection (an edit); at a cursor, typing starts unmarked (not an edit).
    fun clearFormatting() {
        val current = mutableState.value
        if (!accepting) return
        val result = current.body.clear(current.selection)
        edit(current.copy(body = result.text, typingOverride = result.typingOverride), EditHistory.Kind.FORMAT)
    }

    fun setFormatRowOpen(open: Boolean) {
        mutableState.value = mutableState.value.copy(formatRowOpen = open)
    }

    // Applies a change to the title, text or marks. Only a change to those is an edit that is saved; a change to
    // nothing but the cursor or the typing marks is shown and nothing else.
    fun replayHistory(forward: Boolean) {
        if (!accepting || !drafts.isBoundSessionCurrent()) return
        val current = mutableState.value
        val result = (if (forward) history.redo(current.body) else history.undo(current.body)) ?: return
        edit(
            current.copy(
                body = result.text,
                selection = result.text.textSelection(result.selection),
                typingOverride = result.typingOverride,
                replaceToken = ++replacements
            )
        )
        // The change may lie in another field than the one with the cursor.
        if (current.body.codes.isNotEmpty() || result.text.codes.isNotEmpty()) codeActions.moveFocus(false)
    }

    private fun edit(next: EditorUiState, kind: EditHistory.Kind? = null) {
        val current = mutableState.value
        if (!drafts.isBoundSessionCurrent() || !accepting) return
        if (next.title == current.title && next.body == current.body) {
            mutableState.value = current.copy(selection = next.selection, typingOverride = next.typingOverride)
            return
        }
        // A change never leaves the cursor in hidden lines. Undo and redo restore the toggles as they were.
        val changed = kind != null && next.body != current.body
        val body = if (changed) next.body.revealing(next.selection) else next.body
        if (kind != null) history.record(current.body, current.selection, body, next.selection, kind)
        revision++
        mutableState.value = next.copy(
            body = body, status = DraftStatus.WRITING, actionTarget = null,
            canUndo = history.canUndo, canRedo = history.canRedo
        )
        viewModelScope.launch { if (persistPending()) synchronize() }
    }

    private val accepting: Boolean get() = mutableState.value.formatEnabled && !refreshing

    private suspend fun persistPending(): Boolean = mutex.withLock {
        while (savedRevision != revision && drafts.isBoundSessionCurrent() && !abandoning) {
            val version = revision
            val snapshot = mutableState.value
            try {
                val server = latest
                val stored = if (server != null) {
                    val kept = syncer.editLatest(drafts, initial.id, snapshot.title, snapshot.body, server)
                    latest = null
                    val conflict = mutableState.value.conflict
                    if (kept != null && conflict != null) {
                        mutableState.value = mutableState.value.copy(
                            conflict = conflict.copy(draftTitle = kept.title, draftBody = kept.styledBody)
                        )
                    }
                    true
                } else {
                    syncer.write(drafts, initial.id, snapshot.title, snapshot.body, seed)
                }
                if (!drafts.isBoundSessionCurrent()) return@withLock false
                savedRevision = version
                if (savedRevision == revision) {
                    mutableState.value = mutableState.value.copy(
                        status = if (stored) DraftStatus.SAVED else DraftStatus.NONE
                    )
                }
            } catch (error: DraftStoreException) {
                Log.w(TAG, "Unable to persist draft: ${error.failure}")
                if (drafts.isBoundSessionCurrent()) {
                    mutableState.value = mutableState.value.copy(status = DraftStatus.ERROR)
                }
                return@withLock false
            }
        }
        drafts.isBoundSessionCurrent() && !abandoning
    }

    private fun synchronize() {
        if (mutableState.value.saveError) return
        val request = syncer.sync(drafts, initial.id)
        viewModelScope.launch {
            val outcome = request.await()
            if (!drafts.isBoundSessionCurrent()) return@launch
            dropArchivedDraft()
            when (outcome) {
                is SyncOutcome.Saved -> saved(outcome.sync)
                SyncOutcome.Held -> Unit
                SyncOutcome.Failed -> mutableState.value = mutableState.value.copy(saveError = true)
                SyncOutcome.Conflict -> showConflict()
                SyncOutcome.SessionEnded -> showSessionEnded()
            }
        }
    }

    // A conflict draft that moved to history is no longer unresolved or shown.
    private suspend fun dropArchivedDraft() {
        val view = mutableState.value.conflict?.view
        if (latest != null || (view != ConflictView.LATEST && view != ConflictView.DRAFT)) return
        val stored = try {
            drafts.load(initial.id)
        } catch (error: DraftStoreException) {
            Log.w(TAG, "Unable to read the draft: ${error.failure}")
            return
        }
        if (!drafts.isBoundSessionCurrent() || stored?.sync?.kept != null || stored?.sync?.conflict == true) return
        mutableState.value = mutableState.value.copy(conflict = null)
    }

    private fun saved(sync: DraftSync?) {
        // Without a known acknowledgement there is nothing to report as saved.
        if (sync == null) return
        seed = sync
        if (savedRevision != revision) return
        mutableState.value = mutableState.value.copy(
            status = DraftStatus.NONE,
            saveError = false,
            synced = seed.baseVersion != null
        )
        publishTarget()
    }

    fun retrySave() {
        // A failed draft write shows as saving again, so a repeated failure shows (and is announced) again.
        val current = mutableState.value
        mutableState.value = current.copy(
            saveError = false,
            status = if (current.status == DraftStatus.ERROR) DraftStatus.WRITING else current.status
        )
        viewModelScope.launch { if (persistPending()) synchronize() }
    }

    private suspend fun showConflict() {
        val draft = try {
            drafts.load(initial.id)
        } catch (error: DraftStoreException) {
            Log.w(TAG, "Unable to read the conflicting draft: ${error.failure}")
            null
        }
        if (!drafts.isBoundSessionCurrent()) return
        val current = mutableState.value
        // A queued exchange reports the same conflict again; keep the view the user chose.
        if (current.conflict != null && current.conflict.view != ConflictView.LATEST) return
        mutableState.value = current.copy(
            conflict = ConflictUi(
                ConflictView.PROMPT,
                draft?.title ?: current.title,
                draft?.styledBody ?: current.body
            ),
            saveError = false,
            more = false,
            actionTarget = null
        )
    }

    fun viewDraft() = showView(ConflictView.DRAFT)

    // Also retries a failed load. The draft is not changed.
    fun viewLatest() {
        val conflict = mutableState.value.conflict ?: return
        viewModelScope.launch {
            val stored = try {
                drafts.load(initial.id)
            } catch (error: DraftStoreException) {
                Log.w(TAG, "Unable to read the draft: ${error.failure}")
                showView(ConflictView.ERROR)
                return@launch
            }
            // Once the user has edited the latest version, that text is the current one.
            if (stored != null && !stored.sync.conflict && stored.sync.dirty) {
                history.clear()
                mutableState.value = mutableState.value.copy(
                    canUndo = false, canRedo = false,
                    title = stored.title,
                    body = stored.styledBody,
                    selection = stored.styledBody.textSelection(TextSelection.cursor(0)),
                    typingOverride = null,
                    replaceToken = ++replacements,
                    conflict = conflict.copy(view = ConflictView.LATEST)
                )
                return@launch
            }
            when (val read = syncer.latest(drafts, initial.id)) {
                is RemoteRead.Found -> showLatest(read.note, stored?.sync?.conflict == true)
                RemoteRead.Failed -> showView(ConflictView.ERROR)
                RemoteRead.SessionEnded -> showSessionEnded()
            }
        }
    }

    private fun showLatest(remote: RemoteNote, unresolved: Boolean) {
        val conflict = mutableState.value.conflict ?: return
        if (!drafts.isBoundSessionCurrent()) return
        val paragraphs = syncer.paragraphs(remote.content)
        latest = remote.takeIf { unresolved && paragraphs != null }
        history.clear()
        seed = DraftSync(remote.version, paragraphs.orEmpty(), dirty = false)
        val body = (paragraphs ?: syncer.protectedParagraphs(remote.content))?.toStyledText()
            ?: StyledText.plain(remote.content)
        mutableState.value = mutableState.value.copy(
            canUndo = false, canRedo = false,
            title = remote.title,
            body = body,
            selection = body.textSelection(TextSelection.cursor(0)),
            typingOverride = null,
            replaceToken = ++replacements,
            access = if (paragraphs == null) EditorAccess.UNSUPPORTED else EditorAccess.EDITABLE,
            status = DraftStatus.NONE,
            conflict = conflict.copy(view = ConflictView.LATEST)
        )
    }

    private fun showView(view: ConflictView) {
        val conflict = mutableState.value.conflict ?: return
        mutableState.value = mutableState.value.copy(conflict = conflict.copy(view = view))
    }

    // More actions need a saved, editable note with nothing unsent, failed or in conflict.
    private fun publishTarget() {
        val current = mutableState.value
        val version = seed.baseVersion
        val eligible = current.access == EditorAccess.EDITABLE && current.status == DraftStatus.NONE &&
            !current.saveError && current.conflict == null && version != null && !current.loading
        mutableState.value = current.copy(
            actionTarget = if (eligible) {
                ItemTarget(
                    initial.id,
                    CollectionItemType.NOTE,
                    current.title,
                    version,
                    current.isFavorite,
                    note?.parentId
                )
            } else {
                null
            }
        )
    }

    fun actionFailureShown(shown: Boolean) {
        mutableState.value = mutableState.value.copy(actionFailureShown = shown)
    }

    fun actionRunning(running: Boolean) {
        mutableState.value = mutableState.value.copy(actionRunning = running || refreshing)
    }

    // A merged action changed the note's revision; read it again before anything else is sent.
    fun actionApplied() {
        refreshing = true
        mutableState.value = mutableState.value.copy(actionTarget = null, actionRunning = true, more = false)
        viewModelScope.launch {
            try {
                val remote = loadNote(initial.id, drafts.sessionGeneration)
                if (!drafts.isBoundSessionCurrent()) return@launch
                show(remote, drafts.load(initial.id))
            } catch (error: DraftStoreException) {
                showLoadFailure(error)
            } catch (error: EditorNoteLoadException) {
                showLoadFailure(error)
            } finally {
                refreshing = false
                mutableState.value = mutableState.value.copy(actionRunning = false)
            }
        }
    }

    fun back() {
        if (mutableState.value.sessionEnded) {
            viewModelScope.launch { events.send(Unit) }
            return
        }
        viewModelScope.launch {
            if (persistPending()) {
                events.send(Unit)
            } else if (drafts.isBoundSessionCurrent()) mutableState.value = mutableState.value.copy(leaveError = true)
        }
    }

    fun retryLeave() {
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(status = DraftStatus.WRITING)
            if (persistPending()) {
                synchronize()
                events.send(Unit)
            } else if (drafts.isBoundSessionCurrent()) mutableState.value = mutableState.value.copy(leaveError = true)
        }
    }

    fun discardAndLeave() {
        abandoning = true
        mutableState.value = mutableState.value.copy(leaveError = false)
        viewModelScope.launch { mutex.withLock { events.send(Unit) } }
    }

    fun setMore(open: Boolean) {
        mutableState.value = mutableState.value.copy(more = open)
    }
}
