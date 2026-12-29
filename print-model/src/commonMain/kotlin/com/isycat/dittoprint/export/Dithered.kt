package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.Tone
import kotlin.math.roundToInt

/** A part of a picture to turn into dots [dot] pixels wide, the first at its top left corner. */
data class DotArea(val x: Int, val y: Int, val width: Int, val height: Int, val dot: Int)

/**
 * Passes an RGBA picture on to [to] with the tones in [areas] turned into dots, each solid or clear, by Floyd and
 * Steinberg's error diffusion over each dot's share of cover: about 30 of 100 dots are solid where the picture is 30%
 * opaque. A dot has the colour of what is under it. A dot that is wholly clear or solid stays so, so edges keep their
 * shape and no ink goes where there was none.
 */
class Dithered(private val width: Int, areas: List<DotArea>, private val to: PictureRows) : PictureRows {
    private class Area(val at: DotArea, val left: Int, val right: Int) {
        val columns = (at.width + at.dot - 1) / at.dot

        // The error carried to this row's dots and the next row's, with one more at each end.
        var here = DoubleArray(columns + 2)
        var next = DoubleArray(columns + 2)
        var row = 0

        /** The first row of the picture that the dots not yet made need. */
        val needs: Int get() = at.y + row * at.dot
        val done: Boolean get() = row * at.dot >= at.height

        /** The row after the last of the next row of dots. */
        val until: Int get() = at.y + minOf((row + 1) * at.dot, at.height)
    }

    private val areas = areas.filter { it.width > 0 && it.height > 0 && it.dot > 0 }.map { Area(it, maxOf(it.x, 0), minOf(it.x + it.width, width)) }
    private val waiting = ArrayDeque<ByteArray>()
    private var passed = 0

    private fun dots(area: Area) {
        val at = area.at
        val from = maxOf(area.needs, passed)
        val rows = (from until area.until).map { waiting[it - passed] }
        // Every other row runs from right to left, so that the error does not drift one way into streaks.
        val forward = area.row % 2 == 0
        for (step in 0 until area.columns) {
            val column = if (forward) step else area.columns - 1 - step
            val left = maxOf(at.x + column * at.dot, area.left)
            val right = minOf(at.x + (column + 1) * at.dot, area.right)
            if (left >= right) continue
            var cover = 0L
            var red = 0L
            var green = 0L
            var blue = 0L
            for (row in rows) for (x in left until right) {
                val a = row[x * 4 + 3].toLong() and 0xFF
                if (a == 0L) continue
                cover += a
                red += (row[x * 4].toLong() and 0xFF) * a
                green += (row[x * 4 + 1].toLong() and 0xFF) * a
                blue += (row[x * 4 + 2].toLong() and 0xFF) * a
            }
            val whole = 255L * rows.size * (right - left)
            val solid = cover == whole || cover > 0 && run {
                val slot = column + 1
                val ahead = if (forward) slot + 1 else slot - 1
                val behind = if (forward) slot - 1 else slot + 1
                val value = cover.toDouble() / whole + area.here[slot]
                val on = value >= 0.5
                val error = value - if (on) 1.0 else 0.0
                area.here[ahead] += error * 7 / 16
                area.next[behind] += error * 3 / 16
                area.next[slot] += error * 5 / 16
                area.next[ahead] += error * 1 / 16
                on
            }
            for (row in rows) for (x in left until right) {
                row[x * 4] = if (solid) (red / cover).toByte() else 0
                row[x * 4 + 1] = if (solid) (green / cover).toByte() else 0
                row[x * 4 + 2] = if (solid) (blue / cover).toByte() else 0
                row[x * 4 + 3] = if (solid) -1 else 0
            }
        }
        area.here = area.next.also { area.next = area.here }
        area.next.fill(0.0)
        area.row++
    }

    override fun rows(pixels: ByteArray, count: Int, offset: Int) {
        for (row in 0 until count) {
            waiting += pixels.copyOfRange(offset + row * width * 4, offset + (row + 1) * width * 4)
            pass(passed + waiting.size)
        }
    }

    /** Makes the dots whose rows are all here, [taken] so far, and sends on the rows no other dot needs. */
    private fun pass(taken: Int) {
        for (area in areas) while (!area.done && area.until <= taken) dots(area)
        val needed = areas.minOfOrNull { if (it.done) taken else it.needs } ?: taken
        while (passed < minOf(needed, taken)) {
            to.rows(waiting.removeFirst(), 1)
            passed++
        }
    }

    override fun end(): ByteArray {
        while (waiting.isNotEmpty()) {
            to.rows(waiting.removeFirst(), 1)
            passed++
        }
        return to.end()
    }
}

/** The picture as [tone] prints it, on a paper of which a millimetre is [scale] of its pixels. */
fun Pixels.toned(tone: Tone, scale: Double): Pixels {
    if (tone == Tone.NONE) return this
    val out = rgba.copyOf()
    if (tone.opacity < 1 || tone.brightness < 1) {
        val colours = ByteArray(256) { (it * tone.brightness).roundToInt().toByte() }
        val covers = ByteArray(256) { (it * tone.opacity).roundToInt().toByte() }
        for (at in out.indices step 4) {
            for (channel in 0 until 3) out[at + channel] = colours[out[at + channel].toInt() and 0xFF]
            out[at + 3] = covers[out[at + 3].toInt() and 0xFF]
        }
    }
    val dot = tone.dot ?: return Pixels(width, height, out)
    val made = ByteArray(out.size)
    var at = 0
    val rows = Dithered(width, listOf(DotArea(0, 0, width, height, dotPixels(dot.mm, scale))), object : PictureRows {
        override fun rows(pixels: ByteArray, count: Int, offset: Int) {
            pixels.copyInto(made, at, offset, offset + count * width * 4)
            at += count * width * 4
        }

        override fun end() = made
    })
    rows.rows(out, height)
    return Pixels(width, height, rows.end())
}

/** How many pixels wide a dot of [mm] is where a millimetre is [scale] pixels. */
fun dotPixels(mm: Double, scale: Double): Int = (mm * scale).roundToInt().coerceAtLeast(1)

/** The rows of [source] as a picture [width] by [height] pixels large, each pixel mixed of the four it lies between. */
class Sampled(private val source: Pixels, private val width: Int, private val height: Int) {
    private val same = source.width == width && source.height == height

    // Where each column reads the source: a whole pixel, and how far towards the next in 256ths.
    private val columns = IntArray(width)
    private val shares = IntArray(width)

    init {
        for (x in 0 until width) {
            val at = if (same) x.toDouble() else ((x + 0.5) * source.width / width - 0.5).coerceIn(0.0, source.width - 1.0)
            columns[x] = at.toInt().coerceAtMost(source.width - 1)
            shares[x] = ((at - at.toInt()) * 256).toInt()
        }
    }

    /** Writes [count] pixels of row [y] into [out], from column [x] on. Past the picture's edges its outermost pixels go on. */
    fun row(y: Int, x: Int, count: Int, out: ByteArray, offset: Int = 0) {
        val inside = y.coerceIn(0, height - 1)
        val at = if (same) inside.toDouble() else ((inside + 0.5) * source.height / height - 0.5).coerceIn(0.0, source.height - 1.0)
        val row = at.toInt().coerceAtMost(source.height - 1)
        val next = minOf(row + 1, source.height - 1)
        val down = if (same) 0 else ((at - row) * 256).toInt()
        val from = source.rgba
        for (step in 0 until count) {
            val place = (x + step).coerceIn(0, width - 1)
            val column = columns[place]
            val share = shares[place]
            val a = (row * source.width + column) * 4
            val to = offset + step * 4
            if (share == 0 && down == 0) {
                for (channel in 0 until 4) out[to + channel] = from[a + channel]
                continue
            }
            val beside = minOf(column + 1, source.width - 1)
            val b = (row * source.width + beside) * 4
            val c = (next * source.width + column) * 4
            val d = (next * source.width + beside) * 4
            for (channel in 0 until 4) {
                val upper = (from[a + channel].toInt() and 0xFF) * (256 - share) + (from[b + channel].toInt() and 0xFF) * share
                val lower = (from[c + channel].toInt() and 0xFF) * (256 - share) + (from[d + channel].toInt() and 0xFF) * share
                out[to + channel] = ((upper * (256 - down) + lower * down + 32768) shr 16).toByte()
            }
        }
    }
}

/** The picture [toWidth] by [toHeight] pixels large, with its outermost pixels repeated past it by so many pixels on each side. */
fun Pixels.sized(toWidth: Int, toHeight: Int, left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0): Pixels {
    val rows = Sampled(this, toWidth, toHeight)
    val across = left + toWidth + right
    val down = top + toHeight + bottom
    val out = ByteArray(across * down * 4)
    for (y in 0 until down) rows.row(y - top, -left, across, out, y * across * 4)
    return Pixels(across, down, out)
}
