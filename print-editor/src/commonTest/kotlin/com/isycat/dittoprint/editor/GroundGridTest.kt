package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.Vec3
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GroundGridTest {
    @Test
    fun theFieldIsFullOverItsInnerHalfAndGoneAtItsEdge() {
        assertEquals(1.0, GroundGrid.strength(0.0, 80.0, dynamic = true))
        assertEquals(1.0, GroundGrid.strength(40.0, 80.0, dynamic = true))
        assertEquals(0.5, GroundGrid.strength(60.0, 80.0, dynamic = true), 1e-9)
        assertEquals(0.0, GroundGrid.strength(80.0, 80.0, dynamic = true))
    }

    @Test
    fun theFallbackFallsWithTheSquaredDistance() {
        assertEquals(1.0, GroundGrid.strength(0.0, 40.0, dynamic = false))
        assertEquals(0.75, GroundGrid.strength(20.0, 40.0, dynamic = false), 1e-9)
        assertEquals(0.0, GroundGrid.strength(40.0, 40.0, dynamic = false))
    }

    @Test
    fun theFieldReachesFourRadiiAndNoFurther() {
        val under = Vec3(10.0, 0.0, -5.0)
        val pieces = GroundGrid.pieces(under, GroundGrid.reach(30.0, 1.0, dynamic = true), 5.0, dynamic = true)
        fun far(point: Vec3) = sqrt((point.x - under.x) * (point.x - under.x) + (point.z - under.z) * (point.z - under.z))
        val furthest = pieces.maxOf { maxOf(far(it.from), far(it.to)) }
        assertTrue(furthest <= 120.0 + 1e-6, "$furthest")
        assertTrue(furthest > 100.0, "$furthest")
        assertTrue(pieces.all { it.from.y == 0.0 && it.to.y == 0.0 })
        // Both axis lines are there, and fade as the rest does.
        assertTrue(pieces.any { it.line == GridLine.ACROSS && it.strength == 1f } && pieces.any { it.line == GridLine.TOWARDS && it.strength < 0.5f })
    }

    @Test
    fun everyFifthLineIsStrong() {
        val pieces = GroundGrid.pieces(Vec3(0.0, 0.0, 0.0), 240.0, 5.0, dynamic = true)
        fun along(line: GridLine) = pieces.filter { it.line == line && it.from.z == it.to.z }.map { it.from.z }.toSet()
        assertTrue(along(GridLine.STRONG).isNotEmpty() && along(GridLine.STRONG).all { it % 25.0 == 0.0 })
        assertTrue(along(GridLine.THIN).isNotEmpty() && along(GridLine.THIN).all { it % 5.0 == 0.0 && it % 25.0 != 0.0 })
    }

    @Test
    fun theSpacingFollowsTheZoomInRoundSteps() {
        val steps = listOf(0.2, 0.5, 1.0, 2.0, 8.0).map { GroundGrid.step(6.0 * it, 24f) }
        listOf(20.0, 10.0, 5.0, 2.0, 0.5).zip(steps) { expected, step -> assertEquals(expected, step, 1e-9) }
    }

    @Test
    fun onlyTheFallbackReachGoesByTheZoom() {
        assertEquals(120.0, GroundGrid.reach(30.0, 1.0, dynamic = true))
        assertEquals(120.0, GroundGrid.reach(30.0, 8.0, dynamic = true))
        assertEquals(120.0, GroundGrid.reach(30.0, 1.0, dynamic = false))
        assertEquals(15.0, GroundGrid.reach(30.0, 8.0, dynamic = false))
    }

    @Test
    fun turningTheViewWorksNothingOutAgain() {
        val under = Vec3(0.0, 0.0, 0.0)
        GroundGrid.pieces(under, 168.0, 5.0, dynamic = true)
        val before = GroundGrid.builds
        repeat(600) { GroundGrid.pieces(Vec3(0.0, 0.0, 0.0), 168.0, 5.0, dynamic = true) }
        assertEquals(before, GroundGrid.builds)
        GroundGrid.pieces(under, 172.0, 5.0, dynamic = true)
        assertEquals(before + 1, GroundGrid.builds)
    }
}
