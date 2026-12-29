package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClipTest {
    private val Int.mm get() = Length(toDouble())
    private val blank = PrintDocument.blankPage()
    private val pageId = blank.pages.first().id
    private val color = blank.layerFor(LayerRole.COLOR)!!.id

    private fun with(vararg things: PrintObject) = blank.withPage(blank.pages.first().copy(objects = things.toList()))

    @Test
    fun copiedObjectsArePastedWithNewIdsAndNamesOnTheLayerOfTheirRole() {
        val cut = blank.layerFor(LayerRole.CUT)
        val from = with(Shape("a", "Box", color, Rect(10.mm, 10.mm, 20.mm, 20.mm)), TextFrame("b", "Title", color, Rect(40.mm, 10.mm, 30.mm, 10.mm), continuesIn = "a"))
        val copied = from.copied(pageId, setOf("a", "b"))
        assertEquals(listOf("a", "b"), copied.map { it.thing.id })
        val (after, ids) = from.pasting(pageId, copied, 5.mm)
        val page = after.page(pageId)!!
        assertEquals(4, page.objects.size)
        assertEquals(2, ids.size)
        assertTrue(ids.none { it == "a" || it == "b" })
        // Pasted objects stand in front, in the order they had, moved, with free names and no link to another frame.
        assertEquals(listOf("Box 2", "Title 2", "Box", "Title"), page.objects.map { it.name })
        assertEquals(Rect(15.mm, 15.mm, 20.mm, 20.mm), page.objects[0].frame)
        assertNull((page.objects[1] as TextFrame).continuesIn)
        assertTrue(page.objects.take(2).all { it.layer == color })
        // A line of a role the other document lacks goes on its artwork.
        if (cut != null) {
            val bare = blank.copy(layers = blank.layers.filter { it.role == LayerRole.COLOR })
            val line = Copied(PathLine("c", "Cut", cut.id, Rect(0.mm, 0.mm, 10.mm, 10.mm)), LayerRole.CUT)
            assertEquals(color, bare.pasting(pageId, listOf(line)).first.page(pageId)!!.objects.first().layer)
        }
    }

    @Test
    fun aCutLineGoesRoundTouchingObjectsAsOneAndRoundObjectsApartOneEach() {
        val cut = assertNotNull(blank.layerFor(LayerRole.CUT)).id
        val touching = with(Shape("a", "A", color, Rect(10.mm, 10.mm, 20.mm, 20.mm)), Picture("b", "B", color, Rect(20.mm, 20.mm, 20.mm, 20.mm)))
        val (one, ids) = assertNotNull(touching.cutRound(pageId, setOf("a", "b")))
        val line = one.page(pageId)!!.objects.single { it.id in ids } as PathLine
        assertEquals(cut, line.layer)
        assertTrue(line.closed)
        assertEquals(Rect(10.mm, 10.mm, 30.mm, 30.mm), line.frame)
        assertEquals(8, line.points.size)
        assertEquals("Cut round selection", line.name)
        val apart = with(Shape("a", "A", color, Rect(10.mm, 10.mm, 20.mm, 20.mm)), Shape("b", "B", color, Rect(50.mm, 10.mm, 20.mm, 20.mm), kind = ShapeKind.ELLIPSE))
        val (two, both) = assertNotNull(apart.cutRound(pageId, setOf("a", "b")))
        assertEquals(setOf("Cut round A", "Cut round B"), two.page(pageId)!!.objects.filter { it.id in both }.map { it.name }.toSet())
        assertNull(apart.cutRound(pageId, emptySet()))
        assertNull(apart.copy(layers = apart.layers.filter { it.role == LayerRole.COLOR }).cutRound(pageId, setOf("a")))
    }

    @Test
    fun aMeasurementReadsAcrossDownAndStraight() {
        assertEquals("30 mm across, 40 mm down, 50 mm", measured(Point(10.mm, 10.mm), Point(40.mm, 50.mm)))
        assertEquals("0.5 mm across, 0 mm down, 0.5 mm", measured(Point(Length(1.5), 2.mm), Point(1.mm, 2.mm)))
    }
}
