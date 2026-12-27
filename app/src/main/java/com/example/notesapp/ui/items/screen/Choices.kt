package com.example.notesapp.ui.items.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.ui.components.SheetCancelButton
import com.example.notesapp.ui.components.SheetHeading
import com.example.notesapp.ui.theme.AppColors

/** What a choice sheet offers: its entries, their names and the one in effect. */
internal class Choices<T>(val entries: List<T>, val chosen: T, val label: @Composable (T) -> String)

/** The test tags of one choice sheet's parts. */
internal class ChoiceTags(val sheet: String, val heading: String, val option: String, val cancel: String)

/**
 * A titled list of choices with the current one marked, over Cancel. A row applies at once; leaving changes nothing.
 */
@Composable
internal fun <T> ChoiceSheet(
    tags: ChoiceTags,
    title: String,
    choices: Choices<T>,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
    maxContentHeight: Dp = Dp.Unspecified
) {
    OptionsBottomSheet(false, tags.sheet, onDismiss, maxContentHeight = maxContentHeight) {
        SheetHeading(title, null, tags.heading)
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
            choices.entries.forEach { entry ->
                ChoiceRow(choices.label(entry), entry == choices.chosen, tags.option) { onChoose(entry) }
            }
        }
        val cancel = tags.cancel
        SheetCancelButton(
            onDismiss,
            enabled = true,
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp).height(48.dp)
                .testTag(cancel)
        )
    }
}

@Composable
private fun ChoiceRow(label: String, chosen: Boolean, tag: String, onChoose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .selectable(selected = chosen, role = Role.RadioButton, onClick = onChoose)
            .padding(horizontal = 16.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            Modifier.weight(1f),
            color = AppColors.Text,
            fontSize = 16.sp,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal
        )
        if (chosen) {
            Icon(Icons.Outlined.Check, contentDescription = null, Modifier.size(20.dp), tint = AppColors.Primary)
        }
    }
}
