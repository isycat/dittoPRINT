package com.isycat.dittoprint.read

import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.Size
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One line of a drawing that was read from a file: its points in millimetres, the layer the file had it on, and its colour there. */
data class DrawnLine(val points: List<Point>, val closed: Boolean, val layer: String, val rgb: Int?) {
    val length: Double
        get() = (if (closed) points + points.first() else points).zipWithNext().sumOf { (a, b) -> hypot(b.x.mm - a.x.mm, b.y.mm - a.y.mm) }
}

/** What a line of a drawing is used for once it is in a document. */
enum class LineUse(val label: String, val role: LayerRole?, val key: String) {
    CUT("Cut", LayerRole.CUT, "C"), MOUNTAIN("Mountain fold", LayerRole.MOUNTAIN_FOLD, "M"), VALLEY("Valley fold", LayerRole.VALLEY_FOLD, "V"),
    PERFORATION("Perforation", LayerRole.PERFORATION, "P"), HALF_CUT("Half cut", LayerRole.HALF_CUT, "H"), GLUE("Glue area", LayerRole.GLUE, "G"),
    ARTWORK("Artwork", LayerRole.COLOR, "A"), IGNORE("Ignore", null, "I"),
}

/** A use a line was given without asking, and what gave it away. */
data class Guess(val use: LineUse, val by: String)

/** A drawing read from an SVG or DXF file, in millimetres from its top left corner. */
class Drawing(val lines: List<DrawnLine>, val size: Size, /** The unit the file was drawn in: "mm", "in", "px". */ val units: String) {
    /** The drawing [by] times as large. */
    fun scaled(by: Double): Drawing = if (by == 1.0) this else Drawing(
        lines.map { line -> line.copy(points = line.points.map { Point(it.x * by, it.y * by) }) }, Size(size.width * by, size.height * by), units,
    )

    /** How many pairs of lines lie on top of each other: the same points, either way round. */
    fun doubles(): List<Int> {
        val seen = HashSet<List<Long>>()
        val found = mutableListOf<Int>()
        lines.forEachIndexed { index, line ->
            val keys = line.points.map { (it.x.mm * 100).toLong() * 10_000_000 + (it.y.mm * 100).toLong() }
            val name = if (keys.first() <= keys.last()) keys else keys.asReversed()
            if (!seen.add(name)) found += index
        }
        return found
    }

    companion object {
        /** Reads [text] as the kind of file its [name] ends in. Throws IllegalArgumentException, saying why, where it does not read. */
        fun read(name: String, text: String): Drawing = when (name.substringAfterLast('.').lowercase()) {
            "svg" -> SvgReader.read(text)
            "dxf" -> DxfReader.read(text)
            else -> throw IllegalArgumentException("it is neither an SVG nor a DXF file")
        }

        private val names = listOf(
            listOf("mountain") to LineUse.MOUNTAIN, listOf("valley") to LineUse.VALLEY, listOf("perf", "tear") to LineUse.PERFORATION,
            listOf("half", "kiss") to LineUse.HALF_CUT, listOf("glue") to LineUse.GLUE, listOf("fold", "crease", "score", "bend") to LineUse.VALLEY,
            listOf("cut", "die", "outline", "contour") to LineUse.CUT, listOf("dim", "note", "annot", "text", "guide", "construction") to LineUse.IGNORE,
            listOf("art", "logo", "print", "image", "graphic") to LineUse.ARTWORK,
        )

        private val colours = listOf(
            0xFF0000 to LineUse.CUT, LayerRole.CUT.rgb to LineUse.CUT, 0xFF00FF to LineUse.CUT, 0x0000FF to LineUse.VALLEY, LayerRole.VALLEY_FOLD.rgb to LineUse.VALLEY,
            LayerRole.MOUNTAIN_FOLD.rgb to LineUse.MOUNTAIN, 0xFFA500 to LineUse.MOUNTAIN, LayerRole.PERFORATION.rgb to LineUse.PERFORATION, 0xFFFF00 to LineUse.PERFORATION,
            LayerRole.HALF_CUT.rgb to LineUse.HALF_CUT, 0x00FF00 to LineUse.HALF_CUT,
        )

        /** What lines on [layer] in [rgb] are most likely for, from the layer's name first and their colour next; null where neither says. */
        fun guess(layer: String, rgb: Int?): Guess? {
            val name = layer.lowercase()
            names.firstOrNull { (words, _) -> words.any { it in name } }?.let { return Guess(it.second, "Layer name") }
            if (rgb == null) return null
            fun apart(a: Int, b: Int) = abs((a shr 16 and 255) - (b shr 16 and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a and 255) - (b and 255))
            return colours.minByOrNull { apart(it.first, rgb) }?.takeIf { apart(it.first, rgb) <= 48 }?.let { Guess(it.second, "Colour") }
        }
    }
}

/** Curves as the short straight pieces a drawing keeps. */
internal object Curves {
    class P(val x: Double, val y: Double)

    fun cubic(a: P, b: P, c: P, d: P, pieces: Int = 16): List<P> = (1..pieces).map { piece ->
        val t = piece.toDouble() / pieces
        val u = 1 - t
        P(u * u * u * a.x + 3 * u * u * t * b.x + 3 * u * t * t * c.x + t * t * t * d.x, u * u * u * a.y + 3 * u * u * t * b.y + 3 * u * t * t * c.y + t * t * t * d.y)
    }

    fun quadratic(a: P, b: P, c: P, pieces: Int = 12): List<P> = (1..pieces).map { piece ->
        val t = piece.toDouble() / pieces
        val u = 1 - t
        P(u * u * a.x + 2 * u * t * b.x + t * t * c.x, u * u * a.y + 2 * u * t * b.y + t * t * c.y)
    }

    /** Points on the ellipse about ([cx], [cy]) turned by [turn] radians, from the angle [from] through [sweep] radians, the start left out. */
    fun arc(cx: Double, cy: Double, rx: Double, ry: Double, turn: Double, from: Double, sweep: Double, withStart: Boolean = false): List<P> {
        val pieces = ceil(abs(sweep) / (PI / 24)).toInt().coerceAtLeast(1)
        return ((if (withStart) 0 else 1)..pieces).map { piece ->
            val angle = from + sweep * piece / pieces
            val x = cos(angle) * rx
            val y = sin(angle) * ry
            P(cx + x * cos(turn) - y * sin(turn), cy + x * sin(turn) + y * cos(turn))
        }
    }

    /** The arc of a polyline from [a] to [b] with the bulge [bulge]: the tangent of a quarter of the angle it turns through. */
    fun bulge(a: P, b: P, bulge: Double): List<P> {
        if (abs(bulge) < 1e-9) return listOf(b)
        val sweep = 4 * atan(bulge)
        val chord = hypot(b.x - a.x, b.y - a.y)
        if (chord < 1e-12) return listOf(b)
        val radius = chord / (2 * sin(abs(sweep) / 2))
        val mx = (a.x + b.x) / 2
        val my = (a.y + b.y) / 2
        val off = radius * cos(abs(sweep) / 2) * if (bulge > 0) 1 else -1
        val cx = mx - (b.y - a.y) / chord * off
        val cy = my + (b.x - a.x) / chord * off
        val from = atan2(a.y - cy, a.x - cx)
        return arc(cx, cy, radius, radius, 0.0, from, sweep).dropLast(1) + b
    }
}

internal fun Curves.P.point() = Point(Length(x), Length(y))

/**
 * A page document of the drawing: each line on the layer of the use [use] gives it, with a layer for each use there is.
 * The sheet is the drawing with [air] round it. Lines that are ignored are left out.
 */
fun Drawing.toDocument(air: Length = Length(10.0), use: (DrawnLine) -> LineUse): com.isycat.dittoprint.model.PrintDocument = toDocument(lines.map(use), air)

/** The drawing as a document, each line used as [uses] says for it, in the order of [Drawing.lines]. */
fun Drawing.toDocument(uses: List<LineUse>, air: Length = Length(10.0)): com.isycat.dittoprint.model.PrintDocument {
    require(uses.size == lines.size) { "a use for each line" }
    val kept = lines.zip(uses).filter { it.second.role != null }
    val used = kept.map { it.second }.toSet()
    val lineLayers = LineUse.entries.filter { it in used && it.role!!.line }.map { com.isycat.dittoprint.model.Layer(it.name.lowercase().replace('_', '-'), it.label, it.role!!) }
    val layers = lineLayers + listOf(
        com.isycat.dittoprint.model.Layer("color", "Color", LayerRole.COLOR), com.isycat.dittoprint.model.Layer("white", "White", LayerRole.WHITE),
    )
    var next = 2
    val objects = kept.mapNotNull { (line, use) ->
        val left = line.points.minOf { it.x }
        val top = line.points.minOf { it.y }
        val width = line.points.maxOf { it.x } - left
        val height = line.points.maxOf { it.y } - top
        if (width.mm == 0.0 && height.mm == 0.0) return@mapNotNull null
        fun share(value: Length, from: Length, size: Length) = if (size.mm == 0.0) 0.0 else (value - from).mm / size.mm
        val id = "object-${next++}"
        com.isycat.dittoprint.model.PathLine(
            id, "${use.label} ${next - 2}", if (use == LineUse.ARTWORK) "color" else use.name.lowercase().replace('_', '-'),
            com.isycat.dittoprint.model.Rect(left + air, top + air, width, height),
            points = line.points.map { com.isycat.dittoprint.model.UnitPoint(share(it.x, left, width), share(it.y, top, height)) }, closed = line.closed,
            stroke = com.isycat.dittoprint.model.Stroke(com.isycat.dittoprint.model.Ink(line.rgb ?: 0x222222), Length(0.25)),
        )
    }
    val sheet = Size(size.width + air * 2.0, size.height + air * 2.0)
    return com.isycat.dittoprint.model.PrintDocument(
        pages = listOf(com.isycat.dittoprint.model.Page("page-1", sheet, bleed = Length.ZERO, margins = com.isycat.dittoprint.model.Insets.NONE, objects = objects.asReversed())),
        layers = layers, marks = com.isycat.dittoprint.model.PrintMarks.NONE, nextId = next,
    )
}
