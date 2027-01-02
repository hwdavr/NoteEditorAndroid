package com.example.notesapp.ui.editor.screen

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log

private const val TAG = "NotesApp/BookmarkBrowser"

/**
 * Hands a validated address to a browser: the selector resolves among the apps that open any web address, so an app
 * that has claimed the site does not take it. False when none could be started. The address is never logged.
 */
internal fun Context.openInBrowser(address: String): Boolean = try {
    startActivity(browserIntent(address))
    true
} catch (error: ActivityNotFoundException) {
    Log.w(TAG, "Unable to open a bookmark: ${error.javaClass.simpleName}")
    false
} catch (error: SecurityException) {
    Log.w(TAG, "Unable to open a bookmark: ${error.javaClass.simpleName}")
    false
}

internal fun browserIntent(address: String): Intent {
    val uri = Uri.parse(address).normalizeScheme()
    return Intent(Intent.ACTION_VIEW, uri).apply {
        selector = Intent(Intent.ACTION_VIEW, Uri.fromParts(uri.scheme, "", null))
            .addCategory(Intent.CATEGORY_BROWSABLE)
    }
}
