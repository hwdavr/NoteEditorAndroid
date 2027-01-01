package com.example.notesapp.ui.editor.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

// The body field keeps the word the keyboard has not finished to itself. The field says here how to hand it over, and
// every action that reads the text does that first.
internal class UnfinishedWord {
    var handOver: () -> Unit = {}

    // The field that set it, so a field that goes away takes back only its own.
    var owner: Any? = null
}

internal fun EditorCallbacks.after(word: UnfinishedWord) = copy(
    history = { forward ->
        word.handOver()
        history(forward)
    },
    formulaOpen = { offset ->
        word.handOver()
        formulaOpen(offset)
    },
    pickLink = {
        word.handOver()
        pickLink()
    },
    blocksPanel = { open ->
        word.handOver()
        blocksPanel(open)
    },
    blockType = { type ->
        word.handOver()
        blockType(type)
    },
    openLink = {
        word.handOver()
        openLink(it)
    },
    removeLink = {
        word.handOver()
        removeLink()
    },
    checklist = {
        word.handOver()
        checklist()
    },
    tick = {
        word.handOver()
        tick(it)
    },
    code = code.after(word)
)

private fun CodeCallbacks.after(word: UnfinishedWord) = copy(
    insert = {
        word.handOver()
        insert(it)
    },
    diagram = diagram.copy(
        chooseTemplate = { id, template ->
            word.handOver()
            diagram.chooseTemplate(id, template)
        }
    ),
    bodyLine = { id, above ->
        word.handOver()
        bodyLine(id, above)
    },
    showOptions = {
        word.handOver()
        showOptions(it)
    },
    tick = { part, offset ->
        word.handOver()
        tick(part, offset)
    },
    formulaOpen = { part, offset ->
        word.handOver()
        formulaOpen(part, offset)
    }
)

/** While [focused], the field says here how to hand its unfinished word over. */
@Composable
internal fun HandOverUnfinished(word: UnfinishedWord, focused: Boolean, handOver: () -> Unit) {
    val owner = remember { Any() }
    SideEffect {
        if (focused) {
            word.owner = owner
            word.handOver = handOver
        }
    }
    DisposableEffect(word) { onDispose { if (word.owner === owner) word.handOver = {} } }
}
