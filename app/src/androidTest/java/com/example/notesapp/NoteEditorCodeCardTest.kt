package com.example.notesapp

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.notesapp.domain.notes.editor.highlight.CodeLanguage
import com.example.notesapp.ui.editor.screen.CodeCard
import com.example.notesapp.ui.editor.screen.CodeCardHeader
import com.example.notesapp.ui.editor.screen.CodeInput
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

// The card at twice the text size on a narrow screen.
class NoteEditorCodeCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    // code-blocks#AC-013
    @Test
    fun largeTextKeepsTheHeaderTheCodeAndItsNumbersInReach() {
        var opened = false
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                Box(Modifier.width(280.dp)) {
                    CodeCard(
                        "val a = 1\nval b = 2",
                        CodeCardHeader(CodeLanguage.PLAINTEXT, copied = true, onOptions = { opened = true })
                    ) {
                        CodeInput(TextFieldValue("val a = 1\nval b = 2"), {}, editable = true)
                    }
                }
            }
        }

        val card = compose.onNodeWithTag("code_block").fetchSemanticsNode().boundsInRoot
        for (tag in listOf("code_language", "code_copied", "code_more", "code_line_numbers")) {
            val node = compose.onNodeWithTag(tag, useUnmergedTree = true)
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("$tag is cut off", bounds.left >= card.left && bounds.right <= card.right)
        }
        compose.onNodeWithTag("code_more").performClick()
        assertTrue(opened)
    }
}
