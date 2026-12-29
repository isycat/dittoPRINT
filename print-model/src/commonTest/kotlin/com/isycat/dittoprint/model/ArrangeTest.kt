package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ArrangeTest {
    private fun box(id: String, x: Double, y: Double, w: Double, h: Double, turned: Double = 0.0) =
        Shape(id, id, "color", Rect(Length(x), Length(y), Length(w), Length(h)), rotation = turned)

    private val page = Rect(Length.ZERO, Length.ZERO, Length(210.0), Length(297.0))

    @Test
    fun eachEdgeAndCentreIsMet() {
        val one = listOf(box("a", 30.0, 40.0, 20.0, 10.0))
        assertEquals(0.0, Arrange.align(one, page, AlignTo.LEFT)[0].frame.x.mm, 1e-9)
        assertEquals(95.0, Arrange.align(one, page, AlignTo.CENTRE)[0].frame.x.mm, 1e-9)
        assertEquals(190.0, Arrange.align(one, page, AlignTo.RIGHT)[0].frame.x.mm, 1e-9)
        assertEquals(0.0, Arrange.align(one, page, AlignTo.TOP)[0].frame.y.mm, 1e-9)
        assertEquals(143.5, Arrange.align(one, page, AlignTo.MIDDLE)[0].frame.y.mm, 1e-9)
        assertEquals(287.0, Arrange.align(one, page, AlignTo.BOTTOM)[0].frame.y.mm, 1e-9)
    }

    @Test
    fun aTurnedObjectMeetsTheEdgeWithItsTurnedBox() {
        // 20 by 10 turned a quarter is 10 wide, about the same centre.
        val moved = Arrange.align(listOf(box("a", 30.0, 40.0, 20.0, 10.0, turned = 90.0)), page, AlignTo.LEFT)[0]
        assertEquals(0.0, Frames.bounds(moved.frame, moved.rotation).x.mm, 1e-9)
        assertEquals(-5.0, moved.frame.x.mm, 1e-9)
    }

    @Test
    fun gapsBecomeEqualAndTheEndsStay() {
        val things = listOf(box("c", 90.0, 0.0, 10.0, 10.0), box("a", 0.0, 0.0, 10.0, 10.0), box("b", 12.0, 5.0, 20.0, 10.0))
        val moved = Arrange.distribute(things, across = true).associateBy { it.id }
        assertEquals(0.0, moved.getValue("a").frame.x.mm, 1e-9)
        assertEquals(90.0, moved.getValue("c").frame.x.mm, 1e-9)
        // 100 wide in all, 40 of boxes, so two gaps of 30.
        assertEquals(40.0, moved.getValue("b").frame.x.mm, 1e-9)
        assertEquals(5.0, moved.getValue("b").frame.y.mm, 1e-9)
        assertEquals(things, Arrange.distribute(things.take(2), across = true) + things.drop(2))
    }

    @Test
    fun groupedObjectsAreChosenTogetherUntilUngrouped() {
        val page = Page("p", objects = listOf(box("a", 0.0, 0.0, 1.0, 1.0), box("b", 2.0, 0.0, 1.0, 1.0), box("c", 4.0, 0.0, 1.0, 1.0), box("d", 6.0, 0.0, 1.0, 1.0)))
        val one = page.grouping(setOf("a", "b"))
        assertEquals(setOf("a", "b"), one.withGroups(setOf("a")))
        assertEquals(setOf("c"), one.withGroups(setOf("c")))
        assertEquals(true, one.isGrouped(setOf("a", "b")))
        assertEquals(false, one.isGrouped(setOf("a", "b", "c")))
        // A group taken into a larger one is not kept beside it.
        val two = one.grouping(setOf("b", "c"))
        assertEquals(listOf(setOf("a", "b", "c")), two.groups)
        assertEquals(emptyList(), two.ungrouping(setOf("c")).groups)
        // One object is no group, and a group that loses all but one of its objects is gone.
        assertEquals(page, page.grouping(setOf("a")))
        val document = PrintDocument(pages = listOf(two)).removing("p", setOf("a", "b"))
        assertEquals(emptyList(), document.pages.first().groups)
        assertEquals(PrintDocument(pages = listOf(two)), PrintFormat.read(PrintFormat.write(PrintDocument(pages = listOf(two)))))
    }

    /** Objects made into a grid fill one sheet: each cell holds them, placed as they were to each other. */
    @Test
    fun chosenObjectsRepeatOverASheet() {
        val a = Shape("a", "A", "color", Rect(30.mm, 40.mm, 50.mm, 20.mm), fill = Ink(0x112233))
        val b = Shape("b", "B", "color", Rect(60.mm, 70.mm, 30.mm, 20.mm), fill = Ink(0x445566))
        val page = Page("page-1", objects = listOf(a, b))
        val made = PrintDocument(pages = listOf(page)).repeating(page, listOf(a, b))!!
        assertEquals(Size(60.mm, 50.mm), made.grid!!.cell)
        assertEquals(listOf(Rect(0.mm, 0.mm, 50.mm, 20.mm), Rect(30.mm, 30.mm, 30.mm, 20.mm)), made.pages.first().objects.map { it.frame })
        val per = made.grid!!.fits(made.merge!!.paper).perSheet
        assertEquals(15, per)
        val sheets = made.merged()
        assertEquals(1, sheets.pages.size)
        assertEquals(per, sheets.pages.first().objects.count { it is Shape && it.name == "A" })
        assertEquals(per, sheets.pages.first().objects.map { it.id }.filter { it.startsWith("a@") }.toSet().size)
        // With a table, the rows decide again.
        val filled = made.copy(merge = made.merge!!.copy(table = DataTable.csv("Name\nAda\nGrace")))
        assertEquals(2, filled.merged().pages.first().objects.count { it is Shape && it.name == "A" })
    }
}
