package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.CutLine
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Outline
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.bridged
import com.isycat.dittoprint.model.mm
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CutterTest {
    private fun length(outline: Outline) = (listOf(outline.start) + outline.steps.map { it.to }).let { if (outline.closed) it + outline.start else it }
        .zipWithNext().sumOf { (a, b) -> hypot((b.x - a.x).mm, (b.y - a.y).mm) }

    @Test
    fun bridgesLeaveEveryCornerOfARectangleUncut() {
        val box = Rect(10.mm, 20.mm, 60.mm, 40.mm)
        val parts = Outline.rect(box).bridged(0.5.mm)
        assertEquals(4, parts.size)
        assertTrue(parts.none { it.closed })
        assertTrue(abs(parts.sumOf(::length) - (200.0 - 4)) < 1e-6, "0.5 mm on each side of 4 corners: ${parts.sumOf(::length)}")
        val corners = listOf(box.x to box.y, box.right to box.y, box.right to box.bottom, box.x to box.bottom)
        for (part in parts) for (end in listOf(part.start, part.steps.last().to)) assertTrue(corners.any { (x, y) -> abs(hypot((end.x - x).mm, (end.y - y).mm) - 0.5) < 1e-6 })
    }

    @Test
    fun roundOutlinesAndFoldsKeepTheirLines() {
        val round = Outline.ellipse(Rect(0.mm, 0.mm, 30.mm, 30.mm))
        assertEquals(listOf(round), round.bridged(0.5.mm))
        val fold = CutLine(LayerRole.VALLEY_FOLD, Outline.rect(Rect(0.mm, 0.mm, 30.mm, 30.mm)))
        assertEquals(listOf(fold), CutFiles.bridged(listOf(fold)))
        assertEquals(4, CutFiles.bridged(listOf(fold.copy(role = LayerRole.CUT))).size)
    }

    @Test
    fun theMarksStandAtTheInsetAndLeaveTheCuttingAreaBetween() {
        val sheet = Size(210.mm, 297.mm)
        val boxes = CutterMarks.boxes(sheet, 10.mm)
        assertEquals(10.0, boxes.minOf { it.x.mm })
        assertEquals(200.0, boxes.maxOf { it.right.mm })
        assertEquals(287.0, boxes.maxOf { it.bottom.mm })
        val area = CutterMarks.area(sheet, 10.mm)
        assertEquals(184.0 to 271.0, area.width.mm to area.height.mm)
    }
}
