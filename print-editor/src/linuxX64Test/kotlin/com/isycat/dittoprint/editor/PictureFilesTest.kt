package com.isycat.dittoprint.editor

import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.model.DataTable
import com.isycat.dittoprint.model.FieldKind
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.PrintDocument
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import kotlin.io.encoding.Base64
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** WebP and AVIF pictures, as files that other programs wrote. */
class PictureFilesTest {
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun decoder() = registerSkikoComposeImplementation()

    private val red = listOf(220, 30, 30)
    private val green = listOf(30, 200, 40)
    private val blue = listOf(30, 50, 220)
    private val yellow = listOf(240, 220, 40)

    /** The colours in the middles of the quarters are [quarters], row by row; null is a clear one. */
    private fun Pixels.shows(name: String, across: Int, down: Int, vararg quarters: List<Int>?) {
        assertEquals(across to down, width to height, name)
        assertEquals(width * height * 4, rgba.size, name)
        quarters.forEachIndexed { index, colour ->
            val at = (height * (1 + 2 * (index / 2)) / 4 * width + width * (1 + 2 * (index % 2)) / 4) * 4
            val seen = rgba.slice(at until at + 4).map { it.toInt() and 0xFF }
            if (colour == null) assertTrue(seen[3] <= 2, "$name, quarter $index is not clear: $seen")
            else assertTrue(seen[3] == 255 && colour.indices.all { abs(seen[it] - colour[it]) <= 8 }, "$name, quarter $index: $seen, not $colour")
        }
    }

    @Test
    fun everyKindIsReadWithItsColoursAndTransparency() = runBlocking {
        for ((name, file) in listOf("WebP" to PictureSamples.WEBP, "lossy WebP" to PictureSamples.WEBP_LOSSY, "AVIF" to PictureSamples.AVIF)) {
            decodePixels(Base64.decode(file)).shows(name, 48, 32, red, green, blue, null)
            val drawn = decodeBitmap(Base64.decode(file)).toPixelMap()
            assertEquals(48 to 32, drawn.width to drawn.height, name)
            assertEquals(0f, drawn[36, 24].alpha, 0.01f, name)
            assertEquals(220 / 255f, drawn[12, 8].red, 0.04f, name)
        }
        decodePixels(Base64.decode(PictureSamples.AVIF_10_BIT)).shows("AVIF of 10 bits", 48, 32, red, green, blue, yellow)
    }

    /** A picture that may still change is copied each time it is drawn, so that panning a page would copy all of its pictures. */
    @Test
    fun aPictureThatWasReadIsNotCopiedWhenDrawn() = runBlocking {
        val whole = decodeBitmap(Base64.decode(PictureSamples.WEBP))
        for (longest in listOf(48, 20)) assertTrue(shrunk(whole, longest).bitmap.asSkiaBitmap().isImmutable, "$longest")
    }

    @Test
    fun anAvifIsTurnedAsItsFileSays() = runBlocking {
        decodePixels(Base64.decode(PictureSamples.AVIF_TURNED)).shows("turned", 32, 48, blue, red, yellow, green)
        decodePixels(Base64.decode(PictureSamples.AVIF_MIRRORED)).shows("mirrored", 48, 32, green, red, yellow, blue)
    }

    @Test
    fun aBrokenFileIsRefused(): Unit = runBlocking {
        val whole = Base64.decode(PictureSamples.AVIF)
        for (size in listOf(12, 40, whole.size / 2, whole.size - 20)) assertFailsWith<IllegalArgumentException>("$size bytes") { decodePixels(whole.copyOf(size)) }
    }

    /** Both are taken wherever pictures are: dropped, pasted and chosen by one list of endings, and named by a table. */
    @Test
    fun bothAreTakenInEverywhere() = runBlocking {
        for (pattern in listOf("*.webp", "*.avif")) assertTrue(pattern in PrintHost.PICTURES, pattern)
        assertEquals(FieldKind.PICTURE, DataTable(listOf("art"), listOf(listOf("a.avif"), listOf("b.WEBP"))).kind("art"))
        val files = HeldFiles(mutableMapOf("/Ember.avif" to Base64.decode(PictureSamples.AVIF), "/Tide.webp" to Base64.decode(PictureSamples.WEBP), "/Bad.avif" to ByteArray(9)))
        val doc = PrintDoc(HeldContext(files, this), FilePath.of("/deck.dittoprint"), PrintDocument.sheet(GridLayout.CARD_SHEET), untitled = false)
        assertTrue(doc.take(listOf("/Ember.avif", "/Tide.webp").map { FilePath.of(it) }))
        repeat(500) { if (doc.document.items.size < 2) delay(10) }
        assertEquals(listOf("Ember", "Tide"), doc.document.items.map { it.name })
        assertEquals(48 to 32, assertNotNull(doc.pictures.of("Ember.avif")).let { it.pixelWidth to it.pixelHeight })
        assertNull(doc.notice)
        doc.take(listOf(FilePath.of("/Bad.avif")))
        repeat(500) { if (doc.notice == null) delay(10) }
        assertTrue(assertNotNull(doc.notice).failed, "a file that is no picture is passed over in silence")
    }
}
