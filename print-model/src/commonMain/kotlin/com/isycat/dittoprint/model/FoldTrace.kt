package com.isycat.dittoprint.model

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot

/** A line of a drawing as a fold pattern takes it: a cut where [way] is null, else a fold that way to [angle] degrees. */
data class TraceLine(val points: List<Point>, val closed: Boolean = false, val way: FoldWay? = null, val angle: Double = 90.0)

/**
 * Finds the fold pattern in drawn lines: the pieces the cuts and folds bound become panels, the largest stays where it
 * is and the others hang on it across the folds between them.
 */
object FoldTrace {
    /** The furthest a flap that tucks in is folded, in degrees. */
    private const val TUCKS = 135.0

    private class Seg(val ax: Double, val ay: Double, val bx: Double, val by: Double, val line: TraceLine) {
        val long = hypot(bx - ax, by - ay)
    }

    private class Edge(val a: Int, val b: Int, val line: TraceLine) {
        val fold: Boolean get() = line.way != null
    }

    /**
     * The pattern [lines] make, or null where they bound nothing. Ends closer than [near] millimetres are one point.
     * Lines that end in the open are left out, as are pieces apart from the largest; a closed cut inside a panel is a hole.
     */
    fun pattern(lines: List<TraceLine>, near: Double = 0.05): FoldPattern? {
        val segs = lines.flatMap { line ->
            val points = if (line.closed && line.points.size > 2) line.points + line.points.first() else line.points
            points.zipWithNext().map { (a, b) -> Seg(a.x.mm, a.y.mm, b.x.mm, b.y.mm, line) }
        }.filter { it.long > near }
        if (segs.size < 3) return null

        // Every segment is split where another crosses it or ends on it.
        val cuts = Array(segs.size) { mutableListOf(0.0, 1.0) }
        val minX = segs.minOf { minOf(it.ax, it.bx) }
        val minY = segs.minOf { minOf(it.ay, it.by) }
        val cell = maxOf(maxOf(segs.maxOf { maxOf(it.ax, it.bx) } - minX, segs.maxOf { maxOf(it.ay, it.by) } - minY) / 48, near * 4)
        val cells = HashMap<Long, MutableList<Int>>()
        segs.forEachIndexed { index, seg ->
            for (cx in floor((minOf(seg.ax, seg.bx) - near - minX) / cell).toInt()..floor((maxOf(seg.ax, seg.bx) + near - minX) / cell).toInt())
                for (cy in floor((minOf(seg.ay, seg.by) - near - minY) / cell).toInt()..floor((maxOf(seg.ay, seg.by) + near - minY) / cell).toInt())
                    cells.getOrPut(cx.toLong() * 100_000 + cy) { mutableListOf() } += index
        }
        val tried = HashSet<Long>()
        for (bucket in cells.values) for (i in bucket.indices) for (j in i + 1 until bucket.size) {
            val p = bucket[i]
            val q = bucket[j]
            if (tried.add(p.toLong() * segs.size + q)) split(segs[p], segs[q], cuts[p], cuts[q], near)
        }

        // Points closer than [near] are one.
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        val grid = HashMap<Long, MutableList<Int>>()
        fun vertex(x: Double, y: Double): Int {
            val gx = floor(x / near).toLong()
            val gy = floor(y / near).toLong()
            for (dx in -1..1) for (dy in -1..1) grid[(gx + dx) * 10_000_000 + gy + dy]?.forEach { if (hypot(xs[it] - x, ys[it] - y) <= near) return it }
            xs += x
            ys += y
            grid.getOrPut(gx * 10_000_000 + gy) { mutableListOf() } += xs.size - 1
            return xs.size - 1
        }
        val edges = LinkedHashMap<Long, Edge>()
        segs.forEachIndexed { index, seg ->
            val at = cuts[index].sorted()
            for ((from, to) in at.zipWithNext()) {
                if ((to - from) * seg.long <= near) continue
                val a = vertex(seg.ax + (seg.bx - seg.ax) * from, seg.ay + (seg.by - seg.ay) * from)
                val b = vertex(seg.ax + (seg.bx - seg.ax) * to, seg.ay + (seg.by - seg.ay) * to)
                if (a == b) continue
                val key = minOf(a, b).toLong() * 10_000_000 + maxOf(a, b)
                val before = edges[key]
                // Where a cut and a fold lie on each other, the sheet is cut.
                if (before == null || (before.fold && seg.line.way == null)) edges[key] = Edge(a, b, seg.line)
            }
        }

        // Lines that end in the open bound nothing.
        val live = edges.values.toMutableList()
        while (true) {
            val degree = IntArray(xs.size)
            for (edge in live) {
                degree[edge.a]++
                degree[edge.b]++
            }
            if (!live.removeAll { degree[it.a] < 2 || degree[it.b] < 2 }) break
        }
        if (live.size < 3) return null

        // Half edges: 2 * index goes from a to b, 2 * index + 1 back. Round each point they are sorted by direction, y up.
        fun from(half: Int) = if (half % 2 == 0) live[half / 2].a else live[half / 2].b
        fun to(half: Int) = if (half % 2 == 0) live[half / 2].b else live[half / 2].a
        val out = HashMap<Int, MutableList<Int>>()
        for (half in 0 until live.size * 2) out.getOrPut(from(half)) { mutableListOf() } += half
        for ((point, halves) in out) halves.sortBy { atan2(-(ys[to(it)] - ys[point]), xs[to(it)] - xs[point]) }
        // The face on the left of a half edge goes on with the first edge clockwise from the way back.
        fun next(half: Int): Int {
            val round = out.getValue(to(half))
            val back = round.indexOf(half xor 1)
            return round[(back - 1 + round.size) % round.size]
        }
        val faceOf = IntArray(live.size * 2) { -1 }
        val loops = ArrayList<List<Int>>()
        for (start in 0 until live.size * 2) {
            if (faceOf[start] >= 0) continue
            val loop = ArrayList<Int>()
            var half = start
            do {
                faceOf[half] = loops.size
                loop += half
                half = next(half)
            } while (half != start)
            loops += loop
        }
        fun area(loop: List<Int>) = loop.sumOf { xs[from(it)] * -ys[to(it)] - xs[to(it)] * -ys[from(it)] } / 2
        val areas = loops.map(::area)
        val bounded = loops.indices.filter { areas[it] > near * near }
        if (bounded.isEmpty()) return null

        // The pieces that hang together, by any line they share. The largest is the pattern.
        val group = IntArray(loops.size) { it }
        fun root(face: Int): Int {
            var at = face
            while (group[at] != at) at = group[at]
            return at
        }
        for (half in 0 until live.size * 2 step 2) group[root(faceOf[half])] = root(faceOf[half + 1])
        val main = bounded.groupBy(::root).maxBy { piece -> piece.value.sumOf { areas[it] } }
        fun inMain(face: Int) = face in main.value
        // A piece with cuts all round and other pieces behind each is cut out of the sheet.
        val kept = main.value.filter { face -> main.value.size == 1 || loops[face].any { live[it / 2].fold || !inMain(faceOf[it xor 1]) } }
        if (kept.isEmpty()) return null
        fun corners(face: Int) = straightened(loops[face].map { Point(Length(xs[from(it)]), Length(ys[from(it)])) })

        // The largest piece stays; the others hang on it, nearest first, across the longest fold they share.
        val base = kept.maxBy { areas[it] }
        val parent = HashMap<Int, Int>()
        val hinge = HashMap<Int, List<Int>>()
        val order = mutableListOf(base)
        var at = 0
        while (at < order.size) {
            val face = order[at++]
            val across = loops[face].filter { live[it / 2].fold }.groupBy { faceOf[it xor 1] }
            for ((other, halves) in across) {
                if (other == base || other in parent || other !in kept) continue
                parent[other] = face
                hinge[other] = halves
                order += other
            }
        }
        val names = HashMap<Int, String>()
        order.forEachIndexed { index, face -> names[face] = if (index == 0) "Base" else "Panel $index" }
        val panels = order.map { face ->
            val halves = hinge[face]
            if (halves == null) return@map FoldPanel("panel-0", "Base", corners(face))
            // The fold between two pieces may be drawn in parts: the hinge is the whole of the longest straight run.
            val longest = halves.maxBy { hypot(xs[to(it)] - xs[from(it)], ys[to(it)] - ys[from(it)]) }
            val ox = xs[from(longest)]
            val oy = ys[from(longest)]
            val dx = xs[to(longest)] - ox
            val dy = ys[to(longest)] - oy
            val long = hypot(dx, dy)
            val ends = halves.flatMap { listOf(from(it), to(it)) }.filter { abs((xs[it] - ox) * dy - (ys[it] - oy) * dx) / long <= near * 2 }
            fun along(point: Int) = (xs[point] - ox) * dx + (ys[point] - oy) * dy
            val first = ends.minBy(::along)
            val last = ends.maxBy(::along)
            val line = live[longest / 2].line
            FoldPanel(
                "panel-${order.indexOf(face)}", names.getValue(face), corners(face), parent = "panel-${order.indexOf(parent.getValue(face))}",
                hinge = Point(Length(xs[first]), Length(ys[first])) to Point(Length(xs[last]), Length(ys[last])), angle = line.angle, way = line.way ?: FoldWay.AWAY,
                // The lines do not say what tucks in: a flap nothing hangs on, unless it folds right over.
                tucks = line.angle <= TUCKS && face !in parent.values,
            )
        }
        // Pieces of the main group that no fold reaches lie flat where they are.
        val loose = kept.filter { it !in order }.mapIndexed { index, face -> FoldPanel("loose-$index", "Loose piece ${index + 1}", corners(face)) }
        // Closed cuts apart from the pattern that lie in a panel are holes in it.
        val holes = bounded.filter { !inMain(it) && root(it).let { piece -> bounded.count { other -> root(other) == piece } == 1 } }
            .map(::corners).filter { hole -> panels.any { it.holds(hole.first()) } }
        return FoldPattern(panels + loose, holes)
    }

    /** [corners] without the ones that lie on the straight line between their neighbours. */
    private fun straightened(corners: List<Point>): List<Point> {
        if (corners.size <= 3) return corners
        return corners.filterIndexed { index, point ->
            val before = corners[(index - 1 + corners.size) % corners.size]
            val after = corners[(index + 1) % corners.size]
            val cross = (point.x.mm - before.x.mm) * (after.y.mm - point.y.mm) - (point.y.mm - before.y.mm) * (after.x.mm - point.x.mm)
            abs(cross) > 1e-6 * maxOf(1.0, hypot(after.x.mm - before.x.mm, after.y.mm - before.y.mm))
        }
    }

    /** Adds to [onP] and [onQ] the shares of [p] and [q] at which the other crosses them or ends on them. */
    private fun split(p: Seg, q: Seg, onP: MutableList<Double>, onQ: MutableList<Double>, near: Double) {
        fun share(seg: Seg, x: Double, y: Double): Double? {
            val dx = seg.bx - seg.ax
            val dy = seg.by - seg.ay
            val t = ((x - seg.ax) * dx + (y - seg.ay) * dy) / (seg.long * seg.long)
            if (t * seg.long <= near || (1 - t) * seg.long <= near) return null
            return if (hypot(seg.ax + dx * t - x, seg.ay + dy * t - y) <= near) t else null
        }
        // An end of one on the other.
        share(p, q.ax, q.ay)?.let { onP += it }
        share(p, q.bx, q.by)?.let { onP += it }
        share(q, p.ax, p.ay)?.let { onQ += it }
        share(q, p.bx, p.by)?.let { onQ += it }
        // A crossing inside both.
        val rx = p.bx - p.ax
        val ry = p.by - p.ay
        val sx = q.bx - q.ax
        val sy = q.by - q.ay
        val cross = rx * sy - ry * sx
        if (abs(cross) < 1e-9 * p.long * q.long) return
        val t = ((q.ax - p.ax) * sy - (q.ay - p.ay) * sx) / cross
        val u = ((q.ax - p.ax) * ry - (q.ay - p.ay) * rx) / cross
        if (t * p.long > near && (1 - t) * p.long > near && u * q.long > near && (1 - u) * q.long > near) {
            onP += t
            onQ += u
        }
    }
}
