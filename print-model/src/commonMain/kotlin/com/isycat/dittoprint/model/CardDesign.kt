package com.isycat.dittoprint.model

/** The names in braces a text has, which the columns of a table fill: "{Name}". Capitals and small letters are the same. */
object Fields {
    private val FIELD = Regex("""\{([^{}\n]+)\}""")

    fun written(column: String) = "{$column}"

    /** The names [text] has, without the braces. */
    fun of(text: String): List<String> = FIELD.findAll(text).map { it.groupValues[1].trim() }.toList()

    /** The name that is all [text] is, or null. */
    fun only(text: String): String? = FIELD.matchEntire(text.trim())?.let { it.groupValues[1].trim() }

    /** [text] with each name replaced by what [value] has for it. One it has nothing for, null, stays. */
    fun filled(text: String, value: (String) -> String?): String = FIELD.replace(text) { found -> value(found.groupValues[1].trim()) ?: found.value }
}

/**
 * The card of a sheet that a table fills: its [item], null where the objects lie in a cell without one, the [cell] it
 * is in, counted through all sheets, its [box] on the sheet and the [objects] that lie on it, front first, with the
 * [groups] among them.
 */
class CardDesign(val item: GridItem?, val cell: Int, val box: Rect, val objects: List<PrintObject>, val groups: List<Set<String>>) {
    /** The names its texts and codes have, each once. */
    val fields: List<String> = objects.flatMap { thing ->
        when (thing) {
            is TextFrame -> Fields.of(thing.text)
            is Code -> Fields.of(thing.text)
            else -> emptyList()
        }
    }.distinctBy { it.lowercase() }

    /** Its picture frames. */
    val pictures: List<Picture> = objects.filterIsInstance<Picture>()

    fun uses(column: String): Boolean = fields.any { it.equals(column, ignoreCase = true) }
}

/** The card with a name in braces on it: the item [chosen] where it has one, else the first of the sheets. */
fun PrintDocument.cardDesign(chosen: String? = null): CardDesign? {
    if (kind != DocumentKind.SHEET) return null
    val grid = grid ?: return null
    val cells = grid.cells(sheet)
    val designs = pages.indices.asSequence().filter { pages[it].objects.isNotEmpty() }.flatMap { index ->
        val items = placed(index).associateBy { it.cell }
        val page = pages[index]
        cells.indices.asSequence().map { at ->
            val box = items[at]?.box ?: cells[at]
            val on = page.objects.filter { box.contains(it.frame.centre) }
            val ids = on.map { it.id }.toSet()
            CardDesign(items[at]?.item, index * cells.size + at, box, on, page.groups.filter { ids.containsAll(it) })
        }
    }.filter { it.fields.isNotEmpty() }
    return designs.firstOrNull { chosen != null && it.item?.id == chosen } ?: designs.firstOrNull()
}

/** The columns of a table that fill pictures: a column's name to the id of the picture frame it fills, or to [CARD]. */
typealias PictureColumns = Map<String, String>

/** The picture that fills the card itself, in place of a frame's id. */
const val CARD = "card"

/** Where [table]'s columns of pictures go if nothing else is chosen: the one no text names fills the one picture there is, on the card or the card's own. */
fun CardDesign.pictureColumns(table: DataTable): PictureColumns {
    val column = table.columns.singleOrNull { table.kind(it) == FieldKind.PICTURE && !uses(it) } ?: return emptyMap()
    val frame = pictures.singleOrNull()?.id ?: CARD.takeIf { pictures.isEmpty() && item?.images?.isNotEmpty() == true } ?: return emptyMap()
    return mapOf(column to frame)
}

/** A picture's file as a document names it, with its size in pixels, zero while unknown. */
class PictureFile(val source: String, val pixelWidth: Int = 0, val pixelHeight: Int = 0)

/**
 * The sheet with a card for each row of [table] in place of [design], and the ids of the cards. Each is a copy of the
 * design with the row's values in it, and nothing ties it to the table. A text that is only the name of a column of
 * pictures becomes the picture, as [picture] gives it for the value. Cards after the design make room.
 */
fun PrintDocument.fillingCards(design: CardDesign, table: DataTable, columns: PictureColumns = emptyMap(), picture: (String) -> PictureFile): Pair<PrintDocument, List<String>> {
    if (table.rows.isEmpty()) return this to emptyList()
    fun column(name: String) = table.columns.firstOrNull { it.equals(name, ignoreCase = true) }
    fun value(row: Int, name: String) = column(name)?.let { table.value(row, it) }
    val titled = design.fields.mapNotNull(::column).firstOrNull { table.kind(it) != FieldKind.PICTURE } ?: table.columns.first()
    val noun = grid?.noun ?: "Card"
    val cardColumn = columns.entries.firstOrNull { it.value == CARD }?.key

    fun filled(thing: PrintObject, row: Int): PrintObject? = when (thing) {
        is TextFrame -> {
            val named = Fields.only(thing.text)?.let(::column)?.takeIf { table.kind(it) == FieldKind.PICTURE }
            if (named == null) thing.copy(text = Fields.filled(thing.text) { value(row, it) })
            else table.value(row, named).takeIf { it.isNotBlank() }?.let { name ->
                val file = picture(name)
                Picture(thing.id, stem(name), thing.layer, thing.frame, thing.rotation, thing.visible, file.source, file.pixelWidth, file.pixelHeight)
            }
        }
        is Code -> thing.copy(text = Fields.filled(thing.text) { value(row, it) })
        is Picture -> {
            val from = columns.entries.firstOrNull { it.value == thing.id }?.key
            if (from == null) thing
            else table.value(row, from).takeIf { it.isNotBlank() }?.let { name ->
                val file = picture(name)
                thing.copy(name = stem(name), source = file.source, pixelWidth = file.pixelWidth, pixelHeight = file.pixelHeight, crop = null)
            }
        }
        else -> thing
    }

    val made = table.rows.indices.map { row ->
        val name = table.value(row, titled).ifBlank { "$noun ${row + 1}" }
        val item = design.item?.copy(name = name) ?: GridItem("", name)
        val own = cardColumn?.let { table.value(row, it) } ?: return@map item
        val images = item.images
        val at = images.indexOfFirst { it.layer == layerFor(LayerRole.COLOR)?.id }.coerceAtLeast(0)
        val file = own.takeIf { it.isNotBlank() }?.let(picture)
        item.copy(
            source = file?.source,
            images = images.mapIndexedNotNull { index, image -> if (index != at) image else file?.let { image.copy(source = it.source, pixelWidth = it.pixelWidth, pixelHeight = it.pixelHeight) } },
        )
    }

    // The design goes, with what lies on each of its copies.
    val taken = design.objects.map { it.id }.toMutableSet()
    if (design.item != null) for (index in pages.indices) for (placed in placed(index)) if (placed.item.id == design.item.id) {
        pages[index].objects.filter { placed.box.contains(it.frame.centre) }.mapTo(taken) { it.id }
    }
    val cleared = copy(pages = pages.map { page -> page.copy(objects = page.objects.filterNot { it.id in taken }, groups = page.groups.map { it - taken }.filter { it.size > 1 }) })
    val without = if (design.item == null) cleared else cleared.removingItems(setOf(design.item.id))
    val (inserted, _) = without.insertingItems(made, CellPlace(design.cell, between = design.item != null))
    val ids = made.indices.map { "item-${without.nextId + it}" }
    var sheets = inserted.carryingObjects(cleared).withSheetPages()

    val rows = ids.withIndex().associate { it.value to it.index }
    for (index in sheets.pages.indices) for (placed in sheets.placed(index)) {
        val row = rows[placed.item.id] ?: continue
        val move = Point(placed.box.centre.x - design.box.centre.x, placed.box.centre.y - design.box.centre.y)
        val copies = copiesOf(design.objects.mapNotNull { filled(it, row) }, design.groups, listOf(move), sheets.nextId)
        val page = sheets.pages[index]
        sheets = sheets.withPage(page.copy(objects = copies.objects + page.objects, groups = page.groups + copies.groups)).copy(nextId = copies.nextId)
    }
    return sheets to ids
}

private fun stem(file: String) = file.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')

/**
 * The sheet with a card in its first empty cell that has each of [table]'s columns on it by name, to be moved and set
 * as wanted before the table fills it. Pictures come first and share the upper half. Columns with no room left are not on it.
 */
fun PrintDocument.startingDesign(table: DataTable): PrintDocument {
    val noun = grid?.noun ?: return this
    val layer = (layerFor(LayerRole.COLOR) ?: layers.first()).id
    val (with, item) = addingItem { GridItem(it, noun) }
    val placed = with.sheets().indices.firstNotNullOfOrNull { index -> with.placed(index).firstOrNull { it.item.id == item.id }?.let { index to it.box } } ?: return this
    val (sheet, box) = placed
    val inside = box.grown((-4).mm)
    val (shown, said) = table.columns.partition { table.kind(it) == FieldKind.PICTURE }
    var top = inside.y
    var next = with.nextId
    val things = ArrayList<PrintObject>()
    if (shown.isNotEmpty()) {
        val width = inside.width / shown.size.toDouble()
        shown.forEachIndexed { index, column ->
            things += TextFrame("object-${next++}", Fields.written(column), layer, Rect(inside.x + width * index.toDouble(), inside.y, width, inside.height / 2.0), text = Fields.written(column))
        }
        top = inside.y + inside.height / 2.0 + 2.mm
    }
    for (column in said) {
        if (top + LINE > inside.bottom) break
        things += TextFrame("object-${next++}", Fields.written(column), layer, Rect(inside.x, top, inside.width, LINE), text = Fields.written(column))
        top += LINE + 1.mm
    }
    val sheets = with.withSheetPages()
    val page = sheets.pages[sheet]
    return sheets.withPage(page.copy(objects = things + page.objects)).copy(nextId = next)
}

private val LINE = 6.mm
