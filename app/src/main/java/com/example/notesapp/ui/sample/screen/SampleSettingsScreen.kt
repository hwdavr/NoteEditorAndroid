package com.example.notesapp.ui.sample.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.outlined.ArrowForwardIos
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.notesapp.R
import com.example.notesapp.ui.theme.SampleColors

// Vertical rhythm follows the Settings design frame: header 32, promo card 104, section labels 17 with 5 dp
// to their cards and 20 dp between groups.
@Composable
fun SampleSettingsScreen(modifier: Modifier = Modifier) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 16.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            SampleSectionTitle(R.string.sample_settings)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.background(
                    SampleColors.Primary,
                    RoundedCornerShape(30.dp)
                ).padding(horizontal = 14.dp, vertical = 5.dp)
            ) {
                SampleText(R.string.sample_pro, 12, SampleColors.Surface, true)
            }
        }
        Spacer(Modifier.height(10.dp))
        SampleCard(
            SampleColors.Primary,
            Modifier.fillMaxWidth().heightIn(min = 104.dp),
            padding = PaddingValues(16.dp)
        ) {
            SampleText(R.string.sample_pro_title, 16, SampleColors.Surface, true)
            SampleText(R.string.sample_pro_body, 13, SampleColors.Surface)
            // Translucent white pill with a white outline on the primary card, as in the design frame.
            Box(
                Modifier.border(1.dp, SampleColors.Surface.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                    .background(SampleColors.Surface.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) { SampleText(R.string.sample_upgrade, 12, SampleColors.Surface, true) }
        }
        Spacer(Modifier.height(20.dp))
        SampleText(R.string.sample_account, 13, SampleColors.Secondary, modifier = Modifier.height(17.dp))
        Spacer(Modifier.height(5.dp))
        SampleCard(
            SampleColors.Surface,
            Modifier.fillMaxWidth().testTag("sample_settings_row"),
            padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            spacing = 12.dp
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SettingsIcon(Icons.Outlined.PersonOutline, SampleColors.Gray)
                Column {
                    SampleText(R.string.sample_guest)
                    SampleText(R.string.sample_not_signed, 12, SampleColors.Secondary)
                }
            }
            SettingsDivider()
            SettingsRow(R.string.sample_sign_in, Icons.Outlined.Login, SampleColors.Purple)
        }
        Spacer(Modifier.height(20.dp))
        SampleText(R.string.sample_connected, 13, SampleColors.Secondary, modifier = Modifier.height(17.dp))
        Spacer(Modifier.height(5.dp))
        SampleCard(
            SampleColors.Surface,
            Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            spacing = 12.dp
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SettingsIcon(Icons.Outlined.Book, SampleColors.Gray)
                Column(Modifier.weight(1f)) {
                    SampleText(R.string.sample_notion)
                    SampleText(R.string.sample_not_connected, 12, SampleColors.Secondary)
                }
                Box(
                    Modifier.background(
                        SampleColors.Primary,
                        RoundedCornerShape(20.dp)
                    ).padding(horizontal = 15.dp, vertical = 8.dp)
                ) {
                    SampleText(R.string.sample_connect, 12, SampleColors.Surface, true)
                }
            }
            Row(Modifier.padding(start = 48.dp)) { SampleText(R.string.sample_notion_info, 12, SampleColors.Secondary) }
        }
        Spacer(Modifier.height(20.dp))
        SampleText(R.string.sample_general, 13, SampleColors.Secondary, modifier = Modifier.height(17.dp))
        Spacer(Modifier.height(5.dp))
        SampleCard(
            SampleColors.Surface,
            Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            spacing = 12.dp
        ) {
            SettingsRow(R.string.sample_languages, Icons.Outlined.Public, SampleColors.Background)
            SettingsDivider()
            SettingsRow(R.string.sample_restore, Icons.Outlined.ShoppingCart, SampleColors.Mint)
        }
    }
}

// Hairline separator inset to the row text, in the iOS separator tone.
@Composable
private fun SettingsDivider() {
    HorizontalDivider(Modifier.padding(start = 48.dp), thickness = 0.5.dp, color = SampleColors.Separator)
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
        SampleIcon(Icons.Outlined.ArrowForwardIos, SampleColors.Secondary)
    }
}
