package com.example.notesapp.ui.editor.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString

// Compose reads clipboard text in its paste action and uses hasText to decide whether to show Paste.
internal class EditorPasteTracker(private val clipboard: ClipboardManager) : ClipboardManager by clipboard {
    private var pasted = false

    override fun getText(): AnnotatedString? = clipboard.getText().also { pasted = it != null }

    fun consume(): Boolean = pasted.also { pasted = false }
}

// Copies what the note says, not the room its checklist items are drawn with.
internal class DraftClipboard(private val clipboard: ClipboardManager) : ClipboardManager by clipboard {
    override fun setText(annotatedString: AnnotatedString) = clipboard.setText(annotatedString.withoutRoom())
}

internal fun isBackspaceDown(event: KeyEvent): Boolean =
    event.key == Key.Backspace && event.type == KeyEventType.KeyDown

internal fun isForwardDeleteDown(event: KeyEvent): Boolean =
    event.key == Key.Delete && event.type == KeyEventType.KeyDown

internal fun handleEditorHistoryKey(event: KeyEvent, callbacks: EditorCallbacks, available: Boolean): Boolean {
    if (!event.isCtrlPressed || event.isAltPressed) return false
    if (event.key != Key.Z && event.key != Key.Y) return false
    if (event.type == KeyEventType.KeyDown && available) {
        callbacks.history(event.key == Key.Y || event.isShiftPressed)
    }
    return true
}

/** Gives the fields in [content] this clipboard. */
@Composable
internal fun WithClipboard(clipboard: ClipboardManager, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalClipboardManager provides clipboard, content = content)
