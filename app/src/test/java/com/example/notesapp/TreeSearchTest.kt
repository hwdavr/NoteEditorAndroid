package com.example.notesapp

import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.TreeItem
import com.example.notesapp.domain.notes.search.SearchQuery
import com.example.notesapp.domain.notes.search.TreeSearch
import org.junit.Assert.assertEquals
import org.junit.Test

// Folders match rules on the shipping TreeSearch: a note matches on its title and body, a folder on its name only.
class TreeSearchTest {
    private fun folder(id: String, name: String?, parent: String? = null, key: String = "a0") =
        TreeItem(id, CollectionItemType.FOLDER, name, parent, key)

    private fun note(id: String, name: String?, parent: String? = null, key: String = "a0", body: String = "") =
        TreeItem(id, CollectionItemType.NOTE, name, parent, key, body = body)

    private fun ids(items: List<TreeItem>, query: String): List<String> =
        TreeSearch(items).rows(SearchQuery(query), emptySet()).map { it.item.id }

    // folders-tab#AC-056
    @Test
    fun everyWordMustAppearInAFieldInAnyOrderAndAsPartOfALongerWord() {
        // Arrange
        val items = listOf(note("trip", "Trip plan", body = "Passport and charger"))

        // Act
        val reordered = ids(items, "charger trip")
        val partial = ids(items, "charg tr")
        val oneMissing = ids(items, "charger hotel")

        // Assert
        assertEquals(listOf("trip"), reordered)
        assertEquals(listOf("trip"), partial)
        assertEquals(emptyList<String>(), oneMissing)
    }

    // folders-tab#AC-056
    @Test
    fun aFolderMatchesOnlyWhenEveryWordIsInItsName() {
        // Arrange
        val items = listOf(folder("travel", "Travel Plans"), folder("ideas", "Ideas"))

        // Act
        val inName = ids(items, "plans travel")
        val notInName = ids(items, "travel hotel")

        // Assert
        assertEquals(listOf("travel"), inName)
        assertEquals(emptyList<String>(), notInName)
    }

    // folders-tab#AC-057
    @Test
    fun caseAndAccentsAreIgnoredOnBothSides() {
        // Arrange
        val items = listOf(folder("cafe", "Café"), note("resume", "Résumé", body = "Cafe notes"))

        // Act
        val fromPlain = ids(items, "cafe")
        val fromAccented = ids(items, "CAFÉ")
        val fromAccentedNote = ids(items, "resume")

        // Assert
        assertEquals(listOf("cafe", "resume"), fromPlain)
        assertEquals(listOf("cafe", "resume"), fromAccented)
        assertEquals(listOf("resume"), fromAccentedNote)
    }

    // folders-tab#AC-058
    @Test
    fun siblingsKeepTheListOrderAndNothingIsRanked() {
        // Arrange: the list is not alphabetical, and the second item matches the query more often.
        val items = listOf(
            folder("work", "Work"),
            note("zeta", "Plan plan plan", parent = "work", key = "a0"),
            note("alpha", "Plan", parent = "work", key = "a1")
        )

        // Act
        val rows = TreeSearch(items).rows(SearchQuery("plan"), emptySet())

        // Assert
        assertEquals(listOf("work", "zeta", "alpha"), rows.map { it.item.id })
        assertEquals(listOf(0, 1, 1), rows.map { it.depth })
    }

    // Supplemental: a matching folder keeps its ancestors open unless the user closed them in the results.
    @Test
    fun ancestorsOfAMatchAreKeptAndOpenUnlessCollapsed() {
        // Arrange
        val items =
            listOf(
                folder("work", "Work"),
                folder("projects", "Projects", "work"),
                note("roadmap", "Roadmap", "projects", body = "plan")
            )
        val search = TreeSearch(items)

        // Act
        val open = search.rows(SearchQuery("plan"), emptySet())
        val closed = search.rows(SearchQuery("plan"), setOf("projects"))

        // Assert
        assertEquals(listOf("work", "projects", "roadmap"), open.map { it.item.id })
        assertEquals(listOf(true, true, false), open.map { it.expanded })
        assertEquals(listOf("work", "projects"), closed.map { it.item.id })
        assertEquals(listOf(false), closed.drop(1).map { it.expanded })
    }
}
