package com.example.notesapp

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// note-editor#AC-117: the math renderer must not widen what the app may access.
@RunWith(RobolectricTestRunner::class)
class ManifestPermissionTest {
    @Test
    fun theAppRequestsNoExternalStorageAccess() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val requested = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty()

        assertEquals(
            emptyList<String>(),
            requested.filter {
                it == Manifest.permission.READ_EXTERNAL_STORAGE || it == Manifest.permission.WRITE_EXTERNAL_STORAGE
            }
        )
    }
}
