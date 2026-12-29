package com.isycat.dittoprint.editor

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image
import toolkit.files.FilePath
import toolkit.files.systemFiles
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** The icon drawn in code is the one in `icons`, which the Windows program's file and the page wear. */
class ProgramIconTest {
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    @Test
    fun theTileIsTheOneInTheFiles() = SIZES.forEach { same("dittoprint", ProgramIcon.Tile, it) }

    @Test
    fun theMarkIsTheOneInTheFiles() = SIZES.forEach { same("dittoprint-mark", ProgramIcon.Mark, it) }

    private fun same(name: String, icon: Painter, side: Int) {
        val drawn = ImageBitmap(side, side)
        val size = Size(side.toFloat(), side.toFloat())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(drawn), size) { with(icon) { draw(size) } }
        val ours = drawn.toPixelMap()
        val file = Image.makeFromEncoded(runBlocking { systemFiles.read(FilePath.of("../icons/png/$name-$side.png")) }).toComposeImageBitmap().toPixelMap()
        var sum = 0f
        for (y in 0 until side) for (x in 0 until side) {
            val a = ours[x, y]
            val b = file[x, y]
            sum += (abs(a.alpha - b.alpha) + abs(a.red * a.alpha - b.red * b.alpha) + abs(a.green * a.alpha - b.green * b.alpha) + abs(a.blue * a.alpha - b.blue * b.alpha)) / 4
        }
        val mean = sum / (side * side)
        assertTrue(mean < CLOSE, "$name at $side px differs from its file by $mean on average")
    }

    private companion object {
        val SIZES = listOf(16, 20, 24, 32, 48, 256)

        // Edges are smoothed a little differently by the browser that draws the files.
        const val CLOSE = 0.01f
    }
}
