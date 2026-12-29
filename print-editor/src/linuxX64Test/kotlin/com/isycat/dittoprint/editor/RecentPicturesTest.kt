package com.isycat.dittoprint.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.Kirigami
import com.isycat.dittoprint.model.KirigamiPreset
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.editormodule.Log
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.files.FileProblem
import toolkit.files.FileStore
import toolkit.files.systemFiles
import kotlin.math.abs
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecentPicturesTest {
    /** Files of the given names, wherever they are looked for. */
    private class Files(private val held: Map<String, ByteArray>) : FileStore by systemFiles {
        override suspend fun read(file: FilePath): ByteArray = held[file.name] ?: throw FileProblem("There is no $file")
    }

    private class Context(override val files: FileStore, override val scope: CoroutineScope) : DocumentContext {
        override val log = Log()
        override fun show(document: EditorDocument) {}
        override fun close(document: EditorDocument) {}
        override fun <T : Any> shared(type: KClass<T>, make: () -> T): T = make()
    }

    private fun redPng(width: Int, height: Int): ByteArray {
        val png = PngWriter(width, height, alpha = true, pixelsPerMetre = 11811)
        png.rows(ByteArray(width * height * 4) { if (it % 4 == 0 || it % 4 == 3) -1 else 0 }, height)
        return png.end()
    }

    /** A sheet shows its paper and its cards in the middle of the card; a picture that is gone leaves its place empty. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test
    fun aSheetShowsItsCards() = runBlocking {
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        val density = Density(1f)
        var document = PrintDocument.sheet()
        for (name in listOf("a.png", "gone.png")) document = document.addingItem { GridItem(it, name, listOf(LayerImage("color", name))) }.first
        val doc = PrintDoc(Context(Files(mapOf("a.png" to redPng(630, 880))), this), FilePath.of("/none/Deck.dittoprint"), document, untitled = false)
        val pixels = doc.cardPicture(TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr), density).toPixelMap()

        assertEquals(232 to 130, pixels.width to pixels.height)
        assertEquals(0f, pixels[5, 65].alpha, "nothing beside the sheet")
        // A4 as high as the card less its air: 102 pixels for 297 mm.
        val scale = 102f / 297
        val places = document.grid!!.cells(document.sheet)
        fun middleOf(cell: Int) = places[cell].centre.let { pixels[(116 + (it.x.mm - 105) * scale).toInt(), (14 + it.y.mm * scale).toInt()] }
        assertEquals(Color.Red, middleOf(0), "the card")
        assertEquals(Color.White, middleOf(1), "the card whose picture is gone")
    }

    /** A folded box is whole on its card, in the middle, whatever its shape. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test
    fun aFoldedBoxFitsItsCard() = runBlocking {
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        val density = Density(1f)
        for (preset in listOf(KirigamiPreset.TUCK_BOX, KirigamiPreset.MAILER, KirigamiPreset.LETTER_FOLD)) {
            val doc = PrintDoc(Context(Files(emptyMap()), this), FilePath.of("/none/Box.dittoprint"), PrintDocument.kirigami(Kirigami(preset)), untitled = false)
            val pixels = doc.cardPicture(TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr), density).toPixelMap()
            val rows = (0 until 130).filter { y -> (0 until 232).any { pixels[it, y].alpha > 0.5f } }
            val columns = (0 until 232).filter { x -> (0 until 130).any { pixels[x, it].alpha > 0.5f } }
            assertTrue(rows.first() >= 13 && rows.last() <= 116 && columns.first() >= 13 && columns.last() <= 218, "$preset is whole: $rows $columns")
            assertTrue(abs(rows.first() - (129 - rows.last())) <= 2 && abs(columns.first() - (231 - columns.last())) <= 2, "$preset is in the middle")
        }
    }
}
