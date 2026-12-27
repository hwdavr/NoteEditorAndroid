package com.example.notesapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.notesapp.data.theme.SharedPreferencesThemeRepository
import com.example.notesapp.domain.theme.ThemeChoice
import com.example.notesapp.ui.theme.viewmodel.ThemeViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThemeViewModelTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("app_theme", Context.MODE_PRIVATE)

    // settings-tab#AC-018
    @Test
    fun systemIsInEffectWhenNoChoiceIsSavedOrItCannotBeRead() {
        assertEquals(ThemeChoice.SYSTEM, SharedPreferencesThemeRepository(context).choice())
        prefs.edit().putString("theme", "sepia").commit()
        assertEquals(ThemeChoice.SYSTEM, SharedPreferencesThemeRepository(context).choice())
        prefs.edit().putInt("theme", 3).commit()
        assertEquals(ThemeChoice.SYSTEM, SharedPreferencesThemeRepository(context).choice())
    }

    // settings-tab#AC-020
    @Test
    fun aSavedChoiceIsReadByTheNextStart() {
        ThemeChoice.entries.forEach { choice ->
            SharedPreferencesThemeRepository(context).save(choice)
            assertEquals(choice, SharedPreferencesThemeRepository(context).choice())
            assertEquals(choice, ThemeViewModel(SharedPreferencesThemeRepository(context)).state.value.choice)
        }
    }

    // settings-tab#AC-019
    @Test
    fun lightAndDarkIgnoreTheDeviceSettingAndSystemFollowsIt() {
        listOf(false, true).forEach { deviceDark ->
            assertFalse(ThemeChoice.LIGHT.isDark(deviceDark))
            assertTrue(ThemeChoice.DARK.isDark(deviceDark))
            assertEquals(deviceDark, ThemeChoice.SYSTEM.isDark(deviceDark))
        }
    }

    // settings-tab#AC-016 settings-tab#AC-017
    @Test
    fun leavingTheChoicesKeepsTheChoiceAndPickingOneSavesIt() {
        val model = ThemeViewModel(SharedPreferencesThemeRepository(context))
        model.openChoices()
        assertTrue(model.state.value.choosing)
        model.dismissChoices()
        assertFalse(model.state.value.choosing)
        assertEquals(ThemeChoice.SYSTEM, model.state.value.choice)
        assertFalse(prefs.contains("theme"))

        model.openChoices()
        model.choose(ThemeChoice.DARK)
        assertFalse(model.state.value.choosing)
        assertEquals(ThemeChoice.DARK, model.state.value.choice)
        assertEquals("dark", prefs.getString("theme", null))
    }
}
