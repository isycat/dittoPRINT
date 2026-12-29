package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.isycat.compose.ditto.CarriedAtPointer
import com.isycat.compose.ditto.CarriedStack
import com.isycat.compose.ditto.CarriedWords
import com.isycat.compose.ditto.Ditto
import com.isycat.dittoprint.export.SheetPng
import com.isycat.dittoprint.model.PlacedItem
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.carryingObjects
import com.isycat.dittoprint.model.movingItems
import com.isycat.dittoprint.model.removingItems
import com.isycat.dittoprint.model.withSheetPages
import kotlin.math.roundToInt

/** Cards that are carried over another document, [to], as [lands] says: over its tab, or over itself where it is in [front]. */
internal class CardCopy(val to: PrintDoc, val lands: Landing, val front: PrintDoc?)

/** What a drag of the cards of a sheet does now, on the sheet or in the list. */
internal class CardDrag {
    /** Whether they are off the sheet, at the pointer. A row that is dragged in the list is drawn by the list. */
    var lifted: Boolean by mutableStateOf(false)

    /** Whether a finger carries them, which would hide what hangs under it. */
    var finger: Boolean by mutableStateOf(false)

    /** The cards that are dragged, by id; empty while none is. */
    var ids: Set<String> by mutableStateOf(emptySet())
        private set

    /** The cell under the pointer, which they are let go on. */
    var over: Slot? = null

    /** The cells they go to when they are let go now. */
    var lands: List<Rect> by mutableStateOf(emptyList())
        private set

    /** The row of the list, by its item, that shows a line where they go: true after the row, false before it. */
    var line: Pair<String, Boolean>? by mutableStateOf(null)
        private set

    /** The document as it would be, and as it shows until then: the cards that are carried have no pictures in it. */
    var moved: PrintDocument? = null
        private set
    var others: PrintDocument? by mutableStateOf(null)
        private set

    /** What letting the cards go does to another document; null while they are over their own. */
    var copy: CardCopy? by mutableStateOf(null)
        private set

    /** The cards [ids] are carried over another document as [copy] says. Their own sheet stays as it is. */
    fun copies(ids: Set<String>, copy: CardCopy) {
        if (this.copy?.front !== copy.front) staysHere()
        clear()
        this.ids = ids
        this.copy = copy
    }

    /** They are over their own document again. */
    fun staysHere() {
        copy?.front?.let {
            it.carrying.shows(null)
            it.dragging = null
        }
        copy = null
    }

    /** The card whose handle is dragged. */
    var sized: Cell? by mutableStateOf(null)

    /** Shows the cards [ids] of [document] where they are in [then], or gone from the sheet where that is null. */
    fun shows(document: PrintDocument, ids: Set<String>, then: PrintDocument?) {
        this.ids = ids
        val made = then?.withSheetPages()?.carryingObjects(document) ?: document
        // The row of the list that the cards come before, or the last one, which they come after.
        val next = made.items.dropWhile { it.id !in ids }.firstOrNull { it.id !in ids }
        line = if (then == null || made.items.map { it.id } == document.items.map { it.id }) null else if (next != null) next.id to false else made.items.lastOrNull { it.id !in ids }?.let { it.id to true }
        moved = made
        lands = if (then == null) emptyList() else cells(made).filter { it.item.id in ids }.map { it.box }
        others = if (then == null) made.removingItems(ids) else made.copy(items = made.items.map { if (it.id in ids) it.copy(images = emptyList()) else it })
    }

    /** No card is shown at another place. */
    private fun clear() {
        ids = emptySet()
        over = null
        lands = emptyList()
        moved = null
        line = null
        others = null
    }

    fun end() {
        staysHere()
        clear()
        lifted = false
        finger = false
        sized = null
    }

    /** The rows of the cards [ids] are dragged in the list, to the place before or [after] that of [at]. */
    fun listed(document: PrintDocument, ids: Set<String>, at: String, after: Boolean) = shows(document, ids, document.movingItems(ids, at, after))
}

/** The cards that are dragged over their sheet, small at the pointer, with their number and what letting go does. */
@Composable
internal fun CarriedCards(doc: PrintDoc) {
    val drag = doc.cardDrag
    val at = doc.view.pointer ?: return
    if (!drag.lifted) return
    val document = doc.document
    val ids = drag.ids
    val cards = document.sheets().indices.asSequence().flatMap { document.placed(it) }.filter { it.item.id in ids }.distinctBy { it.item.id }.take(2).toList()
    val first = cards.firstOrNull() ?: return
    val noun = (document.grid?.noun ?: "Card").lowercase()
    val copy = drag.copy?.lands
    val words: @Composable () -> Unit = {
        if (copy != null) copy.words?.let { CarriedWords(it, icon = copy.icon, refused = copy.mark == Mark.REFUSED) }
        else if (drag.lands.isNotEmpty()) CarriedWords(if (ids.size == 1) "Move ${first.item.name}" else "Move ${ids.size} ${noun}s")
    }
    val stack: @Composable () -> Unit = {
        val (picture, size) = carriedCard(doc, first)
        CarriedStack(ids.size, Modifier.clearAndSetSemantics {}, picture = picture, second = cards.getOrNull(1)?.let { carriedCard(doc, it).first }, pictureSize = size)
    }
    // Over the tabs and over another document, which would cover what is drawn in this one.
    if (drag.finger) Popup(WHOLE_WINDOW, properties = PopupProperties(focusable = false, clippingEnabled = false)) { OverFinger(at + doc.carrying.origin, words, stack) } else CarriedAtPointer(at + doc.carrying.origin, words, stack)
}

/** [stack] under the finger [at] a place of the window, and [words] over it, where the hand does not hide them. */
@Composable
private fun OverFinger(at: Offset, words: @Composable () -> Unit, stack: @Composable () -> Unit) {
    Layout({
        Box { stack() }
        Box { words() }
    }, Modifier.fillMaxSize()) { (carried, said), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val hung = carried.measure(loose)
        val label = said.measure(loose)
        val edge = 8.dp.roundToPx()
        layout(constraints.maxWidth, constraints.maxHeight) {
            val top = at.y.roundToInt() - hung.height * 3 / 5
            hung.place(at.x.roundToInt() - hung.width / 2, top)
            label.place((at.x.roundToInt() - label.width / 2).coerceIn(edge, maxOf(edge, constraints.maxWidth - edge - label.width)), (top - 14.dp.roundToPx() - label.height).coerceAtLeast(edge))
        }
    }
}

/** A picture that [draw] makes as it is drawn, in the size it is given. */
internal class DrawnPicture(private val draw: DrawScope.() -> Unit) : Painter() {
    override val intrinsicSize: PxSize get() = PxSize.Unspecified
    override fun DrawScope.onDraw() = draw()
}

/** One carried card with the pictures of the layers that show, and its size: 96 wide or high at the least. */
private fun carriedCard(doc: PrintDoc, card: PlacedItem): Pair<Painter, DpSize> {
    val shape = (card.box.width.mm / card.box.height.mm).toFloat().coerceIn(0.4f, 2.5f)
    val inks = doc.document.inks { it.visible }
    val pictures = inks.filter { SheetPng.drawn(it, inks) }.asReversed().flatMap { card.on(it.id) }.mapNotNull { picture -> doc.pictures.shown(card, picture)?.let { picture.box to it } }
    val paper = doc.document.pages.first().paper.color()
    return DrawnPicture {
        drawRect(paper)
        val across = size.width / card.box.width.mm.toFloat()
        val down = size.height / card.box.height.mm.toFloat()
        for ((box, bitmap) in pictures) drawImage(
            bitmap, IntOffset.Zero, IntSize(bitmap.width, bitmap.height),
            IntOffset(((box.x - card.box.x).mm * across).roundToInt(), ((box.y - card.box.y).mm * down).roundToInt()),
            IntSize((box.width.mm * across).roundToInt(), (box.height.mm * down).roundToInt()), filterQuality = FilterQuality.Medium,
        )
    } to if (shape <= 1) DpSize(96.dp, 96.dp / shape) else DpSize(96.dp * shape, 96.dp)
}

/** The row of the item [id] while cards are dragged over the sheet: faint where it is one of them, with a line where they go. */
@Composable
internal fun Modifier.carriedRow(doc: PrintDoc, id: String): Modifier {
    val drag = doc.cardDrag
    if (!drag.lifted || drag.copy != null) return this
    val after = drag.line?.takeIf { it.first == id }?.second
    val color = Ditto.colors.primary
    val row = if (id in doc.items) alpha(0.4f) else this
    return if (after == null) row else row.drawWithContent {
        drawContent()
        val wide = 2.dp.toPx()
        drawRoundRect(color, Offset(0f, (if (after) size.height else 0f) - wide / 2), PxSize(size.width, wide), CornerRadius(1.dp.toPx()))
    }
}
