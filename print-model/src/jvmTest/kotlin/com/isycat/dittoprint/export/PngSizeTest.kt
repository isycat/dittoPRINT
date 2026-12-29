package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import kotlinx.coroutines.runBlocking
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PngSizeTest {
    /** A soft picture with the grain of a photograph. */
    private fun photo(width: Int, height: Int): Pixels {
        val grain = Random(7)
        val rgba = ByteArray(width * height * 4)
        for (y in 0 until height) for (x in 0 until width) for (channel in 0..3) {
            val value = if (channel == 3) 255 else (128 + 90 * sin(x * 2 * PI / width + channel) * sin(y * 3 * PI / height) + grain.nextInt(-6, 7)).toInt()
            rgba[(y * width + x) * 4 + channel] = value.coerceIn(0, 255).toByte()
        }
        return Pixels(width, height, rgba)
    }

    private class Source(val picture: Pixels) : ExportSource {
        override suspend fun pixels(source: String) = picture
        override fun font(style: TextStyle): FontFile? = null
        override fun lines(frame: TextFrame): List<SetLine> = emptyList()
    }

    /** The size said before an export is near the size of the file, for pictures drawn as large as they are, smaller and larger. */
    @Test
    fun theSizeIsNearTheFiles() : Unit = runBlocking {
        val picture = photo(496, 693)
        val samples = (0 until PngSize.SAMPLES).map { index ->
            val from = ((picture.height - PngSize.ROWS) * (index + 0.5) / PngSize.SAMPLES).toInt() * picture.width * 4
            picture.rgba.copyOfRange(from, from + PngSize.ROWS * picture.width * 4)
        }
        val rate = PngSize.rate(picture.width, samples)
        val document = PrintDocument.sheet().addingItem { GridItem(it, "a", listOf(LayerImage("color", "a"))) }.first
        val cell = document.grid!!.copy(fillGaps = false).cells(document.sheet)[0]
        for (dpi in listOf(100.0, 200.0, 300.0)) {
            val png = SheetPng(document.copy(grid = document.grid!!.copy(fillGaps = false)), 0, setOf("color"), dpi, white = false, source = Source(picture))
            val scale = dpi / 25.4
            val real = png.write().size
            val said = PngSize.bytes(png.width, png.height, listOf(PngSize.Piece(cell.width.mm * scale * cell.height.mm * scale, rate, cell.width.mm * scale / picture.width)))
            assertTrue(said.toDouble() / real in 0.7..1.4, "$said said, $real written at $dpi")
        }
    }

    @Test
    fun sizesAreSaidShortly() {
        assertEquals(listOf("1 KB", "240 KB", "1.2 MB", "84 MB", "1.3 GB"), listOf(20L, 240_300, 1_234_000, 84_200_000, 1_260_000_000).map(PngSize::said))
    }
}
