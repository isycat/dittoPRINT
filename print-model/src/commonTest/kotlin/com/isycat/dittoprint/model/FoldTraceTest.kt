package com.isycat.dittoprint.model

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FoldTraceTest {
    private fun p(x: Double, y: Double) = Point(Length(x), Length(y))
    private fun cut(vararg at: Pair<Double, Double>, closed: Boolean = false) = TraceLine(at.map { p(it.first, it.second) }, closed)
    private fun fold(way: FoldWay, angle: Double, vararg at: Pair<Double, Double>) = TraceLine(at.map { p(it.first, it.second) }, way = way, angle = angle)
    private fun area(panel: FoldPanel) = abs(panel.corners.indices.sumOf { i ->
        val a = panel.corners[i]
        val b = panel.corners[(i + 1) % panel.corners.size]
        a.x.mm * b.y.mm - b.x.mm * a.y.mm
    } / 2)

    /** A strip of three squares with two folds across it: a base with a panel each side. */
    private val strip = listOf(
        cut(0.0 to 0.0, 90.0 to 0.0, 90.0 to 30.0, 0.0 to 30.0, closed = true),
        fold(FoldWay.TOWARDS, 90.0, 20.0 to 0.0, 20.0 to 30.0),
        fold(FoldWay.AWAY, 60.0, 60.0 to 0.0, 60.0 to 30.0),
    )

    @Test
    fun foldsAcrossAnOutlineMakePanels() {
        val pattern = assertNotNull(FoldTrace.pattern(strip))
        assertEquals(3, pattern.panels.size)
        val base = pattern.panels.first()
        assertNull(base.parent)
        assertEquals(40.0 * 30.0, area(base), 1e-6)
        assertEquals(4, base.corners.size)
        val small = pattern.panels.first { abs(area(it) - 20.0 * 30.0) < 1e-6 }
        assertEquals(base.id, small.parent)
        assertEquals(FoldWay.TOWARDS, small.way)
        assertEquals(90.0, small.angle)
        assertEquals(setOf(p(20.0, 0.0), p(20.0, 30.0)), setOf(small.hinge!!.first, small.hinge!!.second))
        val large = pattern.panels.first { abs(area(it) - 30.0 * 30.0) < 1e-6 }
        assertEquals(FoldWay.AWAY, large.way)
        assertEquals(60.0, large.angle)
    }

    @Test
    fun aPanelFoldedUpStandsOnItsHinge() {
        val pattern = assertNotNull(FoldTrace.pattern(strip))
        val faces = pattern.folded(1.0)
        val small = faces.first { abs(area(it.panel) - 600.0) < 1e-6 }
        // Folded to 90 degrees its far edge is 20 mm off the sheet, over the hinge.
        val far = small.at(p(0.0, 15.0))
        assertEquals(20.0, far.x, 1e-6)
        assertEquals(20.0, abs(far.z), 1e-6)
    }

    @Test
    fun endsThatNearlyMeetAreJoinedAndStraysAreLeftOut() {
        val lines = listOf(
            cut(0.0 to 0.0, 50.0 to 0.0), cut(50.02 to 0.01, 50.0 to 40.0), cut(50.0 to 40.0, 0.0 to 40.0), cut(0.0 to 40.0, 0.0 to 0.0),
            // A fold that stops in the open, and one that ends on the outline's sides without a point there.
            fold(FoldWay.AWAY, 90.0, 10.0 to 10.0, 30.0 to 10.0),
            fold(FoldWay.AWAY, 90.0, 0.0 to 25.0, 50.0 to 25.0),
        )
        val pattern = assertNotNull(FoldTrace.pattern(lines))
        assertEquals(2, pattern.panels.size)
        assertEquals(50.0 * 40.0, pattern.panels.sumOf(::area), 0.5)
    }

    @Test
    fun aClosedCutInsideAPanelIsAHole() {
        val pattern = assertNotNull(FoldTrace.pattern(strip + cut(30.0 to 10.0, 40.0 to 10.0, 40.0 to 20.0, 30.0 to 20.0, closed = true)))
        assertEquals(3, pattern.panels.size)
        assertEquals(1, pattern.holes.size)
    }

    @Test
    fun aFoldDrawnInPartsIsOneHinge() {
        val lines = listOf(
            cut(0.0 to 0.0, 40.0 to 0.0, 40.0 to 60.0, 0.0 to 60.0, closed = true),
            fold(FoldWay.AWAY, 90.0, 0.0 to 30.0, 15.0 to 30.0), fold(FoldWay.AWAY, 90.0, 15.0 to 30.0, 40.0 to 30.0),
        )
        val pattern = assertNotNull(FoldTrace.pattern(lines))
        val hung = pattern.panels.single { it.parent != null }
        assertEquals(setOf(p(0.0, 30.0), p(40.0, 30.0)), setOf(hung.hinge!!.first, hung.hinge!!.second))
        assertEquals(4, hung.corners.size)
    }

    @Test
    fun linesThatBoundNothingMakeNoPattern() {
        assertNull(FoldTrace.pattern(listOf(cut(0.0 to 0.0, 10.0 to 0.0, 10.0 to 10.0))))
        assertNull(FoldTrace.pattern(emptyList()))
    }

    @Test
    fun aTuckBoxComesBackFromItsOwnLines() {
        val made = Kirigami(KirigamiPreset.TUCK_BOX).pattern()
        val lines = made.cuts().map { TraceLine(it.points, it.closed) } + made.folds().map { TraceLine(it.points, way = it.way, angle = 90.0) }
        val traced = assertNotNull(FoldTrace.pattern(lines))
        assertEquals(made.panels.size, traced.panels.size)
        assertEquals(made.panels.sumOf(::area), traced.panels.sumOf(::area), 0.5)
        assertTrue(traced.panels.count { it.parent == null } == 1)
    }
}
