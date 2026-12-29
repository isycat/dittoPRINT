package com.isycat.dittoprint.editor

import androidx.compose.ui.platform.registerSkikoComposeImplementation
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.PrintDocument
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What choosing a layer of a sheet says, and what ends it. */
class LayerLookTest {
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @BeforeTest
    fun start() = registerSkikoComposeImplementation()

    private fun sheet(test: (PrintDoc, String) -> Unit) = runBlocking {
        val empty = PrintDocument.sheet()
        val colour = empty.layerFor(LayerRole.COLOR)!!.id
        val filled = empty.addingItem { id -> GridItem(id, "Ember", listOf(LayerImage(colour, "Ember.png", 2803, 3915)), "Ember.png") }.first
        test(PrintDoc(HeldContext(HeldFiles(mutableMapOf()), this), FilePath.of("/Deck.dittoprint"), filled, untitled = false), colour)
    }

    @Test
    fun aChosenLayerIsNamedInTheStatusLine() = sheet { doc, colour ->
        doc.sheetLayer = colour
        assertEquals("Color, 1 image", sheetFacts(doc).first().text.substringBefore(" ·"))
        doc.sheetLayer = doc.document.layerFor(LayerRole.DEPTH)!!.id
        assertEquals("Depth, unused", sheetFacts(doc).first().text.substringBefore(" ·"))
    }

    @Test
    fun aToolEndsTheLookAtALayerAndKeepsTheCard() = sheet { doc, colour ->
        doc.item = doc.document.items.single().id
        doc.sheetLayer = colour
        sheetTools(doc).flatten().first { it.name == "Reload from source" }.onPick()
        assertNull(doc.sheetLayer)
        assertEquals(doc.document.items.single().id, doc.item)
    }
}
