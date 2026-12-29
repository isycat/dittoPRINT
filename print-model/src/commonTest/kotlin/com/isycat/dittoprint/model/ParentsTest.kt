package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ParentsTest {
    @Test
    fun theFirstParentPageShowsOnEveryPageAndLaterOnesOnNone() {
        val two = PrintDocument.blankPage().let { it.addingPage(it.pages.first().id).first }
        val (one, a) = two.addingParent()
        assertEquals("Parent page A", one.parentName(a.id))
        assertEquals("Pages 1, 2", one.parentUse(a.id))
        assertEquals(a, one.page(a.id))
        val (both, b) = one.addingParent()
        assertEquals("Parent page B", both.parentName(b.id))
        assertEquals("No pages", both.parentUse(b.id))
        val moved = both.withParent(both.pages[1].id, b.id)
        assertEquals("Page 1", moved.parentUse(a.id))
        assertEquals("Page 2", moved.parentUse(b.id))
        assertEquals("Pages 1, 2", moved.withParentOnAll(b.id).parentUse(b.id))
        // A page added after one keeps that page's parent.
        assertEquals(b.id, moved.addingPage(moved.pages[1].id).second.parent)
        // Removing a parent page leaves its pages with none; a parent that does not exist is not given.
        val gone = moved.removingParent(b.id)
        assertEquals(listOf(a.id, null), gone.pages.map { it.parent })
        assertNull(gone.parentName(b.id))
        assertNull(gone.withParent(gone.pages[0].id, "nothing").pages[0].parent)
    }

    @Test
    fun aParentPageHoldsObjectsOfItsOwn() {
        val (document, parent) = PrintDocument.blankPage().addingParent()
        val color = document.layerFor(LayerRole.COLOR)!!.id
        val text = TextFrame("t", "Footer", color, Rect(Length(10.0), Length(280.0), Length(100.0), Length(8.0)))
        val filled = document.withPage(parent.copy(objects = listOf(text)))
        assertEquals(listOf("Footer"), filled.page(filled.pages.first().parent!!)!!.objects.map { it.name })
    }
}
