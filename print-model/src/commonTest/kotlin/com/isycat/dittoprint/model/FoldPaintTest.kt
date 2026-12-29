package com.isycat.dittoprint.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What the folded view shows, looked up at points of the view and compared with the nearest face along the line of sight. */
class FoldPaintTest {
    private class Sight(yaw: Double, pitch: Double) {
        private val a = yaw * PI / 180
        private val b = pitch * PI / 180
        val name = "yaw $yaw pitch $pitch"
        val eye = Xyz(sin(a) * cos(b), sin(b), cos(a) * cos(b))
        val right = Xyz(cos(a), 0.0, -sin(a))
        val up = eye cross right
    }

    /** The outline of [corners] in the view. */
    private class Shape(corners: List<Xyz>, sight: Sight) {
        val xs = DoubleArray(corners.size) { corners[it] dot sight.right }
        val ys = DoubleArray(corners.size) { corners[it] dot sight.up }

        fun holds(x: Double, y: Double): Boolean {
            var inside = false
            for (i in xs.indices) {
                val j = if (i + 1 == xs.size) 0 else i + 1
                if ((ys[i] > y) != (ys[j] > y) && x < (xs[j] - xs[i]) * (y - ys[i]) / (ys[j] - ys[i]) + xs[i]) inside = !inside
            }
            return inside
        }

        /** Whether an edge passes so near that the point is on neither side for sure. */
        fun edgeAt(x: Double, y: Double): Boolean = xs.indices.any { i ->
            val j = if (i + 1 == xs.size) 0 else i + 1
            val dx = xs[j] - xs[i]
            val dy = ys[j] - ys[i]
            val long = dx * dx + dy * dy
            val along = if (long == 0.0) 0.0 else (((x - xs[i]) * dx + (y - ys[i]) * dy) / long).coerceIn(0.0, 1.0)
            hypot(x - xs[i] - dx * along, y - ys[i] - dy * along) < 0.02
        }
    }

    private val sights = listOf(Sight(28.0, 20.0), Sight(-28.0, 20.0), Sight(152.0, 20.0), Sight(208.0, 35.0), Sight(75.0, -30.0), Sight(-100.0, 60.0), Sight(3.0, 2.0), Sight(185.0, -70.0))

    /** Looks at [faces] at points all over the view: [each] gets the face painted last at a point and the one nearest there. */
    private fun look(faces: List<Face>, sight: Sight, points: Int = 24, each: (painted: Face, nearest: Face) -> Unit): Int {
        val parts = FoldPaint.ordered(faces, sight.eye).map { it.face to Shape(it.corners, sight) }
        val seen = faces.filter { abs(it.normal dot sight.eye) > 1e-3 }
        val shapes = seen.map { Shape(it.corners, sight) }
        if (shapes.isEmpty()) return 0
        val left = shapes.minOf { it.xs.min() }
        val low = shapes.minOf { it.ys.min() }
        val wide = shapes.maxOf { it.xs.max() } - left
        val high = shapes.maxOf { it.ys.max() } - low
        var looked = 0
        for (row in 0 until points) for (column in 0 until points) {
            val x = left + wide * (column + 0.437) / points
            val y = low + high * (row + 0.561) / points
            if (parts.any { it.second.edgeAt(x, y) }) continue
            val here = seen.indices.filter { shapes[it].holds(x, y) }.map { index ->
                val face = seen[index]
                val on = sight.right * x + sight.up * y
                face to ((face.corners[0] - on) dot face.normal) / (sight.eye dot face.normal)
            }
            if (here.isEmpty()) continue
            val top = here.maxOf { it.second }
            // Faces that meet at the point, and those that lie in one plane there.
            val close = here.filter { top - it.second < 0.2 }.map { it.first }
            if (close.any { face -> close.any { abs(abs(it.normal dot face.normal) - 1) > 1e-9 } }) continue
            val nearest = close.maxBy { if (it.normal dot sight.eye > 0) it.layer else -it.layer }
            each(parts.last { it.second.holds(x, y) }.first, nearest)
            looked++
        }
        return looked
    }

    @Test
    fun noHiddenFaceShowsThroughInAnyPresetAtAnyFold() {
        for (preset in KirigamiPreset.entries) {
            val pattern = Kirigami(preset).sized().pattern()
            var looked = 0
            for (step in 0..20) {
                val faces = pattern.folded(step / 20.0, preset.lies)
                for (sight in sights) looked += look(faces, sight) { painted, nearest ->
                    assertEquals(nearest.panel.id, painted.panel.id, "${preset.label}, folded ${step * 5}%, ${sight.name}")
                }
            }
            assertTrue(looked > 5000, "${preset.label}: $looked points")
        }
    }

    /** The panels of [pattern], folded shut, whose printed side shows. The inside may show too, through a slot. */
    private fun shown(pattern: FoldPattern, lying: Boolean = false): Set<String> {
        val out = mutableSetOf<String>()
        for (sight in sights) look(pattern.folded(1.0, lying), sight, 60) { painted, _ -> if (painted.normal dot sight.eye > 0) out += painted.panel.id }
        return out
    }

    @Test
    fun aClosedBoxShowsOnlyItsOutside() {
        val walls = setOf("front", "back", "left", "right")
        fun closed(preset: KirigamiPreset, change: Kirigami.() -> Kirigami = { this }) = shown(Kirigami(preset, thumbCut = false).change().sized().pattern(), preset.lies)
        for (preset in listOf(KirigamiPreset.TUCK_BOX, KirigamiPreset.STRAIGHT_TUCK, KirigamiPreset.REVERSE_TUCK, KirigamiPreset.HANGING_TAB)) assertEquals(walls + setOf("lid", "base"), closed(preset), preset.label)
        // The outer flaps of an overlapping box cover the inner ones; those of a slotted box meet in the middle.
        assertEquals(walls + setOf("back-top", "back-bottom"), closed(KirigamiPreset.FULL_OVERLAP) - setOf("front-top", "front-bottom", "left-top", "right-top", "left-bottom", "right-bottom"))
        assertTrue("glue" !in closed(KirigamiPreset.SLOTTED_BOX))
        assertEquals(walls + setOf("lid", "base"), closed(KirigamiPreset.MAILER))
        for (preset in listOf(KirigamiPreset.TOKEN_TRAY, KirigamiPreset.DECK_BOX, KirigamiPreset.LID_AND_BASE)) assertTrue(sightsFromBelow(preset).none { "tab" in it }, preset.label)
        assertTrue("tab" !in closed(KirigamiPreset.TENT_CARD))
        assertTrue("pocket-tab" !in closed(KirigamiPreset.DOCUMENT_WALLET))
    }

    /** What shows of a tray from under it, where only its outside does. */
    private fun sightsFromBelow(preset: KirigamiPreset): Set<String> {
        val out = mutableSetOf<String>()
        for (sight in listOf(20.0, 110.0, 200.0, 290.0).map { Sight(it, -25.0) }) look(Kirigami(preset).sized().pattern().folded(1.0, preset.lies), sight, 60) { painted, _ -> out += painted.panel.id }
        return out
    }

    @Test
    fun foldedPaperLiesInTheOrderItIsFolded() {
        fun from(preset: KirigamiPreset, sight: Sight): Set<String> = buildSet { look(Kirigami(preset).pattern().folded(1.0, preset.lies), sight, 60) { painted, _ -> add(painted.panel.id) } }
        val front = Sight(0.0, 0.0)
        val back = Sight(180.0, 0.0)
        assertEquals(setOf("panel-0"), from(KirigamiPreset.HALF_FOLD, front))
        assertEquals(setOf("panel-1"), from(KirigamiPreset.HALF_FOLD, back))
        assertEquals(setOf("panel-0"), from(KirigamiPreset.LETTER_FOLD, back))
        assertEquals(setOf("panel-2"), from(KirigamiPreset.Z_FOLD, front))
        assertEquals(setOf("panel-0"), from(KirigamiPreset.Z_FOLD, back))
        // The side flaps of an envelope show only beside the flaps that close over them.
        val pattern = Kirigami(KirigamiPreset.ENVELOPE).pattern()
        look(pattern.folded(1.0), back, 60) { painted, nearest -> assertEquals(nearest.panel.id, painted.panel.id) }
        assertEquals("top", pattern.folded(1.0).maxBy { if (it.normal.z < 0) it.layer else -it.layer }.panel.id)
    }

    @Test
    fun aBoxTracedFromLinesShowsOnlyItsOutside() {
        for (preset in listOf(KirigamiPreset.TUCK_BOX, KirigamiPreset.SLOTTED_BOX)) {
            val made = Kirigami(preset, thumbCut = false).sized().pattern()
            val lines = made.cuts().map { TraceLine(it.points, it.closed) } + made.folds().map { TraceLine(it.points, way = it.way, angle = 90.0) }
            val traced = assertNotNull(FoldTrace.pattern(lines))
            val glue = traced.panels.minBy { if (it.bounds.height.mm > made.panel("glue")!!.bounds.height.mm * 0.9) it.area else Double.MAX_VALUE }
            assertTrue(glue.id !in shown(traced), preset.label)
        }
    }

    @Test
    fun aCutFacesFurtherPartReachesUnderTheNearerOne() {
        fun size(part: FacePart): Double = part.corners.indices.fold(Xyz(0.0, 0.0, 0.0)) { sum, at -> sum + (part.corners[at] cross part.corners[(at + 1) % part.corners.size]) }.length / 2
        // Its top flaps pass through each other on the way down.
        val faces = Kirigami(KirigamiPreset.FULL_OVERLAP).pattern().folded(0.95)
        val eye = sights.first().eye
        val whole = faces.sumOf { it.panel.area }
        val exact = FoldPaint.ordered(faces, eye)
        assertTrue(exact.any { true in it.cut })
        assertEquals(whole, exact.sumOf(::size), 1e-3)
        assertTrue(FoldPaint.ordered(faces, eye, overlap = 0.5).sumOf(::size) > whole + 1)
    }
}
