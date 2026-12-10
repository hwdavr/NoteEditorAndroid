package com.example.notesapp.ui.items.screen

import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.ui.items.viewmodel.BusyAction
import com.example.notesapp.ui.items.viewmodel.DestinationUi
import com.example.notesapp.ui.items.viewmodel.EditField
import com.example.notesapp.ui.items.viewmodel.ItemActionsUiState
import com.example.notesapp.ui.items.viewmodel.ItemSheetUi
import com.example.notesapp.ui.items.viewmodel.MoveUi
import com.example.notesapp.ui.tabs.screen.AppIcon
import com.example.notesapp.ui.theme.AppColors
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

class ItemActions(
    val onDismiss: () -> Unit = {},
    val onFavorite: () -> Unit = {},
    val onMove: () -> Unit = {},
    val onDescription: () -> Unit = {},
    val onRename: () -> Unit = {},
    val onArchive: () -> Unit = {},
    val onValueChange: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onSelectDestination: (String?) -> Unit = {},
    val onConfirmMove: () -> Unit = {},
    val onCloseMove: () -> Unit = {},
    val onRetryDestinations: () -> Unit = {},
    val onDismissError: () -> Unit = {}
)

// The sheets, the Move to screen and the failure dialog shared by the Home and Folders tabs.
@Composable
fun ItemActionsHost(state: ItemActionsUiState, actions: ItemActions) {
    state.sheet?.let { ItemSheet(it, actions) }
    state.move?.let { MoveScreen(it, actions) }
    if (state.errorDialog) ItemFailedDialog(actions.onDismissError)
}

// The bottom sheet in the Folders-tab style: `background` fill, 28 dp top corners, a centred heading, 52 dp rows and
// 50 dp buttons. The edit step stays open while the keyboard is shown. While a request is in flight the sheet cannot be
// dismissed, so the answer always lands on the sheet that sent it.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemSheet(sheet: ItemSheetUi, actions: ItemActions) {
    val inFlight by rememberUpdatedState(
        (sheet as? ItemSheetUi.Actions)?.busy != null || (sheet as? ItemSheetUi.Edit)?.saving == true
    )
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !inFlight }
    )
    // Back hides this Material3 sheet without asking confirmValueChange, so reopen it while the request is in flight.
    LaunchedEffect(sheetState) {
        snapshotFlow { inFlight && sheetState.targetValue == SheetValue.Hidden }
            .filter { it }
            .collect { launch { sheetState.show() } }
    }
    ModalBottomSheet(
        onDismissRequest = actions.onDismiss,
        sheetState = sheetState,
        containerColor = AppColors.Background,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                Modifier.padding(top = 8.dp, bottom = 13.dp).size(width = 36.dp, height = 5.dp)
                    .background(AppColors.SheetGrabber, RoundedCornerShape(3.dp))
            )
        },
        windowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.testTag(if (sheet is ItemSheetUi.Edit) "item_edit_sheet" else "item_actions_sheet")
    ) {
        Column(Modifier.padding(horizontal = 16.dp).imePadding()) {
            when (sheet) {
                is ItemSheetUi.Actions -> ActionsSheet(sheet, actions)
                is ItemSheetUi.Edit -> EditSheet(sheet, actions)
            }
            Spacer(Modifier.height(12.dp))
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars.union(WindowInsets(bottom = 34.dp))))
        }
    }
}

@Composable
private fun Heading(title: String, subtitle: String, tag: String) {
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
private fun ActionsSheet(sheet: ItemSheetUi.Actions, actions: ItemActions) {
    val target = sheet.target
    val folder = target.type == CollectionItemType.FOLDER
    val untitled = stringResource(if (folder) R.string.folders_untitled_folder else R.string.folders_untitled_note)
    Heading(
        target.name ?: untitled,
        stringResource(
            if (folder) R.string.folders_folder_options_subtitle else R.string.folders_note_options_subtitle
        ),
        "item_actions_heading"
    )
    // While a request runs every other row is dimmed and inactive; the pressed one shows its progress.
    val idle = target.canChange && sheet.busy == null
    OptionRow(
        R.drawable.ic_star,
        stringResource(
            if (target.isFavorite) {
                R.string.folders_sheet_remove_from_favorites
            } else {
                R.string.folders_sheet_add_to_favorites
            }
        ),
        "item_action_favorite",
        AppColors.Text,
        enabled = idle || sheet.busy == BusyAction.FAVORITE,
        dimmed = !idle && sheet.busy != BusyAction.FAVORITE,
        progress = sheet.busy == BusyAction.FAVORITE,
        onClick = actions.onFavorite
    )
    OptionRow(
        R.drawable.ic_folder_tree,
        stringResource(R.string.folders_move_to_action),
        "item_action_move",
        AppColors.Text,
        enabled = idle,
        dimmed = !idle,
        onClick = actions.onMove
    )
    if (folder) {
        OptionRow(
            R.drawable.ic_file_text,
            stringResource(R.string.folders_sheet_description),
            "item_action_description",
            AppColors.Text,
            enabled = idle,
            dimmed = !idle,
            onClick = actions.onDescription
        )
    }
    OptionRow(
        R.drawable.ic_pencil,
        stringResource(R.string.folders_rename_action),
        "item_action_rename",
        AppColors.Text,
        enabled = idle,
        dimmed = !idle,
        onClick = actions.onRename
    )
    OptionRow(
        R.drawable.ic_archive,
        stringResource(R.string.folders_sheet_archive),
        "item_action_archive",
        AppColors.Error,
        enabled = idle || sheet.busy == BusyAction.ARCHIVE,
        dimmed = !idle && sheet.busy != BusyAction.ARCHIVE,
        progress = sheet.busy == BusyAction.ARCHIVE,
        onClick = actions.onArchive
    )
}

// A row. A busy row keeps full tint and shows the turning arc in place of its icon; it is not clickable.
@Composable
private fun OptionRow(
    @DrawableRes icon: Int,
    label: String,
    tag: String,
    tint: Color,
    enabled: Boolean,
    dimmed: Boolean,
    progress: Boolean = false,
    onClick: () -> Unit
) {
    val inProgress = stringResource(R.string.item_action_in_progress)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).alpha(if (dimmed || !enabled) 0.5f else 1f).testTag(tag)
            .clickable(enabled = enabled && !progress, role = Role.Button, onClick = onClick)
            .semantics { if (!enabled || dimmed) disabled() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (progress) {
            ProgressArc(
                tint,
                Modifier.size(18.dp).testTag("item_action_progress").semantics { contentDescription = inProgress }
            )
        } else {
            AppIcon(icon, tint, Modifier.size(20.dp))
        }
        Text(label, color = tint, fontSize = 16.sp)
    }
}

// The approved progress frame: a 270-degree arc, 1.5 dp stroke with round caps, turning while a request is in flight.
@Composable
private fun ProgressArc(color: Color, modifier: Modifier) {
    val turn by rememberInfiniteTransition(label = "item-progress").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing), RepeatMode.Restart),
        label = "item-progress-turn"
    )
    Canvas(modifier) {
        val stroke = 1.5.dp.toPx()
        val inset = stroke / 2
        withTransform({ rotate(turn, pivot = center) }) {
            drawArc(
                color = color,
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

@Composable
private fun EditSheet(sheet: ItemSheetUi.Edit, actions: ItemActions) {
    val rename = sheet.editField == EditField.RENAME
    val untitled = stringResource(
        untitledLabel(sheet.target.type)
    )
    Heading(
        stringResource(if (rename) R.string.folders_rename_action else R.string.folders_sheet_description),
        sheet.target.name ?: untitled,
        "item_edit_heading"
    )
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    EditField(sheet, actions, Modifier.focusRequester(focus))
    if (sheet.failed) {
        Text(
            stringResource(if (rename) R.string.item_rename_error else R.string.item_description_error),
            color = AppColors.Error,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp).testTag("sheet_edit_error")
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(top = if (sheet.failed) 11.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Button(
            onClick = actions.onDismiss,
            enabled = !sheet.saving,
            modifier = Modifier.weight(1f).height(50.dp).testTag("sheet_cancel"),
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
            onClick = actions.onSave,
            enabled = sheet.canSave || sheet.saving,
            modifier = Modifier.weight(1f).height(50.dp).testTag("sheet_save"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AppColors.Primary,
                disabledContainerColor = AppColors.Primary.copy(alpha = 0.5f),
                disabledContentColor = AppColors.Surface
            )
        ) {
            if (sheet.saving) {
                val saving = stringResource(R.string.item_action_in_progress)
                CircularProgressIndicator(
                    Modifier.size(18.dp).semantics { contentDescription = saving },
                    color = AppColors.Surface,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    stringResource(if (sheet.failed) R.string.folders_add_retry else R.string.item_save_action),
                    color = AppColors.Surface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

// The name field is one line (48 dp); the description field is several lines (96 dp) and allows an empty value.
@Composable
private fun EditField(sheet: ItemSheetUi.Edit, actions: ItemActions, modifier: Modifier) {
    val rename = sheet.editField == EditField.RENAME
    var focused by remember { mutableStateOf(false) }
    val fieldHeight = if (rename) 48.dp else 96.dp
    BasicTextField(
        value = sheet.value,
        onValueChange = actions.onValueChange,
        modifier = modifier.fillMaxWidth().height(fieldHeight)
            .border(1.dp, if (focused) AppColors.Primary else AppColors.Border, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }
            .testTag(if (rename) "sheet_rename_field" else "sheet_description_field"),
        enabled = !sheet.saving,
        singleLine = rename,
        textStyle = TextStyle(color = AppColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium),
        cursorBrush = SolidColor(AppColors.Primary),
        keyboardOptions = KeyboardOptions.Default,
        decorationBox = { field ->
            Box(
                Modifier.fillMaxWidth().height(
                    fieldHeight
                ).padding(horizontal = 16.dp, vertical = if (rename) 0.dp else 14.dp),
                if (rename) Alignment.CenterStart else Alignment.TopStart
            ) { field() }
        }
    )
}

// The full-screen Move to picker: My Notes and the owned folders as an indented tree; the current location and the
// item's own subtree cannot be chosen. Move is enabled once a destination is selected.
@Composable
private fun MoveScreen(move: MoveUi, actions: ItemActions) {
    Column(Modifier.fillMaxSize().background(AppColors.Background).statusBarsPadding().testTag("move_screen")) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(
                    44.dp
                ).clickable(enabled = !move.moving, role = Role.Button, onClick = actions.onCloseMove)
                    .testTag("move_back_button"),
                Alignment.Center
            ) {
                AppIcon(R.drawable.ic_chevron_left, AppColors.Text, Modifier.size(24.dp))
            }
            Column(Modifier.padding(start = 4.dp)) {
                Text(
                    stringResource(R.string.item_move_title),
                    color = AppColors.Text,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    move.target.name ?: stringResource(
                        untitledLabel(move.target.type)
                    ),
                    color = AppColors.Secondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 27.dp)) {
            when {
                move.loading -> Column(
                    Modifier.fillMaxSize().testTag("move_loading"),
                    Arrangement.Center,
                    Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = AppColors.Primary, strokeWidth = 2.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.item_move_loading), color = AppColors.Secondary, fontSize = 13.sp)
                }
                move.loadFailed -> Column(
                    Modifier.fillMaxSize().testTag("move_load_failed"),
                    Arrangement.Center,
                    Alignment.CenterHorizontally
                ) {
                    Text(stringResource(R.string.item_move_load_error), color = AppColors.Error, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = actions.onRetryDestinations,
                        modifier = Modifier.height(44.dp).testTag("move_load_retry"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Primary)
                    ) { Text(stringResource(R.string.folders_add_retry), color = AppColors.Surface) }
                }
                else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    items(move.destinations, key = { it.parentId ?: "my-notes" }) { destination ->
                        DestinationRow(destination, move, actions)
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            if (move.failed) {
                Text(
                    stringResource(R.string.item_move_error),
                    color = AppColors.Error,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp).testTag("move_error")
                )
            }
            Button(
                onClick = actions.onConfirmMove,
                enabled = move.canMove || move.moving,
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("move_confirm_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Primary,
                    disabledContainerColor = AppColors.Primary.copy(alpha = 0.5f),
                    disabledContentColor = AppColors.Surface
                )
            ) {
                if (move.moving) {
                    val moving = stringResource(R.string.item_action_in_progress)
                    CircularProgressIndicator(
                        Modifier.size(18.dp).semantics { contentDescription = moving },
                        color = AppColors.Surface,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        stringResource(if (move.failed) R.string.folders_add_retry else R.string.item_move_action),
                        color = AppColors.Surface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun DestinationRow(destination: DestinationUi, move: MoveUi, actions: ItemActions) {
    val selected = move.hasSelection && move.selectedParentId == destination.parentId
    val name = if (destination.root) {
        stringResource(R.string.sample_my_notes)
    } else {
        destination.name ?: stringResource(R.string.folders_untitled_folder)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .then(
                if (selected) Modifier.background(AppColors.SelectedRow, RoundedCornerShape(10.dp)) else Modifier
            )
            .alpha(if (destination.current) 0.45f else 1f)
            .clickable(enabled = !destination.current && !move.moving, role = Role.Button) {
                actions.onSelectDestination(destination.parentId)
            }
            .padding(start = (4 + 26 * destination.depth).dp, end = 12.dp)
            .semantics { if (destination.current) disabled() }
            .testTag(if (destination.root) "move_destination_root" else "move_destination"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // The approved frame marks every folder row with a chevron; the tree is always fully shown.
        if (!destination.root) AppIcon(R.drawable.ic_chevron_right, AppColors.Secondary, Modifier.size(17.dp))
        AppIcon(R.drawable.ic_folder, AppColors.Primary, Modifier.size(20.dp))
        Text(
            name,
            color = AppColors.Text,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (destination.current) {
            Text(stringResource(R.string.item_move_current), color = AppColors.Secondary, fontSize = 12.sp)
        } else if (selected) {
            Text(
                stringResource(R.string.item_move_selected_mark),
                color = AppColors.Primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// Shown over the tab when a favorite or archive request fails; the item is unchanged and the user can try again.
@Composable
private fun ItemFailedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("item_action_failed_dialog"),
        containerColor = AppColors.Surface,
        shape = RoundedCornerShape(12.dp),
        title = { Text(stringResource(R.string.item_action_failed_title), color = AppColors.Text, fontSize = 20.sp) },
        text = {
            Text(
                stringResource(R.string.item_action_failed_message),
                color = AppColors.Secondary,
                fontSize = 14.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 40.dp).testTag("item_action_failed_ok"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AppColors.Gray)
            ) { Text(stringResource(R.string.item_action_failed_ok), color = AppColors.Text, fontSize = 14.sp) }
        }
    )
}

private fun untitledLabel(type: CollectionItemType): Int =
    if (type == CollectionItemType.FOLDER) R.string.folders_untitled_folder else R.string.folders_untitled_note
