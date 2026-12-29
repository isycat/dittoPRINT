package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.AppliedSettings
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.LayerSettings
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import com.isycat.dittoprint.model.Tone
import com.isycat.dittoprint.model.mm
import com.isycat.dittoprint.model.tone
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Opacity, dots and depth heights, alone and in the files a sheet is exported to. */
class ToneTest {
    private fun filled(width: Int, height: Int, alpha: Int, grey: Int = 255) = Pixels(width, height, ByteArray(width * height * 4) { if (it % 4 == 3) alpha.toByte() else grey.toByte() })

    private fun Pixels.covers() = List(width * height) { rgba[it * 4 + 3].toInt() and 0xFF }

    private class Source(val picture: Pixels) : ExportSource {
        override suspend fun pixels(source: String) = picture
        override fun font(style: TextStyle): FontFile? = null
        override fun lines(frame: TextFrame): List<SetLine> = emptyList()
    }

    private fun sheet(layer: String, vararg own: LayerSettings?): PrintDocument =
        PrintDocument.sheet().let { it.copy(grid = it.grid!!.copy(fillGaps = false), items = own.mapIndexed { index, settings -> GridItem("$index", "$index", listOf(LayerImage(layer, "a", 63, 88, settings = settings))) }) }

    private fun covers(document: PrintDocument, layer: String, picture: Pixels, shrink: Length = Length.ZERO): Pair<List<Int>, Set<Int>> = runBlocking {
        val png = ImageIO.read(ByteArrayInputStream(SheetPng(document, 0, setOf(layer), 254.0, false, Source(picture), shrink).write()))
        val box = document.placed(0).first().box
        val all = List(600 * 860) { png.getRGB((box.x.mm * 10).toInt() + 15 + it % 600, (box.y.mm * 10).toInt() + 10 + it / 600) }
        all.map { it ushr 24 } to all.filter { it ushr 24 == 255 }.map { it and 0xFF }.toSet()
    }

    @Test
    fun tonesBecomeThatShareOfSolidDots() {
        val covers = filled(400, 400, 77).toned(Tone(dot = 0.1.mm), 20.0).covers()
        assertTrue(covers.all { it == 0 || it == 255 })
        assertEquals(0.3, covers.count { it == 255 } / 160000.0, 0.02)
        val thinner = filled(400, 400, 255).toned(Tone(0.4, 0.1.mm), 20.0).covers()
        assertEquals(0.4, thinner.count { it == 255 } / 160000.0, 0.02)
        assertEquals(setOf(64), filled(4, 4, 255).toned(Tone(0.25), 20.0).covers().toSet())
        assertEquals(100, filled(1, 1, 255, 200).toned(Tone(brightness = 0.5), 20.0).rgba[0].toInt())
    }

    @Test
    fun dotsAreAsLargeAsAskedAndSolidPartsKeepTheirEdge() {
        val made = filled(80, 80, 128).toned(Tone(dot = 0.2.mm), 20.0)
        for (y in 0 until 80) for (x in 0 until 80) assertEquals(made.covers()[y / 4 * 4 * 80 + x / 4 * 4], made.covers()[y * 80 + x])
        val half = filled(200, 40, 255).also { for (at in 0 until 8000) if (at % 200 >= 100) it.rgba.fill(0, at * 4, at * 4 + 4) }
        assertContentEquals(half.rgba, half.toned(Tone(dot = 0.1.mm), 20.0).rgba)
    }

    /** What a picture sets wins over its layer, and white is made of dots where neither says otherwise. */
    @Test
    fun aPictureFollowsItsLayerInWhatItDoesNotSet() {
        assertEquals(AppliedSettings(1.0, true, 0.1.mm, 0.3.mm), LayerSettings.NONE.applied(LayerRole.WHITE))
        assertEquals(false, LayerSettings.NONE.applied(LayerRole.COLOR).dither)
        val layer = LayerSettings(0.5, false, height = 0.6.mm)
        assertEquals(AppliedSettings(0.8, false, 0.1.mm, 0.6.mm), (LayerSettings(0.8) over layer).applied(LayerRole.WHITE))
        val document = sheet("depth", null, LayerSettings(height = 0.6.mm))
        assertEquals(listOf(0.5, 1.0), document.items.map { document.tone(it.images[0]).brightness })
    }

    @Test
    fun aSheetsPngHasTheTones() {
        val (white) = covers(sheet("white", null), "white", filled(63, 88, 77))
        assertTrue(white.all { it == 0 || it == 255 })
        assertEquals(0.3, white.count { it == 255 } / white.size.toDouble(), 0.02)
        assertEquals(setOf(128), covers(sheet("color", LayerSettings(0.5)), "color", filled(63, 88, 255)).first.toSet())
        assertEquals(setOf(100), covers(sheet("depth", null, LayerSettings(height = 0.6.mm)), "depth", filled(63, 88, 255, 200)).second)
    }

    /** Ink that is shrunk is shrunk before it is made of dots; the dots themselves would be gone. */
    @Test
    fun shrunkInkKeepsItsDots() {
        val (white) = covers(sheet("white", null), "white", filled(63, 88, 77), 0.2.mm)
        assertTrue(white.all { it == 0 || it == 255 })
        assertEquals(0.3, white.count { it == 255 } / white.size.toDouble(), 0.02)
    }

    /** In a PDF a picture of dots has a pixel for each. */
    @Test
    fun aPdfHasTheTones() = runBlocking {
        val bytes = DocumentPdf(sheet("white", null), PdfOptions(bleed = 0.mm, cropMarks = false), Source(filled(630, 880, 77))).write().bytes
        Loader.loadPDF(bytes).use { read ->
            val objects = read.document.xrefTable.keys.mapNotNull { read.document.getObjectFromPool(it).`object` as? org.apache.pdfbox.cos.COSStream }
            val picture = objects.first { it.getInt("Width") == 630 && it.getInt("Height") == 880 }
            val inks = picture.createInputStream().readBytes().map { it.toInt() and 0xFF }
            assertTrue(inks.all { it == 0 || it == 255 }, inks.toSet().take(8).toString())
            assertEquals(0.3, inks.count { it == 255 } / inks.size.toDouble(), 0.02)
        }
    }
}
