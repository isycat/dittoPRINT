package com.isycat.dittoprint.model

/**
 * A grid document that repeats [things] of this document's page [from]: one cell is as large as they are together, with
 * [gap] between cells, and a square cut line round each. Null where [things] is empty.
 */
fun PrintDocument.repeating(from: Page, things: List<PrintObject>, gap: Length = 3.mm): PrintDocument? {
    val bounds = Rect.around(things.map { Frames.bounds(it.frame, it.rotation) }) ?: return null
    // A turned object's box has no round size: the cell is the next tenth of a millimetre up.
    fun up(length: Length) = Length(kotlin.math.ceil(length.mm * 10 - 1e-6) / 10)
    val cell = Size(up(bounds.width), up(bounds.height))
    val grid = GridLayout(
        "Grid", cell, Size(cell.width + gap, cell.height + gap), setByPitch = false, fillGaps = false, printBacks = false, cutLines = CutLines.SQUARE, noun = "Cell",
    )
    val ids = things.map { it.id }.toSet()
    val made = PrintDocument.merge(grid)
    val template = made.pages.first().copy(
        objects = things.map { it.placed(it.frame.movedBy(-bounds.x, -bounds.y)) },
        groups = from.groups.filter { ids.containsAll(it) },
    )
    return made.copy(pages = listOf(template), layers = layers, nextId = nextId)
}
