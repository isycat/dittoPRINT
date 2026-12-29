package com.isycat.dittoprint.export

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.isycat.dittoprint.model.QrCode
import com.isycat.dittoprint.model.merged
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class QrCodeTest {
    /** The text another reader finds in [code], drawn 6 pixels to the module with its quiet zone. */
    private fun read(code: QrCode): String {
        val scale = 6
        val side = (code.size + QrCode.QUIET * 2) * scale
        val pixels = IntArray(side * side) { 0xFFFFFF }
        for ((row, from, length) in code.runs()) {
            for (y in (row + QrCode.QUIET) * scale until (row + QrCode.QUIET + 1) * scale) {
                for (x in (from + QrCode.QUIET) * scale until (from + length + QrCode.QUIET) * scale) pixels[y * side + x] = 0
            }
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))
        return QRCodeReader().decode(bitmap, mapOf(DecodeHintType.CHARACTER_SET to "UTF-8", DecodeHintType.PURE_BARCODE to true)).text
    }

    @Test
    fun aReaderFindsTheTextInEverySize() {
        // Lengths that fall in each of versions 1 to 10, with one block and with several.
        for (length in listOf(1, 14, 15, 26, 42, 62, 84, 106, 122, 152, 180, 213)) {
            val text = "https://example.org/".plus("abcdefghij".repeat(30)).take(length)
            val code = assertNotNull(QrCode.of(text), "length $length")
            assertEquals(text, read(code), "length $length, size ${code.size}")
        }
    }

    @Test
    fun aCodeOnAPageIsReadFromThePdf() = kotlinx.coroutines.runBlocking {
        var document = com.isycat.dittoprint.model.PrintDocument.merge()
        val template = document.pages.first()
        val box = com.isycat.dittoprint.model.Rect(com.isycat.dittoprint.model.Length(60.0), com.isycat.dittoprint.model.Length(24.0), com.isycat.dittoprint.model.Length(26.0), com.isycat.dittoprint.model.Length(26.0))
        document = document.withPage(template.copy(objects = listOf(com.isycat.dittoprint.model.Code("q", "QR", "color", box, text = "https://example.org/guest/«name»"))))
            .copy(merge = document.merge!!.copy(table = com.isycat.dittoprint.model.DataTable(listOf("name"), listOf(listOf("ada-moss")))))
        val source = object : ExportSource {
            override suspend fun pixels(source: String): Pixels? = null
            override fun font(style: com.isycat.dittoprint.model.TextStyle): FontFile? = null
            override fun lines(frame: com.isycat.dittoprint.model.TextFrame): List<SetLine> = emptyList()
        }
        val result = DocumentPdf(document.merged(), PdfOptions(cropMarks = false, bleed = com.isycat.dittoprint.model.Length.ZERO), source).write()
        org.apache.pdfbox.Loader.loadPDF(result.bytes).use { read ->
            val image = org.apache.pdfbox.rendering.PDFRenderer(read).renderImageWithDPI(0, 300f)
            val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
            val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(image.width, image.height, pixels)))
            assertEquals("https://example.org/guest/ada-moss", QRCodeReader().decode(bitmap, mapOf(DecodeHintType.TRY_HARDER to true)).text)
        }
    }

    @Test
    fun theSmallestSizeThatHoldsTheTextIsUsed() {
        assertEquals(21, QrCode.of("Ada Moss")!!.size)
        assertEquals(25, QrCode.of("a".repeat(15))!!.size)
        assertEquals(57, QrCode.of("a".repeat(213))!!.size)
    }

    @Test
    fun lettersOutsideAsciiAreKept() {
        assertEquals("Zoë Ångström, 日本", read(QrCode.of("Zoë Ångström, 日本")!!))
    }

    @Test
    fun anEmptyOrTooLongTextHasNoCode() {
        assertNull(QrCode.of(""))
        assertNull(QrCode.of("a".repeat(214)))
    }
}
