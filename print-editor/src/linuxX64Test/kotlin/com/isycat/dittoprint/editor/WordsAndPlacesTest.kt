package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Preset
import com.isycat.compose.ditto.PresetGroup
import com.isycat.dittoprint.model.FieldKind
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.PrintDocument
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import com.isycat.editormodule.Command
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the editor says and where it puts what is added. */
class WordsAndPlacesTest {
    @Test
    fun manyProblemsAreCountedInOneLine() {
        assertEquals("", said(emptyList()))
        assertEquals("a. b.", said(listOf("a", "b", "a")))
        assertEquals("a. b. 2 more.", said(listOf("a", "b", "c", "d")))
    }

    @Test
    fun aPathIsWrittenAsItsSystemWritesIt() {
        assertEquals("C:\\t\\people.csv", pathText("C:/t/people.csv"))
        assertEquals("/home/people.csv", pathText("/home/people.csv"))
        assertEquals("data/people.csv", pathText("data/people.csv"))
    }

    @Test
    fun fieldsAreNotPutOnEachOther() = runBlocking {
        val doc = PrintDoc(HeldContext(HeldFiles(mutableMapOf()), this), FilePath.of("/Untitled.dittoprint"), PrintDocument.merge(GridLayout.CARD_SHEET), untitled = true)
        doc.addField("name", FieldKind.TEXT)
        doc.addField("photo", FieldKind.PICTURE)
        doc.addField("role", FieldKind.TEXT)
        val page = doc.document.pages.first()
        val boxes = page.objects.map { it.frame }
        assertEquals(3, boxes.size)
        for (a in boxes.indices) for (b in 0 until a) assertTrue(boxes[a].bottom <= boxes[b].y || boxes[b].bottom <= boxes[a].y, "$a lies on $b")
        assertTrue(boxes.all { it.y >= page.bounds.y && it.bottom <= page.bounds.bottom })
    }

    @Test
    fun cardMakersStandBeforeTheCards() {
        val groups = listOf("Pages", "Cards", "Kirigami").map { PresetGroup(it, emptyList()) }
        val maker = Preset("Magic card", PresetDrawings.card, line = "Plugin") {}
        assertEquals(groups, withCardMakers(groups, emptyList()))
        assertEquals(listOf("Pages", "Card makers", "Cards", "Kirigami"), withCardMakers(groups, listOf(maker)).map { it.name })
    }

    @Test
    fun theZoomKeysAreThePages() =
        assertEquals(setOf(Command.LARGER_INTERFACE.id, Command.SMALLER_INTERFACE.id, Command.INTERFACE_AS_SET.id), PAGE_KEYS.filterValues { it.isEmpty() }.keys)

    @Test
    fun paperIsNamed() {
        assertEquals("White", paperColours(Ink.WHITE).toMap()[PrintDocument.blankPage().pages.first().paper])
        assertEquals("#123456", paperColours(Ink(0x123456)).last().second)
    }
}
