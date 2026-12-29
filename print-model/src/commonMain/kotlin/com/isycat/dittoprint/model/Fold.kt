package com.isycat.dittoprint.model

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** Which way a panel folds, seen from the printed side. */
@Serializable
enum class FoldWay(val label: String) { AWAY("Away"), TOWARDS("Towards") }

/** A point of a folded pattern: x to the right, y up, z towards whoever looks at the printed side of the flat sheet. */
data class Xyz(val x: Double, val y: Double, val z: Double) {
    operator fun plus(other: Xyz) = Xyz(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Xyz) = Xyz(x - other.x, y - other.y, z - other.z)
    operator fun times(by: Double) = Xyz(x * by, y * by, z * by)
    infix fun dot(other: Xyz) = x * other.x + y * other.y + z * other.z
    infix fun cross(other: Xyz) = Xyz(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x)
    val length: Double get() = sqrt(this dot this)
    val unit: Xyz get() = length.let { if (it == 0.0) this else this * (1 / it) }
}

/** A turn and a move that keep every distance: where a panel is once the folds before it are made. */
class Placing(internal val m: DoubleArray, internal val t: Xyz) {
    fun at(point: Xyz) = Xyz(
        m[0] * point.x + m[1] * point.y + m[2] * point.z + t.x,
        m[3] * point.x + m[4] * point.y + m[5] * point.z + t.y,
        m[6] * point.x + m[7] * point.y + m[8] * point.z + t.z,
    )

    /** This placing made after [first]. */
    fun after(first: Placing): Placing {
        val out = DoubleArray(9)
        for (row in 0 until 3) for (column in 0 until 3) out[row * 3 + column] = (0 until 3).sumOf { m[row * 3 + it] * first.m[it * 3 + column] }
        return Placing(out, at(first.t))
    }

    companion object {
        val NONE = Placing(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0), Xyz(0.0, 0.0, 0.0))

        /** A turn by [degrees] about the line from [from] towards [to]. */
        fun about(from: Xyz, to: Xyz, degrees: Double): Placing {
            val d = (to - from).unit
            val angle = degrees * PI / 180
            val c = cos(angle)
            val s = sin(angle)
            val k = 1 - c
            val m = doubleArrayOf(
                c + d.x * d.x * k, d.x * d.y * k - d.z * s, d.x * d.z * k + d.y * s,
                d.y * d.x * k + d.z * s, c + d.y * d.y * k, d.y * d.z * k - d.x * s,
                d.z * d.x * k - d.y * s, d.z * d.y * k + d.x * s, c + d.z * d.z * k,
            )
            val turned = Placing(m, Xyz(0.0, 0.0, 0.0)).at(from)
            return Placing(m, from - turned)
        }
    }
}

/**
 * One flat piece of a pattern. It hangs on its [parent] along the [hinge], a part of one of the parent's edges, and
 * folds there to [angle] degrees. A piece without a parent stays where it is and the others fold round it.
 */
data class FoldPanel(
    val id: String,
    val name: String,
    /** Its corners on the page, in order round it. Curves are given as short straight pieces. */
    val corners: List<Point>,
    val parent: String? = null,
    val hinge: Pair<Point, Point>? = null,
    val angle: Double = 90.0,
    val way: FoldWay = FoldWay.AWAY,
    /** The row it shows in where several are listed as one: "Dust flaps". */
    val row: String = name,
    /** The name of its fold in the fold order. Panels with the same name fold together. */
    val step: String = name,
    /** Whether glue goes on it. */
    val glue: Boolean = false,
    /** Whether it goes in behind the panel it comes to lie on, as a tuck flap or a glue flap does. Others come to lie over it. */
    val tucks: Boolean = false,
) {
    /** Whether [point] of the page lies in the panel. */
    fun holds(point: Point): Boolean {
        var inside = false
        for (index in corners.indices) {
            val a = corners[index]
            val b = corners[(index + 1) % corners.size]
            if ((a.y > point.y) != (b.y > point.y) && point.x.mm < (b.x.mm - a.x.mm) * (point.y.mm - a.y.mm) / (b.y.mm - a.y.mm) + a.x.mm) inside = !inside
        }
        return inside
    }

    val bounds: Rect
        get() {
            val left = corners.minOf { it.x }
            val top = corners.minOf { it.y }
            return Rect(left, top, corners.maxOf { it.x } - left, corners.maxOf { it.y } - top)
        }

    /** Its area in square millimetres. */
    val area: Double
        get() = abs(corners.indices.sumOf { corners[it].x.mm * corners[(it + 1) % corners.size].y.mm - corners[(it + 1) % corners.size].x.mm * corners[it].y.mm }) / 2
}

/** A line of a pattern: where it is cut or folded. */
data class PatternLine(val way: FoldWay?, val points: List<Point>, val closed: Boolean = false, val panel: String? = null) {
    val cut: Boolean get() = way == null
}

/** A panel as it stands in the folded pattern. */
class Face(
    val panel: FoldPanel,
    private val placing: Placing,
    /**
     * Its place among the faces that lie in one plane with it, up towards its printed side. Faces turned the other way
     * round count from the other side, with the sign changed.
     */
    val layer: Double = 0.0,
) {
    val corners: List<Xyz> = panel.corners.map { at(it) }

    /** The way its printed side looks, one long. */
    val normal: Xyz = placing.at(Xyz(0.0, 0.0, 1.0)) - placing.at(Xyz(0.0, 0.0, 0.0))

    /** Where a point of the page is on this face. */
    fun at(point: Point): Xyz = placing.at(flat(point))
}

private fun flat(point: Point) = Xyz(point.x.mm, -point.y.mm, 0.0)

/** One fold of the fold order: every panel that folds with it. */
data class FoldStep(val name: String, val panels: List<FoldPanel>) {
    val angle: Double get() = panels.first().angle
    val way: FoldWay get() = panels.first().way
}

/** A flat pattern of panels that folds into something: a box, a card, an envelope. */
class FoldPattern(
    val panels: List<FoldPanel>,
    /** Closed cuts inside panels, as the hole a box hangs by. */
    val holes: List<List<Point>> = emptyList(),
) {
    private val byId = panels.associateBy { it.id }

    val bounds: Rect get() = Rect.around(panels.map { it.bounds }) ?: Rect(Length.ZERO, Length.ZERO, Length.ZERO, Length.ZERO)

    fun panel(id: String): FoldPanel? = byId[id]

    fun movedBy(dx: Length, dy: Length): FoldPattern {
        fun moved(point: Point) = Point(point.x + dx, point.y + dy)
        return FoldPattern(panels.map { panel -> panel.copy(corners = panel.corners.map(::moved), hinge = panel.hinge?.let { moved(it.first) to moved(it.second) }) }, holes.map { it.map(::moved) })
    }

    /** The folds in the order they are made: the order the panels are given in. */
    val steps: List<FoldStep>
        get() = panels.filter { it.parent != null }.groupBy { it.step }.map { FoldStep(it.key, it.value) }

    /** The rows of the panel list: panels of one row as one. */
    val rows: List<Pair<String, List<FoldPanel>>> get() = panels.groupBy { it.row }.toList()

    /** The fold lines, one for each hinge. */
    fun folds(): List<PatternLine> = panels.mapNotNull { panel -> panel.hinge?.let { PatternLine(panel.way, listOf(it.first, it.second), panel = panel.id) } }

    /**
     * The cut lines: every edge of every panel that is not a hinge, each once, joined into the longest lines they make.
     * An edge two panels share without a hinge between them is one cut.
     */
    fun cuts(): List<PatternLine> {
        val hinges = panels.mapNotNull { it.hinge }
        val pieces = LinkedHashMap<Pair<Key, Key>, Pair<Point, Point>>()
        for (panel in panels) {
            val corners = panel.corners
            for (index in corners.indices) {
                val a = corners[index]
                val b = corners[(index + 1) % corners.size]
                for ((from, to) in without(a, b, hinges)) {
                    val (ka, kb) = key(from) to key(to)
                    if (ka == kb) continue
                    val name = if (ka < kb) ka to kb else kb to ka
                    if (name !in pieces) pieces[name] = from to to
                }
            }
        }
        return chained(pieces.values.toList()).map { (points, closed) -> PatternLine(null, points, closed) } + holes.map { PatternLine(null, it, closed = true) }
    }

    /** The glue areas: the outline of each panel that takes glue. */
    fun glue(): List<List<Point>> = panels.filter { it.glue }.map { it.corners }

    /**
     * The pattern folded [progress] of the way, from 0, flat, to 1, every fold made. The folds are made one after the
     * other in their order, so half way the first half of them is done.
     */
    fun folded(progress: Double, lying: Boolean = false): List<Face> {
        val order = steps
        val share = HashMap<String, Double>()
        order.forEachIndexed { index, step -> for (panel in step.panels) share[panel.id] = (progress.coerceIn(0.0, 1.0) * order.size - index).coerceIn(0.0, 1.0) }
        return foldedBy(lying) { share[it.id] ?: 0.0 }
    }

    /**
     * The pattern with each panel folded the share of its angle that [share] gives. [lying] puts the panels that do not
     * fold flat on the ground, printed side down, so a tray stands on its base; else they stand upright, facing whoever looks.
     */
    fun foldedBy(lying: Boolean = false, share: (FoldPanel) -> Double): List<Face> {
        val placed = HashMap<String, Placing>()
        val ground = if (lying) Placing(doubleArrayOf(-1.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, -1.0, 0.0), Xyz(0.0, 0.0, 0.0)) else Placing.NONE
        fun placing(panel: FoldPanel): Placing = placed.getOrPut(panel.id) {
            val parent = panel.parent?.let { byId[it] }
            val hinge = panel.hinge
            if (parent == null || hinge == null) return@getOrPut ground
            val from = flat(hinge.first)
            val to = flat(hinge.second)
            val middle = panel.corners.fold(Xyz(0.0, 0.0, 0.0)) { sum, corner -> sum + flat(corner) } * (1.0 / panel.corners.size)
            // Which way round the hinge takes the panel away from whoever looks at the printed side.
            val away = if (((to - from) cross (middle - from)).z > 0) -1.0 else 1.0
            val angle = minOf(panel.angle, FLATTEST) * share(panel).coerceIn(0.0, 1.0)
            placing(parent).after(Placing.about(from, to, angle * away * if (panel.way == FoldWay.AWAY) 1.0 else -1.0))
        }
        val turns = HashMap<String, Int>()
        for (panel in steps.flatMap { it.panels }) turns[panel.id] = turns.size + 1
        return panels.map { Face(it, placing(it), layer(it, turns[it.id] ?: 0)) }
    }

    /**
     * Where [panel], the one folded as number [turn], lies among the panels in its plane. A later fold lies over
     * an earlier one, on the side away from what is folded round. A panel that tucks lies inside all of them, the
     * smaller the further in.
     */
    private fun layer(panel: FoldPanel, turn: Int): Double {
        val out = if (panel.way == FoldWay.AWAY) 1.0 else -1.0
        return when {
            turn == 0 -> 0.0
            panel.tucks -> -out / (1 + panel.area)
            else -> out * turn
        }
    }

    companion object {
        /** The furthest a panel folds over, in degrees. */
        const val FLATTEST = 180.0
        private const val NEAR = 1e-6

        private data class Key(val x: Long, val y: Long) : Comparable<Key> {
            override fun compareTo(other: Key) = if (x != other.x) x.compareTo(other.x) else y.compareTo(other.y)
        }

        private fun key(point: Point) = Key((point.x.mm * 1000).roundToLong(), (point.y.mm * 1000).roundToLong())

        /** The parts of the edge from [a] to [b] that no hinge of [hinges] lies on. */
        private fun without(a: Point, b: Point, hinges: List<Pair<Point, Point>>): List<Pair<Point, Point>> {
            val dx = b.x.mm - a.x.mm
            val dy = b.y.mm - a.y.mm
            val long = hypot(dx, dy)
            if (long < NEAR) return emptyList()
            fun along(point: Point): Double? {
                val px = point.x.mm - a.x.mm
                val py = point.y.mm - a.y.mm
                if (abs(px * dy - py * dx) / long > 1e-4) return null
                return (px * dx + py * dy) / (long * long)
            }
            val taken = hinges.mapNotNull { (from, to) ->
                val start = along(from) ?: return@mapNotNull null
                val end = along(to) ?: return@mapNotNull null
                val low = minOf(start, end).coerceAtLeast(0.0)
                val high = maxOf(start, end).coerceAtMost(1.0)
                if (high - low < NEAR) null else low to high
            }.sortedBy { it.first }
            val free = mutableListOf<Pair<Double, Double>>()
            var at = 0.0
            for ((low, high) in taken) {
                if (low - at > NEAR) free += at to low
                at = maxOf(at, high)
            }
            if (1.0 - at > NEAR) free += at to 1.0
            fun point(share: Double) = if (share == 0.0) a else if (share == 1.0) b else Point(Length(a.x.mm + dx * share), Length(a.y.mm + dy * share))
            return free.map { (low, high) -> point(low) to point(high) }
        }

        /** [pieces] joined end to end into lines; whether each comes back to its start. */
        private fun chained(pieces: List<Pair<Point, Point>>): List<Pair<List<Point>, Boolean>> {
            val at = HashMap<Key, MutableList<Int>>()
            pieces.forEachIndexed { index, (a, b) ->
                at.getOrPut(key(a)) { mutableListOf() } += index
                at.getOrPut(key(b)) { mutableListOf() } += index
            }
            val used = BooleanArray(pieces.size)
            fun next(from: Point): Point? {
                // A line goes on only where exactly one other piece meets it: at a branch it ends.
                val open = at[key(from)].orEmpty().filter { !used[it] }
                if (open.size != 1 || at[key(from)]!!.size != 2) return null
                val (a, b) = pieces[open[0]]
                used[open[0]] = true
                return if (key(a) == key(from)) b else a
            }
            val lines = mutableListOf<Pair<List<Point>, Boolean>>()
            // Lines that end somewhere start at an end, so they are not broken in the middle.
            val starts = pieces.indices.sortedBy { index -> if (at[key(pieces[index].first)]!!.size == 2 && at[key(pieces[index].second)]!!.size == 2) 1 else 0 }
            for (index in starts) {
                if (used[index]) continue
                used[index] = true
                val (a, b) = pieces[index]
                val forward = mutableListOf(a, b)
                while (true) forward += next(forward.last()) ?: break
                val closed = forward.size > 3 && key(forward.first()) == key(forward.last())
                if (closed) {
                    lines += forward.dropLast(1) to true
                    continue
                }
                val back = mutableListOf<Point>()
                while (true) back += next(back.lastOrNull() ?: a) ?: break
                lines += (back.asReversed() + forward) to false
            }
            return lines
        }
    }
}
