package com.isycat.dittoprint.editor

import com.isycat.dittoprint.export.DocumentPdf
import com.isycat.dittoprint.export.ExportSource
import com.isycat.dittoprint.export.FontFile
import com.isycat.dittoprint.export.Larger
import com.isycat.dittoprint.export.PdfOptions
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.export.PrintOptions
import com.isycat.dittoprint.export.SetLine
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.ShapeKind
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import com.isycat.dittoprint.model.mm
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.runBlocking
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class RasterSheetsTest {
    private fun file(path: String): ByteArray {
        val from = checkNotNull(listOf(path, "../$path").firstNotNullOfOrNull { fopen(it, "rb") }) { "$path is not there" }
        val out = ArrayList<Byte>()
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val count = buffer.usePinned { fread(it.addressOf(0), 1u, buffer.size.toULong(), from) }.toInt()
            if (count <= 0) break
            for (index in 0 until count) out += buffer[index]
        }
        fclose(from)
        return out.toByteArray()
    }

    private val bitter = FontFile(file("print-fonts/Bitter-400.ttf"))

    private val source = object : ExportSource {
        override suspend fun pixels(source: String): Pixels? = Pixels(40, 20, ByteArray(40 * 20 * 4) { if (it % 4 == 0 || it % 4 == 3) 0xFF.toByte() else 0 }).takeIf { source == "red.png" }
        override fun font(style: TextStyle): FontFile? = bitter
        override fun lines(frame: TextFrame): List<SetLine> = listOf(SetLine(frame.text, Length.ZERO, 10.mm, Length(bitter.width(frame.text, frame.style.sizePt) * 25.4 / 72)))
    }

    private fun page(): PrintDocument {
        val document = PrintDocument.blankPage()
        val things = listOf(
            Shape("a", "Band", "color", Rect((-5).mm, (-5).mm, 220.mm, 45.mm), fill = Ink(0x5B2A86)),
            Shape("b", "Ticket outline", "cut", Rect(20.mm, 100.mm, 60.mm, 40.mm), kind = ShapeKind.ROUNDED_RECTANGLE, cornerRadius = 4.mm),
            Picture("c", "Red", "color", Rect(100.mm, 100.mm, 40.mm, 20.mm), source = "red.png"),
            Shape("d", "Half", "color", Rect(100.mm, 150.mm, 40.mm, 20.mm), fill = Ink(0x0000FF, 0.5)),
            TextFrame("e", "Heading", "color", Rect(20.mm, 50.mm, 150.mm, 20.mm), text = "Card night", style = TextStyle(sizePt = 24.0)),
        )
        return document.withPage(document.pages.first().copy(objects = things))
    }

    /** The sheets of [job] as pictures at [dpi], each whole, with the bands that made it. */
    private fun sheets(job: PrintOptions, dpi: Double, rows: Int): List<Pixels> {
        val made = ArrayList<Pixels>()
        val out = RasterSheets(dpi, rows) { band ->
            if (band.top == 0) made += Pixels(band.width, band.height, ByteArray(band.width * band.height * 4))
            band.pixels.rgba.copyInto(made.last().rgba, band.top * band.width * 4)
        }
        runBlocking { DocumentPdf(page(), PdfOptions(cropMarks = false), source, out).print(job) }
        out.finish()
        return made
    }

    private fun Pixels.at(x: Double, y: Double, dpi: Double): Int {
        val at = ((y * dpi / 25.4).toInt() * width + (x * dpi / 25.4).toInt()) * 4
        return ((rgba[at].toInt() and 0xFF) shl 16) or ((rgba[at + 1].toInt() and 0xFF) shl 8) or (rgba[at + 2].toInt() and 0xFF)
    }

    /** A sheet for a printer that takes pictures holds what the PDF of the same job holds, where the PDF has it. */
    @Test
    fun aSheetIsDrawnAsThePdfIs() {
        val dpi = 72.0
        val sheet = sheets(PrintOptions(), dpi, 64).single()
        assertEquals(595, sheet.width)
        assertEquals(842, sheet.height)
        // The printer's blank edge, the band, the paper, the picture, the half clear shape over white, the cut line's colour.
        assertEquals(0xFFFFFF, sheet.at(1.5, 20.0, dpi))
        assertEquals(0x5B2A86, sheet.at(60.0, 30.0, dpi))
        assertEquals(0xFFFFFF, sheet.at(60.0, 45.0, dpi))
        assertEquals(0xFF0000, sheet.at(120.0, 110.0, dpi))
        val half = sheet.at(120.0, 160.0, dpi)
        assertTrue((half shr 16) in 0x7E..0x81 && half and 0xFF == 0xFF, half.toString(16))
        // The heading's letters are dark ink within its line and nowhere under it.
        val ink = (20..70).count { x -> (52..60).any { y -> sheet.at(x.toDouble(), y.toDouble(), dpi) and 0xFF < 0xC0 } }
        assertTrue(ink in 12..45, "letters over $ink of 51 mm")
        assertTrue((20..170).none { x -> sheet.at(x.toDouble(), 66.0, dpi) != 0xFFFFFF })
    }

    /** A sheet drawn in bands is the same picture as one drawn whole, to within what no eye sees. */
    @Test
    fun bandsMakeTheSamePictureAsOne() {
        val whole = sheets(PrintOptions(), 100.0, 5000).single()
        val banded = sheets(PrintOptions(), 100.0, 37).single()
        val apart = whole.rgba.indices.filter { whole.rgba[it] != banded.rgba[it] }
        val most = apart.maxOfOrNull { kotlin.math.abs((whole.rgba[it].toInt() and 0xFF) - (banded.rgba[it].toInt() and 0xFF)) } ?: 0
        // Where an edge crosses a pixel, its share of the pixel is rounded once for each band.
        assertTrue(most <= 3 && apart.size < whole.rgba.size / 1000, "${apart.size} values apart by up to $most")
    }

    /** A poster on tiles gives one picture for each tile. */
    @Test
    fun aPosterGivesAPictureForEachTile() {
        val job = PrintOptions(width = 400.mm, larger = Larger.TILES)
        val tiles = sheets(job, 36.0, 512)
        assertEquals(job.layout(page().pages.first().size).tiles.size, tiles.size)
        assertTrue(tiles.size > 1)
    }
}
