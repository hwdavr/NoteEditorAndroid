package com.example.notesapp.ui.sample.screen

import androidx.annotation.DrawableRes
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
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
            // Pro badge: 72 x 32 with the 16 dp crown at 12 dp and the label 5 dp after it, as in the design frame.
            Row(
                Modifier.size(72.dp, 32.dp).background(AppColors.Accent, RoundedCornerShape(30.dp))
                    .padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(painterResource(R.drawable.ic_pro_crown), contentDescription = null, tint = AppColors.Surface)
                SampleText(R.string.sample_pro, 14, AppColors.Surface, true)
            }
        }
        Spacer(Modifier.height(10.dp))
        SampleCard(
            AppColors.Accent,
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
            padding = PaddingValues(start = 8.dp, top = 12.dp, end = 8.dp, bottom = 8.dp),
            spacing = 0.dp
        ) {
            AccountIdentity(account, Modifier.padding(horizontal = 8.dp))
            Spacer(Modifier.height(12.dp))
            SettingsDivider(start = 56.dp, end = 8.dp)
            Spacer(Modifier.height(3.dp))
            SignOutRow(account.signOut, onSignOut)
            if (account.signOut == SignOutUiStatus.FAILED) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.settings_sign_out_error),
                    modifier = Modifier.padding(start = 56.dp).semantics { liveRegion = LiveRegionMode.Polite }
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
                SettingsIcon(R.drawable.ic_book_open, AppColors.Tile, AppColors.Text)
                Column(Modifier.weight(1f)) {
                    SampleText(R.string.sample_notion)
                    SampleText(R.string.sample_not_connected, 12, AppColors.Secondary)
                }
                Box(
                    Modifier.background(
                        AppColors.Accent,
                        RoundedCornerShape(20.dp)
                    ).padding(horizontal = 15.dp, vertical = 8.dp)
                ) {
                    SampleText(R.string.sample_connect, 12, AppColors.Surface, true)
                }
            }
            Row(Modifier.padding(start = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SampleIcon(R.drawable.ic_info_circle, AppColors.Secondary)
                SampleText(R.string.sample_notion_info, 12, AppColors.Secondary)
            }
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
            SettingsRow(R.string.sample_languages, R.drawable.ic_globe, AppColors.Background, AppColors.IconGlobe)
            SettingsDivider()
            SettingsRow(R.string.sample_restore, R.drawable.ic_cart, AppColors.Mint, AppColors.IconCart)
        }
    }
}

// Name above email, or the single available value, or the generic status; the icon is decorative.
@Composable
private fun AccountIdentity(account: AccountUi, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsIcon(R.drawable.ic_guest_bot, AppColors.Tile, AppColors.Secondary)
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
                .testTag("settings_sign_out_progress").padding(horizontal = 8.dp),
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
                .testTag("settings_sign_out").padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIcon(R.drawable.ic_sign_out, AppColors.SignOutTile, AppColors.IconSignOut)
            Text(
                stringResource(R.string.settings_sign_out_action),
                color = AppColors.Error,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

// Hairline separator inset to the row text, in the iOS separator tone.
@Composable
private fun SettingsDivider(start: Dp = 48.dp, end: Dp = 0.dp) {
    HorizontalDivider(Modifier.padding(start = start, end = end), thickness = 0.5.dp, color = AppColors.Separator)
}

@Composable
private fun SettingsIcon(@DrawableRes icon: Int, color: Color, tint: Color) {
    Box(Modifier.size(36.dp).background(color, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
        SampleIcon(icon, tint)
    }
}

@Composable
private fun SettingsRow(title: Int, @DrawableRes icon: Int, color: Color, tint: Color) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIcon(icon, color, tint)
        SampleText(title)
        Spacer(Modifier.weight(1f))
        SampleIcon(R.drawable.ic_chevron_right, AppColors.Secondary)
    }
}
