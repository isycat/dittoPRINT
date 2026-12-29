package com.isycat.dittoprint.model

/** Copies of objects, each with an id of its own, the groups they are in, and the next free number for an id. */
class ObjectCopies(val objects: List<PrintObject>, val groups: List<Set<String>>, val nextId: Int)

/** A copy of [things] for each of [moves], moved by it, numbered from [nextId]. The copies keep their [groups] and the text that continues among them. */
fun copiesOf(things: List<PrintObject>, groups: List<Set<String>>, moves: List<Point>, nextId: Int): ObjectCopies {
    var next = nextId
    val objects = ArrayList<PrintObject>()
    val grouped = ArrayList<Set<String>>()
    for (move in moves) {
        val ids = things.associate { it.id to "object-${next++}" }
        for (thing in things) {
            val made = thing.placed(thing.frame.movedBy(move.x, move.y)).withId(ids.getValue(thing.id))
            objects += if (made is TextFrame) made.copy(continuesIn = (thing as TextFrame).continuesIn?.let { ids[it] }) else made
        }
        for (group in groups) if (ids.keys.containsAll(group)) grouped += group.map { ids.getValue(it) }.toSet()
    }
    return ObjectCopies(objects, grouped, next)
}

/**
 * A page that repeats [things] of this document's page [from] as often as they fit on it, with [gap] between the copies
 * and a square cut line round each. Each copy is a group. The paper is the smallest of A4 and A3 that holds them, or as
 * large as they are. Null where [things] is empty.
 */
fun PrintDocument.repeating(from: Page, things: List<PrintObject>, gap: Length = 3.mm): PrintDocument? {
    val bounds = Rect.around(things.map { Frames.bounds(it.frame, it.rotation) }) ?: return null
    // A turned object's box has no round size: the cell is the next tenth of a millimetre up.
    fun up(length: Length) = Length(kotlin.math.ceil(length.mm * 10 - 1e-6) / 10)
    val cell = Size(up(bounds.width), up(bounds.height))
    val grid = GridLayout("Grid", cell, Size(cell.width + gap, cell.height + gap))
    val paper = listOf(Paper.A4, Paper.A3).flatMap { listOf(it.size, it.size.turned()) }.firstOrNull { grid.fits(it).perSheet > 0 } ?: cell
    val cells = grid.cells(paper)
    val cut = layerFor(LayerRole.CUT)
    val square = listOf(UnitPoint(0.0, 0.0), UnitPoint(1.0, 0.0), UnitPoint(1.0, 1.0), UnitPoint(0.0, 1.0))
    val lined = if (cut == null) things else listOf(PathLine("cut-round", "Cut", cut.id, Rect(bounds.x, bounds.y, cell.width, cell.height), points = square, closed = true)) + things
    val copies = copiesOf(lined, if (lined.size > 1) listOf(lined.map { it.id }.toSet()) else emptyList(), cells.map { Point(it.x - bounds.x, it.y - bounds.y) }, nextId)
    val page = Page("page-1", paper, bleed = Length.ZERO, margins = Insets.NONE, objects = copies.objects, groups = copies.groups)
    return PrintDocument(pages = listOf(page), layers = layers, textStyles = textStyles, marks = PrintMarks.NONE, nextId = copies.nextId)
}
