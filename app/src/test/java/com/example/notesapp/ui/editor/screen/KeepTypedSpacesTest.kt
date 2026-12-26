package com.example.notesapp.ui.editor.screen

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

// code-blocks#AC-006
class KeepTypedSpacesTest {
    private fun at(text: String, cursor: Int = text.length) = TextFieldValue(text, TextRange(cursor))

    @Test
    fun aSpaceTurnedIntoAPeriodIsPutBackAsTwoSpaces() {
        assertEquals(at("a  "), keepTypedSpaces(at("a "), at("a. ")))
        assertEquals(at("a  b", 3), keepTypedSpaces(at("a b", 2), at("a. b", 3)))
    }

    @Test
    fun aPeriodTheUserTypesStays() {
        assertEquals(at("a ."), keepTypedSpaces(at("a "), at("a .")))
        assertEquals(at("a."), keepTypedSpaces(at("a"), at("a.")))
        assertEquals(at("a."), keepTypedSpaces(at("a "), at("a.")))
    }

    @Test
    fun aPeriodPastedOrPlacedElsewhereStays() {
        assertEquals(at("a . "), keepTypedSpaces(at("a "), at("a . ")))
        assertEquals(at("x. "), keepTypedSpaces(at("x"), at("x. ")))
        val selected = TextFieldValue("a b", TextRange(0, 2))
        assertEquals(at("a. b", 3), keepTypedSpaces(selected, at("a. b", 3)))
    }
}
