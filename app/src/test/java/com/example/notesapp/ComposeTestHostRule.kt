package com.example.notesapp

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

internal fun withRobolectricComposeHost(compose: ComposeContentTestRule): TestRule = TestRule { base, description ->
    val composeStatement = compose.apply(base, description)
    object : Statement() {
        override fun evaluate() {
            val application = RuntimeEnvironment.getApplication()
            val component = ComponentName(application.packageName, ComponentActivity::class.java.name)
            shadowOf(application.packageManager).addActivityIfNotPresent(component)
            composeStatement.evaluate()
        }
    }
}
