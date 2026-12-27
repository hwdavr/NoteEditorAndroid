package com.example.notesapp.domain.theme

/** The theme the user chose on this device; [SYSTEM] follows the device's own setting (settings-tab#FR-007). */
enum class ThemeChoice(val stored: String) {
    LIGHT("light"),
    DARK("dark"),
    SYSTEM("system");

    fun isDark(deviceDark: Boolean): Boolean = when (this) {
        LIGHT -> false
        DARK -> true
        SYSTEM -> deviceDark
    }
}
