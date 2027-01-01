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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.MermaidTemplate
import com.example.notesapp.ui.theme.AppColors

private val CARD = RoundedCornerShape(18.dp)

/** What a diagram card shows above its source. */
internal class MermaidCardHeader(val copied: Boolean, val onOptions: () -> Unit)

/**
 * One Mermaid block: its numbered source, its options and, where the note can be changed, the four starters
 * (mermaid-diagrams#AC-002). [onTemplate] is null where the source cannot be changed.
 */
@Composable
internal fun MermaidCard(
    source: String,
    header: MermaidCardHeader,
    onTemplate: ((MermaidTemplate) -> Unit)?,
    field: @Composable () -> Unit
) {
    MermaidFrame {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.editor_block_mermaid),
                Modifier.weight(1f).padding(start = 12.dp),
                color = AppColors.Text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (header.copied) CopiedNote()
            val label = stringResource(R.string.editor_mermaid_options)
            IconButton(onClick = header.onOptions, modifier = Modifier.size(48.dp).testTag("mermaid_more")) {
                Icon(painterResource(R.drawable.ic_more_horizontal), contentDescription = label, tint = AppColors.Text)
            }
        }
        SourceTab()
        SourceLines(source, field)
        if (onTemplate != null) Templates(onTemplate)
    }
}

/** A diagram of a kept draft: its source can be selected and copied, never edited (mermaid-diagrams#AC-022). */
@Composable
internal fun MermaidDraftCard(source: String, copied: Boolean, onCopy: () -> Unit) {
    MermaidFrame {
        val header = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp)
        Row(header, verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.editor_mermaid_draft_source),
                Modifier.weight(1f).semantics { heading() },
                color = AppColors.Text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (copied) CopiedNote()
            TextButton(onClick = onCopy, modifier = Modifier.heightIn(min = 48.dp).testTag("mermaid_draft_copy")) {
                Text(stringResource(R.string.editor_code_copy), color = AppColors.Primary)
            }
        }
        SourceLines(source) {
            SelectionContainer {
                Text(source, Modifier.testTag("mermaid_draft_source"), style = codeTextStyle(), softWrap = false)
            }
        }
    }
}

@Composable
private fun MermaidFrame(content: @Composable () -> Unit) {
    val name = stringResource(R.string.editor_mermaid_title)
    Column(
        Modifier.fillMaxWidth().background(AppColors.Background, CARD).border(1.dp, AppColors.Border, CARD)
            .semantics {
                contentDescription = name
                isTraversalGroup = true
            }
            .testTag("mermaid_block")
    ) {
        content()
    }
}

// The source view is the selected one; its underline says so without relying on color.
@Composable
private fun SourceTab() {
    Column(
        Modifier.heightIn(min = 48.dp).padding(start = 12.dp).testTag("mermaid_edit_code"),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            stringResource(R.string.editor_mermaid_edit_code),
            color = AppColors.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(Modifier.padding(top = 6.dp).widthIn(min = 70.dp).height(2.dp).background(AppColors.Primary))
    }
}

@Composable
private fun SourceLines(source: String, field: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(AppColors.Border))
    Row(Modifier.padding(start = 8.dp, top = 10.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
        LineNumbers(source)
        field()
    }
}

// The four wrap where they do not fit, each with a full touch target.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Templates(onTemplate: (MermaidTemplate) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), Arrangement.SpaceBetween) {
        MermaidTemplate.entries.forEach { template ->
            Box(
                Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
                    .testTag(template.tag)
                    .clickable(role = Role.Button) { onTemplate(template) }
                    .padding(horizontal = 8.dp),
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
