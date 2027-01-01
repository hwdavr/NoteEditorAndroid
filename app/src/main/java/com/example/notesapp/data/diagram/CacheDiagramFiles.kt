package com.example.notesapp.data.diagram

import android.content.Context
import android.util.Log
import androidx.core.content.FileProvider
import com.example.notesapp.domain.notes.editor.diagram.DiagramFiles
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "NotesApp/DiagramFiles"

// The one folder the file provider serves (res/xml/diagram_share_paths.xml).
private const val FOLDER = "mermaid"
private const val KEPT_MILLIS = 60 * 60 * 1000L

/**
 * Writes the SVG to the app's cache under a name that says nothing about the note, and hands out an address that can
 * be read only with the grant the share carries. An earlier file stays long enough for its receiver to read it.
 */
class CacheDiagramFiles @Inject constructor(@ApplicationContext private val context: Context) : DiagramFiles {
    override suspend fun export(svg: String): String? = withContext(Dispatchers.IO) {
        try {
            val folder = File(context.cacheDir, FOLDER)
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("No folder for the shared diagram")
            val old = System.currentTimeMillis() - KEPT_MILLIS
            folder.listFiles()?.filter { it.lastModified() < old }?.forEach { it.delete() }
            val file = File(folder, "diagram-${UUID.randomUUID()}.svg")
            file.writeText(svg)
            FileProvider.getUriForFile(context, "${context.packageName}.diagrams", file).toString()
        } catch (error: IOException) {
            // The message can name a path, so only the kind of failure is recorded.
            Log.w(TAG, "Diagram export failed: ${error.javaClass.simpleName}")
            null
        } catch (error: IllegalArgumentException) {
            Log.w(TAG, "Diagram export failed: ${error.javaClass.simpleName}")
            null
        }
    }
}
