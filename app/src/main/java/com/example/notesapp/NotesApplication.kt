package com.example.notesapp

import android.app.Application
import com.example.notesapp.data.auth.remote.ForegroundActivityTracker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class NotesApplication : Application() {
    @Inject
    lateinit var foregroundActivityTracker: ForegroundActivityTracker

    override fun onCreate() {
        super.onCreate()
        foregroundActivityTracker.register(this)
    }
}
