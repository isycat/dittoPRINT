package com.isycat.dittoprint.model

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One of the eight places a frame is sized by: [x] and [y] are -1, 0 or 1 for its left, middle and right, top, middle and bottom. */
enum class Grip(val x: Int, val y: Int) {
    TOP_LEFT(-1, -1), TOP(0, -1), TOP_RIGHT(1, -1), LEFT(-1, 0), RIGHT(1, 0), BOTTOM_LEFT(-1, 1), BOTTOM(0, 1), BOTTOM_RIGHT(1, 1),
}

/** The geometry of frames that are turned, moved and sized on a page. */
object Frames {
    private fun turned(x: Double, y: Double, degrees: Double): Pair<Double, Double> {
        val angle = degrees * kotlin.math.PI / 180
        return (x * cos(angle) - y * sin(angle)) to (x * sin(angle) + y * cos(angle))
    }

    /** [point] turned by [degrees] clockwise about [about]. */
    fun turn(point: Point, about: Point, degrees: Double): Point {
        if (degrees == 0.0) return point
        val (x, y) = turned(point.x.mm - about.x.mm, point.y.mm - about.y.mm, degrees)
        return Point(about.x + Length(x), about.y + Length(y))
    }

    /** [thing] turned by [degrees] clockwise about [about]: where it lies, and how it stands. */
    fun turned(thing: PrintObject, about: Point, degrees: Double): PrintObject {
        val centre = turn(thing.frame.centre, about, degrees)
        val frame = Rect(centre.x - thing.frame.width / 2.0, centre.y - thing.frame.height / 2.0, thing.frame.width, thing.frame.height)
        return thing.placed(frame, ((thing.rotation + degrees) % 360 + 360) % 360)
    }

    /** [point] of the page as the frame sees it before its rotation. */
    fun toLocal(point: Point, frame: Rect, rotation: Double): Point = turn(point, frame.centre, -rotation)

    /** Where [grip] of the frame lies on the page. */
    fun place(frame: Rect, rotation: Double, grip: Grip): Point = turn(
        Point(frame.x + frame.width * ((grip.x + 1) / 2.0), frame.y + frame.height * ((grip.y + 1) / 2.0)), frame.centre, rotation,
    )

    /** The upright box round the turned frame. */
    fun bounds(frame: Rect, rotation: Double): Rect {
        if (rotation == 0.0) return frame
        val corners = listOf(Grip.TOP_LEFT, Grip.TOP_RIGHT, Grip.BOTTOM_LEFT, Grip.BOTTOM_RIGHT).map { place(frame, rotation, it) }
        val left = corners.minOf { it.x }
        val top = corners.minOf { it.y }
        return Rect(left, top, corners.maxOf { it.x } - left, corners.maxOf { it.y } - top)
    }

    /** Whether [point] is on [thing], within [slack] of it for a line. */
    fun hit(thing: PrintObject, point: Point, slack: Length): Boolean {
        val local = toLocal(point, thing.frame, thing.rotation)
        return when (thing) {
            is PathLine -> {
                val all = thing.pagePoints().let { if (thing.closed && it.size > 2) it + it.first() else it }
                all.zipWithNext().any { (a, b) -> distance(local, a, b) <= slack.mm }
            }
            is Shape -> if (thing.kind == ShapeKind.ELLIPSE) inEllipse(local, thing.frame) else thing.frame.contains(local)
            else -> thing.frame.contains(local)
        }
    }

    private fun inEllipse(point: Point, frame: Rect): Boolean {
        if (frame.width.mm <= 0 || frame.height.mm <= 0) return false
        val x = (point.x.mm - frame.centre.x.mm) / (frame.width.mm / 2)
        val y = (point.y.mm - frame.centre.y.mm) / (frame.height.mm / 2)
        return x * x + y * y <= 1.0
    }

    /** How far [point] is from the segment from [a] to [b], in millimetres. */
    fun distance(point: Point, a: Point, b: Point): Double {
        val dx = b.x.mm - a.x.mm
        val dy = b.y.mm - a.y.mm
        val length = dx * dx + dy * dy
        val along = if (length == 0.0) 0.0 else (((point.x.mm - a.x.mm) * dx + (point.y.mm - a.y.mm) * dy) / length).coerceIn(0.0, 1.0)
        return hypot(point.x.mm - (a.x.mm + dx * along), point.y.mm - (a.y.mm + dy * along))
    }

    /**
     * The frame with [grip] dragged to [to] on the page. The opposite side stays where it is on the page, also for a
     * turned frame. [keepShape] keeps the proportions when a corner is dragged; no side gets shorter than [least].
     */
    fun resized(frame: Rect, rotation: Double, grip: Grip, to: Point, keepShape: Boolean = false, least: Length = Length(0.5)): Rect {
        val local = toLocal(to, frame, rotation)
        var left = frame.x
        var right = frame.right
        var top = frame.y
        var bottom = frame.bottom
        if (grip.x < 0) left = minOf(local.x, right - least)
        if (grip.x > 0) right = maxOf(local.x, left + least)
        if (grip.y < 0) top = minOf(local.y, bottom - least)
        if (grip.y > 0) bottom = maxOf(local.y, top + least)
        if (keepShape && grip.x != 0 && grip.y != 0 && frame.width.mm > 0 && frame.height.mm > 0) {
            val by = maxOf((right - left).mm / frame.width.mm, (bottom - top).mm / frame.height.mm)
            val width = frame.width * by
            val height = frame.height * by
            if (grip.x < 0) left = right - width else right = left + width
            if (grip.y < 0) top = bottom - height else bottom = top + height
        }
        val sized = Rect(left, top, right - left, bottom - top)
        if (rotation == 0.0) return sized
        // The new box was worked out about the old centre. Turned about its own centre it would drift, so move it back.
        val centre = turn(sized.centre, frame.centre, rotation)
        return Rect(centre.x - sized.width / 2.0, centre.y - sized.height / 2.0, sized.width, sized.height)
    }

    /** The angle in degrees, clockwise from straight up, of [point] seen from [centre]. */
    fun angle(centre: Point, point: Point): Double =
        kotlin.math.atan2(point.x.mm - centre.x.mm, -(point.y.mm - centre.y.mm)) * 180 / kotlin.math.PI
}

/** Lines of a page that edges snap to: [upright] ones by their distance from the left, the others from the top. */
data class SnapLines(val upright: List<Length>, val level: List<Length>) {
    companion object {
        /** What a move on [page] snaps to: its edges, middle and margins, its guides, and every object but [moved]. */
        fun of(page: Page, moved: Set<String>): SnapLines {
            val upright = mutableListOf<Length>()
            val level = mutableListOf<Length>()
            if (page.guides.snapToGuides) {
                val box = page.contentBox
                upright += listOf(Length.ZERO, page.size.width / 2.0, page.size.width, box.x, box.right)
                level += listOf(Length.ZERO, page.size.height / 2.0, page.size.height, box.y, box.bottom)
                page.guides.columnEdges(box.x, box.right).forEach { upright += listOf(it.first, it.second) }
                upright += page.guides.vertical
                level += page.guides.horizontal
            }
            if (page.guides.snapToObjects) {
                for (thing in page.objects) {
                    if (thing.id in moved || !thing.visible) continue
                    val box = Frames.bounds(thing.frame, thing.rotation)
                    upright += listOf(box.x, box.centre.x, box.right)
                    level += listOf(box.y, box.centre.y, box.bottom)
                }
            }
            return SnapLines(upright.distinct(), level.distinct())
        }
    }

    /** What a move came to once snapped, and the lines it snapped to, to show. */
    data class Snapped(val dx: Length, val dy: Length, val upright: Length?, val level: Length?)

    /** The move of [box] by [dx], [dy], with the nearest of its edges or its middle brought onto a line within [reach]. */
    fun move(box: Rect, dx: Length, dy: Length, reach: Length): Snapped {
        val moved = box.movedBy(dx, dy)
        val across = nearest(listOf(moved.x, moved.centre.x, moved.right), upright, reach)
        val down = nearest(listOf(moved.y, moved.centre.y, moved.bottom), level, reach)
        return Snapped(dx + (across?.first ?: Length.ZERO), dy + (down?.first ?: Length.ZERO), across?.second, down?.second)
    }

    /** [point] with each of its distances brought onto a line within [reach]. */
    fun point(point: Point, reach: Length): Pair<Point, Snapped> {
        val across = nearest(listOf(point.x), upright, reach)
        val down = nearest(listOf(point.y), level, reach)
        val snapped = Snapped(across?.first ?: Length.ZERO, down?.first ?: Length.ZERO, across?.second, down?.second)
        return Point(point.x + snapped.dx, point.y + snapped.dy) to snapped
    }

    /** The smallest step that brings one of [edges] onto one of [lines], with that line. */
    private fun nearest(edges: List<Length>, lines: List<Length>, reach: Length): Pair<Length, Length>? {
        var best: Pair<Length, Length>? = null
        for (edge in edges) for (line in lines) {
            val step = line - edge
            if (abs(step.mm) <= reach.mm && (best == null || abs(step.mm) < abs(best.first.mm))) best = step to line
        }
        return best
    }
}
