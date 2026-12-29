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
}
