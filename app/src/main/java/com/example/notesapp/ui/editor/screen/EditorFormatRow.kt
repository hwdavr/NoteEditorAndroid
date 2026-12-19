package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.richtext.Mark
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.theme.AppColors

private val BODY_GLYPH = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
private val MARK_GLYPH = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold)

// What a control shows inside its tile: a short label in a type style, or an icon.
private sealed interface Glyph {
    class Label(val text: Int, val style: TextStyle) : Glyph

    class Symbol(val icon: ImageVector) : Glyph
}

private enum class Action { BODY, MARK, LINK, FORMULA, COLLAPSE }

// Link and formula are drawn but never act in this change.
private class FormatControl(
    val tag: String,
    val description: Int,
    val glyph: Glyph,
    val action: Action,
    val mark: Mark? = null
)

// The nine controls in the approved order, one list per property. Only link and formula never act in this change.
private val TAGS = listOf(
    "editor_format_body",
    "editor_format_bold",
    "editor_format_italic",
    "editor_format_underline",
    "editor_format_strike",
    "editor_format_link",
    "editor_format_code",
    "editor_format_formula",
    "editor_format_collapse"
)
private val STYLE_NAMES = listOf(
    R.string.editor_format_body_description,
    R.string.editor_format_bold_description,
    R.string.editor_format_italic_description,
    R.string.editor_format_underline_description,
    R.string.editor_format_strikethrough_description
)
private val OTHER_NAMES = listOf(
    R.string.editor_format_link_description,
    R.string.editor_format_code_description,
    R.string.editor_formula_action_description,
    R.string.editor_hide_formatting_description
)
private val NAMES = STYLE_NAMES + OTHER_NAMES
private val GLYPHS = listOf(
    Glyph.Label(R.string.editor_format_body, BODY_GLYPH),
    Glyph.Label(R.string.editor_bold_action, MARK_GLYPH.copy(fontWeight = FontWeight.ExtraBold)),
    Glyph.Label(R.string.editor_italic_action, MARK_GLYPH.copy(fontStyle = FontStyle.Italic)),
    Glyph.Label(R.string.editor_underline_action, MARK_GLYPH.copy(textDecoration = TextDecoration.Underline)),
    Glyph.Label(R.string.editor_strikethrough_action, MARK_GLYPH.copy(textDecoration = TextDecoration.LineThrough)),
    Glyph.Symbol(Icons.Outlined.Link),
    Glyph.Symbol(Icons.Outlined.Code),
    Glyph.Label(R.string.editor_formula_action, BODY_GLYPH),
    Glyph.Symbol(Icons.Outlined.KeyboardArrowDown)
)
private val ACTIONS = listOf(
    Action.BODY, Action.MARK, Action.MARK, Action.MARK, Action.MARK,
    Action.LINK, Action.MARK, Action.FORMULA, Action.COLLAPSE
)
private val MARKS = listOf(
    null, Mark.BOLD, Mark.ITALIC, Mark.UNDERLINE, Mark.STRIKETHROUGH, null, Mark.CODE, null, null
)

private val CONTROLS = TAGS.indices.map { FormatControl(TAGS[it], NAMES[it], GLYPHS[it], ACTIONS[it], MARKS[it]) }

// The text-format row: Body, the five marks, link and formula (visible, disabled), and collapse, in equal columns.
// A control is a button that never takes focus, so the body keeps its focus, the keyboard and the selection.
@Composable
internal fun EditorFormatRow(state: EditorUiState, callbacks: EditorCallbacks) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).background(AppColors.Surface, RoundedCornerShape(16.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CONTROLS.forEach { control ->
            val active = control.mark?.let { it in state.activeMarks }
            val inert = control.action == Action.LINK || control.action == Action.FORMULA
            FormatButton(control, active, state.formatEnabled && !inert) {
                when (control.action) {
                    Action.MARK -> control.mark?.let(callbacks.toggleMark)
                    Action.BODY -> callbacks.clearFormatting()
                    Action.COLLAPSE -> callbacks.formatRow(false)
                    Action.LINK, Action.FORMULA -> Unit
                }
            }
        }
    }
}

@Composable
private fun RowScope.FormatButton(control: FormatControl, active: Boolean?, enabled: Boolean, onClick: () -> Unit) {
    // A mark announces its name and whether it is active: "Bold, active".
    val state = active?.let {
        stringResource(if (it) R.string.editor_format_state_active else R.string.editor_format_state_inactive)
    }
    Box(
        Modifier.weight(1f).toolTarget(control.tag, stringResource(control.description), enabled, onClick).semantics {
            if (active != null) {
                stateDescription = state.orEmpty()
                selected = active
            }
        },
        contentAlignment = Alignment.Center
    ) {
        // The active tile is 36 x 36 behind the glyph: a fill, so the state is not told by colour alone.
        val tile = Modifier.size(36.dp)
        Box(
            if (active == true) tile.background(AppColors.Purple, RoundedCornerShape(8.dp)) else tile,
            contentAlignment = Alignment.Center
        ) {
            val tint = if (active == true) AppColors.Text else AppColors.Secondary
            when (val glyph = control.glyph) {
                is Glyph.Label -> Text(stringResource(glyph.text), color = tint, style = glyph.style, maxLines = 1)
                is Glyph.Symbol -> Icon(glyph.icon, null, Modifier.size(20.dp), tint)
            }
        }
    }
}
