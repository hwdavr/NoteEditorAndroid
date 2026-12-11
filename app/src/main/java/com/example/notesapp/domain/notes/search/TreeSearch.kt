package com.example.notesapp.domain.notes.search

import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.TreeItem

// One visible row of a match tree. hasChildren is true when the search keeps something under the item.
data class TreeMatch(val item: TreeItem, val depth: Int, val hasChildren: Boolean, val expanded: Boolean)

// The id and the ids of its parent folders, closest first. A cycle of parents ends at the first repeat.
fun withAncestors(parents: Map<String, String?>, id: String): Set<String> {
    val ids = mutableSetOf<String>()
    var next: String? = id
    while (next != null && ids.add(next)) next = parents[next]
    return ids
}

// Selects the matches of one tree with their parent folders. Siblings keep the order of the list: nothing is ranked.
// Each item's text is folded on first use and kept, so one instance serves one loaded list.
class TreeSearch(private val items: List<TreeItem>) {
    private val parents = items.associate { it.id to it.parentId }
    private val foldedFields = mutableMapOf<String, List<String>>()

    // Every kept folder is open unless it is in collapsed.
    fun rows(query: SearchQuery, collapsed: Set<String>): List<TreeMatch> {
        val kept = mutableSetOf<String>()
        items.filter { query.matches(fields(it)) }.forEach { kept += withAncestors(parents, it.id) }
        val keptItems = items.filter { it.id in kept }
        val children = keptItems.groupBy { it.parentId }
        val visited = mutableSetOf<String>()
        val rows = mutableListOf<TreeMatch>()
        fun walk(item: TreeItem, depth: Int, shown: Boolean) {
            if (!visited.add(item.id)) return
            val below = children[item.id].orEmpty().filter { it.id !in visited }
            val expanded = below.isNotEmpty() && item.id !in collapsed
            if (shown) rows.add(TreeMatch(item, depth, below.isNotEmpty(), expanded))
            below.forEach { walk(it, depth + 1, shown && expanded) }
        }
        children[null].orEmpty().forEach { walk(it, 0, true) }
        // Items in a cycle of parents hang under no top-level item; the first of them stands in for one.
        keptItems.forEach { walk(it, 0, true) }
        return rows
    }

    // A note matches on its title and body, a folder on its name only. Untitled labels are not searched.
    private fun fields(item: TreeItem): List<String> = foldedFields.getOrPut(item.id) {
        val texts = if (item.type == CollectionItemType.NOTE) listOf(item.name, item.body) else listOf(item.name)
        texts.map { SearchQuery.fold(it.orEmpty()) }
    }
}
