package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.unit.Density
import com.isycat.compose.ditto.DittoTheme
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.mm
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import toolkit.files.FilePath
import toolkit.files.systemFiles
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Drags inside the editor: rows of its lists, pages, and fingers. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class, ExperimentalForeignApi::class)
class DragsTest {
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    private val files = HeldFiles(mutableMapOf())

    private inner class Hand(val doc: PrintDoc, private val scene: ImageComposeScene) {
        private var time = 1000L

        suspend fun frames(count: Int = 1) = repeat(count) {
            time += 16
            scene.render(time * 1_000_000)
            delay(1)
        }

        fun px(at: Point) = doc.view.toView(at)
        fun row(key: Any): Offset = assertNotNull(doc.carrying.places[key], "$key is no place: ${doc.carrying.places.keys}").bounds().center

        suspend fun mouse(type: PointerEventType, at: Offset, pressed: Boolean) {
            val button = PointerButton.Primary.takeIf { type != PointerEventType.Move }
            scene.sendPointerEvent(type, at, timeMillis = time, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = pressed), button = button)
            frames()
        }

        /** Takes hold with the mouse at [from] and carries it to [to], without letting go. */
        suspend fun hold(from: Offset, to: Offset) {
            time += 1000
            mouse(PointerEventType.Move, from, false)
            mouse(PointerEventType.Press, from, true)
            for (step in 1..6) mouse(PointerEventType.Move, from + (to - from) * (step / 6f), true)
            mouse(PointerEventType.Move, to + Offset(1f, 0f), true)
            frames(3)
        }

        suspend fun letGo(at: Offset) {
            mouse(PointerEventType.Release, at, false)
            // Lists settle their rows before they move them.
            repeat(60) { frames(); delay(10) }
        }

        suspend fun fingers(type: PointerEventType, at: Offset, second: Offset? = null, pressed: Boolean = true) {
            scene.sendPointerEvent(type, listOfNotNull(at, second).mapIndexed { index, place -> ComposeScenePointer(PointerId(index + 1L), place, pressed, PointerType.Touch) }, timeMillis = time)
            frames()
        }

        suspend fun rest() = repeat(35) { frames(); delay(10) }

        suspend fun shot(name: String) {
            val directory = platform.posix.getenv("DITTOPRINT_SHOTS")?.toKString() ?: return
            frames(30)
            systemFiles.write(FilePath.of("$directory/$name.png"), scene.render(time * 1_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
    }

    private fun with(document: PrintDocument, test: suspend Hand.() -> Unit) = runBlocking {
        val doc = PrintDoc(HeldContext(files, this), FilePath.of("/deck/Deck.dittoprint"), document, untitled = false)
        val scene = ImageComposeScene(1440, 940, Density(1f)) { DittoTheme { PrintEditor(doc, Modifier.fillMaxSize()) } }
        try {
            Hand(doc, scene).run {
                frames(20)
                test()
            }
        } finally {
            scene.close()
            doc.carrying.left()
        }
    }

    /** A sheet with a card of its own colour for each name. */
    private fun deck(vararg names: String): PrintDocument = PrintDocument.sheet().let { sheet ->
        val layer = sheet.layers.first { it.role == LayerRole.COLOR }.id
        sheet.copy(items = names.mapIndexed { index, name ->
            val rgb = listOf(0xA33B34, 0x2F6B4F, 0x2B4E91, 0x8C5A2B, 0x5B2A86)[index % 5]
            val pixels = ByteArray(63 * 88 * 4) { if (it % 4 == 3) -1 else (rgb shr (16 - 8 * (it % 4)) and 255).toByte() }
            files.held["/deck/$name.png"] = PngWriter(63, 88, alpha = true).apply { rows(pixels, 88) }.end()
            GridItem(name, name, images = listOf(LayerImage(layer, "$name.png", 63, 88)))
        }, nextId = 100)
    }

    private fun PrintDoc.names() = document.items.map { it.name }
    private fun Hand.cell(index: Int) = px(slots(doc.document)[index].box.centre)

    @Test
    fun aCardDraggedInTheListShowsItsPlaceOnTheSheet() = with(deck("Ember", "Grove", "Tide", "Dune", "Dusk")) {
        val from = row(ItemPlace("Dusk"))
        val to = row(ItemPlace("Grove")) - Offset(0f, 8f)
        hold(from, to)
        assertEquals(setOf("Dusk"), doc.cardDrag.ids)
        assertEquals(slots(doc.document)[1].box, doc.cardDrag.lands.single(), "the second cell of the sheet is lit")
        shot("drag-list")
        letGo(to)
        assertEquals(listOf("Ember", "Dusk", "Grove", "Tide", "Dune"), doc.names())
        assertTrue(doc.cardDrag.ids.isEmpty(), "nothing is lit any more")
    }

    @Test
    fun aFingerThatRestedLiftsACard() = with(deck("Ember", "Grove", "Tide", "Dune", "Dusk")) {
        val before = doc.view.toView(Point(0.mm, 0.mm))
        val from = cell(0)
        val to = cell(4)
        fingers(PointerEventType.Press, from)
        rest()
        assertTrue(doc.cardDrag.finger)
        for (step in 1..6) fingers(PointerEventType.Move, from + (to - from) * (step / 6f))
        assertEquals(slots(doc.document)[4].box, doc.cardDrag.lands.single())
        shot("drag-touch")
        fingers(PointerEventType.Release, to, pressed = false)
        frames(5)
        assertEquals("Ember", cells(doc.document).single { it.box == slots(doc.document)[4].box }.item.name)
        assertFalse(doc.cardDrag.finger)
        assertEquals(before, doc.view.toView(Point(0.mm, 0.mm)), "the sheet stays where it is")
    }

    @Test
    fun oneFingerScrollsAndTwoZoom() = with(deck("Ember", "Grove", "Tide")) {
        val corner = Point(0.mm, 0.mm)
        val before = px(corner)
        val from = cell(1)
        fingers(PointerEventType.Press, from)
        for (step in 1..5) fingers(PointerEventType.Move, from + Offset(0f, step * 20f))
        fingers(PointerEventType.Release, from + Offset(0f, 100f), pressed = false)
        assertTrue((px(corner) - before - Offset(0f, 80f)).getDistance() < 2f, "it follows the finger once that has gone the distance of a drag")
        assertEquals(listOf("Ember", "Grove", "Tide"), doc.names())
        val wide = px(Point(100.mm, 0.mm)).x - px(corner).x
        val at = cell(1)
        fingers(PointerEventType.Press, at - Offset(50f, 0f))
        fingers(PointerEventType.Press, at - Offset(50f, 0f), at + Offset(50f, 0f))
        for (step in 1..5) fingers(PointerEventType.Move, at - Offset(50f + step * 10, 0f), at + Offset(50f + step * 10, 0f))
        fingers(PointerEventType.Release, at - Offset(100f, 0f), at + Offset(100f, 0f), pressed = false)
        assertTrue(abs((px(Point(100.mm, 0.mm)).x - px(corner).x) / wide - 2f) < 0.05f, "twice as far apart is twice as large")
    }

    @Test
    fun aTapChoosesACard() = with(deck("Ember", "Grove")) {
        val at = cell(1)
        fingers(PointerEventType.Press, at)
        fingers(PointerEventType.Release, at, pressed = false)
        frames(3)
        assertEquals("Grove", doc.item?.let { id -> doc.document.items.single { it.id == id }.name })
    }

    private fun booklet() = PrintDocument.blankPage().let { blank ->
        val color = blank.layers.first { it.role == LayerRole.COLOR }.id
        val page = blank.pages.first()
        blank.copy(pages = listOf("a", "b", "c").mapIndexed { index, id -> page.copy(id = id, objects = listOf(Shape("s$id", "Square $id", color, Rect((30 + 40 * index).mm, 40.mm, 60.mm, 60.mm)))) }, nextId = 100)
    }

    @Test
    fun aPageIsDraggedToAnotherPlace() = with(booklet()) {
        val first = assertNotNull(doc.pageDrag.placeOf("a"))
        val last = assertNotNull(doc.pageDrag.placeOf("c"))
        val to = Offset(last.right - 4, last.center.y)
        hold(first.center, to)
        assertEquals("c" to true, doc.pageDrag.beside)
        shot("drag-pages")
        letGo(to)
        assertEquals(listOf("b", "c", "a"), doc.document.pages.map { it.id })
        assertNull(doc.pageDrag.page)
        doc.undo.undo()
        assertEquals(listOf("a", "b", "c"), doc.document.pages.map { it.id })
    }

    @Test
    fun aPageDragIsPutBackByEscape() = with(booklet()) {
        val to = assertNotNull(doc.pageDrag.placeOf("c")).center
        hold(assertNotNull(doc.pageDrag.placeOf("a")).center, to)
        assertNotNull(doc.pageDrag.page)
        assertTrue(doc.cancelDrag())
        letGo(to)
        assertEquals(listOf("a", "b", "c"), doc.document.pages.map { it.id })
    }

    @Test
    fun anObjectIsDraggedToAnotherLayerUnlessThatIsLocked() = with(booklet()) {
        val layer = doc.document.layers.first { it.role != LayerRole.COLOR }
        val to = row(LayerPlace(layer.id))
        hold(row(ObjectPlace("sa")), to)
        shot("drag-layer")
        letGo(to)
        assertEquals(layer.id, doc.document.pages.first().objects.single().layer)
        assertEquals("Undo move Square a to ${layer.name}", doc.undo.undoLabel)
        doc.undo.undo()
        doc.edit("Lock") { before -> before.copy(layers = before.layers.map { if (it.id == layer.id) it.copy(locked = true) else it }) }
        frames(10)
        hold(row(ObjectPlace("sa")), row(LayerPlace(layer.id)))
        shot("drag-layer-locked")
        letGo(row(LayerPlace(layer.id)))
        assertEquals("Color", doc.document.layer(doc.document.pages.first().objects.single().layer)?.name)
    }
}
