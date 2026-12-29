package com.isycat.dittoprint.model

import com.isycat.dittoprint.read.DrawnLine
import com.isycat.dittoprint.read.Drawing
import com.isycat.dittoprint.read.LineUse
import com.isycat.dittoprint.read.SavedRoles
import com.isycat.dittoprint.read.gaps
import com.isycat.dittoprint.read.joined
import kotlin.test.Test
import kotlin.test.assertEquals

class GapsTest {
    private fun p(x: Double, y: Double) = Point(Length(x), Length(y))
    private fun line(vararg points: Point, closed: Boolean = false) = DrawnLine(points.toList(), closed, "Cut", null)

    @Test
    fun endsThatNearlyMeetAreAGapAndJoiningMovesThemTogether() {
        val drawing = Drawing(
            listOf(
                line(p(0.0, 0.0), p(10.0, 0.0)),
                // Starts 0.2 mm from the first line's end.
                line(p(10.2, 0.0), p(10.0, 10.0)),
                // Meets the second line's end exactly: no gap.
                line(p(10.0, 10.0), p(0.0, 10.0)),
                // Far from everything.
                line(p(50.0, 50.0), p(60.0, 50.0)),
                // A closed line has no ends.
                line(p(0.0, 0.0), p(1.0, 0.0), p(1.0, 1.0), closed = true),
            ),
            Size(Length(60.0), Length(50.0)), "mm",
        )
        val all = drawing.lines.indices.toSet()
        val gaps = drawing.gaps(all)
        assertEquals(2, gaps.lines)
        assertEquals(0.2, gaps.widest.mm, 1e-9)
        val joined = drawing.joined(all)
        assertEquals(5, joined.lines.size)
        assertEquals(p(10.1, 0.0), joined.lines[0].points.last())
        assertEquals(p(10.1, 0.0), joined.lines[1].points.first())
        assertEquals(drawing.lines[2], joined.lines[2])
        assertEquals(drawing.lines[3], joined.lines[3])
        assertEquals(0, joined.gaps(all).lines)
        // Lines left out of the search are not joined, and a gap wider than the limit is none.
        assertEquals(0, drawing.gaps(setOf(0, 3)).lines)
        assertEquals(0, drawing.gaps(all, Length(0.1)).lines)
    }

    @Test
    fun savedRolesAreKeptAsTextAndReadBack() {
        val sets = listOf(
            SavedRoles("Box shop", mapOf("layer/CutLines" to LineUse.CUT, "colour/#0000FF" to LineUse.VALLEY)),
            SavedRoles("Laser", mapOf("layer/a=b\tc" to LineUse.IGNORE)),
        )
        val read = SavedRoles.read(SavedRoles.write(sets))
        assertEquals(sets[0], read[0])
        assertEquals(mapOf("layer/a=b c" to LineUse.IGNORE), read[1].uses)
        assertEquals(emptyList(), SavedRoles.read("\nonly a name\n\tlayer/x=CUT\nName\tlayer/x=NOTHING"))
        val replaced = SavedRoles.with(sets, SavedRoles("Laser", mapOf("layer/x" to LineUse.CUT)))
        assertEquals(listOf("Box shop", "Laser"), replaced.map { it.name })
        assertEquals(mapOf("layer/x" to LineUse.CUT), replaced[1].uses)
    }
}
