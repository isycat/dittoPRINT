package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.read.Drawing
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Two fingers on a page, a sheet and a folded view, on a phone and on a wide screen. */
class TouchTest {
    @AfterTest
    fun panelsShow() {
        editorPlaces.room.fit(narrow = false)
        editorPlaces.panels.hidden = false
    }

    private fun shown(document: PrintDocument, folded: Boolean = false, wide: Int = 412, test: suspend Driven.(PrintDoc) -> Unit) = runBlocking {
        lateinit var doc: PrintDoc
        val screen = Driven(wide, 859) { scope ->
            val made = remember { PrintDoc(HeldContext(HeldFiles(mutableMapOf()), scope), FilePath.of("/a.dittoprint"), document, untitled = true).also { doc = it; it.folded.main = folded } }
            PrintEditor(made, Modifier.fillMaxSize())
        }
        try {
            screen.frames(20)
            screen.test(doc)
        } finally {
            screen.close()
        }
    }

    private val deck = PrintDocument.sheet().copy(items = listOf("Ember", "Grove", "Tide", "Dune", "Dusk").map { GridItem(it, it) }, nextId = 100)
    private val at = Offset(206f, 380f)
    private fun near(expected: Offset, actual: Offset, why: String) = assertTrue((expected - actual).getDistance() < 0.5f, "$why: $expected, not $actual")

    @Test
    fun aPinchZoomsAboutTheFingersOnAPhone() {
        for (document in listOf(PrintDocument.blankPage(), deck)) shown(document) { doc ->
            val held = doc.view.toPage(at)
            val scale = doc.view.scale
            pinch(at, 40f, 100f)
            assertEquals(2.5f, doc.view.scale / scale, 0.01f, "as much larger as the fingers went apart")
            near(at, doc.view.toView(held), "what was between the fingers stays there")
            pinch(at, 100f, 40f)
            assertEquals(scale, doc.view.scale, 0.01f)
            near(at, doc.view.toView(held), "it goes back")
        }
    }

    @Test
    fun aSecondFingerZoomsAfterTheFirstHasRested() = shown(deck) { doc ->
        val scale = doc.view.scale
        fingers(listOf(at - Offset(40f, 0f)))
        rest(400)
        fingers(listOf(at - Offset(40f, 0f), at + Offset(40f, 0f)))
        for (by in listOf(60f, 80f)) fingers(listOf(at - Offset(by, 0f), at + Offset(by, 0f)))
        fingers(emptyList())
        assertEquals(2f, doc.view.scale / scale, 0.01f)
    }

    @Test
    fun aSecondFingerZoomsWhileAToolDrawsAndDrawsNothing() = shown(PrintDocument.blankPage()) { doc ->
        doc.pick(ToolKind.RECTANGLE)
        frames()
        val scale = doc.view.scale
        pinch(at, 40f, 80f)
        assertEquals(2f, doc.view.scale / scale, 0.01f)
        assertTrue(doc.page.objects.isEmpty(), "nothing is drawn")
    }

    @Test
    fun theFingerLeftOfTwoScrollsOnWithoutAJump() = shown(PrintDocument.blankPage()) { doc ->
        val first = at - Offset(50f, 0f)
        fingers(listOf(first))
        fingers(listOf(first, at + Offset(50f, 0f)))
        fingers(listOf(first, at + Offset(70f, 0f)))
        val before = doc.view.origin
        val scale = doc.view.scale
        fingers(listOf(first))
        near(before, doc.view.origin, "letting one go moves nothing")
        fingers(listOf(first + Offset(0f, 30f)))
        near(before + Offset(0f, 30f), doc.view.origin, "the other scrolls")
        assertEquals(scale, doc.view.scale)
        fingers(emptyList())
    }

    @Test
    fun twoFingersBringTheFoldedViewNearerAndOneTurnsIt() = shown(PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX)), folded = true) { doc ->
        val zoom = doc.folded.zoom
        val turn = doc.folded.turn
        pinch(at, 40f, 80f)
        assertEquals(2.0, doc.folded.zoom / zoom, 0.01)
        assertEquals(turn, doc.folded.turn, "a pinch does not turn it")
        fingers(listOf(at))
        fingers(listOf(at + Offset(30f, 0f)))
        fingers(emptyList())
        assertTrue(turn != doc.folded.turn, "one finger turns it")
    }

    @Test
    fun anImportScrollsAndZoomsAndATapChoosesALine() = runBlocking {
        val square = """<svg xmlns="http://www.w3.org/2000/svg" width="100mm" height="100mm" viewBox="0 0 100 100"><path d="M10 10H90V90H10Z" fill="none" stroke="red"/></svg>"""
        val importing = Importing("a.svg", Drawing.read("a.svg", square))
        val screen = Driven(412, 859) { scope ->
            val doc = remember { PrintDoc(HeldContext(HeldFiles(mutableMapOf()), scope), FilePath.of("/a.dittoprint"), PrintDocument.blankPage(), untitled = true, importing = importing) }
            PrintEditor(doc, Modifier.fillMaxSize())
        }
        try {
            screen.frames(20)
            val view = importing.view
            val scale = view.scale
            screen.pinch(at, 40f, 80f)
            assertEquals(2f, view.scale / scale, 0.01f)
            val from = view.origin
            screen.fingers(listOf(at))
            for (step in 1..5) screen.fingers(listOf(at + Offset(0f, step * 20f)))
            screen.fingers(emptyList())
            assertTrue(view.origin.y > from.y + 60f, "one finger scrolls")
            screen.pinch(at, 80f, 30f)
            val line = importing.drawing.lines.first().points.let { points -> (view.toView(points[0]) + view.toView(points[1])) / 2f }
            screen.fingers(listOf(line))
            screen.fingers(emptyList())
            screen.frames()
            assertEquals(setOf(0), importing.chosen)
        } finally {
            screen.close()
        }
    }

    @Test
    fun aNarrowViewHidesThePanelsAndKeepsThemForAWideOne() {
        shown(PrintDocument.blankPage()) { assertTrue(editorPlaces.panels.hidden) }
        // Another document in the narrow view, then a wide one.
        shown(deck) { assertTrue(editorPlaces.panels.hidden) }
        shown(deck, wide = 1400) { assertFalse(editorPlaces.panels.hidden) }
        // Hidden by the person: they stay so.
        editorPlaces.panels.hidden = true
        shown(PrintDocument.blankPage()) {}
        shown(PrintDocument.blankPage(), wide = 1400) { assertTrue(editorPlaces.panels.hidden) }
    }

    @Test
    fun aButtonShowsAndHidesThePanelsInANarrowView() = shown(PrintDocument.blankPage()) {
        assertTrue(editorPlaces.panels.hidden)
        fun button(name: String) = nodes.first { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true }.boundsInRoot.center
        click(button("Show panels"))
        assertFalse(editorPlaces.panels.hidden)
        frames(20)
        click(button("Hide panels"))
        assertTrue(editorPlaces.panels.hidden)
    }
}
