package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.model.NoteTitle
import com.example.notesapp.ui.components.NoteCard
import com.example.notesapp.ui.editor.viewmodel.LinkCandidates
import com.example.notesapp.ui.editor.viewmodel.LinkPickerUiState
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.tabs.screen.AppSearchField
import com.example.notesapp.ui.tabs.screen.SearchInput
import com.example.notesapp.ui.tabs.screen.rememberKeyboardDismissOnDrag
import com.example.notesapp.ui.theme.AppColors

// The full-screen choice of a note to link to: the header of the Move to picker, the search field and the All Notes
// cards. [currentTitle] names the note that will hold the link.
@Composable
internal fun LinkPickerScreenContent(state: LinkPickerUiState, currentTitle: String, callbacks: LinkPickerCallbacks) {
    Column(
        Modifier.fillMaxSize().background(AppColors.Background).statusBarsPadding().navigationBarsPadding()
            .imePadding().testTag("link_picker_screen")
    ) {
        PickerHeader(currentTitle, callbacks.back)
        AppSearchField(
            SearchInput(state.query, callbacks.search, "link_picker_search", "link_picker_search_clear"),
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            R.string.note_link_picker_search_placeholder
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val candidates = state.candidates) {
                LinkCandidates.Loading -> LoadingNotes()
                LinkCandidates.Failed -> PickerMessage(R.string.note_link_picker_error, AppColors.Error)
                LinkCandidates.SessionEnded -> PickerMessage(R.string.editor_session_ended, AppColors.Secondary)
                is LinkCandidates.Ready -> when {
                    candidates.none -> PickerMessage(R.string.note_link_picker_empty, AppColors.Secondary)
                    candidates.matches.isEmpty() ->
                        PickerMessage(R.string.note_link_picker_no_matches, AppColors.Secondary)
                    else -> CandidateList(candidates.matches, callbacks.pick)
                }
            }
        }
        if (state.candidates == LinkCandidates.Failed) {
            RetryButton(callbacks.retry)
        }
    }
}

@Composable
private fun RetryButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp).height(50.dp)
            .testTag("link_picker_retry"),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Primary)
    ) {
        Text(
            stringResource(R.string.note_link_picker_retry),
            color = AppColors.OnPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun PickerHeader(currentTitle: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val backLabel = stringResource(R.string.note_link_picker_back)
        Box(
            Modifier.size(48.dp).clickable(role = Role.Button, onClick = onBack).testTag("link_picker_back")
                .semantics { contentDescription = backLabel },
            Alignment.Center
        ) {
            AppIcon(R.drawable.ic_chevron_left, AppColors.Text, Modifier.size(22.dp))
        }
        Column {
            Text(
                stringResource(R.string.note_link_picker_title),
                color = AppColors.Text,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                currentTitle.ifBlank { stringResource(R.string.home_untitled_note) },
                color = AppColors.Secondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CandidateList(notes: List<NoteTitle>, pick: (NoteTitle) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().nestedScroll(rememberKeyboardDismissOnDrag()),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(notes, key = { it.id }) { note ->
            NoteCard(
                note.title,
                note.body?.takeIf { it.isNotBlank() },
                "link_picker_note",
                "link_picker_note_preview"
            ) { pick(note) }
        }
    }
}

// State messages sit in the middle of the space left below the search field and above Retry or the keyboard.
@Composable
private fun LoadingNotes() {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(
            Modifier.size(24.dp).testTag("link_picker_loading"),
            color = AppColors.Primary,
            strokeWidth = 2.dp
        )
        Spacer(Modifier.height(12.dp))
        MessageText(R.string.note_link_picker_loading, AppColors.Secondary)
    }
}

@Composable
private fun PickerMessage(text: Int, color: Color) {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        MessageText(text, color)
    }
}

@Composable
private fun MessageText(text: Int, color: Color) {
    Text(
        stringResource(text),
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("link_picker_message"),
        color = color,
        fontSize = 12.sp,
        textAlign = TextAlign.Center
    )
}
