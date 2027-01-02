package com.example.notesapp.ui.items.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.ui.theme.AppColors
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

// The bottom sheet of the item and editor option sheets: `background` fill, 28 dp top corners and its own grabber.
// While a request is in flight it cannot be dismissed, so the answer always lands on the sheet that sent it.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OptionsBottomSheet(
    busy: Boolean,
    tag: String,
    onDismiss: () -> Unit,
    windowInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
    topCornerRadius: Dp = 28.dp,
    // The least space kept under the content for the system bar; the sheet's own window may report none.
    minBottomInset: Dp = 34.dp,
    // The tallest the content below the drag handle may grow.
    maxContentHeight: Dp = Dp.Unspecified,
    containerColor: Color = AppColors.Background,
    content: @Composable ColumnScope.() -> Unit
) {
    val inFlight by rememberUpdatedState(busy)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !inFlight }
    )
    // Back hides this Material3 sheet without asking confirmValueChange, so reopen it while the request is in flight.
    LaunchedEffect(sheetState) {
        snapshotFlow { inFlight && sheetState.targetValue == SheetValue.Hidden }
            .filter { it }
            .collect { launch { sheetState.show() } }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = containerColor,
        shape = RoundedCornerShape(topStart = topCornerRadius, topEnd = topCornerRadius),
        dragHandle = {
            Box(
                Modifier.padding(top = 8.dp, bottom = 13.dp).size(width = 36.dp, height = 5.dp)
                    .background(AppColors.SheetGrabber, RoundedCornerShape(3.dp))
            )
        },
        windowInsets = windowInsets,
        modifier = Modifier.testTag(tag)
    ) {
        Column(Modifier.heightIn(max = maxContentHeight)) {
            content()
            Spacer(Modifier.height(12.dp))
            // The keyboard covers the system bar, so no room is kept for it while the keyboard is open (SC-009).
            if (WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                val bottomInsets = WindowInsets.navigationBars.union(WindowInsets(bottom = minBottomInset))
                Spacer(Modifier.windowInsetsBottomHeight(bottomInsets))
            }
        }
    }
}

// The 50 dp primary button of the sheets and the Move to screen; disabled keeps the fill at half strength.
@Composable
internal fun SheetPrimaryButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AppColors.Primary,
            disabledContainerColor = AppColors.Primary.copy(alpha = 0.5f),
            disabledContentColor = AppColors.OnPrimary
        ),
        content = content
    )
}

@Composable
internal fun SheetPrimaryLabel(label: Int) {
    Text(stringResource(label), color = AppColors.OnPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
}

// A centred progress ring above its caption.
@Composable
internal fun ProgressWithCaption(caption: String, gap: Dp, captionSize: TextUnit, modifier: Modifier) {
    Column(modifier, Arrangement.Center, Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(24.dp), color = AppColors.Primary, strokeWidth = 2.dp)
        Spacer(Modifier.height(gap))
        Text(caption, color = AppColors.Secondary, fontSize = captionSize)
    }
}
