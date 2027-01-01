package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.theme.AppColors

private val CARD = RoundedCornerShape(18.dp)

// With text this large the header's controls go below the language name rather than clip.
private const val STACKED_FONT_SCALE = 1.3f

/** One code block: its language, its options and its numbered lines, which do not wrap (code-blocks#AC-011). */
@Composable
internal fun CodeCard(code: String, header: CodeCardHeader, field: @Composable () -> Unit) {
    val name = stringResource(R.string.editor_code_block_label, header.language.label())
    Column(
        Modifier.fillMaxWidth().background(AppColors.Background, CARD).border(1.dp, AppColors.Border, CARD)
            .semantics {
                contentDescription = name
                isTraversalGroup = true
            }
            .testTag("code_block")
    ) {
        CodeHeader(header)
        Box(Modifier.fillMaxWidth().height(1.dp).background(AppColors.Border))
        Row(
            Modifier.padding(start = 8.dp, top = 10.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LineNumbers(code)
            field()
        }
    }
}

@Composable
private fun CodeHeader(header: CodeCardHeader) {
    val stacked = LocalDensity.current.fontScale > STACKED_FONT_SCALE
    val language: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier) { LanguageName(header) }
    }
    val controls: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (header.copied) CopiedNote()
            OptionsButton(header.onOptions)
        }
    }
    val frame = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
    if (stacked) {
        Column(frame) {
            language(Modifier)
            controls()
        }
    } else {
        Row(frame, verticalAlignment = Alignment.CenterVertically) {
            language(Modifier.weight(1f))
            controls()
        }
    }
}

// The language of the block, and the way to change it where the note can be changed.
@Composable
private fun LanguageName(header: CodeCardHeader) {
    val onChange = header.onLanguage
    val change = if (onChange == null) {
        Modifier.semantics(mergeDescendants = true) {}
    } else {
        Modifier.clickable(role = Role.Button, onClick = onChange)
    }
    Row(
        Modifier.then(change).heightIn(min = 48.dp).widthIn(min = 48.dp).padding(start = 12.dp, end = 4.dp)
            .testTag("code_language"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            header.language.label(),
            color = AppColors.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        if (onChange != null) {
            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, Modifier.size(16.dp), AppColors.Text)
        }
    }
}

@Composable
internal fun CopiedNote() {
    Row(
        // Read out once when it appears, without moving the screen reader's focus.
        Modifier.padding(horizontal = 8.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .testTag("code_copied"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Check, contentDescription = null, Modifier.size(18.dp), tint = AppColors.Secondary)
        Text(
            stringResource(R.string.editor_code_copied),
            color = AppColors.Secondary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun OptionsButton(onClick: () -> Unit) {
    val label = stringResource(R.string.editor_code_options)
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).testTag("code_more")) {
        Icon(painterResource(R.drawable.ic_more_horizontal), contentDescription = label, tint = AppColors.Text)
    }
}

// Set in the code's own style, so each number stands beside its line. They are read with the code, not on their own.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun LineNumbers(code: String) {
    val numbers = (1..code.count { it == '\n' } + 1).joinToString("\n")
    Text(
        numbers,
        Modifier.widthIn(min = 20.dp).semantics { invisibleToUser() }.testTag("code_line_numbers"),
        style = codeTextStyle().copy(color = AppColors.Secondary, textAlign = TextAlign.End),
        softWrap = false
    )
}
