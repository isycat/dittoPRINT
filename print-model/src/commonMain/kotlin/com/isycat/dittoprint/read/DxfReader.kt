package com.isycat.dittoprint.read

import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.Size
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/** Reads the lines of a DXF drawing: lines, polylines with arcs, circles, arcs, ellipses and splines of the model space. */
internal object DxfReader {
    private class Pair(val code: Int, val value: String)
    private class Found(val points: List<Curves.P>, val closed: Boolean, val layer: String, val rgb: Int?)

    /** The first colours of the AutoCAD colour index. */
    private val indexed = mapOf(1 to 0xFF0000, 2 to 0xFFFF00, 3 to 0x00FF00, 4 to 0x00FFFF, 5 to 0x0000FF, 6 to 0xFF00FF, 7 to 0x000000, 8 to 0x808080, 9 to 0xC0C0C0, 30 to 0xFF7F00, 40 to 0xFFBF00)

    fun read(text: String): Drawing {
        val rows = text.lines()
        val pairs = ArrayList<Pair>(rows.size / 2)
        var at = 0
        while (at + 1 < rows.size) {
            val code = rows[at].trim().toIntOrNull() ?: throw IllegalArgumentException("line ${at + 1} is not a DXF group code")
            pairs += Pair(code, rows[at + 1].trim())
            at += 2
        }
        require(pairs.any { it.code == 0 && it.value == "SECTION" }) { "it has no DXF sections" }

        // Millimetres to one unit of the file, from the header.
        var unit = 1.0
        var units = "mm"
        val layerColours = HashMap<String, Int>()
        var section = ""
        val found = mutableListOf<Found>()
        var index = 0
        var polyline: MutableList<Pair>? = null
        val vertices = mutableListOf<List<Pair>>()
        while (index < pairs.size) {
            val pair = pairs[index]
            if (pair.code == 0 && pair.value == "SECTION") {
                section = pairs.getOrNull(index + 1)?.value.orEmpty()
                index += 2
                continue
            }
            if (section == "HEADER" && pair.code == 9 && pair.value == "\$INSUNITS") {
                when (pairs.getOrNull(index + 1)?.value?.toIntOrNull()) {
                    1 -> { unit = 25.4; units = "in" }
                    2 -> { unit = 304.8; units = "ft" }
                    5 -> { unit = 10.0; units = "cm" }
                    6 -> { unit = 1000.0; units = "m" }
                }
            }
            if (pair.code != 0) {
                index++
                continue
            }
            // An entity or a table entry: its groups up to the next 0.
            var end = index + 1
            while (end < pairs.size && pairs[end].code != 0) end++
            val groups = pairs.subList(index + 1, end)
            if (section == "TABLES" && pair.value == "LAYER") {
                val name = groups.firstOrNull { it.code == 2 }?.value
                val colour = groups.firstOrNull { it.code == 62 }?.value?.toIntOrNull()
                if (name != null && colour != null) indexed[kotlin.math.abs(colour)]?.let { layerColours[name] = it }
            }
            if (section == "ENTITIES") when (pair.value) {
                "POLYLINE" -> {
                    polyline = groups.toMutableList()
                    vertices.clear()
                }
                "VERTEX" -> if (polyline != null) vertices += groups.toList()
                "SEQEND" -> {
                    polyline?.let { head -> found += polyline(head, vertices.map { vertex -> Triple(number(vertex, 10), number(vertex, 20), number(vertex, 42)) }, layerColours) }
                    polyline = null
                }
                else -> entity(pair.value, groups, layerColours)?.let { found += it }
            }
            index = end
        }
        require(found.isNotEmpty()) { "it has no lines dittoPRINT reads" }

        // DXF counts up from the bottom left: turned over, and moved to start at the top left corner.
        val all = found.flatMap { it.points }
        val left = all.minOf { it.x }
        val top = all.maxOf { it.y }
        val lines = found.map { line -> DrawnLine(line.points.map { Point(Length((it.x - left) * unit), Length((top - it.y) * unit)) }, line.closed, line.layer, line.rgb) }
        return Drawing(lines, Size(Length((all.maxOf { it.x } - left) * unit), Length((top - all.minOf { it.y }) * unit)), units)
    }

    private fun number(groups: List<Pair>, code: Int): Double = groups.firstOrNull { it.code == code }?.value?.toDoubleOrNull() ?: 0.0

    private fun colour(groups: List<Pair>, layer: String, layers: Map<String, Int>): Int? {
        groups.firstOrNull { it.code == 420 }?.value?.toIntOrNull()?.let { return it and 0xFFFFFF }
        val own = groups.firstOrNull { it.code == 62 }?.value?.toIntOrNull()
        // 256 is "by layer".
        return if (own != null && own != 256 && own != 0) indexed[own] else layers[layer]
    }

    private fun polyline(head: List<Pair>, vertices: List<Triple<Double, Double, Double>>, layers: Map<String, Int>): Found {
        val layer = head.firstOrNull { it.code == 8 }?.value ?: "0"
        val closed = (number(head, 70).toInt() and 1) == 1
        val points = mutableListOf<Curves.P>()
        vertices.forEachIndexed { index, (x, y, _) ->
            val here = Curves.P(x, y)
            if (index == 0) points += here
            else points += Curves.bulge(Curves.P(vertices[index - 1].first, vertices[index - 1].second), here, vertices[index - 1].third)
        }
        if (closed && vertices.size > 1 && vertices.last().third != 0.0) {
            points += Curves.bulge(Curves.P(vertices.last().first, vertices.last().second), Curves.P(vertices[0].first, vertices[0].second), vertices.last().third).dropLast(1)
        }
        return Found(points, closed, layer, colour(head, layer, layers))
    }

    private fun entity(kind: String, groups: List<Pair>, layers: Map<String, Int>): Found? {
        val layer = groups.firstOrNull { it.code == 8 }?.value ?: "0"
        val rgb = colour(groups, layer, layers)
        // Paper space holds the sheet's frame and title, not the drawing.
        if (number(groups, 67) == 1.0) return null
        return when (kind) {
            "LINE" -> Found(listOf(Curves.P(number(groups, 10), number(groups, 20)), Curves.P(number(groups, 11), number(groups, 21))), false, layer, rgb)
            "LWPOLYLINE" -> {
                val vertices = mutableListOf<Triple<Double, Double, Double>>()
                for (group in groups) when (group.code) {
                    10 -> vertices += Triple(group.value.toDoubleOrNull() ?: 0.0, 0.0, 0.0)
                    20 -> if (vertices.isNotEmpty()) vertices[vertices.lastIndex] = vertices.last().copy(second = group.value.toDoubleOrNull() ?: 0.0)
                    42 -> if (vertices.isNotEmpty()) vertices[vertices.lastIndex] = vertices.last().copy(third = group.value.toDoubleOrNull() ?: 0.0)
                }
                if (vertices.size < 2) null else polyline(groups, vertices, layers)
            }
            "CIRCLE" -> Found(Curves.arc(number(groups, 10), number(groups, 20), number(groups, 40), number(groups, 40), 0.0, 0.0, 2 * PI), true, layer, rgb)
            "ARC" -> {
                val from = number(groups, 50) * PI / 180
                var sweep = number(groups, 51) * PI / 180 - from
                if (sweep <= 0) sweep += 2 * PI
                Found(Curves.arc(number(groups, 10), number(groups, 20), number(groups, 40), number(groups, 40), 0.0, from, sweep, withStart = true), false, layer, rgb)
            }
            "ELLIPSE" -> {
                val ax = number(groups, 11)
                val ay = number(groups, 21)
                val major = hypot(ax, ay)
                val from = number(groups, 41)
                val to = groups.firstOrNull { it.code == 42 }?.value?.toDoubleOrNull() ?: (2 * PI)
                val whole = to - from >= 2 * PI - 1e-9
                Found(Curves.arc(number(groups, 10), number(groups, 20), major, major * number(groups, 40), atan2(ay, ax), from, to - from, withStart = !whole), whole, layer, rgb)
            }
            "SPLINE" -> spline(groups)?.let { Found(it, (number(groups, 70).toInt() and 1) == 1, layer, rgb) }
            else -> null
        }
    }

    /** A spline as points along it, from its control points and knots; through its fit points where it has only those. */
    private fun spline(groups: List<Pair>): List<Curves.P>? {
        val xs = groups.filter { it.code == 10 }.map { it.value.toDoubleOrNull() ?: 0.0 }
        val ys = groups.filter { it.code == 20 }.map { it.value.toDoubleOrNull() ?: 0.0 }
        val control = xs.zip(ys) { x, y -> Curves.P(x, y) }
        val knots = groups.filter { it.code == 40 }.map { it.value.toDoubleOrNull() ?: 0.0 }
        val degree = number(groups, 71).toInt().coerceAtLeast(1)
        if (control.size <= degree || knots.size != control.size + degree + 1) {
            val fit = groups.filter { it.code == 11 }.map { it.value.toDoubleOrNull() ?: 0.0 }.zip(groups.filter { it.code == 21 }.map { it.value.toDoubleOrNull() ?: 0.0 }) { x, y -> Curves.P(x, y) }
            return fit.ifEmpty { control }.takeIf { it.size >= 2 }
        }
        val from = knots[degree]
        val to = knots[control.size]
        val pieces = (control.size * 8).coerceAtLeast(16)
        return (0..pieces).map { piece ->
            val t = (from + (to - from) * piece / pieces).coerceAtMost(to - 1e-9 * (to - from))
            var span = degree
            while (span < control.size - 1 && knots[span + 1] <= t) span++
            val x = DoubleArray(degree + 1) { control[span - degree + it].x }
            val y = DoubleArray(degree + 1) { control[span - degree + it].y }
            for (level in 1..degree) for (at in degree downTo level) {
                val low = knots[span - degree + at]
                val high = knots[span + 1 + at - level]
                val share = if (high == low) 0.0 else (t - low) / (high - low)
                x[at] = (1 - share) * x[at - 1] + share * x[at]
                y[at] = (1 - share) * y[at - 1] + share * y[at]
            }
            Curves.P(x[degree], y[degree])
        }
    }
}
