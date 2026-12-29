package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Objects drawn on the sheets of a card document, and what moves and sizes its cards. */
class SheetPagesTest {
    private val grid = GridLayout.CARD_SHEET
    private fun items(vararg ids: String) = ids.map { GridItem(it, it) }
    private fun deck(vararg ids: String) = PrintDocument.sheet(grid).copy(items = items(*ids)).withSheetPages()
    private fun PrintDocument.with(sheet: Int, vararg things: PrintObject) =
        copy(pages = pages.mapIndexed { index, page -> if (index == sheet) page.copy(objects = things.toList()) else page })
    private fun PrintDocument.star(cell: Int, sheet: Int = 0): PrintObject {
        val centre = placed(sheet)[cell].box.centre
        return Shape("star", "Star", layer = layers.first { !it.role.line }.id, frame = Rect(centre.x - 5.mm, centre.y - 5.mm, 10.mm, 10.mm), kind = ShapeKind.RECTANGLE)
    }

    @Test fun aSheetDocumentHasAPageForEachSheet() {
        val ids = (1..10).map { "c$it" }.toTypedArray()
        val document = deck(*ids)
        assertEquals(2, document.pages.size)
        assertEquals(2, document.pages.map { it.id }.toSet().size)
        assertEquals(1, document.copy(items = items("a")).withSheetPages().pages.size)
    }

    @Test fun aSheetWithOnlyAnObjectIsASheet() {
        val document = deck()
        val star = Shape("star", "Star", layer = "artwork", frame = Rect(10.mm, 10.mm, 10.mm, 10.mm), kind = ShapeKind.RECTANGLE)
        assertEquals(1, document.with(0, star).sheets().size)
    }

    @Test fun anObjectMovesWithItsCard() {
        val plain = deck("a", "b", "c")
        val before = plain.with(0, plain.star(0))
        val after = before.movingItems(setOf("a"), "c")
        assertEquals(listOf("b", "c", "a"), after.items.map { it.id })
        assertEquals(before.placed(0)[2].box.centre, after.carryingObjects(before).pages[0].objects.single().frame.centre)
    }

    @Test fun anObjectGoesWithItsCardToTheNextSheetAndWithACardThatIsRemoved() {
        val ids = (1..10).map { "c$it" }.toTypedArray()
        val plain = deck(*ids)
        val before = plain.with(0, plain.star(0))
        val moved = before.movingItems(setOf("c1"), null).carryingObjects(before)
        assertTrue(moved.pages[0].objects.isEmpty())
        assertEquals(1, moved.pages[1].objects.size)
        assertTrue(before.copy(items = before.items.drop(1)).carryingObjects(before).pages.all { it.objects.isEmpty() })
    }

    @Test fun anObjectBesideTheCardsStays() {
        val plain = deck("a", "b")
        val loose = Shape("star", "Star", layer = "artwork", frame = Rect(1.mm, 1.mm, 2.mm, 2.mm), kind = ShapeKind.RECTANGLE)
        val before = plain.with(0, loose)
        assertEquals(listOf<PrintObject>(loose), before.copy(items = items("b")).carryingObjects(before).pages[0].objects)
    }

    @Test fun cardsMoveToTheCellTheyAreDroppedOn() {
        val document = deck("a", "b", "c", "d")
        assertEquals("bcad", document.movingItems(setOf("a"), "c").items.joinToString("") { it.id })
        assertEquals("adbc", document.movingItems(setOf("d"), "b").items.joinToString("") { it.id })
        assertEquals("bdac", document.movingItems(setOf("a", "c"), null).items.joinToString("") { it.id })
        assertEquals("abcd", document.movingItems(setOf("a"), "a").items.joinToString("") { it.id })
    }

    @Test fun copiesComeAfterTheCards() {
        val (document, made) = deck("a", "b", "c").duplicatingItems(setOf("a", "b"))
        assertEquals(listOf("a", "b", "a", "b", "c"), document.items.map { it.name })
        assertEquals(document.items.subList(2, 4).map { it.id }.toSet(), made)
        assertEquals(5, document.items.map { it.id }.toSet().size)
    }

    @Test fun aCardIsSizedFromItsMiddle() {
        val box = Rect(10.mm, 10.mm, 60.mm, 80.mm)
        val cell = Size(60.mm, 80.mm)
        fun to(grip: Grip, x: Double, y: Double) = draggedCardSize(box, grip, Point(x.mm, y.mm), cell, cell, 1.mm)
        assertEquals(Size(30.mm, 40.mm), to(Grip.BOTTOM_RIGHT, 55.0, 70.0))
        assertEquals(Size(40.mm, 80.mm), to(Grip.RIGHT, 60.0, 0.0))
        assertEquals(cell, to(Grip.BOTTOM_RIGHT, 69.8, 89.8))
        assertEquals(cell, to(Grip.BOTTOM_RIGHT, 200.0, 200.0))
        val document = deck("a", "b").sizingItems(setOf("a"), Size(30.mm, 40.mm))
        assertEquals(Size(30.mm, 40.mm), document.items[0].size)
        assertEquals(null, document.items[1].size)
        assertEquals(null, document.sizingItems(setOf("a"), grid.cell).items[0].size)
    }

    @Test fun severalObjectsAreSizedTogether() {
        fun box(id: String, x: Int) = Shape(id, id, layer = "artwork", frame = Rect(x.mm, 0.mm, 10.mm, 10.mm), kind = ShapeKind.RECTANGLE)
        val out = Frames.scaled(listOf(box("a", 0), box("b", 20)), Rect(0.mm, 0.mm, 30.mm, 10.mm), Rect(0.mm, 0.mm, 60.mm, 20.mm))
        assertEquals(listOf(Rect(0.mm, 0.mm, 20.mm, 20.mm), Rect(40.mm, 0.mm, 20.mm, 20.mm)), out.map { it.frame })
    }
}
