package com.example.notesapp.domain.notes.editor.bookmark

/**
 * Where a page lookup may connect (web-bookmarks#AC-014, AC-016). A host is a [HostKind.NAME] whose every resolved
 * address must be public, a [HostKind.LITERAL] that must itself be public, or [HostKind.NEVER] looked up.
 */
enum class HostKind { NAME, LITERAL, NEVER }

private const val IPV4_BYTES = 4
private const val IPV6_BYTES = 16
private const val BYTE_MASK = 0xFF
private const val BYTE_BITS = 8
private const val DECIMAL_MAX = 255
private const val OCTET_DIGITS = 3
private const val GROUP_DIGITS = 4
private const val HEX = 16

private val LOCAL_SUFFIXES = listOf(
    "localhost", "local", "internal", "home.arpa", "lan", "home", "corp", "intranet", "private", "onion", "invalid",
    "alt"
)

private val NUMERIC_LABEL = Regex("\\d+|0[xX][0-9a-fA-F]*")

fun hostKind(host: String): HostKind {
    // Only an IPv6 literal holds a colon.
    if (host.startsWith("[") || ':' in host) return HostKind.LITERAL
    val name = host.removeSuffix(".").lowercase()
    return when {
        // A name ending in a number is read as an IPv4 address by some clients, in forms that hide the real one.
        NUMERIC_LABEL.matches(name.substringAfterLast('.')) ->
            if (ipv4(host) != null) HostKind.LITERAL else HostKind.NEVER

        '.' !in name || LOCAL_SUFFIXES.any { name == it || name.endsWith(".$it") } -> HostKind.NEVER

        else -> HostKind.NAME
    }
}

/** The bytes of an IPv4 or IPv6 address written out, without resolving anything; null for any other text. */
fun addressLiteral(text: String): ByteArray? {
    val bare = text.substringBefore('%')
    return if (':' in bare) ipv6(bare) else ipv4(text)
}

private fun ipv4(text: String): ByteArray? {
    val octets = text.split('.')
    val valid = octets.size == IPV4_BYTES && octets.all { octet ->
        octet.length in 1..OCTET_DIGITS && octet.all { it in '0'..'9' } &&
            (octet.length == 1 || octet[0] != '0') && octet.toInt() <= DECIMAL_MAX
    }
    return if (valid) ByteArray(IPV4_BYTES) { octets[it].toInt().toByte() } else null
}

private fun ipv6(text: String): ByteArray? {
    val halves = text.split("::")
    // With one "::" the zeros it stands for fill the gap; without it the groups must fill the address.
    val compressed = halves.size == 2
    val head = ipv6Groups(halves[0], endsAddress = !compressed)
    val tail = if (compressed) ipv6Groups(halves[1], endsAddress = true) else emptyList()
    if (halves.size > 2 || head == null || tail == null) return null
    val missing = IPV6_BYTES - head.size - tail.size
    val sized = if (compressed) missing >= 2 else missing == 0
    return if (sized) (head + List(missing) { 0.toByte() } + tail).toByteArray() else null
}

// The bytes of colon-separated groups; the last may be an IPv4 address when these groups end the address.
private fun ipv6Groups(text: String, endsAddress: Boolean): List<Byte>? {
    if (text.isEmpty()) return emptyList()
    val groups = text.split(':')
    val bytes = mutableListOf<Byte>()
    groups.forEachIndexed { index, group ->
        if (endsAddress && index == groups.lastIndex && '.' in group) {
            bytes += (ipv4(group) ?: return null).toList()
        } else {
            val value = group.takeIf { it.length in 1..GROUP_DIGITS }?.toIntOrNull(HEX)
            if (value == null || group.any { Character.digit(it, HEX) < 0 }) return null
            bytes += (value shr BYTE_BITS).toByte()
            bytes += (value and BYTE_MASK).toByte()
        }
    }
    return bytes
}

private class Block(val prefix: ByteArray, val bits: Int) {
    operator fun contains(address: ByteArray): Boolean = (0 until bits).all { bit ->
        val mask = 0x80 shr (bit % BYTE_BITS)
        address[bit / BYTE_BITS].toInt() and mask == prefix[bit / BYTE_BITS].toInt() and mask
    }
}

private fun block(text: String): Block =
    Block(checkNotNull(addressLiteral(text.substringBefore('/'))), text.substringAfter('/').toInt())

// The IANA special-purpose ranges that are not globally reachable, with multicast and the reserved space.
private val NON_PUBLIC_IPV4 = listOf(
    "0.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10", "127.0.0.0/8", "169.254.0.0/16", "172.16.0.0/12", "192.0.0.0/24",
    "192.0.2.0/24", "192.88.99.0/24", "192.168.0.0/16", "198.18.0.0/15", "198.51.100.0/24", "203.0.113.0/24",
    "224.0.0.0/4", "240.0.0.0/4"
).map(::block)

// IPv4 carried in IPv6, which is only as public as the IPv4 address.
private val CARRIED_IPV4 = listOf("::ffff:0:0/96", "64:ff9b::/96").map(::block)

// Only global unicast can be public; these parts of it are for protocols, examples and transition.
private val GLOBAL_UNICAST = block("2000::/3")
private val NON_PUBLIC_IPV6 = listOf("2001::/23", "2001:db8::/32", "2002::/16", "3fff::/20").map(::block)

/** True only for an address the registries leave globally reachable; anything not recognized is not. */
fun isPublicAddress(address: ByteArray): Boolean = when {
    address.size == IPV4_BYTES -> NON_PUBLIC_IPV4.none { address in it }

    address.size != IPV6_BYTES -> false

    CARRIED_IPV4.any { address in it } ->
        isPublicAddress(address.copyOfRange(IPV6_BYTES - IPV4_BYTES, IPV6_BYTES))

    else -> address in GLOBAL_UNICAST && NON_PUBLIC_IPV6.none { address in it }
}
