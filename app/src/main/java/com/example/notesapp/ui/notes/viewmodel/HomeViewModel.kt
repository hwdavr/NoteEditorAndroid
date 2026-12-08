package com.example.notesapp.ui.notes.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.model.ArchiveResult
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.domain.notes.model.HomePreview
import com.example.notesapp.domain.notes.model.HomePreviewResult
import com.example.notesapp.domain.notes.repository.ArchiveRepository
import com.example.notesapp.domain.notes.repository.HomePreviewRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// A null title renders the localized "Untitled note" label. editable is false for read-only notes (archive disabled).
data class HomeNoteUi(
    val id: String,
    val title: String?,
    val body: String? = null,
    val editable: Boolean = false
)

sealed interface HomeUiState {
    // Signed-in Home body before any note request is shown: the header and tab bar over an empty body.
    data object Idle : HomeUiState

    data object Loading : HomeUiState

    // notes are the visible notes for selectedFolderId (null = All Notes); allNotesCount is the All Notes card count.
    data class Loaded(
        val notes: List<HomeNoteUi>,
        val folders: List<FolderPreview> = emptyList(),
        val selectedFolderId: String? = null,
        val allNotesCount: Int = notes.size
    ) : HomeUiState {
        // null while All Notes is selected.
        val selectedFolderName: String?
            get() = folders.firstOrNull { it.id == selectedFolderId }?.name
    }

    data object Empty : HomeUiState

    data object Error : HomeUiState
}

// The note options sheet and the archive request it starts. Only one note action is active at a time.
sealed interface HomeNoteActionUi {
    data object None : HomeNoteActionUi

    // The options sheet for note; Archive is enabled only for an editable note.
    data class Options(val note: HomeNoteUi) : HomeNoteActionUi

    // The sheet stays open while the archive request for note is in flight; Archive shows progress.
    data class Archiving(val note: HomeNoteUi) : HomeNoteActionUi

    // The archive was not applied; the error dialog is shown over Home.
    data object ArchiveFailed : HomeNoteActionUi
}

// Holds the signed-in session's titles and the selected folder for as long as that session lasts, so leaving and
// returning to the Home tab keeps them. A session change discards them and cancels the pending load.
@HiltViewModel
class HomeViewModel @Inject constructor(
    sessions: SessionRepository,
    private val previews: HomePreviewRepository,
    private val archives: ArchiveRepository
) : ViewModel() {
    private val mutableState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = mutableState.asStateFlow()

    private val mutableNoteAction = MutableStateFlow<HomeNoteActionUi>(HomeNoteActionUi.None)
    val noteAction: StateFlow<HomeNoteActionUi> = mutableNoteAction.asStateFlow()

    private var generation: Long? = null
    private var loadJob: Job? = null
    private var archiveJob: Job? = null
    private var preview: HomePreview? = null
    private var selectedFolderId: String? = null

    init {
        viewModelScope.launch {
            sessions.state
                .map { (it as? SessionState.SignedIn)?.generation }
                .distinctUntilChanged()
                .collect(::onSessionChanged)
        }
    }

    fun retry() {
        if (mutableState.value != HomeUiState.Error) return
        generation?.let(::load)
    }

    // null selects All Notes. Selecting a folder keeps it selected; a folder that is not on Home is ignored.
    fun selectFolder(folderId: String?) {
        val current = preview ?: return
        if (folderId != null && current.folders.none { it.id == folderId }) return
        selectedFolderId = folderId
        mutableState.value = loaded(current)
    }

    // Opens the options sheet for a visible note. Nothing opens while another note action is active.
    fun openNoteOptions(noteId: String) {
        if (mutableNoteAction.value != HomeNoteActionUi.None) return
        val note = (mutableState.value as? HomeUiState.Loaded)?.notes?.firstOrNull { it.id == noteId } ?: return
        mutableNoteAction.value = HomeNoteActionUi.Options(note)
    }

    // Scrim and back dismiss the sheet, except while the archive request is in flight.
    fun dismissNoteOptions() {
        if (mutableNoteAction.value is HomeNoteActionUi.Archiving) return
        mutableNoteAction.value = HomeNoteActionUi.None
    }

    fun dismissArchiveFailed() {
        if (mutableNoteAction.value == HomeNoteActionUi.ArchiveFailed) mutableNoteAction.value = HomeNoteActionUi.None
    }

    // Sends one archive request for the open note. The note leaves Home only when the server merges it.
    fun archiveNote() {
        val options = mutableNoteAction.value as? HomeNoteActionUi.Options ?: return
        val activeGeneration = generation ?: return
        val note = preview?.notes?.firstOrNull { it.id == options.note.id } ?: return
        if (!note.editable) return
        mutableNoteAction.value = HomeNoteActionUi.Archiving(options.note)
        archiveJob?.cancel()
        archiveJob = viewModelScope.launch {
            val result = archives.archive(activeGeneration, note)
            if (generation != activeGeneration) return@launch
            when (result) {
                is ArchiveResult.Archived -> {
                    removeNote(result.noteId)
                    mutableNoteAction.value = HomeNoteActionUi.None
                }
                ArchiveResult.Failed -> mutableNoteAction.value = HomeNoteActionUi.ArchiveFailed
                ArchiveResult.SessionEnded -> mutableNoteAction.value = HomeNoteActionUi.None
            }
        }
    }

    private fun onSessionChanged(current: Long?) {
        loadJob?.cancel()
        resetNoteAction()
        generation = current
        mutableState.value = HomeUiState.Loading
        preview = null
        selectedFolderId = null
        current?.let(::load)
    }

    private fun load(forGeneration: Long) {
        loadJob?.cancel()
        resetNoteAction()
        mutableState.value = HomeUiState.Loading
        preview = null
        selectedFolderId = null
        loadJob = viewModelScope.launch {
            val result = previews.loadPreview(forGeneration)
            if (generation != forGeneration) return@launch
            when (result) {
                is HomePreviewResult.Loaded -> {
                    preview = result.preview
                    mutableState.value = loaded(result.preview)
                }
                HomePreviewResult.Failed -> mutableState.value = HomeUiState.Error
                HomePreviewResult.SessionEnded -> Unit
            }
        }
    }

    private fun resetNoteAction() {
        archiveJob?.cancel()
        archiveJob = null
        mutableNoteAction.value = HomeNoteActionUi.None
    }

    // Drops the archived note and lowers the counts of the folders that held it, so Home matches the server.
    private fun removeNote(noteId: String) {
        val current = preview ?: return
        val removed = current.notes.firstOrNull { it.id == noteId } ?: return
        val updated = current.copy(
            folders = current.folders.map { folder ->
                if (folder.id in removed.folderIds) folder.copy(noteCount = folder.noteCount - 1) else folder
            },
            notes = current.notes - removed
        )
        preview = updated
        mutableState.value = loaded(updated)
    }

    private fun loaded(current: HomePreview): HomeUiState.Loaded {
        val selected = selectedFolderId
        return HomeUiState.Loaded(
            notes = current.notes
                .filter { selected == null || selected in it.folderIds }
                .map { HomeNoteUi(it.id, it.title, it.body, it.editable) },
            folders = current.folders,
            selectedFolderId = selected,
            allNotesCount = current.notes.size
        )
    }
}
