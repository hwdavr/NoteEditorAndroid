package com.example.notesapp

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource

/** The saved theme outlives a test, so each test starts and ends with none saved. */
class ThemeChoiceRule : ExternalResource() {
    override fun before() = clear()

    override fun after() = clear()

    fun saved(): String? = preferences().getString("theme", null)

    private fun clear() {
        preferences().edit().clear().commit()
    }

    private fun preferences() = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("app_theme", Context.MODE_PRIVATE)
}
