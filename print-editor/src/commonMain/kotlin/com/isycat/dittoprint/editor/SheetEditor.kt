package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.EmptyState
import com.isycat.compose.ditto.Popover
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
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
import com.isycat.dittoprint.model.frontOf
import com.isycat.dittoprint.model.Anchor
import com.isycat.dittoprint.model.CutLines
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.LayerSettings
import com.isycat.dittoprint.model.PlacedImage
import com.isycat.dittoprint.model.PlacedItem
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Size
import kotlinx.coroutines.launch
import toolkit.files.FilePath
import com.isycat.editormodule.ui.DocumentTabs
import com.isycat.editormodule.ui.LocalDocumentTabs
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.rememberTextMeasurer
import com.isycat.dittoprint.model.Frames
import com.isycat.dittoprint.model.Grip
import com.isycat.dittoprint.model.draggedCardSize
import com.isycat.dittoprint.model.CellPlace
import com.isycat.dittoprint.model.movingItems
import com.isycat.dittoprint.model.putting
import com.isycat.dittoprint.model.movingObjects
import com.isycat.dittoprint.model.sheetPage
import com.isycat.dittoprint.model.sizingItems

/** The space between two sheets in the view. */
private val BETWEEN = Length(12.0)

/** Where sheet [index] of the document lies, as a page that starts at the top left of the first. */
internal fun sheetCorner(document: PrintDocument, index: Int) = Point(Length.ZERO, (document.sheet.height + BETWEEN) * index.toDouble())

/** One cell of the view: on which sheet, where, and what fills it. */
class Cell(val sheet: Int, val index: Int, val box: Rect, val item: GridItem)

/** Every filled cell of the document's sheets, each where the view shows it. */
fun cells(document: PrintDocument): List<Cell> {
    return document.sheets().indices.flatMap { sheet ->
        val corner = sheetCorner(document, sheet)
        document.placed(sheet).map { placed -> Cell(sheet, placed.cell, placed.box.movedBy(corner.x, corner.y), placed.item) }
    }
}

/** The filled cells of the side of the sheets that the view shows. On the back each holds the item whose back lies there. */
internal fun shownCells(doc: PrintDoc): List<Cell> {
    val back = doc.shownBack ?: return cells(doc.document)
    return cells(back).mapNotNull { cell -> doc.document.frontOf(cell.item)?.let { Cell(cell.sheet, cell.index, cell.box, it) } }
}

/** One cell of the view, filled or not. [cell] is its number through all sheets. */
internal class Slot(val sheet: Int, val cell: Int, val box: Rect, val item: GridItem?)

/** Every cell of the document's sheets, filled or not, each where the view shows it. */
internal fun slots(document: PrintDocument): List<Slot> {
    val places = document.grid?.cells(document.sheet) ?: return emptyList()
    val sheets = document.sheets()
    return (0 until maxOf(1, sheets.size)).flatMap { sheet ->
        val corner = sheetCorner(document, sheet)
        places.mapIndexed { index, box -> Slot(sheet, sheet * places.size + index, box.movedBy(corner.x, corner.y), sheets.getOrNull(sheet)?.getOrNull(index)) }
    }
}

/** The sheet at [point] of the view, or the one nearest to it. */
internal fun sheetAt(document: PrintDocument, point: Point): Int =
    ((point.y.mm + BETWEEN.mm / 2) / (document.sheet.height + BETWEEN).mm).let { kotlin.math.floor(it).toInt() }.coerceIn(0, document.pages.lastIndex)

/** The handles of the chosen cards: all eight on one card, the corners on several. */
private fun cardGrips(doc: PrintDoc): List<Grip> = if (doc.items.size == 1) Grip.entries else Grip.entries.filter { it.x != 0 && it.y != 0 }

private fun chosenCells(doc: PrintDoc): List<Cell> = doc.items.let { chosen -> if (chosen.isEmpty()) emptyList() else shownCells(doc).filter { it.item.id in chosen } }

/** The presses and drags on the cards of a sheet. */
private class CardHand(private val doc: PrintDoc, private val shown: Shown) {
    private sealed interface Held {
        class Card(val from: Offset, val cell: Cell, val several: Boolean, var lifted: Boolean = false) : Held
        class Size(val cell: Cell, val grip: Grip) : Held
        class Band(val from: Offset, val kept: Set<String>) : Held
    }

    private var held: Held? = null
    private val drag get() = doc.cardDrag
    val busy: Boolean get() = held != null

    /** The tabs of the window, which the cards can be carried over; null where there are none. */
    var tabs: DocumentTabs? = null
    private var copied: List<CopiedItem> = emptyList()

    fun gripAt(at: Offset, slack: Float): Pair<Cell, Grip>? {
        if (doc.items.isEmpty() || doc.shownBack != null) return null
        val grips = cardGrips(doc)
        return chosenCells(doc).firstNotNullOfOrNull { cell ->
            grips.firstOrNull { (doc.view.toView(Frames.place(cell.box, 0.0, it)) - at).getDistance() <= slack * 2 }?.let { cell to it }
        }
    }

    fun cellAt(at: Offset): Cell? = doc.view.toPage(at).let { point -> shownCells(doc).firstOrNull { it.box.contains(point) } }

    fun press(at: Offset, ctrl: Boolean, shift: Boolean, twice: Boolean, slack: Float) {
        val grip = gripAt(at, slack)
        val under = cellAt(at)
        val before = doc.items
        when {
            grip != null -> held = Held.Size(grip.first, grip.second)
            under == null -> {
                if (!ctrl && !shift) {
                    doc.items = emptySet()
                    doc.selection = emptySet()
                }
                held = Held.Band(at, doc.items)
            }
            twice && !ctrl && !shift && doc.cardFile(under.item.id) != null -> return doc.editCard(under.item.id)
            else -> {
                val id = under.item.id
                doc.items = if (ctrl && id in before) before - id else if (ctrl || shift) before + id else if (id in before) before else setOf(id)
                // A back lies where its front does, so only the front is dragged.
                if (id !in doc.items || doc.shownBack != null) return
                held = Held.Card(at, under, several = !ctrl && !shift && before.size > 1 && id in before)
            }
        }
        doc.dragging = {
            doc.back()
            (held as? Held.Band)?.let { doc.items = it.kept }
            end()
        }
    }

    fun drag(at: Offset, free: Boolean, slack: Float, lift: Float) {
        val view = doc.view
        when (val now = held) {
            is Held.Card -> {
                val by = at - now.from
                if (!now.lifted && by.getDistance() < lift) return
                if (!now.lifted) copied = doc.copied(doc.items)
                now.lifted = true
                drag.lifted = true
                if (elsewhere(at)) return
                val over = target(at)
                if (over?.cell == drag.over?.cell && drag.others != null) return
                drag.over = over
                drag.shows(doc.document, doc.items, over?.let { doc.document.movingItems(doc.items, it.cell) })
            }
            is Held.Size -> {
                val grid = doc.document.grid ?: return
                val most = Size(maxOf(grid.pitch.width, grid.cell.width, now.cell.box.width), maxOf(grid.pitch.height, grid.cell.height, now.cell.box.height))
                val size = draggedCardSize(now.cell.box, now.grip, view.toPage(at), grid.cell, most, view.length(slack * 1.5f), free)
                val ids = doc.items
                drag.sized = now.cell
                doc.live { it.sizingItems(ids, size) }
            }
            is Held.Band -> {
                val band = PxRect(minOf(now.from.x, at.x), minOf(now.from.y, at.y), maxOf(now.from.x, at.x), maxOf(now.from.y, at.y))
                shown.band = band
                shown.touches = at.x < now.from.x
                val from = view.toPage(band.topLeft)
                val to = view.toPage(band.bottomRight)
                val box = Rect(from.x, from.y, to.x - from.x, to.y - from.y)
                val cards = shownCells(doc).filter { taken(it.box, box, shown.touches) }.map { it.item.id }.toSet()
                // Where the box holds no card, it chooses the objects of the sheet it is on.
                if (cards.isNotEmpty() || now.kept.isNotEmpty()) doc.items = now.kept + cards
                else if (doc.shownBack == null) {
                    doc.items = emptySet()
                    val corner = sheetCorner(doc.document, doc.sheetIndex)
                    val open = doc.document.layers.filter { it.visible && !it.locked }.map { it.id }.toSet()
                    doc.selection = doc.page.objects.filter { it.visible && it.layer in open && taken(Frames.bounds(it.frame, it.rotation).movedBy(corner.x, corner.y), box, shown.touches) }.map { it.id }.toSet()
                }
            }
            null -> {}
        }
    }

    /** Whether the carried cards are over another document of the window or its tab at [at], which then shows what letting them go does. */
    private fun elsewhere(at: Offset): Boolean {
        val tabs = tabs ?: return false
        val place = at + doc.carrying.origin
        val tab = tabs.over(place) { (it as? PrintDoc)?.takesCards(copied) == true } as? PrintDoc
        val front = (doc.context.documentInFront as? PrintDoc)?.takeIf { it !== doc }
        val to = tab ?: front
        if (to == null) {
            drag.staysHere()
            return false
        }
        if (tab == null) for (file in copied.mapNotNull { it.picture }) if (to.carrying.picture(file) == null) doc.pictures.of(doc.sourceOf(file))?.let { to.carrying.keep(file, it) }
        val lands = if (tab != null) tab.landCardsOnTab(copied) else if (to.takesCards(copied)) to.landCards(copied, place) else Landing.refused()
        drag.copies(doc.items, CardCopy(to, lands, front))
        // Only the document in front has its keys, so Escape comes there.
        front?.dragging = { doc.cancelDrag() }
        front?.carrying?.shows(lands.takeIf { tab == null })
        return true
    }

    /** The cell the carried cards go to at [at]: the nearest one of the sheet under the pointer, or null beside the sheets. */
    private fun target(at: Offset): Slot? {
        val document = doc.document
        val point = doc.view.toPage(at)
        val sheet = sheetAt(document, point)
        val corner = sheetCorner(document, sheet)
        if (!Rect(corner.x, corner.y, document.sheet.width, document.sheet.height).contains(point)) return null
        return slots(document).filter { it.sheet == sheet }.minByOrNull { kotlin.math.hypot((it.box.centre.x - point.x).mm, (it.box.centre.y - point.y).mm) }
    }

    fun release() {
        val noun = (doc.document.grid?.noun ?: "Card").lowercase()
        val ids = doc.items
        when (val now = held) {
            is Held.Card -> {
                val over = drag.over
                val copy = drag.copy
                if (copy != null) copy.to.context.scope.launch { copy.lands.drop() }
                else if (now.lifted && over != null) doc.edit(if (ids.size == 1) "Move ${now.cell.item.name}" else "Move ${ids.size} ${noun}s") { it.movingItems(ids, over.cell) }
                // A press on one of several chosen cards that moved none chooses that one.
                else if (!now.lifted && now.several) doc.item = now.cell.item.id
            }
            is Held.Size -> doc.keep(if (ids.size == 1) "Resize ${now.cell.item.name}" else "Resize ${ids.size} ${noun}s")
            else -> {}
        }
        end()
    }

    private fun end() {
        held = null
        doc.dragging = null
        copied = emptyList()
        tabs?.left()
        if (drag.copy != null) doc.view.pointer = null
        drag.end()
        shown.clear()
    }
}

/** What the pointer over [at] would do on a sheet, as its shape says it. */
private fun cursorOnSheet(doc: PrintDoc, cards: CardHand, hand: PageHand, at: Offset, slack: Float): Cursor = when {
    doc.measure -> Cursor.CROSS
    doc.shownBack == null && hand.wants(at, slack) -> cursorAt(doc, at, slack)
    else -> cards.gripAt(at, slack)?.let { sizing(it.second, 0.0) } ?: if (cards.cellAt(at) != null && doc.shownBack == null) Cursor.MOVE else Cursor.ARROW
}

/**
 * The sheets of a grid document in their view. A press chooses the card or the object under it. A drag moves chosen cards
 * to another cell, sizes them by a handle, or draws the box that chooses. Tools draw on the sheet under the pointer.
 */
@Composable
fun SheetCanvas(doc: PrintDoc, modifier: Modifier = Modifier) {
    val accent = Ditto.colors.primary
    val quiet = Ditto.colors.outlineVariant
    val label = Ditto.type.caption.copy(color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    val density = LocalDensity.current
    val shown = remember(doc) { Shown() }
    val drag = doc.cardDrag
    val hand = remember(doc) { PageHand(doc, shown) }
    val cards = remember(doc) { CardHand(doc, shown) }
    cards.tabs = LocalDocumentTabs.current
    var cursor by remember(doc) { mutableStateOf(Cursor.ARROW) }
    doc.view.fullSize = 96f / 25.4f * density.density
    Box(modifier.fillMaxSize().inWindow(doc.view)) {
        Canvas(
            Modifier.fillMaxSize().takesKeyboard().pointerHoverIcon(pointerIcon(if (drag.lifted) Cursor.MOVE else cursor)).pointerInput(doc) {
                var measuring = false
                var lastPress = 0L
                var lastAt = Offset.Unspecified
                val slack = 4.dp.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: continue
                        if (change.type == PointerType.Touch) continue
                        val at = change.position
                        doc.view.pointer = at
                        shown.pointer = at
                        when (event.type) {
                            PointerEventType.Scroll -> {
                                doc.view.wheel(event, at, 48.dp.toPx())
                                change.consume()
                            }
                            PointerEventType.Press -> {
                                val twice = change.uptimeMillis - lastPress < 400 && (at - lastAt).getDistance() < 6.dp.toPx()
                                lastPress = change.uptimeMillis
                                lastAt = at
                                fun toSheet() {
                                    if (!hand.busy && !cards.busy) doc.workOnSheetAt(at, slack)
                                }
                                when {
                                    event.buttons.isTertiaryPressed -> hand.pan(at)
                                    event.buttons.isSecondaryPressed -> if (!hand.busy && !cards.busy) {
                                        toSheet()
                                        if (doc.shownBack == null) rightPressed(doc, at, slack) else doc.menuOn = MenuOn.GROUND
                                        if (doc.menuOn == MenuOn.GROUND) cards.cellAt(at)?.let { cell ->
                                            if (cell.item.id !in doc.items) doc.item = cell.item.id
                                            doc.menuOn = MenuOn.CARD
                                        }
                                    }
                                    doc.measure -> {
                                        measuring = true
                                        doc.view.toPage(at).let { doc.measured = it to it }
                                    }
                                    event.buttons.isPrimaryPressed -> {
                                        toSheet()
                                        if (doc.shownBack == null && hand.wants(at, slack)) {
                                            doc.items = emptySet()
                                            hand.press(event, at, twice, slack)
                                        } else {
                                            if (doc.editing != null) doc.endTyping()
                                            cards.press(at, event.keyboardModifiers.isCtrlPressed, event.keyboardModifiers.isShiftPressed, twice, slack)
                                        }
                                    }
                                }
                                if (hand.busy || cards.busy) change.consume()
                            }
                            PointerEventType.Move -> when {
                                measuring -> doc.measured?.let { doc.measured = it.first to doc.view.toPage(at) }
                                hand.busy -> hand.drag(event, at, slack, LIFT.toPx())
                                cards.busy -> cards.drag(at, event.keyboardModifiers.isShiftPressed, slack, LIFT.toPx())
                                else -> cursor = cursorOnSheet(doc, cards, hand, at, slack)
                            }
                            PointerEventType.Release -> if (!event.buttons.isPrimaryPressed && !event.buttons.isTertiaryPressed) {
                                measuring = false
                                if (hand.busy) hand.release()
                                if (cards.busy) cards.release()
                                cursor = cursorOnSheet(doc, cards, hand, at, slack)
                            }
                            PointerEventType.Exit -> {
                                // Cards are carried on past the view.
                                if (!drag.lifted) doc.view.pointer = null
                                shown.pointer = null
                            }
                        }
                    }
                }
            }.pointerInput(doc) { touches(doc.view, SheetTouch(doc, hand, cards, FINGER.toPx())) },
        ) {
            val view = doc.view
            // With cards in the air the others stand where they will.
            val landing = doc.carrying.settling ?: doc.carrying.landing
            val made = landing?.sheet
            val document = made ?: drag.others ?: doc.shownBack ?: doc.document
            val arriving = landing?.made?.toSet() ?: if (drag.copy == null) drag.ids else emptySet()
            val grid = document.grid
            if (!view.fitted || grid == null) return@Canvas
            val unit = 1.dp.toPx()
            // The sheet that is worked on is drawn last, so that an object dragged off it stays in sight.
            val worked = doc.sheetIndex
            // A sheet whose only cards are carried away stays in sight.
            val sheets = maxOf(1, document.sheets().size, if (made == null && drag.others != null) maxOf(doc.document.sheets().size, drag.moved?.sheets()?.size ?: 0) else 0)
            for (sheet in (0 until sheets).sortedBy { it == worked }) {
                val corner = sheetCorner(document, sheet)
                drawSheet(document, sheet, doc.pictures::shown, view.scale, quiet, { it.visible }, arriving = arriving, objects = sheetObjects(document, sheet, view.toView(corner), view.scale, art, doc.editing)) { view.toView(it.movedBy(corner.x, corner.y)) }
            }
            if (PrintPrefs.gridLines) drawGridLines(view, document.sheet)
            val chosen = if (made == null) chosenCells(doc) else emptyList()
            if (drag.others == null) for (cell in chosen) {
                val box = view.toView(cell.box)
                drawRect(accent, box.topLeft, box.size, style = Stroke(2 * unit))
            }
            if (drag.others == null) {
                val grips = if (doc.shownBack == null) cardGrips(doc) else emptyList()
                for (cell in chosen) for (grip in grips) {
                    val at = view.toView(Frames.place(cell.box, 0.0, grip)) - Offset(4 * unit, 4 * unit)
                    drawRoundRect(Color.White, at, PxSize(8 * unit, 8 * unit), CornerRadius(2 * unit))
                    drawRoundRect(Color(0xFF7A4DF0), at, PxSize(8 * unit, 8 * unit), CornerRadius(2 * unit), style = Stroke(1.5f * unit))
                }
                drag.sized?.let { sized -> chosen.firstOrNull { it.sheet == sized.sheet && it.index == sized.index }?.let { drawSize(it.box.size, view.toView(it.box), art.measurer, label) } }
            } else for (box in drag.lands) drawFrame(view.toView(box), 8.dp)
            drawHand(doc, shown, art, accent, label)
            drawLanding(doc, accent)
            if (doc.measure) doc.measured?.let { (from, to) -> drawMeasure(view.toView(from), view.toView(to), accent) }
        }
        TypedText(doc, art)
    }
}

/** Works on the objects of the sheet at [at] of the view. A handle of what is chosen may reach past its sheet. */
private fun PrintDoc.workOnSheetAt(at: Offset, slack: Float) {
    if (drawing.isNotEmpty() || selection.isNotEmpty() && cursorAt(this, at, slack).handle) return
    val under = document.pages[sheetAt(document, view.toPage(at))].id
    if (under == pageId) return
    if (editing != null) endTyping()
    pageId = under
}

/** Fingers on the cards of the sheets and on the objects drawn over them. */
private class SheetTouch(doc: PrintDoc, hand: PageHand, private val cards: CardHand, slack: Float) : ObjectTouch(doc, hand, slack) {
    private fun onObject(at: Offset) = doc.shownBack == null && hand.wants(at, slack)
    override fun atOnce(at: Offset): Boolean {
        doc.workOnSheetAt(at, slack)
        return doc.shownBack == null && super.atOnce(at) || cards.gripAt(at, slack / 2) != null
    }

    override fun lifts(at: Offset) = onObject(at) || doc.shownBack == null && cards.cellAt(at) != null

    override fun press(event: PointerEvent, at: Offset, twice: Boolean) {
        if (onObject(at)) {
            doc.items = emptySet()
            return hand.press(event, at, twice, slack)
        }
        if (doc.editing != null) doc.endTyping()
        cards.press(at, ctrl = false, shift = false, twice, slack / 2)
    }

    override fun lifted(event: PointerEvent, at: Offset) {
        if (!cards.busy) return super.lifted(event, at)
        doc.menuOn = MenuOn.CARD
        doc.cardDrag.finger = true
        drag(event, at)
    }

    override fun drag(event: PointerEvent, at: Offset) {
        doc.view.pointer = at
        if (cards.busy) cards.drag(at, free = false, slack / 2, lift = 0f) else super.drag(event, at)
    }

    override fun release() {
        doc.view.pointer = null
        if (cards.busy) cards.release() else super.release()
    }

    override fun cancel() {
        doc.view.pointer = null
        super.cancel()
    }
}

/** Keeps a move of the chosen objects as one step, on the sheet their middle is now on. */
internal fun PrintDoc.keepMove(name: String) {
    val ids = selection
    val box = Rect.around(selected.map { Frames.bounds(it.frame, it.rotation) })
    val from = sheetIndex
    val corner = sheetCorner(document, from)
    val to = if (document.kind != com.isycat.dittoprint.model.DocumentKind.SHEET || box == null) from else sheetAt(document, Point(box.centre.x + corner.x, box.centre.y + corner.y))
    if (to == from) return keep(name)
    val down = corner.y - sheetCorner(document, to).y
    finish(name) { it.movingObjects(ids, from, to, down) }
    pageId = document.pages[to].id
    selection = ids
}

/** Draws the objects of sheet [sheet] on one layer at a time, for [drawSheet]. The sheet's top left corner is at [origin]. */
internal fun DrawScope.sheetObjects(document: PrintDocument, sheet: Int, origin: Offset, scale: Float, art: PageArt, typed: String? = null): (Layer) -> Unit {
    val page = document.sheetPage(sheet)
    return { layer -> if (page.objects.any { it.layer == layer.id }) drawObjects(document, page, origin, scale, art, typed) { it.id == layer.id } }
}

private fun Offset.round() = IntOffset(x.roundToInt(), y.roundToInt())
private fun PxSize.round() = IntSize(width.roundToInt(), height.roundToInt())

/** How far towards black the paper goes while white is the only ink drawn: it cannot be seen on light paper. */
private const val WHITE_ONLY_DIMMING = 0.85f

/** How far a cell's picture is spread past each side, in pixels. */
private class Spread(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Draws sheet [sheet] of a grid document: its paper, the pictures of the layers [shown] lets through, back layer first,
 * and the cut outlines. [pictures] gives a picture as it prints, or null while it is not read. [toView] gives where a box of the sheet lies. Empty cells are outlined in [empty] where it is given.
 */
fun DrawScope.drawSheet(
    document: PrintDocument, sheet: Int, pictures: (PlacedItem, PlacedImage) -> ImageBitmap?, scale: Float, empty: Color?, shown: (Layer) -> Boolean,
    /** False leaves the paper out, for the layers alone. */
    paper: Boolean = true,
    /** Items that are not on the sheet yet: they get no cut outline. */
    arriving: Set<String> = emptySet(),
    /** Draws the objects of the sheet on a layer, over the layer's pictures. */
    objects: (Layer) -> Unit = {},
    toView: (Rect) -> PxRect,
) {
    val grid = document.grid ?: return
    val unit = 1.dp.toPx()
    val places = grid.cells(document.sheet)
    val items = document.placed(sheet)
    val inks = document.inks(shown)
    if (paper) {
        val whole = toView(Rect(Length.ZERO, Length.ZERO, document.sheet.width, document.sheet.height))
        val color = document.pages.first().paper.color()
        val whiteOnly = inks.any { it.role == LayerRole.WHITE && SheetPng.drawn(it, inks) }
        drawRect(if (whiteOnly) lerp(color, Color.Black, WHITE_ONLY_DIMMING) else color, whole.topLeft, whole.size)
    }
    val drawn = document.layers.asReversed().filter(shown).map { layer ->
        val inked = !layer.role.line && SheetPng.drawn(layer, inks)
        layer to if (!inked) emptyList() else items.flatMap { item -> item.on(layer.id).mapNotNull { picture -> pictures(item, picture)?.let { Triple(item, picture, it) } } }
    }
    // A cell with nothing in it shows where the next card goes, or a card whose pictures are not read yet.
    if (empty != null) {
        val seen = drawn.flatMap { (_, all) -> all.map { it.first.cell } }.toSet()
        for (index in places.indices) {
            if (index in seen || items.any { it.cell == index && it.item.id in arriving }) continue
            drawOutline(grid, toView(places[index]), scale, empty, Stroke(unit, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * unit, 4 * unit))))
        }
    }
    for ((layer, all) in drawn) {
        for ((_, picture, bitmap) in all) {
            val box = toView(picture.box)
            // A turned picture is drawn as it lies before its half turn, so its spread is the cell's, turned.
            val by = if (grid.turned) picture.spread.turned() else picture.spread
            val spread = Spread((by.left.mm * scale).toFloat(), (by.top.mm * scale).toFloat(), (by.right.mm * scale).toFloat(), (by.bottom.mm * scale).toFloat())
            if (grid.turned) rotate(180f, box.center) { drawSpread(bitmap, box, spread) } else drawSpread(bitmap, box, spread)
        }
        if (layer.role.line || SheetPng.drawn(layer, inks)) objects(layer)
    }
    val cut = document.layers.firstOrNull { it.role == LayerRole.CUT }
    if (cut != null && shown(cut)) for (item in items) if (item.item.id !in arriving) drawOutline(grid, toView(item.box), scale, Ink(LayerRole.CUT.rgb).color(), roleStroke(cut))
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
val SHEET_PANELS_RIGHT = listOf("sheet-layer", "sheet-page", "grid", "marks")

@Composable
fun sheetPanels(doc: PrintDoc): List<PanelSpec> {
    val grid = doc.document.grid ?: GridLayout()
    val layer = doc.document.layer(doc.sheetLayer.orEmpty())?.takeIf { !it.role.line }
    val left = listOf(
        PanelSpec("cards", "${grid.noun}s (${doc.document.items.size})", actions = { IconButton(DittoIcons.Add, "Add ${grid.noun.lowercase()}s", { doc.addItems() }, size = IconSize.Small) }, empty = doc.document.items.isEmpty()) { Box(Modifier.endsLayerLook(doc)) { ItemsPanel(doc, grid) } },
        layersSpec(doc, "sheet-layers") { SheetLayersPanel(doc) },
    )
    // Objects drawn on the sheet have the panels they have on a page.
    if (doc.selection.isNotEmpty()) return left + objectPanels(doc, doc.selected)
    // What a chosen layer prints like stands in place of the sheet's own panels.
    if (layer != null) return left + layerSpec(doc, layer)
    return left + listOf(
        PanelSpec("sheet-page", "Page") { SheetPagePanel(doc) },
        PanelSpec("grid", "Grid", actions = { IconButton(PrintIcons.Grid, "Grid presets", { doc.gridPresets = true }, size = IconSize.Small) }) { GridPanel(doc, grid) },
        PanelSpec("marks", "Marks") { MarksPanel(doc, grid) },
    )
}

/** Asks for a picture and adds it: as a new item, or as one more layer of the item its name says it belongs to ("Ember.white.png"). */
fun PrintDoc.addItems() = PrintHost.askPicture("Add pictures", CARD_FILES) { file -> addItem(file) }

fun PrintDoc.addItem(file: FilePath) {
    context.scope.launch { addAll(listOf(file)) }
}

/** The layer that the name of a picture says it is for, "Ember.white" for the White one, with the name of its item; the coloured layer where it says none. */
internal class NamedPicture(val item: String, val layer: Layer, val said: Boolean)

internal fun PrintDocument.namedPicture(file: FilePath): NamedPicture {
    val base = file.nameWithoutExtension
    val named = layers.firstOrNull { layer -> base.substringAfterLast('.', "").equals(layer.name, ignoreCase = true) && !layer.role.line }
    return NamedPicture(if (named != null) base.substringBeforeLast('.') else base, named ?: layerFor(LayerRole.COLOR) ?: layers.first(), named != null)
}

/**
 * The document with [image], the picture named [named], on the item of that name where its layer is free or its name says the layer,
 * else as a new item; and the id of the item.
 */
internal fun PrintDocument.withPicture(named: NamedPicture, image: LayerImage): Pair<PrintDocument, String> {
    val has = items.firstOrNull { it.name == named.item && (named.said || it.images.none { held -> held.layer == image.layer }) }
    if (has != null) return withItem(has.copy(images = has.images.filterNot { it.layer == image.layer } + image)) to has.id
    return addingItem { id -> GridItem(id, named.item, listOf(image), image.source) }.let { it.first to it.second.id }
}

/**
 * Adds the pictures and cards in [files] to the sheet as one undo step: a new item each, or one more layer of the item a
 * picture's name says it belongs to ("Ember.white.png"). New items go to [place].
 */
internal suspend fun PrintDoc.addAll(files: List<FilePath>, place: CellPlace = CellPlace.FREE) {
    val adds = readEach(files) { file ->
        if (Load.kind(file.name) == LoadKind.CARD) cardAdder(file) else pictureOf(file)?.let { shown ->
            val named = document.namedPicture(file)
            val image = LayerImage(named.layer.id, sourceOf(file), shown.pixelWidth, shown.pixelHeight)
            Adder(named.item) { document -> document.withPicture(named, image).let { it.first to listOf(it.second) } }
        }
    }
    if (adds.isEmpty()) return
    onBack = false
    val chosen = LinkedHashSet<String>()
    val noun = (document.grid?.noun ?: "Card").lowercase()
    edit(if (adds.size == 1) "Add ${adds[0].name}" else "Add ${counted(adds.size, noun)}") { was ->
        val all = adds.fold(was) { sheet, add -> add.to(sheet).also { chosen += it.second }.first }
        val had = was.items.map { it.id }.toSet()
        val new = all.items.filter { it.id !in had }
        if (place == CellPlace.FREE) all else all.putting(new.sortedBy { chosen.indexOf(it.id) }, place)
    }
    items = chosen
}

/** What a file adds to a sheet: the document with it, and the ids of its items. */
internal class Adder(val name: String, val to: (PrintDocument) -> Pair<PrintDocument, List<String>>)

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
        val source = sourceOf(file)
        pictures.keep(source, shown)
        val name = document.items.firstOrNull { it.id == item }?.name
        edit(if (name == null) "Set the back picture" else "Set the back of $name") { before ->
            if (item == null) before.copy(grid = before.grid?.copy(back = source, printBacks = true))
            else before.copy(items = before.items.map { if (it.id == item) it.copy(back = source) else it }, grid = before.grid?.copy(printBacks = true))
        }
        onBack = true
    }
}

/** The row of the item [id]: pictures and cards go before or after it, by the half of the row they are over. */
@Composable
private fun Modifier.itemPlace(doc: PrintDoc, id: String): Modifier {
    val key = ItemPlace(id)
    return dropPlace(doc.carrying, key) { load, at ->
        val below = doc.carrying.places[key]?.bounds()?.let { at.y > it.center.y } == true
        if (doc.document.items.none { it.id == id }) null else doc.addsTo(doc.carrying, load, doc.beside(id, after = below))
    }
}

/** Whether a sheet has nothing on it and nothing is being drawn on it. */
private val PrintDoc.sheetEmpty: Boolean get() = document.items.isEmpty() && document.pages.all { it.objects.isEmpty() } && tool == ToolKind.SELECT && !measure

/** What an empty sheet shows in the middle of its view: what it holds, and the first step. */
@Composable
fun BoxScope.SheetStart(doc: PrintDoc, left: Dp, right: Dp) {
    if (!doc.sheetEmpty) return
    val grid = doc.document.grid ?: return
    val noun = grid.noun.lowercase()
    Popover(Modifier.align(Alignment.Center).padding(start = left + 72.dp, end = right + 24.dp, bottom = 28.dp).widthIn(max = 340.dp)) {
        EmptyState(
            "One picture for each $noun", Modifier.fillMaxWidth(), "Drop pictures here, or choose them. ${grid.fits(doc.document.sheet).perSheet} fit on a sheet.",
            "Add pictures", PrintIcons.AddPicture, { doc.addItems() },
        )
    }
}

@Composable
private fun ItemsPanel(doc: PrintDoc, grid: GridLayout) {
    val items = doc.document.items
    val colour = doc.document.layerFor(LayerRole.COLOR)?.id
    ItemList(
        items.map { item ->
            val cell = item.size ?: grid.cell
            ListItem(
                item.id, item.name, value = "${mm(cell.width)} × ${mm(cell.height)} mm", about = if (grid.printBacks && !item.back.isNullOrEmpty()) "Has its own back" else "",
                picture = {
                    val bitmap = (item.images.firstOrNull { it.layer == colour } ?: item.images.firstOrNull())?.let { doc.pictures.of(it.source)?.bitmap }
                    Canvas(Modifier.size(16.dp).clip(RoundedCornerShape(3.dp))) {
                        if (bitmap != null) drawFitted(bitmap, PxRect(Offset.Zero, size), com.isycat.dittoprint.model.PictureFit.FILL)
                    }
                },
                modifier = Modifier.itemPlace(doc, item.id).carriedRow(doc, item.id),
            )
        },
        doc.items, { chosen: Set<String> -> doc.items = chosen },
        onRemove = { doc.removeItems(setOf(it)) },
        // The sheet shows where their cards go.
        onOver = { moved: List<String>, drop: Drop<String>? ->
            if (drop == null) doc.cardDrag.end() else doc.cardDrag.listed(doc.document, moved.toSet(), drop.at, after = drop.where != Drop.Where.Before)
        },
        onMove = { moved: List<String>, drop: Drop<String> ->
            doc.edit("Reorder ${grid.noun.lowercase()}s") { before ->
                before.movingItems(moved.toSet(), drop.at, after = drop.where != Drop.Where.Before)
            }
        },
        menu = { id -> itemMenu(doc, if (id in doc.items) doc.items else setOf(id)) },
    )
}

@Composable
private fun SheetLayersPanel(doc: PrintDoc) {
    val document = doc.document
    // The layer in front first, as in a page's Layers panel.
    val rows = document.layers.flatMap { layer ->
        val on = if (layer.role.line) document.outlined.map { it to PrintIcons.Cut } else document.items.filter { item -> item.images.any { it.layer == layer.id } }.map { it to PrintIcons.Picture }
        val things = document.pages.flatMap { page -> page.objects.filter { it.layer == layer.id } }
        val open = layer.id in doc.openLayers
        val objects = if (things.isEmpty()) null else if (things.size == 1) "1 object" else "${things.size} objects"
        listOf(
            TreeItem(
                SheetRow(layer.id), layer.name, onRemove = null, locked = null, onLock = {}, icon = PrintIcons.Dot, color = Ink(layer.role.rgb).color(),
                modifier = Modifier.dropPlace(doc.carrying, LayerPlace(layer.id)) { load, _ -> doc.addsToLayer(load, layer) },
                detail = when {
                    on.isEmpty() -> objects ?: "unused"
                    layer.role.line -> if (on.size == 1) "1 outline" else "${on.size} outlines"
                    else -> imageCount(on.size)
                }.let { if (on.isEmpty() || objects == null) it else "$it, $objects" },
                open = if (on.isEmpty() && things.isEmpty()) null else open, hidden = !layer.visible,
            ),
        ) + if (!open) emptyList() else things.map { thing -> TreeItem(SheetRow(layer.id, thing = thing.id), thing.name, onRemove = null, locked = null, onLock = {}, level = 1, icon = thing.icon(layer), hidden = !thing.visible) } + on.map { (item, icon) -> TreeItem(SheetRow(layer.id, item.id), item.name, onRemove = null, locked = null, onLock = {}, level = 1, icon = icon) }
    }
    Tree(
        rows, rows.map { it.key }.filter { row ->
            if (doc.selection.isNotEmpty()) row.thing in doc.selection
            else if (doc.items.isEmpty()) row.item == null && row.thing == null && row.layer == doc.sheetLayer
            else row.item in doc.items && (doc.sheetLayer ?: row.layer) == row.layer
        }.toSet(),
        onChoose = { keys ->
            val things = keys.mapNotNull { it.thing }.toSet()
            val on = document.pages.lastOrNull { page -> page.objects.any { it.id in things } }
            if (on != null) {
                doc.sheetLayer = null
                doc.pageId = on.id
                doc.selection = things.filter { on.find(it) != null }.toSet()
            } else keys.lastOrNull()?.let { key ->
                doc.selection = emptySet()
                doc.items = keys.mapNotNull { it.item }.toSet()
                doc.sheetLayer = key.layer.takeIf { document.layer(it)?.role?.line == false }
            }
        },
        onOpen = { key, open -> doc.openLayers = if (open) doc.openLayers + key.layer else doc.openLayers - key.layer },
        onRename = { key, name ->
            if (key.thing != null) doc.edit("Rename object") { it.withObject(doc.pageId, key.thing) { thing -> thing.named(name) } }
            else if (key.item != null) doc.edit("Rename ${doc.document.grid?.noun?.lowercase() ?: "item"}") { before -> before.items.firstOrNull { it.id == key.item }?.let { before.withItem(it.copy(name = name)) } ?: before }
            else doc.edit("Rename layer") { before -> before.layer(key.layer)?.let { before.withLayer(it.copy(name = name)) } ?: before }
        },
        onHide = { keys, hidden ->
            val things = keys.mapNotNull { it.thing }.toSet()
            if (things.isNotEmpty()) doc.edit(if (hidden) "Hide" else "Show") { before -> before.copy(pages = before.pages.map { page -> page.copy(objects = page.objects.map { if (it.id in things) it.shown(!hidden) else it }) }) }
            else doc.edit(if (hidden) "Hide layer" else "Show layer") { before -> keys.fold(before) { held, key -> held.layer(key.layer)?.let { held.withLayer(it.copy(visible = !hidden)) } ?: held } }
        },
        menu = { key -> if (key.thing != null) objectMenu(doc) else if (key.item != null) itemMenu(doc, if (key.item in doc.items) doc.items else setOf(key.item)) else layerMenu(doc, key.layer) },
    )
}

/** The panel of [layer], headed by its name, or by the chosen item's where it shows that item's picture on the layer. */
@Composable
private fun layerSpec(doc: PrintDoc, layer: Layer): PanelSpec {
    val item = chosenOn(doc, layer)
    return PanelSpec(
        "sheet-layer", item?.name ?: layer.name, icon = if (item == null) PrintIcons.Dot else PrintIcons.Picture,
        actions = { if (item != null) Text("in ${layer.name}", Modifier.padding(end = 8.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant) },
        iconColor = if (item == null) com.isycat.dittoprint.model.Ink(layer.role.rgb).color() else Color.Unspecified,
    ) { SheetLayerPanel(doc, layer) }
}

/** A press here ends the look at a layer's settings, and still does what it does. */
internal fun Modifier.endsLayerLook(doc: PrintDoc): Modifier = pointerInput(doc) {
    awaitPointerEventScope {
        while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) doc.sheetLayer = null
    }
}

/** The chosen item, where it has a picture on [layer]: the Layer panel then sets that picture's own settings. */
private fun chosenOn(doc: PrintDoc, layer: Layer) = doc.document.items.firstOrNull { item -> item.id == doc.item && item.images.any { it.layer == layer.id } }

private val opacityLimits = Limits(0.0, 100.0)
private val dotLimits = Limits(LayerSettings.LEAST_DOT.mm, 5.0)
private val heightLimits = Limits(0.0, 10.0, soft = true)

/** How the pictures on [layer] print, or the chosen item's picture on it. What is set for one picture has a button back to what the layer says. */
@Composable
private fun SheetLayerPanel(doc: PrintDoc, layer: Layer) {
    val item = chosenOn(doc, layer)
    val own = (if (item == null) layer.settings else item.images.first { it.layer == layer.id }.settings) ?: LayerSettings.NONE
    val base = if (item == null) null else layer.settings
    val applied = (own over base).applied(layer.role)
    val back = (LayerSettings.NONE over base).applied(layer.role)
    val of = if (item == null) layer.name else "${item.name} on ${layer.name}"
    fun set(document: PrintDocument, change: (LayerSettings) -> LayerSettings): PrintDocument {
        fun changed(settings: LayerSettings?) = change(settings ?: LayerSettings.NONE).orNull()
        if (item == null) return document.layer(layer.id)?.let { document.withLayer(it.copy(settings = changed(it.settings))) } ?: document
        val held = document.items.firstOrNull { it.id == item.id } ?: return document
        return document.withItem(held.copy(images = held.images.map { if (it.layer == layer.id) it.copy(settings = changed(it.settings)) else it }))
    }
    fun reset(what: String, change: (LayerSettings) -> LayerSettings) = doc.edit("Reset $what of $of") { set(it, change) }
    fun setter(what: String, value: Double, limits: Limits, change: (LayerSettings, Double) -> LayerSettings) =
        Setter("layer/${layer.id}/${item?.id.orEmpty()}/$what", "Set $what of $of", value, limits) { document, typed -> set(document) { change(it, typed) } }
    fun percent(share: Double) = "${(share * 100).roundToInt()}%"
    PropertyRows {
        PropertyRow("Opacity", changed = percent(back.opacity).takeIf { own.opacity != null }, onBack = { reset("opacity") { it.copy(opacity = null) } }) {
            val bound = bind(doc, setter("opacity", applied.opacity * 100, opacityLimits) { it, value -> it.copy(opacity = value.roundToInt() / 100.0) })
            NumberField(applied.opacity * 100, bound.onSet, "Opacity", Modifier.weight(1f), Measure.Percent, bound.onLive, limits = opacityLimits, decimals = 0, onBack = bound.onBack)
        }
        SwitchRow(
            "Dither", applied.dither, { on -> doc.edit(if (on) "Dither $of" else "Stop dithering $of") { document -> set(document) { it.copy(dither = on) } } },
            changed = (if (back.dither) "on" else "off").takeIf { own.dither != null }, onBack = { reset("dithering") { it.copy(dither = null) } },
        )
        if (applied.dither) PropertyRow("Dot size", changed = "${mm(back.dot)} mm".takeIf { own.dot != null }, onBack = { reset("dot size") { it.copy(dot = null) } }) {
            LengthField(doc, "Dot size", setter("dot size", applied.dot.mm, dotLimits) { it, value -> it.copy(dot = Length(value)) })
        }
        if (layer.role == LayerRole.DEPTH) PropertyRow("Height", changed = "${mm(back.height)} mm".takeIf { own.height != null }, onBack = { reset("height") { it.copy(height = null) } }) {
            LengthField(doc, "Height", setter("height", applied.height.mm, heightLimits) { it, value -> it.copy(height = Length(value)) })
        }
    }
}

/** A row of a sheet's Layers panel: a layer, the image an item has on it, or an object drawn on it. */
private data class SheetRow(val layer: String, val item: String? = null, val thing: String? = null)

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
            CountField(doc, "Copies", gridSetter("copies", "Set copies", grid.copies.toDouble(), counts(1, 999)) { it, value -> it.copy(copies = value.toInt()) }, unit = com.isycat.compose.ditto.Measure("of each", com.isycat.compose.ditto.Kind.Other))
        }
        SwitchRow("Fill gaps", grid.fillGaps, { on -> change(if (on) "Fill gaps" else "Stop filling gaps") { it.copy(fillGaps = on) } })
        if (grid.fillGaps) PropertyRow("Fill margin") { LengthField(doc, "Fill margin", gridSetter("fill-margin", "Set fill margin", grid.fillMargin.mm, smallLimits) { it, value -> it.copy(fillMargin = Length(value)) }) }
        BackRows(doc, grid)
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
fun sheetTools(doc: PrintDoc, textHeight: (com.isycat.dittoprint.model.TextFrame) -> Length = { it.frame.height }): List<List<Tool>> = sheetToolGroups(doc, textHeight).map { group -> group.map { it.endingLayerLook(doc) } }

/** The tool, which as any press outside the layer's panel ends the look at a layer's settings. */
private fun Tool.endingLayerLook(doc: PrintDoc): Tool = Tool(name, icon, menu, keys, on, enabled, why, family.map { it.endingLayerLook(doc) }, color) {
    doc.sheetLayer = null
    onPick()
}

private fun sheetToolGroups(doc: PrintDoc, textHeight: (com.isycat.dittoprint.model.TextFrame) -> Length): List<List<Tool>> {
    if (doc.selection.isNotEmpty() && doc.tool == ToolKind.SELECT) return selectionTools(doc, textHeight)
    val noun = (doc.document.grid?.noun ?: "Card").lowercase()
    val several = doc.items
    if (several.size > 1) return listOf(
        listOf(
            Tool("Reload from source", DittoIcons.Refresh, listOf("Ctrl", "R")) { several.forEach { doc.reloadItems(it) } },
            Tool("Duplicate", PrintIcons.Duplicate, listOf("Ctrl", "D")) { doc.duplicateItems(several) },
        ),
        listOf(Tool("Remove", DittoIcons.Delete, listOf("Delete")) { doc.removeItems(several) }),
    )
    val id = doc.item ?: return listOf(
        listOf(
            Tool("Add ${noun}s", PrintIcons.AddPicture, listOf("I")) { doc.addItems() },
            Tool("Import table…", PrintIcons.Table) { doc.importTable() },
            Tool("Paste", DittoIcons.ContentPaste, listOf("Ctrl", "V")) { doc.paste() },
        ),
        listOf(tool(doc, ToolKind.TEXT, PrintIcons.Text, "T"), Tool("Picture", PrintIcons.Picture) { doc.pick(ToolKind.PICTURE) }, shapeTool(doc), tool(doc, ToolKind.ELLIPSE, PrintIcons.Ellipse, "E"), tool(doc, ToolKind.PATH, PrintIcons.Path, "P"), lineTool(doc)),
        listOf(Tool("Reload all", DittoIcons.Refresh, listOf("Ctrl", "R"), enabled = doc.document.items.isNotEmpty(), why = "The sheet has no ${noun}s.") { doc.reloadItems(null) }),
        listOf(Tool("Measure", DittoIcons.Straighten, listOf("M"), on = doc.measure) { doc.measure = !doc.measure }),
    )
    val layers = doc.document.layers.filterNot { it.role.line }.map { layer ->
        Tool("Add image as ${layer.name} layer", PrintIcons.Layers) { PrintHost.askPicture("Add image as ${layer.name} layer") { file -> doc.addLayerImage(id, layer.id, file) } }
    }
    return listOf(
        listOfNotNull(
            Tool("Reload from source", DittoIcons.Refresh, listOf("Ctrl", "R")) { doc.reloadItems(id) },
            Tool("Add image as layer", PrintIcons.Layers, family = layers, onPick = layers.first().onPick),
            if (CardFiles.types.isEmpty()) null else Tool("Edit card", DittoIcons.Edit, listOf("Enter"), enabled = doc.cardFile(id) != null, why = "It was not made from a card file.") { doc.editCard(id) },
        ),
    )
}

/** Reads the pictures of the item [id] again from their files, or those of every item. */
fun PrintDoc.reloadItems(id: String?) {
    val items = document.items.filter { id == null || it.id == id }
    items.flatMap { it.images }.filter { CardFiles.held(it.source) == null }.forEach { pictures.reload(it.source) }
    if (items.any { cardFile(it.id) != null }) context.scope.launch { refreshCards(again = { id == null || it == id }) }
}

/** Sets the picture in [file] as the image of the item [id] on [layer], in place of the one it had there. */
fun PrintDoc.addLayerImage(id: String, layer: String, file: FilePath) {
    context.scope.launch {
        val shown = runCatching { pictures.read(file) }.getOrNull()
        if (shown == null) {
            notice = ExportNotice("${file.name} is not a picture dittoPRINT can read.", failed = true)
            return@launch
        }
        val source = sourceOf(file)
        pictures.keep(source, shown)
        val image = LayerImage(layer, source, shown.pixelWidth, shown.pixelHeight)
        edit("Add image as layer") { before ->
            val has = before.items.firstOrNull { it.id == id } ?: return@edit before
            val replaced = has.images.firstOrNull { it.layer == layer }
            before.withItem(has.copy(images = has.images.filterNot { it.layer == layer } + image.copy(settings = replaced?.settings)))
        }
    }
}

fun sheetFacts(doc: PrintDoc): List<Fact> {
    val document = doc.document
    val grid = document.grid ?: return emptyList()
    val sheets = document.sheets().size
    val chosen = document.items.firstOrNull { it.id == doc.item }
    val several = doc.items.size
    val layer = document.layer(doc.sheetLayer.orEmpty())?.takeIf { several == 0 && doc.selection.isEmpty() }
    val first = if (doc.measure) doc.measured?.let { "Measured " + com.isycat.dittoprint.model.measured(it.first, it.second) } ?: "Drag to measure" else if (doc.selection.isNotEmpty()) chosenWords(doc) else if (several > 1) "$several ${grid.noun.lowercase()}s" else if (layer != null) "${layer.name}, ${imageCount(document.imagesOn(layer.id))}" else if (chosen == null) "Nothing selected" else {
        val size = chosen.size ?: grid.cell
        val pixels = chosen.images.firstOrNull()?.takeIf { it.pixelWidth > 0 }
        "${grid.noun} ${document.items.indexOf(chosen) + 1}, ${chosen.name} · ${mm(size.width)} × ${mm(size.height)} mm" +
            (pixels?.let { ", ${spaced(it.pixelWidth)} × ${spaced(it.pixelHeight)} px" } ?: "")
    }
    val dpi = chosen?.images?.firstOrNull()?.takeIf { it.pixelWidth > 0 }?.let { (it.pixelWidth / (it.size ?: chosen.size ?: grid.cell).width.inches).roundToInt() }
        ?: if (layer != null && document.items.any { it.images.isNotEmpty() }) doc.nativeDpi().roundToInt() else null
    return facts(
        false, if (doc.shownBack != null) "Back of the sheet · $first" else first, listOfNotNull(Paper.named(document.sheet)?.name, "${mm(document.sheet.width)} × ${mm(document.sheet.height)} mm").joinToString(" "),
        (if (sheets == 1) "1 sheet" else "$sheets sheets") + (dpi?.let { ", $it DPI" } ?: ""), "${doc.view.percent}%",
    )
}

private fun imageCount(count: Int) = if (count == 0) "unused" else if (count == 1) "1 image" else "$count images"

/** How many ink layers of a sheet have something on them: what Export writes. */
fun usedLayers(document: PrintDocument): Int = document.layers.count { !it.role.line && document.uses(it.id) }
