package com.isycat.dittoprint.editor

import androidx.compose.ui.platform.registerSkikoComposeImplementation
import com.isycat.cardstudio.cards.Card
import com.isycat.cardstudio.cards.CardFileType
import com.isycat.cardstudio.cards.CardLayer
import com.isycat.compose.ditto.DittoIcons
import com.isycat.dittoprint.model.LayerSettings
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.editormodule.extension.DocumentContext
import com.isycat.editormodule.extension.EditorDocument
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import toolkit.files.FileStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardFilesTest {
    /** Card files of a line for each face: its name, then its layers, each filled with the byte behind its colon. */
    private object TestCards : CardFileType {
        override val id = "test.cards"
        override val name = "test cards"
        override val icon = DittoIcons.Edit
        override val extensions = listOf("testcard")
        override suspend fun open(context: DocumentContext, file: FilePath): EditorDocument = error("not opened here")
        override suspend fun cards(files: FileStore, file: FilePath): List<Card> = files.read(file).decodeToString().lines().map { line ->
            require(";" in line) { "the test card is empty" }
            val parts = line.split(";")
            Card(parts[0], parts.drop(1).map { layer ->
                object : CardLayer {
                    override val tag = layer.substringBefore(":")
                    override val widthPx = 2803
                    override val heightPx = 3915
                    override suspend fun pixels() = ByteArray(widthPx * heightPx * 4) { layer.substringAfter(":").toByte() }
                }
            })
        }
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun start() {
        registerSkikoComposeImplementation()
        CardFiles.types = listOf(TestCards)
    }

    @AfterTest
    fun end() {
        CardFiles.types = emptyList()
    }

    private val file = FilePath.of("/cards/Moon.testcard")

    /** Each face is a card of the sheet, with the card's layers, at 63 x 88 mm, and exports the pixels its maker draws. */
    @Test
    fun facesBecomeCardsWithTheirLayers() = runBlocking {
        val files = HeldFiles(mutableMapOf(file.text to "Sun;White:127;Color:10;Gold foil:5\nMoon;Color:20".encodeToByteArray()))
        val doc = PrintDoc(HeldContext(files, this), FilePath.of("/cards/Deck.dittoprint"), PrintDocument.sheet(), untitled = false)
        doc.addAll(listOf(file))
        val (sun, moon) = doc.document.items
        assertEquals("Sun" to "Moon", sun.name to moon.name)
        assertEquals(listOf("White", "Color", "Gold foil"), sun.images.map { doc.document.layer(it.layer)!!.name })
        assertEquals(listOf("Moon.testcard#0 White", "Moon.testcard#0 Color", "Moon.testcard#0 Gold foil"), sun.images.map { it.source })
        assertNull(sun.size, "a card of the cell's size needs none of its own")
        assertEquals("Moon.testcard", doc.cardFile(moon.id))
        val pixels = doc.pictures.pixels(doc.pictures.path(moon.images.single().source))
        assertEquals(2803 to 3915, pixels.width to pixels.height)
        assertTrue(pixels.rgba.all { it == 20.toByte() })
    }

    /** A card saved again in its maker shows its new layers and pictures; what was set for it on the sheet stays. */
    @Test
    fun aSavedCardIsDrawnAgain() = runBlocking {
        val files = HeldFiles(mutableMapOf(file.text to "Moon;White:127;Color:10".encodeToByteArray()))
        val doc = PrintDoc(HeldContext(files, this), FilePath.of("/cards/Deck.dittoprint"), PrintDocument.sheet(), untitled = false)
        doc.addAll(listOf(file))
        val set = LayerSettings(opacity = 0.5)
        doc.edit("Set opacity") { before -> before.withItem(before.items.single().let { item -> item.copy(images = item.images.map { if (it.source.endsWith("Color")) it.copy(settings = set) else it }) }) }
        val before = doc.document
        doc.refreshCards()
        assertTrue(before === doc.document, "a card that did not change was updated")
        files.write(file, "New moon;Color:30;Depth:9".encodeToByteArray())
        doc.refreshCards()
        val item = doc.document.items.single()
        assertEquals("New moon", item.name)
        assertEquals(listOf("Moon.testcard#0 Color" to set, "Moon.testcard#0 Depth" to null), item.images.map { it.source to it.settings })
        assertEquals(30, doc.pictures.pixels(doc.pictures.path(item.images[0].source)).rgba[0])
        doc.undo.undo()
        assertEquals("Moon", doc.document.items.single().name)
    }

    /** A file that is no card adds nothing and says why. */
    @Test
    fun aBrokenCardIsRefused() = runBlocking {
        val doc = PrintDoc(HeldContext(HeldFiles(mutableMapOf(file.text to "".encodeToByteArray())), this), FilePath.of("/cards/Deck.dittoprint"), PrintDocument.sheet(), untitled = false)
        doc.addAll(listOf(file))
        assertTrue(doc.document.items.isEmpty())
        assertEquals("Moon.testcard could not be added: the test card is empty.", assertNotNull(doc.notice).text)
        assertContentEquals(emptyList(), doc.undo.history)
    }
}
