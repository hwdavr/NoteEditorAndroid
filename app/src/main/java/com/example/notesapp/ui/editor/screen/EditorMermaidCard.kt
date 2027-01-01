package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.MermaidTemplate
import com.example.notesapp.domain.notes.editor.diagram.DiagramRender
import com.example.notesapp.ui.theme.AppColors

private val SOURCE_HEIGHT = 84.dp
private val CARD = RoundedCornerShape(18.dp)
private val SURFACE = RoundedCornerShape(12.dp)
private const val DISABLED = 0.38f

/** What a diagram card's header does; [optionsEnabled] is false where the note cannot be changed. */
internal class MermaidCardHeader(val copied: Boolean, val optionsEnabled: Boolean, val onOptions: () -> Unit)

/** Which of the source and the chart the card shows. [sourceEnabled] is false where only the chart is offered. */
internal class MermaidView(
    val chart: Boolean,
    val render: DiagramRender?,
    val sourceEnabled: Boolean,
    val show: (Boolean) -> Unit,
    val fullScreen: () -> Unit
)

/**
 * One Mermaid block: its numbered source or its chart, its options and, where the note can be changed, the four
 * starters (mermaid-diagrams#AC-002). [onTemplate] is null where the source cannot be changed.
 */
@Composable
internal fun MermaidCard(
    source: String,
    header: MermaidCardHeader,
    view: MermaidView,
    onTemplate: ((MermaidTemplate) -> Unit)?,
    field: @Composable () -> Unit
) {
    MermaidFrame {
        Header(header)
        ModeSwitch(view)
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) {
            if (view.chart) {
                MermaidChart(view.render, view.fullScreen)
            } else {
                SourceBox(source, field)
                if (onTemplate != null) Templates(onTemplate)
            }
        }
    }
}

@Composable
private fun Header(header: MermaidCardHeader) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_diagram), null, Modifier.size(20.dp), tint = AppColors.Secondary)
        Text(
            stringResource(R.string.editor_block_mermaid),
            Modifier.weight(1f).padding(start = 8.dp),
            color = AppColors.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        if (header.copied) CopiedNote()
        val label = stringResource(R.string.editor_mermaid_options)
        IconButton(
            onClick = header.onOptions,
            modifier = Modifier.size(48.dp).testTag("mermaid_more"),
            enabled = header.optionsEnabled
        ) {
            Icon(
                painterResource(R.drawable.ic_more_horizontal),
                contentDescription = label,
                tint = AppColors.Text.copy(alpha = if (header.optionsEnabled) 1f else DISABLED)
            )
        }
    }
}

// The chosen view has a filled segment and is announced as selected, so color is not what says it.
@Composable
private fun ModeSwitch(view: MermaidView) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Box(Modifier.matchParentSize().padding(vertical = 4.dp).background(AppColors.Gray, SURFACE))
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).selectableGroup()) {
            Mode(R.string.editor_mermaid_edit_code, "mermaid_edit_code", !view.chart, view.sourceEnabled) {
                view.show(false)
            }
            Mode(R.string.editor_mermaid_view_chart, "mermaid_view_chart", view.chart, true) { view.show(true) }
        }
    }
}

@Composable
private fun RowScope.Mode(label: Int, tag: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).heightIn(min = 48.dp).testTag(tag)
            .selectable(selected, enabled, Role.Tab, onClick)
            .padding(vertical = 7.dp),
        Alignment.Center
    ) {
        if (selected) Box(Modifier.matchParentSize().background(AppColors.Purple, RoundedCornerShape(8.dp)))
        Text(
            stringResource(label),
            color = AppColors.Text.copy(alpha = if (enabled) 1f else DISABLED),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** A diagram of a kept draft: its source can be selected and copied, never edited (mermaid-diagrams#AC-022). */
@Composable
internal fun MermaidDraftCard(source: String, copied: Boolean, onCopy: () -> Unit) {
    MermaidFrame {
        val header = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp)
        Row(header, verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_diagram), null, Modifier.size(20.dp), tint = AppColors.Secondary)
            Heading(R.string.editor_mermaid_draft_source, 8.dp, 14.sp, FontWeight.SemiBold)
            if (copied) CopiedNote()
            TextButton(onClick = onCopy, modifier = Modifier.heightIn(min = 48.dp).testTag("mermaid_draft_copy")) {
                Text(stringResource(R.string.editor_code_copy), color = AppColors.Primary)
            }
        }
        Box(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
            SourceBox(source) {
                SelectionContainer {
                    Text(source, Modifier.testTag("mermaid_draft_source"), style = codeTextStyle(), softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun MermaidFrame(content: @Composable () -> Unit) {
    val name = stringResource(R.string.editor_mermaid_title)
    Column(
        Modifier.fillMaxWidth().background(AppColors.Surface, CARD).border(1.dp, AppColors.Border, CARD)
            .semantics {
                contentDescription = name
                isTraversalGroup = true
            }
            .testTag("mermaid_block")
    ) {
        content()
    }
}

// An empty or short source keeps the height of the four-line starter, as the design draws it.
@Composable
private fun SourceBox(source: String, field: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(AppColors.Background, SURFACE).border(1.dp, AppColors.Border, SURFACE)
            .heightIn(min = SOURCE_HEIGHT).padding(start = 4.dp, top = 10.dp, bottom = 10.dp),
        Arrangement.spacedBy(12.dp)
    ) {
        LineNumbers(source)
        field()
    }
}

// The four wrap where they do not fit, each with a full touch target.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Templates(onTemplate: (MermaidTemplate) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        Arrangement.SpaceBetween,
        Arrangement.spacedBy(8.dp)
    ) {
        MermaidTemplate.entries.forEach { template ->
            Box(
                Modifier.heightIn(min = 48.dp).widthIn(min = 70.dp)
                    .testTag(template.tag)
                    .background(AppColors.Gray, SURFACE)
                    .clickable(role = Role.Button) { onTemplate(template) }
                    .padding(horizontal = 12.dp),
                Alignment.Center
            ) {
                Text(
                    stringResource(template.label),
                    color = AppColors.Text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private val MermaidTemplate.tag: String
    get() = when (this) {
        MermaidTemplate.FLOWCHART -> "mermaid_template_flowchart"
        MermaidTemplate.SEQUENCE -> "mermaid_template_sequence"
        MermaidTemplate.CLASS -> "mermaid_template_class"
        MermaidTemplate.STATE -> "mermaid_template_state"
    }

private val MermaidTemplate.label: Int
    get() = when (this) {
        MermaidTemplate.FLOWCHART -> R.string.editor_mermaid_template_flowchart
        MermaidTemplate.SEQUENCE -> R.string.editor_mermaid_template_sequence
        MermaidTemplate.CLASS -> R.string.editor_mermaid_template_class
        MermaidTemplate.STATE -> R.string.editor_mermaid_template_state
    }

/** A heading that takes the room left in its row. */
@Composable
internal fun RowScope.Heading(name: Int, start: Dp, size: TextUnit, weight: FontWeight) {
    Text(
        stringResource(name),
        Modifier.weight(1f).padding(start = start).semantics { heading() },
        color = AppColors.Text,
        fontSize = size,
        fontWeight = weight
    )
}
