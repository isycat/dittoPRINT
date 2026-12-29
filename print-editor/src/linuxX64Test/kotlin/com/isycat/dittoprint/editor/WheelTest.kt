package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.PrintDocument
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.files.systemFiles
import toolkit.files.walk
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How far the wheel scrolls and zooms the page and the folded view. */
class WheelTest {
    private val middle = Offset(700f, 450f)

    private fun shown(document: PrintDocument, folded: Boolean = false, test: Driven.(PrintDoc) -> Unit) {
        lateinit var doc: PrintDoc
        val screen = Driven { scope ->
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

    private fun near(expected: Offset, actual: Offset) = assertTrue((expected - actual).getDistance() < 0.01f, "$expected, not $actual")

    @Test
    fun aNotchScrollsThePageByAStepAndPartOfOneByAsMuchLess() = shown(PrintDocument.blankPage()) { doc ->
        val from = doc.view.origin
        wheel(middle, Offset(0f, 1f))
        near(from + Offset(0f, -48f), doc.view.origin)
        wheel(middle, Offset(0.5f, 0.25f))
        near(from + Offset(-24f, -60f), doc.view.origin)
        wheel(middle, Offset(0f, 1f), shift = true)
        near(from + Offset(-72f, -60f), doc.view.origin)
        // As a browser gives a turn with Shift.
        wheel(middle, Offset(1f, 0f), shift = true)
        near(from + Offset(-120f, -60f), doc.view.origin)
    }

    @Test
    fun aNotchWithCtrlZoomsByAStepAndPartOfOneByAsMuchLess() = shown(PrintDocument.blankPage()) { doc ->
        val from = doc.view.scale
        wheel(middle, Offset(0f, -1f), ctrl = true)
        assertEquals(1.15f, doc.view.scale / from, 0.001f)
        wheel(middle, Offset(0f, 0.9f), ctrl = true)
        assertEquals(1.15f.pow(0.1f), doc.view.scale / from, 0.001f)
    }

    @Test
    fun theFoldedViewZoomsByHowFarTheWheelTurned() = shown(PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX)), folded = true) { doc ->
        val from = doc.folded.zoom
        wheel(middle, Offset(0f, -0.1f))
        assertEquals(1.1.pow(0.1), doc.folded.zoom / from, 0.0001)
    }

    /** `scrollDelta` is notches on a desktop but pixels in a browser: `wheelNotches()` is notches in both. */
    @Test
    fun nothingReadsTheWheelInWhatEachPlatformCountsItIn() = runBlocking {
        val sources = systemFiles.walk(FilePath.of("src")).filter { it.path.text.endsWith(".kt") && "Main/" in it.path.text }
        assertTrue(sources.size > 20, "the sources were not found")
        val reading = sources.filter { "scrollDelta" in systemFiles.read(it.path).decodeToString() }
        assertEquals(emptyList(), reading.map { it.path.text })
    }
}
