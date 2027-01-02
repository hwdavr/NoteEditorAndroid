package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.richtext.codeText
import com.example.notesapp.ui.components.FieldWithHint
import com.example.notesapp.ui.components.SheetHeading
import com.example.notesapp.ui.editor.viewmodel.BookmarkPrompt
import com.example.notesapp.ui.editor.viewmodel.BookmarkSession
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.editor.viewmodel.bookmark
import com.example.notesapp.ui.items.screen.OptionsBottomSheet
import com.example.notesapp.ui.items.screen.SheetPrimaryLabel
import com.example.notesapp.ui.theme.AppColors

private val FIELD_SHAPE = RoundedCornerShape(12.dp)

/** The sheet that takes a web address, for a new bookmark or the one being edited. */
@Composable
internal fun BookmarkAddressSheet(
    session: BookmarkSession,
    callbacks: BookmarkCallbacks,
    imeInsets: WindowInsets,
    navigationInsets: WindowInsets
) {
    // Read outside the sheet, whose window does not receive the navigation bar on every Android version.
    val navigationBarHeight = navigationInsets.asPaddingValues().calculateBottomPadding()
    OptionsBottomSheet(
        busy = false,
        tag = "bookmark_address_sheet",
        onDismiss = callbacks.cancel,
        windowInsets = imeInsets,
        topCornerRadius = 16.dp,
        minBottomInset = navigationBarHeight,
        containerColor = AppColors.Surface
    ) {
        // Read inside the sheet, which has a window of its own.
        val keyboard = LocalSoftwareKeyboardController.current
        val focus = LocalFocusManager.current
        // The keyboard is dismissed when Save starts.
        LaunchedEffect(session.lookingUp) {
            if (session.lookingUp) {
                keyboard?.hide()
                focus.clearFocus()
            }
        }
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SheetHeading(
                title = stringResource(
                    if (session.targetId == null) R.string.bookmark_add_title else R.string.bookmark_edit_title
                ),
                subtitle = null,
                tag = "bookmark_address_heading"
            )
            AddressField(session, callbacks)
            if (session.showsError) AddressError()
            if (session.lookingUp) LookupProgress()
        }
        EditorSheetButtons(
            "bookmark_cancel",
            callbacks.cancel,
            SheetConfirm(callbacks.save, session.address != null && !session.lookingUp, "bookmark_save")
        ) { SheetPrimaryLabel(R.string.bookmark_save) }
    }
}

@Composable
private fun AddressField(session: BookmarkSession, callbacks: BookmarkCallbacks) {
    val label = stringResource(R.string.bookmark_address_label)
    val error = stringResource(R.string.bookmark_address_invalid)
    val invalid = session.showsError
    var focused by remember { mutableStateOf(false) }
    val outline = when {
        invalid -> AppColors.Error
        focused -> AppColors.Primary
        else -> AppColors.Border
    }
    // The visible label is read as the field's own name.
    Text(
        label,
        Modifier.padding(bottom = 8.dp).clearAndSetSemantics {},
        color = AppColors.Text,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold
    )
    BasicTextField(
        value = session.draft,
        onValueChange = callbacks.draft,
        singleLine = true,
        readOnly = session.lookingUp,
        textStyle = TextStyle(
            color = if (session.lookingUp) AppColors.Secondary else AppColors.Text,
            fontSize = 16.sp,
            textDirection = TextDirection.Ltr
        ),
        cursorBrush = SolidColor(AppColors.Primary),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrect = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { callbacks.save() }),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .background(if (session.lookingUp) AppColors.Background else AppColors.Surface, FIELD_SHAPE)
            .border(1.dp, outline, FIELD_SHAPE)
            .onFocusChanged { focused = it.isFocused }
            .testTag("bookmark_address").semantics {
                contentDescription = label
                if (invalid) error(error)
            },
        decorationBox = { field ->
            FieldWithHint(
                session.draft.isEmpty(),
                R.string.bookmark_address_hint,
                Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                field
            )
        }
    )
}

@Composable
private fun AddressError() {
    EditorIconNote(
        Icons.Outlined.ErrorOutline,
        R.string.bookmark_address_invalid,
        NoteStyle(AppColors.Error, 16.dp, 13.sp),
        Modifier.padding(top = 10.dp).testTag("bookmark_validation")
    )
}

// Announced once, when the lookup starts.
@Composable
private fun LookupProgress() {
    Row(
        Modifier.padding(top = 10.dp).testTag("bookmark_preview_progress")
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(Modifier.size(16.dp), color = AppColors.Secondary, strokeWidth = 2.dp)
        Text(stringResource(R.string.bookmark_preview_progress), color = AppColors.Secondary, fontSize = 13.sp)
    }
}

/** Edit and Delete for the bookmark whose actions were asked for. */
@Composable
internal fun BookmarkActionsSheet(state: EditorUiState, callbacks: BookmarkCallbacks) {
    val id = (state.bookmarkPrompt as? BookmarkPrompt.Actions)?.id ?: return
    val range = state.body.bookmark(id)?.takeIf { state.formatEnabled } ?: return
    OptionsBottomSheet(
        busy = false,
        tag = "bookmark_actions_sheet",
        onDismiss = callbacks.dismissPrompt,
        topCornerRadius = 16.dp,
        containerColor = AppColors.Surface
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            SheetHeading(
                range.bookmark?.title?.ifBlank { null } ?: state.body.codeText(range),
                stringResource(R.string.bookmark_options),
                "bookmark_actions_heading"
            )
            EditorSheetOption(
                Icons.Outlined.Edit,
                R.string.bookmark_edit,
                Modifier.heightIn(min = 56.dp).testTag("bookmark_action_edit"),
                AppColors.Text,
                { callbacks.edit(id) }
            )
            EditorSheetOption(
                Icons.Outlined.Delete,
                R.string.bookmark_delete,
                Modifier.heightIn(min = 56.dp).testTag("bookmark_action_delete"),
                AppColors.Error,
                { callbacks.delete(id) }
            )
        }
    }
}
