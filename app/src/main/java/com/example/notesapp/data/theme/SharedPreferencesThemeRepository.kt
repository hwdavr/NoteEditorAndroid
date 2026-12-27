package com.example.notesapp.data.theme

import android.content.Context
import android.util.Log
import com.example.notesapp.domain.theme.ThemeChoice
import com.example.notesapp.domain.theme.ThemeRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

private const val PREFS_NAME = "app_theme"
private const val KEY_CHOICE = "theme"
private const val TAG = "NotesApp/ThemeRepository"

@Singleton
class SharedPreferencesThemeRepository @Inject constructor(
    @ApplicationContext context: Context
) : ThemeRepository {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun choice(): ThemeChoice {
        // `all` returns whatever type is stored, so a value of another type is reported instead of throwing.
        val saved = prefs.all[KEY_CHOICE] ?: return ThemeChoice.SYSTEM
        val choice = ThemeChoice.entries.firstOrNull { it.stored == saved }
        if (choice == null) Log.w(TAG, "The saved theme cannot be read; the device setting is followed.")
        return choice ?: ThemeChoice.SYSTEM
    }

    override fun save(choice: ThemeChoice) {
        prefs.edit().putString(KEY_CHOICE, choice.stored).apply()
    }
}
