package com.isycat.dittoprint.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Page
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintObject
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.mm
import toolkit.files.FilePath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The panels' settings of several objects at once, and the way back to how a setting starts. */
class PanelSettingsTest {
    private fun with(things: (layer: String) -> List<PrintObject> = { emptyList() }, test: Driven.(PrintDoc) -> Unit) {
        lateinit var doc: PrintDoc
        val blank = PrintDocument.blankPage()
        val page = blank.withPage(blank.pages.first().copy(objects = things(blank.layerFor(LayerRole.COLOR)!!.id)))
        val screen = Driven(1500, 2400) { scope ->
            val made = androidx.compose.runtime.remember {
                PrintDoc(HeldContext(HeldFiles(mutableMapOf()), scope), FilePath.of("/Untitled.dittoprint"), page, untitled = true).also { doc = it }
            }
            PrintEditor(made, Modifier.fillMaxSize())
        }
        try {
            doc.selection = page.pages.first().objects.map { it.id }.toSet()
            screen.frames(20)
            screen.test(doc)
        } finally {
            screen.close()
        }
    }

    private fun Driven.named(name: String) = nodes.firstOrNull { node -> node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith(name) } == true }
    private fun Driven.write(name: String, text: String) = assertTrue(type(assertNotNull(named(name), "no $name").boundsInRoot.center, text), "$name takes no typing")
    private fun Driven.reads(text: String) = nodes.any { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }

    @Test
    fun aNumberOfSeveralObjectsSetsEach() = with({ layer ->
        listOf(Shape("a", "A", layer, Rect(20.mm, 30.mm, 40.mm, 20.mm)), Shape("b", "B", layer, Rect(90.mm, 30.mm, 25.mm, 20.mm), fill = Ink.BLACK))
    }) { doc ->
        val steps = doc.undo.history.size
        assertEquals(20.0, numbers.first { it.name == "Size H" }.number)
        assertTrue(reads("Mixed"), "the widths and places differ")
        assertTrue(named("Fill") != null && named("Line") != null)
        write("Size W", "33")
        assertEquals(listOf(33.0, 33.0), doc.page.objects.map { it.frame.width.mm })
        assertEquals(listOf(20.0, 90.0), doc.page.objects.map { it.frame.x.mm }, "only the width is set")
        assertEquals(steps + 1, doc.undo.history.size)
        write("Rotation", "15")
        assertEquals(listOf(15.0, 15.0), doc.page.objects.map { it.rotation })
        doc.undo.undo()
        doc.undo.undo()
        assertEquals(listOf(40.0, 25.0), doc.page.objects.map { it.frame.width.mm })
    }

    @Test
    fun textsAreSetTogetherAndMixedKindsShowWhatTheyShare() {
        with({ layer -> listOf("a", "b").map { TextFrame(it, it, layer, Rect(20.mm, 30.mm, 40.mm, 20.mm), text = it) } }) { doc ->
            write("Type size", "17")
            assertEquals(listOf(17.0, 17.0), doc.page.objects.map { (it as TextFrame).style.sizePt })
        }
        with({ layer -> listOf(TextFrame("a", "a", layer, Rect(20.mm, 30.mm, 40.mm, 20.mm)), Shape("b", "B", layer, Rect(90.mm, 30.mm, 25.mm, 20.mm))) }) {
            assertNotNull(named("Size W"))
            assertNull(named("Type size"))
            assertNull(named("Fill"))
        }
    }

    @Test
    fun aPressOnThePageTakesTheKeyboardFromThePanels() = with { doc ->
        fun held() = nodes.any { it.config.getOrNull(SemanticsProperties.Focused) == true }
        key(Key.Tab)
        assertTrue(held(), "Tab goes to the panels")
        click(doc.view.window!!.center)
        assertTrue(!held(), "the panels keep the keyboard")
    }

    @Test
    fun aChangedSettingGoesBackToHowItStarts() = with { doc ->
        assertNull(named("Back to the default"), "nothing is changed on a new page")
        write("Bleed", "4 + 1")
        assertEquals(5.0, doc.page.bleed.mm)
        val steps = doc.undo.history.size
        click(assertNotNull(named("Back to the default"), "Bleed is changed").boundsInRoot.center)
        assertEquals(Page("").bleed, doc.page.bleed)
        assertEquals(steps + 1, doc.undo.history.size)
        assertEquals(emptyMap(), doc.document.sums, "the sum typed before is gone")
        assertNull(named("Back to the default"))
    }
}
