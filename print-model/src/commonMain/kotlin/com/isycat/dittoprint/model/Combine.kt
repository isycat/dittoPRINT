package com.isycat.dittoprint.model

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.round

/** What combining shapes gives: their one outline, or why there is none. */
sealed interface Combined {
    /** The outline round all the shapes, in page millimetres, counter-clockwise on the page's axes. */
    data class Joined(val points: List<Point>) : Combined

    /** Some of the shapes do not touch the others. */
    data object Apart : Combined

    /** The shapes enclose a gap. One outline cannot keep it. */
    data object Gap : Combined
}

/** The outline round closed shapes that overlap or touch along an edge. Curves are followed in straight pieces. */
object Combine {
    private class P(val x: Double, val y: Double)
    private class Edge(val a: P, val b: P, val of: Int)

    /** Two lengths nearer than this, in millimetres, are the same place. */
    private const val NEAR = 1e-6

    fun union(outlines: List<Outline>): Combined {
        val shapes = outlines.map { outline ->
            val points = clean(outline.flattened(24).map { P(it.x.mm, it.y.mm) })
            if (area(points) < 0) points.reversed() else points
        }.filter { it.size >= 3 }
        if (shapes.isEmpty()) return Combined.Apart
        val edges = shapes.flatMapIndexed { of, points -> points.indices.map { Edge(points[it], points[(it + 1) % points.size], of) } }
        // Every edge in the pieces between the places where another shape's edge meets it.
        val pieces = ArrayList<Edge>()
        for (edge in edges) {
            val cuts = mutableListOf(0.0, 1.0)
            for (other in edges) if (other.of != edge.of) cuts += meets(edge, other)
            val sorted = cuts.sorted()
            val length = hypot(edge.b.x - edge.a.x, edge.b.y - edge.a.y)
            var from = sorted.first()
            for (to in sorted.drop(1)) {
                if ((to - from) * length <= NEAR) continue
                pieces += Edge(along(edge, from), along(edge, to), edge.of)
                from = to
            }
        }
        // A piece is on the outline where no other shape covers it. Of two shapes' pieces on one line, one is kept.
        val kept = pieces.filter { piece ->
            val middle = P((piece.a.x + piece.b.x) / 2, (piece.a.y + piece.b.y) / 2)
            shapes.indices.all { other ->
                if (other == piece.of) return@all true
                val shared = sharedEdge(shapes[other], middle)
                when {
                    shared == null -> !inside(shapes[other], middle)
                    // Along the same way, both shapes lie on one side: the first shape's piece stands for both.
                    sameWay(piece, shared) -> piece.of < other
                    // Against each other, the line is between the two shapes and inside their union.
                    else -> false
                }
            }
        }
        if (kept.isEmpty()) return Combined.Apart
        val from = HashMap<Long, MutableList<Edge>>()
        for (piece in kept) from.getOrPut(key(piece.a)) { ArrayList() } += piece
        val loops = ArrayList<List<P>>()
        val used = HashSet<Edge>()
        for (first in kept) {
            if (first in used) continue
            val loop = ArrayList<P>()
            var at = first
            while (used.add(at)) {
                loop += at.a
                val next = from[key(at.b)]?.filter { it !in used || it === first } ?: break
                if (next.isEmpty()) break
                // Where lines cross at a point, the turn furthest to the left keeps each loop simple.
                val heading = atan2(at.b.y - at.a.y, at.b.x - at.a.x)
                at = next.maxBy { turn(heading, atan2(it.b.y - it.a.y, it.b.x - it.a.x)) }
            }
            if (loop.size >= 3) loops += loop
        }
        val outer = loops.filter { area(it) > NEAR }
        val holes = loops.filter { area(it) < -NEAR }
        return when {
            outer.size != 1 -> Combined.Apart
            holes.isNotEmpty() -> Combined.Gap
            else -> Combined.Joined(clean(outer.single()).map { Point(Length(it.x), Length(it.y)) })
        }
    }

    private fun key(p: P): Long = round(p.x * 1e4).toLong() * 100_000_007L + round(p.y * 1e4).toLong()

    /** How far the heading [to] turns left of [from], from just over minus a half turn to a half turn. */
    private fun turn(from: Double, to: Double): Double {
        var by = to - from
        while (by > kotlin.math.PI) by -= 2 * kotlin.math.PI
        while (by <= -kotlin.math.PI + 1e-9) by += 2 * kotlin.math.PI
        return by
    }

    private fun along(edge: Edge, t: Double) = when (t) {
        0.0 -> edge.a
        1.0 -> edge.b
        else -> P(edge.a.x + (edge.b.x - edge.a.x) * t, edge.a.y + (edge.b.y - edge.a.y) * t)
    }

    /** Twice the area inside [points], positive where they run counter-clockwise on the page's axes. */
    private fun area(points: List<P>): Double {
        var sum = 0.0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            sum += a.x * b.y - b.x * a.y
        }
        return sum
    }

    /** [points] without a point that repeats the one before it or lies on the straight line between its neighbours. */
    private fun clean(points: List<P>): List<P> {
        val apart = points.filterIndexed { index, p ->
            val before = points[(index + points.size - 1) % points.size]
            hypot(p.x - before.x, p.y - before.y) > NEAR
        }
        if (apart.size < 3) return apart
        return apart.filterIndexed { index, p ->
            val before = apart[(index + apart.size - 1) % apart.size]
            val after = apart[(index + 1) % apart.size]
            val cross = (p.x - before.x) * (after.y - p.y) - (p.y - before.y) * (after.x - p.x)
            val dot = (p.x - before.x) * (after.x - p.x) + (p.y - before.y) * (after.y - p.y)
            abs(cross) > NEAR || dot < 0
        }
    }

    private fun distance(p: P, a: P, b: P): Double {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val length = dx * dx + dy * dy
        val t = if (length == 0.0) 0.0 else (((p.x - a.x) * dx + (p.y - a.y) * dy) / length).coerceIn(0.0, 1.0)
        return hypot(p.x - (a.x + dx * t), p.y - (a.y + dy * t))
    }

    /** The edge of [shape] that [point] lies on, or null. */
    private fun sharedEdge(shape: List<P>, point: P): Edge? {
        for (i in shape.indices) {
            val a = shape[i]
            val b = shape[(i + 1) % shape.size]
            if (distance(point, a, b) <= NEAR * 10) return Edge(a, b, -1)
        }
        return null
    }

    private fun sameWay(a: Edge, b: Edge) = (a.b.x - a.a.x) * (b.b.x - b.a.x) + (a.b.y - a.a.y) * (b.b.y - b.a.y) > 0

    private fun inside(shape: List<P>, point: P): Boolean {
        var inside = false
        for (i in shape.indices) {
            val a = shape[i]
            val b = shape[(i + 1) % shape.size]
            if ((a.y > point.y) != (b.y > point.y) && point.x < a.x + (point.y - a.y) / (b.y - a.y) * (b.x - a.x)) inside = !inside
        }
        return inside
    }

    /** Where along [edge], from 0 to 1, [other] meets it: a crossing, an end that touches, or the ends of a shared stretch. */
    private fun meets(edge: Edge, other: Edge): List<Double> {
        val dx = edge.b.x - edge.a.x
        val dy = edge.b.y - edge.a.y
        val ex = other.b.x - other.a.x
        val ey = other.b.y - other.a.y
        val length = dx * dx + dy * dy
        if (length == 0.0) return emptyList()
        fun on(p: P): Double? {
            if (distance(p, edge.a, edge.b) > NEAR) return null
            return (((p.x - edge.a.x) * dx + (p.y - edge.a.y) * dy) / length).coerceIn(0.0, 1.0)
        }
        val ends = listOfNotNull(on(other.a), on(other.b))
        val cross = dx * ey - dy * ex
        if (abs(cross) < 1e-12) return ends
        val t = ((other.a.x - edge.a.x) * ey - (other.a.y - edge.a.y) * ex) / cross
        val u = ((other.a.x - edge.a.x) * dy - (other.a.y - edge.a.y) * dx) / cross
        return if (t in 0.0..1.0 && u in 0.0..1.0) ends + t else ends
    }
}

/** The closed shapes [things] as one path on [layer] with the look of the first of them, or why they make none. */
fun combined(things: List<PrintObject>, id: String, name: String): Pair<PathLine?, Combined> {
    val result = Combine.union(things.map { it.outline().copy(closed = true) })
    val points = (result as? Combined.Joined)?.points ?: return null to result
    val box = Rect.around(points.map { Rect(it.x, it.y, Length.ZERO, Length.ZERO) }) ?: return null to Combined.Apart
    val first = things.first()
    val fill = (first as? Shape)?.fill ?: (first as? PathLine)?.fill
    val stroke = (first as? Shape)?.stroke ?: (first as? PathLine)?.stroke ?: Stroke(Ink.BLACK, Length(0.25))
    fun share(value: Length, from: Length, size: Length) = if (size.mm == 0.0) 0.0 else (value - from).mm / size.mm
    return PathLine(id, name, first.layer, box, points = points.map { UnitPoint(share(it.x, box.x, box.width), share(it.y, box.y, box.height)) }, closed = true, stroke = stroke, fill = fill) to result
}

/** Whether [thing] has an inside that can be combined with another's. */
fun combines(thing: PrintObject): Boolean = thing is Shape || (thing is PathLine && thing.closed && thing.points.size >= 3)
