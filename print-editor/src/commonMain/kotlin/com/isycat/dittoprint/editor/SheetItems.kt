package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.CellPlace
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.cellAfter
import com.isycat.dittoprint.model.duplicatingItems
import com.isycat.dittoprint.model.pastingItems
import com.isycat.dittoprint.model.removingItems
import com.isycat.dittoprint.model.sizingItems
import toolkit.files.FilePath

/** An item taken from a sheet to be put on another, with the roles of the layers its pictures were on. */
class CopiedItem(val item: GridItem, val roles: Map<String, LayerRole>)

/** What the items [ids] are called in a step: the name of one, the number of several. */
private fun PrintDoc.itemsNamed(ids: Set<String>): String =
    document.items.firstOrNull { it.id == ids.singleOrNull() }?.name ?: "${ids.size} ${(document.grid?.noun ?: "Card").lowercase()}s"

/** Copies the items [ids], to paste on a sheet or a page of any open document. */
fun PrintDoc.copyItems(ids: Set<String>) {
    val whole = document.withSources { pictures.path(it).text }.items.filter { it.id in ids }
    if (whole.isEmpty()) return
    val roles = document.layers.associate { it.id to it.role }
    val text = "dittoPRINT: " + whole.joinToString(", ") { it.name }
    PrintHost.copied = emptyList()
    PrintHost.copiedItems = whole.map { CopiedItem(it, roles) }
    PrintHost.copiedAs = text
    PrintHost.clip?.put(text)
}

fun PrintDoc.cutItems(ids: Set<String>) {
    copyItems(ids)
    removeItems(ids, "Cut")
}

fun PrintDoc.removeItems(ids: Set<String>, step: String = "Remove") {
    if (ids.isEmpty()) return
    edit("$step ${itemsNamed(ids)}") { it.removingItems(ids) }
}

fun PrintDoc.duplicateItems(ids: Set<String>) {
    if (ids.isEmpty()) return
    var made = emptySet<String>()
    edit("Duplicate ${itemsNamed(ids)}") { before -> before.duplicatingItems(ids).also { made = it.second }.first }
    items = made
}

/** Prints the items [ids] at the size of the sheet's cells. */
fun PrintDoc.fitItems(ids: Set<String>) = edit("Use the sheet's size for ${itemsNamed(ids)}") { it.sizingItems(ids, null) }

/** Pastes the items copied last: on a sheet as items, after the chosen ones or in the first empty cells, and on a page as their pictures. */
internal fun PrintDoc.pasteItems(copied: List<CopiedItem>) {
    if (document.kind != DocumentKind.SHEET) {
        take(copied.mapNotNull { held -> (held.item.images.firstOrNull { held.roles[it.layer] == LayerRole.COLOR } ?: held.item.images.firstOrNull())?.let { FilePath.of(it.source) } })
        return
    }
    val chosen = items
    var made = emptySet<String>()
    edit(if (copied.size == 1) "Paste ${copied[0].item.name}" else "Paste ${copied.size} ${(document.grid?.noun ?: "Card").lowercase()}s") { before ->
        // Each picture goes on the layer of the role it came from. One whose role this document has no layer for is left out.
        val things = copied.map { held -> held.item.copy(images = held.item.images.mapNotNull { image -> (held.roles[image.layer] ?: LayerRole.COLOR).let(before::layerFor)?.let { image.copy(layer = it.id) } }) }
        val after = before.items.lastOrNull { it.id in chosen }?.let { before.cellAfter(it.id) }
        before.pastingItems(things, if (after == null) CellPlace.FREE else CellPlace(after, between = true)).also { made = it.second }.first
    }
    items = made
}
