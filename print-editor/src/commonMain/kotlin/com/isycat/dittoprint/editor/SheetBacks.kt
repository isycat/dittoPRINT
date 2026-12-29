package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.MenuLine
import com.isycat.compose.ditto.PathField
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.Side
import com.isycat.compose.ditto.SwitchRow
import com.isycat.dittoprint.model.GridLayout

/** Turns the view of the sheet to its other side. */
internal fun PrintDoc.turnOver() {
    cancelDrag()
    onBack = !onBack
}

/** Turns the sheet over, at the top right of the view: coloured while the back shows. */
@Composable
internal fun TurnOverButton(doc: PrintDoc, modifier: Modifier = Modifier) {
    val back = doc.shownBack != null
    IconButton(
        PrintIcons.TurnOver, if (back) "See the front" else "See the back", { doc.turnOver() }, modifier.endsLayerLook(doc), size = IconSize.Tool, keys = listOf("Shift", "B"),
        tint = if (back) Ditto.colors.primary else Color.Unspecified, tipSide = Side.Left, bare = true,
    )
}

/** The menu of the back of a sheet beside its cards. */
internal fun backMenu(doc: PrintDoc): List<MenuEntry> = listOf(
    MenuItem("Set every back", PrintIcons.Picture, onClick = { doc.askBack(null) }),
    MenuItem("Remove the back picture", DittoIcons.Delete, enabled = !doc.document.grid?.back.isNullOrEmpty(), why = "No back picture is set.", onClick = { doc.removeBack(null) }),
    MenuLine,
    MenuItem("See the front", PrintIcons.TurnOver, keys = "Shift+B", onClick = { doc.turnOver() }),
    MenuItem("Fit the page", keys = "Ctrl+0", onClick = { doc.fitView() }),
)

/** Asks for the back of the item [item], or of every item with none of its own where that is null. */
private fun PrintDoc.askBack(item: String?) = PrintHost.askPicture(if (item == null) "Picture for every back" else "Picture for the back") { setBack(it, item) }

private fun PrintDoc.removeBack(item: String?) {
    if (item == null) return edit("Remove the back picture") { it.copy(grid = it.grid?.copy(back = "")) }
    val name = document.items.firstOrNull { it.id == item }?.name ?: return
    edit("Remove the back of $name") { before -> before.copy(items = before.items.map { if (it.id == item) it.copy(back = null) else it }) }
}

/** Whether backs are printed, the picture on the back of every card, and that of the chosen card. */
@Composable
internal fun BackRows(doc: PrintDoc, grid: GridLayout) {
    SwitchRow("Print backs", grid.printBacks, { on -> doc.edit(if (on) "Print backs" else "Stop printing backs") { it.copy(grid = (it.grid ?: grid).copy(printBacks = on)) } })
    if (!grid.printBacks) return
    PropertyRow("Back") { BackField(doc, null, "Back", grid.back, "A picture for every back") }
    val chosen = doc.document.items.firstOrNull { it.id == doc.item } ?: return
    val name = "Back of ${chosen.name}"
    PropertyRow(name) { BackField(doc, chosen.id, name, chosen.back.orEmpty(), if (grid.back.isEmpty()) "No picture" else "As every ${grid.noun.lowercase()}") }
}

/** The picture of one back, [source]. Left blank it is removed; a picture can be dropped on it. */
@Composable
private fun RowScope.BackField(doc: PrintDoc, item: String?, name: String, source: String, none: String) {
    val key = if (item == null) "back" else "back/$item"
    PathField(
        source, { typed -> if (typed.isBlank()) doc.removeBack(item) else doc.setBack(doc.pictures.path(typed.trim()), item) },
        onBrowse = { doc.askBack(item) },
        name, Modifier.weight(1f).dropPlace(doc.carrying, key, field = true) { load, _ -> setsPicture(load, key, "Set the ${name.replaceFirstChar(Char::lowercase)}") { doc.setBack(it, item) } },
        icon = PrintIcons.Picture, placeholder = none, missing = if (source.isNotEmpty() && doc.pictures.failed(source)) "The picture cannot be read." else null,
        menu = {
            listOf(
                MenuItem(if (doc.shownBack == null) "See the back" else "See the front", PrintIcons.TurnOver, keys = "Shift+B", onClick = { doc.turnOver() }),
                MenuItem("Choose a picture…", PrintIcons.Picture, onClick = { doc.askBack(item) }),
                MenuLine,
                MenuItem("Remove the back picture", DittoIcons.Delete, enabled = source.isNotEmpty(), why = "No back picture is set.", deletes = true, onClick = { doc.removeBack(item) }),
            )
        },
    )
}
