package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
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
import com.isycat.dittoprint.model.Anchor
import com.isycat.dittoprint.model.CutLines
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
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
                            event.buttons.isPrimaryPressed || event.buttons.isSecondaryPressed -> {
                                val point = doc.view.toPage(at)
                                val under = cells(doc.document).firstOrNull { it.box.contains(point) }
                                // A right press on nothing keeps what is chosen, for its menu.
                                if (under != null || event.buttons.isPrimaryPressed) doc.item = under?.item?.id
                            }
                        }
                        PointerEventType.Move -> pan?.let {
                            doc.view.pan(at - it)
                            pan = at
                        }
                        PointerEventType.Release -> pan = null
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
        val count = maxOf(1, document.sheets().size)
        val places = grid.cells(document.sheet)
        for (sheet in 0 until count) {
            val corner = sheetCorner(document, sheet)
            val paper = view.toView(Rect(corner.x, corner.y, document.sheet.width, document.sheet.height))
            drawRect(document.pages.first().paper.color(), paper.topLeft, paper.size)
            val filled = all.filter { it.sheet == sheet }
            for (layer in document.layers.asReversed()) {
                if (!layer.visible || layer.role.line) continue
                // A depth layer is a height map for the printer, not ink: it shows only while it is the one ink layer shown.
                if (layer.role == LayerRole.DEPTH && document.layers.any { it.visible && !it.role.line && it.role != LayerRole.DEPTH }) continue
                for (cell in filled) {
                    val image = cell.item.images.firstOrNull { it.layer == layer.id } ?: continue
                    val bitmap = doc.pictures.of(image.source)?.bitmap ?: continue
                    val box = view.toView(cell.box)
                    if (grid.fillGaps) drawSpread(bitmap, box, spread(grid, places, cell.index, view.scale))
                    drawImage(bitmap, IntOffset.Zero, IntSize(bitmap.width, bitmap.height), box.topLeft.round(), box.size.round(), filterQuality = FilterQuality.Medium)
                }
            }
            // A cell with nothing in it shows where the next card goes.
            for (index in filled.size until places.size) {
                val box = view.toView(places[index].movedBy(corner.x, corner.y))
                drawOutline(grid, box, view.scale, quiet, Stroke(unit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * unit, 4 * unit))))
            }
            val cut = document.layers.firstOrNull { it.role == LayerRole.CUT }
            if (cut != null && cut.visible) for (cell in filled) drawOutline(grid, view.toView(cell.box), view.scale, Ink(LayerRole.CUT.rgb).color(), roleStroke(cut))
        }
        all.firstOrNull { it.item.id == doc.item }?.let { cell ->
            val box = view.toView(cell.box)
            drawRect(accent, box.topLeft, box.size, style = Stroke(2 * unit))
        }
    }
}

private fun Offset.round() = IntOffset(x.roundToInt(), y.roundToInt())
private fun PxSize.round() = IntSize(width.roundToInt(), height.roundToInt())

/** How far a cell's picture is spread past each side, in pixels: half the gap to a neighbour, the fill margin at the grid's outside. */
private class Spread(val left: Float, val top: Float, val right: Float, val bottom: Float)

private fun spread(grid: GridLayout, places: List<Rect>, index: Int, scale: Float): Spread {
    val fit = places.size.let { count -> places.map { it.x }.distinct().size.let { columns -> columns to count / columns } }
    val column = index % fit.first
    val row = index / fit.first
    val margin = (grid.fillMargin.mm * scale).toFloat()
    val across = (grid.gap.width.mm.coerceAtLeast(0.0) * scale / 2).toFloat()
    val down = (grid.gap.height.mm.coerceAtLeast(0.0) * scale / 2).toFloat()
    return Spread(
        if (column == 0) margin else across, if (row == 0) margin else down,
        if (column == fit.first - 1) margin else across, if (row == fit.second - 1) margin else down,
    )
}

/** Draws the outermost pixels of [bitmap] outwards from [box] as far as [by] says, so a cut that is off shows no paper. */
private fun DrawScope.drawSpread(bitmap: ImageBitmap, box: PxRect, by: Spread) {
    val w = bitmap.width
    val h = bitmap.height
    fun strip(sx: Int, sy: Int, sw: Int, sh: Int, x: Float, y: Float, width: Float, height: Float) {
        if (width < 0.5f || height < 0.5f) return
        drawImage(bitmap, IntOffset(sx, sy), IntSize(sw, sh), IntOffset(x.roundToInt(), y.roundToInt()), IntSize(width.roundToInt().coerceAtLeast(1), height.roundToInt().coerceAtLeast(1)))
    }
    strip(0, 0, 1, h, box.left - by.left, box.top, by.left, box.height)
    strip(w - 1, 0, 1, h, box.right, box.top, by.right, box.height)
    strip(0, 0, w, 1, box.left, box.top - by.top, box.width, by.top)
    strip(0, h - 1, w, 1, box.left, box.bottom, box.width, by.bottom)
    strip(0, 0, 1, 1, box.left - by.left, box.top - by.top, by.left, by.top)
    strip(w - 1, 0, 1, 1, box.right, box.top - by.top, by.right, by.top)
    strip(0, h - 1, 1, 1, box.left - by.left, box.bottom, by.left, by.bottom)
    strip(w - 1, h - 1, 1, 1, box.right, box.bottom, by.right, by.bottom)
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
        PanelSpec("sheet-layers", "Layers") { SheetLayersPanel(doc) },
        PanelSpec("sheet-page", "Page") { SheetPagePanel(doc) },
        PanelSpec("grid", "Grid") { GridPanel(doc, grid) },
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

fun itemMenu(doc: PrintDoc, id: String): List<MenuEntry> = listOf(
    MenuItem("Reload from file", DittoIcons.Refresh, onClick = { doc.document.items.firstOrNull { it.id == id }?.images?.forEach { doc.pictures.reload(it.source) } }),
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
    val rows = document.layers.asReversed().map { layer ->
        val count = if (layer.role.line) document.items.size else document.imagesOn(layer.id)
        TreeItem(
            layer.id, layer.name, onRemove = null, locked = null, onLock = {}, icon = PrintIcons.Dot, color = Ink(layer.role.rgb).color(),
            detail = when {
                count == 0 -> "unused"
                layer.role.line -> if (count == 1) "1 outline" else "$count outlines"
                else -> if (count == 1) "1 image" else "$count images"
            },
            hidden = !layer.visible,
        )
    }
    Tree(
        rows, emptySet(), onChoose = {},
        onHide = { keys, hidden -> doc.edit(if (hidden) "Hide layer" else "Show layer") { before -> keys.fold(before) { held, key -> held.layer(key)?.let { held.withLayer(it.copy(visible = !hidden)) } ?: held } } },
    )
}

private val sheetLimits = Limits(1.0, 5000.0, soft = false, fills = false)
private val smallLimits = Limits(0.0, 100.0, soft = true, fills = false)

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

@Composable
private fun GridPanel(doc: PrintDoc, grid: GridLayout) {
    fun change(step: String, change: (GridLayout) -> GridLayout) = doc.edit(step) { it.copy(grid = change(it.grid ?: grid)) }
    val noun = grid.noun.lowercase()
    PropertyRows {
        PropertyRow("Preset") {
            SelectField(
                GridLayout.presets.map { Option(it.preset, it.preset, detail = "${mm(it.cell.width)} × ${mm(it.cell.height)} mm") }, grid.preset,
                { name -> GridLayout.presets.firstOrNull { it.preset == name }?.let { preset -> change("Use the ${name.lowercase()} preset") { preset } } }, "Preset", Modifier.weight(1f),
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
            PairField(
                "Pitch", "X =" to "Y =",
                part(doc, gridSetter("pitch-x", "Set pitch", grid.pitch.width.mm, sheetLimits) { it, value -> it.copy(pitch = Size(Length(value), it.pitch.height)) }),
                part(doc, gridSetter("pitch-y", "Set pitch", grid.pitch.height.mm, sheetLimits) { it, value -> it.copy(pitch = Size(it.pitch.width, Length(value))) }),
                unit = Measure.Millimetres,
            )
            PropertyRow("Gap") { ReadValue("${mm(grid.gap.width)} × ${mm(grid.gap.height)}", Modifier.weight(1f), unit = "mm") }
        } else {
            PropertyRow("Pitch") { ReadValue("${mm(grid.pitch.width)} × ${mm(grid.pitch.height)}", Modifier.weight(1f), unit = "mm") }
            PairField(
                "Gap", "X =" to "Y =",
                part(doc, gridSetter("gap-x", "Set gap", grid.gap.width.mm, smallLimits) { it, value -> it.withGap(Size(Length(value), it.gap.height)) }),
                part(doc, gridSetter("gap-y", "Set gap", grid.gap.height.mm, smallLimits) { it, value -> it.withGap(Size(it.gap.width, Length(value))) }),
                unit = Measure.Millimetres,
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
                limits = Limits(1.0, 999.0, soft = false, fills = false), decimals = 0, steppers = true, say = { "${it.toInt()} of each" },
            )
        }
        SwitchRow("Fill gaps", grid.fillGaps, { on -> change(if (on) "Fill gaps" else "Stop filling gaps") { it.copy(fillGaps = on) } })
        if (grid.fillGaps) PropertyRow("Fill margin") { LengthField(doc, "Fill margin", gridSetter("fill-margin", "Set fill margin", grid.fillMargin.mm, smallLimits) { it, value -> it.copy(fillMargin = Length(value)) }) }
        SwitchRow("Print backs", grid.printBacks, { on -> change(if (on) "Print backs" else "Stop printing backs") { it.copy(printBacks = on) } })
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
    val id = doc.item ?: return listOf(listOf(Tool("Add ${noun}s", PrintIcons.Picture, listOf("I")) { doc.addItems() }))
    return listOf(
        listOf(Tool("Reload from file", DittoIcons.Refresh) { doc.document.items.firstOrNull { it.id == id }?.images?.forEach { doc.pictures.reload(it.source) } }),
        listOf(Tool("Remove", DittoIcons.Delete, listOf("Delete")) { doc.removeItem(id) }),
    )
}

fun sheetFacts(doc: PrintDoc): List<Fact> {
    val document = doc.document
    val grid = document.grid ?: return emptyList()
    val sheets = document.sheets().size
    val chosen = document.items.firstOrNull { it.id == doc.item }
    val first = if (chosen == null) "Nothing selected" else {
        val size = chosen.size ?: grid.cell
        val pixels = chosen.images.firstOrNull()?.takeIf { it.pixelWidth > 0 }
        "${grid.noun} ${document.items.indexOf(chosen) + 1}, ${chosen.name} · ${mm(size.width)} × ${mm(size.height)} mm" +
            (pixels?.let { ", ${spaced(it.pixelWidth)} × ${spaced(it.pixelHeight)} px" } ?: "")
    }
    val dpi = chosen?.images?.firstOrNull()?.takeIf { it.pixelWidth > 0 }?.let { (it.pixelWidth / (chosen.size ?: grid.cell).width.inches).roundToInt() }
    return listOf(
        Fact(
            listOf(
                first, listOfNotNull(Paper.named(document.sheet)?.name, "${mm(document.sheet.width)} × ${mm(document.sheet.height)} mm").joinToString(" "),
                (if (sheets == 1) "1 sheet" else "$sheets sheets") + (dpi?.let { ", $it DPI" } ?: ""), "${doc.view.percent}%",
            ).joinToString(" · "),
        ),
    )
}

/** A whole number with thin spaces between its thousands. */
private fun spaced(number: Int): String = number.toString().reversed().chunked(3).joinToString("\u202F").reversed()

/** How many ink layers of a sheet have pictures: what Export writes. */
fun usedLayers(document: PrintDocument): Int = document.layers.count { !it.role.line && document.imagesOn(it.id) > 0 } + if (document.layers.any { it.role == LayerRole.CUT } && document.items.isNotEmpty()) 1 else 0
