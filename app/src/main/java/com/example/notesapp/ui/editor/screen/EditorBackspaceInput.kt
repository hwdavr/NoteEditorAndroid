package com.example.notesapp.ui.editor.screen

import androidx.compose.ui.text.input.BackspaceCommand
import androidx.compose.ui.text.input.DeleteSurroundingTextCommand
import androidx.compose.ui.text.input.DeleteSurroundingTextInCodePointsCommand
import androidx.compose.ui.text.input.EditCommand
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.ImeOptions
import androidx.compose.ui.text.input.PlatformTextInputService
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TextInputService
import androidx.compose.ui.text.input.TextInputSession

/**
 * Hears a keyboard's request to delete the character before the cursor. Before the first character there is none, so
 * the field changes nothing and reports nothing; [endedItem] is asked first and takes the request when it returns true.
 * [endedForward] does the same for a request to delete the character after the cursor, when there is none.
 */
internal class EditorBackspaceInput(
    private val platform: TextInputService,
    private val endedForward: () -> Boolean = { false },
    private val endedItem: () -> Boolean
) : TextInputService(UnusedPlatformInput) {
    override fun startInput(
        value: TextFieldValue,
        imeOptions: ImeOptions,
        onEditCommand: (List<EditCommand>) -> Unit,
        onImeActionPerformed: (ImeAction) -> Unit
    ): TextInputSession = platform.startInput(
        value,
        imeOptions,
        { commands ->
            val taken = commands.any(::isBackspace) && endedItem()
            val forward = commands.any(::isForwardDelete) && endedForward()
            onEditCommand(commands.filterNot { taken && isBackspace(it) || forward && isForwardDelete(it) })
        },
        onImeActionPerformed
    )

    override fun stopInput(session: TextInputSession) = platform.stopInput(session)
}

private fun isBackspace(command: EditCommand): Boolean = when (command) {
    is BackspaceCommand -> true
    is DeleteSurroundingTextCommand -> command.lengthBeforeCursor > 0 && command.lengthAfterCursor == 0
    is DeleteSurroundingTextInCodePointsCommand -> command.lengthBeforeCursor > 0 && command.lengthAfterCursor == 0
    else -> false
}

private fun isForwardDelete(command: EditCommand): Boolean = when (command) {
    is DeleteSurroundingTextCommand -> command.lengthAfterCursor > 0 && command.lengthBeforeCursor == 0
    is DeleteSurroundingTextInCodePointsCommand -> command.lengthAfterCursor > 0 && command.lengthBeforeCursor == 0
    else -> false
}

// Every call goes to the platform's own service, which the base class cannot be given.
private object UnusedPlatformInput : PlatformTextInputService {
    private fun unused(): Nothing = error("The platform's own text input service handles every call")

    override fun startInput(
        value: TextFieldValue,
        imeOptions: ImeOptions,
        onEditCommand: (List<EditCommand>) -> Unit,
        onImeActionPerformed: (ImeAction) -> Unit
    ) = unused()

    override fun stopInput() = unused()
    override fun showSoftwareKeyboard() = unused()
    override fun hideSoftwareKeyboard() = unused()
    override fun updateState(oldValue: TextFieldValue?, newValue: TextFieldValue) = unused()
}
