package com.example.notesapp

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput

private const val WAIT_MILLIS = 20_000L

// The steps the bookmark journeys share, each through the shipped controls.

@OptIn(ExperimentalTestApi::class)
internal fun ComposeContentTestRule.openGroceries() {
    waitUntilAtLeastOneExists(hasTestTag("notes_title_card"), WAIT_MILLIS)
    onNodeWithText("Groceries").performClick()
    waitUntilAtLeastOneExists(hasTestTag("editor_body"), WAIT_MILLIS)
    waitUntil(WAIT_MILLIS) {
        onAllNodes(hasTestTag("editor_body")).fetchSemanticsNodes().first()
            .config[SemanticsProperties.EditableText].text.isNotEmpty()
    }
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeContentTestRule.openAddressSheet() {
    onNodeWithTag("editor_tool_add").performClick()
    waitUntilAtLeastOneExists(hasTestTag("basic_blocks_panel"), WAIT_MILLIS)
    onNodeWithTag("basic_blocks_panel").performScrollToNode(hasTestTag("editor_block_web_bookmark"))
    onNodeWithTag("editor_block_web_bookmark").performClick()
    waitUntilAtLeastOneExists(hasTestTag("bookmark_address"), WAIT_MILLIS)
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeContentTestRule.addBookmark(address: String) {
    openAddressSheet()
    onNodeWithTag("bookmark_address").performTextInput(address)
    onNodeWithTag("bookmark_save").performClick()
    waitUntilAtLeastOneExists(hasTestTag("bookmark_block"), WAIT_MILLIS)
}
