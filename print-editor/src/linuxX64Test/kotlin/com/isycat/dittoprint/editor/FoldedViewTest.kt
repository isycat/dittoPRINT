package com.isycat.dittoprint.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.compose.ditto.DarkColors
import com.isycat.compose.ditto.DittoColors
import com.isycat.compose.ditto.GridLook
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
class FoldedViewTest {
    private val wide = 292
    private val high = 336

    private fun picture(preset: KirigamiPreset, look: FoldedLook, art: Boolean = false): ByteArray {
        registerSkikoComposeImplementation()
        val bitmap = ImageBitmap(wide, high)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(wide.toFloat(), high.toFloat())) {
            drawFolded(Kirigami(preset).sized().pattern(), preset.lies, Color.White, look, fill = SMALL_FILL, artwork = if (art) ({ drawRect(Color(0xFF3366CC), size = Size(6000f, 6000f)) }) else null)
        }
        return bitmap.plainPixels().rgba
    }

    @Test
    fun theFoldedObjectStaysInTheSmallView() {
        for (preset in KirigamiPreset.entries) for (fold in listOf(0.0, 0.35, 0.72, 0.9, 1.0)) for (turn in listOf(FoldedLook.looking(28.0, 20.0), FoldedLook.looking(200.0, 5.0))) {
            val pixels = picture(preset, FoldedLook().also { it.fold = fold; it.turn = turn })
            fun clear(x: Int, y: Int) = pixels[(y * wide + x) * 4 + 3].toInt() == 0
            assertTrue((0 until wide).all { clear(it, 0) && clear(it, high - 1) } && (0 until high).all { clear(0, it) && clear(wide - 1, it) }, "${preset.label} folded $fold")
            assertTrue((0 until wide * high).any { pixels[it * 4 + 3].toInt() != 0 }, preset.label)
        }
    }

    /** The pixels of a folded object on its ground grid, in [colors]; without the grid for null. */
    private fun ground(look: FoldedLook = FoldedLook(), colors: DittoColors? = DarkColors): ByteArray {
        registerSkikoComposeImplementation()
        val bitmap = ImageBitmap(wide, high)
        val preset = KirigamiPreset.entries.first()
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(wide.toFloat(), high.toFloat())) {
            drawFolded(Kirigami(preset).sized().pattern(), preset.lies, Color.White, look, grid = colors, fill = SMALL_FILL, artwork = null)
        }
        return bitmap.plainPixels().rgba
    }

    @Test
    fun theGridOpacityDrawsNothingAtZeroAndReplacesNoSwitch() {
        try {
            val without = ground(colors = null)
            assertFalse(without.contentEquals(ground()))
            PrintPrefs.chooseGridOpacity(0f)
            assertContentEquals(without, ground())
            PrintPrefs.chooseGridOpacity(1f)
            assertFalse(without.contentEquals(ground()))
            assertContentEquals(without, ground(FoldedLook().also { it.ground = false }))
        } finally {
            PrintPrefs.chooseGridOpacity(GridLook.OPACITY)
        }
    }

    @Test
    fun turningTheViewKeepsTheGroundGrid() {
        // Unfolded it is made smaller at some angles to stay in the view, and the grid's spacing keeps to the zoom there too.
        for (fold in listOf(0.0, 0.72)) for (zoom in listOf(0.3, 1.0, 8.0)) {
            fun look(pitch: Int) = FoldedLook().also { it.fold = fold; it.zoom = zoom; it.turn = FoldedLook.looking(pitch * 4.0, pitch.toDouble()) }
            ground(look(85))
            val before = GroundGrid.builds
            for (pitch in 84 downTo 2 step 2) ground(look(pitch))
            assertEquals(before, GroundGrid.builds, "folded $fold at $zoom")
        }
    }

    @Test
    fun aViewIsMovedAndMadeSmallerOnlyAsFarAsItTakes() {
        val size = Size(200f, 200f)
        assertEquals(Offset(100f, 100f) to 1f, kept(Rect(20f, 20f, 150f, 150f), size, 10f, 1f))
        assertEquals(Offset(100f, 130f) to 1f, kept(Rect(20f, -20f, 150f, 100f), size, 10f, 1f))
        assertEquals(0.5f, kept(Rect(-80f, 20f, 280f, 100f), size, 10f, 1f).second)
        // Brought nearer, it keeps the size asked for.
        assertEquals(Offset(100f, 100f) to 1f, kept(Rect(-80f, -80f, 280f, 280f), size, 10f, 2f))
    }
}
