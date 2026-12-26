package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.editor.viewmodel.EditorAccess
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.theme.AppColors

// Disabled content opacity of the design system.
internal const val DISABLED_CONTENT_ALPHA = 0.38f

internal const val FORMAT_TOOL_TAG = "editor_tool_format"

private const val LINK_TOOL_TAG = "editor_tool_link"

private const val CHECKLIST_TOOL_TAG = "editor_tool_checklist"

private const val ADD_TOOL_TAG = "editor_tool_add"

// The bottom bar: the nine-tool rail, or the text-format row in its place when it is open. Both sit on the screen
// background in a 16 dp inset, each a white rail with 16 dp corners, and are one bar the screen keeps above the keyboard.
@Composable
internal fun EditorToolbar(state: EditorUiState, callbacks: EditorCallbacks) {
    Box(Modifier.fillMaxWidth().background(AppColors.Background).padding(horizontal = 16.dp, vertical = 6.dp)) {
        val showReadOnlyFormulaRow = state.access == EditorAccess.READ_ONLY && state.body.formulas.isNotEmpty()
        if (state.formatRowOpen || showReadOnlyFormulaRow) {
            EditorFormatRow(state, callbacks)
        } else {
            ToolRail(state, callbacks)
        }
    }
}

// One tool or format control: an equal share of the rail, the full height of the row, a button that never takes
// focus, dimmed to the disabled opacity when it cannot act, and named for the screen reader.
internal fun Modifier.toolTarget(tag: String, description: String, enabled: Boolean, onClick: () -> Unit): Modifier =
    fillMaxHeight().alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA).testTag(tag)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description }

// Announces whether a control is active: "Bold, active".
@Composable
internal fun Modifier.activeState(active: Boolean?): Modifier {
    if (active == null) return this
    val state = stringResource(
        if (active) R.string.editor_format_state_active else R.string.editor_format_state_inactive
    )
    return semantics {
        stateDescription = state
        selected = active
    }
}

// The active tile is 36 x 36 behind the glyph: a fill, so the state is not told by colour alone.
@Composable
private fun ActiveTile() = Box(Modifier.size(36.dp).background(AppColors.Purple, RoundedCornerShape(8.dp)))

// One control of the rail or the format row with its glyph; active is null when it has no active state.
@Composable
internal fun RowScope.EditorControl(
    tag: String,
    description: String,
    enabled: Boolean,
    active: Boolean?,
    onClick: () -> Unit,
    glyph: @Composable () -> Unit
) {
    Box(
        Modifier.weight(1f).toolTarget(tag, description, enabled, onClick).activeState(active),
        contentAlignment = Alignment.Center
    ) {
        if (active == true) ActiveTile()
        glyph()
    }
}

@Composable
internal fun Modifier.scrollableEditorRail(height: Int): Modifier =
    fillMaxWidth().height(height.dp).background(AppColors.Surface, RoundedCornerShape(16.dp))
        .horizontalScroll(rememberScrollState()).widthIn(min = 358.dp)

private val DisabledEditorTool: () -> Unit = {}

@Composable
private fun ToolRail(state: EditorUiState, callbacks: EditorCallbacks) {
    // Any other tool closes the blocks panel and then acts.
    fun closingPanel(action: () -> Unit): () -> Unit = {
        if (state.blocksPanelOpen) callbacks.blocksPanel(false)
        action()
    }
    Row(
        Modifier.scrollableEditorRail(48),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EditorActions.toolbar.forEach { action ->
            when (action.tag) {
                ADD_TOOL_TAG -> AddTool(action, state, callbacks)
                FORMAT_TOOL_TAG ->
                    ToolTile(
                        action,
                        state.textToolsEnabled,
                        onClick = closingPanel { callbacks.formatRow(true) }
                    )
                "editor_tool_undo" -> ToolTile(
                    action,
                    state.formatEnabled && state.canUndo,
                    onClick = closingPanel { callbacks.history(false) }
                )
                "editor_tool_redo" -> ToolTile(
                    action,
                    state.formatEnabled && state.canRedo,
                    onClick = closingPanel { callbacks.history(true) }
                )
                LINK_TOOL_TAG -> ToolTile(action, state.linkEnabled, onClick = closingPanel(callbacks.pickLink))
                CHECKLIST_TOOL_TAG -> ToolTile(
                    action,
                    state.textToolsEnabled,
                    state.checklistActive,
                    closingPanel(callbacks.checklist)
                )
                else -> ToolTile(action, false, onClick = DisabledEditorTool)
            }
        }
    }
}

// Add opens and closes the blocks panel; open, its glyph is a white plus on a disc.
@Composable
private fun RowScope.AddTool(action: EditorAction, state: EditorUiState, callbacks: EditorCallbacks) {
    val open = state.blocksPanelShown
    Box(
        Modifier.weight(1f)
            .toolTarget(action.tag, stringResource(action.label), state.textToolsEnabled) {
                callbacks.blocksPanel(!open)
            }
            .activeState(open),
        contentAlignment = Alignment.Center
    ) {
        if (open) {
            Box(Modifier.size(24.dp).background(AppColors.Primary, CircleShape), Alignment.Center) {
                Icon(action.icon, contentDescription = null, Modifier.size(18.dp), tint = AppColors.OnPrimary)
            }
        } else {
            Icon(
                painterResource(toolbarDesignIcons.getValue(action.tag)),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = AppColors.Text
            )
        }
    }
}

@Composable
private fun RowScope.ToolTile(
    action: EditorAction,
    enabled: Boolean,
    // Null for a tool that has no active state.
    active: Boolean? = null,
    onClick: () -> Unit
) {
    EditorControl(action.tag, stringResource(action.label), enabled, active, onClick) {
        if (action.tag == FORMAT_TOOL_TAG) {
            Text(
                stringResource(R.string.editor_format_text_style),
                color = AppColors.Text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1
            )
        } else if (action.tag in toolbarDesignIcons) {
            Icon(
                painterResource(toolbarDesignIcons.getValue(action.tag)),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = AppColors.Text
            )
        } else {
            Icon(action.icon, contentDescription = null, modifier = Modifier.size(21.dp), tint = AppColors.Text)
        }
    }
}

private val toolbarDesignIcons = mapOf(
    "editor_tool_add" to R.drawable.editor_tool_add,
    "editor_tool_checklist" to R.drawable.editor_tool_checklist,
    "editor_tool_link" to R.drawable.editor_tool_link,
    "editor_tool_comment" to R.drawable.editor_tool_comment,
    "editor_tool_undo" to R.drawable.editor_tool_undo,
    "editor_tool_redo" to R.drawable.editor_tool_redo
)
