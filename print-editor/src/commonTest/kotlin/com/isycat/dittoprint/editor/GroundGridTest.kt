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
    fun theFieldReachesEightRadiiAndNoFurther() {
        val under = Vec3(10.0, 0.0, -5.0)
        val pieces = GroundGrid.pieces(under, 30.0, dynamic = true)
        fun far(point: Vec3) = sqrt((point.x - under.x) * (point.x - under.x) + (point.z - under.z) * (point.z - under.z))
        val furthest = pieces.maxOf { maxOf(far(it.from), far(it.to)) }
        assertTrue(furthest <= 240.0 + 1e-6, "$furthest")
        assertTrue(furthest > 200.0, "$furthest")
        assertTrue(pieces.all { it.from.y == 0.0 && it.to.y == 0.0 })
        // Both axis lines are there, and fade as the rest does.
        assertTrue(pieces.any { it.axis == 1 && it.strength == 1f } && pieces.any { it.axis == 2 && it.strength < 0.5f })
    }

    @Test
    fun turningTheViewWorksNothingOutAgain() {
        val under = Vec3(0.0, 0.0, 0.0)
        GroundGrid.pieces(under, 42.0, dynamic = true)
        val before = GroundGrid.builds
        repeat(600) { GroundGrid.pieces(Vec3(0.0, 0.0, 0.0), 42.0, dynamic = true) }
        assertEquals(before, GroundGrid.builds)
        GroundGrid.pieces(under, 43.0, dynamic = true)
        assertEquals(before + 1, GroundGrid.builds)
    }
}
