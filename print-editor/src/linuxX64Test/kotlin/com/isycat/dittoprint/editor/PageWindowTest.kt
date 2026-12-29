package com.isycat.dittoprint.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.read.Drawing
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import toolkit.files.FilePath
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val WIDTH = 1400
private const val HEIGHT = 900

/** The title bar over the editor. */
private const val BAR = 40

/** The page stays in its view, clear of the title bar, the rulers and the status text, wherever it is moved and however large it is. */
class PageWindowTest {
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    /** The editor of [document] under a red title bar: [change] is done to it once it shows, and [look] sees what it then draws. */
    private fun shown(document: PrintDocument, importing: Importing? = null, change: (PrintDoc) -> Unit = {}, look: (PrintDoc, Bitmap) -> Unit) = runBlocking {
        val doc = PrintDoc(HeldContext(HeldFiles(mutableMapOf()), this), FilePath.of("/Untitled.dittoprint"), document, untitled = true, importing = importing)
        val scene = ImageComposeScene(WIDTH, HEIGHT, Density(1f)) {
            Box(Modifier.fillMaxSize().background(Color.Red)) { PrintEditor(doc, Modifier.padding(top = BAR.dp)) }
        }
        try {
            for (frame in 0..5) scene.render(frame * 16_000_000L)
            change(doc)
            var image = scene.render(100_000_000L)
            for (frame in 7..10) image = scene.render(frame * 16_000_000L)
            look(doc, Bitmap.makeFromImage(image))
        } finally {
            scene.close()
        }
    }

    private fun Bitmap.white(x: Int, y: Int) = getColor(x, y) and 0xFFFFFF == 0xFFFFFF
    private fun Bitmap.red(x: Int, y: Int) = getColor(x, y) and 0xFFFFFF == 0xFF0000

    private val documents = mapOf(
        "page" to PrintDocument.blankPage(), "sheet" to PrintDocument.sheet(GridLayout.CARD_SHEET),
        "kirigami" to PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX)),
    )

    @Test
    fun hidingThePanelsLeavesThePageWhereItIs() {
        try {
            for ((name, document) in documents) {
                val places = listOf(false, true, false).map { hidden ->
                    var at: Pair<Offset, Float>? = null
                    shown(document, change = { editorPlaces.panels.hidden = hidden }) { doc, _ -> at = doc.view.origin to doc.view.scale }
                    at
                }
                assertEquals(places[0], places[1], "$name: the page moves as the panels are hidden")
                assertEquals(places[0], places[2], "$name: the page moves as the panels show again")
            }
        } finally {
            editorPlaces.panels.hidden = false
        }
    }

    @Test
    fun aLargePageCoversNothingAroundIt() {
        for ((name, document) in documents) shown(document, change = { it.view.zoom(6f, Offset(700f, 400f)) }) { _, pixels ->
            assertTrue((0 until WIDTH step 7).all { x -> (0 until BAR step 3).all { y -> pixels.red(x, y) } }, "$name: the title bar is covered")
            // The rulers' numbers and marks, right of the panels.
            for (y in BAR + 1 until BAR + 36 step 2) assertTrue((320 until 1060).count { pixels.white(it, y) } == 0, "$name: the page lies under the top ruler at $y")
            for (y in HEIGHT - 43 until HEIGHT step 3) assertTrue((0 until 500).count { pixels.white(it, y) } == 0, "$name: the page lies under the status text at $y")
        }
    }

    /** The editor sets its tools each time it is composed. */
    @Test
    fun aPanDoesNotComposeThePanelsAgain() {
        for ((name, document) in documents) runBlocking {
            val doc = PrintDoc(HeldContext(HeldFiles(mutableMapOf()), this), FilePath.of("/Untitled.dittoprint"), document, untitled = true)
            val screen = Driven { PrintEditor(doc) }
            val tools = doc.tools
            repeat(5) { doc.view.pan(Offset(4f, 3f)); screen.frames(2) }
            assertSame(tools, doc.tools, name)
            screen.close()
        }
    }

    @Test
    fun theRulerBesideThePageHasNoPageUnderIt() {
        // From where the ruler has room beside the page to where the page has gone past the left edge.
        for (moved in listOf(0f, -40f, -60f, -200f, -900f)) shown(documents.getValue("page"), change = { it.view.zoom(3f, Offset(700f, 400f)); it.view.pan(Offset(300f - it.view.origin.x + moved + 60f, 0f)) }) { doc, pixels ->
            val ruler = if (doc.view.origin.x < 284 + 72) 284 else (doc.view.origin.x - 72).toInt()
            val white = (BAR + 60 until HEIGHT - 60 step 11).count { y -> (ruler + 1 until ruler + 55).any { pixels.white(it, y) } }
            assertEquals(0, white, "the page starts at ${doc.view.origin.x}")
        }
    }

    @Test
    fun aFittedPageStandsAboveTheActionBarAndBesideTheRulers() {
        for (name in listOf("page", "sheet", "kirigami")) shown(documents.getValue(name)) { doc, _ ->
            val paper = if (name == "sheet") doc.document.sheet else doc.page.size
            val bottom = doc.view.origin.y + paper.height.mm * doc.view.scale
            assertTrue(bottom <= HEIGHT - BAR - 66, "$name ends at $bottom")
            assertTrue(doc.view.origin.x >= 284 + 72, "$name starts at ${doc.view.origin.x}")
        }
    }

    @Test
    fun aKirigamiMakesRoomForItsFoldedView() = shown(documents.getValue("kirigami")) { doc, _ ->
        assertEquals(284f + 72f, doc.view.origin.x)
    }

    @Test
    fun aNoticeStandsOverThePageAndThePanels() {
        // The words are long enough to reach the panels at both sides.
        val notice = ExportNotice("Exported Untitled.pdf", "The picture could not be read and was left out. ".repeat(6))
        for ((name, document) in documents) shown(document, change = { it.view.zoom(6f, Offset(700f, 400f)); it.notice = notice }) { _, pixels ->
            val covered = (WIDTH / 2 - 330..WIDTH / 2 + 330 step 5).count { pixels.white(it, BAR + 14) }
            assertEquals(0, covered, "$name: the page lies over the notice")
        }
    }

    @Test
    fun aPageThatWasMovedStaysWhereItIs() = shown(documents.getValue("page"), change = { it.view.pan(Offset(-50f, 0f)) }) { doc, _ ->
        assertFalse(doc.view.whole)
        doc.fitView()
        assertTrue(doc.view.whole)
    }

    @Test
    fun aDrawingBeingImportedCanBeZoomedAndStaysInItsView() {
        val read = Drawing.read("box.svg", """<svg xmlns="http://www.w3.org/2000/svg" width="120mm" height="90mm" viewBox="0 0 120 90"><g fill="none"><path stroke="red" d="M10 10H110V80H10Z"/><path stroke="blue" d="M40 10V80"/></g></svg>""")
        val importing = Importing("box.svg", read)
        assertTrue(importing.byColour, "one layer in two colours is told apart by its colours")
        shown(PrintDocument.blankPage(), importing) { _, _ ->
            val right = importing.view.origin.x + 120 * importing.view.scale
            assertTrue(right <= WIDTH - 340 - 292, "the drawing ends at $right, under the folded view")
        }
        shown(PrintDocument.blankPage(), importing, change = { importing.view.zoom(5f, Offset(600f, 400f)) }) { _, pixels ->
            assertTrue(importing.view.fitted && !importing.view.whole)
            assertTrue((0 until WIDTH step 3).all { x -> (0 until BAR step 3).all { y -> pixels.red(x, y) } }, "the title bar is covered")
        }
    }
}
