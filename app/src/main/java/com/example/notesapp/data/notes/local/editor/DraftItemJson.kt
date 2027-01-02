package com.example.notesapp.data.notes.local.editor

import com.example.notesapp.domain.notes.editor.bookmark.BookmarkDetails
import com.example.notesapp.domain.notes.editor.bookmark.bookmarkAddress
import com.example.notesapp.domain.notes.editor.richtext.BlockType
import com.example.notesapp.domain.notes.editor.richtext.CodeRange
import com.example.notesapp.domain.notes.editor.richtext.LineBlock
import com.example.notesapp.domain.notes.editor.richtext.StyledText
import com.example.notesapp.domain.notes.editor.richtext.normalizeCodes
import org.json.JSONObject

// Line types of a draft record: [{"start":int,"checked":bool,"type":name,"open":bool}]. A to-do has no type and an open
// line no "open", as drafts written before other types. Invalid metadata fails closed, as for links, so a type or a tick
// is never silently lost.
internal object DraftItemJson {
    fun put(owner: JSONObject, key: String, blocks: List<LineBlock>) {
        owner.putEach(key, blocks, ::json)
    }

    fun read(owner: JSONObject, key: String, text: String): List<LineBlock> {
        val blocks = owner.readEach(key) { value ->
            val start = value.get("start")
            require(start is Int)
            read(value, start)
        }
        val body = StyledText.of(text, emptyList(), blocks = blocks)
        require(body.blocks.size == blocks.size)
        return body.blocks
    }

    fun json(block: LineBlock): JSONObject {
        val value = JSONObject().put("start", block.start).put("checked", block.checked)
        if (block.type != BlockType.TODO) value.put("type", block.type.storedName)
        if (!block.open) value.put("open", false)
        return value
    }

    fun read(value: JSONObject, start: Int): LineBlock {
        val checked = value.get("checked")
        val name = if (value.has("type")) value.getString("type") else BlockType.TODO.storedName
        val type = requireNotNull(BlockType.fromStoredName(name))
        val open = if (value.has("open")) value.get("open") else true
        require(checked is Boolean && open is Boolean)
        return LineBlock(start, checked, type, open)
    }
}

// Source blocks of a draft record. "bodyCodes": [{"id":string,"start":int,"end":int,"language":string}], language left
// out when the stored block had none. "bodyMermaids": the same without a language; a draft from before diagrams has
// none. "bodyBookmarks": the same with "title" and, when stored, "description"; the range's text is the address. Invalid
// ranges fail closed, as for links, so a block is never silently turned into text.
internal object DraftCodeJson {
    private const val CODES = "bodyCodes"
    private const val DIAGRAMS = "bodyMermaids"
    private const val BOOKMARKS = "bodyBookmarks"

    fun put(owner: JSONObject, codes: List<CodeRange>) {
        val json: (CodeRange) -> JSONObject = {
            JSONObject().put("id", it.id).put("start", it.start).put("end", it.end).put("language", it.language)
        }
        owner.putEach(CODES, codes.filter { it.isCode }, json)
        owner.putEach(DIAGRAMS, codes.filter { it.diagram }, json)
        owner.putEach(BOOKMARKS, codes.filter { it.bookmark != null }) { range ->
            json(range).put("title", range.bookmark?.title).put("description", range.bookmark?.description)
        }
    }

    fun read(owner: JSONObject, text: String): List<CodeRange> {
        val stored = owner.readEach(CODES, ::code) + owner.readEach(DIAGRAMS) { value ->
            require(!value.has("language"))
            code(value).copy(diagram = true)
        } + owner.readEach(BOOKMARKS) { value ->
            require(!value.has("language"))
            code(value).copy(bookmark = details(value))
        }
        return normalizeCodes(text, stored).also { ranges ->
            require(ranges.size == stored.size)
            ranges.filter { it.bookmark != null }.forEach {
                val address = text.substring(it.start, it.end)
                require(bookmarkAddress(address) == address)
            }
        }
    }

    fun details(value: JSONObject): BookmarkDetails {
        val title = value.get("title")
        val description = if (value.has("description")) value.get("description") else null
        require(title is String && (description == null || description is String))
        return BookmarkDetails(title, description as String?)
    }

    private fun code(value: JSONObject): CodeRange {
        val id = value.get("id")
        val start = value.get("start")
        val end = value.get("end")
        val language = if (value.has("language")) value.getString("language") else null
        require(id is String && id.isNotBlank() && start is Int && end is Int)
        return CodeRange(id, start, end, language)
    }
}
