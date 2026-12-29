package com.isycat.dittoprint.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** One step of an [Outline]: a straight line to [to], or a curve to it past two handles. */
data class Step(val to: Point, val handle1: Point? = null, val handle2: Point? = null) {
    val curved: Boolean get() = handle1 != null && handle2 != null
}

/** The line round a shape, or along a path, in page millimetres: what a printer strokes and a cutter follows. */
data class Outline(val start: Point, val steps: List<Step>, val closed: Boolean) {
    private fun mapped(change: (Point) -> Point) = Outline(change(start), steps.map { Step(change(it.to), it.handle1?.let(change), it.handle2?.let(change)) }, closed)

    /** The outline turned by [degrees] clockwise about [centre]. */
    fun turned(degrees: Double, centre: Point): Outline {
        if (degrees == 0.0) return this
        val angle = degrees * PI / 180
        val c = cos(angle)
        val s = sin(angle)
        return mapped { point ->
            val x = point.x.mm - centre.x.mm
            val y = point.y.mm - centre.y.mm
            Point(Length(centre.x.mm + x * c - y * s), Length(centre.y.mm + x * s + y * c))
        }
    }

    fun movedBy(dx: Length, dy: Length): Outline = mapped { Point(it.x + dx, it.y + dy) }

    /** Its points with every curve as [pieces] straight lines, for a cutter that reads no curves. A closed one does not repeat its start. */
    fun flattened(pieces: Int = 12): List<Point> {
        val out = mutableListOf(start)
        var from = start
        for (step in steps) {
            val h1 = step.handle1
            val h2 = step.handle2
            if (h1 == null || h2 == null) out += step.to
            else for (piece in 1..pieces) {
                val t = piece.toDouble() / pieces
                val u = 1 - t
                fun along(a: Double, b: Double, c: Double, d: Double) = u * u * u * a + 3 * u * u * t * b + 3 * u * t * t * c + t * t * t * d
                out += Point(Length(along(from.x.mm, h1.x.mm, h2.x.mm, step.to.x.mm)), Length(along(from.y.mm, h1.y.mm, h2.y.mm, step.to.y.mm)))
            }
            from = step.to
        }
        if (closed && out.size > 1 && out.last() == out.first()) out.removeAt(out.lastIndex)
        return out
    }

    companion object {
        /** How far the handles of a quarter circle's curve stand out, as a share of its radius. */
        const val KAPPA = 0.5522847498

        private fun point(x: Double, y: Double) = Point(Length(x), Length(y))

        fun rect(box: Rect, radius: Length = Length.ZERO): Outline {
            val x = box.x.mm
            val y = box.y.mm
            val w = box.width.mm
            val h = box.height.mm
            val r = radius.mm.coerceIn(0.0, minOf(w, h) / 2)
            if (r == 0.0) return Outline(point(x, y), listOf(Step(point(x + w, y)), Step(point(x + w, y + h)), Step(point(x, y + h))), closed = true)
            val k = r * (1 - KAPPA)
            return Outline(
                point(x + r, y),
                listOf(
                    Step(point(x + w - r, y)),
                    Step(point(x + w, y + r), point(x + w - k, y), point(x + w, y + k)),
                    Step(point(x + w, y + h - r)),
                    Step(point(x + w - r, y + h), point(x + w, y + h - k), point(x + w - k, y + h)),
                    Step(point(x + r, y + h)),
                    Step(point(x, y + h - r), point(x + k, y + h), point(x, y + h - k)),
                    Step(point(x, y + r)),
                    Step(point(x + r, y), point(x, y + k), point(x + k, y)),
                ),
                closed = true,
            )
        }

        fun ellipse(box: Rect): Outline {
            val rx = box.width.mm / 2
            val ry = box.height.mm / 2
            val cx = box.x.mm + rx
            val cy = box.y.mm + ry
            val kx = rx * KAPPA
            val ky = ry * KAPPA
            return Outline(
                point(cx + rx, cy),
                listOf(
                    Step(point(cx, cy + ry), point(cx + rx, cy + ky), point(cx + kx, cy + ry)),
                    Step(point(cx - rx, cy), point(cx - kx, cy + ry), point(cx - rx, cy + ky)),
                    Step(point(cx, cy - ry), point(cx - rx, cy - ky), point(cx - kx, cy - ry)),
                    Step(point(cx + rx, cy), point(cx + kx, cy - ry), point(cx + rx, cy - ky)),
                ),
                closed = true,
            )
        }

        /** A polygon of [sides] corners in [box], its first corner at the top. */
        fun polygon(box: Rect, sides: Int): Outline {
            val count = sides.coerceIn(3, 64)
            val corners = List(count) { corner ->
                val angle = -PI / 2 + corner * 2 * PI / count
                point(box.centre.x.mm + cos(angle) * box.width.mm / 2, box.centre.y.mm + sin(angle) * box.height.mm / 2)
            }
            return Outline(corners.first(), corners.drop(1).map { Step(it) }, closed = true)
        }
    }
}

/** The outline of the object on its page, turned as the object is. A text frame and a picture give their frame. */
fun PrintObject.outline(): Outline {
    val flat = when (this) {
        is Shape -> when (kind) {
            ShapeKind.RECTANGLE, ShapeKind.ROUNDED_RECTANGLE -> Outline.rect(frame, cornerRadius)
            ShapeKind.ELLIPSE -> Outline.ellipse(frame)
            ShapeKind.POLYGON -> Outline.polygon(frame, sides)
        }
        is PathLine -> pagePoints().let { points -> Outline(points.first(), points.drop(1).map { Step(it) }, closed) }
        else -> Outline.rect(frame)
    }
    return flat.turned(rotation, frame.centre)
}

/**
 * The outline as open lines that stop [gap] short of each sharp corner on both sides, so what is cut stays held in its
 * sheet there. An outline with no sharp corner, or with edges too short for a gap, is left whole there.
 */
fun Outline.bridged(gap: Length): List<Outline> {
    val ends = buildList {
        add(start)
        steps.forEach { add(it.to) }
        if (closed && last() != start) add(start)
    }
    val edges = steps + if (closed && steps.lastOrNull()?.to != start) listOf(Step(start)) else emptyList()
    if (edges.isEmpty()) return listOf(this)
    fun direction(from: Point, to: Point) = kotlin.math.atan2((to.y - from.y).mm, (to.x - from.x).mm)
    fun leaves(edge: Int) = direction(ends[edge], listOfNotNull(edges[edge].handle1, edges[edge].handle2, ends[edge + 1]).firstOrNull { it != ends[edge] } ?: ends[edge + 1])
    fun arrives(edge: Int) = direction(listOfNotNull(edges[edge].handle2, edges[edge].handle1, ends[edge]).firstOrNull { it != ends[edge + 1] } ?: ends[edge], ends[edge + 1])
    fun long(edge: Int) = kotlin.math.hypot((ends[edge + 1].x - ends[edge].x).mm, (ends[edge + 1].y - ends[edge].y).mm)
    // Only straight edges are cut back: a corner between two curves keeps its line.
    fun shortens(edge: Int) = !edges[edge].curved && long(edge) > gap.mm * 4
    fun corner(before: Int, after: Int): Boolean {
        val turn = kotlin.math.abs(leaves(after) - arrives(before)).let { minOf(it, 2 * PI - it) }
        return turn > SHARP && shortens(before) && shortens(after)
    }
    val count = edges.size
    val sharp = List(count) { edge -> if (edge > 0) corner(edge - 1, edge) else closed && corner(count - 1, 0) }
    if (sharp.none { it }) return listOf(this)
    fun along(edge: Int, distance: Double): Point {
        val share = distance / long(edge)
        return Point(ends[edge].x + (ends[edge + 1].x - ends[edge].x) * share, ends[edge].y + (ends[edge + 1].y - ends[edge].y) * share)
    }
    val first = if (closed) sharp.indexOf(true) else 0
    val out = mutableListOf<Outline>()
    var from = if (sharp[first]) along(first, gap.mm) else ends[first]
    var held = mutableListOf<Step>()
    for (turn in 0 until count) {
        val edge = (first + turn) % count
        val next = (edge + 1) % count
        val stops = if (edge + 1 == count && !closed) false else sharp[next]
        held += if (stops) Step(along(edge, long(edge) - gap.mm)) else edges[edge]
        if (stops || turn == count - 1) {
            out += Outline(from, held, closed = false)
            held = mutableListOf()
            if (turn < count - 1) from = along(next, gap.mm)
        }
    }
    return out
}

/** The least turn of a line, in radians, that is a corner. */
private const val SHARP = 0.35

/** A line a cutter follows, with what it is for. */
data class CutLine(val role: LayerRole, val outline: Outline)

/** The cut outline of one cell of a grid at [box], or null where the grid has none round a cell. */
fun GridLayout.cellOutline(box: Rect): Outline? = when (cutLines) {
    CutLines.SQUARE -> Outline.rect(box)
    CutLines.ROUND -> Outline.rect(box, cornerRadius)
    CutLines.ELLIPSE -> Outline.ellipse(box)
    CutLines.NONE, CutLines.CROP_MARKS, CutLines.FOLD -> null
}

/**
 * Every line of [page] a cutter reads, front layer first: the objects on the document's line layers that are shown, and
 * on a grid sheet the outline of each filled cell. [sheet] is which sheet of a grid document.
 */
fun PrintDocument.cutLines(page: Page, sheet: Int = 0): List<CutLine> {
    val lines = mutableListOf<CutLine>()
    val parent = page.parent?.let { page(it) }
    for (layer in layers) {
        if (!layer.visible || !layer.role.line) continue
        for (source in listOfNotNull(page, parent)) for (thing in shown(source)) {
            if (thing.layer == layer.id && thing.visible) lines += CutLine(layer.role, thing.outline())
        }
        val grid = grid
        if (grid != null && layer.role == LayerRole.CUT) {
            val places = grid.cells(this.sheet)
            val filled = sheets().getOrNull(sheet)?.size ?: 0
            for (index in 0 until filled) grid.cellOutline(places[index])?.let { lines += CutLine(LayerRole.CUT, it) }
        }
    }
    return lines
}
