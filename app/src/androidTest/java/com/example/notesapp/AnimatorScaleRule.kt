package com.example.notesapp

import android.animation.ValueAnimator
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource

private const val SETTING = "global animator_duration_scale"
private const val APPLY_TIMEOUT_MS = 5_000L

/** Sets the device's animator scale for one test and puts the earlier value back. */
class AnimatorScaleRule(private val scale: Float) : ExternalResource() {
    private var previous = "null"

    override fun before() {
        previous = shell("settings get $SETTING").trim()
        shell("settings put $SETTING $scale")
        val deadline = SystemClock.uptimeMillis() + APPLY_TIMEOUT_MS
        // The system tells running processes about the new scale after a moment.
        while (ValueAnimator.areAnimatorsEnabled() != (scale > 0f) && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(50)
        }
    }

    override fun after() {
        shell(if (previous == "null") "settings delete $SETTING" else "settings put $SETTING $previous")
    }

    private fun shell(command: String): String {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() }
    }
}
