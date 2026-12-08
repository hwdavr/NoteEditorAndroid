package com.example.notesapp.ui.tabs.screen

import android.animation.ValueAnimator
import android.icu.text.CompactDecimalFormat
import android.icu.text.NumberFormat
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.model.FolderPreview
import com.example.notesapp.ui.notes.viewmodel.HomeNoteActionUi
import com.example.notesapp.ui.notes.viewmodel.HomeNoteUi
import com.example.notesapp.ui.notes.viewmodel.HomeUiState
import com.example.notesapp.ui.theme.AppColors
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

private val NOTE_CARD_COLORS = listOf(AppColors.Purple, AppColors.Surface, AppColors.Mint, AppColors.Yellow)
private val NOTE_CARD_MIN_HEIGHTS = listOf(187.dp, 129.dp, 131.dp, 165.dp)

// Signed-in Home: loading, loaded, empty and recoverable-error states of the account's read-only note titles.
// onSelectFolder receives null for All Notes and a folder id otherwise.
@Composable
fun HomeScreen(
    parentPadding: PaddingValues,
    state: HomeUiState = HomeUiState.Idle,
    onRetry: () -> Unit = {},
    onSelectFolder: (String?) -> Unit = {},
    noteAction: HomeNoteActionUi = HomeNoteActionUi.None,
    onOpenNoteOptions: (String) -> Unit = {},
    onDismissNoteOptions: () -> Unit = {},
    onArchiveNote: () -> Unit = {},
    onDismissArchiveFailed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Box(modifier.padding(parentPadding)) {
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, end = 16.dp).height(46.dp),
                contentAlignment = Alignment.Center
            ) {
                AppSearch(avatarSize = 36.dp)
            }
            when (state) {
                is HomeUiState.Loaded -> HomeLoaded(
                    state.notes,
                    state.folders,
                    state.allNotesCount,
                    state.selectedFolderId,
                    state.selectedFolderName,
                    onSelectFolder,
                    onOpenNoteOptions
                )
                HomeUiState.Idle -> Unit
                HomeUiState.Loading -> HomeLoading()
                HomeUiState.Empty -> HomeLoaded(
                    emptyList(),
                    emptyList(),
                    0,
                    null,
                    null,
                    onSelectFolder,
                    onOpenNoteOptions
                )
                HomeUiState.Error -> HomeStatus {
                    Text(
                        stringResource(R.string.home_load_error),
                        modifier = Modifier.testTag("notes_load_error"),
                        color = AppColors.Text,
                        fontSize = 14.sp
                    )
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.width(96.dp).heightIn(min = 48.dp).testTag("notes_retry"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Primary)
                    ) {
                        Text(stringResource(R.string.home_retry_action), color = AppColors.Surface, fontSize = 14.sp)
                    }
                }
            }
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 19.dp)
                .size(56.dp).background(AppColors.Primary, RoundedCornerShape(18.dp))
                .testTag("home_floating_add"),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(R.drawable.ic_plus, AppColors.Surface, Modifier.size(26.dp))
        }
        // The sheet is one composable while the note is open, so Archive's progress changes it in place.
        val sheetNote = when (noteAction) {
            is HomeNoteActionUi.Options -> noteAction.note
            is HomeNoteActionUi.Archiving -> noteAction.note
            HomeNoteActionUi.ArchiveFailed, HomeNoteActionUi.None -> null
        }
        if (sheetNote != null) {
            HomeNoteOptionsSheet(
                note = sheetNote,
                archiving = noteAction is HomeNoteActionUi.Archiving,
                onDismiss = onDismissNoteOptions,
                onArchive = onArchiveNote
            )
        }
        if (noteAction == HomeNoteActionUi.ArchiveFailed) {
            ArchiveFailedDialog(onDismiss = onDismissArchiveFailed)
        }
    }
}

@Composable
private fun HomeLoading() {
    val motionEnabled = Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()
    val transition = rememberInfiniteTransition(label = "folder shimmer")
    val animated by transition.animateFloat(
        initialValue = -300f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "folder shimmer position"
    )
    val offset = if (motionEnabled) animated else 120f
    val brush = Brush.linearGradient(
        colors = listOf(AppColors.Purple, AppColors.Surface, AppColors.Purple),
        start = Offset(offset - 180f, 0f),
        end = Offset(offset, 180f)
    )
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp)) {
            AppSectionTitle(R.string.sample_recent)
            Row(
                Modifier.padding(top = 16.dp).horizontalScroll(rememberScrollState())
                    .clearAndSetSemantics {},
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(4) {
                    Box(Modifier.width(96.dp).height(103.dp).background(brush, RoundedCornerShape(12.dp)))
                }
            }
        }
        Column(
            Modifier.padding(top = 16.dp).heightIn(min = 364.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(
                Modifier.size(24.dp).testTag("notes_load_progress"),
                color = AppColors.Primary,
                strokeWidth = 2.dp
            )
            Box(Modifier.height(12.dp))
            AppText(R.string.home_loading_notes, 14, AppColors.Secondary)
        }
    }
}

@Composable
private fun HomeStatus(content: @Composable () -> Unit) {
    Column(
        Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp).fillMaxWidth().heightIn(min = 522.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        content()
    }
}

@Composable
private fun HomeLoaded(
    notes: List<HomeNoteUi>,
    folders: List<FolderPreview>,
    allNotesCount: Int,
    selectedFolderId: String?,
    selectedFolderName: String?,
    onSelectFolder: (String?) -> Unit,
    onOpenNoteOptions: (String) -> Unit
) {
    Column(
        Modifier.fillMaxSize().testTag("notes_loaded_content").verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AppSectionTitle(R.string.sample_recent)
        if (folders.isEmpty()) {
            Text(
                stringResource(R.string.home_empty_folders),
                modifier = Modifier.heightIn(min = 103.dp).padding(start = 12.dp, top = 12.dp)
                    .testTag("home_empty_folders"),
                color = AppColors.Secondary,
                fontSize = 14.sp
            )
        } else {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).testTag("notes_folder_preview"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FolderPreviewCard(
                    name = stringResource(R.string.sample_all),
                    noteCount = allNotesCount,
                    slot = 0,
                    selected = selectedFolderId == null,
                    testTag = "home_all_notes_card",
                    onClick = { onSelectFolder(null) }
                )
                folders.forEachIndexed { index, folder ->
                    FolderPreviewCard(
                        name = folder.name,
                        noteCount = folder.noteCount,
                        slot = index + 1,
                        selected = folder.id == selectedFolderId,
                        testTag = "home_folder_card",
                        onClick = { onSelectFolder(folder.id) }
                    )
                }
            }
        }
        NotesHeading(selectedFolderName)
        if (notes.isEmpty()) {
            Text(stringResource(R.string.home_empty_notes), modifier = Modifier.testTag("notes_empty_message"))
        } else {
            NoteTitleGrid(notes, onOpenNoteOptions)
        }
    }
}

// Names the selected folder; All Notes (null) keeps the plain heading. A long name is cut to one line.
@Composable
private fun NotesHeading(folderName: String?) {
    val heading = if (folderName == null) {
        stringResource(R.string.home_signed_in_title)
    } else {
        stringResource(R.string.home_notes_in_folder_heading, folderName)
    }
    Text(
        heading,
        modifier = Modifier.testTag("home_notes_heading"),
        color = AppColors.Text,
        fontSize = 18.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

// slot is the card's position in the strip (All Notes is 0), which picks its icon, so every card keeps its icon.
@Composable
private fun FolderPreviewCard(
    name: String,
    noteCount: Int,
    slot: Int,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val icons = listOf(R.drawable.ic_notebook, R.drawable.ic_lightbulb, R.drawable.ic_star, R.drawable.ic_heart)
    val iconColors = listOf(AppColors.IconNotebook, AppColors.IconNote, AppColors.IconStar, AppColors.IconFolder)
    val locale = LocalConfiguration.current.locales[0]
    val exactNumber = remember(noteCount, locale) {
        NumberFormat.getIntegerInstance(locale).format(noteCount)
    }
    val exactCount = pluralStringResource(
        R.plurals.home_folder_note_count_accessibility_large,
        noteCount,
        exactNumber
    )
    val compactCount = if (noteCount >= 1_000) {
        remember(noteCount, locale) {
            CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT).format(noteCount)
        }
    } else {
        null
    }
    val visibleCount = if (compactCount != null) {
        stringResource(R.string.home_folder_note_count_compact, compactCount)
    } else {
        exactCount
    }
    Column(
        Modifier.width(96.dp).height(103.dp)
            .background(if (selected) AppColors.Mint else AppColors.Gray, RoundedCornerShape(18.dp))
            .then(
                if (selected) {
                    Modifier.border(2.dp, AppColors.FolderHighlight, RoundedCornerShape(18.dp))
                } else {
                    Modifier
                }
            )
            .testTag(testTag)
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            Modifier.align(Alignment.CenterHorizontally).size(36.dp)
                .background(AppColors.Surface, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(icons[slot % icons.size], iconColors[slot % iconColors.size])
        }
        Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                name,
                modifier = Modifier.fillMaxWidth(),
                color = AppColors.Text,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                visibleCount,
                modifier = Modifier.fillMaxWidth().testTag("home_folder_note_count").semantics {
                    contentDescription = exactCount
                },
                color = AppColors.Text,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// Two columns, filled alternately, matching the approved note grid.
@Composable
private fun NoteTitleGrid(notes: List<HomeNoteUi>, onOpenNoteOptions: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().testTag("notes_title_list"),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        listOf(0, 1).forEach { column ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                notes.withIndex().filter { it.index % 2 == column }.forEach { (index, note) ->
                    NoteTitleCard(
                        note,
                        NOTE_CARD_COLORS[index % NOTE_CARD_COLORS.size],
                        NOTE_CARD_MIN_HEIGHTS[index % NOTE_CARD_MIN_HEIGHTS.size],
                        onOpenNoteOptions
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteTitleCard(
    note: HomeNoteUi,
    color: Color,
    minHeight: androidx.compose.ui.unit.Dp,
    onOpenNoteOptions: (String) -> Unit
) {
    AppCard(color, Modifier.fillMaxWidth().heightIn(min = minHeight).testTag("notes_title_card")) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    note.title ?: stringResource(R.string.home_untitled_note),
                    color = AppColors.Text,
                    fontSize = 15.sp,
                    lineHeight = 20.sp
                )
                if (!note.body.isNullOrBlank()) {
                    Text(
                        note.body,
                        modifier = Modifier.testTag("notes_body_excerpt"),
                        color = AppColors.Secondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        maxLines = 3
                    )
                }
            }
            NoteOptionsButton { onOpenNoteOptions(note.id) }
        }
    }
}

@Composable
private fun NoteOptionsButton(onClick: () -> Unit) {
    val label = stringResource(R.string.folders_more_note_actions)
    Box(
        Modifier.size(48.dp).testTag("home_note_options_button")
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        AppIcon(R.drawable.ic_more_horizontal, AppColors.Secondary, Modifier.size(20.dp))
    }
}

// Options for one Home note. Archive is the only enabled action, and only for an editable note. While its request is
// in flight the sheet cannot be dismissed, so the answer always lands on the sheet that sent it.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeNoteOptionsSheet(note: HomeNoteUi, archiving: Boolean, onDismiss: () -> Unit, onArchive: () -> Unit) {
    val currentlyArchiving by rememberUpdatedState(archiving)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !currentlyArchiving }
    )
    // Back hides this Material3 sheet without asking confirmValueChange, so reopen it while the request is in flight.
    LaunchedEffect(sheetState) {
        snapshotFlow { currentlyArchiving && sheetState.targetValue == SheetValue.Hidden }
            .filter { it }
            .collect { launch { sheetState.show() } }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppColors.Surface,
        modifier = Modifier.testTag("home_note_options_sheet")
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            Row(
                Modifier.padding(bottom = 12.dp).testTag("home_note_options_title"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppIcon(R.drawable.ic_folder, AppColors.Primary, Modifier.size(20.dp))
                Column {
                    Text(
                        note.title ?: stringResource(R.string.home_untitled_note),
                        color = AppColors.Text,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        stringResource(R.string.home_note_options_subtitle),
                        color = AppColors.Secondary,
                        fontSize = 13.sp
                    )
                }
            }
            HorizontalDivider(color = AppColors.Gray)
            DisabledNoteOptionRow(
                R.drawable.ic_star,
                stringResource(R.string.folders_add_to_favorites_action),
                "home_note_favorite_action"
            )
            DisabledNoteOptionRow(
                R.drawable.ic_folder_tree,
                stringResource(R.string.folders_move_to_action),
                "home_note_move_action"
            )
            DisabledNoteOptionRow(
                R.drawable.ic_pencil,
                stringResource(R.string.folders_rename_action),
                "home_note_rename_action"
            )
            ArchiveOptionRow(
                enabled = note.editable && !archiving,
                inProgress = archiving,
                onClick = onArchive
            )
        }
    }
}

// A row whose action is not available yet: shown at half opacity and never enabled.
@Composable
private fun DisabledNoteOptionRow(icon: Int, label: String, testTag: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).alpha(0.5f).testTag(testTag)
            .clickable(enabled = false, role = Role.Button, onClick = {}),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppIcon(icon, AppColors.Text, Modifier.size(18.dp))
        Text(label, color = AppColors.Text, fontSize = 15.sp)
    }
}

// Archive row: at full tint when enabled, half opacity when read-only. While in flight the icon becomes a spinning
// 270-degree arc in the error tint, the label stays "Archive", and the row is disabled.
@Composable
private fun ArchiveOptionRow(enabled: Boolean, inProgress: Boolean, onClick: () -> Unit) {
    val progressLabel = stringResource(R.string.home_note_archive_in_progress)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .alpha(if (enabled || inProgress) 1f else 0.5f)
            .testTag("home_note_archive_action")
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (inProgress) stateDescription = progressLabel },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (inProgress) {
            ArchiveProgressArc(Modifier.size(18.dp).testTag("home_note_archive_progress"))
        } else {
            AppIcon(R.drawable.ic_archive, AppColors.Error, Modifier.size(18.dp))
        }
        Text(stringResource(R.string.home_note_archive_label), color = AppColors.Error, fontSize = 15.sp)
    }
}

// The approved progress frame: a 270-degree arc, 1.5 dp stroke with round caps, turning while the request is in flight.
@Composable
private fun ArchiveProgressArc(modifier: Modifier) {
    val turn by rememberInfiniteTransition(label = "archive-progress").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing), RepeatMode.Restart),
        label = "archive-progress-turn"
    )
    Canvas(modifier) {
        val stroke = 1.5.dp.toPx()
        val inset = stroke / 2
        withTransform({ rotate(turn, pivot = center) }) {
            drawArc(
                color = AppColors.Error,
                startAngle = -90f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
    }
}

// Shown over Home when the archive was not applied; the note is unchanged and the user can reopen the options.
@Composable
private fun ArchiveFailedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("home_note_archive_failed_dialog"),
        containerColor = AppColors.Surface,
        shape = RoundedCornerShape(12.dp),
        title = {
            Text(stringResource(R.string.home_note_archive_failed_title), color = AppColors.Text, fontSize = 20.sp)
        },
        text = {
            Text(
                stringResource(R.string.home_note_archive_failed_message),
                color = AppColors.Secondary,
                fontSize = 14.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 40.dp).testTag("home_note_archive_failed_ok"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Gray)
            ) {
                Text(stringResource(R.string.home_note_archive_failed_ok), color = AppColors.Text, fontSize = 14.sp)
            }
        }
    )
}
