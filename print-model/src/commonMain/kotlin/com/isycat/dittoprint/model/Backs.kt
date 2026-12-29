package com.isycat.dittoprint.model

/** Whether a sheet document prints backs: its grid asks for them and a back picture is set. */
val PrintDocument.hasBacks: Boolean
    get() = grid?.let { it.printBacks && (it.back.isNotEmpty() || items.any { item -> !item.back.isNullOrEmpty() }) } == true

/**
 * The backs of a sheet document as a sheet document: sheet n holds the backs of the fronts on sheet n, each where its
 * front lies once the paper is turned over. Turned over a side edge, the columns are in reverse order. Turned over
 * the top edge ([overTop]), the rows are, and every back is drawn turned half round so its top meets its front's.
 * A design with no back leaves its cell empty, as an empty cell of the front does. Null where the document prints no backs.
 */
fun PrintDocument.backs(overTop: Boolean = false): PrintDocument? = if (hasBacks) backSide(overTop) else null

private const val BACK_OF = "-back"

/** The item whose back [item] of a document's [backSide] is, or null for an empty cell. */
fun PrintDocument.frontOf(item: GridItem): GridItem? = item.id.takeIf { it.endsWith(BACK_OF) }?.removeSuffix(BACK_OF)?.let { id -> items.firstOrNull { it.id == id } }

/** The other side of a sheet document's sheets, as [backs] has it, also where no back picture is set yet. */
fun PrintDocument.backSide(overTop: Boolean = false): PrintDocument? {
    val grid = grid ?: return null
    val fit = grid.fits(sheet)
    if (fit.perSheet == 0) return null
    val layer = (layerFor(LayerRole.COLOR) ?: layers.first()).id
    var blanks = 0
    val turned = sheets().flatMap { fronts ->
        val cells = arrayOfNulls<GridItem>(fit.perSheet)
        fronts.forEachIndexed { index, item ->
            if (item == null) return@forEachIndexed
            val column = index % fit.columns
            val row = index / fit.columns
            val at = if (overTop) (fit.rows - 1 - row) * fit.columns + column else row * fit.columns + (fit.columns - 1 - column)
            val picture = item.back?.takeIf { it.isNotEmpty() } ?: grid.back
            cells[at] = GridItem("${item.id}$BACK_OF", item.name, if (picture.isEmpty()) emptyList() else listOf(LayerImage(layer, picture)), size = item.size)
        }
        cells.map { it ?: GridItem("blank-${blanks++}", "") }
    }
    val position = Anchor.entries.first {
        if (overTop) it.column == grid.position.column && it.row == 2 - grid.position.row else it.column == 2 - grid.position.column && it.row == grid.position.row
    }
    return copy(pages = pages.map { it.copy(objects = emptyList(), groups = emptyList()) }, items = turned, grid = grid.copy(copies = 1, printBacks = false, back = "", turned = overTop, position = position, cutLines = CutLines.NONE, cropMarks = false))
}

/** Whether paper holding a page of [page]'s size, turned over its long or its short edge, is turned over the page's top edge. */
fun turnsOverTop(page: Size, longEdge: Boolean): Boolean = longEdge == page.landscape
