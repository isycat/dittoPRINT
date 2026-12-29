package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.mm
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PdfTest {
    private val bitter = FontFile(File("../print-fonts/Bitter-400.ttf").readBytes())

    private fun rgb(argb: Int) = argb and 0xFFFFFF

    @Test
    fun theFontFileIsRead() {
        assertEquals(1000, bitter.unitsPerEm)
        assertTrue(bitter.glyph('A'.code) > 0)
        assertEquals(0, bitter.glyph(0x10FFFF))
        assertTrue(bitter.width("Card night", 10.0) > 30)
        assertTrue(bitter.name.startsWith("Bitter"))
    }

    @Test
    fun shapesPicturesAndTextAreWhereTheyWerePut() {
        val pdf = Pdf("Card night")
        val page = pdf.page(210.mm, 297.mm)
        page.rect(0.0, 0.0, 210.0, 80.0)
        page.fill(Ink(0x5B2A86))
        page.save()
        page.rotate(90.0, 100.0, 150.0)
        page.rect(90.0, 145.0, 20.0, 10.0)
        page.fill(Ink(0x00AA00))
        page.restore()
        // A picture two pixels wide: red at the left, blue at the right and half clear.
        val picture = pdf.image(Pixels(2, 1, byteArrayOf(255.toByte(), 0, 0, 255.toByte(), 0, 0, 255.toByte(), 128.toByte())))
        page.image(picture, 20.0, 200.0, 40.0, 20.0)
        val font = pdf.font(bitter)
        page.text(font, 48.0, Ink(0xFFFFFF), 30.0, 50.0, "Card night")
        page.text(font, 12.0, Ink(0x222222), 20.0, 120.0, "Entry – one player é")
        pdf.page(100.mm, 50.mm, trim = Rect(3.mm, 3.mm, 94.mm, 44.mm))

        Loader.loadPDF(pdf.toByteArray()).use { read ->
            assertEquals(2, read.numberOfPages)
            assertEquals(595.28f, read.getPage(0).mediaBox.width, 0.01f)
            assertEquals(841.89f, read.getPage(0).mediaBox.height, 0.01f)
            assertEquals(266.46f, read.getPage(1).trimBox.width, 0.01f)
            assertEquals("Card night", read.documentInformation.title)
            val text = PDFTextStripper().getText(read)
            assertTrue("Card night" in text, text)
            assertTrue("Entry – one player é" in text, text)
            // One pixel to the millimetre.
            val image = PDFRenderer(read).renderImageWithDPI(0, 25.4f)
            assertEquals(0x5B2A86, rgb(image.getRGB(5, 5)))
            assertEquals(0xFFFFFF, rgb(image.getRGB(5, 100)))
            // The box turned a quarter is higher than wide.
            assertEquals(0x00AA00, rgb(image.getRGB(100, 142)))
            assertEquals(0xFFFFFF, rgb(image.getRGB(108, 150)))
            assertEquals(0xFF0000, rgb(image.getRGB(25, 210)))
            val blue = rgb(image.getRGB(55, 210))
            assertTrue(blue and 0xFF == 0xFF && (blue shr 16) in 0x70..0x90, blue.toString(16))
            // The white heading has ink in it.
            assertTrue((30..150).any { x -> (20..50).any { y -> rgb(image.getRGB(x, y)) == 0xFFFFFF } })
        }
    }

    @Test
    fun layersAreNamedForTheReader() {
        val pdf = Pdf()
        val cut = pdf.layer("Cut")
        val page = pdf.page(50.mm, 50.mm)
        page.begin(cut)
        page.roundRect(5.0, 5.0, 40.0, 40.0, 3.0)
        page.stroke(Ink(0xE6007E), 0.5, listOf(2.0, 1.0))
        page.end()
        Loader.loadPDF(pdf.toByteArray()).use { read ->
            assertEquals(listOf("Cut"), read.documentCatalog.ocProperties.groupNames.toList())
            // Ten pixels to the millimetre; 24 mm along the top edge is inside a dash.
            val image = PDFRenderer(read).renderImageWithDPI(0, 254f)
            assertEquals(0xE6007E, rgb(image.getRGB(240, 50)))
        }
    }

    @Test
    fun largePicturesAreAveragedDown() {
        val pixels = Pixels(4, 2, ByteArray(32) { if (it % 4 == 0) (if (it / 4 % 2 == 0) 200 else 100).toByte() else 255.toByte() })
        val half = pixels.atMost(2, 1)
        assertEquals(2, half.width)
        assertEquals(1, half.height)
        assertEquals(150, half.rgba[0].toInt() and 0xFF)
    }
}
