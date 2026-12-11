package com.example.notesapp

import com.example.notesapp.domain.notes.search.SearchQuery
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryTest {
    // home-tab#AC-041
    @Test
    fun everyWordMatchesInAnyOrderAndAsPartOfALongerWord() {
        // Arrange
        val fields = listOf(SearchQuery.fold("Groceries plan"), SearchQuery.fold("Milk, eggs"))
        val query = SearchQuery("eggs gro")

        // Act
        val matches = query.matches(fields)

        // Assert
        assertTrue(matches)
    }

    @Test
    fun aNoteWithOneMissingWordDoesNotMatch() {
        // Arrange
        val fields = listOf(SearchQuery.fold("Groceries plan"), SearchQuery.fold("Milk, eggs"))
        val query = SearchQuery("eggs hammer")

        // Act
        val matches = query.matches(fields)

        // Assert
        assertFalse(matches)
    }

    // home-tab#AC-042
    @Test
    fun caseAndAccentsAreIgnoredOnBothSides() {
        // Arrange
        val accentedNote = listOf(SearchQuery.fold("Café"))
        val plainNote = listOf(SearchQuery.fold("cafe"))

        // Act
        val findsAccented = SearchQuery("cafe").matches(accentedNote)
        val findsPlain = SearchQuery("CAFÉ").matches(plainNote)

        // Assert
        assertTrue(findsAccented)
        assertTrue(findsPlain)
    }
}
