package com.isycat.dittoprint.export

import kotlin.math.abs

/*
 * Makes a picture ready to have its outermost pixels repeated past it, over the gap to its neighbour. The outermost row
 * of a card's picture is a poor colour for that: its corners can be rounded, which leaves notches where cards meet, its
 * rim can be soft, and a scan can have a fringe there. The rules and sizes are those of cardSTUDIO's fill.
 */

private const val ALPHA_TOLERANCE = 6

/** How deep a soft rim can be, as a share of the shorter side, and at least so many pixels. */
private const val RIM_SHARE = 0.0025
private const val MIN_RIM = 2

/** How deep the run of pixels is that an edge's colour is the median of: an outline half as deep is outvoted. */
private const val RUN_SHARE = 0.006
private const val MIN_RUN = 7

/**
 * This picture with rounded corners squared off, soft edges painted solid, and its outermost pixels in the colour that
 * each edge has a little way in. An edge the picture does not reach stays clear.
 */
fun Pixels.edged(): Pixels {
    val side = minOf(width, height)
    if (side < 2) return this
    val out = Pixels(width, height, rgba.copyOf())
    val squared = Corners.square(this, out)
    val rim = maxOf(MIN_RIM, (side * RIM_SHARE).toInt()).coerceAtMost(side / 2)
    val run = maxOf(MIN_RUN, (side * RUN_SHARE).toInt()).coerceAtMost(side / 2)
    val w = width
    val h = height
    val top = out.edge(w, rim, run) { along, depth -> depth * w + along }
    val bottom = out.edge(w, rim, run) { along, depth -> (h - 1 - depth) * w + along }
    val left = out.edge(h, rim, run) { along, depth -> along * w + depth }
    val right = out.edge(h, rim, run) { along, depth -> along * w + w - 1 - depth }
    // Beside a squared corner the edge crosses the lines carried on from the other edge: the straight part's colour is taken.
    top.evenOut(squared[0], squared[1])
    bottom.evenOut(squared[2], squared[3])
    left.evenOut(squared[0], squared[2])
    right.evenOut(squared[1], squared[3])
    for (y in 0 until h) {
        out[y * w] = left[y]
        out[y * w + w - 1] = right[y]
    }
    for (x in 0 until w) {
        out[x] = top[x]
        out[(h - 1) * w + x] = bottom[x]
    }
    return out
}

/** The pixel at [index], alpha in the highest byte, then red, green and blue. */
private operator fun Pixels.get(index: Int): Int {
    val at = index * 4
    return (rgba[at + 3].toInt() and 0xFF shl 24) or (rgba[at].toInt() and 0xFF shl 16) or (rgba[at + 1].toInt() and 0xFF shl 8) or (rgba[at + 2].toInt() and 0xFF)
}

private operator fun Pixels.set(index: Int, colour: Int) {
    val at = index * 4
    rgba[at] = (colour shr 16).toByte()
    rgba[at + 1] = (colour shr 8).toByte()
    rgba[at + 2] = colour.toByte()
    rgba[at + 3] = (colour ushr 24).toByte()
}

/** The colours of an edge [length] pixels long, 0 where the picture does not reach it; its soft rim is painted in them. [at] gives the pixel so far along and so deep. */
private inline fun Pixels.edge(length: Int, rim: Int, run: Int, at: (along: Int, depth: Int) -> Int): IntArray {
    val column = IntArray(rim + run)
    val pixels = IntArray(run)
    val sorted = IntArray(run)
    return IntArray(length) { along ->
        var most = 0
        for (depth in column.indices) {
            column[depth] = this[at(along, depth)]
            most = maxOf(most, column[depth] ushr 24)
        }
        // A layer that is clear in part counts as solid at its own opacity.
        val solid = (most - ALPHA_TOLERANCE).coerceAtLeast(1)
        val start = (0 until rim).firstOrNull { (column[it] ushr 24) >= solid }
        if (start == null) 0 else {
            for (i in 0 until run) pixels[i] = column[start + i]
            val colour = median(pixels, sorted)
            for (depth in 0 until start) this[at(along, depth)] = colour
            colour
        }
    }
}

/** Gives the first [start] colours the one after them, and the last [end] the one before them. */
private fun IntArray.evenOut(start: Int, end: Int) {
    if (start in 1 until size) fill(this[start], 0, start)
    if (end in 1 until size) fill(this[lastIndex - end], size - end, size)
}

private fun median(pixels: IntArray, sorted: IntArray = IntArray(pixels.size)): Int {
    var colour = 0
    for (shift in 24 downTo 0 step 8) {
        for (i in pixels.indices) sorted[i] = pixels[i] ushr shift and 0xFF
        sorted.sort()
        colour = colour or (sorted[sorted.size / 2] shl shift)
    }
    return colour
}

/**
 * Squares off rounded corners. A corner is rounded where its own pixel is clear, or a flat background (a scan on white),
 * and the card begins within [MAX_RADIUS] of it along both edges. What lies outside the curve, and a band inside it that
 * holds a soft rim or an outline, is painted as the two straight edges carried on, meeting on the diagonal.
 */
private object Corners {
    /** The largest radius looked for, as a share of the shorter side; a card's is about 0.05. */
    private const val MAX_RADIUS = 0.1
    private const val CARD_SHARE = 0.75
    private const val FRINGE_SHARE = 0.005
    private const val MIN_RUN = 5
    private const val RUN_SHARE = 0.005
    private const val MIN_COLOUR_DISTANCE = 48
    private const val MIN_ROUNDING = 2
    private const val MAX_ASPECT = 2
    private const val DIAGONAL_SHARE = 0.2
    private const val MIN_BAND = 4
    private const val BAND_SHARE = 0.006

    /** Squares the corners of [from] in [to], a copy of it: how far each was painted along its edges, top left, top right, bottom left, bottom right; 0 for one that is not rounded. */
    fun square(from: Pixels, to: Pixels): IntArray {
        val side = minOf(from.width, from.height)
        val reach = (side * MAX_RADIUS).toInt().coerceIn(1, side - 1)
        return IntArray(4) { Corner(from, right = it % 2 == 1, bottom = it >= 2, side, reach).run { if (rounded) fill(to) else 0 } }
    }

    /** One corner of [image]: a position is so many pixels from it along its row and down its column. */
    private class Corner(private val image: Pixels, private val right: Boolean, private val bottom: Boolean, private val side: Int, private val reach: Int) {
        private fun index(i: Int, j: Int) = (if (bottom) image.height - 1 - j else j) * image.width + if (right) image.width - 1 - i else i
        private fun pixel(i: Int, j: Int) = image[index(i, j)]
        private fun alpha(i: Int, j: Int) = pixel(i, j) ushr 24

        private val edgeAlpha = minOf(alpha(reach, 0), alpha(0, reach))
        private val solid = (edgeAlpha - ALPHA_TOLERANCE).coerceAtLeast(1)

        /** The flat colour a scan's corner is rounded off to; null where the corner is clear. */
        private val background = pixel(0, 0).takeIf { alpha(0, 0) >= solid }
        private val cardDistance = background?.let { (minOf(distance(it, pixel(reach, 0)), distance(it, pixel(0, reach))) * CARD_SHARE).toInt() } ?: 0

        private fun card(i: Int, j: Int) = alpha(i, j) >= solid && (background == null || distance(pixel(i, j), background) > cardDistance)

        /** How far along each edge the card begins; null where it does not within [reach]. */
        private val across = (0 until reach).firstOrNull { card(it, 0) }
        private val down = (0 until reach).firstOrNull { card(0, it) }

        val rounded: Boolean get() = edgeAlpha > 0 && across != null && down != null && !card(0, 0) && (background == null || looksRound(across, down))

        /** A flat corner is a rounded one only where it is about as far along both edges and on the diagonal: a picture's own corner stays. */
        private fun looksRound(a: Int, d: Int) = cardDistance >= MIN_COLOUR_DISTANCE && a >= MIN_ROUNDING && d >= MIN_ROUNDING &&
            maxOf(a, d) <= minOf(a, d) * MAX_ASPECT && !card((a * DIAGONAL_SHARE).toInt(), (d * DIAGONAL_SHARE).toInt())

        /** A scan's curve fades into its background over some pixels, which are painted over too. */
        private val fringe = if (background == null) 0 else 1 + (side * FRINGE_SHARE).toInt()
        private val band = MIN_BAND + (side * BAND_SHARE).toInt()

        fun fill(to: Pixels): Int {
            val a = across ?: 0
            val d = down ?: 0
            val extent = (maxOf(a, d) + fringe + 1).coerceAtMost(reach)
            val rowStart = IntArray(extent) { j -> (0 until reach).firstOrNull { card(it, j) } ?: 0 }
            val columnStart = IntArray(extent) { i -> (0 until reach).firstOrNull { card(i, it) } ?: 0 }
            // Each edge's colour at each depth, the median of a short run where the edge is straight.
            val run = MIN_RUN + (side * RUN_SHARE).toInt()
            val top = IntArray(extent) { depth -> median(IntArray(run) { pixel(extent + it, depth) }) }
            val left = IntArray(extent) { depth -> median(IntArray(run) { pixel(depth, extent + it) }) }
            for (j in 0 until extent) for (i in 0 until extent) {
                val nearI = (i - fringe).coerceAtLeast(0)
                val nearJ = (j - fringe).coerceAtLeast(0)
                val outside = nearI < rowStart[nearJ] || nearJ < columnStart[nearI]
                if (!outside && !nearCurve(i, j, (a + fringe).toDouble(), (d + fringe).toDouble())) continue
                to[index(i, j)] = if (i < j) left[i] else if (i > j) top[j] else mix(left[i], top[j])
            }
            return extent
        }

        /** Whether the pixel is inside the curve of radii [rx] and [ry] but within [band] of it. */
        private fun nearCurve(i: Int, j: Int, rx: Double, ry: Double): Boolean {
            if (i >= rx || j >= ry) return false
            if (rx <= band || ry <= band) return true
            val dx = (rx - (i + 0.5)) / (rx - band)
            val dy = (ry - (j + 0.5)) / (ry - band)
            return dx * dx + dy * dy > 1
        }
    }

    private fun distance(a: Int, b: Int): Int = (0..16 step 8).sumOf { abs((a shr it and 0xFF) - (b shr it and 0xFF)) }

    private fun mix(a: Int, b: Int): Int = (0..24 step 8).fold(0) { colour, shift -> colour or (((a ushr shift and 0xFF) + (b ushr shift and 0xFF)) / 2 shl shift) }
}
