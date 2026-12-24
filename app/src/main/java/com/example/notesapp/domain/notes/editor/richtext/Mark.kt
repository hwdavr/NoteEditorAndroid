package com.example.notesapp.domain.notes.editor.richtext

// The five inline marks, in the canonical order used wherever marks are listed or stored.
enum class Mark(val storedName: String) {
    BOLD("bold"),
    ITALIC("italic"),
    UNDERLINE("underline"),
    STRIKETHROUGH("strikethrough"),
    CODE("code");

    companion object {
        // Names are case sensitive; anything else is not a mark this editor can represent.
        fun fromStoredName(name: String): Mark? = entries.firstOrNull { it.storedName == name }
    }
}

// A set of marks held as one bit per mark, so equality, merging and iteration order are always canonical.
@JvmInline
value class MarkSet private constructor(private val bits: Int) {
    val isEmpty: Boolean get() = bits == 0

    operator fun contains(mark: Mark): Boolean = bits and (1 shl mark.ordinal) != 0

    operator fun plus(mark: Mark): MarkSet = MarkSet(bits or (1 shl mark.ordinal))

    operator fun minus(mark: Mark): MarkSet = MarkSet(bits and (1 shl mark.ordinal).inv())

    infix fun intersect(other: MarkSet): MarkSet = MarkSet(bits and other.bits)

    // The marks in canonical order.
    fun toList(): List<Mark> = Mark.entries.filter { it in this }

    override fun toString(): String = toList().joinToString(",", "MarkSet(", ")") { it.storedName }

    companion object {
        val EMPTY = MarkSet(0)

        fun of(marks: Iterable<Mark>): MarkSet = marks.fold(EMPTY) { set, mark -> set + mark }

        fun of(vararg marks: Mark): MarkSet = of(marks.asList())
    }
}

// A half-open range of UTF-16 code units that carries marks.
data class MarkSpan(val start: Int, val end: Int, val marks: MarkSet) {
    init {
        require(start in 0 until end) { "A span must cover at least one unit" }
        require(!marks.isEmpty) { "A span must carry a mark" }
    }

    override fun toString(): String = "MarkSpan($start..$end, $marks)"
}

/** A half-open range of UTF-16 units whose text links to another note. */
data class LinkSpan(val start: Int, val end: Int, val targetId: String) {
    init {
        require(start in 0 until end) { "A link must cover at least one unit" }
        require(targetId.isNotBlank()) { "A link must name a target" }
    }

    // Never prints the target.
    override fun toString(): String = "LinkSpan($start..$end)"
}

// A selection in UTF-16 units. start is where it began and end where it ended; either may be the lower one.
data class TextSelection(val start: Int, val end: Int) {
    val low: Int get() = minOf(start, end)
    val high: Int get() = maxOf(start, end)
    val isCollapsed: Boolean get() = start == end

    companion object {
        fun cursor(offset: Int) = TextSelection(offset, offset)
    }
}
