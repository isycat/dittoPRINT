package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.CarriedAtPointer
import com.isycat.compose.ditto.CarriedStack
import com.isycat.compose.ditto.CarriedWords
import com.isycat.compose.ditto.Ditto

/** What a drag of a page in the Pages panel of [doc] does now. */
internal class PageDrag(private val doc: PrintDoc) {
    /** The page that is dragged, by id; null while none is. */
    var page: String? by mutableStateOf(null)
        private set

    /** Where the pointer is in the window. */
    var at: Offset by mutableStateOf(Offset.Zero)
        private set

    /** The page it goes beside when it is let go now: true after it, false before it. Null where nothing would change. */
    var beside: Pair<String, Boolean>? by mutableStateOf(null)
        private set
    private val places = HashMap<String, LayoutCoordinates>()

    /** Where the page [id] is in the window. */
    internal fun placeOf(id: String): PxRect? = places[id]?.takeIf { it.isAttached }?.boundsInWindow()

    /** The place of the page [id] in the panel: faint while it is dragged, with a line at its side where the dragged one goes. */
    @Composable
    fun place(id: String): Modifier {
        val held = Modifier.onGloballyPositioned { places[id] = it }
        val after = beside?.takeIf { it.first == id }?.second
        if (after == null) return if (page == id) held.alpha(0.38f) else held
        val color = Ditto.colors.primary
        return held.drawWithContent {
            drawContent()
            val wide = 2.dp.toPx()
            // In the middle of the 12 between two pages.
            val x = if (after) size.width + 6.dp.toPx() else -6.dp.toPx()
            drawRoundRect(color, Offset(x - wide / 2, 0f), PxSize(wide, size.height), CornerRadius(1.dp.toPx()))
        }
    }

    /** Drags the page [id] with the pointer on its place. */
    suspend fun follows(pointer: PointerInputScope, id: String) {
        val near = with(pointer) { 24.dp.toPx() }
        var taken = false
        pointer.lifts({ local ->
            if (!taken) {
                taken = true
                page = id
                doc.dragging = ::end
            }
            // Escape has put it back.
            if (page != id) return@lifts
            at = places[id]?.takeIf { it.isAttached }?.localToWindow(local) ?: return@lifts
            beside = target(id, near)
        }) { kept ->
            taken = false
            val to = beside
            if (kept && page == id && to != null) {
                val number = doc.document.pages.indexOfFirst { it.id == id } + 1
                doc.edit("Move page $number") { before -> before.movingPage(id, before.pages.filter { it.id != id }.indexOfFirst { it.id == to.first } + if (to.second) 1 else 0) }
            }
            if (page == id) {
                doc.dragging = null
                end()
            }
        }
    }

    private fun end() {
        page = null
        beside = null
    }

    /** The page the pointer is nearest to, within [near], and the side of it, unless [id] stands there already. */
    private fun target(id: String, near: Float): Pair<String, Boolean>? {
        val pages = doc.document.pages.map { it.id }
        val (nearest, box) = pages.mapNotNull { page -> placeOf(page)?.let { page to it } }.minByOrNull { (_, box) -> outside(box, at) } ?: return null
        if (outside(box, at) > near) return null
        val after = at.x >= box.center.x
        val rest = pages - id
        val index = if (nearest == id) return null else rest.indexOf(nearest) + if (after) 1 else 0
        return if (index == pages.indexOf(id)) null else nearest to after
    }

    private fun outside(box: PxRect, at: Offset): Float = Offset(maxOf(box.left - at.x, at.x - box.right, 0f), maxOf(box.top - at.y, at.y - box.bottom, 0f)).getDistance()
}

/** The page that is dragged in the Pages panel, small at the pointer. */
@Composable
internal fun CarriedPage(doc: PrintDoc) {
    val page = doc.pageDrag.page?.let(doc.document::page) ?: return
    val number = doc.document.pages.indexOf(page) + 1
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    CarriedAtPointer(doc.pageDrag.at, { if (doc.pageDrag.beside != null) CarriedWords("Move page $number") }) {
        val high = 96.dp
        val picture = DrawnPicture {
            val scale = size.height / page.size.height.mm.toFloat()
            drawPaper(page, Offset.Zero, scale)
            drawObjects(doc.document, page, Offset.Zero, scale, art)
        }
        CarriedStack(1, picture = picture, pictureSize = DpSize(high * (page.size.width.mm / page.size.height.mm).toFloat(), high))
    }
}
