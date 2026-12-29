package com.isycat.dittoprint.editor

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextLayoutTest {
    private val density = Density(1f)

    private fun frame(text: String, height: Double, columns: Int = 1, style: TextStyle = TextStyle()) =
        TextFrame("t", "t", "color", Rect(Length.ZERO, Length.ZERO, Length(85.0), Length(height)), text = text, columns = columns, style = style)

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    private fun art(): PageArt {
        androidx.compose.ui.platform.registerSkikoComposeImplementation()
        return PageArt(TextMeasurer(createFontFamilyResolver(), density, LayoutDirection.Ltr), null)
    }

    @Test
    fun textRunsOnIntoTheSecondColumn() {
        val text = (1..60).joinToString(" ") { "word$it" }
        val one = layText(frame(text, 400.0), 4f, art(), density)
        assertEquals(1, one.parts.size)
        assertNull(one.past)
        val two = layText(frame(text, 30.0, columns = 2), 4f, art(), density)
        assertEquals(2, two.parts.map { it.left }.distinct().size)
        // 85 mm less a gap of 5: the second column starts at 45 mm.
        assertTrue(abs(two.parts.last().left - two.parts.first().left - 45 * 4f) < 2f, "${two.parts.map { it.left }}")
    }

    @Test
    fun paragraphsKeepTheirSpaceBesideTheLeading() {
        val plain = layText(frame("One\nTwo\nThree", 400.0), 4f, art(), density).parts.single().layout
        val spaced = layText(frame("One\nTwo\nThree", 400.0, style = TextStyle(spaceBelow = Length(5.0))), 4f, art(), density).parts
        val leading = plain.getLineBaseline(1) - plain.getLineBaseline(0)
        val baselines = spaced.map { it.top + it.layout.firstBaseline }
        // 5 mm at 4 pixels to the millimetre, more than the leading alone.
        for ((a, b) in baselines.zipWithNext()) assertTrue(abs(b - a - leading - 20) <= 1f, "$leading, $baselines")
    }

    private val long = "Internationalisation requires considerable understanding of typographical conventions, particularly regarding hyphenation of extraordinarily complicated terminology throughout documentation."

    /** Every hyphen that is put in ends a line, at any size the page is drawn, and the words stay as they were typed. */
    @Test
    fun hyphensStandOnlyAtLineEnds() {
        val art = art()
        for (scale in listOf(2.3f, 4f, 7.7f, 10f, 40f)) for (width in listOf(30.0, 45.0, 60.0)) {
            val plain = frame(long, 400.0).let { it.copy(frame = Rect(Length.ZERO, Length.ZERO, Length(width), Length(400.0))) }
            val laid = layText(plain.copy(style = TextStyle(hyphenate = true)), scale, art, density).parts.single().layout
            val text = laid.layoutInput.text.text
            assertEquals(long, text.replace("-", ""))
            for (place in text.indices.filter { text[it] == '-' }) assertEquals(place + 1, laid.getLineEnd(laid.getLineForOffset(place)), "a hyphen inside a line at $scale, $width: $text")
            assertTrue('-' in text, "no word is broken at $scale, $width")
            assertTrue(laid.lineCount <= layText(plain, scale, art, density).parts.single().layout.lineCount)
        }
    }

    /** A word broken at the end of a frame has its hyphen there and goes on in the next frame. */
    @Test
    fun aBrokenWordGoesOnInTheNextFrame() {
        val art = art()
        var broken = 0
        for (height in 6..40 step 2) {
            val first = frame(long, 11.0, style = TextStyle(hyphenate = true)).copy(id = "a", continuesIn = "b", frame = Rect(Length.ZERO, Length.ZERO, Length(30.0), Length(height.toDouble())))
            val second = first.copy(id = "b", continuesIn = null, text = "", frame = Rect(Length.ZERO, Length.ZERO, Length(30.0), Length(300.0)))
            val texts = Flow.shared(listOf(first, second), art).map { (it as TextFrame).text }
            assertEquals(long.replace(" ", ""), (texts[0].removeSuffix("-") + texts[1]).replace(" ", ""))
            if (!texts[0].endsWith("-")) continue
            broken++
            assertTrue(texts[1].first().isLetter(), "$texts")
        }
        assertTrue(broken > 0, "no word is broken between the frames")
    }
}
