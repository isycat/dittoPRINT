package com.isycat.dittoprint.read

import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Point
import kotlin.math.hypot

/** The gaps of a drawing: how many lines end near another end without meeting it, the widest such gap, and where each is. */
data class Gaps(val lines: Int, val widest: Length, val places: List<Point> = emptyList())

/** One end of an open line: the line's place in the drawing and whether it is its last point. */
private data class End(val line: Int, val last: Boolean, val at: Point)

/** Ends nearer than this, in millimetres, already meet. */
private const val MEETS = 1e-6

/** The ends of the open lines [among], in sets that lie within [limit] of each other and do not all meet. */
private fun Drawing.loose(among: Set<Int>, limit: Length): List<List<End>> {
    val ends = among.sorted().filter { it in lines.indices }.flatMap { index ->
        val line = lines[index]
        if (line.closed || line.points.size < 2) emptyList() else listOf(End(index, false, line.points.first()), End(index, true, line.points.last()))
    }
    val set = IntArray(ends.size) { it }
    fun root(index: Int): Int {
        var at = index
        while (set[at] != at) at = set[at]
        return at
    }
    fun apart(a: End, b: End) = hypot((a.at.x - b.at.x).mm, (a.at.y - b.at.y).mm)
    for (a in ends.indices) for (b in a + 1 until ends.size) if (apart(ends[a], ends[b]) <= limit.mm) set[root(a)] = root(b)
    return ends.indices.groupBy(::root).values.map { group -> group.map { ends[it] } }
        .filter { group -> group.size > 1 && group.any { a -> group.any { b -> apart(a, b) > MEETS } } }
}

private fun middle(ends: List<End>) = Point(Length(ends.sumOf { it.at.x.mm } / ends.size), Length(ends.sumOf { it.at.y.mm } / ends.size))

/** The gaps between the open lines [among] that are no wider than [limit]. */
fun Drawing.gaps(among: Set<Int>, limit: Length = Length(0.5)): Gaps {
    val loose = loose(among, limit)
    val widest = loose.maxOfOrNull { group -> group.maxOf { a -> group.maxOf { b -> hypot((a.at.x - b.at.x).mm, (a.at.y - b.at.y).mm) } } } ?: 0.0
    return Gaps(loose.flatten().map { it.line }.distinct().size, Length(widest), loose.map(::middle))
}

/** The drawing with those gaps closed: the ends that nearly meet are moved to the middle between them. Every line keeps its place. */
fun Drawing.joined(among: Set<Int>, limit: Length = Length(0.5)): Drawing {
    val moved = HashMap<Pair<Int, Boolean>, Point>()
    for (group in loose(among, limit)) {
        val middle = middle(group)
        for (end in group) moved[end.line to end.last] = middle
    }
    if (moved.isEmpty()) return this
    return Drawing(
        lines.mapIndexed { index, line ->
            val first = moved[index to false]
            val last = moved[index to true]
            if (first == null && last == null) line
            else line.copy(points = line.points.mapIndexed { at, point -> if (at == 0 && first != null) first else if (at == line.points.lastIndex && last != null) last else point })
        },
        size, units,
    )
}

/** Roles kept under a name, to give the lines of a later drawing: each by its layer's name or its colour, as [Importing] keys them. */
data class SavedRoles(val name: String, val uses: Map<String, LineUse>) {
    companion object {
        /** The sets [text] holds: one a line, its name and then each key and use, with tabs between. Lines that do not read are left out. */
        fun read(text: String): List<SavedRoles> = text.lines().mapNotNull { line ->
            val parts = line.split('\t')
            val name = parts.first().trim()
            val uses = parts.drop(1).mapNotNull { part ->
                val use = LineUse.entries.firstOrNull { it.name == part.substringAfterLast('=') } ?: return@mapNotNull null
                part.substringBeforeLast('=').takeIf { it.isNotEmpty() }?.let { it to use }
            }.toMap()
            if (name.isEmpty() || uses.isEmpty()) null else SavedRoles(name, uses)
        }

        fun write(sets: List<SavedRoles>): String = sets.joinToString("\n") { set ->
            (listOf(clean(set.name)) + set.uses.map { (key, use) -> "${clean(key)}=${use.name}" }).joinToString("\t")
        }

        private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

        /** [sets] with [added] in place of the set of its name, or after the others. */
        fun with(sets: List<SavedRoles>, added: SavedRoles): List<SavedRoles> = sets.filterNot { it.name == added.name } + added
    }
}
