package com.isycat.dittoprint.export

import kotlin.math.sqrt

/** Takes a picture a few rows at a time and gives its file at the end. */
interface PictureRows {
    /** Adds [count] rows of RGBA pixels from [pixels], starting at [offset]. */
    fun rows(pixels: ByteArray, count: Int, offset: Int = 0)

    fun end(): ByteArray
}

/**
 * Passes an RGBA picture on to [to] with what is drawn ending [radius] pixels inside its own edge: each pixel is as clear
 * as the clearest pixel within that distance. The picture's own border does not count as an edge.
 */
class Shrunk(private val width: Int, private val radius: Double, private val to: PictureRows) : PictureRows {
    private val reach = radius.toInt()

    /** How far to each side a row [away] rows off is looked at. */
    private val halves = IntArray(reach + 1) { away -> sqrt(radius * radius - away * away).toInt() }
    private val widest = halves.max()

    /** A row waiting for the rows after it: its pixels, and the least alpha within each distance to the sides. Null where the row is clear throughout. */
    private class Row(val pixels: ByteArray, val least: Array<ByteArray>?)

    private val waiting = ArrayDeque<Row>()

    /** How many rows have gone on to [to]. */
    private var passed = 0
    private var taken = 0

    private fun least(pixels: ByteArray): Array<ByteArray>? {
        val own = ByteArray(width) { pixels[it * 4 + 3] }
        if (own.all { it.toInt() == 0 }) return null
        val out = ArrayList<ByteArray>(widest + 1)
        out += own
        // The least within one more pixel to each side is the least of the pixel's and its two neighbours' so far.
        for (half in 1..widest) {
            val before = out[half - 1]
            out += ByteArray(width) { x ->
                val left = before[maxOf(x - 1, 0)].toInt() and 0xFF
                val right = before[minOf(x + 1, width - 1)].toInt() and 0xFF
                minOf(left, right, before[x].toInt() and 0xFF).toByte()
            }
        }
        return out.toTypedArray()
    }

    /** Sends on the row [at] of the waiting ones, the first of which is row [first] of the picture. */
    private fun pass(at: Int) {
        val row = waiting[at]
        val out = row.pixels
        if (row.least == null) {
            to.rows(out, 1)
            return
        }
        val alpha = IntArray(width) { 255 }
        for (away in -reach..reach) {
            val other = waiting.getOrNull(at + away) ?: continue
            val least = other.least?.get(halves[if (away < 0) -away else away])
            for (x in 0 until width) {
                val value = if (least == null) 0 else least[x].toInt() and 0xFF
                if (value < alpha[x]) alpha[x] = value
            }
        }
        for (x in 0 until width) out[x * 4 + 3] = alpha[x].toByte()
        to.rows(out, 1)
    }

    override fun rows(pixels: ByteArray, count: Int, offset: Int) {
        for (row in 0 until count) {
            val own = pixels.copyOfRange(offset + row * width * 4, offset + (row + 1) * width * 4)
            waiting += Row(own, least(own))
            taken++
            // A row goes on once every row within reach below it is here.
            if (taken - passed > reach) {
                pass(passed - (taken - waiting.size))
                passed++
                // Rows no later row looks at are let go.
                while (taken - waiting.size < passed - reach) waiting.removeFirst()
            }
        }
    }

    override fun end(): ByteArray {
        while (passed < taken) {
            pass(passed - (taken - waiting.size))
            passed++
        }
        waiting.clear()
        return to.end()
    }
}
