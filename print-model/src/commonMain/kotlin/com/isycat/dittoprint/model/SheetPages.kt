package com.isycat.dittoprint.model

/** The page that holds what is drawn on sheet [index] of a sheet document: empty where nothing is. */
fun PrintDocument.sheetPage(index: Int): Page = pages.getOrNull(index) ?: pages.first().copy(id = "sheet-${index + 1}", objects = emptyList(), groups = emptyList())

/** A sheet document with one page for each of its sheets, for the objects on it. Any other document is itself. */
fun PrintDocument.withSheetPages(): PrintDocument {
    if (kind != DocumentKind.SHEET) return this
    val count = sheets().size.coerceAtLeast(1)
    if (count == pages.size) return this
    val used = pages.map { it.id }.toSet()
    val free = generateSequence(1) { it + 1 }.map { "sheet-$it" }.filter { it !in used }.iterator()
    return copy(pages = List(count) { index -> pages.getOrNull(index) ?: sheetPage(index).copy(id = free.next()) })
}

/** An item's cell by which copy of the item it holds, for a cell that has moved to be found again. */
private data class CellOf(val item: String, val copy: Int)

private fun PrintDocument.cellPlaces(): Map<CellOf, Pair<Int, Rect>> {
    val seen = HashMap<String, Int>()
    val out = LinkedHashMap<CellOf, Pair<Int, Rect>>()
    for (sheet in sheets().indices) for (placed in placed(sheet)) {
        val copy = seen[placed.item.id] ?: 0
        seen[placed.item.id] = copy + 1
        out[CellOf(placed.item.id, copy)] = sheet to placed.box
    }
    return out
}

/**
 * The sheet document this one was made of [before], with the objects that lie on a card moved with it: to its new cell,
 * and off the sheets with a card that is gone. An object is on the card its middle is on. Objects beside the cards stay.
 */
fun PrintDocument.carryingObjects(before: PrintDocument): PrintDocument {
    if (kind != DocumentKind.SHEET || before.kind != DocumentKind.SHEET || before.pages.all { it.objects.isEmpty() }) return this
    if (items == before.items && grid == before.grid && sheet == before.sheet) return this
    // A change that sets the objects itself has put them where they belong.
    if (pages.map { it.objects } != before.pages.map { it.objects }) return this
    val was = before.cellPlaces()
    val now = cellPlaces()
    val kept = items.map { it.id }.toSet()
    val on = HashMap<Int, MutableList<PrintObject>>()
    val moved = HashMap<String, Int>()
    for ((index, page) in before.pages.withIndex()) for (thing in page.objects) {
        val under = was.entries.firstOrNull { (_, place) -> place.first == index && place.second.contains(thing.frame.centre) }
        val to = under?.let { now[it.key] }
        if (under != null && to == null && (under.key.item !in kept || now.isNotEmpty())) continue
        val placed = if (under == null || to == null) thing else thing.placed(thing.frame.movedBy(to.second.centre.x - under.value.second.centre.x, to.second.centre.y - under.value.second.centre.y))
        val sheet = to?.first ?: index
        on.getOrPut(sheet) { ArrayList() } += placed
        moved[thing.id] = sheet
    }
    val last = maxOf(pages.size, (on.keys.maxOrNull() ?: 0) + 1)
    val groups = before.pages.flatMap { it.groups }
    return copy(
        pages = List(last) { index ->
            (pages.getOrNull(index) ?: sheetPage(index)).copy(
                objects = on[index].orEmpty(), groups = groups.map { group -> group.filter { moved[it] == index }.toSet() }.filter { it.size > 1 },
            )
        },
    ).withSheetPages()
}

/** The items [ids], in their order, moved to stand where the item [at] stands, or after all others where [at] is null. */
fun PrintDocument.movingItems(ids: Set<String>, at: String?): PrintDocument {
    val carried = items.filter { it.id in ids }
    if (carried.isEmpty() || at in ids) return this
    val rest = items.filterNot { it.id in ids }
    val target = items.indexOfFirst { it.id == at }
    // Moved towards the end they come after the item that stood there, so that they take its cell.
    val place = if (target < 0) rest.size else rest.indexOfFirst { it.id == at } + if (items.indexOf(carried.first()) < target) 1 else 0
    return copy(items = rest.take(place) + carried + rest.drop(place))
}

/** The document with copies of the items [ids] after the last of them, and the ids of the copies. */
fun PrintDocument.duplicatingItems(ids: Set<String>): Pair<PrintDocument, Set<String>> {
    val after = items.indexOfLast { it.id in ids }
    return if (after < 0) this to emptySet() else insertingItems(items.filter { it.id in ids }, after + 1)
}

/** The document with [things] put in as new items at [index], and the ids they got. */
fun PrintDocument.insertingItems(things: List<GridItem>, index: Int = items.size): Pair<PrintDocument, Set<String>> {
    val made = things.mapIndexed { at, item -> item.copy(id = "item-${nextId + at}") }
    return copy(items = items.take(index) + made + items.drop(index), nextId = nextId + made.size) to made.map { it.id }.toSet()
}

/** The document with the items [ids] printed at [size], or at the size of the grid's cell where it is that or null. */
fun PrintDocument.sizingItems(ids: Set<String>, size: Size?): PrintDocument {
    val cell = grid?.cell ?: return this
    val own = size?.takeIf { it != cell }
    return copy(items = items.map { item ->
        if (item.id !in ids || item.size == own) return@map item
        val was = item.size ?: cell
        val to = own ?: cell
        // A picture with a size of its own keeps its share of the card.
        fun sized(image: LayerImage) = image.size?.let { image.copy(size = Size(it.width * (to.width.mm / was.width.mm), it.height * (to.height.mm / was.height.mm))) } ?: image
        item.copy(size = own, images = if (was.width.mm > 0 && was.height.mm > 0) item.images.map(::sized) else item.images)
    })
}

/**
 * The size of a card whose handle [grip] is dragged to [to]: it stays in the middle of its cell [box], so both sides move.
 * A corner keeps the proportions unless [free]. It gets no larger than [most], where it would lie on its neighbours, and
 * takes the size [cell] of the grid's cards within [reach] of it.
 */
fun draggedCardSize(box: Rect, grip: Grip, to: Point, cell: Size, most: Size, reach: Length, free: Boolean = false): Size {
    fun along(at: Length, centre: Length) = kotlin.math.abs((at - centre).mm) * 2
    var width = if (grip.x == 0) box.width.mm else along(to.x, box.centre.x)
    var height = if (grip.y == 0) box.height.mm else along(to.y, box.centre.y)
    val corner = grip.x != 0 && grip.y != 0 && !free
    if (corner) {
        val by = maxOf(width / box.width.mm, height / box.height.mm)
            .coerceAtMost(minOf(most.width.mm / box.width.mm, most.height.mm / box.height.mm)).coerceAtLeast(maxOf(LEAST_CARD / box.width.mm, LEAST_CARD / box.height.mm))
        width = box.width.mm * by
        height = box.height.mm * by
    }
    val wide = kotlin.math.abs(width - cell.width.mm) <= reach.mm
    val high = kotlin.math.abs(height - cell.height.mm) <= reach.mm
    if (corner && wide && high) return cell
    fun tenth(value: Double) = Length(kotlin.math.round(value * 10) / 10)
    return Size(
        if (grip.x == 0) box.width else if (wide && !corner) cell.width else tenth(width.coerceIn(LEAST_CARD, maxOf(LEAST_CARD, most.width.mm))),
        if (grip.y == 0) box.height else if (high && !corner) cell.height else tenth(height.coerceIn(LEAST_CARD, maxOf(LEAST_CARD, most.height.mm))),
    )
}

/** The least a card's side can be dragged to, in millimetres. */
private const val LEAST_CARD = 5.0

/**
 * [things] as they lie once the box [from] round them has become [to]: each keeps its share of the box. One that is
 * turned is sized evenly, so that its corners stay square.
 */
fun Frames.scaled(things: List<PrintObject>, from: Rect, to: Rect): List<PrintObject> {
    val across = if (from.width.mm > 0) to.width.mm / from.width.mm else 1.0
    val down = if (from.height.mm > 0) to.height.mm / from.height.mm else 1.0
    return things.map { thing ->
        val centre = Point(to.x + (thing.frame.centre.x - from.x) * across, to.y + (thing.frame.centre.y - from.y) * down)
        val even = minOf(across, down)
        val width = thing.frame.width * if (thing.rotation == 0.0) across else even
        val height = thing.frame.height * if (thing.rotation == 0.0) down else even
        thing.placed(Rect(centre.x - width / 2.0, centre.y - height / 2.0, width, height))
    }
}

/** The document with the objects [ids] of page [from] put on page [to], in front of what is there, moved down by [down]. */
fun PrintDocument.movingObjects(ids: Set<String>, from: Int, to: Int, down: Length): PrintDocument {
    val source = pages.getOrNull(from) ?: return this
    if (from == to || to !in pages.indices) return this
    val carried = source.objects.filter { it.id in ids }.map { it.placed(it.frame.movedBy(Length.ZERO, down)) }
    val groups = source.groups.filter { group -> group.all { it in ids } }
    return copy(pages = pages.mapIndexed { index, page ->
        when (index) {
            from -> page.copy(objects = page.objects.filterNot { it.id in ids }, groups = page.groups.map { it - ids }.filter { it.size > 1 })
            to -> page.copy(objects = carried + page.objects, groups = page.groups + groups)
            else -> page
        }
    })
}
