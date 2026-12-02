package com.example.notesapp.ui.sample.screen

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.theme.AppColors

private data class FolderPreview(
    val name: Int,
    val count: Int,
    @DrawableRes val icon: Int,
    val tint: Color,
    val color: Color,
    val highlighted: Boolean = false
)

// Static preview content of the approved original Home: not account data, never filters or navigates.
private val FOLDER_PREVIEWS = listOf(
    FolderPreview(
        R.string.sample_all,
        R.string.sample_76,
        R.drawable.ic_notebook,
        AppColors.IconNotebook,
        AppColors.Gray
    ),
    FolderPreview(
        R.string.sample_ideas,
        R.string.sample_24,
        R.drawable.ic_lightbulb,
        AppColors.IconNote,
        AppColors.Mint,
        true
    ),
    FolderPreview(
        R.string.sample_favorites,
        R.string.sample_12,
        R.drawable.ic_star,
        AppColors.IconStar,
        AppColors.Yellow
    ),
    FolderPreview(
        R.string.sample_personal,
        R.string.sample_9,
        R.drawable.ic_heart,
        AppColors.IconFolder,
        AppColors.Purple
    ),
    FolderPreview(
        R.string.sample_work,
        R.string.home_folder_work_count,
        R.drawable.ic_briefcase,
        AppColors.IconBriefcase,
        AppColors.Gray
    ),
    FolderPreview(
        R.string.sample_travel,
        R.string.home_folder_travel_count,
        R.drawable.ic_plane,
        AppColors.IconPlane,
        AppColors.Yellow
    )
)

private val NOTE_CARD_COLORS = listOf(AppColors.Purple, AppColors.Surface, AppColors.Mint)

// Signed-in Home: loading, loaded, empty and recoverable-error states of the account's read-only note titles.
@Composable
fun SampleHomeScreen(
    parentPadding: PaddingValues,
    state: HomeUiState = HomeUiState.Idle,
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Box(modifier.padding(parentPadding)) {
        when (state) {
            is HomeUiState.Loaded -> HomeLoaded(state.notes)
            HomeUiState.Idle -> HomeStatus(0.dp) {}
            HomeUiState.Loading -> HomeStatus(LOADING_TOP) {
                CircularProgressIndicator(
                    Modifier.size(24.dp).testTag("notes_load_progress"),
                    color = AppColors.Primary,
                    strokeWidth = 2.dp
                )
                SampleText(R.string.home_loading_notes, 14, AppColors.Secondary)
            }
            HomeUiState.Empty -> HomeStatus(EMPTY_TOP) {
                Text(
                    stringResource(R.string.home_empty_notes),
                    modifier = Modifier.testTag("notes_empty_message"),
                    color = AppColors.Text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            HomeUiState.Error -> HomeStatus(ERROR_TOP) {
                Text(
                    stringResource(R.string.home_load_error),
                    modifier = Modifier.heightIn(min = STATUS_LINE_HEIGHT).testTag("notes_load_error"),
                    color = AppColors.Error,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Button(
                    onClick = onRetry,
                    modifier = Modifier.width(96.dp).heightIn(min = 48.dp).testTag("notes_retry"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Primary)
                ) {
                    Text(
                        stringResource(R.string.home_retry_action),
                        color = AppColors.Surface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

// Status content starts this far below the 64 dp "Notes" header, as in the design frames (loading group at 409,
// empty message at 423, error message at 386 against a 126 dp header bottom).
private val LOADING_TOP = 283.dp
private val EMPTY_TOP = 297.dp
private val ERROR_TOP = 260.dp

// Error line box so the Retry action sits 37 dp below the message top, as designed (12 dp gap).
private val STATUS_LINE_HEIGHT = 25.dp

// The "Notes" header stays above every state except loaded Home, which opens with the Recent Folders section.
@Composable
private fun HomeStatus(top: Dp, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                stringResource(R.string.home_signed_in_title),
                modifier = Modifier.testTag("sample_home_title"),
                color = AppColors.Text,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, top = top, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Top)
        ) {
            content()
        }
    }
}

@Composable
private fun HomeLoaded(notes: List<HomeNoteUi>) {
    Column(
        Modifier.fillMaxSize().testTag("notes_loaded_content").verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SampleSectionTitle(R.string.sample_recent)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).testTag("notes_folder_preview"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FOLDER_PREVIEWS.forEach { FolderPreviewCard(it) }
        }
        SampleText(R.string.sample_notes_ideas, 18)
        NoteTitleGrid(notes)
    }
}

@Composable
private fun FolderPreviewCard(folder: FolderPreview) {
    val shape = RoundedCornerShape(18.dp)
    val outline = if (folder.highlighted) {
        Modifier.border(BorderStroke(2.dp, AppColors.FolderHighlight), shape)
    } else {
        Modifier
    }
    Column(
        Modifier.width(96.dp).background(folder.color, shape).then(outline).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(36.dp).background(AppColors.Surface, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            SampleIcon(folder.icon, folder.tint)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SampleText(folder.name, 15)
            SampleText(folder.count, 12, AppColors.Secondary)
        }
    }
}

// Two columns, filled alternately, matching the approved title-only grid.
@Composable
private fun NoteTitleGrid(notes: List<HomeNoteUi>) {
    Row(
        Modifier.fillMaxWidth().testTag("notes_title_list"),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        listOf(0, 1).forEach { column ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                notes.withIndex().filter { it.index % 2 == column }.forEach { (index, note) ->
                    NoteTitleCard(note, NOTE_CARD_COLORS[index % NOTE_CARD_COLORS.size])
                }
            }
        }
    }
}

@Composable
private fun NoteTitleCard(note: HomeNoteUi, color: Color) {
    SampleCard(color, Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("notes_title_card")) {
        Text(
            note.title ?: stringResource(R.string.home_untitled_note),
            color = AppColors.Text,
            fontSize = 15.sp
        )
    }
}
