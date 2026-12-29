package com.isycat.dittoprint.editor

import androidx.compose.ui.geometry.Offset
import com.isycat.dittoprint.model.CellPlace
import com.isycat.dittoprint.model.cellAfter
import com.isycat.dittoprint.model.cellOf
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.FoldPanel
import com.isycat.dittoprint.model.Frames
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.Grip
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.SnapLines
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.insertingItems
import com.isycat.dittoprint.model.mm
import com.isycat.dittoprint.model.pictureSources
import com.isycat.dittoprint.model.placedFrames
import com.isycat.dittoprint.model.placedSize
import com.isycat.dittoprint.model.withSheetPages
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import toolkit.files.FileKind
import toolkit.files.FilePath
import kotlin.math.roundToInt

/** What a picture not read yet, or one a browser tells nothing of, takes on a page. */
private val UNREAD = Size(40.mm, 28.mm)

/** The frame of a text that is let go on a page. */
private val TEXT = Size(80.mm, 20.mm)

private val PICTURES = setOf(LoadKind.PICTURE, LoadKind.DIRECTORY, LoadKind.UNKNOWN)

/** The key of a layer's row in a list, of an object's, of an item's, and of a box panel's, among the places of [Carrying]. */
internal data class LayerPlace(val id: String)
internal data class ObjectPlace(val id: String)
internal data class ItemPlace(val id: String)
internal data class PanelPlace(val id: String)

/** What a load does on this document wherever it is let go: files of their own open, and a directory finds the pictures that are missing. */
internal fun PrintDoc.landsAnywhere(load: Load): Landing? {
    if (load.opened.isNotEmpty()) return opening(load)
    if (importing != null) return Landing.refused()
    val missing = missingPictures()
    val directory = load.directories.singleOrNull()?.file
    if (missing.isEmpty() || directory == null) return null
    return Landing(Mark.OPEN, if (missing.size == 1) "Find the missing picture here" else "Find the ${missing.size} missing pictures here", whole = true) { findPictures(missing, directory) }
}

/** Documents and drawings, which open in tabs of their own. */
internal fun opening(load: Load): Landing {
    val one = load.opened.singleOrNull()
    val file = one?.file
    val words = when {
        one == null -> "Open ${load.opened.size} files"
        one.kind == LoadKind.DRAWING -> "Import ${file?.name ?: "the drawing"}"
        else -> "Open ${file?.nameWithoutExtension ?: "the document"}"
    }
    return Landing(Mark.OPEN, words, whole = true, opens = true)
}

/** What [load] does at [at] of the window, on the page or the sheets themselves. */
internal fun PrintDoc.land(carrying: Carrying, load: Load, at: Offset): Landing {
    val local = at - carrying.origin
    if (document.kirigami != null && folded.main || view.window?.contains(local) == false || !view.fitted) return Landing.refused(load.unread)
    val lands = if (document.kind == DocumentKind.SHEET) onSheet(carrying, load, view.toPage(local)) else onPage(carrying, load, local, view.length(carrying.reach))
    return lands ?: Landing.refused(load.unread ?: if (load.cards.isNotEmpty() && load.things.size == load.cards.size) "Cards go on a card sheet" else null)
}

private fun PrintDoc.onPage(carrying: Carrying, load: Load, local: Offset, reach: Length): Landing? {
    val point = view.toPage(local)
    val layer = document.layerFor(LayerRole.COLOR) ?: document.layers.first()
    val line = mapOf<Any, Boolean>(LayerPlace(layer.id) to true)
    if (load.text != null) {
        val typed = (page.find(editing.orEmpty()) as? TextFrame)?.takeIf { Frames.hit(it, point, Length.ZERO) }
        if (typed != null) return Landing(Mark.ADD, "Place text", lit = corners(typed.frame, typed.rotation)) { typeIn(typed, load.text) }
        if (layer.locked) return Landing.refused("${layer.name} is locked", locked = true)
        val (frames, snapped) = placed(listOf(textSize(load.text)), point, reach)
        return Landing(Mark.ADD, "Place text", frames = frames, snapped = snapped, lines = line, ground = true) { placeText(load.text, frames[0]) }
    }
    val pictures = load.pictures + load.unknown
    // A directory that is not listed yet, or holds none.
    if (pictures.isEmpty()) return null
    val one = pictures.singleOrNull()?.takeIf { it.kind == LoadKind.PICTURE }
    val under = if (one == null) null else topAt(this, local, 0f) { it is Picture } as Picture?
    if (under != null) return Landing(Mark.REPLACE, "Replace ${under.name}", load.leftOut(PICTURES), lit = corners(under.frame, under.rotation), place = ObjectPlace(under.id)) { one?.file?.let { replacePicture(under.id, it) } }
    document.pattern()?.panels?.lastOrNull { within(point, it.corners) }?.let { return fills(load, it) }
    if (layer.locked) return Landing.refused("${layer.name} is locked", locked = true)
    // Nothing is told of the files, not even that they are pictures.
    if (load.pictures.isEmpty()) return Landing(Mark.ADD, "Place on the page", load.leftOut(PICTURES), ground = true) { placeAll(pictures.mapNotNull { it.file }, point, reach) }
    val files = pictures.map { it.file }
    val (frames, snapped) = placed(files.map { file -> carrying.picture(file)?.let { placedSize(it.pixelWidth, it.pixelHeight, page.contentBox.size) } ?: UNREAD }, point, reach)
    val words = when {
        files.size > 1 -> "Place ${files.size} pictures"
        else -> "Place ${files[0]?.nameWithoutExtension ?: "a picture"}"
    }
    return Landing(Mark.ADD, words, load.leftOut(PICTURES), frames = frames, snapped = snapped, files = files, lines = line, ground = true) { placeAll(files.filterNotNull(), point, reach) }
}

/** Fills the box panel [panel] with the first picture of [load]. */
internal fun PrintDoc.fills(load: Load, panel: FoldPanel): Landing? {
    val pictures = load.pictures + load.unknown
    val file = (pictures.firstOrNull() ?: return null).file
    val left = pictures.drop(1).map { it.file?.name } + load.things.filter { it.kind !in PICTURES }.map { it.file?.name }
    return Landing(Mark.ADD, "Fill ${panel.name}", Load.leftOut(left), place = PanelPlace(panel.id), lit = panel.corners) {
        if (file != null) pictureOf(file)?.let { place(file, it, panel.bounds, "Fill ${panel.name}") } ?: unread(listOf(file)) { place(it, panel.bounds) }
    }
}

private fun PrintDoc.onSheet(carrying: Carrying, load: Load, point: Point): Landing? {
    if (load.pictures.isEmpty() && load.cards.isEmpty()) takesTable(load)?.let { return it }
    if (load.pictures.isEmpty() && load.unknown.isEmpty() && load.cards.isEmpty()) return null
    // One picture on the back of the sheet is the back of the card that lies there, or of every card.
    if (shownBack != null && load.cards.isEmpty() && load.pictures.size + load.unknown.size == 1) {
        val under = shownCells(this).firstOrNull { it.box.contains(point) }
        val file = (load.pictures + load.unknown).single().file
        return Landing(Mark.REPLACE, if (under == null) "Set the back" else "Set the back of ${under.item.name}", load.leftOut(PICTURES), place = under?.let { ItemPlace(it.item.id) }, lit = under?.let { corners(it.box, 0.0) }.orEmpty()) {
            file?.let { setBack(it, under?.item?.id) }
        }
    }
    val cell = cells(document).firstOrNull { it.box.contains(point) }
    val one = load.pictures.singleOrNull()?.takeIf { load.cards.isEmpty() && load.unknown.isEmpty() }
    if (cell != null && across(cell, point) in MIDDLE && one != null && attached(one.file) == null) {
        val item = cell.item
        return Landing(Mark.REPLACE, "Replace ${item.name}", load.leftOut(PICTURES), place = ItemPlace(item.id), lit = corners(cell.box, 0.0)) { one.file?.let { replaceItem(item.id, it) } }
    }
    return addsTo(carrying, load, placeAt(point))
}

/** The part of a card's width where a picture replaces it. */
private val MIDDLE = 0.25..0.75

private fun across(cell: Cell, point: Point) = (point.x - cell.box.x).mm / cell.box.width.mm

/**
 * Where new cards let go at [point] go: into an empty cell, before a card on its first quarter and after it on the rest.
 * Beside a card its nearer side counts, so that the space between two cards belongs to both of them.
 */
private fun PrintDoc.placeAt(point: Point): CellPlace {
    val cells = cells(document)
    cells.firstOrNull { it.box.contains(point) }?.let { return beside(it.item.id, after = across(it, point) >= MIDDLE.start) }
    slots(document).firstOrNull { it.item == null && it.box.contains(point) }?.let { return CellPlace(it.cell) }
    return cells.firstOrNull { it.box.grown(4.mm).contains(point) }?.let { beside(it.item.id, after = across(it, point) >= 0.5) } ?: CellPlace.FREE
}

/** Whether the cards [copied], carried from another document of the window, can be let go here. */
internal fun PrintDoc.takesCards(copied: List<CopiedItem>): Boolean =
    importing == null && !carrying.dialogOpen() && (document.kind == DocumentKind.SHEET || copied.any { it.picture != null })

/** What letting the cards [copied] go on this document's tab does: they go in the first empty cells of its sheets, or in the middle of its page as pictures. */
internal fun PrintDoc.landCardsOnTab(copied: List<CopiedItem>): Landing = copyWords(copied).let { words -> Landing(Mark.ADD, words) { pasteItems(copied, words, CellPlace.FREE) } }

/** What letting the cards [copied] go at [at] of the window does: on a sheet they go in there, on a page their pictures do as files would. */
internal fun PrintDoc.landCards(copied: List<CopiedItem>, at: Offset): Landing {
    if (document.kind != DocumentKind.SHEET) return land(carrying, Load(copied.mapNotNull { card -> card.picture?.let { LoadThing(LoadKind.PICTURE, it) } }), at)
    val local = at - carrying.origin
    val point = view.toPage(local)
    val corner = sheetCorner(document, sheetAt(document, point))
    val over = view.fitted && view.window?.contains(local) != false && Rect(corner.x, corner.y, document.sheet.width, document.sheet.height).contains(point)
    if (!over) return Landing.refused()
    val place = placeAt(point)
    var made = emptySet<String>()
    val sheet = document.insertingItems(copied.map { GridItem("", it.item.name, size = it.item.size) }, place).also { made = it.second }.first.withSheetPages()
    val words = copyWords(copied)
    return Landing(Mark.ADD, words, sheet = sheet, made = made.toList(), ground = true) { pasteItems(copied, words, place) }
}

private fun PrintDoc.copyWords(copied: List<CopiedItem>) = "Copy ${copied.singleOrNull()?.item?.name ?: counted(copied.size, (document.grid?.noun ?: "Card").lowercase())} to $title"

/** The item and the layer that the name of [file] says it is for, where the sheet has that item: "Dusk.white" for the White layer of Dusk. */
private fun PrintDoc.attached(file: FilePath?): Pair<GridItem, NamedPicture>? {
    if (file == null) return null
    val named = document.namedPicture(file).takeIf { it.said } ?: return null
    return document.items.firstOrNull { it.name == named.item }?.let { it to named }
}

/** The place right before or [after] the item [id]. */
internal fun PrintDoc.beside(id: String, after: Boolean): CellPlace = (if (after) document.cellAfter(id) else document.cellOf(id))?.let { CellPlace(it, between = true) } ?: CellPlace.FREE

/** Adds the pictures and cards of [load] to the sheet at [place]. */
internal fun PrintDoc.addsTo(carrying: Carrying, load: Load, place: CellPlace): Landing? {
    val adds = load.things.flatMap { thing ->
        when (thing.kind) {
            LoadKind.PICTURE, LoadKind.CARD, LoadKind.UNKNOWN -> listOf(thing.file)
            LoadKind.DIRECTORY -> thing.inside.orEmpty()
            else -> emptyList()
        }
    }
    if (adds.isEmpty()) return null
    val left = load.leftOut(PICTURES + LoadKind.CARD)
    val files = adds.filterNotNull()
    val drop: suspend () -> Unit = { addAll(files, place) }
    // A picture for a layer of a card goes there wherever it is let go.
    if (adds.size == 1) attached(adds[0])?.let { (item, named) ->
        val has = item.images.any { it.layer == named.layer.id }
        val cell = cells(document).firstOrNull { it.item.id == item.id }
        return Landing(
            if (has) Mark.REPLACE else Mark.ADD, if (has) "Replace ${named.layer.name} of ${item.name}" else "Add to ${named.layer.name} of ${item.name}", left,
            place = ItemPlace(item.id), lit = cell?.let { corners(it.box, 0.0) }.orEmpty(), drop = drop,
        )
    }
    // Nothing is told of the files, not even that they are pictures.
    if (load.pictures.isEmpty() && load.cards.isEmpty()) return Landing(Mark.ADD, "Add to the sheet", left, ground = true, drop = drop)
    // The sheet with the new cards in it, their pictures left out.
    var sheet = document
    val new = ArrayList<FilePath?>()
    val placeholders = ArrayList<GridItem>()
    for (file in adds) {
        val name = file?.let { document.namedPicture(it).item }
        val known = name != null && (attached(file) != null || placeholders.any { it.name == name && document.namedPicture(file).said })
        if (known) continue
        new += file
        placeholders += GridItem("", name.orEmpty())
    }
    var made = emptySet<String>()
    sheet = sheet.insertingItems(placeholders, place).also { made = it.second }.first.withSheetPages()
    val noun = (document.grid?.noun ?: "Card").lowercase()
    val words = when {
        adds.size == 1 -> "Add ${files.firstOrNull()?.let { document.namedPicture(it).item } ?: "a $noun"}"
        placeholders.isEmpty() -> "Add ${counted(adds.size, "picture")}"
        else -> "Add ${counted(placeholders.size, noun)}"
    }
    val more = if (load.unknown.isNotEmpty()) null else "${counted(sheet.items.size, noun)}, ${counted(sheet.sheets().size, "sheet")}"
    // The row of the list that the new cards come before, or the last one, which they come after.
    val next = sheet.items.dropWhile { it.id !in made }.firstOrNull { it.id !in made }
    val row = if (document.items.isEmpty()) emptyMap() else if (next != null && made.isNotEmpty()) mapOf<Any, Boolean>(ItemPlace(next.id) to false) else mapOf<Any, Boolean>(ItemPlace(document.items.last().id) to true)
    return Landing(Mark.ADD, words, left ?: more, files = new, sheet = sheet, made = made.toList(), lines = row, ground = true, drop = drop)
}

/** Puts the one picture of [load] on [layer] of the chosen card; null where no card is chosen or the layer takes no pictures. */
internal fun PrintDoc.addsToLayer(load: Load, layer: com.isycat.dittoprint.model.Layer): Landing? {
    val item = document.items.firstOrNull { it.id == item } ?: return null
    val one = (load.pictures + load.unknown).singleOrNull() ?: return null
    if (layer.role.line) return null
    if (layer.locked) return Landing.refused("${layer.name} is locked", locked = true)
    val has = item.images.any { it.layer == layer.id }
    return Landing(if (has) Mark.REPLACE else Mark.ADD, if (has) "Replace ${layer.name} of ${item.name}" else "Add to ${layer.name} of ${item.name}", load.leftOut(PICTURES), place = LayerPlace(layer.id)) { one.file?.let { addLayerImage(item.id, layer.id, it) } }
}

/** A field that holds one picture. */
internal fun setsPicture(load: Load, key: Any, words: String, set: (FilePath) -> Unit): Landing? {
    val one = (load.pictures + load.unknown).singleOrNull()?.takeIf { load.directories.isEmpty() } ?: return null
    return Landing(Mark.REPLACE, words, load.leftOut(PICTURES), place = key) { one.file?.let(set) }
}

/** A field that holds a directory. [words] is given its name. */
internal fun setsDirectory(load: Load, key: Any, words: (String) -> String, set: (FilePath) -> Unit): Landing? {
    val directory = load.directories.singleOrNull()?.file ?: return null
    return Landing(Mark.OPEN, words(directory.name), place = key) { set(directory) }
}

private fun corners(frame: Rect, rotation: Double): List<Point> = listOf(Grip.TOP_LEFT, Grip.TOP_RIGHT, Grip.BOTTOM_RIGHT, Grip.BOTTOM_LEFT).map { Frames.place(frame, rotation, it) }

/** Frames of [sizes] with the first at [at], brought together onto a line of the page within [reach]. */
private fun PrintDoc.placed(sizes: List<Size>, at: Point, reach: Length): Pair<List<Rect>, SnapLines.Snapped> {
    val frames = placedFrames(sizes, at, page.contentBox.right)
    val box = Rect.around(frames)!!
    val snapped = SnapLines.of(page, emptySet()).move(box, Length.ZERO, Length.ZERO, reach)
    // Along a direction where nothing is near, to a tenth of a millimetre.
    fun tenth(from: Length) = Length((from.mm * 10).roundToInt() / 10.0) - from
    val dx = if (snapped.upright != null) snapped.dx else tenth(box.x)
    val dy = if (snapped.level != null) snapped.dy else tenth(box.y)
    return frames.map { it.movedBy(dx, dy) } to snapped
}

/** The picture in [file], read and kept for this document; null where it cannot be read. */
internal suspend fun PrintDoc.pictureOf(file: FilePath): ReadPicture? {
    val shown = carrying.picture(file) ?: attempt { pictures.read(file) } ?: return null
    pictures.keep(sourceOf(file), shown)
    carrying.keep(file, shown)
    return shown
}

/**
 * What [read] makes of each of [files], in their order, without those it cannot read; a notice names the pictures among
 * them. After a second a notice says how far it is, and its Stop keeps what is done.
 */
internal suspend fun <T : Any> PrintDoc.readEach(files: List<FilePath>, again: (FilePath) -> Unit = ::addItem, read: suspend (FilePath) -> T?): List<T> = coroutineScope {
    var done = 0
    var stopped = false
    val tells = launch {
        delay(1000)
        while (true) {
            carrying.reading = ReadingPictures(done, files.size) { stopped = true }
            delay(100)
        }
    }
    val failed = ArrayList<FilePath>()
    val out = ArrayList<T>()
    for (file in files) {
        if (stopped) break
        val made = read(file)
        if (made != null) out += made else if (Load.kind(file.name) != LoadKind.CARD) failed += file
        done++
    }
    tells.cancel()
    carrying.reading = null
    if (failed.isNotEmpty()) unread(failed, again)
    out
}

/** Says which pictures could not be read. */
private fun PrintDoc.unread(files: List<FilePath>, again: (FilePath) -> Unit) {
    val one = files.singleOrNull()
    notice = ExportNotice(if (one != null) "${one.name} is not a picture dittoPRINT can read." else "${files.size} pictures could not be read", failed = true, choose = { PrintHost.askPicture("Choose another picture", then = again) })
}

/** Places the pictures in [files] on the page as one undo step, the first with its middle [at] a place, or all in the middle of the page where that is null. The step is called [step] where it is given. */
internal suspend fun PrintDoc.placeAll(files: List<FilePath>, at: Point? = null, reach: Length = Length.ZERO, step: String? = null) {
    val on = pageId
    val read = readEach(files, { place(it, at = at) }) { file -> pictureOf(file)?.let { file to it } }
    if (read.isEmpty()) return
    val sizes = read.map { (_, shown) -> placedSize(shown.pixelWidth, shown.pixelHeight, page.contentBox.size) }
    val room = page.contentBox
    val frames = if (at != null) placed(sizes, at, reach).first else placedFrames(sizes, Point(room.x + sizes[0].width / 2.0, room.y), room.right).let { all ->
        val box = Rect.around(all)!!
        all.map { it.movedBy(room.centre.x - box.centre.x, room.centre.y - box.centre.y) }
    }
    val made = LinkedHashSet<String>()
    edit(step ?: if (read.size == 1) "Place ${read[0].first.nameWithoutExtension}" else "Place ${read.size} pictures") { before ->
        read.foldIndexed(before) { index, document, (file, shown) -> document.withPlaced(on, file, sourceOf(file), shown, frames[index]).also { made += it.second }.first }
    }
    pageId = on
    selection = made
}

private fun PrintDocument.withPlaced(on: String, file: FilePath, source: String, shown: ReadPicture, frame: Rect): Pair<PrintDocument, List<String>> {
    val layer = (layerFor(LayerRole.COLOR) ?: layers.first()).id
    val name = freeName(on, file.nameWithoutExtension)
    return adding(on) { id -> Picture(id, name, layer, frame, source = source, pixelWidth = shown.pixelWidth, pixelHeight = shown.pixelHeight) }?.let { it.first to listOf(it.second.id) } ?: (this to emptyList())
}

/** Places the read picture of [file] in [frame] as the undo step [step]. */
private fun PrintDoc.place(file: FilePath, shown: ReadPicture, frame: Rect, step: String) {
    val on = pageId
    var made = emptyList<String>()
    edit(step) { before -> before.withPlaced(on, file, sourceOf(file), shown, frame).also { made = it.second }.first }
    selection = made.toSet()
}

/**
 * Places the picture in [file] on the page as one undo step: at the size it prints at 300 DPI, no larger than the room
 * inside the margins, in the middle of it or with its own middle [at] a place. [over] a panel the frame is the panel and the picture fills it.
 */
fun PrintDoc.place(file: FilePath, over: Rect? = null, at: Point? = null) {
    context.scope.launch {
        if (over == null) return@launch placeAll(listOf(file), at)
        val shown = pictureOf(file) ?: return@launch unread(listOf(file)) { place(it, over) }
        place(file, shown, over, "Place ${file.nameWithoutExtension}")
    }
}

/** What a thing made from the file [was] is called once it is made from [file]: its own name stays, one that was the file's changes with it. */
private fun renamed(name: String, was: String, file: FilePath) = if (name == FilePath.of(was).nameWithoutExtension) file.nameWithoutExtension else name

/** Shows the picture in [file] in place of that of the picture [id]. Its frame, turn, crop and layer stay. */
internal suspend fun PrintDoc.replacePicture(id: String, file: FilePath) {
    val on = pageId
    val was = page.find(id) as? Picture ?: return
    val shown = pictureOf(file) ?: return unread(listOf(file)) { context.scope.launch { replacePicture(id, it) } }
    edit("Replace ${was.name}") { before ->
        before.withObject(on, id) { thing -> (thing as Picture).copy(name = renamed(was.name, was.source, file), source = sourceOf(file), pixelWidth = shown.pixelWidth, pixelHeight = shown.pixelHeight) }
    }
    selection = setOf(id)
}

/** Shows the picture in [file] on the card [id] in place of its coloured one. Its other layers, its back and its size stay. */
private suspend fun PrintDoc.replaceItem(id: String, file: FilePath) {
    val was = document.items.firstOrNull { it.id == id } ?: return
    val shown = pictureOf(file) ?: return unread(listOf(file)) { context.scope.launch { replaceItem(id, it) } }
    val layer = document.namedPicture(file).layer.id
    edit("Replace ${was.name}") { before ->
        val has = before.items.first { it.id == id }
        val old = has.images.firstOrNull { it.layer == layer }
        val source = sourceOf(file)
        val image = LayerImage(layer, source, shown.pixelWidth, shown.pixelHeight, settings = old?.settings)
        val name = if (old == null) has.name else renamed(has.name, old.source, file)
        before.withItem(has.copy(name = name, images = has.images.map { if (it.layer == layer) image else it } + if (old == null) listOf(image) else emptyList(), source = if (has.source == old?.source) source else has.source))
    }
    item = id
}

/** How large a frame [text] takes: as wide as a new text frame, as high as its lines come to. */
private fun PrintDoc.textSize(text: String): Size {
    val style = com.isycat.dittoprint.model.TextStyle()
    val width = minOf(TEXT.width.mm, page.contentBox.width.mm)
    if (text.isEmpty()) return Size(Length(width), TEXT.height)
    // About half as wide as it is high is a letter of a text face.
    val letter = style.sizePt * 25.4 / 72 * 0.5
    val lines = text.lines().sumOf { line -> kotlin.math.ceil(line.length * letter / width).toInt().coerceAtLeast(1) }
    return Size(Length(width), Length(lines * style.sizePt * 25.4 / 72 * style.leading))
}

private fun PrintDoc.placeText(text: String, frame: Rect) {
    if (text.isBlank()) return
    val on = pageId
    var made: String? = null
    edit("Place text") { before ->
        val layer = (before.layerFor(LayerRole.COLOR) ?: before.layers.first()).id
        before.adding(on) { id ->
            made = id
            TextFrame(id, before.freeName(on, text.trim().lineSequence().first().take(24).trim()), layer, frame, text = text)
        }?.first ?: before
    }
    made?.let { selection = setOf(it) }
}

/** Puts [text] in the frame [typed] where its cursor is, in place of what is marked there. */
private fun PrintDoc.typeIn(typed: TextFrame, text: String) {
    val on = pageId
    val from = minOf(typedAt.first, typed.text.length)
    val to = typedAt.last.coerceIn(from, typed.text.length)
    keep("Type text")
    edit("Place text") { before -> before.withObject(on, typed.id) { (it as TextFrame).copy(text = it.text.replaceRange(from, to, text)) } }
    typedAt = from + text.length..from + text.length
}

/** The files the document takes pictures from that were not found. */
internal fun PrintDoc.missingPictures(): List<String> =
    document.pictureSources().filter { pictures.failed(it) && !it.contains('#') }

/** Looks in [directory] and the directories inside it for the files named by [sources], and takes the pictures from there as one undo step. */
private suspend fun PrintDoc.findPictures(sources: List<String>, directory: FilePath) {
    val found = HashMap<String, FilePath>()
    suspend fun look(where: FilePath, deep: Int) {
        val entries = attempt { context.files.entries(where) }.orEmpty()
        for (entry in entries) if (entry.kind == FileKind.FILE) found.getOrPut(entry.path.name.lowercase()) { entry.path }
        if (deep > 0) for (entry in entries) if (entry.kind == FileKind.DIRECTORY) look(entry.path, deep - 1)
    }
    look(directory, 3)
    fun name(source: String) = source.substringAfterLast('/').substringAfterLast('\\')
    val there = sources.mapNotNull { source -> found[name(source).lowercase()]?.let { source to it } }.toMap()
    if (there.isNotEmpty()) {
        edit("Find the missing pictures") { before -> before.withSources { source -> there[source]?.let(::sourceOf) ?: source } }
        there.values.forEach { pictures.reload(sourceOf(it)) }
    }
    if (there.size < sources.size) notice = ExportNotice("${there.size} of ${counted(sources.size, "missing picture")} found in ${directory.name}", failed = true)
}
