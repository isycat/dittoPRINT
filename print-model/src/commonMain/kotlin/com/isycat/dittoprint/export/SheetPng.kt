package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.CutLines
import com.isycat.dittoprint.model.Insets
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * One sheet of a grid document as a PNG at print resolution: the pictures of the chosen layers in their cells, the back
 * layer first. The sheet is made a strip of rows at a time, since a whole A4 sheet at 1130 DPI is half a gigabyte of pixels.
 */
class SheetPng(
    private val document: PrintDocument,
    private val sheet: Int,
    /** The layers to draw, by id. One for a picture of that layer alone. */
    private val layers: Set<String>,
    val dpi: Double,
    /** White paper under the pictures; clear where false. */
    private val white: Boolean,
    private val source: ExportSource,
    /** How far inside its own edge what is drawn ends. */
    private val shrink: Length = Length.ZERO,
) {
    private val scale = dpi / 25.4
    val width: Int = (document.sheet.width.mm * scale).roundToInt().coerceAtLeast(1)
    val height: Int = (document.sheet.height.mm * scale).roundToInt().coerceAtLeast(1)

    /** A picture placed on the sheet: its cell's box in pixels, and how far its edge pixels are spread past it. */
    private class Placed(val source: String, val x: Int, val y: Int, val w: Int, val h: Int, val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val from: Int get() = y - top
        val until: Int get() = y + h + bottom
    }

    /** The pictures being drawn, read as the strips reach them and let go once the strips are past: a sheet's worth at full size does not fit in memory at once. */
    private val read = HashMap<String, Pixels?>()

    /** A cut outline to draw: a cell's box in millimetres. */
    private val outlines = ArrayList<Rect>()
    private val placed = ArrayList<Placed>()
    val problems = ArrayList<String>()

    private fun px(mm: Double) = (mm * scale).roundToInt()

    private suspend fun place() {
        val grid = document.grid ?: return
        val places = grid.cells(document.sheet)
        val items = document.sheets().getOrNull(sheet).orEmpty()
        val inks = document.layers.filter { it.id in layers && !it.role.line }
        for (layer in document.layers.asReversed()) {
            if (layer.id !in layers) continue
            if (layer.role == LayerRole.CUT) {
                if (grid.cutLines in listOf(CutLines.SQUARE, CutLines.ROUND, CutLines.ELLIPSE)) outlines += places.take(items.size)
                continue
            }
            if (layer.role.line || !drawn(layer, inks)) continue
            items.forEachIndexed { index, item ->
                val picture = item.images.firstOrNull { it.layer == layer.id } ?: return@forEachIndexed
                val box = places[index]
                val by = if (grid.fillGaps) grid.spread(document.sheet, index) else Insets.NONE
                val x = px(box.x.mm)
                val y = px(box.y.mm)
                // The far edge is rounded on its own, so that neighbours with no gap share an edge.
                val w = px(box.right.mm) - x
                val h = px(box.bottom.mm) - y
                if (w <= 0 || h <= 0) return@forEachIndexed
                placed += Placed(picture.source, x, y, w, h, px(by.left.mm), px(by.top.mm), px(by.right.mm), px(by.bottom.mm))
            }
        }
    }

    /** Lays [source]'s pixel over the one at [at] in [strip]. */
    private fun over(strip: ByteArray, at: Int, r: Int, g: Int, b: Int, a: Int) {
        if (a == 0) return
        val under = strip[at + 3].toInt() and 0xFF
        if (a == 255 || under == 0) {
            strip[at] = r.toByte()
            strip[at + 1] = g.toByte()
            strip[at + 2] = b.toByte()
            strip[at + 3] = a.toByte()
            return
        }
        val out = a * 255 + under * (255 - a)
        fun mix(top: Int, below: Int) = ((top * a * 255 + below * under * (255 - a)) / out).toByte()
        strip[at] = mix(r, strip[at].toInt() and 0xFF)
        strip[at + 1] = mix(g, strip[at + 1].toInt() and 0xFF)
        strip[at + 2] = mix(b, strip[at + 2].toInt() and 0xFF)
        strip[at + 3] = (out / 255).toByte()
    }

    /** The picture of [placed], read where it is not yet. One more than twice as fine as its cell is averaged down first, so that sampling it skips nothing. */
    private suspend fun pixels(placed: Placed): Pixels? {
        if (placed.source in read) return read[placed.source]
        val whole = source.pixels(placed.source)
        if (whole == null) problems += "The picture ${placed.source.substringAfterLast('/').substringAfterLast('\\')} could not be read and was left out"
        val fine = if (whole != null && (whole.width > placed.w * 2 || whole.height > placed.h * 2)) whole.atMost(placed.w * 2, placed.h * 2) else whole
        read[placed.source] = fine
        return fine
    }

    private fun draw(strip: ByteArray, top: Int, rows: Int, picture: Placed, source: Pixels) {
        val from = maxOf(top, picture.y - picture.top)
        val until = minOf(top + rows, picture.y + picture.h + picture.bottom)
        val left = maxOf(0, picture.x - picture.left)
        val right = minOf(width, picture.x + picture.w + picture.right)
        if (from >= until || left >= right) return
        val same = source.width == picture.w && source.height == picture.h
        // Where each column of the sheet reads the picture: a whole pixel and how far towards the next, in 256ths.
        val columns = IntArray(right - left)
        val shares = IntArray(right - left)
        for (x in left until right) {
            val inside = (x - picture.x).coerceIn(0, picture.w - 1)
            if (same) columns[x - left] = inside
            else {
                val at = ((inside + 0.5) * source.width / picture.w - 0.5).coerceIn(0.0, source.width - 1.0)
                columns[x - left] = at.toInt().coerceAtMost(source.width - 1)
                shares[x - left] = ((at - at.toInt()) * 256).toInt()
            }
        }
        for (y in from until until) {
            val inside = (y - picture.y).coerceIn(0, picture.h - 1)
            val at = if (same) inside.toDouble() else ((inside + 0.5) * source.height / picture.h - 0.5).coerceIn(0.0, source.height - 1.0)
            val row = at.toInt().coerceAtMost(source.height - 1)
            val next = minOf(row + 1, source.height - 1)
            val down = if (same) 0 else ((at - row) * 256).toInt()
            var out = ((y - top) * width + left) * 4
            for (x in 0 until right - left) {
                val column = columns[x]
                val share = shares[x]
                val a = (row * source.width + column) * 4
                if (share == 0 && down == 0) {
                    over(strip, out, source.rgba[a].toInt() and 0xFF, source.rgba[a + 1].toInt() and 0xFF, source.rgba[a + 2].toInt() and 0xFF, source.rgba[a + 3].toInt() and 0xFF)
                } else {
                    val beside = minOf(column + 1, source.width - 1)
                    val b = (row * source.width + beside) * 4
                    val c = (next * source.width + column) * 4
                    val d = (next * source.width + beside) * 4
                    fun mixed(channel: Int): Int {
                        val upper = (source.rgba[a + channel].toInt() and 0xFF) * (256 - share) + (source.rgba[b + channel].toInt() and 0xFF) * share
                        val lower = (source.rgba[c + channel].toInt() and 0xFF) * (256 - share) + (source.rgba[d + channel].toInt() and 0xFF) * share
                        return (upper * (256 - down) + lower * down + 32768) shr 16
                    }
                    over(strip, out, mixed(0), mixed(1), mixed(2), mixed(3))
                }
                out += 4
            }
        }
    }

    /** How far the point is from the outline of [box], in millimetres. */
    private fun distance(x: Double, y: Double, box: Rect, lines: CutLines, radius: Double): Double {
        val px = x - box.centre.x.mm
        val py = y - box.centre.y.mm
        val halfW = box.width.mm / 2
        val halfH = box.height.mm / 2
        if (lines == CutLines.ELLIPSE) {
            val f = sqrt(px * px / (halfW * halfW) + py * py / (halfH * halfH))
            if (f == 0.0) return minOf(halfW, halfH)
            // The distance to an ellipse, to first order: its level over how fast the level changes there.
            val slope = hypot(px / (halfW * halfW), py / (halfH * halfH)) / f
            return abs(f - 1) / slope
        }
        val r = if (lines == CutLines.ROUND) radius.coerceIn(0.0, minOf(halfW, halfH)) else 0.0
        val qx = abs(px) - (halfW - r)
        val qy = abs(py) - (halfH - r)
        val outside = hypot(maxOf(qx, 0.0), maxOf(qy, 0.0))
        val inside = minOf(maxOf(qx, qy), 0.0)
        return abs(outside + inside - r)
    }

    private fun drawOutline(strip: ByteArray, top: Int, rows: Int, box: Rect) {
        val grid = document.grid ?: return
        val half = maxOf(CUT_WIDTH / 2, 0.5 / scale)
        val reach = half + 1 / scale
        val from = maxOf(top, ((box.y.mm - reach) * scale).toInt())
        val until = minOf(top + rows, ((box.bottom.mm + reach) * scale).toInt() + 1)
        val left = maxOf(0, ((box.x.mm - reach) * scale).toInt())
        val right = minOf(width, ((box.right.mm + reach) * scale).toInt() + 1)
        val red = (LayerRole.CUT.rgb shr 16) and 0xFF
        val green = (LayerRole.CUT.rgb shr 8) and 0xFF
        val blue = LayerRole.CUT.rgb and 0xFF
        for (y in from until until) for (x in left until right) {
            val away = distance((x + 0.5) / scale, (y + 0.5) / scale, box, grid.cutLines, grid.cornerRadius.mm)
            // Full within the line, fading out over one pixel at its edge.
            val cover = ((half - away) * scale + 0.5).coerceIn(0.0, 1.0)
            if (cover > 0) over(strip, ((y - top) * width + x) * 4, red, green, blue, (cover * 255).roundToInt())
        }
    }

    /** The finished PNG. [progress] hears how many rows of the sheet are done. */
    suspend fun write(progress: suspend (done: Int, of: Int) -> Unit = { _, _ -> }): ByteArray {
        place()
        val file = PngWriter(width, height, alpha = true, pixelsPerMetre = (dpi / 0.0254).roundToInt())
        val png: PictureRows = if (shrink.mm * scale >= 0.5) Shrunk(width, shrink.mm * scale, file) else file
        val strip = ByteArray(width * STRIP * 4)
        var top = 0
        while (top < height) {
            val rows = minOf(STRIP, height - top)
            strip.fill(if (white) 0xFF.toByte() else 0, 0, rows * width * 4)
            for (picture in placed) {
                if (picture.until <= top || picture.from >= top + rows) continue
                pixels(picture)?.let { draw(strip, top, rows, picture, it) }
            }
            // Pictures no later strip draws are let go.
            val later = placed.filter { it.until > top + rows }.mapTo(HashSet()) { it.source }
            read.keys.retainAll { it in later || read[it] == null }
            for (box in outlines) drawOutline(strip, top, rows, box)
            png.rows(strip, rows)
            top += rows
            progress(top, height)
        }
        return png.end()
    }

    companion object {
        /**
         * Whether [layer] is drawn in a picture of the ink layers [inks] together. A depth layer is a height map for the
         * printer and a white layer is ink under the colour, not pictures to look at: a depth layer shows only where every
         * layer is one, and a white layer only where no colour or overlay layer is there to show.
         */
        fun drawn(layer: Layer, inks: List<Layer>): Boolean = when (layer.role) {
            LayerRole.DEPTH -> inks.all { it.role == LayerRole.DEPTH }
            LayerRole.WHITE -> inks.all { it.role == LayerRole.WHITE || it.role == LayerRole.DEPTH }
            else -> true
        }

        /** Rows made at a time. */
        const val STRIP = 64

        /** How wide a cut outline is drawn, in millimetres. */
        const val CUT_WIDTH = 0.25
    }
}
