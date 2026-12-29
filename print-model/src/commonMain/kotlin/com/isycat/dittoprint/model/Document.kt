package com.isycat.dittoprint.model

import kotlinx.serialization.Serializable

/** What a document is made to be. It decides which panels and tools the editor shows. */
@Serializable
enum class DocumentKind(val label: String) { PAGE("Page"), SHEET("Card sheet"), KIRIGAMI("Kirigami") }

@Serializable
enum class PrintMarks(val label: String) { NONE("None"), CROP("Crop marks"), CROP_AND_REGISTER("Crop and register marks") }

@Serializable
enum class SheetLayout(val label: String) {
    ONE_PAGE("One page per sheet"), TWO_UP("Two pages per sheet"), BOOKLET("Booklet"),
}

/** Column guides of a page, inside its margins. */
@Serializable
data class Guides(
    val columns: Int = 1,
    val gutter: Length = 8.mm,
    val snapToGuides: Boolean = true,
    val snapToObjects: Boolean = true,
    /** Guides pulled out of the rulers: across the page at a height, and down it at a distance. */
    val horizontal: List<Length> = emptyList(),
    val vertical: List<Length> = emptyList(),
) {
    /** The left and right edges of each column between [left] and [right]. */
    fun columnEdges(left: Length, right: Length): List<Pair<Length, Length>> {
        val count = columns.coerceAtLeast(1)
        val width = (right - left - gutter * (count - 1).toDouble()) / count.toDouble()
        return List(count) { index ->
            val start = left + (width + gutter) * index.toDouble()
            start to start + width
        }
    }
}

@Serializable
data class Page(
    val id: String,
    val size: Size = Paper.A4.size,
    val bleed: Length = 3.mm,
    val margins: Insets = Insets.all(15.mm),
    val paper: Ink = Ink.WHITE,
    val guides: Guides = Guides(),
    /** The parent page whose objects show on this one, by id. */
    val parent: String? = null,
    /** Front first: the first object is drawn last. */
    val objects: List<PrintObject> = emptyList(),
) {
    val bounds: Rect get() = Rect(Length.ZERO, Length.ZERO, size.width, size.height)
    val bleedBox: Rect get() = bounds.grown(bleed)
    val contentBox: Rect
        get() = Rect(margins.left, margins.top, size.width - margins.left - margins.right, size.height - margins.top - margins.bottom)

    fun find(id: String): PrintObject? = objects.firstOrNull { it.id == id }
}

/** A print document. Immutable: every edit makes a new one, which is what undo keeps. */
@Serializable
data class PrintDocument(
    val kind: DocumentKind = DocumentKind.PAGE,
    val pages: List<Page> = listOf(Page("page-1")),
    val parents: List<Page> = emptyList(),
    /** Front first. */
    val layers: List<Layer> = Layer.pageDefaults(),
    val layout: SheetLayout = SheetLayout.ONE_PAGE,
    val marks: PrintMarks = PrintMarks.CROP,
    val markOffset: Length = 3.mm,
    /** The grid of a sheet document, and what fills it. */
    val grid: GridLayout? = null,
    val items: List<GridItem> = emptyList(),
    /** The next number given to a new object, page or layer. */
    val nextId: Int = 1,
    /** Sizes typed as sums ("20 + 4"), by the name of what they set, so the field shows the sum again. */
    val sums: Map<String, String> = emptyMap(),
) {
    /** The document with the sum typed for [field] kept, or dropped where [sum] is null. */
    fun withSum(field: String, sum: String?): PrintDocument = copy(sums = if (sum == null) sums - field else sums + (field to sum))

    /** The document with one more page after the page [after], like it but empty. */
    fun addingPage(after: String): Pair<PrintDocument, Page> {
        val index = pages.indexOfFirst { it.id == after }.let { if (it < 0) pages.lastIndex else it }
        val added = pages[index].copy(id = "page-$nextId", objects = emptyList())
        return copy(pages = pages.take(index + 1) + added + pages.drop(index + 1), nextId = nextId + 1) to added
    }

    /** The document without the page [id]. A document keeps at least one page. */
    fun removingPage(id: String): PrintDocument = if (pages.size <= 1) this else copy(pages = pages.filterNot { it.id == id })

    /** The document with the page [id] moved to stand at [index]. */
    fun movingPage(id: String, index: Int): PrintDocument {
        val page = pages.firstOrNull { it.id == id } ?: return this
        val rest = pages - page
        return copy(pages = rest.take(index.coerceIn(0, rest.size)) + page + rest.drop(index.coerceIn(0, rest.size)))
    }

    /** The sheet every grid sheet of the document is printed on. */
    val sheet: Size get() = pages.first().size

    /** Which item fills each cell of each sheet, in reading order: every item [GridLayout.copies] times, then the next. */
    fun sheets(): List<List<GridItem>> {
        val grid = grid ?: return emptyList()
        val perSheet = grid.fits(sheet).perSheet
        if (perSheet == 0) return emptyList()
        return items.flatMap { item -> List(grid.copies.coerceAtLeast(1)) { item } }.chunked(perSheet)
    }

    /** The document with [made] added after the other items, given a new id. */
    fun addingItem(made: (id: String) -> GridItem): Pair<PrintDocument, GridItem> {
        val added = made("item-$nextId")
        return copy(items = items + added, nextId = nextId + 1) to added
    }

    fun withItem(item: GridItem): PrintDocument = copy(items = items.map { if (it.id == item.id) item else it })

    /** How many items have a picture on the layer [id]. */
    fun imagesOn(id: String): Int = items.count { item -> item.images.any { it.layer == id } }

    fun withLayer(layer: Layer): PrintDocument = copy(layers = layers.map { if (it.id == layer.id) layer else it })

    fun page(id: String): Page? = pages.firstOrNull { it.id == id } ?: parents.firstOrNull { it.id == id }
    fun layer(id: String): Layer? = layers.firstOrNull { it.id == id }

    /** The layer new objects of [line] kind go on: the frontmost one that is unlocked. */
    fun layerFor(role: LayerRole): Layer? = layers.firstOrNull { it.role == role && !it.locked } ?: layers.firstOrNull { it.role == role }

    fun withPage(page: Page): PrintDocument =
        copy(pages = pages.map { if (it.id == page.id) page else it }, parents = parents.map { if (it.id == page.id) page else it })

    /** The document with [edit] applied to the object [id] on the page [pageId]. */
    fun withObject(pageId: String, id: String, edit: (PrintObject) -> PrintObject): PrintDocument {
        val page = page(pageId) ?: return this
        return withPage(page.copy(objects = page.objects.map { if (it.id == id) edit(it) else it }))
    }

    /** The document with [made] added to the front of the page [pageId], given a new id. */
    fun adding(pageId: String, made: (id: String) -> PrintObject): Pair<PrintDocument, PrintObject>? {
        val page = page(pageId) ?: return null
        val added = made("object-$nextId")
        return withPage(page.copy(objects = listOf(added) + page.objects)).copy(nextId = nextId + 1) to added
    }

    fun removing(pageId: String, ids: Set<String>): PrintDocument {
        val page = page(pageId) ?: return this
        return withPage(page.copy(objects = page.objects.filterNot { it.id in ids }))
    }

    /** A name for a new thing of [kind] that no object of the page has yet: "Rectangle", then "Rectangle 2". */
    fun freeName(pageId: String, kind: String): String {
        val used = page(pageId)?.objects?.map { it.name }?.toSet().orEmpty()
        if (kind !in used) return kind
        var number = 2
        while ("$kind $number" in used) number++
        return "$kind $number"
    }

    companion object {
        /** A blank page document on [paper]. */
        fun blankPage(paper: Paper = Paper.A4) = PrintDocument(pages = listOf(Page("page-1", paper.size)), nextId = 2)

        /** A sheet document of [grid] on [paper], with no bleed or margins of its own: the grid places everything. */
        fun sheet(grid: GridLayout = GridLayout.CARD_SHEET, paper: Paper = Paper.A4) = PrintDocument(
            kind = DocumentKind.SHEET,
            pages = listOf(Page("page-1", paper.size, bleed = Length.ZERO, margins = Insets.NONE)),
            layers = listOf(
                Layer("cut", "Cut", LayerRole.CUT),
                Layer("depth", "Depth", LayerRole.DEPTH),
                Layer("overlay", "Overlay", LayerRole.OVERLAY),
                Layer("color", "Color", LayerRole.COLOR),
                Layer("white", "White", LayerRole.WHITE),
            ),
            marks = PrintMarks.NONE,
            grid = grid,
            nextId = 2,
        )
    }
}
