package com.isycat.dittoprint.editor

import kotlinx.coroutines.launch
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.MenuLine
import com.isycat.compose.ditto.Tool
import com.isycat.dittoprint.model.closingGaps
import com.isycat.dittoprint.model.hasEmptyCells
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.TextFrame

/** The menu of the last right press on the document's view. */
internal fun canvasMenu(doc: PrintDoc): List<MenuEntry> = when (doc.menuOn) {
    MenuOn.OBJECT -> objectMenu(doc)
    MenuOn.CARD -> itemMenu(doc, doc.items, doc.menuAt.takeIf { doc.shownBack == null })
    MenuOn.PANEL -> panelMenu(doc)
    MenuOn.GROUND -> if (doc.shownBack != null) backMenu(doc) else if (doc.document.kind == DocumentKind.SHEET) sheetMenu(doc, doc.menuAt) else pageMenu(doc, doc.menuAt)
}

/** What can be done with the chosen objects, for a right press on one of them. */
fun objectMenu(doc: PrintDoc): List<MenuEntry> {
    val chosen = doc.selected
    val one = chosen.singleOrNull()
    val grouped = doc.page.isGrouped(doc.selection)
    return listOfNotNull(
        if (one is TextFrame) MenuItem("Edit text", DittoIcons.Edit, onClick = { doc.editText(one) }) else null,
        if (one is Picture) MenuItem("Replace picture", PrintIcons.Swap, onClick = { PrintHost.askPicture("Replace ${one.name}") { file -> doc.context.scope.launch { doc.replacePicture(one.id, file) } } }) else null,
        if (one is Picture) MenuItem("Crop", DittoIcons.Crop, keys = "Enter", enabled = one.pixelWidth > 0 && one.pixelHeight > 0, why = "The picture's file is not read.", onClick = { doc.crop(one) }) else null,
        MenuItem("Cut", DittoIcons.ContentCut, keys = "Ctrl+X", onClick = { doc.cut() }),
        MenuItem("Copy", DittoIcons.ContentCopy, keys = "Ctrl+C", onClick = { doc.copy() }),
        MenuItem("Paste", DittoIcons.ContentPaste, keys = "Ctrl+V", onClick = { doc.paste() }),
        MenuItem("Duplicate", PrintIcons.Duplicate, keys = "Ctrl+D", onClick = { doc.duplicate() }),
        if (chosen.size < 2) null else if (grouped) MenuItem("Ungroup", PrintIcons.Ungroup, keys = "Ctrl+Shift+G", onClick = { doc.group(false) }) else MenuItem("Group", PrintIcons.Group, keys = "Ctrl+G", onClick = { doc.group(true) }),
        MenuItem(
            "Cut line round selection", PrintIcons.Cut, keys = "C", enabled = doc.document.layerFor(LayerRole.CUT) != null, why = "The document has no cut layer.", onClick = { doc.cutRound() },
        ),
        MenuItem("Bring to front", PrintIcons.Front, onClick = { doc.reorder(front = true) }),
        MenuItem("Send to back", PrintIcons.Back, onClick = { doc.reorder(front = false) }),
        MenuLine,
        MenuItem("Delete", DittoIcons.Delete, keys = "Delete", deletes = true, onClick = { doc.delete() }),
    )
}

/** The things that can be added, each at [at], where the right press was. A line is drawn with its tool. */
private fun addMenu(doc: PrintDoc, at: Point) = MenuItem("Add", DittoIcons.Add, submenu = {
    listOfNotNull(
        MenuItem("Text", PrintIcons.Text, onClick = { doc.makeAt(ToolKind.TEXT, at) }),
        MenuItem("Picture", PrintIcons.Picture, onClick = { PrintHost.askPicture("Place picture") { doc.place(it, at = at) } }),
        MenuItem("QR code", PrintIcons.Qr, onClick = { doc.makeAt(ToolKind.CODE, at) }),
        MenuItem("Rectangle", PrintIcons.Rectangle, onClick = { doc.makeAt(ToolKind.RECTANGLE, at) }),
        MenuItem("Rounded rectangle", PrintIcons.RoundedRectangle, onClick = { doc.makeAt(ToolKind.ROUNDED_RECTANGLE, at) }),
        MenuItem("Ellipse", PrintIcons.Ellipse, onClick = { doc.makeAt(ToolKind.ELLIPSE, at) }),
        MenuItem("Polygon", PrintIcons.Polygon, onClick = { doc.makeAt(ToolKind.POLYGON, at) }),
        MenuLine,
        MenuItem("Draw a path", PrintIcons.Path, onClick = { doc.pick(ToolKind.PATH) }),
        MenuItem("Draw a cut line", PrintIcons.Cut, onClick = { doc.pick(ToolKind.CUT_LINE) }),
    )
}, onClick = {})

private fun pageMenu(doc: PrintDoc, at: Point): List<MenuEntry> = listOfNotNull(
    MenuItem("Paste", DittoIcons.ContentPaste, keys = "Ctrl+V", onClick = { doc.paste() }),
    addMenu(doc, at),
    // A template and a kirigami have one page.
    if (doc.document.kirigami != null) null else MenuItem("Add page", PrintIcons.AddPage, keys = "Ctrl+Shift+N", onClick = { doc.addPage() }),
    MenuLine,
    MenuItem("Select all", keys = "Ctrl+A", enabled = doc.page.objects.isNotEmpty(), why = "The page is empty.", onClick = { doc.selectAll() }),
    MenuItem("Fit the page", keys = "Ctrl+0", onClick = { doc.fitView() }),
)

/** The menu of a sheet where no card is. */
private fun sheetMenu(doc: PrintDoc, at: Point): List<MenuEntry> {
    val noun = (doc.document.grid?.noun ?: "Card").lowercase()
    val none = "The sheet has no ${noun}s."
    val any = doc.document.items.isNotEmpty()
    return listOf(
        MenuItem("Add ${noun}s", PrintIcons.AddPicture, keys = "I", onClick = { doc.addItems() }),
        MenuItem("Import table…", PrintIcons.Table, onClick = { doc.importTable() }),
        MenuItem("Paste", DittoIcons.ContentPaste, keys = "Ctrl+V", onClick = { doc.paste() }),
        addMenu(doc, at),
        MenuLine,
        MenuItem("Select all", keys = "Ctrl+A", enabled = any || doc.page.objects.isNotEmpty(), why = none, onClick = { doc.selectAll() }),
        MenuItem("Close gaps", enabled = doc.document.hasEmptyCells, why = "No cell before a $noun is empty.", onClick = { doc.edit("Close gaps") { it.closingGaps() } }),
        MenuItem("Reload all", DittoIcons.Refresh, enabled = any, why = none, onClick = { doc.reloadItems(null) }),
        MenuItem("Grid presets", PrintIcons.Grid, onClick = { doc.gridPresets = true }),
        MenuItem("Fit the page", keys = "Ctrl+0", onClick = { doc.fitView() }),
    )
}

private const val NOT_A_CARD_FILE = "It was not made from a card file."

/** What can be done with the items [ids] of a sheet. [at] is where on the sheet the right press was; null for one in a list. */
fun itemMenu(doc: PrintDoc, ids: Set<String>, at: Point? = null): List<MenuEntry> {
    val chosen = doc.document.items.filter { it.id in ids }
    val one = chosen.singleOrNull()?.id
    val noun = (doc.document.grid?.noun ?: "Card").lowercase()
    val its = if (one != null) "its" else "their"
    return listOfNotNull(
        if (CardFiles.types.isEmpty() || one == null) null else MenuItem("Edit card", DittoIcons.Edit, keys = "Enter", enabled = doc.cardFile(one) != null, why = NOT_A_CARD_FILE, onClick = { doc.editCard(one) }),
        MenuItem("Cut", DittoIcons.ContentCut, keys = "Ctrl+X", onClick = { doc.cutItems(ids) }),
        MenuItem("Copy", DittoIcons.ContentCopy, keys = "Ctrl+C", onClick = { doc.copyItems(ids) }),
        MenuItem("Paste", DittoIcons.ContentPaste, keys = "Ctrl+V", onClick = { doc.paste() }),
        MenuItem("Duplicate", PrintIcons.Duplicate, keys = "Ctrl+D", onClick = { doc.duplicateItems(ids) }),
        at?.let { addMenu(doc, it) },
        MenuItem("Reload from source", DittoIcons.Refresh, keys = "Ctrl+R", onClick = { ids.forEach { doc.reloadItems(it) } }),
        if (one == null) null else MenuItem("Add image as layer", PrintIcons.Layers, submenu = {
            doc.document.layers.filterNot { it.role.line }.map { layer ->
                MenuItem(layer.name, PrintIcons.Dot, iconColor = com.isycat.dittoprint.model.Ink(layer.role.rgb).color(), onClick = { PrintHost.askPicture("Add image as ${layer.name} layer") { file -> doc.addLayerImage(one, layer.id, file) } })
            }
        }, onClick = {}),
        if (one == null) null else MenuItem("Set its back", PrintIcons.Picture, onClick = { PrintHost.askPicture("Picture for the back") { doc.setBack(it, one) } }),
        MenuItem(
            "Use the sheet's back", enabled = chosen.any { it.back != null }, why = if (one != null) "It has no back of its own." else "They have no backs of their own.",
            onClick = { doc.edit("Use the sheet's back") { before -> before.copy(items = before.items.map { if (it.id in ids) it.copy(back = null) else it }) } },
        ),
        MenuItem("Use the sheet's $noun size", PrintIcons.FitFrame, enabled = chosen.any { it.size != null }, why = "The sheet's size is $its size.", onClick = { doc.fitItems(ids) }),
        MenuLine,
        MenuItem("Remove", DittoIcons.Delete, keys = "Delete", deletes = true, onClick = { doc.removeItems(ids) }),
    )
}

/** What can be done with the layer [id], for a right press on its row. */
internal fun layerMenu(doc: PrintDoc, id: String): List<MenuEntry> {
    val layer = doc.document.layer(id) ?: return emptyList()
    val stays = doc.document.keepsLayer(id)
    val on = doc.document.objectsOn(id)
    return listOfNotNull(
        if (layer.visible) MenuItem("Hide layer", DittoIcons.VisibilityOff, onClick = { doc.edit("Hide layer") { it.withLayer(layer.copy(visible = false)) } })
        else MenuItem("Show layer", DittoIcons.Visibility, onClick = { doc.edit("Show layer") { it.withLayer(layer.copy(visible = true)) } }),
        if (doc.document.kind == DocumentKind.SHEET) null else if (layer.locked) MenuItem("Unlock layer", DittoIcons.LockOpenRight, onClick = { doc.edit("Unlock ${layer.name}") { it.withLayer(layer.copy(locked = false)) } })
        else MenuItem("Lock layer", DittoIcons.Lock, onClick = { doc.edit("Lock ${layer.name}") { it.withLayer(layer.copy(locked = true)) } }),
        MenuLine,
        MenuItem(if (on == 0) "Delete layer" else "Delete layer and what is on it", DittoIcons.Delete, enabled = stays == null, why = stays.orEmpty(), deletes = true, onClick = {
            val gone = doc.page.objects.filter { it.layer == id }.map { it.id }.toSet()
            doc.selection = doc.selection - gone
            if (doc.sheetLayer == id) doc.sheetLayer = null
            doc.edit("Delete ${layer.name}") { it.removingLayer(id) }
        }),
    )
}

/** What the chosen panel of a kirigami takes, for a right press on its row. */
internal fun panelRowMenu(doc: PrintDoc): List<MenuEntry> = doc.panel?.let { doc.document.pattern()?.panel(it) }?.let { panel -> panelTools(doc, panel).flatten().map { it.item() } }.orEmpty()

/** What the chosen panel of a kirigami takes, as on the action bar. */
private fun panelMenu(doc: PrintDoc): List<MenuEntry> {
    val panel = doc.panel?.let { doc.document.pattern()?.panel(it) } ?: return pageMenu(doc, doc.menuAt)
    return panelTools(doc, panel).flatten().map { it.item() } + listOf(MenuLine) + pageMenu(doc, doc.menuAt)
}

/** This tool as a row of a menu. */
private fun Tool.item() = MenuItem(name, icon, checked = on, enabled = enabled, why = why, onClick = onPick)

/** Makes what [tool] draws at its usual size with [at] in its middle, or for text at its top left corner, and no part off the page. */
internal fun PrintDoc.makeAt(tool: ToolKind, at: Point) {
    val cell = document.grid?.cell?.takeIf { document.kind == DocumentKind.SHEET } ?: page.size
    fun Length.atMost(most: Length) = minOf(this, most)
    val width = Length(if (tool == ToolKind.TEXT) 60.0 else if (tool == ToolKind.RECTANGLE || tool == ToolKind.ROUNDED_RECTANGLE) 40.0 else 25.0).atMost(cell.width * 0.8)
    val height = Length(if (tool == ToolKind.TEXT) 15.0 else 25.0).atMost(cell.height * 0.8)
    val x = if (tool == ToolKind.TEXT) at.x else at.x - width / 2.0
    val y = if (tool == ToolKind.TEXT) at.y else at.y - height / 2.0
    fun Length.within(most: Length) = Length(mm.coerceIn(0.0, maxOf(0.0, most.mm)))
    make(tool, Rect(x.within(page.size.width - width), y.within(page.size.height - height), width, height))
}
