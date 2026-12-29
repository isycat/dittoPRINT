package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.MenuLine
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.Side
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Text
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.PictureFit

/** Turns the view of the sheet to its other side. */
internal fun PrintDoc.turnOver() {
    cancelDrag()
    onBack = !onBack
}

/** Turns the sheet over, at the top right of the view, and says when the back shows. */
@Composable
internal fun TurnOverButton(doc: PrintDoc, modifier: Modifier = Modifier) {
    val back = doc.shownBack != null
    Row(modifier.endsLayerLook(doc), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (back) Text(
            "Back of the sheet", Modifier.background(Ditto.colors.surfaceContainer, RoundedCornerShape(8.dp)).border(1.dp, Ditto.colors.primary, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
            Ditto.type.small,
        )
        IconButton(
            PrintIcons.TurnOver, if (back) "See the front" else "See the back", { doc.turnOver() }, size = IconSize.Tool, keys = listOf("Shift", "B"),
            tint = if (back) Ditto.colors.primary else Color.Unspecified, tipSide = Side.Left, bare = true,
        )
    }
}

/** The menu of the back of a sheet beside its cards. */
internal fun backMenu(doc: PrintDoc): List<MenuEntry> = listOf(
    MenuItem("Set every back", PrintIcons.Picture, onClick = { doc.askBack(null) }),
    MenuItem("Remove the back picture", DittoIcons.Delete, enabled = !doc.document.grid?.back.isNullOrEmpty(), why = "No back picture is set.", onClick = { doc.removeBack(null) }),
    MenuLine,
    MenuItem("See the front", PrintIcons.TurnOver, keys = "Shift B", onClick = { doc.turnOver() }),
    MenuItem("Fit the page", keys = "Ctrl 0", onClick = { doc.fitView() }),
)

/** Asks for the back of the item [item], or of every item with none of its own where that is null. */
private fun PrintDoc.askBack(item: String?) = PrintHost.askPicture(if (item == null) "Picture for every back" else "Picture for the back") { setBack(it, item) }

private fun PrintDoc.removeBack(item: String?) {
    if (item == null) return edit("Remove the back picture") { it.copy(grid = it.grid?.copy(back = "")) }
    val name = document.items.firstOrNull { it.id == item }?.name ?: return
    edit("Remove the back of $name") { before -> before.copy(items = before.items.map { if (it.id == item) it.copy(back = null) else it }) }
}

/** Whether backs are printed, the back of every card, and that of the chosen card. */
@Composable
internal fun BacksPanel(doc: PrintDoc, grid: GridLayout) {
    val noun = grid.noun.lowercase()
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        PropertyRows {
            SwitchRow("Print backs", grid.printBacks, { on -> doc.edit(if (on) "Print backs" else "Stop printing backs") { it.copy(grid = (it.grid ?: grid).copy(printBacks = on)) } })
        }
        if (!grid.printBacks) return@Column
        BackRow(doc, grid, null, "Every $noun", grid.back, "No picture")
        val chosen = doc.document.items.firstOrNull { it.id == doc.item } ?: return@Column
        BackRow(doc, grid, chosen.id, chosen.name, chosen.back.orEmpty(), if (grid.back.isEmpty()) "No picture" else "As every $noun")
    }
}

/** One back: its picture, small, whose it is, and the buttons to choose and remove it. A picture can be dropped on it. */
@Composable
private fun BackRow(doc: PrintDoc, grid: GridLayout, item: String?, whose: String, source: String, none: String) {
    val key = if (item == null) "back" else "back/$item"
    val picture = source.takeIf { it.isNotEmpty() }?.let { doc.pictures.of(it) }
    val file = source.takeIf { it.isNotEmpty() }?.let { doc.pictures.path(it).name }
    Row(
        Modifier.fillMaxWidth().dropPlace(doc.carrying, key, field = true) { load, _ -> setsPicture(load, key, if (item == null) "Set the back" else "Set the back of $whose") { doc.setBack(it, item) } },
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(4.dp)
        val high = 56.dp
        val wide = high * (grid.cell.width.mm / grid.cell.height.mm).toFloat().coerceIn(0.4f, 1.4f)
        Canvas(Modifier.width(wide).height(high).clip(shape).background(Ditto.colors.surfaceLowest).border(1.dp, Ditto.colors.outlineVariant, shape)) {
            if (picture != null) drawFitted(picture.bitmap, PxRect(Offset.Zero, size), PictureFit.FILL)
        }
        Column(Modifier.weight(1f)) {
            Text(whose, style = Ditto.type.body)
            Text(
                if (file == null) none else if (doc.pictures.failed(source)) "$file cannot be read" else file,
                style = Ditto.type.small, color = Ditto.colors.onSurfaceVariant,
            )
        }
        if (file == null) Button("Choose", { doc.askBack(item) })
        else {
            IconButton(PrintIcons.Swap, "Replace the back", { doc.askBack(item) }, size = IconSize.Small)
            IconButton(DittoIcons.Close, "Remove the back", { doc.removeBack(item) }, size = IconSize.Small)
        }
    }
}
