package com.isycat.dittoprint.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.DropZone
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.editormodule.host.HostDocuments

/** What is carried over the start page of [state]. */
internal fun startCarrying(state: HostDocuments) = Carrying({ state.documentContext.files }, { state.documentContext.scope }, state::open, state::tell) { load, _ -> state.landOnStart(load) }
    .also { it.everywhere = { load -> if (load.opened.isEmpty()) null else opening(load) } }

/** Shows [notice] over a new page, where the picture would have gone: the start page has no place for notices. */
private fun HostDocuments.tell(notice: ExportNotice) {
    val doc = PrintType.started(documentContext, PrintDocument.blankPage())
    show(doc, PrintType)
    doc.notice = notice
}

/** What [load] does on the start page beside its presets: a new document that holds it. */
private fun HostDocuments.landOnStart(load: Load): Landing = when {
    load.pictures.isNotEmpty() -> starts(load, "Page", START_PLACE, cards = false) { PrintDocument.blankPage() }
    load.cards.isNotEmpty() || load.tables.isNotEmpty() -> starts(load, "Card sheet", START_PLACE, cards = true) { PrintDocument.sheet(GridLayout.CARD_SHEET) }
    // What it is, a browser tells once it is let go.
    load.unknown.isNotEmpty() -> Landing(Mark.OPEN, "Open in a new tab", whole = true) { load.unknown.forEach { thing -> thing.file?.let(::open) } }
    else -> null
} ?: Landing.refused(load.unread)

/** A new document from the files of [load] at the place [key]: [name] says what it is, [make] makes it empty. Null where it takes none of them; only one with [cards] takes card files and tables. */
private fun HostDocuments.starts(load: Load, name: String, key: Any, cards: Boolean, make: () -> PrintDocument): Landing? {
    val things = load.pictures.ifEmpty { if (cards) load.cards.ifEmpty { load.tables.take(1) } else emptyList() }
    val first = things.firstOrNull() ?: return null
    val table = first.kind == LoadKind.TABLE
    val noun = if (first.kind == LoadKind.CARD) "card" else "picture"
    val from = if (table) first.file?.name ?: "a table" else if (things.size == 1) "a $noun" else "${things.size} ${noun}s"
    val used = if (first.kind == LoadKind.PICTURE) setOf(LoadKind.PICTURE, LoadKind.DIRECTORY) else setOf(first.kind)
    val left = load.things.filter { it.kind !in used } + if (table) load.tables.drop(1) else emptyList()
    val files = things.mapNotNull { it.file }
    return Landing(Mark.ADD, "New ${name.lowercase()} from $from", Load.leftOut(left.map { it.file?.name }), place = key, files = things.map { it.file }) {
        val doc = PrintType.started(documentContext, make())
        show(doc, PrintType)
        if (table) doc.importTable(files.firstOrNull()) else if (doc.document.grid != null) doc.addAll(files) else doc.placeAll(files)
    }
}

/** The tile of the preset [name] as a place for files: they go into the new document it [make]s. */
@Composable
internal fun Modifier.startPlace(state: HostDocuments, carrying: Carrying, name: String, cards: Boolean, make: () -> PrintDocument): Modifier =
    dropPlace(carrying, "preset-$name", round = 14.dp) { load, _ -> state.starts(load, name, "preset-$name", cards, make) }

private const val START_PLACE = "start"

/** The start page's own place for files, under its actions, where something is carried and in a browser. It says what letting go beside the presets does. */
@Composable
internal fun StartDropZone(state: HostDocuments, carrying: Carrying) {
    val landing = carrying.load?.let { state.landOnStart(it) }?.takeIf { it.place == START_PLACE }
    val browser = PrintHost.downloads != null
    if (landing != null) DropZone(if (carrying.load?.things?.size == 1) "Drop it anywhere else" else "Drop them anywhere else", title = landing.words.orEmpty())
    else if (browser) DropZone("Documents, SVG, DXF, PNG, JPEG, WebP, AVIF", title = "Drop a file anywhere to open it", onChoose = { state.chooseFile() })
}
