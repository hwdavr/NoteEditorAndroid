package com.example.notesapp

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Starts the app with the device in dark theme. */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class DeviceInDark

/** The real device setting: set before the activity launches, and put back to light afterwards. */
class NightModeRule : TestRule {
    private var dark = false

    private val device = object : ExternalResource() {
        override fun before() = setNight(dark)

        override fun after() = setNight(false)
    }

    override fun apply(base: Statement, description: Description): Statement {
        dark = description.getAnnotation(DeviceInDark::class.java) != null
        return device.apply(base, description)
    }

    fun setNight(night: Boolean) {
        val command = "cmd uimode night ${if (night) "yes" else "no"}"
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        // Reading to the end waits for the command to finish.
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
