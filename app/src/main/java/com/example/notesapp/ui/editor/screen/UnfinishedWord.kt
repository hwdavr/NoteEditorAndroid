package com.example.notesapp.ui.editor.screen

// The body field keeps the word the keyboard has not finished to itself. The field says here how to hand it over, and
// every action that reads the text does that first.
internal class UnfinishedWord {
    var handOver: () -> Unit = {}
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
    }
)
