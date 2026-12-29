package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.PanelPlaces
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.geometry.Rect
import com.isycat.compose.ditto.Edge
import com.isycat.compose.ditto.PanelSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.PrintDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SetupColumnTest {
    /** Panels taller than the window leave the button whole and in sight. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test
    fun theButtonsStayInALowWindow() {
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        var top = -1f
        var bottom = -1f
        val scene = ImageComposeScene(400, 600, Density(1f)) {
            Box(Modifier.width(400.dp).height(600.dp)) {
                SetupBeside(Setup("", listOf(SETUP_SIZE, SETUP_BOARD).map { key -> PanelSpec(key, key) { Box(Modifier.width(280.dp).height(500.dp)) } }, {}) {
                    Box(Modifier.width(120.dp).height(40.dp).onGloballyPositioned {
                        top = it.boundsInRoot().top
                        bottom = it.boundsInRoot().bottom
                    })
                }) {}
            }
        }
        try {
            scene.render()
            assertEquals(40f, bottom - top)
            assertTrue(bottom <= 600f, "the button ends at $bottom in a window 600 high")
        } finally {
            scene.close()
        }
    }

    /** The column's free edge sizes it between its least and its most, and a double press puts it back. */
    @Test
    fun itsEdgeSizesIt() {
        val doc = started()
        val places = setupPlaces.panels
        places.putBack()
        val screen = Driven(1400, 900) { SetupBeside(kirigamiSetup(doc, {}, {})) {} }
        try {
            fun edge() = Offset(1392f - places.width(Edge.Right).value, 200f)
            screen.drag(edge(), Offset(-100f, 0f))
            assertEquals(408f, places.width(Edge.Right).value)
            screen.drag(edge(), Offset(-600f, 0f))
            assertEquals(560f, places.width(Edge.Right).value)
            screen.drag(edge(), Offset(600f, 0f))
            assertEquals(220f, places.width(Edge.Right).value)
            screen.click(edge(), twice = true)
            assertEquals(308f, places.width(Edge.Right).value)
        } finally {
            screen.close()
            places.putBack()
        }
    }

    /** One carried to the other side stands there, in the window, and none is lost. */
    @Test
    fun aPanelCarriedToTheOtherSideStaysInSight() {
        val places = setupPlaces.panels
        places.putBack()
        var pressed = 0
        val screen = Driven(1400, 900) { SetupBeside(customSizeSetup(CustomSize(true), {}, { pressed++ })) {} }
        try {
            screen.drag(Offset(1200f, 32f), Offset(-1140f, 0f))
            assertTrue(places.docked(Edge.Left, listOf(SETUP_CUSTOM)))
            // Its close button is there to be pressed: 16 from the window's edge, before the fold arrow.
            screen.click(Offset(10f + places.width(Edge.Left).value - 54f, 34f))
            assertEquals(1, pressed)
        } finally {
            screen.close()
            places.putBack()
        }
    }

    /** Enter creates as the setup appears, and after a number that was typed: that number is kept first. */
    @Test
    fun enterCreates() {
        val size = CustomSize(true)
        var made = 0
        val screen = Driven(1400, 900) { SetupBeside(customSizeSetup(size, { made++ }, {})) {} }
        try {
            screen.key(Key.Enter)
            assertEquals(1, made)
            val width = screen.numbers.first { it.name == "Width" }
            assertTrue(screen.type(width.box.center, "77"))
            assertEquals(77.0, screen.numbers.first { it.name == "Width" }.number)
            assertEquals(1, made, "the first Enter keeps the number")
            screen.key(Key.Enter)
            assertEquals(2, made)
        } finally {
            screen.close()
        }
    }

    private fun started() = PrintDoc(
        HeldContext(HeldFiles(mutableMapOf()), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)),
        toolkit.files.FilePath.of("/Untitled.dittoprint"), PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX)), untitled = true,
    )

    /** The start page's setup in a window of 1400 by 900, and where the text of its board's row stands. */
    private fun onScreen(places: PanelPlaces, test: (Driven, board: () -> Rect) -> Unit) {
        val doc = started()
        var board = Rect.Zero
        val screen = Driven(1400, 900) {
            val setup = kirigamiSetup(doc, {}, {})!!
            // The board's panel tells where it is drawn.
            val told = setup.panels.map { panel -> if (panel.key != SETUP_BOARD) panel else PanelSpec(panel.key, panel.title) { Box(Modifier.fillMaxWidth().height(60.dp).onGloballyPositioned { board = it.boundsInRoot() }) } }
            SetupBeside(Setup(doc, told, setup.onCreate, setup.go), places = places) {}
        }
        try {
            screen.frames()
            test(screen) { board }
        } finally {
            screen.close()
        }
    }

    /** The heading of the board's panel, over its content. */
    private fun heading(board: Rect) = Offset(board.left + 100f, board.top - 24f)

    /** The board's panel goes to either side by its heading, or free over the page, stays whole on screen, and stands there again at the next start. */
    @Test
    fun aPanelGoesToEachSideAndStaysOnScreen() {
        val window = Rect(0f, 0f, 1400f, 900f)
        val places = setupPlaces(null)
            onScreen(places) { screen, board ->
                for (to in listOf(Offset(120f, 100f), Offset(1300f, 700f), Offset(700f, 400f), Offset(120f, 600f))) {
                    val from = heading(board())
                    screen.drag(from, to - from)
                    screen.frames()
                    val now = board()
                    assertTrue(now.width > 150f && now.height > 50f && window.contains(now.topLeft) && window.contains(now.bottomRight - Offset(1f, 1f)), "dragged to $to it stands at $now")
                    if (to.x < 200f) assertTrue(now.right < 400f && places.docked(Edge.Left, listOf(SETUP_BOARD)), "it is not at the left: $now")
                    if (to.x > 1200f) assertTrue(now.left > 1000f && places.docked(Edge.Right, listOf(SETUP_BOARD)), "it is not at the right: $now")
                }
            }
            // Shown again, as at the next start.
            onScreen(setupPlaces(places.saved)) { _, board -> assertTrue(board().left in 0f..100f && board().width > 150f, "it came back at ${board()}") }
    }

    /** A place kept while the panels were only as wide as their column is on screen again: at the left, and free with a place left of it. */
    @Test
    fun aPlaceKeptOffScreenComesBack() {
        for (kept in listOf("Left|||false||$SETUP_BOARD|$SETUP_BOARD", "Right|-900.0|300.0|false||$SETUP_BOARD|$SETUP_BOARD")) {
            onScreen(setupPlaces(kept)) { _, board ->
                val now = board()
                assertTrue(now.width > 150f && now.left > -200f && now.left < 1300f && now.top in 0f..880f, "$kept stands at $now")
            }
        }
    }
}
