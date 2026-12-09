package com.example.notesapp.ui.folders.screen

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.ui.folders.viewmodel.FoldersSheetUi
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.theme.AppColors

// The bottom sheet over the Folders tab, in the approved edge-attached iOS style: `background` fill, 28 dp top
// corners, a centred heading, 52 dp rows and 50 dp buttons. The name step stays open while the keyboard is shown.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersSheet(sheet: FoldersSheetUi, actions: SheetActions) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = actions.onDismiss,
        sheetState = sheetState,
        containerColor = AppColors.Background,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { SheetGrabber() },
        windowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.testTag(sheetTag(sheet))
    ) {
        Column(Modifier.padding(horizontal = 16.dp).imePadding()) {
            when (sheet) {
                is FoldersSheetUi.Add -> AddSheet(sheet, actions)
                is FoldersSheetUi.Name -> NameSheet(sheet, actions)
                is FoldersSheetUi.Actions -> ActionsSheet(sheet)
            }
            // Room for the system's home-indicator band, or the navigation bar if taller: the system draws it.
            Spacer(Modifier.height(BOTTOM_GAP))
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars.union(INDICATOR_BAND)))
        }
    }
}

// The design's grabber: 36 x 5 dp, 8 dp from the top, with the title 26 dp from the top.
@Composable
private fun SheetGrabber() {
    Box(
        Modifier.padding(top = 8.dp, bottom = 13.dp).size(width = 36.dp, height = 5.dp)
            .background(AppColors.SheetGrabber, RoundedCornerShape(3.dp))
    )
}

private val BOTTOM_GAP = 12.dp
private val INDICATOR_BAND = WindowInsets(bottom = 34.dp)

private fun sheetTag(sheet: FoldersSheetUi) = when (sheet) {
    is FoldersSheetUi.Add -> "folders_add_sheet"
    is FoldersSheetUi.Name -> "folders_add_name_sheet"
    is FoldersSheetUi.Actions -> "folders_actions_sheet"
}

@Composable
private fun SheetHeading(title: String, subtitle: String, tag: String) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = 17.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            title,
            color = AppColors.Text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.heightIn(min = 23.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(subtitle, color = AppColors.Secondary, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun AddSheet(sheet: FoldersSheetUi.Add, actions: SheetActions) {
    SheetHeading(
        sheet.parentName ?: stringResource(R.string.sample_my_notes),
        stringResource(R.string.folders_add_sheet_subtitle),
        "folders_add_heading"
    )
    OptionRow(
        R.drawable.ic_folder,
        stringResource(R.string.folders_add_new_folder_option),
        "folders_add_new_folder",
        AppColors.Text
    ) { actions.onChooseKind(CollectionItemType.FOLDER) }
    OptionRow(
        R.drawable.ic_file_text,
        stringResource(R.string.folders_add_new_note_option),
        "folders_add_new_note",
        AppColors.Text
    ) { actions.onChooseKind(CollectionItemType.NOTE) }
}

@Composable
private fun NameSheet(sheet: FoldersSheetUi.Name, actions: SheetActions) {
    val folder = sheet.type == CollectionItemType.FOLDER
    SheetHeading(
        stringResource(if (folder) R.string.folders_add_new_folder_title else R.string.folders_add_new_note_title),
        stringResource(R.string.folders_add_in_parent, sheet.parentName ?: stringResource(R.string.sample_my_notes)),
        "folders_add_name_heading"
    )
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    NameField(sheet, actions, Modifier.focusRequester(focus))
    if (sheet.failed) {
        Text(
            stringResource(R.string.folders_add_create_error),
            color = AppColors.Error,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp).testTag("folders_add_error")
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(top = if (sheet.failed) 11.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Button(
            onClick = actions.onDismiss,
            modifier = Modifier.weight(1f).height(50.dp).testTag("folders_add_cancel"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AppColors.SheetButton)
        ) {
            Text(
                stringResource(R.string.folders_cancel_action),
                color = AppColors.Text,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Button(
            onClick = actions.onCreate,
            enabled = sheet.canCreate,
            modifier = Modifier.weight(1f).height(50.dp).testTag("folders_add_create"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AppColors.Primary)
        ) {
            if (sheet.creating) {
                val creating = stringResource(R.string.folders_add_in_progress)
                CircularProgressIndicator(
                    Modifier.size(18.dp).semantics { contentDescription = creating },
                    color = AppColors.Surface,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    stringResource(if (sheet.failed) R.string.folders_add_retry else R.string.folders_create_action),
                    color = AppColors.Surface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

// The 48 dp name field on the sheet's own background, outlined by a hairline (the primary colour while focused).
@Composable
private fun NameField(sheet: FoldersSheetUi.Name, actions: SheetActions, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = sheet.name,
        onValueChange = actions.onNameChange,
        modifier = modifier.fillMaxWidth().height(48.dp)
            .border(1.dp, if (focused) AppColors.Primary else AppColors.Border, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }
            .testTag("folders_add_name_field"),
        enabled = !sheet.creating,
        singleLine = true,
        textStyle = TextStyle(color = AppColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium),
        cursorBrush = SolidColor(AppColors.Primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { actions.onCreate() }),
        decorationBox = { field ->
            Box(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp), Alignment.CenterStart) {
                if (sheet.name.isEmpty()) {
                    Text(stringResource(R.string.folders_add_name_label), color = AppColors.Secondary, fontSize = 16.sp)
                }
                field()
            }
        }
    )
}

@Composable
private fun ActionsSheet(sheet: FoldersSheetUi.Actions) {
    val folder = sheet.type == CollectionItemType.FOLDER
    SheetHeading(
        sheet.name ?: stringResource(if (folder) R.string.folders_untitled_folder else R.string.folders_untitled_note),
        stringResource(
            if (folder) R.string.folders_folder_options_subtitle else R.string.folders_note_options_subtitle
        ),
        "folders_actions_heading"
    )
    DisabledRow(R.drawable.ic_star, R.string.folders_sheet_add_to_favorites, "folders_action_favorite", AppColors.Text)
    DisabledRow(R.drawable.ic_folder_tree, R.string.folders_move_to_action, "folders_action_move", AppColors.Text)
    if (folder) {
        DisabledRow(
            R.drawable.ic_file_text,
            R.string.folders_sheet_description,
            "folders_action_description",
            AppColors.Text
        )
    }
    DisabledRow(R.drawable.ic_pencil, R.string.folders_rename_action, "folders_action_rename", AppColors.Text)
    DisabledRow(R.drawable.ic_archive, R.string.folders_sheet_archive, "folders_action_archive", AppColors.Error)
}

// A row whose action is not available yet: half opacity, announced as disabled, never enabled.
@Composable
private fun DisabledRow(@DrawableRes icon: Int, label: Int, tag: String, tint: Color) {
    OptionRow(icon, stringResource(label), tag, tint, enabled = false) {}
}

@Composable
private fun OptionRow(
    @DrawableRes icon: Int,
    label: String,
    tag: String,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).alpha(if (enabled) 1f else 0.5f).testTag(tag)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (!enabled) disabled() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AppIcon(icon, tint, Modifier.size(20.dp))
        Text(label, color = tint, fontSize = 16.sp)
    }
}
