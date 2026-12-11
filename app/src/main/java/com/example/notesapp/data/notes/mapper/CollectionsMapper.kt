package com.example.notesapp.data.notes.mapper

import com.example.notesapp.data.notes.remote.FULL_ACCESS_ROLE
import com.example.notesapp.data.notes.remote.NoteItemDto
import com.example.notesapp.domain.notes.model.CollectionItem
import com.example.notesapp.domain.notes.model.CollectionItemType
import com.example.notesapp.domain.notes.model.Collections
import com.example.notesapp.domain.notes.model.TreeItem
import java.time.Instant

// Builds the three collections from one item list that includes deleted items, so counts and lists always agree.
internal object CollectionsMapper {
    private class Entry(val item: CollectionItem, val dto: NoteItemDto, val updatedAt: Instant)

    fun toCollections(items: List<NoteItemDto>): Collections {
        val entries = items.mapNotNull(::toEntry)
            .distinctBy { it.item.id }
            .sortedWith(compareByDescending<Entry> { it.updatedAt }.thenBy { it.item.id })
        val (archived, active) = entries.partition { it.dto.deletedAt != null }
        val (shared, owned) = active.partition { it.dto.isShared == true }
        return Collections(
            allNotes = active.filter { it.item.type == CollectionItemType.NOTE }.map { it.item },
            favorites = active.filter { it.dto.isFavorite == true }.map { it.item },
            archive = archived.map { it.item },
            tree = toTree(owned),
            shared = toTree(shared)
        )
    }

    // The active items of one set (owned, or shared with the account) in the stored sibling order. An item whose parent
    // is not in the set stays reachable at the top level.
    private fun toTree(entries: List<Entry>): List<TreeItem> {
        val ids = entries.map { it.item.id }.toSet()
        return entries.map {
            val parent = it.dto.parentId?.trim()?.takeIf { id -> id.isNotEmpty() && id in ids && id != it.item.id }
            TreeItem(
                id = it.item.id,
                type = it.item.type,
                name = it.item.name,
                parentId = parent,
                sortKey = it.dto.sortKey.orEmpty(),
                version = it.dto.version,
                isFavorite = it.dto.isFavorite == true,
                description = if (it.item.type == CollectionItemType.FOLDER) it.dto.content.orEmpty() else "",
                body = it.item.preview.orEmpty(),
                editable = it.dto.isShared != true || it.dto.accessRole == FULL_ACCESS_ROLE
            )
        }.sortedWith(compareBy<TreeItem> { it.sortKey }.thenBy { it.id })
    }

    // An item without a stable identifier or a known type is dropped.
    private fun toEntry(dto: NoteItemDto): Entry? {
        val id = dto.id?.trim().orEmpty()
        val type = when (dto.type) {
            "note" -> CollectionItemType.NOTE
            "folder" -> CollectionItemType.FOLDER
            else -> null
        }
        if (id.isEmpty() || type == null) return null
        val preview = if (type == CollectionItemType.NOTE) {
            HomePreviewContentMapper.toPreviewText(dto.content)?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        val updatedAt = dto.updatedAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.EPOCH
        val name = dto.name?.trim()?.takeIf { it.isNotEmpty() }
        return Entry(CollectionItem(id, type, name, preview), dto, updatedAt)
    }
}
