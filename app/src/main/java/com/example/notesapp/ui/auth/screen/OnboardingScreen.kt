package com.example.notesapp.ui.auth.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.notesapp.R
import com.example.notesapp.ui.auth.viewmodel.OnboardingStatus
import com.example.notesapp.ui.theme.AppColors
import com.example.notesapp.ui.theme.IllustrationColors

// Geometry follows the onboarding design frames (390 x 844): title 28 sp, 220 dp illustration, 32 sp headline,
// 194 x 58 action at 701, 48 dp log-in target (prompt at 777), status row 40 dp above the action. The status bar inset replaces the frame's 62 dp chrome.
@Composable
fun OnboardingScreen(status: OnboardingStatus, onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    val enabled = status != OnboardingStatus.PENDING
    Column(
        modifier.fillMaxSize().background(AppColors.OnboardingBackground).statusBarsPadding().navigationBarsPadding()
            .testTag("onboarding_content")
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OnboardingTitle()
            Spacer(Modifier.height(28.dp))
            OnboardingIllustration()
            Spacer(Modifier.height(28.dp))
            Text(
                stringResource(R.string.onboarding_save_share),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                color = AppColors.OnboardingText,
                fontSize = 32.sp,
                textAlign = TextAlign.Center
            )
        }
        OnboardingStatusRow(status)
        Column(
            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 33.5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.5.dp)
        ) {
            AccountAction(enabled, onSignIn)
            LogInRow(enabled, onSignIn)
        }
    }
}

@Composable
private fun OnboardingTitle() {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.onboarding_write), color = AppColors.Accent, fontSize = 28.sp)
        Text(stringResource(R.string.onboarding_your_ideas), color = AppColors.OnboardingText, fontSize = 28.sp)
    }
}

// Decorative artwork: no semantics, no accessibility stop.
@Composable
private fun OnboardingIllustration() {
    Box(Modifier.size(220.dp).background(AppColors.IllustrationDisc, CircleShape)) {
        Box(
            Modifier.offset(42.dp, 156.dp).size(136.dp, 28.dp).background(IllustrationColors.Shadow, CircleShape)
        )
        Box(
            Modifier.offset(44.dp, 56.dp).size(132.dp, 106.dp)
                .background(IllustrationColors.Book, RoundedCornerShape(14.dp))
        ) {
            BookPage(14.dp)
            BookPage(76.dp)
            Box(Modifier.offset(63.dp, 0.dp).size(6.dp, 106.dp).background(IllustrationColors.Spine))
        }
        Box(
            Modifier.offset(106.dp, 133.dp).size(22.dp).rotate(PENCIL_TIP_ANGLE)
                .background(IllustrationColors.PencilTip, RoundedCornerShape(2.dp))
        )
        Box(
            Modifier.offset(99.dp, 47.dp).size(18.dp, 118.dp).rotate(PENCIL_ANGLE)
                .background(IllustrationColors.Pencil, RoundedCornerShape(9.dp))
        )
    }
}

@Composable
private fun BookPage(left: Dp) {
    Box(
        Modifier.offset(left, 14.dp).size(42.dp, 78.dp)
            .background(AppColors.OnboardingBackground, RoundedCornerShape(6.dp))
    )
}

private const val PENCIL_ANGLE = -27f
private const val PENCIL_TIP_ANGLE = 27f

@Composable
private fun OnboardingStatusRow(status: OnboardingStatus) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        when (status) {
            OnboardingStatus.PENDING -> Row(
                Modifier.fillMaxWidth().padding(start = PENDING_INSET).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    Modifier.size(16.dp).testTag("onboarding_auth_progress"),
                    color = AppColors.Primary,
                    strokeWidth = 2.dp
                )
                Text(stringResource(R.string.onboarding_pending_status), color = AppColors.Secondary, fontSize = 14.sp)
            }
            OnboardingStatus.ERROR -> StatusMessage(R.string.onboarding_error_message, "onboarding_auth_error")
            OnboardingStatus.SESSION_EXPIRED ->
                StatusMessage(R.string.auth_session_expired, "onboarding_session_expired")
            OnboardingStatus.READY -> Unit
        }
    }
}

@Composable
private fun StatusMessage(message: Int, tag: String) {
    Text(
        stringResource(message),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(tag),
        color = AppColors.Error,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun AccountAction(enabled: Boolean, onClick: () -> Unit) {
    val container = if (enabled) AppColors.Primary else AppColors.Primary.copy(alpha = DISABLED_ALPHA)
    Box(
        Modifier.width(194.dp).heightIn(min = 58.dp).background(container, RoundedCornerShape(29.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag("onboarding_create_account"),
        contentAlignment = Alignment.Center
    ) {
        Text(stringResource(R.string.onboarding_create_account), color = AppColors.OnPrimary, fontSize = 14.sp)
    }
}

@Composable
private fun LogInRow(enabled: Boolean, onClick: () -> Unit) {
    val linkColor = if (enabled) AppColors.Primary else AppColors.Primary.copy(alpha = DISABLED_ALPHA)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.onboarding_have_account), color = AppColors.OnboardingText, fontSize = 16.sp)
        Box(
            Modifier.heightIn(min = 48.dp).widthIn(min = 56.dp).padding(start = 6.dp)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .testTag("onboarding_log_in"),
            contentAlignment = Alignment.Center
        ) {
            Text(stringResource(R.string.onboarding_log_in), color = linkColor, fontSize = 16.sp)
        }
    }
}

private const val DISABLED_ALPHA = 0.4f

// The design places the pending indicator at x = 120, 104 dp inside the status row's 16 dp gutter.
private val PENDING_INSET = 104.dp
