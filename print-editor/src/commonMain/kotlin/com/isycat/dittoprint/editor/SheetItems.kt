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
import kotlinx.coroutines.launch
import toolkit.files.FilePath

/** An item taken from a sheet to be put on another, with the roles of the layers its pictures were on. */
class CopiedItem(val item: GridItem, val roles: Map<String, LayerRole>) {
    /** The file of its coloured picture, or of its first where it has none in colour. */
    val picture: FilePath? get() = (item.images.firstOrNull { roles[it.layer] == LayerRole.COLOR } ?: item.images.firstOrNull())?.let { FilePath.of(it.source) }
}

/** The items [ids] as another document takes them, their pictures by whole paths. */
internal fun PrintDoc.copied(ids: Set<String>): List<CopiedItem> {
    val roles = document.layers.associate { it.id to it.role }
    return document.withSources { pictures.path(it).text }.items.filter { it.id in ids }.map { CopiedItem(it, roles) }
}

/** What the items [ids] are called in a step: the name of one, the number of several. */
private fun PrintDoc.itemsNamed(ids: Set<String>): String =
    document.items.firstOrNull { it.id == ids.singleOrNull() }?.name ?: "${ids.size} ${(document.grid?.noun ?: "Card").lowercase()}s"

/** Copies the items [ids], to paste on a sheet or a page of any open document. */
fun PrintDoc.copyItems(ids: Set<String>) {
    val copied = copied(ids)
    if (copied.isEmpty()) return
    val text = "dittoPRINT: " + copied.joinToString(", ") { it.item.name }
    PrintHost.copied = emptyList()
    PrintHost.copiedItems = copied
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

/** Pastes [copied] as the undo step [step]: on a sheet as items at [place], or after the chosen ones where that is null, and on a page as their pictures. */
internal fun PrintDoc.pasteItems(
    copied: List<CopiedItem>, step: String = if (copied.size == 1) "Paste ${copied[0].item.name}" else "Paste ${copied.size} ${(document.grid?.noun ?: "Card").lowercase()}s", place: CellPlace? = null,
) {
    if (document.kind != DocumentKind.SHEET) {
        context.scope.launch { placeAll(copied.mapNotNull { it.picture }, step = step) }
        return
    }
    val chosen = items
    var made = emptySet<String>()
    edit(step) { before ->
        // Each picture goes on the layer of the role it came from. One whose role this document has no layer for is left out.
        val things = copied.map { held -> held.item.copy(images = held.item.images.mapNotNull { image -> (held.roles[image.layer] ?: LayerRole.COLOR).let(before::layerFor)?.let { image.copy(layer = it.id) } }) }
        val after = before.items.lastOrNull { it.id in chosen }?.let { before.cellAfter(it.id) }
        before.pastingItems(things, place ?: if (after == null) CellPlace.FREE else CellPlace(after, between = true)).also { made = it.second }.first
    }
    items = made
}
