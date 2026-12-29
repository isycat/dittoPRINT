package com.isycat.dittoprint.read

import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Size
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Reads the lines of an SVG drawing: paths and the basic shapes, through the transforms of their groups. */
internal object SvgReader {
    /** A transform as SVG writes it: x' = a x + c y + e, y' = b x + d y + f. */
    private class Matrix(val a: Double, val b: Double, val c: Double, val d: Double, val e: Double, val f: Double) {
        fun at(point: Curves.P) = Curves.P(a * point.x + c * point.y + e, b * point.x + d * point.y + f)

        /** [inner] first, then this. */
        fun with(inner: Matrix) = Matrix(
            a * inner.a + c * inner.b, b * inner.a + d * inner.b, a * inner.c + c * inner.d, b * inner.c + d * inner.d,
            a * inner.e + c * inner.f + e, b * inner.e + d * inner.f + f,
        )

        companion object {
            val SAME = Matrix(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        }
    }

    private class Inherited(val matrix: Matrix, val layer: String, val stroke: Int?, val hidden: Boolean)

    private class Tag(val name: String, val attributes: Map<String, String>, val closes: Boolean, val empty: Boolean)

    private val named = mapOf(
        "black" to 0x000000, "white" to 0xFFFFFF, "red" to 0xFF0000, "green" to 0x008000, "lime" to 0x00FF00, "blue" to 0x0000FF, "yellow" to 0xFFFF00,
        "cyan" to 0x00FFFF, "aqua" to 0x00FFFF, "magenta" to 0xFF00FF, "fuchsia" to 0xFF00FF, "orange" to 0xFFA500, "gray" to 0x808080, "grey" to 0x808080,
    )

    fun read(text: String): Drawing {
        val tags = tags(text)
        val root = tags.firstOrNull { it.name == "svg" && !it.closes } ?: throw IllegalArgumentException("it has no svg element")
        val box = root.attributes["viewBox"]?.let { numbers(it) }?.takeIf { it.size == 4 }
        val width = root.attributes["width"]?.let(::length)
        val height = root.attributes["height"]?.let(::length)
        // Millimetres to one unit of the drawing.
        val across = if (box != null && width != null && width.second != "%" && box[2] > 0) width.first / box[2] else PX
        val down = if (box != null && height != null && height.second != "%" && box[3] > 0) height.first / box[3] else across
        val units = width?.second?.takeIf { it != "%" && it.isNotEmpty() } ?: "px"
        val start = Matrix(across, 0.0, 0.0, down, -(box?.get(0) ?: 0.0) * across, -(box?.get(1) ?: 0.0) * down)

        val stack = ArrayDeque<Inherited>()
        stack += Inherited(start, "", null, false)
        val lines = mutableListOf<DrawnLine>()
        // What is only defined to be used elsewhere is not part of the drawing.
        var skipped = 0
        for (tag in tags) {
            if (tag.name in setOf("defs", "clipPath", "mask", "pattern", "symbol", "marker")) {
                if (tag.closes) skipped-- else if (!tag.empty) skipped++
                continue
            }
            if (tag.closes) {
                if (tag.name == "g" || tag.name == "svg" || tag.name == "a") if (stack.size > 1) stack.removeLast()
                continue
            }
            val above = stack.last()
            val style = tag.attributes["style"]?.split(';')?.mapNotNull { part -> part.split(':', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }?.toMap().orEmpty()
            fun value(name: String) = style[name] ?: tag.attributes[name]
            val matrix = tag.attributes["transform"]?.let { above.matrix.with(transform(it)) } ?: above.matrix
            val stroke = value("stroke")?.let { if (it == "none") above.stroke else colour(it) ?: above.stroke } ?: above.stroke
            val hidden = above.hidden || value("display") == "none" || value("visibility") == "hidden"
            val isGroup = tag.name == "g" || tag.name == "a" || (tag.name == "svg" && tag !== root)
            if (isGroup || tag === root) {
                // A group's name is its layer, where it has one: Inkscape's label, Illustrator's id.
                val label = tag.attributes["inkscape:label"] ?: tag.attributes["data-name"] ?: tag.attributes["id"]?.replace('_', ' ')
                val layer = if (isGroup && label != null && (above.layer.isEmpty() || tag.attributes["inkscape:groupmode"] == "layer")) label else above.layer
                if (isGroup && !tag.empty) stack += Inherited(matrix, layer, stroke, hidden)
                continue
            }
            if (skipped > 0 || hidden) continue
            val layer = above.layer.ifEmpty { "Layer 1" }
            fun number(name: String) = tag.attributes[name]?.let { numbers(it).firstOrNull() } ?: 0.0
            fun add(points: List<Curves.P>, closed: Boolean) {
                if (points.size >= 2) lines += DrawnLine(points.map { matrix.at(it).point() }, closed, layer, stroke ?: value("fill")?.let(::colour))
            }
            when (tag.name) {
                "path" -> for ((points, closed) in path(tag.attributes["d"].orEmpty())) add(points, closed)
                "line" -> add(listOf(Curves.P(number("x1"), number("y1")), Curves.P(number("x2"), number("y2"))), false)
                "polyline", "polygon" -> add(numbers(tag.attributes["points"].orEmpty()).chunked(2).filter { it.size == 2 }.map { Curves.P(it[0], it[1]) }, tag.name == "polygon")
                "rect" -> {
                    val x = number("x")
                    val y = number("y")
                    val w = number("width")
                    val h = number("height")
                    val rx = (tag.attributes["rx"] ?: tag.attributes["ry"])?.let { numbers(it).firstOrNull() }?.coerceIn(0.0, w / 2) ?: 0.0
                    val ry = (tag.attributes["ry"] ?: tag.attributes["rx"])?.let { numbers(it).firstOrNull() }?.coerceIn(0.0, h / 2) ?: 0.0
                    if (w > 0 && h > 0) {
                        if (rx == 0.0 || ry == 0.0) add(listOf(Curves.P(x, y), Curves.P(x + w, y), Curves.P(x + w, y + h), Curves.P(x, y + h)), true)
                        else add(
                            Curves.arc(x + w - rx, y + ry, rx, ry, 0.0, -PI / 2, PI / 2, true) + Curves.arc(x + w - rx, y + h - ry, rx, ry, 0.0, 0.0, PI / 2, true) +
                                Curves.arc(x + rx, y + h - ry, rx, ry, 0.0, PI / 2, PI / 2, true) + Curves.arc(x + rx, y + ry, rx, ry, 0.0, PI, PI / 2, true),
                            true,
                        )
                    }
                }
                "circle" -> number("r").let { r -> if (r > 0) add(Curves.arc(number("cx"), number("cy"), r, r, 0.0, 0.0, 2 * PI), true) }
                "ellipse" -> if (number("rx") > 0 && number("ry") > 0) add(Curves.arc(number("cx"), number("cy"), number("rx"), number("ry"), 0.0, 0.0, 2 * PI), true)
            }
        }
        require(lines.isNotEmpty()) { "it has no lines dittoPRINT reads" }
        val all = lines.flatMap { it.points }
        val size = if (box != null && width != null && height != null && width.second != "%") Size(Length(width.first), Length(height.first))
        else Size(all.maxOf { it.x }, all.maxOf { it.y })
        return Drawing(lines, size, units)
    }

    /** Millimetres to a CSS pixel. */
    private const val PX = 25.4 / 96

    /** A length as millimetres, with the unit it was written in. */
    private fun length(text: String): Pair<Double, String>? {
        val trimmed = text.trim()
        val unit = trimmed.takeLastWhile { it.isLetter() || it == '%' }
        val number = trimmed.dropLast(unit.length).trim().toDoubleOrNull() ?: return null
        val by = when (unit) {
            "mm" -> 1.0
            "cm" -> 10.0
            "in" -> 25.4
            "pt" -> 25.4 / 72
            "pc" -> 25.4 / 6
            "", "px" -> PX
            else -> return number to "%"
        }
        return number * by to unit
    }

    private fun colour(text: String): Int? {
        val value = text.trim().lowercase()
        if (value.startsWith("#")) {
            val digits = value.drop(1)
            return when (digits.length) {
                3 -> digits.map { "$it$it" }.joinToString("").toIntOrNull(16)
                6 -> digits.toIntOrNull(16)
                else -> null
            }
        }
        if (value.startsWith("rgb")) {
            val parts = value.substringAfter('(').substringBefore(')').split(',').map { it.trim() }
            if (parts.size < 3) return null
            val channels = parts.take(3).map { part -> if (part.endsWith("%")) (part.dropLast(1).toDoubleOrNull() ?: return null) * 2.55 else part.toDoubleOrNull() ?: return null }
            return channels.fold(0) { sum, channel -> (sum shl 8) or channel.toInt().coerceIn(0, 255) }
        }
        return named[value]
    }

    /** Every number in [text], however they are parted: "1.5-2e3,4" is three. */
    private fun numbers(text: String): List<Double> {
        val out = mutableListOf<Double>()
        var at = 0
        while (at < text.length) {
            val start = at
            if (text[at] == '-' || text[at] == '+') at++
            var dot = false
            var digits = 0
            while (at < text.length && (text[at].isDigit() || (text[at] == '.' && !dot))) {
                if (text[at] == '.') dot = true else digits++
                at++
            }
            if (digits > 0 && at < text.length && (text[at] == 'e' || text[at] == 'E')) {
                var end = at + 1
                if (end < text.length && (text[end] == '-' || text[end] == '+')) end++
                if (end < text.length && text[end].isDigit()) {
                    while (end < text.length && text[end].isDigit()) end++
                    at = end
                }
            }
            if (digits > 0) text.substring(start, at).toDoubleOrNull()?.let { out += it } else at = start + 1
        }
        return out
    }

    private fun transform(text: String): Matrix {
        var matrix = Matrix.SAME
        var rest = text
        while (true) {
            val open = rest.indexOf('(')
            val close = rest.indexOf(')')
            if (open < 0 || close < open) break
            val name = rest.substring(0, open).trim().trimStart(',').trim()
            val n = numbers(rest.substring(open + 1, close))
            fun turn(degrees: Double) = (degrees * PI / 180).let { Matrix(cos(it), sin(it), -sin(it), cos(it), 0.0, 0.0) }
            val one = when {
                name == "matrix" && n.size == 6 -> Matrix(n[0], n[1], n[2], n[3], n[4], n[5])
                name == "translate" && n.isNotEmpty() -> Matrix(1.0, 0.0, 0.0, 1.0, n[0], n.getOrElse(1) { 0.0 })
                name == "scale" && n.isNotEmpty() -> Matrix(n[0], 0.0, 0.0, n.getOrElse(1) { n[0] }, 0.0, 0.0)
                name == "rotate" && n.size == 3 -> Matrix(1.0, 0.0, 0.0, 1.0, n[1], n[2]).with(turn(n[0])).with(Matrix(1.0, 0.0, 0.0, 1.0, -n[1], -n[2]))
                name == "rotate" && n.isNotEmpty() -> turn(n[0])
                name == "skewX" && n.isNotEmpty() -> Matrix(1.0, 0.0, tan(n[0] * PI / 180), 1.0, 0.0, 0.0)
                name == "skewY" && n.isNotEmpty() -> Matrix(1.0, tan(n[0] * PI / 180), 0.0, 1.0, 0.0, 0.0)
                else -> Matrix.SAME
            }
            matrix = matrix.with(one)
            rest = rest.substring(close + 1)
        }
        return matrix
    }

    /** The tags of [text] in order, without comments, declarations and what stands between tags. */
    private fun tags(text: String): List<Tag> {
        val out = mutableListOf<Tag>()
        var at = 0
        while (true) {
            val open = text.indexOf('<', at)
            if (open < 0) break
            if (text.startsWith("<!--", open)) {
                at = text.indexOf("-->", open).let { if (it < 0) text.length else it + 3 }
                continue
            }
            if (text.startsWith("<![CDATA[", open)) {
                at = text.indexOf("]]>", open).let { if (it < 0) text.length else it + 3 }
                continue
            }
            val close = closing(text, open)
            if (close < 0) break
            val inside = text.substring(open + 1, close)
            at = close + 1
            if (inside.startsWith("?") || inside.startsWith("!")) continue
            val closes = inside.startsWith("/")
            val empty = inside.endsWith("/")
            val body = inside.removePrefix("/").removeSuffix("/").trim()
            val name = body.takeWhile { !it.isWhitespace() }
            out += Tag(name.substringAfter("svg:"), if (closes) emptyMap() else attributes(body.drop(name.length)), closes, empty)
        }
        return out
    }

    /** Where the tag that opens at [open] closes: the first > outside a quoted value. */
    private fun closing(text: String, open: Int): Int {
        var quote: Char? = null
        for (at in open + 1 until text.length) {
            val char = text[at]
            if (quote != null) {
                if (char == quote) quote = null
            } else if (char == '"' || char == '\'') quote = char
            else if (char == '>') return at
        }
        return -1
    }

    private fun attributes(text: String): Map<String, String> {
        val out = HashMap<String, String>()
        var at = 0
        while (at < text.length) {
            while (at < text.length && text[at].isWhitespace()) at++
            val start = at
            while (at < text.length && text[at] != '=' && !text[at].isWhitespace()) at++
            val name = text.substring(start, at)
            while (at < text.length && text[at].isWhitespace()) at++
            if (at >= text.length || text[at] != '=') continue
            at++
            while (at < text.length && text[at].isWhitespace()) at++
            if (at >= text.length) break
            val quote = text[at]
            if (quote != '"' && quote != '\'') continue
            val end = text.indexOf(quote, at + 1).let { if (it < 0) text.length else it }
            if (name.isNotEmpty()) out[name] = text.substring(at + 1, end).replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
            at = end + 1
        }
        return out
    }

    /** The lines of a path's data, each with whether it closes. */
    private fun path(data: String): List<Pair<List<Curves.P>, Boolean>> {
        val out = mutableListOf<Pair<List<Curves.P>, Boolean>>()
        var points = mutableListOf<Curves.P>()
        fun end(closed: Boolean) {
            if (points.size >= 2) out += points.toList() to closed
            points = mutableListOf()
        }
        var here = Curves.P(0.0, 0.0)
        var first = here
        // The last handle of the curve before, for the smooth commands.
        var handle: Curves.P? = null
        var before = ' '
        var at = 0
        while (at < data.length) {
            val command = data[at]
            if (!command.isLetter() || command == 'e' || command == 'E') {
                at++
                continue
            }
            var end = at + 1
            while (end < data.length && (!data[end].isLetter() || data[end] == 'e' || data[end] == 'E')) end++
            val n = numbers(data.substring(at + 1, end))
            at = end
            val relative = command.isLowerCase()
            fun to(x: Double, y: Double) = if (relative) Curves.P(here.x + x, here.y + y) else Curves.P(x, y)
            fun go(next: Curves.P) {
                if (points.isEmpty()) points += here
                points += next
                here = next
            }
            when (command.uppercaseChar()) {
                'M' -> n.chunked(2).filter { it.size == 2 }.forEachIndexed { index, (x, y) ->
                    val next = to(x, y)
                    if (index == 0) {
                        end(false)
                        here = next
                        first = next
                    } else go(next)
                }
                'L' -> n.chunked(2).filter { it.size == 2 }.forEach { (x, y) -> go(to(x, y)) }
                'H' -> n.forEach { x -> go(Curves.P(if (relative) here.x + x else x, here.y)) }
                'V' -> n.forEach { y -> go(Curves.P(here.x, if (relative) here.y + y else y)) }
                'C' -> n.chunked(6).filter { it.size == 6 }.forEach { c ->
                    val from = here
                    val h2 = to(c[2], c[3])
                    val target = to(c[4], c[5])
                    Curves.cubic(from, to(c[0], c[1]), h2, target).forEach(::go)
                    handle = h2
                }
                'S' -> n.chunked(4).filter { it.size == 4 }.forEach { c ->
                    val from = here
                    val h1 = handle?.takeIf { before in "CS" }?.let { Curves.P(2 * from.x - it.x, 2 * from.y - it.y) } ?: from
                    val h2 = to(c[0], c[1])
                    Curves.cubic(from, h1, h2, to(c[2], c[3])).forEach(::go)
                    handle = h2
                    before = 'S'
                }
                'Q' -> n.chunked(4).filter { it.size == 4 }.forEach { c ->
                    val from = here
                    val h = to(c[0], c[1])
                    Curves.quadratic(from, h, to(c[2], c[3])).forEach(::go)
                    handle = h
                }
                'T' -> n.chunked(2).filter { it.size == 2 }.forEach { c ->
                    val from = here
                    val h = handle?.takeIf { before in "QT" }?.let { Curves.P(2 * from.x - it.x, 2 * from.y - it.y) } ?: from
                    Curves.quadratic(from, h, to(c[0], c[1])).forEach(::go)
                    handle = h
                    before = 'T'
                }
                'A' -> n.chunked(7).filter { it.size == 7 }.forEach { c -> arc(here, c[0], c[1], c[2], c[3] != 0.0, c[4] != 0.0, to(c[5], c[6])).forEach(::go) }
                'Z' -> {
                    end(true)
                    here = first
                }
            }
            before = command.uppercaseChar()
        }
        end(false)
        return out
    }

    /** An arc as a path writes it, from [from] to [to], as points along it. */
    private fun arc(from: Curves.P, rx0: Double, ry0: Double, degrees: Double, large: Boolean, sweep: Boolean, to: Curves.P): List<Curves.P> {
        var rx = abs(rx0)
        var ry = abs(ry0)
        if (rx == 0.0 || ry == 0.0 || (from.x == to.x && from.y == to.y)) return listOf(to)
        val turn = degrees * PI / 180
        val dx = (from.x - to.x) / 2
        val dy = (from.y - to.y) / 2
        val x1 = cos(turn) * dx + sin(turn) * dy
        val y1 = -sin(turn) * dx + cos(turn) * dy
        val wide = x1 * x1 / (rx * rx) + y1 * y1 / (ry * ry)
        if (wide > 1) {
            rx *= sqrt(wide)
            ry *= sqrt(wide)
        }
        val under = rx * rx * y1 * y1 + ry * ry * x1 * x1
        val root = sqrt(((rx * rx * ry * ry - under) / under).coerceAtLeast(0.0)) * if (large == sweep) -1 else 1
        val cx1 = root * rx * y1 / ry
        val cy1 = -root * ry * x1 / rx
        val cx = cos(turn) * cx1 - sin(turn) * cy1 + (from.x + to.x) / 2
        val cy = sin(turn) * cx1 + cos(turn) * cy1 + (from.y + to.y) / 2
        val start = atan2((y1 - cy1) / ry, (x1 - cx1) / rx)
        var through = atan2((-y1 - cy1) / ry, (-x1 - cx1) / rx) - start
        if (sweep && through < 0) through += 2 * PI
        if (!sweep && through > 0) through -= 2 * PI
        return Curves.arc(cx, cy, rx, ry, turn, start, through).dropLast(1) + to
    }
}
