package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.CutLines
import com.isycat.dittoprint.model.Insets
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Draws the objects of a sheet, which take fonts and curves that this module has none of. */
fun interface SheetObjects {
    /** [rows] rows of the sheet from [top] with what is on [layer], [width] pixels of four bytes each and not premultiplied; null for nothing. */
    suspend fun rows(layer: Layer, width: Int, top: Int, rows: Int): ByteArray?
}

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
    /** Draws the objects that lie on the sheet; null where it has none. */
    private val objects: SheetObjects? = null,
) {
    private val scale = dpi / 25.4
    val width: Int = (document.sheet.width.mm * scale).roundToInt().coerceAtLeast(1)
    val height: Int = (document.sheet.height.mm * scale).roundToInt().coerceAtLeast(1)

    /** A picture placed on the sheet: its cell's box in pixels, and how far its edge pixels are spread past it. */
    private class Placed(val source: String, val x: Int, val y: Int, val w: Int, val h: Int, val left: Int, val top: Int, val right: Int, val bottom: Int, val tone: Tone) {
        /** Whether its outermost pixels are repeated past it. */
        val spreads: Boolean get() = left > 0 || top > 0 || right > 0 || bottom > 0

        /** Pictures that are the same pixels on the sheet have the same. */
        val key: String = if (tone == Tone.NONE) "$source|$spreads" else "$source|$tone|$w|$h|$left|$top|$right|$bottom"
        val from: Int get() = y - top
        val until: Int get() = y + h + bottom

        /** All it covers, spread included. */
        fun area(dot: Int) = DotArea(x - left, y - top, left + w + right, top + h + bottom, dot)
    }

    /** The pictures being drawn, read as the strips reach them and let go once the strips are past: a sheet's worth at full size does not fit in memory at once. */
    private val read = HashMap<String, Pixels?>()

    /** A cut outline to draw: a cell's box in millimetres. */
    private val outlines = ArrayList<Rect>()
    private val placed = ArrayList<Placed>()

    /** What is drawn, back layer first: each layer with its pictures. Its objects lie over them. */
    private val stack = ArrayList<Pair<Layer, List<Placed>>>()
    private val shrinks = shrink.mm * scale >= 0.5
    private val dots = LinkedHashSet<DotArea>()
    val problems = ArrayList<String>()

    private fun px(mm: Double) = (mm * scale).roundToInt()

    private suspend fun place() {
        val grid = document.grid ?: return
        val items = document.placed(sheet)
        val inks = document.inks { it.id in layers }
        for (layer in document.layers.asReversed()) {
            if (layer.id !in layers) continue
            if (layer.role.line) stack += layer to emptyList()
            if (layer.role == LayerRole.CUT) {
                if (grid.cutLines in listOf(CutLines.SQUARE, CutLines.ROUND, CutLines.ELLIPSE)) outlines += items.map { it.box }
                continue
            }
            if (layer.role.line || !drawn(layer, inks)) continue
            val first = placed.size
            for (picture in items.flatMap { it.on(layer.id) }) {
                val box = picture.box
                val by = picture.spread
                val x = px(box.x.mm)
                val y = px(box.y.mm)
                // The far edge is rounded on its own, so that neighbours with no gap share an edge.
                val w = px(box.right.mm) - x
                val h = px(box.bottom.mm) - y
                if (w <= 0 || h <= 0) continue
                placed += Placed(picture.image.source, x, y, w, h, px(by.left.mm), px(by.top.mm), px(by.right.mm), px(by.bottom.mm), if (shrinks) picture.tone.copy(dot = null) else picture.tone)
                // Drawn dots would shrink to nothing, so what shrinks is made dots of after that.
                if (shrinks) picture.tone.dot?.let { dot -> dots += placed.last().area(dotPixels(dot.mm, scale)) }
            }
            stack += layer to placed.drop(first)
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
        if (placed.key in read) return read[placed.key]
        val file = source.pixels(placed.source)
        if (file == null) "The picture ${placed.source.substringAfterLast('/').substringAfterLast('\\')} could not be read and was left out".let { if (it !in problems) problems += it }
        val whole = if (placed.spreads) file?.edged() else file
        val fine = if (whole != null && (whole.width > placed.w * 2 || whole.height > placed.h * 2)) whole.atMost(placed.w * 2, placed.h * 2) else whole
        val made = if (placed.tone == Tone.NONE) fine else fine?.sized(placed.w, placed.h, placed.left, placed.top, placed.right, placed.bottom)?.toned(placed.tone, scale)
        read[placed.key] = made
        return made
    }

    /** Draws [picture] into the [rows] rows of [strip], the first of which is row [top] of the sheet: a few of them on each processor. */
    private suspend fun draw(strip: ByteArray, top: Int, rows: Int, picture: Placed, source: Pixels) {
        val from = maxOf(top, picture.from)
        val until = minOf(top + rows, picture.until)
        val left = maxOf(0, picture.x - picture.left)
        val right = minOf(width, picture.x + picture.w + picture.right)
        if (from >= until || left >= right) return
        // One with a tone is made at its printed size with its spread.
        val whole = picture.tone != Tone.NONE
        val sampled = if (whole) Sampled(source, source.width, source.height) else Sampled(source, picture.w, picture.h)
        val x = left - if (whole) picture.x - picture.left else picture.x
        val above = if (whole) picture.y - picture.top else picture.y
        coroutineScope {
            for (first in from until until step BESIDE) launch(Dispatchers.Default) {
                val row = ByteArray((right - left) * 4)
                for (y in first until minOf(first + BESIDE, until)) {
                    sampled.row(y - above, x, right - left, row)
                    val out = ((y - top) * width + left) * 4
                    for (at in row.indices step 4) {
                        if (row[at + 3].toInt() == -1) {
                            strip[out + at] = row[at]
                            strip[out + at + 1] = row[at + 1]
                            strip[out + at + 2] = row[at + 2]
                            strip[out + at + 3] = -1
                        } else over(strip, out + at, row[at].toInt() and 0xFF, row[at + 1].toInt() and 0xFF, row[at + 2].toInt() and 0xFF, row[at + 3].toInt() and 0xFF)
                    }
                }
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
        val png: PictureRows = if (shrinks) Shrunk(width, shrink.mm * scale, if (dots.isEmpty()) file else Dithered(width, dots.toList(), file)) else file
        val strip = ByteArray(width * STRIP * 4)
        var top = 0
        while (top < height) {
            val rows = minOf(STRIP, height - top)
            strip.fill(if (white) 0xFF.toByte() else 0, 0, rows * width * 4)
            for ((layer, pictures) in stack) {
                for (picture in pictures) {
                    if (picture.until <= top || picture.from >= top + rows) continue
                    pixels(picture)?.let { draw(strip, top, rows, picture, it) }
                }
                objects?.rows(layer, width, top, rows)?.let { over ->
                    for (at in 0 until rows * width * 4 step 4) over(strip, at, over[at].toInt() and 0xFF, over[at + 1].toInt() and 0xFF, over[at + 2].toInt() and 0xFF, over[at + 3].toInt() and 0xFF)
                }
            }
            // Pictures no later strip draws are let go.
            val later = placed.filter { it.until > top + rows }.mapTo(HashSet()) { it.key }
            read.keys.retainAll { it in later || read[it] == null }
            for (box in outlines) drawOutline(strip, top, rows, box)
            png.rows(strip, rows)
            if (file.full >= TOGETHER) file.pack()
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

        /** The rows of a picture that one processor draws. */
        private const val BESIDE = 8

        /** How many strips are compressed side by side. */
        private const val TOGETHER = 8

        /** How wide a cut outline is drawn, in millimetres. */
        const val CUT_WIDTH = 0.25
    }
}
