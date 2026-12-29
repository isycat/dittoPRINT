package com.isycat.dittoprint.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CombineTest {
    private fun box(x: Int, y: Int, w: Int, h: Int) = Outline.rect(Rect(x.mm, y.mm, w.mm, h.mm))

    private fun area(points: List<Point>): Double {
        var sum = 0.0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            sum += a.x.mm * b.y.mm - b.x.mm * a.y.mm
        }
        return abs(sum) / 2
    }

    private fun joined(vararg outlines: Outline) = (Combine.union(outlines.toList()) as Combined.Joined).points

    @Test
    fun twoOverlappingBoxesMakeOneOutline() {
        val points = joined(box(0, 0, 40, 40), box(20, 20, 40, 40))
        assertEquals(8, points.size)
        assertEquals(1600.0 + 1600.0 - 400.0, area(points), 1e-6)
    }

    @Test
    fun aCrossOfTwoBoxesHasTwelveCorners() {
        val points = joined(box(0, 20, 60, 20), box(20, 0, 20, 60))
        assertEquals(12, points.size)
        assertEquals(1200.0 + 1200.0 - 400.0, area(points), 1e-6)
    }

    @Test
    fun boxesThatShareAnEdgeMakeOneBox() {
        val points = joined(box(0, 0, 30, 20), box(30, 0, 30, 20))
        assertEquals(4, points.size)
        assertEquals(1200.0, area(points), 1e-6)
        // A shorter box on the shared edge leaves a step above and below it.
        assertEquals(8, joined(box(0, 0, 30, 20), box(30, 5, 30, 10)).size)
    }

    @Test
    fun aShapeInsideOrEqualToAnotherAddsNothing() {
        assertEquals(1600.0, area(joined(box(0, 0, 40, 40), box(10, 10, 10, 10))), 1e-6)
        assertEquals(1600.0, area(joined(box(0, 0, 40, 40), box(0, 0, 40, 40))), 1e-6)
        assertEquals(4, joined(box(0, 0, 40, 40), box(0, 0, 40, 40), box(0, 0, 20, 40)).size)
    }

    @Test
    fun aBoxAndAnEllipseKeepTheEllipsesCurve() {
        val round = Outline.ellipse(Rect(20.mm, 0.mm, 40.mm, 40.mm))
        val points = joined(box(0, 0, 40, 40), round)
        // The box, and the half of the circle to its right, to within what straight pieces lose.
        assertEquals(1600.0 + PI * 400 / 2, area(points), 1.0)
        assertTrue(points.size > 40, "${points.size}")
        // Three shapes in a row join through the middle one.
        assertEquals(60.0 * 20, area(joined(box(0, 0, 25, 20), box(40, 0, 20, 20), box(20, 0, 25, 20))), 1e-6)
    }

    @Test
    fun shapesApartOrRoundAGapAreNotCombined() {
        assertEquals(Combined.Apart, Combine.union(listOf(box(0, 0, 10, 10), box(20, 0, 10, 10))))
        // Meeting at one corner is not touching along an edge.
        assertEquals(Combined.Apart, Combine.union(listOf(box(0, 0, 10, 10), box(10, 10, 10, 10))))
        val ring = listOf(box(0, 0, 30, 10), box(0, 20, 30, 10), box(0, 0, 10, 30), box(20, 0, 10, 30))
        assertEquals(Combined.Gap, Combine.union(ring))
    }

    @Test
    fun combinedShapesBecomeOnePathWithTheFirstShapesLook() {
        val a = Shape("a", "A", "color", Rect(10.mm, 10.mm, 40.mm, 40.mm), fill = Ink(0x112233))
        val b = Shape("b", "B", "color", Rect(30.mm, 30.mm, 40.mm, 40.mm), rotation = 45.0, fill = Ink(0x445566))
        val (path, _) = combined(listOf(a, b), "c", "Combined")
        assertEquals(Ink(0x112233), path!!.fill)
        assertTrue(path.closed)
        assertEquals(10.0, path.frame.x.mm, 1e-6)
        assertTrue(path.frame.right.mm > 70.0)
        assertTrue(combines(path) && !combines(TextFrame("t", "T", "color", a.frame)))
    }
}
