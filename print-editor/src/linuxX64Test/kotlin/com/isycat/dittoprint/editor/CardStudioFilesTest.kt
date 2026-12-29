package com.isycat.dittoprint.editor

import androidx.compose.ui.platform.registerSkikoComposeImplementation
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintFormat
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import kotlin.io.encoding.Base64
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CardStudioFilesTest {
    /** Pictures are decoded only once this is done, whichever test runs first. */
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun decoder() = registerSkikoComposeImplementation()

    private fun card(width: Int, height: Int): ByteArray {
        val png = PngWriter(width, height, alpha = true).apply { rows(ByteArray(width * height * 4) { -1 }, height) }.end()
        val lines = Base64.Mime.encode(png).lines().joinToString("\n") { "    $it" }
        return "version: 1\nlayers:\n- tag: \"Color\"\n  name: \"Ember\"\n  widthPx: $width\n  heightPx: $height\n  png: |-\n$lines\n".encodeToByteArray()
    }

    /** What another program's file became is saved under dittoPRINT's own ending, which is the first the host offers. */
    @Test
    fun aFileBroughtInIsNeverSavedUnderItsOwnEnding() = runBlocking {
        assertEquals(listOf("dittoprint"), PrintType.extensions)
        val box = """<svg xmlns="http://www.w3.org/2000/svg" width="10mm" height="10mm" viewBox="0 0 10 10"><path d="M0 0L9 9" stroke="red"/></svg>"""
        val files = HeldFiles(mutableMapOf("/Ember.cscard" to card(63, 88), "/box.svg" to box.encodeToByteArray()))
        for ((name, made) in listOf("Ember.cscard" to "/Ember.dittoprint", "box.svg" to "/box.dittoprint")) {
            assertTrue(name.substringAfter('.') in PrintType.imports, name)
            val doc = PrintType.open(HeldContext(files, this), FilePath.of("/$name"))
            assertEquals(made to true, doc.file?.text to doc.untitled)
        }
    }

    /** A card file opens as a sheet that shows and exports the picture in it, and goes on doing so when it is saved in another directory. */
    @Test
    fun aCardOpensAndKeepsItsPictureWhereverItIsSaved() = runBlocking {
        val files = HeldFiles(mutableMapOf("/cards/Ember.cscard" to card(63, 88)))
        val context = HeldContext(files, this)
        val doc = PrintType.open(context, FilePath.of("/cards/Ember.cscard")) as PrintDoc
        val source = doc.document.items.single().images.single().source
        assertEquals("Ember.cscard#0", source)
        doc.pictures.readNow(source)
        assertEquals(63 to 88, assertNotNull(doc.pictures.of(source)).let { it.pixelWidth to it.pixelHeight })
        val beside = doc.snapshot()
        beside.write(files, FilePath.of("/cards/Ember.dittoprint"))
        assertEquals("Ember.cscard#0", saved(files, "/cards/Ember.dittoprint").items.single().images.single().source)
        val away = doc.snapshot()
        away.write(files, FilePath.of("/decks/Ember.dittoprint"))
        away.savedAs(FilePath.of("/decks/Ember.dittoprint"))
        assertEquals("/cards/Ember.cscard#0", saved(files, "/decks/Ember.dittoprint").items.single().images.single().source)
        doc.pictures.reload(source)
        doc.pictures.readNow(source)
        assertNotNull(doc.pictures.of(source), "the open document lost its picture when it was saved elsewhere")
        val above = doc.snapshot()
        above.write(files, FilePath.of("/All.dittoprint"))
        assertEquals("cards/Ember.cscard#0", saved(files, "/All.dittoprint").items.single().images.single().source)
    }

    private fun saved(files: HeldFiles, path: String): PrintDocument = PrintFormat.read(files.held.getValue(path).decodeToString())
}
