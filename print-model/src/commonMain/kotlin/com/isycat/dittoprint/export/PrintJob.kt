package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.mm
import kotlin.math.ceil

enum class Sides(val label: String) { FRONT("Front only"), BOTH("Both sides") }

/** The edge a sheet is turned on for its back. */
enum class TurnOn(val label: String) { LONG_EDGE("Long edge"), SHORT_EDGE("Short edge") }

/** What happens to a page larger than the paper. */
enum class Larger(val label: String) { ONE_SHEET("One sheet"), TILES("Tiles") }

enum class TurnSheets(val label: String) { BEST("Best fit"), PORTRAIT("Portrait"), LANDSCAPE("Landscape") }

/** What a printer is asked for. */
data class PrintOptions(
    val paper: Size = Paper.A4.size,
    val sides: Sides = Sides.FRONT,
    val turnOn: TurnOn = TurnOn.LONG_EDGE,
    /** How far every back is moved, for a printer whose two sides do not line up. */
    val backOffset: Point = Point.ORIGIN,
    /** The width the page is printed at; null for its own. Its height follows. */
    val width: Length? = null,
    /** The page made as large as one sheet holds. Not used with tiles. */
    val fitPage: Boolean = false,
    val larger: Larger = Larger.ONE_SHEET,
    /** How far each tile repeats its neighbour, to glue on. */
    val overlap: Length = 6.mm,
    /** The edge of the paper the printer leaves blank. */
    val printerMargin: Length = 3.mm,
    val turnSheets: TurnSheets = TurnSheets.BEST,
    /** Lines on each tile where its overlap is cut off. */
    val cutMarks: Boolean = true,
    /** Each tile's name, A1 to C3, where the next tile covers it. */
    val sheetNames: Boolean = true,
    val copies: Int = 1,
) {
    /** How the paper lies for a page of [page]'s size, and where the page falls on it. */
    fun layout(page: Size): PrintLayout {
        val upright = Size(minOf(paper.width, paper.height), maxOf(paper.width, paper.height))
        val candidates = when (turnSheets) {
            TurnSheets.BEST -> listOf(upright, upright.turned())
            TurnSheets.PORTRAIT -> listOf(upright)
            TurnSheets.LANDSCAPE -> listOf(upright.turned())
        }
        val layouts = candidates.map { on(it, page) }
        return if (larger == Larger.TILES) layouts.minBy { it.tiles.size }
        // One sheet lies the way the page does.
        else layouts.firstOrNull { (it.sheet.width > it.sheet.height) == (page.width > page.height) } ?: layouts.first()
    }

    private fun on(sheet: Size, page: Size): PrintLayout {
        val wide = (sheet.width.mm - printerMargin.mm * 2).coerceAtLeast(1.0)
        val high = (sheet.height.mm - printerMargin.mm * 2).coerceAtLeast(1.0)
        val scale = when {
            larger == Larger.ONE_SHEET && fitPage -> minOf(wide / page.width.mm, high / page.height.mm)
            width != null -> width.mm / page.width.mm
            else -> 1.0
        }
        val w = page.width.mm * scale
        val h = page.height.mm * scale
        if (larger == Larger.ONE_SHEET) {
            return PrintLayout(sheet, scale, 1, 1, listOf(Tile(0, 0, Rect(Length((w - wide) / 2), Length((h - high) / 2), Length(wide), Length(high)))))
        }
        val lap = overlap.mm.coerceIn(0.0, minOf(wide, high) / 2)
        fun count(whole: Double, one: Double) = ceil(((whole - lap) / (one - lap)) - 1e-9).toInt().coerceAtLeast(1)
        val columns = count(w, wide)
        val rows = count(h, high)
        // The tiles together are at least as large as the page; what is over is shared between both sides.
        val left = -((columns * (wide - lap) + lap) - w) / 2
        val top = -((rows * (high - lap) + lap) - h) / 2
        val tiles = (0 until rows).flatMap { row ->
            (0 until columns).map { column -> Tile(column, row, Rect(Length(left + column * (wide - lap)), Length(top + row * (high - lap)), Length(wide), Length(high))) }
        }
        return PrintLayout(sheet, scale, columns, rows, tiles)
    }
}

/** One sheet of a print: the part of the page, at the size it is printed, that its printed area shows. */
class Tile(val column: Int, val row: Int, val window: Rect) {
    /** Its name: a letter for its column and a number for its row, as in B2. */
    val name: String get() = letters(column) + (row + 1)

    private fun letters(index: Int): String = (if (index >= 26) letters(index / 26 - 1) else "") + ('A' + index % 26)
}

class PrintLayout(
    /** The paper as it lies. */
    val sheet: Size,
    /** How much larger than itself the page is printed. */
    val scale: Double,
    val columns: Int,
    val rows: Int,
    val tiles: List<Tile>,
)
