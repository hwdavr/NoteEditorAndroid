package com.example.notesapp.ui.tabs.screen

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.components.SheetCancelButton
import com.example.notesapp.ui.theme.AppColors

@Composable
fun AppText(
    id: Int,
    size: Int = 14,
    color: Color = AppColors.Text,
    bold: Boolean = false,
    modifier: Modifier = Modifier
) {
    Text(
        stringResource(id),
        modifier = modifier,
        color = color,
        fontSize = size.sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
    )
}

// Cards take the design's padding and item spacing; minimum heights come from the design frames
// (they grow with text scale instead of clipping).
@Composable
fun AppCard(
    color: Color,
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(14.dp),
    spacing: Dp = 5.dp,
    content: @Composable () -> Unit
) {
    Column(
        modifier.background(color, RoundedCornerShape(18.dp)).padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        content()
    }
}

@Composable
fun AppSectionTitle(id: Int) {
    AppText(id, 18, bold = true)
}

@Composable
fun SheetErrorText(message: String, tag: String) {
    Text(
        message,
        color = AppColors.Error,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp).testTag(tag)
    )
}

@Composable
fun SheetActionRow(
    topPadding: Dp,
    onCancel: () -> Unit,
    cancelEnabled: Boolean,
    cancelTag: String,
    dimCancel: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(top = topPadding),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SheetCancelButton(
            onCancel,
            cancelEnabled,
            Modifier.weight(1f).height(50.dp).testTag(cancelTag),
            dimmed = dimCancel
        )
        content()
    }
}

// Design icons (extracted vector drawables) keep their designed size; tint comes from the call site.
@Composable
fun AppIcon(@DrawableRes icon: Int, tint: Color = AppColors.Primary, modifier: Modifier = Modifier) {
    Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = modifier)
}

// Read from the inset height: WindowInsets.isImeVisible reports true until the first insets arrive.
@Composable
fun isKeyboardShown(): Boolean = WindowInsets.ime.getBottom(LocalDensity.current) > 0

// An editable search field's value, its edit callback and its stable identifiers.
class SearchInput(
    val query: String,
    val onQueryChange: (String) -> Unit,
    val fieldTag: String,
    val clearTag: String
)

@Composable
fun AppSearch(input: SearchInput, avatarSize: Dp = 38.dp) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppSearchField(input, Modifier.weight(1f))
        Box(
            Modifier.size(avatarSize).background(AppColors.Avatar, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(R.drawable.ic_user, AppColors.Text)
        }
    }
}

// A drag by the user closes the keyboard and keeps the query; scrolling caused by focus does not.
@Composable
fun rememberKeyboardDismissOnDrag(): NestedScrollConnection {
    val focusManager = LocalFocusManager.current
    return remember(focusManager) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag && available.y != 0f) focusManager.clearFocus()
                return Offset.Zero
            }
        }
    }
}

// The search key only closes the keyboard: results already follow every edit.
@Composable
fun AppSearchField(
    input: SearchInput,
    modifier: Modifier = Modifier,
    placeholder: Int = R.string.search_notes_field_placeholder
) {
    val focusManager = LocalFocusManager.current
    BasicTextField(
        value = input.query,
        onValueChange = input.onQueryChange,
        modifier = modifier.testTag(input.fieldTag),
        textStyle = TextStyle(color = AppColors.Text, fontSize = 14.sp),
        singleLine = true,
        cursorBrush = SolidColor(AppColors.Primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        decorationBox = { textField ->
            Row(
                Modifier.heightIn(min = 40.dp).background(AppColors.Search, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(R.drawable.ic_search, AppColors.SearchIcon, Modifier.size(16.dp))
                Box(Modifier.weight(1f).padding(vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                    // The placeholder stays in the tree, unseen once text is entered, so it keeps labelling the field.
                    AppText(
                        placeholder,
                        color = AppColors.Secondary,
                        modifier = Modifier.alpha(if (input.query.isEmpty()) 1f else 0f)
                    )
                    textField()
                }
                if (input.query.isNotEmpty()) SearchClearButton(input.clearTag) { input.onQueryChange("") }
            }
        }
    )
}

// A 16 dp icon in the layout with a 48 dp touch target around it.
@Composable
private fun SearchClearButton(tag: String, onClick: () -> Unit) {
    val label = stringResource(R.string.search_clear_button_label)
    Box(
        Modifier.size(16.dp).wrapContentSize(unbounded = true).size(48.dp).testTag(tag)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        AppIcon(R.drawable.ic_x, AppColors.Secondary, Modifier.size(16.dp))
    }
}
