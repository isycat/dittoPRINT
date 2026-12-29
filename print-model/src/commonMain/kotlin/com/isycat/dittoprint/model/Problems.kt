package com.isycat.dittoprint.model

/** Something about a document that would print badly, with what puts it right. */
data class Problem(
    val pageId: String, val objectId: String?, val text: String, val fix: ProblemFix,
    /** The cut lines [ProblemFix.EXTEND] makes longer. */
    val short: List<ShortCut> = emptyList(),
)

/** An end of the cut line [id], its last point or its first, that stops [by] before a fold line and would meet it at [meets]. */
data class ShortCut(val id: String, val last: Boolean, val meets: Point, val by: Length)

enum class ProblemFix(val label: String) { REPLACE_PICTURE("Replace picture"), EXTEND_TO_BLEED("Extend to bleed"), EXTEND("Extend") }

object Problems {
    /** Pictures print soft below this resolution. */
    const val MIN_DPI = 150.0

    /** Every problem of [document], page by page. */
    fun of(document: PrintDocument): List<Problem> = document.pages.flatMap { page ->
        page.objects.filter { it.visible }.flatMap { thing -> lowResolution(page, thing) + missingBleed(page, thing) } + shortCuts(document, page)
    }

    /** Cut lines nearer to a fold line than this were meant to reach it. */
    private const val NEAR = 1.0

    /** Points nearer than this, in millimetres, meet. */
    private const val MEETS = 0.02

    /** A cut that stops just before a fold line leaves board to tear there. */
    private fun shortCuts(document: PrintDocument, page: Page): List<Problem> {
        fun lines(from: List<PrintObject>, roles: Set<LayerRole>): List<PathLine> {
            val on = document.layers.filter { it.visible && it.role in roles }.map { it.id }.toSet()
            return from.filterIsInstance<PathLine>().filter { it.visible && it.layer in on && it.rotation == 0.0 && it.points.size > 1 }
        }
        val own = lines(page.objects, setOf(LayerRole.CUT)).filter { !it.closed }
        if (own.isEmpty()) return emptyList()
        val shown = document.shown(page)
        val cuts = lines(shown, setOf(LayerRole.CUT))
        val folds = lines(shown, setOf(LayerRole.MOUNTAIN_FOLD, LayerRole.VALLEY_FOLD))
        val found = LinkedHashMap<Int, MutableList<ShortCut>>()
        for (cut in own) for (last in listOf(false, true)) {
            val points = cut.pagePoints().let { if (last) it.asReversed() else it }
            val end = points[0]
            val (fold, near) = folds.mapIndexed { index, line -> index to nearest(end, line) }.minByOrNull { apart(end, it.second) } ?: continue
            val by = apart(end, near)
            if (by <= MEETS || by > NEAR) continue
            // An end that meets another cut is where it should be.
            if (cuts.any { other -> other.id != cut.id && apart(end, nearest(end, other)) <= MEETS }) continue
            found.getOrPut(fold) { ArrayList() } += ShortCut(cut.id, last, onwards(points[1], end, folds[fold]) ?: near, Length(by))
        }
        return found.values.map { short ->
            val by = kotlin.math.round(short.maxOf { it.by.mm } * 100) / 100
            val said = if (by % 1.0 == 0.0) "${by.toInt()}" else "$by"
            val lines = short.map { it.id }.distinct().size
            Problem(page.id, short.first().id, if (lines == 1) "1 cut line stops $said mm short of the fold line." else "$lines cut lines stop $said mm short of the fold line.", ProblemFix.EXTEND, short)
        }
    }

    private fun apart(a: Point, b: Point) = kotlin.math.hypot((a.x - b.x).mm, (a.y - b.y).mm)

    private fun sides(line: PathLine): List<Pair<Point, Point>> = line.pagePoints().let { if (line.closed) it + it.first() else it }.zipWithNext()

    /** The point of [line] nearest to [point]. */
    private fun nearest(point: Point, line: PathLine): Point = sides(line).map { (a, b) ->
        val dx = (b.x - a.x).mm
        val dy = (b.y - a.y).mm
        val along = if (dx == 0.0 && dy == 0.0) 0.0 else (((point.x - a.x).mm * dx + (point.y - a.y).mm * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
        Point(a.x + Length(dx * along), a.y + Length(dy * along))
    }.minBy { apart(point, it) }

    /** Where a line from [from] through [end] meets [line] going on; null where it does not within a few millimetres. */
    private fun onwards(from: Point, end: Point, line: PathLine): Point? {
        val dx = (end.x - from.x).mm
        val dy = (end.y - from.y).mm
        return sides(line).mapNotNull { (a, b) ->
            val ex = (b.x - a.x).mm
            val ey = (b.y - a.y).mm
            val across = dx * ey - dy * ex
            if (kotlin.math.abs(across) < 1e-9) return@mapNotNull null
            val far = ((a.x - end.x).mm * ey - (a.y - end.y).mm * ex) / across
            val along = ((a.x - end.x).mm * dy - (a.y - end.y).mm * dx) / across
            if (far <= 0 || along !in 0.0..1.0) null else Point(end.x + Length(dx * far), end.y + Length(dy * far))
        }.filter { apart(end, it) <= NEAR * 3 }.minByOrNull { apart(end, it) }
    }

    /** [document] with the cut lines of [problem] going on to their fold line. */
    fun extended(document: PrintDocument, problem: Problem): PrintDocument = problem.short.groupBy { it.id }.entries.fold(document) { before, (id, ends) ->
        before.withObject(problem.pageId, id) { thing ->
            val line = thing as? PathLine ?: return@withObject thing
            val points = line.pagePoints().toMutableList()
            for (end in ends) points[if (end.last) points.lastIndex else 0] = end.meets
            line.through(points)
        }
    }

    private fun lowResolution(page: Page, thing: PrintObject): List<Problem> {
        val dpi = (thing as? Picture)?.dpi ?: return emptyList()
        if (dpi >= MIN_DPI) return emptyList()
        return listOf(Problem(page.id, thing.id, "Picture “${thing.name}” prints at ${dpi.toInt()} DPI.", ProblemFix.REPLACE_PICTURE))
    }

    /** A filled object that ends exactly on a page edge leaves a white line when the cut is off: it must reach the bleed. */
    private fun missingBleed(page: Page, thing: PrintObject): List<Problem> {
        if (page.bleed.mm <= 0.0 || thing.rotation != 0.0) return emptyList()
        if (thing is TextFrame || thing is PathLine || (thing is Shape && thing.fill == null)) return emptyList()
        val frame = thing.frame
        val sides = buildList {
            if (onEdge(frame.x, Length.ZERO)) add("left")
            if (onEdge(frame.right, page.size.width)) add("right")
            if (onEdge(frame.y, Length.ZERO)) add("top")
            if (onEdge(frame.bottom, page.size.height)) add("bottom")
        }
        if (sides.isEmpty()) return emptyList()
        val where = if (sides.size == 1) "on the ${sides[0]}" else "on the " + sides.dropLast(1).joinToString(", ") + " and ${sides.last()}"
        return listOf(Problem(page.id, thing.id, "Bleed is missing $where of ${thing.name.replaceFirstChar { it.lowercase() }}.", ProblemFix.EXTEND_TO_BLEED))
    }

    private fun onEdge(at: Length, edge: Length) = kotlin.math.abs(at.mm - edge.mm) < 0.05

    /** [thing] with every side that lies on a page edge moved out to the bleed. */
    fun extendedToBleed(page: Page, thing: PrintObject): PrintObject {
        val frame = thing.frame
        val left = if (onEdge(frame.x, Length.ZERO)) -page.bleed else frame.x
        val top = if (onEdge(frame.y, Length.ZERO)) -page.bleed else frame.y
        val right = if (onEdge(frame.right, page.size.width)) page.size.width + page.bleed else frame.right
        val bottom = if (onEdge(frame.bottom, page.size.height)) page.size.height + page.bleed else frame.bottom
        return thing.placed(Rect(left, top, right - left, bottom - top))
    }
}
