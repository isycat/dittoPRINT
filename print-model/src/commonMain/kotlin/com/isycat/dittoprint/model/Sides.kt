package com.isycat.dittoprint.model

/**
 * One printed side, as an export makes a picture of it: sheet or page [index] of [document]. It is on the document's
 * sheet [sheet], counted from 0, whose fronts and backs have the same number.
 */
class Side(val document: PrintDocument, val index: Int, val sheet: Int, val back: Boolean) {
    val size: Size get() = if (document.kind == DocumentKind.SHEET) document.sheet else document.pages[index].size

    /** The page that holds the objects on it. */
    val page: Page get() = if (document.kind == DocumentKind.SHEET) document.sheetPage(index) else document.pages[index]

    private val items = if (document.kind == DocumentKind.SHEET) document.sheets().getOrNull(index).orEmpty().filterNotNull() else emptyList()

    /** Whether it has a picture, an object or a cell's cut line on [layer]. */
    fun holds(layer: Layer): Boolean = document.shown(page).any { it.layer == layer.id } || items.any { item -> item.images.any { it.layer == layer.id } } ||
        layer.role == LayerRole.CUT && items.isNotEmpty() && document.kind == DocumentKind.SHEET && document.outlined.isNotEmpty()
}

/**
 * The sides the document prints, each sheet's front followed by its back: a back lies behind its front once the paper
 * is turned over its long edge. A back with nothing on it is left out.
 */
fun PrintDocument.sides(): List<Side> {
    val backs = backs(turnsOverTop(sheet, longEdge = true))
    val count = if (kind == DocumentKind.SHEET) sheets().size.coerceAtLeast(1) else pages.size
    return (0 until count).flatMap { index ->
        val back = backs?.let { Side(it, index, index, back = true) }?.takeIf { side -> side.document.layers.any(side::holds) }
        listOfNotNull(Side(this, index, index, back = false), back)
    }
}
