package com.example.notesapp.data.notes.page

private const val REPLACEMENT = 0xFFFD
private const val HEX = 16

private val REFERENCE = Regex("&(#[xX][0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")
private val NAMED = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00a0")

// The characters Unicode counts as white space.
private val SPACES = setOf(0x20, 0x85, 0xA0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000) +
    (0x09..0x0D) + (0x2000..0x200A)

// Marks that change the direction of the text around them.
private val DIRECTION_CONTROLS = setOf(0x061C, 0x200E, 0x200F) + (0x202A..0x202E) + (0x2066..0x2069)

private fun decodeReferences(text: String): String = REFERENCE.replace(text) { match ->
    val name = match.groupValues[1]
    if (name.startsWith("#")) character(name.drop(1)) else NAMED[name] ?: match.value
}

private fun character(number: String): String {
    val hex = number.startsWith("x", ignoreCase = true)
    val code = (if (hex) number.drop(1).toIntOrNull(HEX) else number.toIntOrNull()) ?: REPLACEMENT
    val usable = code != 0 && Character.isValidCodePoint(code) && code !in 0xD800..0xDFFF
    return String(Character.toChars(if (usable) code else REPLACEMENT))
}

/**
 * Text from a page as one line of plain text, at most [limit] code points; null when nothing is left. White space is
 * collapsed, and control and direction-override characters are removed.
 */
internal fun pageText(raw: String, limit: Int): String? {
    val clean = StringBuilder()
    var space = false
    var count = 0
    var index = 0
    val text = decodeReferences(raw)
    while (index < text.length && count < limit) {
        val code = text.codePointAt(index)
        index += Character.charCount(code)
        if (code in SPACES) {
            space = count > 0
        } else if (!Character.isISOControl(code) && code !in DIRECTION_CONTROLS) {
            if (space) {
                clean.append(' ')
                count++
                space = false
            }
            if (count < limit) {
                clean.appendCodePoint(code)
                count++
            }
        }
    }
    return clean.toString().trimEnd().ifEmpty { null }
}
