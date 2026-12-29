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
    /** Objects that are chosen and moved as one, by id. An object is in one group at most. */
    val groups: List<Set<String>> = emptyList(),
) {
    /** [ids] with every object that is grouped with one of them. */
    fun withGroups(ids: Set<String>): Set<String> = if (groups.isEmpty()) ids else ids + groups.filter { group -> group.any { it in ids } }.flatten()

    /** Whether [ids] are whole groups and nothing else. */
    fun isGrouped(ids: Set<String>): Boolean = ids.isNotEmpty() && groups.filter { group -> group.any { it in ids } }.flatten().toSet() == ids

    /** The page with [ids] as one group. Groups they were in are taken into it. */
    fun grouping(ids: Set<String>): Page {
        val all = withGroups(ids).filterTo(mutableSetOf()) { id -> objects.any { it.id == id } }
        return if (all.size < 2) this else copy(groups = groups.filterNot { group -> group.any { it in all } } + listOf(all))
    }

    /** The page without the groups any of [ids] is in. */
    fun ungrouping(ids: Set<String>): Page = copy(groups = groups.filterNot { group -> group.any { it in ids } })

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
    /** What a kirigami document is made from. Its pattern is drawn on the first page. */
    val kirigami: Kirigami? = null,
    /** The looks of text that go by a name. */
    val textStyles: List<NamedStyle> = NamedStyle.defaults,
    /** The next number given to a new object, page or layer. */
    val nextId: Int = 1,
    /** Sizes typed as sums ("20 + 4"), by the name of what they set, so the field shows the sum again. */
    val sums: Map<String, String> = emptyMap(),
) {
    /** The document with its text style [name] looking as [style] does, and every frame set in it with it. */
    fun withTextStyle(name: String, style: TextStyle): PrintDocument {
        fun set(page: Page) = page.copy(objects = page.objects.map { if (it is TextFrame && it.textStyle == name) it.copy(style = style) else it })
        val named = NamedStyle(name, style)
        return copy(
            textStyles = if (textStyles.any { it.name == name }) textStyles.map { if (it.name == name) named else it } else textStyles + named,
            pages = pages.map(::set), parents = parents.map(::set),
        )
    }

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

    /**
     * Which item fills each cell of each sheet, in reading order: every item [GridLayout.copies] times, then the next.
     * A cell that stays empty before an item is null. Those after the last item are left out.
     * The sheets reach as far as the last one with an object on it.
     */
    fun sheets(): List<List<GridItem?>> {
        val grid = grid ?: return emptyList()
        val perSheet = grid.fits(sheet).perSheet
        val filled = if (perSheet == 0) emptyList() else items.flatMap { item -> List<GridItem?>(item.emptyBefore) { null } + List(grid.copies.coerceAtLeast(1)) { item } }.chunked(perSheet)
        val drawnOn = if (kind == DocumentKind.SHEET) pages.indexOfLast { it.objects.isNotEmpty() } + 1 else 0
        return filled + List((drawnOn - filled.size).coerceAtLeast(0)) { emptyList() }
    }

    /** What fills sheet [index], each design in the middle of its cell. */
    fun placed(index: Int): List<PlacedItem> {
        val grid = grid ?: return emptyList()
        val places = grid.cells(sheet)
        val depth = depth
        return sheets().getOrNull(index).orEmpty().mapIndexedNotNull { at, item ->
            if (item == null) return@mapIndexedNotNull null
            val cell = places[at]
            val past = if (grid.fillGaps) grid.spread(sheet, at) else Insets.NONE
            PlacedItem(
                item, cell.around(item.size),
                item.images.map { image ->
                    val box = cell.around(image.size ?: item.size)
                    // A picture that is smaller than the cell is spread as far as one that fills it.
                    val across = Length((cell.width - box.width).mm / 2)
                    val down = Length((cell.height - box.height).mm / 2)
                    fun by(far: Length, short: Length) = Length((far + short).mm.coerceAtLeast(0.0))
                    PlacedImage(image, box, if (grid.fillGaps) Insets(by(past.top, down), by(past.bottom, down), by(past.left, across), by(past.right, across)) else past, tone(image, depth))
                },
                at,
            )
        }
    }

    /** The document with every file it names given as [change] says. */
    fun withSources(change: (String) -> String): PrintDocument {
        fun changed(source: String) = if (source.isEmpty()) source else change(source)
        fun Page.changed() = copy(objects = objects.map { if (it is Picture) it.copy(source = changed(it.source)) else it })
        return copy(
            pages = pages.map { it.changed() }, parents = parents.map { it.changed() },
            items = items.map { item -> item.copy(images = item.images.map { it.copy(source = changed(it.source)) }, source = item.source?.let(::changed), back = item.back?.let(::changed)) },
            grid = grid?.let { it.copy(back = changed(it.back)) },
        )
    }

    /** The document with [made] added in the first empty cell, given a new id. */
    fun addingItem(made: (id: String) -> GridItem): Pair<PrintDocument, GridItem> {
        val added = made("item-$nextId")
        return copy(nextId = nextId + 1).putting(listOf(added), CellPlace.FREE).let { it to it.items.first { item -> item.id == added.id } }
    }

    fun withItem(item: GridItem): PrintDocument = copy(items = items.map { if (it.id == item.id) item else it })

    /** The items a cut line is made round: none where the grid's cells are not cut out along one. */
    val outlined: List<GridItem> get() = if (grid?.let { it.cellOutline(Rect.of(Point.ORIGIN, it.cell)) } == null) emptyList() else items

    /** How many items have a picture on the layer [id]. */
    fun imagesOn(id: String): Int = items.count { item -> item.images.any { it.layer == id } }

    /** How many objects of the pages are on the layer [id]. */
    fun objectsOn(id: String): Int = pages.sumOf { page -> page.objects.count { it.layer == id } }

    /** Whether a sheet has a picture or an object on the layer [id]. */
    fun uses(id: String): Boolean = imagesOn(id) > 0 || objectsOn(id) > 0

    /** The ink layers of a sheet that [shown] lets through and that have something on them: an empty layer changes nothing in what is drawn. */
    fun inks(shown: (Layer) -> Boolean): List<Layer> = layers.filter { shown(it) && !it.role.line && uses(it.id) }

    /** Why the layer [id] has to stay, or null where it can go. */
    fun keepsLayer(id: String): String? {
        val layer = layer(id) ?: return null
        return when {
            layer.locked && !(kirigami != null && layer.role.line) -> "It is locked."
            kirigami != null && layer.role.line && layers.count { it.role == layer.role } == 1 -> "The lines of the kirigami are on it."
            !layer.role.line && layers.count { !it.role.line } == 1 -> "A document keeps one layer to draw on."
            imagesOn(id) > 0 -> "Pictures of cards are on it."
            else -> null
        }
    }

    /** The document without the layer [id] and the objects on it. */
    fun removingLayer(id: String): PrintDocument {
        fun without(page: Page): Page {
            val gone = page.objects.filter { it.layer == id }.map { it.id }.toSet()
            return if (gone.isEmpty()) page else page.copy(objects = page.objects.filterNot { it.id in gone }, groups = page.groups.map { it - gone }.filter { it.size > 1 })
        }
        return copy(layers = layers.filterNot { it.id == id }, pages = pages.map(::without), parents = parents.map(::without))
    }

    fun withLayer(layer: Layer): PrintDocument = copy(layers = layers.map { if (it.id == layer.id) layer else it })

    /** The marks printed outside its pages. A kirigami sheet has its marks inside the page: [SheetMarks]. */
    val outerMarks: PrintMarks get() = if (kirigami != null) PrintMarks.NONE else marks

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
        return withPage(page.copy(objects = page.objects.filterNot { it.id in ids }, groups = page.groups.map { it - ids }.filter { it.size > 1 }))
    }

    /** A name for a new thing of [kind] that no object of the page has yet: "Rectangle", then "Rectangle 2". */
    fun freeName(pageId: String, kind: String): String {
        val used = page(pageId)?.objects?.map { it.name }?.toSet().orEmpty()
        if (kind !in used) return kind
        var number = 2
        while ("$kind $number" in used) number++
        return "$kind $number"
    }

    /** The pattern of a kirigami document where it lies on its page: in the middle of it. */
    fun pattern(): FoldPattern? {
        val made = kirigami?.pattern() ?: return null
        val size = made.bounds.size
        val page = pages.first().size
        return made.movedBy((page.width - size.width) / 2.0, (page.height - size.height) / 2.0)
    }

    /**
     * The document made from [kirigami] instead, with everything else it has kept. The sheet grows where the pattern no
     * longer fits it, and a fold layer is added where the pattern now folds both ways.
     */
    fun withKirigami(kirigami: Kirigami): PrintDocument {
        val fresh = kirigami(kirigami)
        val sheet = fresh.pages.first().size
        val now = pages.first().size
        val pattern = fresh.kirigami!!.pattern().bounds.size
        val fits = pattern.width + 10.mm <= now.width && pattern.height + 10.mm <= now.height
        val both = fresh.layers.any { it.role == LayerRole.MOUNTAIN_FOLD }
        val layered = if (!both || foldsByWay) layers else layers.flatMap { layer ->
            if (layer.role == LayerRole.VALLEY_FOLD) listOf(layer.copy(name = "Valley fold"), Layer("mountain-$nextId", "Mountain fold", LayerRole.MOUNTAIN_FOLD, locked = true)) else listOf(layer)
        }
        return copy(
            kirigami = fresh.kirigami, layers = layered, nextId = if (layered.size != layers.size) nextId + 1 else nextId,
            pages = if (fits) pages else pages.mapIndexed { index, page -> if (index == 0) page.copy(size = sheet) else page },
            marks = PrintMarks.NONE,
        )
    }

    /** Whether folds show on two layers, by the way they fold, or all on one. */
    private val foldsByWay: Boolean get() = layers.any { it.role == LayerRole.MOUNTAIN_FOLD }

    /** The layer a fold line of [way] is on. */
    fun foldLayer(way: FoldWay): Layer? =
        if (foldsByWay) layerFor(if (way == FoldWay.AWAY) LayerRole.MOUNTAIN_FOLD else LayerRole.VALLEY_FOLD) else layerFor(LayerRole.VALLEY_FOLD)

    /**
     * What [page] shows, front first: its own objects, and on a kirigami document's first page the pattern as objects of
     * its layers. The panels' colours are behind everything else on the colour layer.
     */
    fun shown(page: Page): List<PrintObject> {
        if (page.id != pages.first().id) return page.objects
        val pattern = pattern() ?: return page.objects
        val made = mutableListOf<PrintObject>()
        fun line(id: String, layer: Layer, points: List<Point>, closed: Boolean, fill: Ink? = null) {
            val box = Rect.around(points.map { Rect(it.x, it.y, Length.ZERO, Length.ZERO) }) ?: return
            fun share(value: Length, from: Length, size: Length) = if (size.mm == 0.0) 0.0 else (value - from).mm / size.mm
            made += PathLine(id, id, layer.id, box, points = points.map { UnitPoint(share(it.x, box.x, box.width), share(it.y, box.y, box.height)) }, closed = closed, fill = fill)
        }
        layerFor(LayerRole.CUT)?.let { layer -> pattern.cuts().forEachIndexed { index, cut -> line("pattern-cut-$index", layer, cut.points, cut.closed) } }
        pattern.folds().forEachIndexed { index, fold -> foldLayer(fold.way!!)?.let { line("pattern-fold-$index", it, fold.points, false) } }
        layerFor(LayerRole.GLUE)?.let { layer -> pattern.glue().forEachIndexed { index, area -> line("pattern-glue-$index", layer, area, true) } }
        val colour = layerFor(LayerRole.COLOR)
        val fills = kirigami?.fills.orEmpty()
        val own = page.objects.toMutableList()
        if (colour != null) for (panel in pattern.panels) fills[panel.id]?.let { line("pattern-fill-${panel.id}", colour, panel.corners, true, it) }
        // The lines first, then the page's own objects, then the fills behind them.
        return made.filter { it !is PathLine || it.fill == null } + own + made.filter { it is PathLine && it.fill != null }
    }

    companion object {
        /** A kirigami document of [kirigami] on the smallest standard sheet its pattern fits, or one of its own size. */
        fun kirigami(kirigami: Kirigami): PrintDocument {
            val sized = kirigami.sized()
            val pattern = sized.pattern().bounds.size
            val room = 20.mm
            val paper = listOf(Paper.A4, Paper.A3).flatMap { listOf(it.size, it.size.turned()) }
                .firstOrNull { it.width >= pattern.width + room && it.height >= pattern.height + room }
                ?: Size(Length(kotlin.math.ceil((pattern.width + room).mm / 10) * 10), Length(kotlin.math.ceil((pattern.height + room).mm / 10) * 10))
            val ways = sized.pattern().panels.filter { it.parent != null }.map { it.way }.toSet()
            val folds = if (ways.size > 1) listOf(Layer("valley", "Valley fold", LayerRole.VALLEY_FOLD, locked = true), Layer("mountain", "Mountain fold", LayerRole.MOUNTAIN_FOLD, locked = true))
            else listOf(Layer("crease", "Crease", LayerRole.VALLEY_FOLD, locked = true))
            return PrintDocument(
                kind = DocumentKind.KIRIGAMI,
                pages = listOf(Page("page-1", paper, bleed = Length.ZERO, margins = Insets.NONE)),
                layers = listOf(Layer("cut", "Cut", LayerRole.CUT, locked = true)) + folds + listOf(Layer("color", "Color", LayerRole.COLOR), Layer("white", "White", LayerRole.WHITE)),
                marks = PrintMarks.NONE,
                kirigami = sized,
                nextId = 2,
            )
        }

        /** A sheet to draw cuts and folds on, on [paper]: no bleed or margins, and a layer for each kind of line. */
        fun blankSheet(paper: Paper = Paper.A4) = PrintDocument(
            pages = listOf(Page("page-1", paper.size, bleed = Length.ZERO, margins = Insets.NONE)),
            layers = listOf(
                Layer("cut", "Cut", LayerRole.CUT), Layer("valley", "Valley fold", LayerRole.VALLEY_FOLD), Layer("mountain", "Mountain fold", LayerRole.MOUNTAIN_FOLD),
                Layer("color", "Color", LayerRole.COLOR), Layer("white", "White", LayerRole.WHITE),
            ),
            marks = PrintMarks.NONE, nextId = 2,
        )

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
