package com.isycat.dittoprint.export

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class ShrunkTest {
    /** Keeps the rows it is given. */
    private class Kept(val width: Int) : PictureRows {
        val rows = ArrayList<ByteArray>()

        override fun rows(pixels: ByteArray, count: Int, offset: Int) {
            for (row in 0 until count) rows += pixels.copyOfRange(offset + row * width * 4, offset + (row + 1) * width * 4)
        }

        override fun end() = ByteArray(0)

        fun alpha(x: Int, y: Int) = rows[y][x * 4 + 3].toInt() and 0xFF
    }

    /** A picture [width] × [height] whose alpha [alpha] gives, shrunk by [radius], fed [strip] rows at a time. */
    private fun shrunk(width: Int, height: Int, radius: Double, strip: Int, alpha: (x: Int, y: Int) -> Int): Kept {
        val kept = Kept(width)
        val shrunk = Shrunk(width, radius, kept)
        var top = 0
        while (top < height) {
            val rows = minOf(strip, height - top)
            val pixels = ByteArray(rows * width * 4)
            for (y in 0 until rows) for (x in 0 until width) {
                pixels[(y * width + x) * 4] = 9
                pixels[(y * width + x) * 4 + 3] = alpha(x, top + y).toByte()
            }
            shrunk.rows(pixels, rows)
            top += rows
        }
        shrunk.end()
        return kept
    }

    @Test
    fun `each pixel is as clear as the clearest within the radius`() {
        val width = 23
        val height = 19
        val alpha = { x: Int, y: Int -> if (x in 4..17 && y in 3..14) 255 - (x * 7 + y * 13) % 60 else 0 }
        for (radius in listOf(1.0, 2.5, 4.45)) for (strip in listOf(1, 5, 64)) {
            val kept = shrunk(width, height, radius, strip, alpha)
            assertEquals(height, kept.rows.size)
            for (y in 0 until height) for (x in 0 until width) {
                var least = 255
                for (dy in -5..5) for (dx in -5..5) {
                    if (dx * dx + dy * dy > radius * radius) continue
                    if (x + dx !in 0 until width || y + dy !in 0 until height) continue
                    least = minOf(least, alpha(x + dx, y + dy))
                }
                assertEquals(least, kept.alpha(x, y), "at $x, $y with radius $radius in strips of $strip")
                assertEquals(9, kept.rows[y][x * 4].toInt())
            }
        }
    }

    @Test
    fun `the picture's own border is not an edge`() {
        val kept = shrunk(8, 6, 2.0, 3) { _, _ -> 255 }
        for (y in 0 until 6) assertContentEquals(IntArray(8) { 255 }, IntArray(8) { kept.alpha(it, y) })
    }
}

class DrawnLayersTest {
    private val white = com.isycat.dittoprint.model.Layer("w", "White", com.isycat.dittoprint.model.LayerRole.WHITE)
    private val color = com.isycat.dittoprint.model.Layer("c", "Color", com.isycat.dittoprint.model.LayerRole.COLOR)
    private val depth = com.isycat.dittoprint.model.Layer("d", "Depth", com.isycat.dittoprint.model.LayerRole.DEPTH)

    @Test
    fun `white ink and height maps do not cover the colour in a picture of several layers`() {
        assertEquals(listOf(false, true, false), listOf(white, color, depth).map { SheetPng.drawn(it, listOf(white, color, depth)) })
        // Alone, each is shown.
        assertEquals(true, SheetPng.drawn(white, listOf(white)))
        assertEquals(true, SheetPng.drawn(depth, listOf(depth)))
        assertEquals(listOf(true, false), listOf(white, depth).map { SheetPng.drawn(it, listOf(white, depth)) })
    }
}
