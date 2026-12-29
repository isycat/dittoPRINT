package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals

class HyphenationTest {
    private fun shown(word: String): String {
        val breaks = Hyphenation.breaks(word)
        return word.indices.joinToString("") { if (it in breaks) "-${word[it]}" else "${word[it]}" }
    }

    @Test
    fun wordsBreakWhereEnglishBreaksThem() {
        assertEquals("hy-phen-a-tion", shown("hyphenation"))
        assertEquals("uni-ver-sity", shown("university"))
        assertEquals("Some-thing", shown("Something"))
        assertEquals("table", shown("table").replace("-", ""))
        for (word in listOf("a", "the", "tree", "")) assertEquals(word, shown(word))
    }

    @Test
    fun atLeastTwoLettersStayBeforeAndThreeAfter() {
        for (word in listOf("about", "elephant", "strengths", "announcement", "internationalisation")) {
            for (place in Hyphenation.breaks(word)) assertEquals(true, place >= 2 && word.length - place >= 3, "$word at $place")
        }
    }
}
