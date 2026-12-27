package com.example.notesapp.domain.theme

/** Keeps the theme choice on the device, apart from any account: signing out leaves it (settings-tab#AC-021). */
interface ThemeRepository {
    /** Read before the first frame, so it answers at once. */
    fun choice(): ThemeChoice

    fun save(choice: ThemeChoice)
}
