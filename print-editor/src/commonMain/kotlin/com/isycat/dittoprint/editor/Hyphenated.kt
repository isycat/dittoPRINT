package com.isycat.dittoprint.editor

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import com.isycat.dittoprint.model.Hyphenation

/** Text with hyphens put in where its lines break inside a word. [hyphens] are the places of those hyphens in [text]. */
class Hyphenated(val text: String, private val hyphens: List<Int> = emptyList()) {
    /** The place in the text as it was typed of the letter at [place] here. */
    fun typed(place: Int): Int = place - hyphens.count { it < place }

    /** Whether the letter before [place] is a hyphen that was put in. */
    fun breaksAt(place: Int): Boolean = place - 1 in hyphens

    companion object {
        /** The words that may be given up on before a paragraph is left without hyphens. */
        private const val TRIES = 20
        private const val KEPT = 64

        private data class Asked(val text: String, val style: TextStyle, val width: Int)

        /** What was worked out last: the page is drawn far more often than its text changes. */
        private val known = LinkedHashMap<Asked, Hyphenated>()

        /** [text] with hyphens for lines [width] pixels wide. */
        fun of(text: String, style: TextStyle, width: Int, measurer: TextMeasurer): Hyphenated {
            val asked = Asked(text, style, width)
            known.remove(asked)?.let { return it.also { known[asked] = it } }
            val made = StringBuilder()
            val hyphens = ArrayList<Int>()
            text.split('\n').forEachIndexed { index, paragraph ->
                if (index > 0) made.append('\n')
                val places = paragraph(paragraph, style, width, measurer)
                var from = 0
                for (place in places) {
                    made.append(paragraph, from, place)
                    hyphens += made.length
                    made.append('-')
                    from = place
                }
                made.append(paragraph, from, paragraph.length)
            }
            return Hyphenated(made.toString(), hyphens).also {
                known[asked] = it
                if (known.size > KEPT) known.remove(known.keys.first())
            }
        }

        /** The places in [text], one paragraph, where a hyphen ends a line. */
        private fun paragraph(text: String, style: TextStyle, width: Int, measurer: TextMeasurer): List<Int> {
            if (text.isBlank()) return emptyList()
            val line = measurer.measure(text, style, softWrap = false, maxLines = 1)
            if (line.size.width <= width) return emptyList()
            val at = FloatArray(text.length + 1) { line.getHorizontalPosition(it, usePrimaryDirection = true) }
            val hyphen = measurer.measure("-", style).size.width.toFloat()
            // The words the layout broke elsewhere, by their first letter.
            val whole = HashSet<Int>()
            repeat(TRIES) {
                val places = places(text, at, hyphen, width.toFloat(), whole)
                if (places.isEmpty()) return places
                val laid = measurer.measure(with(text, places), style, constraints = Constraints(minWidth = width, maxWidth = width))
                val wrong = places.indices.firstOrNull { index ->
                    val place = places[index] + index
                    laid.getLineEnd(laid.getLineForOffset(place)) != place + 1
                } ?: return places
                whole += text.lastIndexOf(' ', places[wrong] - 1) + 1
            }
            return emptyList()
        }

        private fun with(text: String, places: List<Int>) = buildString {
            var from = 0
            for (place in places) {
                append(text, from, place)
                append('-')
                from = place
            }
            append(text, from, text.length)
        }

        /** Fills the lines one word after another. [at] is how far along one endless line each letter stands. */
        private fun places(text: String, at: FloatArray, hyphen: Float, width: Float, whole: Set<Int>): List<Int> {
            val out = ArrayList<Int>()
            var line = 0f
            var word = 0
            while (word < text.length) {
                if (text[word].isWhitespace()) {
                    word++
                    continue
                }
                var end = word
                while (end < text.length && !text[end].isWhitespace()) end++
                val breaks = if (word in whole) emptyList() else breaks(text, word, end)
                // A long word can go on over more than one line.
                var from = word
                while (at[end] - line > width) {
                    val place = breaks.lastOrNull { it > from && at[it] - line + hyphen <= width }
                    if (place != null) {
                        out += place
                        line = at[place]
                        from = place
                    } else if (line < at[from]) line = at[from]
                    else break
                }
                word = end
            }
            return out
        }

        /** Where the word from [start] to [end] can be broken: its letters, less the marks before and after them. */
        private fun breaks(text: String, start: Int, end: Int): List<Int> {
            var from = start
            var to = end
            while (from < to && !text[from].isLetter()) from++
            while (to > from && !text[to - 1].isLetter()) to--
            val letters = text.substring(from, to)
            return if (letters.all { it.isLetter() }) Hyphenation.breaks(letters).map { from + it } else emptyList()
        }
    }
}
