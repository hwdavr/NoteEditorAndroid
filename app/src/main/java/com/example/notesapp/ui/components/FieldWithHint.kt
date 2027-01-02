package com.example.notesapp.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.example.notesapp.ui.theme.AppColors

/** The inside of a one-line text field: its hint while it is empty, and what is typed. */
@Composable
internal fun FieldWithHint(empty: Boolean, hint: Int, modifier: Modifier, field: @Composable () -> Unit) {
    Box(modifier, Alignment.CenterStart) {
        if (empty) Text(stringResource(hint), color = AppColors.Secondary, fontSize = 16.sp)
        field()
    }
}
