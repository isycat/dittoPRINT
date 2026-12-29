package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.isycat.compose.ditto.CubePlace
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.PrintDocument
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.files.Preferences
import toolkit.files.systemFiles
import toolkit.files.walk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The cube over the folded view: a press turns the view, a drag moves the cube. */
class ViewCubeTest {
    private val wide = 1500
    private val high = 900

    private fun folded(test: Driven.(FoldedLook) -> Unit) {
        val made = PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX))
        lateinit var doc: PrintDoc
        val screen = Driven(wide, high) { scope ->
            val shown = remember { PrintDoc(HeldContext(HeldFiles(mutableMapOf()), scope), FilePath.of("/Box.dittoprint"), made, untitled = true).also { doc = it; it.folded.main = true } }
            PrintEditor(shown, Modifier.fillMaxSize())
        }
        try {
            screen.frames(20)
            screen.test(doc.folded)
        } finally {
            screen.close()
            PrintPrefs.attach(null)
        }
    }

    private val Driven.cube: Rect get() = nodes.first { node -> node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("View cube") == true }.boundsInRoot

    /** Near the edge of the view that [place] is at. */
    private fun target(place: CubePlace) = Offset(
        when (place) {
            CubePlace.TopLeft, CubePlace.BottomLeft -> 30f
            CubePlace.Top, CubePlace.Bottom -> wide / 2f
            CubePlace.TopRight, CubePlace.BottomRight -> wide - 30f
        },
        if (place <= CubePlace.TopRight) 60f else high - 60f,
    )

    @Test
    fun aDragMovesTheCubeAndNeverTurnsTheView() = runBlocking {
        val directory = systemFiles.temporaryDirectory("view-cube")
        val store = Preferences(directory.resolve("preferences"))
        PrintPrefs.attach(store)
        folded { look ->
            val turn = look.turn
            val stood = ArrayList<Rect>()
            for (place in listOf(CubePlace.TopLeft, CubePlace.Top, CubePlace.BottomLeft, CubePlace.Bottom, CubePlace.BottomRight, CubePlace.TopRight)) {
                val from = cube.center
                drag(from, target(place) - from)
                frames(30)
                assertEquals(place, PrintPrefs.cube.place)
                assertEquals(turn, look.turn, "$place turned the view")
                assertTrue(cube.left >= 0 && cube.top >= 0 && cube.right <= wide && cube.bottom <= high, "$place: $cube")
                assertFalse(stood.any { it.overlaps(cube) }, "$place is where the cube stood before")
                stood += cube
                PrintPrefs.attach(store)
                assertEquals(place, PrintPrefs.cube.place, "is kept")
            }
        }
        for (entry in systemFiles.walk(directory).asReversed()) systemFiles.delete(entry.path)
        systemFiles.delete(directory)
    }

    @Test
    fun aPressOnTheCubeAndADragInTheViewTurnIt() = folded { look ->
        val turn = look.turn
        click(cube.center)
        frames(60)
        val pressed = look.turn
        assertNotEquals(turn, pressed)
        drag(Offset(wide / 2f, high / 2f), Offset(80f, 20f))
        assertNotEquals(pressed, look.turn)
        assertEquals(CubePlace.TopRight, PrintPrefs.cube.place)
    }
}
