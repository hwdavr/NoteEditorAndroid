package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.richtext.codeText
import com.example.notesapp.ui.components.SheetHeading
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.items.screen.OptionsBottomSheet
import com.example.notesapp.ui.theme.AppColors

/** Copy, and Delete where the note can be changed (code-blocks#AC-052, AC-053). */
@Composable
internal fun CodeOptionsSheet(state: EditorUiState, callbacks: CodeCallbacks) {
    val block = state.shownBody.codes.firstOrNull { it.id == state.codeSheet } ?: return
    val code = state.shownBody.codeText(block)
    val clipboard = LocalClipboardManager.current
    OptionsBottomSheet(false, "code_options_sheet", callbacks.dismissOptions) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            SheetHeading(
                stringResource(R.string.editor_code_language_plain),
                stringResource(R.string.editor_code_options),
                "code_options_heading"
            )
            val copy = {
                clipboard.setText(AnnotatedString(code))
                callbacks.copied(block.id)
            }
            CodeOption(
                Icons.Outlined.ContentCopy,
                R.string.editor_code_copy,
                Modifier.testTag("code_option_copy"),
                AppColors.Text,
                copy.takeIf { code.isNotEmpty() }
            )
            if (state.formatEnabled) {
                CodeOption(
                    Icons.Outlined.Delete,
                    R.string.editor_code_delete,
                    Modifier.testTag("code_option_delete"),
                    AppColors.Error
                ) { callbacks.remove(block.id) }
            }
        }
    }
}

@Composable
private fun CodeOption(icon: ImageVector, label: Int, modifier: Modifier, color: Color, onClick: (() -> Unit)?) {
    val enabled = onClick != null
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA)
            .clickable(enabled = enabled, role = Role.Button) { onClick?.invoke() }
            .semantics { if (!enabled) disabled() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val tint = if (color == AppColors.Error) color else AppColors.Secondary
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = tint)
        Text(stringResource(label), color = color, fontSize = 16.sp)
    }
}
