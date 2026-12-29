package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.TextFrame
import kotlinx.coroutines.runBlocking
import toolkit.files.FilePath
import kotlin.test.Test
import kotlin.test.assertEquals

class TypingTest {
    /** A change made in a panel while a text frame is typed in keeps what was typed, and each is an undo step. */
    @Test
    fun aPanelChangeKeepsTheTypedText() = runBlocking {
        val doc = PrintDoc(HeldContext(HeldFiles(mutableMapOf()), this), FilePath.of("/Untitled.dittoprint"), PrintDocument.blankPage(), untitled = true)
        val layer = doc.document.layers.first().id
        doc.edit("Add text") { it.withPage(doc.page.copy(objects = listOf(TextFrame("t", "Text", layer, Rect(Length(10.0), Length(10.0), Length(50.0), Length(20.0)))))) }
        fun frame() = doc.page.find("t") as TextFrame
        fun type(text: String) = doc.type { it.withObject(doc.pageId, "t") { thing -> (thing as TextFrame).copy(text = text) } }
        val family = frame().style.family
        doc.selection = setOf("t")
        doc.editing = "t"
        type("Hel")
        type("Hello")
        doc.editSelected("Set font") { (it as TextFrame).copy(style = it.style.copy(family = "Roboto")) }
        assertEquals("Hello" to "Roboto", frame().text to frame().style.family)

        type("Hello you")
        doc.liveSelected { (it as TextFrame).copy(style = it.style.copy(sizePt = 20.0)) }
        doc.back()
        assertEquals("Hello you", frame().text)

        doc.undo.undo()
        doc.undo.undo()
        assertEquals("Hello" to family, frame().text to frame().style.family)
        doc.undo.undo()
        assertEquals("", frame().text)
    }
}
