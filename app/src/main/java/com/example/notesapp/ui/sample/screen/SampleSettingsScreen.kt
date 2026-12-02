package com.example.notesapp.ui.sample.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.ArrowForwardIos
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.auth.viewmodel.AccountUi
import com.example.notesapp.ui.auth.viewmodel.SignOutUiStatus
import com.example.notesapp.ui.theme.AppColors

// Vertical rhythm follows the Settings design frame: header 32, promo card 104, section labels 17 with 5 dp
// to their cards and 20 dp between groups.
@Composable
fun SampleSettingsScreen(
    parentPadding: PaddingValues,
    account: AccountUi,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.padding(parentPadding).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 16.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            SampleSectionTitle(R.string.sample_settings)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.background(
                    AppColors.Primary,
                    RoundedCornerShape(30.dp)
                ).padding(horizontal = 14.dp, vertical = 5.dp)
            ) {
                SampleText(R.string.sample_pro, 12, AppColors.Surface, true)
            }
        }
        Spacer(Modifier.height(10.dp))
        SampleCard(
            AppColors.Primary,
            Modifier.fillMaxWidth().heightIn(min = 104.dp),
            padding = PaddingValues(16.dp)
        ) {
            SampleText(R.string.sample_pro_title, 16, AppColors.Surface, true)
            SampleText(R.string.sample_pro_body, 13, AppColors.Surface)
            // Translucent white pill with a white outline on the primary card, as in the design frame.
            Box(
                Modifier.border(1.dp, AppColors.Surface.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                    .background(AppColors.Surface.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) { SampleText(R.string.sample_upgrade, 12, AppColors.Surface, true) }
        }
        Spacer(Modifier.height(20.dp))
        SampleText(R.string.sample_account, 13, AppColors.Secondary, modifier = Modifier.height(17.dp))
        Spacer(Modifier.height(5.dp))
        SampleCard(
            AppColors.Surface,
            Modifier.fillMaxWidth().testTag("sample_settings_row"),
            padding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 8.dp),
            spacing = 0.dp
        ) {
            AccountIdentity(account)
            Spacer(Modifier.height(12.dp))
            SettingsDivider()
            Spacer(Modifier.height(3.dp))
            SignOutRow(account.signOut, onSignOut)
            if (account.signOut == SignOutUiStatus.FAILED) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.settings_sign_out_error),
                    modifier = Modifier.padding(start = 48.dp).semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag("settings_sign_out_error"),
                    color = AppColors.Error,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        SampleText(R.string.sample_connected, 13, AppColors.Secondary, modifier = Modifier.height(17.dp))
        Spacer(Modifier.height(5.dp))
        SampleCard(
            AppColors.Surface,
            Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            spacing = 12.dp
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SettingsIcon(Icons.Outlined.Book, AppColors.Gray)
                Column(Modifier.weight(1f)) {
                    SampleText(R.string.sample_notion)
                    SampleText(R.string.sample_not_connected, 12, AppColors.Secondary)
                }
                Box(
                    Modifier.background(
                        AppColors.Primary,
                        RoundedCornerShape(20.dp)
                    ).padding(horizontal = 15.dp, vertical = 8.dp)
                ) {
                    SampleText(R.string.sample_connect, 12, AppColors.Surface, true)
                }
            }
            Row(Modifier.padding(start = 48.dp)) { SampleText(R.string.sample_notion_info, 12, AppColors.Secondary) }
        }
        Spacer(Modifier.height(20.dp))
        SampleText(R.string.sample_general, 13, AppColors.Secondary, modifier = Modifier.height(17.dp))
        Spacer(Modifier.height(5.dp))
        SampleCard(
            AppColors.Surface,
            Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            spacing = 12.dp
        ) {
            SettingsRow(R.string.sample_languages, Icons.Outlined.Public, AppColors.Background)
            SettingsDivider()
            SettingsRow(R.string.sample_restore, Icons.Outlined.ShoppingCart, AppColors.Mint)
        }
    }
}

// Name above email, or the single available value, or the generic status; the icon is decorative.
@Composable
private fun AccountIdentity(account: AccountUi) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsIcon(Icons.Outlined.PersonOutline, AppColors.Gray)
        Column {
            val name = account.name
            val email = account.email
            if (name == null && email == null) {
                Text(
                    stringResource(R.string.settings_account_signed_in_status),
                    modifier = Modifier.testTag("settings_account_status"),
                    color = AppColors.Text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (name != null) {
                Text(
                    name,
                    modifier = Modifier.testTag("settings_account_name"),
                    color = AppColors.Text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (email != null) {
                val single = name == null
                Text(
                    email,
                    modifier = Modifier.testTag("settings_account_email"),
                    color = if (single) AppColors.Text else AppColors.Secondary,
                    fontSize = if (single) 16.sp else 13.sp,
                    fontWeight = if (single) FontWeight.Medium else FontWeight.Normal
                )
            }
        }
    }
}

// The pending row occupies the same 48 dp area as the Sign out action and has no tap action.
@Composable
private fun SignOutRow(status: SignOutUiStatus, onSignOut: () -> Unit) {
    if (status == SignOutUiStatus.PENDING) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite }
                .testTag("settings_sign_out_progress"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(20.dp), color = AppColors.Primary, strokeWidth = 2.dp)
            }
            Text(
                stringResource(R.string.settings_sign_out_progress),
                color = AppColors.Secondary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
        }
    } else {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onSignOut)
                .testTag("settings_sign_out"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIcon(Icons.AutoMirrored.Outlined.Logout, AppColors.Purple)
            Text(
                stringResource(R.string.settings_sign_out_action),
                color = AppColors.Text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

// Hairline separator inset to the row text, in the iOS separator tone.
@Composable
private fun SettingsDivider() {
    HorizontalDivider(Modifier.padding(start = 48.dp), thickness = 0.5.dp, color = AppColors.Separator)
}

@Composable
private fun SettingsIcon(icon: ImageVector, color: Color) {
    Box(Modifier.size(36.dp).background(color, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
        SampleIcon(icon)
    }
}

@Composable
private fun SettingsRow(title: Int, icon: ImageVector, color: Color) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIcon(icon, color)
        SampleText(title)
        Spacer(Modifier.weight(1f))
        SampleIcon(Icons.Outlined.ArrowForwardIos, AppColors.Secondary)
    }
}
