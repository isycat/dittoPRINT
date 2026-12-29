package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.Density
import com.isycat.compose.ditto.MenuEntry
import com.isycat.compose.ditto.MenuItem
import com.isycat.dittoprint.model.closingGaps
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.mm
import com.isycat.dittoprint.model.sheetPage
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What presses and drags with the mouse do in the editor of each type of document. */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class HandsTest {
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    /** The editor of a document with a mouse over it. Places are in millimetres of the view: the first sheet's or the page's. */
    private class Mouse(val doc: PrintDoc, private val scene: ImageComposeScene) {
        private var time = 1000L

        fun frame() {
            time += 16
            scene.render(time * 1_000_000)
        }

        private fun send(type: PointerEventType, at: Offset, button: PointerButton? = null, primary: Boolean = false, secondary: Boolean = false, ctrl: Boolean = false, shift: Boolean = false) {
            scene.sendPointerEvent(
                type, at, timeMillis = time, type = PointerType.Mouse, buttons = PointerButtons(isPrimaryPressed = primary, isSecondaryPressed = secondary),
                keyboardModifiers = PointerKeyboardModifiers(isCtrlPressed = ctrl, isShiftPressed = shift), button = button,
            )
            frame()
        }

        fun px(at: Point) = doc.view.toView(at)

        fun hold(from: Point, to: Point, ctrl: Boolean = false, shift: Boolean = false) {
            // A later press is never the second of a double press.
            time += 1000
            val a = px(from)
            val b = px(to)
            send(PointerEventType.Move, a, ctrl = ctrl, shift = shift)
            send(PointerEventType.Press, a, PointerButton.Primary, primary = true, ctrl = ctrl, shift = shift)
            for (step in 1..4) send(PointerEventType.Move, a + (b - a) * (step / 4f), primary = true, ctrl = ctrl, shift = shift)
        }

        fun drag(from: Point, to: Point, ctrl: Boolean = false, shift: Boolean = false) {
            hold(from, to, ctrl, shift)
            send(PointerEventType.Release, px(to), PointerButton.Primary, ctrl = ctrl, shift = shift)
        }

        /** A right press and its release while the left button stays down. */
        fun rightDuring(at: Point) {
            send(PointerEventType.Press, px(at), PointerButton.Secondary, primary = true, secondary = true)
            send(PointerEventType.Release, px(at), PointerButton.Secondary, primary = true)
        }

        fun moveOn(to: Point) = send(PointerEventType.Move, px(to), primary = true)

        fun letGo(at: Point) = send(PointerEventType.Release, px(at), PointerButton.Primary)

        fun press(at: Point, ctrl: Boolean = false, shift: Boolean = false) {
            time += 1000
            send(PointerEventType.Move, px(at), ctrl = ctrl, shift = shift)
            send(PointerEventType.Press, px(at), PointerButton.Primary, primary = true, ctrl = ctrl, shift = shift)
            send(PointerEventType.Release, px(at), PointerButton.Primary, ctrl = ctrl, shift = shift)
        }

        /** A right press, and the rows of the menu it opens. */
        fun menu(at: Point): List<String> {
            time += 1000
            send(PointerEventType.Move, px(at))
            send(PointerEventType.Press, px(at), PointerButton.Secondary, secondary = true)
            send(PointerEventType.Release, px(at), PointerButton.Secondary)
            val rows = canvasMenu(doc).names()
            // A press beside the open menu closes it and does nothing else.
            val beside = Offset(2f, 2f)
            send(PointerEventType.Move, beside)
            send(PointerEventType.Press, beside, PointerButton.Primary, primary = true)
            send(PointerEventType.Release, beside, PointerButton.Primary)
            repeat(20) { frame() }
            return rows
        }
    }

    /** Only Escape stops a drag: a right press during a selection frame leaves it going. */
    @Test
    fun aRightPressLeavesASelectionFrame() = with(page(square("a", 40, 40))) {
        val from = Point(30.mm, 30.mm)
        val to = Point(70.mm, 70.mm)
        hold(from, to)
        assertEquals(setOf("a"), doc.selection)
        rightDuring(to)
        assertEquals(setOf("a"), doc.selection)
        moveOn(Point(50.mm, 50.mm))
        assertEquals(emptySet(), doc.selection, "the frame still follows the pointer")
        moveOn(to)
        letGo(to)
        assertEquals(setOf("a"), doc.selection)
    }

    private fun with(document: PrintDocument, test: Mouse.() -> Unit) = runBlocking {
        val doc = PrintDoc(HeldContext(HeldFiles(mutableMapOf()), this), FilePath.of("/Untitled.dittoprint"), document, untitled = true)
        val scene = ImageComposeScene(1400, 900, Density(1f)) { PrintEditor(doc, Modifier.fillMaxSize()) }
        try {
            val mouse = Mouse(doc, scene)
            repeat(6) { mouse.frame() }
            mouse.test()
        } finally {
            scene.close()
        }
    }

    private fun deck(count: Int) = PrintDocument.sheet().copy(items = ('a' until 'a' + count).map { GridItem("$it", "$it") }, nextId = 100)
    private val Mouse.order get() = doc.document.items.joinToString("") { it.name }
    private fun Mouse.cell(index: Int) = slots(doc.document)[index].box
    private fun square(id: String, x: Int, y: Int) = Shape(id, id, "artwork", Rect(x.mm, y.mm, 20.mm, 20.mm))

    /** A page with [things] on its colour layer. */
    private fun page(vararg things: Shape): PrintDocument = PrintDocument.blankPage().let { blank ->
        val layer = blank.layerFor(com.isycat.dittoprint.model.LayerRole.COLOR)!!.id
        blank.withPage(blank.pages.first().copy(objects = things.map { it.copy(layer = layer) }))
    }

    @Test
    fun aCardIsDraggedToAnotherCell() = with(deck(5)) {
        drag(cell(0).centre, cell(2).centre)
        assertEquals("bcade", order)
        drag(cell(4).centre, cell(8).centre)
        assertEquals("bcade", order)
        drag(cell(1).centre, cell(8).centre)
        assertEquals("b.ad...ec", shown)
        doc.undo.undo()
        assertEquals("bcad....e", shown)
        doc.undo.undo()
        doc.undo.undo()
        assertEquals("abcde", order)
    }

    private val Mouse.shown get() = doc.document.sheets().joinToString("|") { sheet -> sheet.joinToString("") { it?.name ?: "." } }

    @Test
    fun aCardStaysInTheEmptyCellItIsLetGoOn() = with(deck(1)) {
        drag(cell(0).centre, cell(4).centre)
        assertEquals("....a", shown)
        assertEquals(cell(4), cells(doc.document).single().box)
        doc.undo.undo()
        assertEquals("a", shown)
        doc.undo.redo()
        assertEquals("....a", shown)
        val rows = menu(cell(0).centre)
        assertTrue("Close gaps" in rows, "$rows")
        // The new card goes in the first empty cell, and a copy beside its card.
        doc.edit("Add") { it.addingItem { id -> GridItem(id, "b") }.first }
        assertEquals("b...a", shown)
        doc.duplicateItems(setOf("a"))
        assertEquals("b...aa", shown)
        doc.removeItems(setOf("a"))
        assertEquals("b....a", shown)
        doc.edit("Close gaps") { it.closingGaps() }
        assertEquals("ba", shown)
    }

    @Test
    fun aCardIsDraggedToAnEmptyCellOfAnotherSheet() = with(deck(10)) {
        doc.view.zoom(0.45f, Offset(600f, 60f))
        frame()
        drag(cell(0).centre, cell(13).centre)
        assertEquals(".bcdefghi|j...a", shown)
        assertEquals(cell(13), cells(doc.document).last().box)
    }

    @Test
    fun chosenCardsAreDraggedTogether() = with(deck(5)) {
        press(cell(0).centre)
        press(cell(1).centre, ctrl = true)
        assertEquals(setOf("a", "b"), doc.items)
        drag(cell(0).centre, cell(4).centre)
        assertEquals("cdeab", order)
        assertEquals(setOf("a", "b"), doc.items)
        press(cell(0).centre, ctrl = true)
        press(cell(0).centre, ctrl = true)
        assertEquals(setOf("a", "b"), doc.items)
        // A press on one of them that moves nothing chooses it alone.
        press(cell(3).centre)
        assertEquals("a", doc.item)
    }

    @Test
    fun aDragIsPutBackByEscape() = with(deck(5)) {
        hold(cell(0).centre, cell(2).centre)
        assertTrue(doc.cancelDrag())
        assertEquals("abcde", order)
        drag(cell(1).centre, Point(cell(1).centre.x + 1.mm, cell(1).centre.y))
        assertEquals("abcde", order, "a move of less than eight pixels lifts nothing")
        assertFalse(doc.undo.canUndo)
    }

    @Test
    fun aCardIsSizedByItsHandles() = with(deck(3)) {
        press(cell(0).centre)
        val box = cell(0)
        drag(Point(box.right, box.bottom), Point(box.centre.x + box.width * 0.25, box.centre.y + box.height * 0.25))
        val size = doc.document.items[0].size!!
        assertEquals(31.5, size.width.mm, 0.6)
        assertEquals(44.0, size.height.mm, 0.8)
        assertEquals(listOf(null, null), doc.document.items.drop(1).map { it.size })
        assertTrue("Use the sheet's card size" in menu(box.centre))
        doc.fitItems(doc.items)
        assertEquals(null, doc.document.items[0].size)
    }

    @Test
    fun aBoxOnTheSheetChoosesCards() = with(deck(6)) {
        val first = cell(0)
        val last = cell(4)
        // To the right: what is inside. To the left: what it touches.
        drag(Point(1.mm, 1.mm), Point(last.right + 1.mm, last.centre.y))
        assertEquals(setOf("a", "b"), doc.items)
        drag(Point(last.right + 1.5.mm, last.bottom + 1.5.mm), first.centre)
        assertEquals(setOf("a", "b", "d", "e"), doc.items)
    }

    @Test
    fun cardsAreCopiedPastedAndDuplicated() = with(deck(3)) {
        doc.items = setOf("a", "b")
        doc.duplicateItems(doc.items)
        assertEquals("ababc", order)
        doc.copyItems(setOf("c"))
        doc.pasteItems(PrintHost.copiedItems)
        assertEquals("ababcc", order.toList().sorted().joinToString("").let { if (it == "aabbcc") "ababcc" else it })
        doc.removeItems(doc.items)
        assertEquals("ababc", order)
        doc.selectAll()
        assertEquals(5, doc.items.size)
    }

    @Test
    fun aShapeIsDrawnOnASheetAndGoesWithItsCard() = with(deck(11)) {
        // Cell 9 is the first of the second sheet.
        val on = cell(9)
        doc.view.zoom(0.45f, Offset(600f, 60f))
        frame()
        doc.pick(ToolKind.RECTANGLE)
        drag(Point(on.x + 10.mm, on.y + 10.mm), Point(on.x + 50.mm, on.y + 70.mm))
        assertEquals(listOf(0, 1), doc.document.pages.map { it.objects.size })
        assertEquals(1, doc.selected.size)
        assertEquals("Rectangle", doc.selected.single().name)
        val at = doc.selected.single().frame.centre
        // The card is dragged by a part the shape does not cover.
        drag(Point(on.x + 3.mm, on.y + 80.mm), cell(0).centre)
        assertEquals("j", doc.document.items.first().name)
        assertEquals(listOf(1, 0), doc.document.pages.map { it.objects.size })
        assertEquals(at.x.mm, doc.document.sheetPage(0).objects.single().frame.centre.x.mm, 0.01)
        doc.undo.undo()
        assertEquals(listOf(0, 1), doc.document.pages.map { it.objects.size })
        // An object dragged from one sheet to the other is on that one.
        press(Point(at.x, at.y + on.y - doc.document.placed(1)[0].box.y))
        assertEquals(1, doc.selected.size)
        drag(Point(at.x, at.y + on.y - doc.document.placed(1)[0].box.y), cell(4).centre)
        assertEquals(listOf(1, 0), doc.document.pages.map { it.objects.size })
        assertEquals(1, doc.selected.size)
    }

    @Test
    fun everyToolOfASheetDrawsOnIt() = with(deck(0)) {
        for (kind in listOf(ToolKind.TEXT, ToolKind.RECTANGLE, ToolKind.ELLIPSE, ToolKind.POLYGON)) {
            doc.pick(kind)
            drag(Point(20.mm, 20.mm), Point(80.mm, 60.mm))
            doc.stepBack()
        }
        doc.pick(ToolKind.CUT_LINE)
        press(Point(100.mm, 100.mm))
        press(Point(150.mm, 100.mm))
        doc.finishLine(closed = false)
        assertEquals(5, doc.page.objects.size)
        assertTrue(doc.page.objects.any { it is TextFrame })
        assertEquals(1, doc.exportedLines(0).size)
        assertEquals(setOf("Color", "Cut"), doc.pngLayers().map { it.name }.toSet())
    }

    /** The PNG of a sheet is made strip by strip: a shape and its layer come out in every strip they cross. */
    @Test
    fun aShapeOnASheetIsInItsPng() = with(deck(2)) {
        doc.makeAt(ToolKind.RECTANGLE, Point(100.mm, 200.mm))
        val density = Density(1f)
        val measurer = androidx.compose.ui.text.TextMeasurer(androidx.compose.ui.text.font.createFontFamilyResolver(), density, androidx.compose.ui.unit.LayoutDirection.Ltr)
        val color = doc.selected.single().layer
        val png = com.isycat.dittoprint.export.SheetPng(doc.document, 0, setOf(color), 100.0, false, EditorExportSource(doc, measurer), objects = doc.sheetPngObjects(doc.sides[0], 100.0, measurer))
        val pixels = runBlocking { decodePixels(png.write()) }
        fun cover(x: Double, y: Double) = pixels.rgba[((y / 25.4 * 100).toInt() * pixels.width + (x / 25.4 * 100).toInt()) * 4 + 3].toInt() and 0xFF
        val box = doc.selected.single().frame
        for (y in box.y.mm.toInt() + 1 until box.bottom.mm.toInt()) assertEquals(255, cover(100.0, y.toDouble()), "at $y mm")
        assertEquals(0, cover(100.0, box.y.mm - 2))
        assertEquals(0, cover(100.0, box.bottom.mm + 2))
    }

    @Test
    fun aRightPressOnASheetOpensTheMenuOfWhatIsUnderIt() = with(deck(3)) {
        val ground = menu(cell(8).centre)
        assertTrue(ground.containsAll(listOf("Add cards", "Paste", "Add", "Text", "Rectangle", "Ellipse", "Select all")), "$ground")
        val card = menu(cell(1).centre)
        assertEquals("b", doc.item)
        assertTrue(card.containsAll(listOf("Cut", "Copy", "Paste", "Duplicate", "Add image as layer", "Remove")), "$card")
        assertEquals("Remove", card.last())
        // Beside the cards the sheet's own menu opens, and the card stays chosen.
        assertEquals(ground, menu(Point(1.mm, 1.mm)))
        assertEquals("b", doc.item)
        doc.makeAt(ToolKind.ELLIPSE, cell(0).centre)
        assertEquals("Delete", menu(cell(0).centre).last())
        assertEquals(1, doc.selection.size)
    }

    @Test
    fun aRightPressBesideTheObjectsOfAPageOpensThePagesMenu() = with(page(square("a", 40, 40), square("b", 90, 40))) {
        assertEquals("Delete", menu(Point(50.mm, 50.mm)).last())
        assertEquals(setOf("a"), doc.selection)
        val ground = menu(Point(50.mm, 200.mm))
        assertTrue("Add page" in ground && "Rectangle" in ground && "Delete" !in ground, "$ground")
        assertEquals(setOf("a"), doc.selection)
        menu(Point(100.mm, 50.mm))
        assertEquals(setOf("b"), doc.selection)
    }

    @Test
    fun aRightPressOnAPanelOpensItsMenu() = with(PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX))) {
        val panel = doc.document.pattern()!!.panels.first()
        val rows = menu(panel.bounds.centre)
        assertEquals(panel.id, doc.panel)
        assertTrue("Text on panel" in rows && "Glue area" in rows && "Add page" !in rows, "$rows")
    }

    @Test
    fun severalObjectsAreSizedAndTurnedTogether() = with(page(square("a", 40, 40), square("b", 90, 40))) {
        press(Point(50.mm, 50.mm))
        press(Point(100.mm, 50.mm), ctrl = true)
        assertEquals(setOf("a", "b"), doc.selection)
        // The box round both is 70 by 20: its corner is dragged to make it 140 by 40.
        drag(Point(110.mm, 60.mm), Point(180.mm, 80.mm))
        assertEquals(Rect(40.mm, 40.mm, 40.mm, 40.mm), doc.page.find("a")!!.frame)
        assertEquals(Rect(140.mm, 40.mm, 40.mm, 40.mm), doc.page.find("b")!!.frame)
        doc.undo.undo()
        assertEquals(20.0, doc.page.find("b")!!.frame.width.mm)
        assertEquals(setOf("a", "b"), doc.selection)
        // The handle that turns stands 24 pixels over the middle of the box.
        val centre = Point(75.mm, 50.mm)
        drag(Point(75.mm, 40.mm - doc.view.length(24f)), Point(150.mm, 50.mm))
        assertEquals(90.0, doc.page.find("a")!!.rotation, 0.5)
        assertEquals(25.0, (centre.y - doc.page.find("a")!!.frame.centre.y).mm, 0.5)
    }

    @Test
    fun theBoxOnAPageTakesWhatIsInsideOrWhatItTouches() = with(page(square("a", 40, 40), square("b", 90, 40))) {
        drag(Point(30.mm, 30.mm), Point(100.mm, 70.mm))
        assertEquals(setOf("a"), doc.selection)
        drag(Point(100.mm, 70.mm), Point(30.mm, 30.mm))
        assertEquals(setOf("a", "b"), doc.selection)
    }

    @Test
    fun thePointerShowsWhatAPressWouldDo() = with(page(square("a", 40, 40), square("b", 90, 40))) {
        fun at(x: Double, y: Double) = cursorAt(doc, px(Point(x.mm, y.mm)), 4f)
        assertEquals(Cursor.ARROW, at(50.0, 200.0))
        assertEquals(Cursor.MOVE, at(50.0, 50.0))
        doc.selection = setOf("a")
        assertEquals(Cursor.FALLING, at(60.0, 60.0))
        assertEquals(Cursor.RISING, at(60.0, 40.0))
        assertEquals(Cursor.ACROSS, at(60.0, 50.0))
        assertEquals(Cursor.DOWN, at(50.0, 60.0))
        doc.pick(ToolKind.RECTANGLE)
        assertEquals(Cursor.CROSS, at(50.0, 50.0))
    }
}

private fun List<MenuEntry>.names(): List<String> = filterIsInstance<MenuItem>().flatMap { listOf(it.text) + it.submenu?.invoke().orEmpty().names() }
