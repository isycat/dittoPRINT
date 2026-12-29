package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.dittoprint.export.SheetPng
import com.isycat.dittoprint.model.PlacedItem
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import kotlin.math.roundToInt

/** What a drag of the chosen cards of a sheet does now. */
internal class CardDrag {
    /** Whether they are off the sheet, at the pointer. */
    var lifted: Boolean by mutableStateOf(false)

    /** The cell under the pointer, which they are let go on. */
    var over: Slot? = null

    /** The cells they go to when they are let go now. */
    var lands: List<Rect> by mutableStateOf(emptyList())

    /** The row of the list, by its item, that shows a line where they go: true after the row, false before it. */
    var line: Pair<String, Boolean>? by mutableStateOf(null)

    /** The document as it would be, and as it shows until then: the cards that are carried have no pictures in it. */
    var moved: PrintDocument? = null
    var others: PrintDocument? by mutableStateOf(null)

    /** The card whose handle is dragged. */
    var sized: Cell? by mutableStateOf(null)
}

/** The cards that are dragged over their sheet, small at the pointer, with their number and what letting go does. */
@Composable
internal fun CarriedCards(doc: PrintDoc) {
    val drag = doc.cardDrag
    val at = doc.view.pointer ?: return
    if (!drag.lifted) return
    val document = doc.document
    val ids = doc.items
    val cards = document.sheets().indices.asSequence().flatMap { document.placed(it) }.filter { it.item.id in ids }.distinctBy { it.item.id }.take(2).toList()
    val first = cards.firstOrNull() ?: return
    val noun = (document.grid?.noun ?: "Card").lowercase()
    val words = if (drag.lands.isEmpty()) null else if (ids.size == 1) "Move ${first.item.name}" else "Move ${ids.size} ${noun}s"
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        AtPointer(at + HANGS * density.density, beside = true, second = cards.size > 1, label = words?.let { { CarriedWords(Landing(Mark.ADD, it), it, sign = false) } }) {
            Box {
                cards.getOrNull(1)?.let { Box(Modifier.offset(16.dp, 6.dp).matchParentSize()) { CarriedCard(doc, it, 7f) } }
                CarriedCard(doc, first, -5f)
                if (ids.size > 1) CarriedNumber(ids.size)
            }
        }
    }
}

/** One carried card with the pictures of the layers that show, 96 wide or high at the least. */
@Composable
private fun CarriedCard(doc: PrintDoc, card: PlacedItem, turned: Float) = Held(turned, 6.dp) {
    val shape = (card.box.width.mm / card.box.height.mm).toFloat().coerceIn(0.4f, 2.5f)
    val inks = doc.document.inks { it.visible }
    val pictures = inks.filter { SheetPng.drawn(it, inks) }.asReversed().flatMap { card.on(it.id) }.mapNotNull { picture -> doc.pictures.shown(card, picture)?.let { picture.box to it } }
    val paper = doc.document.pages.first().paper.color()
    Canvas(Modifier.width(if (shape <= 1) 96.dp else 96.dp * shape).height(if (shape <= 1) 96.dp / shape else 96.dp)) {
        drawRect(paper)
        val across = size.width / card.box.width.mm.toFloat()
        val down = size.height / card.box.height.mm.toFloat()
        for ((box, bitmap) in pictures) drawImage(
            bitmap, IntOffset.Zero, IntSize(bitmap.width, bitmap.height),
            IntOffset(((box.x - card.box.x).mm * across).roundToInt(), ((box.y - card.box.y).mm * down).roundToInt()),
            IntSize((box.width.mm * across).roundToInt(), (box.height.mm * down).roundToInt()), filterQuality = FilterQuality.Medium,
        )
    }
}

/** The row of the item [id] while cards are dragged over the sheet: faint where it is one of them, with a line where they go. */
@Composable
internal fun Modifier.carriedRow(doc: PrintDoc, id: String): Modifier {
    val drag = doc.cardDrag
    if (!drag.lifted) return this
    val after = drag.line?.takeIf { it.first == id }?.second
    val color = Ditto.colors.primary
    val row = if (id in doc.items) alpha(0.4f) else this
    return if (after == null) row else row.drawWithContent {
        drawContent()
        val wide = 2.dp.toPx()
        drawRoundRect(color, Offset(0f, (if (after) size.height else 0f) - wide / 2), PxSize(size.width, wide), CornerRadius(1.dp.toPx()))
    }
}
