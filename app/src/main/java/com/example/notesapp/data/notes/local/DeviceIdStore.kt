package com.example.notesapp.data.notes.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val PREFS_NAME = "notes_device"
private const val KEY_DEVICE_ID = "device_id"

// A per-install identifier sent with archive requests. It is not a credential and is created once.
@Singleton
class DeviceIdStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun deviceId(): String {
        prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }?.let { return it }
        val created = "android_${UUID.randomUUID()}"
        prefs.edit().putString(KEY_DEVICE_ID, created).commit()
        return created
    }
}
