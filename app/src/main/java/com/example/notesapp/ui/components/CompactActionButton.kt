package com.example.notesapp.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun CompactActionButton(
    onClick: () -> Unit,
    modifier: Modifier,
    containerColor: Color,
    textColor: Color,
    label: Int,
    tag: String
) {
    Button(
        onClick = onClick,
        modifier = modifier.testTag(tag),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = containerColor)
    ) {
        Text(stringResource(label), color = textColor, fontSize = 14.sp)
    }
}
