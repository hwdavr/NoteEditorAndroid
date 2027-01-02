package com.example.notesapp.data.notes.page

import com.example.notesapp.domain.notes.editor.bookmark.PageDetails

private const val TITLE_LIMIT = 300
private const val DESCRIPTION_LIMIT = 1_000
private const val COMMENT_OPEN = "<!--"
private const val COMMENT_CLOSE = "-->"

/** What the start of a page said; [ended] once the head is over and nothing more needs reading. */
internal data class PageHead(val details: PageDetails, val ended: Boolean)

/**
 * Reads the title and description from the head of an HTML document: the Open Graph values first, then the title
 * element and the description meta tag. Tags are only scanned, never run or rendered, and an unfinished one ends the
 * reading.
 */
internal fun readPageHead(html: String): PageHead = HeadScanner(html).read()

private class Tag(val name: String, val attributes: Map<String, String>, val end: Int)

private class HeadScanner(private val html: String) {
    private var openTitle: String? = null
    private var openDescription: String? = null
    private var title: String? = null
    private var description: String? = null
    private var ended = false
    private var position = 0

    fun read(): PageHead {
        while (!ended && position < html.length) {
            val start = html.indexOf('<', position)
            position = if (start < 0) html.length else markup(start)
        }
        return PageHead(PageDetails(openTitle ?: title, openDescription ?: description), ended)
    }

    // Reads what begins at this bracket and returns where to go on.
    private fun markup(start: Int): Int {
        val next = html.getOrNull(start + 1)
        return when {
            html.startsWith(COMMENT_OPEN, start) -> after(COMMENT_CLOSE, start + 2)
            next == '!' || next == '?' -> after(">", start + 1)
            next == '/' -> closingTag(start)
            next != null && next.isAsciiLetter() -> openingTag(start)
            else -> start + 1
        }
    }

    private fun after(closing: String, from: Int): Int {
        val found = html.indexOf(closing, from)
        return if (found < 0) html.length else found + closing.length
    }

    private fun closingTag(start: Int): Int {
        val name = html.substring(start + 2, nameEnd(start + 2))
        if (name.equals("head", ignoreCase = true)) ended = true
        return after(">", start + 2)
    }

    private fun openingTag(start: Int): Int {
        val tag = tag(start) ?: return html.length
        return when (tag.name) {
            "body" -> tag.end.also { ended = true }
            "meta" -> tag.end.also { meta(tag.attributes) }
            "title", "script", "style" -> rawText(tag)
            else -> tag.end
        }
    }

    // The content of these elements is text, whatever it looks like, up to their own closing tag.
    private fun rawText(tag: Tag): Int {
        val close = html.indexOf("</${tag.name}", tag.end, ignoreCase = true)
        if (close < 0) return html.length
        if (tag.name == "title") title = title ?: pageText(html.substring(tag.end, close), TITLE_LIMIT)
        return after(">", close)
    }

    private fun meta(attributes: Map<String, String>) {
        val content = attributes["content"] ?: return
        when {
            attributes["property"].equals("og:title", ignoreCase = true) ->
                openTitle = openTitle ?: pageText(content, TITLE_LIMIT)

            attributes["property"].equals("og:description", ignoreCase = true) ->
                openDescription = openDescription ?: pageText(content, DESCRIPTION_LIMIT)

            attributes["name"].equals("description", ignoreCase = true) ->
                description = description ?: pageText(content, DESCRIPTION_LIMIT)
        }
    }

    // A whole start tag, or null when the document stops inside it.
    private fun tag(start: Int): Tag? {
        var at = nameEnd(start + 1)
        val name = html.substring(start + 1, at).lowercase()
        val attributes = mutableMapOf<String, String>()
        while (true) {
            at = skip(at) { it.isWhitespace() || it == '/' }
            if (at >= html.length) return null
            if (html[at] == '>') return Tag(name, attributes, at + 1)
            // A stray "=" may start a name, so that the scan always moves on.
            val keyEnd = skip(at + 1) { !it.isWhitespace() && it != '=' && it != '/' && it != '>' }
            val key = html.substring(at, keyEnd).lowercase()
            at = skip(keyEnd) { it.isWhitespace() }
            var value = ""
            if (html.getOrNull(at) == '=') {
                at = skip(at + 1) { it.isWhitespace() }
                val quote = html.getOrNull(at)
                if (quote == '"' || quote == '\'') {
                    val close = html.indexOf(quote, at + 1)
                    if (close < 0) return null
                    value = html.substring(at + 1, close)
                    at = close + 1
                } else {
                    val end = skip(at) { !it.isWhitespace() && it != '>' }
                    value = html.substring(at, end)
                    at = end
                }
            }
            attributes.putIfAbsent(key, value)
        }
    }

    private fun nameEnd(from: Int): Int = skip(from) { !it.isWhitespace() && it != '/' && it != '>' && it != '<' }

    private fun skip(from: Int, matches: (Char) -> Boolean): Int {
        var at = from
        while (at < html.length && matches(html[at])) at++
        return at
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'
}
