package com.isycat.dittoprint.model

import kotlinx.serialization.Serializable

/** A named paper size, upright. */
@Serializable
data class Paper(val name: String, val size: Size) {
    companion object {
        val A3 = Paper("A3", Size(297.mm, 420.mm))
        val A4 = Paper("A4", Size(210.mm, 297.mm))
        val A5 = Paper("A5", Size(148.mm, 210.mm))
        val A6 = Paper("A6", Size(105.mm, 148.mm))
        val LETTER = Paper("US Letter", Size(215.9.mm, 279.4.mm))
        val LEGAL = Paper("US Legal", Size(215.9.mm, 355.6.mm))
        val TABLOID = Paper("Tabloid", Size(279.4.mm, 431.8.mm))

        /** The sizes offered in a page's Size list, before "Custom". */
        val standard = listOf(A4, A3, A5, A6, LETTER, LEGAL, TABLOID)

        /** The standard paper of [size] in either orientation, or null where it is a custom size. */
        fun named(size: Size): Paper? = standard.firstOrNull { it.size.matches(size) || it.size.turned().matches(size) }

        private fun Size.matches(other: Size) =
            kotlin.math.abs(width.mm - other.width.mm) < 0.05 && kotlin.math.abs(height.mm - other.height.mm) < 0.05
    }
}
