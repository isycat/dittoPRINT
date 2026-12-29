package com.isycat.dittoprint.model

/**
 * Where items go on a sheet document. Cells are counted through all its sheets in reading order, and an item takes one
 * for each of its copies. With [between] the items go in at [cell] and those from there on make room, into the next empty
 * cells. Without it they take the first empty cells from [cell] on, and no other item moves.
 */
data class CellPlace(val cell: Int = 0, val between: Boolean = false) {
    companion object {
        /** The first empty cells of the document. */
        val FREE = CellPlace()
    }
}

/** How many cells each item takes. */
private val PrintDocument.each: Int get() = (grid?.copies ?: 1).coerceAtLeast(1)

/** The first cell of an item. */
private class Standing(val item: GridItem, val cell: Int)

private fun PrintDocument.standing(): List<Standing> {
    var next = 0
    return items.map { item -> Standing(item, next + item.emptyBefore).also { next = it.cell + each } }
}

/** The document with exactly the items [all], each at its cell. No two may overlap. */
private fun PrintDocument.withStanding(all: List<Standing>): PrintDocument {
    var next = 0
    return copy(items = all.sortedBy { it.cell }.map { at ->
        val empty = at.cell - next
        next = at.cell + each
        if (at.item.emptyBefore == empty) at.item else at.item.copy(emptyBefore = empty)
    })
}

/** The first cell of the item [id], or null where the document has no such item. */
fun PrintDocument.cellOf(id: String): Int? = standing().firstOrNull { it.item.id == id }?.cell

/** The first cell after the item [id], or null where the document has no such item. */
fun PrintDocument.cellAfter(id: String): Int? = cellOf(id)?.plus(each)

/** Whether an empty cell lies before an item. */
val PrintDocument.hasEmptyCells: Boolean get() = items.any { it.emptyBefore > 0 }

/** The document with its items moved up into the empty cells before them. */
fun PrintDocument.closingGaps(): PrintDocument = if (hasEmptyCells) copy(items = items.map { if (it.emptyBefore == 0) it else it.copy(emptyBefore = 0) }) else this

/** The document without the items [ids]. The others stay in their cells. */
fun PrintDocument.removingItems(ids: Set<String>): PrintDocument = withStanding(standing().filterNot { it.item.id in ids })

/** The document with [things] at [place]. Those already in it are taken from where they are first. */
fun PrintDocument.putting(things: List<GridItem>, place: CellPlace): PrintDocument {
    if (things.isEmpty()) return this
    val ids = things.map { it.id }.toSet()
    val rest = standing().filterNot { it.item.id in ids }
    return if (place.between) withBlock(rest, things, place.cell, place.cell) else withStanding(rest + free(rest, things, place.cell))
}

/** [things] in the first empty cells from [from] on, beside [rest]. */
private fun PrintDocument.free(rest: List<Standing>, things: List<GridItem>, from: Int): List<Standing> {
    val out = ArrayList<Standing>()
    var start = 0
    var next = 0
    var least = from
    for (thing in things) {
        while (true) {
            // The empty cells from [start] to the next item that stands. The last ones have no end.
            val end = rest.getOrNull(next)?.cell ?: Int.MAX_VALUE
            if (end - start >= each && end > least) break
            start = end + each
            next++
        }
        // Copies stay together: where too few cells are left from the wanted one on, they begin before it.
        val at = maxOf(start, least).coerceAtMost((rest.getOrNull(next)?.cell ?: Int.MAX_VALUE) - each)
        out += Standing(thing, at)
        start = at + each
        least = start
    }
    return out
}

/**
 * [things] in a row from [start] on. The items of [rest] that begin before [boundary] stay before them and the others
 * after them, and only those in the way move.
 */
private fun PrintDocument.withBlock(rest: List<Standing>, things: List<GridItem>, boundary: Int, start: Int): PrintDocument {
    val (before, after) = rest.partition { it.cell < boundary }
    val from = maxOf(start, before.size * each)
    var least = from
    val earlier = before.asReversed().map { at -> Standing(at.item, minOf(at.cell, least - each)).also { least = it.cell } }
    var next = from + things.size * each
    val later = after.map { at -> Standing(at.item, maxOf(at.cell, next)).also { next = it.cell + each } }
    return withStanding(earlier + things.mapIndexed { index, item -> Standing(item, from + index * each) } + later)
}

/**
 * The items [ids], in their order, moved to [cell]. An empty cell takes the first of them and the next empty ones the
 * others. On the cell of another item they take its place, and the items between there and where they were move over.
 */
fun PrintDocument.movingItems(ids: Set<String>, cell: Int): PrintDocument {
    val all = standing()
    val carried = all.filter { it.item.id in ids }
    val there = all.firstOrNull { cell >= it.cell && cell < it.cell + each }
    if (carried.isEmpty() || there != null && there.item.id in ids) return this
    return if (there == null) putting(carried.map { it.item }, CellPlace(cell)) else movingBeside(carried, if (carried.first().cell < there.cell) there.cell + each else there.cell)
}

/** The items [ids], in their order, moved to stand right before or [after] the item [at]. */
fun PrintDocument.movingItems(ids: Set<String>, at: String, after: Boolean): PrintDocument {
    val carried = standing().filter { it.item.id in ids }
    if (carried.isEmpty() || at in ids) return this
    return movingBeside(carried, (if (after) cellAfter(at) else cellOf(at)) ?: return this)
}

/** Moved towards the end, [carried] end at [boundary], so that the items before it move up into the cells they left. */
private fun PrintDocument.movingBeside(carried: List<Standing>, boundary: Int): PrintDocument {
    val ids = carried.map { it.item.id }.toSet()
    val start = if (carried.first().cell < boundary) boundary - carried.size * each else boundary
    return withBlock(standing().filterNot { it.item.id in ids }, carried.map { it.item }, boundary, start)
}

/** The document with copies of the items [ids] after the last of them, and the ids of the copies. */
fun PrintDocument.duplicatingItems(ids: Set<String>): Pair<PrintDocument, Set<String>> {
    val chosen = items.filter { it.id in ids }
    return if (chosen.isEmpty()) this to emptySet() else insertingItems(chosen, CellPlace(cellAfter(chosen.last().id)!!, between = true))
}

/** The document with [things] put in as new items at [place], and the ids they got. */
fun PrintDocument.insertingItems(things: List<GridItem>, place: CellPlace = CellPlace.FREE): Pair<PrintDocument, Set<String>> {
    val made = things.mapIndexed { at, item -> item.copy(id = "item-${nextId + at}") }
    return copy(nextId = nextId + made.size).putting(made, place) to made.map { it.id }.toSet()
}

/** The document with [things] as new items, and the ids they got. A document with no items gets several with the empty cells between them. */
fun PrintDocument.pastingItems(things: List<GridItem>, place: CellPlace): Pair<PrintDocument, Set<String>> {
    val (made, ids) = insertingItems(things, place)
    if (items.isNotEmpty() || things.size < 2) return made to ids
    return made.copy(items = made.items.zip(things) { item, thing -> item.copy(emptyBefore = thing.emptyBefore) }) to ids
}
