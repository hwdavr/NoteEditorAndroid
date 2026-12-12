package com.example.notesapp.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.theme.AppColors

@Composable
fun SheetHeading(title: String, subtitle: String, tag: String) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = 17.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            title,
            color = AppColors.Text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.heightIn(min = 23.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(subtitle, color = AppColors.Secondary, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun SheetCancelButton(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = AppColors.SheetButton)
    ) {
        Text(
            stringResource(R.string.folders_cancel_action),
            color = AppColors.Text,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
