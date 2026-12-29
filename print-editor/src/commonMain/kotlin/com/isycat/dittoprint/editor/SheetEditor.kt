package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import com.isycat.compose.ditto.PathField
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.AnchorPicker
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Fact
import com.isycat.compose.ditto.IconButton
import com.isycat.compose.ditto.IconSize
import com.isycat.compose.ditto.ItemList
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.ListItem
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.PairField
import com.isycat.compose.ditto.PanelSpec
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ReadValue
import com.isycat.compose.ditto.SegmentedChoice
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Text
import com.isycat.compose.ditto.Tool
import com.isycat.compose.ditto.Tree
import com.isycat.compose.ditto.TreeItem
import com.isycat.compose.ditto.Drop
import com.isycat.dittoprint.export.SheetPng
import com.isycat.dittoprint.model.Anchor
import com.isycat.dittoprint.model.CutLines
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Insets
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Size
import kotlinx.coroutines.launch
import toolkit.files.FilePath
import kotlin.math.roundToInt

/** The space between two sheets in the view. */
private val BETWEEN = Length(12.0)

/** Where sheet [index] of the document lies, as a page that starts at the top left of the first. */
private fun sheetCorner(document: PrintDocument, index: Int) = Point(Length.ZERO, (document.sheet.height + BETWEEN) * index.toDouble())

/** One cell of the view: on which sheet, where, and what fills it. */
class Cell(val sheet: Int, val index: Int, val box: Rect, val item: GridItem)

/** Every filled cell of the document's sheets, each where the view shows it. */
fun cells(document: PrintDocument): List<Cell> {
    val grid = document.grid ?: return emptyList()
    val places = grid.cells(document.sheet)
    return document.sheets().flatMapIndexed { sheet, items ->
        val corner = sheetCorner(document, sheet)
        items.mapIndexed { index, item -> Cell(sheet, index, places[index].movedBy(corner.x, corner.y), item) }
    }
}

/** The sheets of a grid document in their view. A press chooses the card under it. */
@Composable
fun SheetCanvas(doc: PrintDoc, room: () -> PxRect, modifier: Modifier = Modifier) {
    val accent = Ditto.colors.primary
    val quiet = Ditto.colors.outlineVariant
    val density = LocalDensity.current
    doc.view.fullSize = 96f / 25.4f * density.density
    Canvas(
        modifier.fillMaxSize().onSizeChanged { if (!doc.view.fitted) doc.view.fit(doc.document.sheet, room()) }.pointerInput(doc) {
            var pan: Offset? = null
            var measuring = false
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: continue
                    val at = change.position
                    doc.view.pointer = at
                    when (event.type) {
                        PointerEventType.Scroll -> {
                            val by = change.scrollDelta
                            when {
                                event.keyboardModifiers.isCtrlPressed -> doc.view.zoom(if (by.y < 0) 1.15f else 1 / 1.15f, at)
                                event.keyboardModifiers.isShiftPressed -> doc.view.pan(Offset(-by.y * 48, 0f))
                                else -> doc.view.pan(Offset(-by.x * 48, -by.y * 48))
                            }
                            change.consume()
                        }
                        PointerEventType.Press -> when {
                            event.buttons.isTertiaryPressed -> pan = at
                            doc.measure && event.buttons.isPrimaryPressed -> {
                                measuring = true
                                doc.view.toPage(at).let { doc.measured = it to it }
                            }
                            event.buttons.isPrimaryPressed || event.buttons.isSecondaryPressed -> {
                                val point = doc.view.toPage(at)
                                val under = cells(doc.document).firstOrNull { it.box.contains(point) }
                                // A right press on nothing keeps what is chosen, for its menu.
                                if (under != null || event.buttons.isPrimaryPressed) doc.item = under?.item?.id
                            }
                        }
                        PointerEventType.Move -> {
                            if (measuring) doc.measured?.let { doc.measured = it.first to doc.view.toPage(at) }
                            pan?.let {
                                doc.view.pan(at - it)
                                pan = at
                            }
                        }
                        PointerEventType.Release -> {
                            pan = null
                            measuring = false
                        }
                        PointerEventType.Exit -> doc.view.pointer = null
                    }
                }
            }
        },
    ) {
        val view = doc.view
        val document = doc.document
        val grid = document.grid
        if (!view.fitted || grid == null) return@Canvas
        val unit = 1.dp.toPx()
        val all = cells(document)
        for (sheet in 0 until maxOf(1, document.sheets().size)) {
            val corner = sheetCorner(document, sheet)
            drawSheet(document, sheet, { doc.pictures.of(it)?.bitmap }, view.scale, quiet, { it.visible }) { view.toView(it.movedBy(corner.x, corner.y)) }
        }
        all.firstOrNull { it.item.id == doc.item }?.let { cell ->
            val box = view.toView(cell.box)
            drawRect(accent, box.topLeft, box.size, style = Stroke(2 * unit))
            for (x in listOf(box.left, box.center.x, box.right)) for (y in listOf(box.top, box.center.y, box.bottom)) {
                if (x == box.center.x && y == box.center.y) continue
                val at = Offset(x - 4 * unit, y - 4 * unit)
                drawRoundRect(Color.White, at, PxSize(8 * unit, 8 * unit), CornerRadius(2 * unit))
                drawRoundRect(Color(0xFF7A4DF0), at, PxSize(8 * unit, 8 * unit), CornerRadius(2 * unit), style = Stroke(1.5f * unit))
            }
        }
        if (PrintPrefs.gridLines) drawGridLines(view, document.sheet)
        if (doc.measure) doc.measured?.let { (from, to) -> drawMeasure(view.toView(from), view.toView(to), accent) }
    }
}

private fun Offset.round() = IntOffset(x.roundToInt(), y.roundToInt())
private fun PxSize.round() = IntSize(width.roundToInt(), height.roundToInt())

/** How far a cell's picture is spread past each side, in pixels. */
private class Spread(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Draws sheet [sheet] of a grid document: its paper, the pictures of the layers [shown] lets through, back layer first,
 * and the cut outlines. [pictures] gives a picture by its source, or null while it is not read. [toView] gives where a box of the sheet lies. Empty cells are outlined in [empty] where it is given.
 */
fun DrawScope.drawSheet(
    document: PrintDocument, sheet: Int, pictures: (source: String) -> ImageBitmap?, scale: Float, empty: Color?, shown: (Layer) -> Boolean,
    /** False leaves the paper out, for the layers alone. */
    paper: Boolean = true,
    toView: (Rect) -> PxRect,
) {
    val grid = document.grid ?: return
    val unit = 1.dp.toPx()
    val places = grid.cells(document.sheet)
    val items = document.sheets().getOrNull(sheet).orEmpty()
    if (paper) {
        val whole = toView(Rect(Length.ZERO, Length.ZERO, document.sheet.width, document.sheet.height))
        drawRect(document.pages.first().paper.color(), whole.topLeft, whole.size)
    }
    val inks = document.layers.filter { shown(it) && !it.role.line }
    for (layer in document.layers.asReversed()) {
        if (!shown(layer) || layer.role.line) continue
        if (!SheetPng.drawn(layer, inks)) continue
        items.forEachIndexed { index, item ->
            val image = item.images.firstOrNull { it.layer == layer.id } ?: return@forEachIndexed
            val bitmap = pictures(image.source) ?: return@forEachIndexed
            val box = toView(places[index])
            // A turned picture is drawn as it lies before its half turn, so its spread is the cell's, turned.
            val by = (if (grid.fillGaps) grid.spread(document.sheet, index) else Insets.NONE).let { if (grid.turned) it.turned() else it }
            val spread = Spread((by.left.mm * scale).toFloat(), (by.top.mm * scale).toFloat(), (by.right.mm * scale).toFloat(), (by.bottom.mm * scale).toFloat())
            if (grid.turned) rotate(180f, box.center) { drawSpread(bitmap, box, spread) } else drawSpread(bitmap, box, spread)
        }
    }
    // A cell with nothing in it shows where the next card goes.
    if (empty != null) for (index in items.size until places.size) {
        drawOutline(grid, toView(places[index]), scale, empty, Stroke(unit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * unit, 4 * unit))))
    }
    val cut = document.layers.firstOrNull { it.role == LayerRole.CUT }
    if (cut != null && shown(cut)) for (index in items.indices) drawOutline(grid, toView(places[index]), scale, Ink(LayerRole.CUT.rgb).color(), roleStroke(cut))
}

/**
 * Draws [bitmap] in [box] with its outermost pixels repeated outwards as far as [by] says, so a cut that is off shows no
 * paper. Every edge is rounded to a whole pixel once, so the picture, its spread and its neighbour's spread meet with no gap.
 */
private fun DrawScope.drawSpread(bitmap: ImageBitmap, box: PxRect, by: Spread) {
    val w = bitmap.width
    val h = bitmap.height
    val xs = intArrayOf((box.left - by.left).roundToInt(), box.left.roundToInt(), box.right.roundToInt(), (box.right + by.right).roundToInt())
    val ys = intArrayOf((box.top - by.top).roundToInt(), box.top.roundToInt(), box.bottom.roundToInt(), (box.bottom + by.bottom).roundToInt())
    // Which pixels of the picture each of the three columns and rows shows: its first, all of it, its last.
    val across = listOf(0 to 1, 0 to w, w - 1 to 1)
    val down = listOf(0 to 1, 0 to h, h - 1 to 1)
    for (row in 0..2) for (column in 0..2) {
        val width = xs[column + 1] - xs[column]
        val height = ys[row + 1] - ys[row]
        if (width <= 0 || height <= 0) continue
        drawImage(
            bitmap, IntOffset(across[column].first, down[row].first), IntSize(across[column].second, down[row].second), IntOffset(xs[column], ys[row]), IntSize(width, height),
            filterQuality = if (row == 1 && column == 1) FilterQuality.Medium else FilterQuality.None,
        )
    }
}

/** The line a cell is cut out along, as the grid's marks say. */
private fun DrawScope.drawOutline(grid: GridLayout, box: PxRect, scale: Float, color: Color, stroke: Stroke) {
    when (grid.cutLines) {
        CutLines.NONE, CutLines.CROP_MARKS -> if (stroke.pathEffect != null) drawRect(color, box.topLeft, box.size, style = stroke)
        CutLines.SQUARE -> drawRect(color, box.topLeft, box.size, style = stroke)
        CutLines.ROUND -> drawRoundRect(color, box.topLeft, box.size, CornerRadius((grid.cornerRadius.mm * scale).toFloat()), style = stroke)
        CutLines.ELLIPSE -> drawOval(color, box.topLeft, box.size, style = stroke)
        CutLines.FOLD -> drawLine(color, box.topLeft, box.bottomLeft, stroke.width, pathEffect = stroke.pathEffect)
    }
}

val SHEET_PANELS_LEFT = listOf("cards", "sheet-layers")
val SHEET_PANELS_RIGHT = listOf("sheet-page", "grid", "marks")

@Composable
fun sheetPanels(doc: PrintDoc): List<PanelSpec> {
    val grid = doc.document.grid ?: GridLayout()
    return listOf(
        PanelSpec("cards", "${grid.noun}s (${doc.document.items.size})", actions = { IconButton(DittoIcons.Add, "Add ${grid.noun.lowercase()}s", { doc.addItems() }, size = IconSize.Small) }) { ItemsPanel(doc, grid) },
        layersSpec(doc, "sheet-layers") { SheetLayersPanel(doc) },
        PanelSpec("sheet-page", "Page") { SheetPagePanel(doc) },
        PanelSpec("grid", "Grid", actions = { IconButton(PrintIcons.Grid, "Grid presets", { doc.gridPresets = true }, size = IconSize.Small) }) { GridPanel(doc, grid) },
        PanelSpec("marks", "Marks") { MarksPanel(doc, grid) },
    )
}

/** Asks for a picture and adds it: as a new item, or as one more layer of the item its name says it belongs to ("Ember.white.png"). */
fun PrintDoc.addItems() = PrintHost.askPicture("Add pictures") { file -> addItem(file) }

fun PrintDoc.addItem(file: FilePath) {
    context.scope.launch {
        val shown = runCatching { pictures.read(file) }.getOrNull()
        if (shown == null) {
            context.log.warning("${file.name} is not a picture dittoPRINT can read.")
            return@launch
        }
        val folder = this@addItem.file.parent
        val source = if (!untitled && folder != null && file.startsWith(folder)) file.relativeTo(folder) else file.text
        pictures.keep(source, shown)
        val base = file.nameWithoutExtension
        // "Ember.white" is the White layer of the item "Ember".
        val named = document.layers.firstOrNull { layer -> base.substringAfterLast('.', "").equals(layer.name, ignoreCase = true) && !layer.role.line }
        val name = if (named != null) base.substringBeforeLast('.') else base
        val layer = named ?: document.layerFor(LayerRole.COLOR) ?: document.layers.first()
        val image = LayerImage(layer.id, source, shown.pixelWidth, shown.pixelHeight)
        var chosen: String? = null
        edit("Add $name") { before ->
            val has = before.items.firstOrNull { it.name == name && (named != null || it.images.none { held -> held.layer == layer.id }) }
            if (has != null) before.withItem(has.copy(images = has.images.filterNot { it.layer == layer.id } + image)).also { chosen = has.id }
            else before.addingItem { id -> GridItem(id, name, listOf(image), source) }.also { chosen = it.second.id }.first
        }
        item = chosen
    }
}

fun PrintDoc.removeItem(id: String) {
    val name = document.items.firstOrNull { it.id == id }?.name ?: return
    edit("Remove $name") { it.copy(items = it.items.filterNot { item -> item.id == id }) }
}

/**
 * Sets the picture in [file] as the back of the item [item], or of every item that has no back of its own where
 * [item] is null. A file that is no picture is refused.
 */
fun PrintDoc.setBack(file: FilePath, item: String?) {
    context.scope.launch {
        val shown = runCatching { pictures.read(file) }.getOrNull()
        if (shown == null) {
            notice = ExportNotice("${file.name} is not a picture dittoPRINT can read.", failed = true)
            return@launch
        }
        val folder = this@setBack.file.parent
        val source = if (!untitled && folder != null && file.startsWith(folder)) file.relativeTo(folder) else file.text
        pictures.keep(source, shown)
        val name = document.items.firstOrNull { it.id == item }?.name
        edit(if (name == null) "Set the back picture" else "Set the back of $name") { before ->
            if (item == null) before.copy(grid = before.grid?.copy(back = source, printBacks = true))
            else before.copy(items = before.items.map { if (it.id == item) it.copy(back = source) else it }, grid = before.grid?.copy(printBacks = true))
        }
    }
}

fun itemMenu(doc: PrintDoc, id: String): List<MenuEntry> = listOf(
    MenuItem("Reload from source", DittoIcons.Refresh, keys = "Ctrl R", onClick = { doc.reloadItems(id) }),
    MenuItem("Set its back", PrintIcons.Picture, onClick = { PrintHost.askPicture("Picture for the back") { doc.setBack(it, id) } }),
    MenuItem(
        "Use the sheet's back", enabled = doc.document.items.firstOrNull { it.id == id }?.back != null, why = "It has no back of its own.",
        onClick = { doc.edit("Use the sheet's back") { before -> before.copy(items = before.items.map { if (it.id == id) it.copy(back = null) else it }) } },
    ),
    MenuItem("Remove", DittoIcons.Delete, keys = "Delete", deletes = true, onClick = { doc.removeItem(id) }),
)

@Composable
private fun ItemsPanel(doc: PrintDoc, grid: GridLayout) {
    val items = doc.document.items
    if (items.isEmpty()) {
        Text("Add pictures with +. Each fills one ${grid.noun.lowercase()} of the sheet.", style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant, lines = 3)
        return
    }
    ItemList(
        items.map { item ->
            val cell = item.size ?: grid.cell
            ListItem(
                item.id, item.name, value = "${mm(cell.width)} × ${mm(cell.height)} mm",
                picture = {
                    val bitmap = item.images.firstOrNull()?.let { doc.pictures.of(it.source)?.bitmap }
                    Canvas(Modifier.size(16.dp).clip(RoundedCornerShape(3.dp))) {
                        if (bitmap != null) drawFitted(bitmap, PxRect(Offset.Zero, size), com.isycat.dittoprint.model.PictureFit.FILL)
                    }
                },
            )
        },
        doc.item, { doc.item = it },
        onRemove = { doc.removeItem(it) },
        onMove = { moved, drop ->
            doc.edit("Reorder ${grid.noun.lowercase()}s") { before ->
                val carried = before.items.firstOrNull { it.id == moved } ?: return@edit before
                val rest = before.items - carried
                val index = rest.indexOfFirst { it.id == drop.at }.let { if (it < 0) rest.size else it + if (drop.where == Drop.Where.Before) 0 else 1 }
                before.copy(items = rest.take(index) + carried + rest.drop(index))
            }
        },
        menu = { itemMenu(doc, it) },
    )
}

@Composable
private fun SheetLayersPanel(doc: PrintDoc) {
    val document = doc.document
    // Listed in the order they are printed: the layer at the back first.
    val rows = document.layers.flatMap { layer ->
        val on = if (layer.role.line) document.items.map { it to PrintIcons.Cut } else document.items.filter { item -> item.images.any { it.layer == layer.id } }.map { it to PrintIcons.Picture }
        val open = layer.id in doc.openLayers
        listOf(
            TreeItem(
                SheetRow(layer.id), layer.name, onRemove = null, locked = null, onLock = {}, icon = PrintIcons.Dot, color = Ink(layer.role.rgb).color(),
                detail = when {
                    on.isEmpty() -> "unused"
                    layer.role.line -> if (on.size == 1) "1 outline" else "${on.size} outlines"
                    else -> if (on.size == 1) "1 image" else "${on.size} images"
                },
                open = if (on.isEmpty()) null else open, hidden = !layer.visible,
            ),
        ) + if (!open) emptyList() else on.map { (item, icon) -> TreeItem(SheetRow(layer.id, item.id), item.name, onRemove = null, locked = null, onLock = {}, level = 1, icon = icon) }
    }
    Tree(
        rows, rows.map { it.key }.filter { it.item != null && it.item == doc.item }.toSet(), onChoose = { keys -> keys.lastOrNull()?.item?.let { doc.item = it } },
        onOpen = { key, open -> doc.openLayers = if (open) doc.openLayers + key.layer else doc.openLayers - key.layer },
        onHide = { keys, hidden -> doc.edit(if (hidden) "Hide layer" else "Show layer") { before -> keys.fold(before) { held, key -> held.layer(key.layer)?.let { held.withLayer(it.copy(visible = !hidden)) } ?: held } } },
    )
}

/** A row of a sheet's Layers panel: a layer, or the image an item has on it. */
private data class SheetRow(val layer: String, val item: String? = null)

private val sheetLimits = Limits(1.0, 5000.0, soft = false, fills = false)
private val gapLimits = Limits(0.0, 100.0, soft = true, fills = false)

@Composable
private fun SheetPagePanel(doc: PrintDoc) {
    val page = doc.document.pages.first()
    fun sized(size: Size) = { document: PrintDocument -> document.copy(pages = document.pages.map { it.copy(size = size) }) }
    PropertyRows {
        PropertyRow("Size") {
            SelectField(
                Paper.standard.map { Option(it.name, it.name, detail = "${mm(it.size.width)} × ${mm(it.size.height)} mm") } + Option("Custom", "Custom"), Paper.named(page.size)?.name ?: "Custom",
                { name -> Paper.standard.firstOrNull { it.name == name }?.let { paper -> doc.edit("Set sheet size", sized(if (page.size.landscape) paper.size.turned() else paper.size)) } },
                "Size", Modifier.weight(1f),
            )
        }
        PropertyRow("Orientation") {
            SegmentedChoice(
                listOf(Choice(false, "Portrait", PrintIcons.Portrait), Choice(true, "Landscape", PrintIcons.Landscape)), page.size.landscape,
                { landscape -> if (landscape != page.size.landscape) doc.edit(if (landscape) "Turn sheet to landscape" else "Turn sheet to portrait", sized(page.size.turned())) },
                Modifier.weight(1f), fill = true,
            )
        }
        PairField(
            "Dimensions", "W" to "H",
            part(doc, Setter("sheet/width", "Set sheet width", page.size.width.mm, sheetLimits) { it, value -> sized(Size(Length(value), it.sheet.height))(it) }),
            part(doc, Setter("sheet/height", "Set sheet height", page.size.height.mm, sheetLimits) { it, value -> sized(Size(it.sheet.width, Length(value)))(it) }),
            unit = Measure.Millimetres,
        )
    }
}

private fun gridSetter(key: String, step: String, value: Double, limits: Limits, set: (GridLayout, Double) -> GridLayout) =
    Setter("grid/$key", step, value, limits) { document, typed -> document.grid?.let { document.copy(grid = set(it, typed)) } ?: document }

/** The grid presets to choose from, and [grid] itself where it is none of them: a grid made from chosen objects. */
fun gridPresets(grid: GridLayout): List<Option<String>> =
    allGridPresets(PrintPrefs.presets).map { it.grid }.let { all -> listOfNotNull(grid.takeIf { own -> all.none { it.preset == own.preset } }) + all }
        .map { Option(it.preset, it.preset, detail = "${mm(it.cell.width)} × ${mm(it.cell.height)} mm") }

@Composable
private fun GridPanel(doc: PrintDoc, grid: GridLayout) {
    fun change(step: String, change: (GridLayout) -> GridLayout) = doc.edit(step) { it.copy(grid = change(it.grid ?: grid)) }
    val noun = grid.noun.lowercase()
    PropertyRows {
        PropertyRow("Preset") {
            SelectField(
                gridPresets(grid), grid.preset,
                { name -> allGridPresets(PrintPrefs.presets).map { it.grid }.firstOrNull { it.preset == name }?.let { preset -> change("Use the ${name.lowercase()} preset") { preset } } }, "Preset", Modifier.weight(1f),
            )
        }
        val shape = if (grid.cell.width.mm > 0) grid.cell.height.mm / grid.cell.width.mm else 1.0
        val linked = doc.sizeLinked
        PairField(
            "${grid.noun} size", "W" to "H",
            part(doc, gridSetter("cell-width", "Set $noun width", grid.cell.width.mm, sheetLimits) { it, value -> it.withCell(Size(Length(value), if (linked) Length(value * shape) else it.cell.height)) }),
            part(doc, gridSetter("cell-height", "Set $noun height", grid.cell.height.mm, sheetLimits) { it, value -> it.withCell(Size(if (linked && shape > 0) Length(value / shape) else it.cell.width, Length(value))) }),
            unit = Measure.Millimetres, linked = linked, onLinked = { doc.sizeLinked = it },
        )
        PropertyRow("Set by") {
            SegmentedChoice(listOf(Choice(true, "Pitch"), Choice(false, "Gap")), grid.setByPitch, { byPitch -> change(if (byPitch) "Set the grid by pitch" else "Set the grid by gap") { it.copy(setByPitch = byPitch) } }, Modifier.weight(1f), fill = true)
        }
        if (grid.setByPitch) {
            AxisPair(
                doc, "Pitch",
                gridSetter("pitch-x", "Set pitch", grid.pitch.width.mm, sheetLimits) { it, value -> it.copy(pitch = Size(Length(value), it.pitch.height)) },
                gridSetter("pitch-y", "Set pitch", grid.pitch.height.mm, sheetLimits) { it, value -> it.copy(pitch = Size(it.pitch.width, Length(value))) },
            )
            PropertyRow("Gap") { ReadValue("${mm(grid.gap.width)} × ${mm(grid.gap.height)}", Modifier.weight(1f), unit = "mm") }
        } else {
            PropertyRow("Pitch") { ReadValue("${mm(grid.pitch.width)} × ${mm(grid.pitch.height)}", Modifier.weight(1f), unit = "mm") }
            AxisPair(
                doc, "Gap",
                gridSetter("gap-x", "Set gap", grid.gap.width.mm, gapLimits) { it, value -> it.withGap(Size(Length(value), it.gap.height)) },
                gridSetter("gap-y", "Set gap", grid.gap.height.mm, gapLimits) { it, value -> it.withGap(Size(it.gap.width, Length(value))) },
            )
        }
        val fit = grid.fits(doc.document.sheet)
        PropertyRow("Fits") { ReadValue(if (fit.perSheet == 0) "None: the $noun is larger than the sheet" else "${fit.columns} × ${fit.rows}, ${fit.perSheet} per sheet", Modifier.weight(1f)) }
        PropertyRow("Position") {
            AnchorPicker(com.isycat.compose.ditto.Anchor.entries[grid.position.ordinal], { at -> change("Set grid position") { it.copy(position = Anchor.entries[at.ordinal]) } }, "Position", said = grid.position.label)
        }
        PropertyRow("Copies") {
            NumberField(
                grid.copies.toDouble(), { value -> change("Set copies") { it.copy(copies = value.toInt().coerceIn(1, 999)) } }, "Copies", Modifier.weight(1f),
                limits = Limits(1.0, 999.0, soft = false, fills = false), decimals = 0, steppers = true, unit = com.isycat.compose.ditto.Measure("of each", com.isycat.compose.ditto.Kind.Other),
            )
        }
        SwitchRow("Fill gaps", grid.fillGaps, { on -> change(if (on) "Fill gaps" else "Stop filling gaps") { it.copy(fillGaps = on) } })
        if (grid.fillGaps) PropertyRow("Fill margin") { LengthField(doc, "Fill margin", gridSetter("fill-margin", "Set fill margin", grid.fillMargin.mm, smallLimits) { it, value -> it.copy(fillMargin = Length(value)) }) }
        SwitchRow("Print backs", grid.printBacks, { on -> change(if (on) "Print backs" else "Stop printing backs") { it.copy(printBacks = on) } })
        if (grid.printBacks) PropertyRow("Back") {
            PathField(
                grid.back, { typed -> if (typed.isBlank()) change("Remove the back picture") { it.copy(back = "") } else doc.setBack(doc.pictures.path(typed.trim()), null) },
                onBrowse = { PrintHost.askPicture("Picture for every back") { doc.setBack(it, null) } },
                "Back", Modifier.weight(1f), icon = PrintIcons.Picture, placeholder = "A picture for every back",
            )
        }
    }
}

@Composable
private fun MarksPanel(doc: PrintDoc, grid: GridLayout) {
    fun change(step: String, change: (GridLayout) -> GridLayout) = doc.edit(step) { it.copy(grid = change(it.grid ?: grid)) }
    PropertyRows {
        PropertyRow("Cut lines") {
            SelectField(CutLines.entries.map { Option(it, it.label) }, grid.cutLines, { lines -> change("Set cut lines") { it.copy(cutLines = lines) } }, "Cut lines", Modifier.weight(1f))
        }
        if (grid.cutLines == CutLines.ROUND) PropertyRow("Corner radius") {
            LengthField(doc, "Corner radius", gridSetter("corner-radius", "Set corner radius", grid.cornerRadius.mm, smallLimits) { it, value -> it.copy(cornerRadius = Length(value)) })
        }
        SwitchRow("Crop marks", grid.cropMarks, { on -> change(if (on) "Add crop marks" else "Remove crop marks") { it.copy(cropMarks = on) } })
    }
}

/** The action bar of a sheet: adding while nothing is chosen, else what can be done with the chosen item. */
fun sheetTools(doc: PrintDoc): List<List<Tool>> {
    val noun = (doc.document.grid?.noun ?: "Card").lowercase()
    val id = doc.item ?: return listOf(
        listOf(
            Tool("Add ${noun}s", PrintIcons.AddPicture, listOf("I")) { doc.addItems() },
            Tool("Paste", DittoIcons.ContentPaste, listOf("Ctrl", "V"), enabled = PrintHost.clip != null, why = "A page in a browser cannot read copied files.") { doc.paste() },
        ),
        listOf(Tool("Reload all", DittoIcons.Refresh, listOf("Ctrl", "R"), enabled = doc.document.items.isNotEmpty(), why = "The sheet has no ${noun}s.") { doc.reloadItems(null) }),
        listOf(Tool("Measure", DittoIcons.Straighten, listOf("M"), on = doc.measure) { doc.measure = !doc.measure }),
    )
    val layers = doc.document.layers.filterNot { it.role.line }.map { layer ->
        Tool("Add image as ${layer.name} layer", PrintIcons.Layers) { PrintHost.askPicture("Add image as ${layer.name} layer") { file -> doc.addLayerImage(id, layer.id, file) } }
    }
    return listOf(
        listOf(
            Tool("Reload from source", DittoIcons.Refresh, listOf("Ctrl", "R")) { doc.reloadItems(id) },
            Tool("Add image as layer", PrintIcons.Layers, family = layers, onPick = layers.first().onPick),
        ),
    )
}

/** Reads the pictures of the item [id] again from their files, or those of every item. */
fun PrintDoc.reloadItems(id: String?) {
    document.items.filter { id == null || it.id == id }.forEach { item -> item.images.forEach { pictures.reload(it.source) } }
}

/** Sets the picture in [file] as the image of the item [id] on [layer], in place of the one it had there. */
fun PrintDoc.addLayerImage(id: String, layer: String, file: FilePath) {
    context.scope.launch {
        val shown = runCatching { pictures.read(file) }.getOrNull()
        if (shown == null) {
            context.log.warning("${file.name} is not a picture dittoPRINT can read.")
            return@launch
        }
        val folder = this@addLayerImage.file.parent
        val source = if (!untitled && folder != null && file.startsWith(folder)) file.relativeTo(folder) else file.text
        pictures.keep(source, shown)
        val image = LayerImage(layer, source, shown.pixelWidth, shown.pixelHeight)
        edit("Add image as layer") { before ->
            val has = before.items.firstOrNull { it.id == id } ?: return@edit before
            before.withItem(has.copy(images = has.images.filterNot { it.layer == layer } + image))
        }
    }
}

fun sheetFacts(doc: PrintDoc): List<Fact> {
    val document = doc.document
    val grid = document.grid ?: return emptyList()
    val sheets = document.sheets().size
    val chosen = document.items.firstOrNull { it.id == doc.item }
    val first = if (doc.measure) doc.measured?.let { "Measured " + com.isycat.dittoprint.model.measured(it.first, it.second) } ?: "Drag to measure" else if (chosen == null) "Nothing selected" else {
        val size = chosen.size ?: grid.cell
        val pixels = chosen.images.firstOrNull()?.takeIf { it.pixelWidth > 0 }
        "${grid.noun} ${document.items.indexOf(chosen) + 1}, ${chosen.name} · ${mm(size.width)} × ${mm(size.height)} mm" +
            (pixels?.let { ", ${spaced(it.pixelWidth)} × ${spaced(it.pixelHeight)} px" } ?: "")
    }
    val dpi = chosen?.images?.firstOrNull()?.takeIf { it.pixelWidth > 0 }?.let { (it.pixelWidth / (chosen.size ?: grid.cell).width.inches).roundToInt() }
    return facts(
        false, first, listOfNotNull(Paper.named(document.sheet)?.name, "${mm(document.sheet.width)} × ${mm(document.sheet.height)} mm").joinToString(" "),
        (if (sheets == 1) "1 sheet" else "$sheets sheets") + (dpi?.let { ", $it DPI" } ?: ""), "${doc.view.percent}%",
    )
}

/** How many ink layers of a sheet have pictures: what Export writes. */
fun usedLayers(document: PrintDocument): Int = document.layers.count { !it.role.line && document.imagesOn(it.id) > 0 }
