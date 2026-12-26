package com.example.notesapp.ui.editor.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.hidesCharacter
import com.example.notesapp.ui.theme.AppColors
import kotlin.math.roundToInt

private data class LinkButtonLook(val container: Color, val content: Color, val border: BorderStroke? = null)

// The two actions on the link the cursor is in, above the toolbar.
@Composable
internal fun EditorLinkBar(open: () -> Unit, remove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(AppColors.Background)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp).testTag("editor_link_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LinkButton(
            R.string.note_link_picker_remove_link,
            Icons.Outlined.LinkOff,
            "editor_link_remove",
            LinkButtonLook(AppColors.Surface, AppColors.Error, BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.35f))),
            remove
        )
        LinkButton(
            R.string.editor_link_open,
            Icons.Outlined.OpenInNew,
            "editor_link_open",
            LinkButtonLook(AppColors.Primary, AppColors.OnPrimary),
            open
        )
    }
}

@Composable
private fun RowScope.LinkButton(label: Int, icon: ImageVector, tag: String, look: LinkButtonLook, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.weight(1f).height(48.dp).testTag(tag),
        shape = RoundedCornerShape(12.dp),
        border = look.border,
        contentPadding = PaddingValues(horizontal = 8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = look.container, contentColor = look.content)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(label), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// A tap on a link drawn in the text is a raw gesture, which a screen reader cannot find. Each link of a note that cannot
// be changed also has a node over its label that is read as a link and opens it. The node takes no touch input.
@Composable
internal fun LinkAccessibilityNodes(
    styled: StyledText,
    transformation: StyledTextTransformation,
    layout: TextLayoutResult?,
    onOpen: (String) -> Unit
) {
    val density = LocalDensity.current
    styled.links.filterNot { styled.hidesCharacter(it.start) }.forEach { link ->
        val start = transformation.transformedOffset(link.start)
        val end = transformation.transformedOffset(link.end)
        val textLayout = layout?.takeIf { end <= it.layoutInput.text.length } ?: return@forEach
        val bounds = textLayout.getPathForRange(start, end).getBounds()
        val label = stringResource(R.string.editor_link_accessibility, styled.text.substring(link.start, link.end))
        Box(
            Modifier.offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
                .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
                .semantics(mergeDescendants = true) {
                    contentDescription = label
                    onClick {
                        onOpen(link.targetId)
                        true
                    }
                }
                .testTag("editor_link_node")
        )
    }
}
