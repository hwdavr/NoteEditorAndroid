package com.example.notesapp.ui.sample.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.theme.AppColors

// Signed-in Home before note titles load: the 64 dp "Notes" header of the approved Home frame and no account content.
@Composable
fun SampleHomeScreen(parentPadding: PaddingValues, modifier: Modifier = Modifier) {
    Box(modifier.padding(parentPadding)) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                stringResource(R.string.home_signed_in_title),
                modifier = Modifier.testTag("sample_home_title"),
                color = AppColors.Text,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
