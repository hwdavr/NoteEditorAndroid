package com.example.notesapp

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.notesapp.ui.auth.screen.AuthRoot
import com.example.notesapp.ui.auth.screen.OnboardingScreen
import com.example.notesapp.ui.auth.screen.RestoringScreen
import com.example.notesapp.ui.navigation.AppScreen
import com.example.notesapp.ui.sample.screen.SampleTabsScreen
import com.example.notesapp.ui.sample.viewmodel.SampleTabsViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge: the screens paint their background behind the transparent status bar,
        // and dark status-bar icons suit the light palette.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent { MaterialTheme { AppHost() } }
    }
}

// Signed-in screens exist only while a session does, so back from Home can never reveal onboarding.
@Composable
private fun AppHost() {
    AuthRoot { state, onSignIn, onSignOut ->
        when (state.screen) {
            AppScreen.RESTORING -> RestoringScreen()
            AppScreen.ONBOARDING -> OnboardingScreen(state.onboarding, onSignIn)
            AppScreen.SIGNED_IN -> SampleTabsScreen(
                account = state.account,
                onSignOut = onSignOut,
                model = viewModel<SampleTabsViewModel>(key = "sample_tabs_${state.sessionKey}")
            )
        }
    }
}
