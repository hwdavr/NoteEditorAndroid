package com.example.notesapp.data.auth.remote

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tracks the activity currently in the foreground so hosted authentication can start its browser
 * flow from an Activity context. The reference is weak and never leaves the data layer.
 */
@Singleton
class ForegroundActivityTracker @Inject constructor() : Application.ActivityLifecycleCallbacks {
    @Volatile
    private var current: WeakReference<Activity>? = null

    fun register(application: Application) {
        application.registerActivityLifecycleCallbacks(this)
    }

    fun current(): Activity? = current?.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    override fun onActivityResumed(activity: Activity) {
        current = WeakReference(activity)
    }

    override fun onActivityPaused(activity: Activity) {
        // Keep the reference: the hosted browser pauses the activity while authentication runs.
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (current?.get() === activity) current = null
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}
