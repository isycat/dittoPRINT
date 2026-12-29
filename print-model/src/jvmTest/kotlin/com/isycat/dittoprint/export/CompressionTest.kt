package com.isycat.dittoprint.export

import java.io.ByteArrayInputStream
import java.util.zip.InflaterInputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CompressionTest {
    private fun inflate(bytes: ByteArray) = InflaterInputStream(ByteArrayInputStream(bytes)).readBytes()

    @Test
    fun whatIsCompressedInflatesToTheSame() {
        val random = Random(7)
        val cases = listOf(
            ByteArray(0), byteArrayOf(1), "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa".encodeToByteArray(),
            "The quick brown fox jumps over the lazy dog. The quick brown fox.".encodeToByteArray(), random.nextBytes(70_000),
            ByteArray(300_000) { (it / 1000).toByte() }, ByteArray(2_500_000) { ((it % 97) * (it / 4096 % 5)).toByte() },
        )
        for (case in cases) assertContentEquals(case, inflate(Zlib.compress(case)))
    }

    @Test
    fun flatDataGetsMuchSmaller() {
        assertTrue(Zlib.compress(ByteArray(1_000_000)).size < 10_000)
    }

    @Test
    fun piecesCompressedApartMakeOneStream() {
        val random = Random(3)
        val parts = listOf(ByteArray(200_000), random.nextBytes(70_001), byteArrayOf(5), "abcabcabc".encodeToByteArray(), ByteArray(65_521) { -1 })
        val out = Bytes()
        Zlib(out).apply {
            parts.forEachIndexed { index, part -> if (index == 3) write(part) else add(Zlib.piece(part)) }
            end()
        }
        // The reader checks the stream's sum.
        assertContentEquals(parts.reduce(ByteArray::plus), inflate(out.toByteArray()))
    }

    @Test
    fun aPngPackedSideBySideReadsBack() = runBlocking {
        val width = 50
        val height = PngWriter.STRIP * 5 + 7
        // Clear strips, one that is clear in part, and strips with pixels.
        val pixels = ByteArray(width * height * 4) { if (it / 4 / width in PngWriter.STRIP * 2 + 9 until PngWriter.STRIP * 4) ((it * 31) xor (it / 7) or 1).toByte() else 0 }
        val png = PngWriter(width, height, alpha = true)
        var row = 0
        while (row < height) {
            val count = minOf(30, height - row)
            png.rows(pixels, count, row * width * 4)
            row += count
            if (png.full > 1) png.pack()
        }
        val image = ImageIO.read(ByteArrayInputStream(png.end()))
        val raster = image.raster.getPixels(0, 0, width, height, null as IntArray?)
        assertContentEquals(IntArray(pixels.size) { pixels[it].toInt() and 0xFF }, raster)
    }

    @Test
    fun aPngWrittenInStripsReadsBack() {
        val width = 37
        val height = 23
        val pixels = ByteArray(width * height * 4) { ((it * 31) xor (it / 7)).toByte() }
        val png = PngWriter(width, height, alpha = true, pixelsPerMetre = 11811)
        var row = 0
        while (row < height) {
            val count = minOf(5, height - row)
            png.rows(pixels, count, row * width * 4)
            row += count
        }
        val image = ImageIO.read(ByteArrayInputStream(png.end()))
        assertEquals(width, image.width)
        assertEquals(height, image.height)
        for (y in 0 until height) for (x in 0 until width) {
            val at = (y * width + x) * 4
            val argb = image.getRGB(x, y)
            assertEquals(pixels[at].toInt() and 0xFF, (argb shr 16) and 0xFF)
            assertEquals(pixels[at + 1].toInt() and 0xFF, (argb shr 8) and 0xFF)
            assertEquals(pixels[at + 2].toInt() and 0xFF, argb and 0xFF)
            assertEquals(pixels[at + 3].toInt() and 0xFF, argb ushr 24)
        }
    }
}
