package com.example.notesapp.domain.notes.editor.bookmark

private const val MAX_ADDRESS_LENGTH = 2_048
private const val MAX_PORT = 65_535
private val SCHEMES = listOf("http://", "https://")
private val PATH_STARTS = charArrayOf('/', '?', '#')
private const val HOST_PUNCTUATION = "-._"

/**
 * The address a bookmark may save, open and hold, or null. The one rule for all three, applied to the trimmed text
 * itself so that the app and a browser cannot disagree about the host (web-bookmarks#AC-001, AC-002, AC-028).
 */
fun bookmarkAddress(input: String): String? {
    val address = input.trim()
    val scheme = SCHEMES.firstOrNull { address.startsWith(it, ignoreCase = true) }
    if (scheme == null || address.length > MAX_ADDRESS_LENGTH || address.any(::isForbidden)) return null
    val authority = address.substring(scheme.length).let { rest ->
        val end = rest.indexOfAny(PATH_STARTS)
        if (end < 0) rest else rest.substring(0, end)
    }
    return address.takeIf { hostOf(authority) != null }
}

/** The host of an address that passes [bookmarkAddress], as written. */
fun bookmarkHost(address: String): String = hostOf(address.substringAfter("://").split(*PATH_STARTS).first()).orEmpty()

private fun isForbidden(char: Char): Boolean = char == '\\' || char.isWhitespace() || Character.isSpaceChar(char) ||
    Character.isISOControl(char) || Character.getType(char) == Character.FORMAT.toInt()

// The host of "host", "host:port" or "[ipv6]:port"; null for userinfo, a bad host or a bad port.
private fun hostOf(authority: String): String? {
    if ('@' in authority) return null
    val bracketed = authority.startsWith("[")
    val hostEnd = if (bracketed) authority.indexOf(']') + 1 else authority.indexOf(':')
    val host = if (hostEnd > 0) authority.substring(0, hostEnd) else authority.takeUnless { bracketed }.orEmpty()
    val rest = authority.substring(host.length)
    val portValid = rest.isEmpty() || rest.startsWith(":") && isPort(rest.substring(1))
    val hostValid = if (bracketed) isIpv6(host.removeSurrounding("[", "]")) else isName(host)
    return host.takeIf { hostValid && portValid }
}

private fun isPort(port: String): Boolean =
    port.isNotEmpty() && port.length <= 5 && port.all { it in '0'..'9' } && port.toInt() in 1..MAX_PORT

private fun isIpv6(literal: String): Boolean =
    literal.count { it == ':' } >= 2 && literal.all { it in "0123456789abcdefABCDEF:." }

// Labels of letters, digits, combining marks, hyphen and underscore; one trailing dot is allowed.
private fun isName(host: String): Boolean = host.removeSuffix(".").split('.').all { label ->
    label.isNotEmpty() && label.all {
        it.isLetterOrDigit() || it in HOST_PUNCTUATION || it.category in LABEL_MARKS || it.isSurrogate()
    }
}

private val LABEL_MARKS = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK)
