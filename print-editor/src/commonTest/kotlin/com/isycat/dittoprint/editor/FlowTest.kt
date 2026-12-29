package com.isycat.dittoprint.editor

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.TextFrame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FlowTest {
    private fun frame(id: String, height: Double, text: String = "", into: String? = null) =
        TextFrame(id, id, "color", Rect(Length.ZERO, Length.ZERO, Length(40.0), Length(height)), text = text, continuesIn = into)

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test
    fun aChainSharesItsTextOutAndLosesNone() {
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        val art = PageArt(TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr), null)
        val text = (1..60).joinToString(" ") { "word$it" }
        val objects = listOf(frame("a", 20.0, text, into = "b"), frame("b", 20.0, into = "c"), frame("c", 20.0), frame("alone", 20.0, "stays"))
        val shared = Flow.shared(objects, art).filterIsInstance<TextFrame>().associateBy { it.id }
        val parts = listOf("a", "b", "c").map { shared.getValue(it).text }
        assertTrue(parts.all { it.isNotEmpty() }, "each frame takes some of the text: ${parts.map { it.length }}")
        // Every word is in one frame, in order, and none twice.
        assertEquals(text.split(" "), parts.flatMap { it.trim().split(Regex("\\s+")) })
        assertEquals("stays", shared.getValue("alone").text)
        // While the chain is typed in, its first frame holds it all.
        val typing = Flow.shared(objects, art, typing = "a").filterIsInstance<TextFrame>().associateBy { it.id }
        assertEquals(listOf(text, "", ""), listOf("a", "b", "c").map { typing.getValue(it).text })
        assertEquals("a", Flow.head(objects, objects[2] as TextFrame).id)
    }
}
