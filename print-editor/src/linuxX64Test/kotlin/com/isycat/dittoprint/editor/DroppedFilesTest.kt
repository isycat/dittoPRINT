package com.isycat.dittoprint.editor

import androidx.compose.ui.platform.registerSkikoComposeImplementation
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.PrintDocument
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What is dropped on the window of an open document. */
class DroppedFilesTest {
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun decoder() = registerSkikoComposeImplementation()

    private val files = HeldFiles(mutableMapOf())

    private fun doc(scope: CoroutineScope, document: PrintDocument) = PrintDoc(HeldContext(files, scope), FilePath.of("/deck.dittoprint"), document, untitled = false)

    private fun dropped(vararg names: String) = names.map { name ->
        // Larger ones are read more slowly, so a mixed-up order would show.
        val side = 900 - 200 * names.indexOf(name)
        files.held["/$name"] = PngWriter(side, side, alpha = true).apply { rows(ByteArray(side * side * 4) { -1 }, side) }.end()
        FilePath.of("/$name")
    }

    @Test
    fun picturesBecomeCardsOfASheetInTheirOrder() = runBlocking {
        val doc = doc(this, PrintDocument.sheet(GridLayout.CARD_SHEET))
        assertTrue("*.png" in doc.dropPatterns && "*.cscard" in doc.dropPatterns)
        assertTrue(doc.dropped(dropped("Tide.png", "Ember.white.png", "Ember.png", "Dune.png")))
        repeat(500) { if (doc.document.items.size < 3) delay(10) }
        assertEquals(listOf("Tide", "Ember", "Dune"), doc.document.items.map { it.name })
        assertEquals(listOf("white", "color"), doc.document.items[1].images.map { it.layer })
    }

    @Test
    fun picturesArePlacedOnAPageTheLastInFront() = runBlocking {
        val doc = doc(this, PrintDocument.blankPage())
        assertFalse("*.cscard" in doc.dropPatterns, "a page holds no cards")
        assertTrue(doc.dropped(dropped("Tide.PNG", "Ember.png")))
        repeat(500) { if (doc.page.objects.size < 2) delay(10) }
        assertEquals(listOf("Ember", "Tide"), doc.page.objects.map { it.name })
    }

    @Test
    fun otherFilesAreLeftToTheProgram() = runBlocking {
        val doc = doc(this, PrintDocument.blankPage())
        assertFalse(doc.dropped(listOf(FilePath.of("/box.svg"))))
        assertTrue(doc.page.objects.isEmpty())
    }
}
