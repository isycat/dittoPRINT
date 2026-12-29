package com.isycat.dittoprint.model

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FoldTest {
    private fun near(a: Double, b: Double, by: Double = 1e-6) = abs(a - b) < by

    private fun length(line: PatternLine): Double {
        val points = if (line.closed) line.points + line.points.first() else line.points
        return points.zipWithNext().sumOf { (a, b) -> kotlin.math.hypot(b.x.mm - a.x.mm, b.y.mm - a.y.mm) }
    }

    private fun perimeter(panel: FoldPanel) = length(PatternLine(null, panel.corners, closed = true))

    @Test
    fun everyPresetMakesAPatternWhoseEdgesAreAllCutOrFolded() {
        for (preset in KirigamiPreset.entries) {
            val pattern = Kirigami(preset).sized().pattern()
            assertTrue(pattern.panels.isNotEmpty(), preset.label)
            assertTrue(near(pattern.bounds.x.mm, 0.0) && near(pattern.bounds.y.mm, 0.0), "${preset.label} starts at the corner")
            for (panel in pattern.panels) {
                assertEquals(panel.parent == null, panel.hinge == null, "${preset.label} ${panel.id}")
                panel.parent?.let { assertTrue(pattern.panel(it) != null, "${preset.label} ${panel.id} has its parent") }
            }
            assertEquals(pattern.panels.size, pattern.panels.map { it.id }.toSet().size, "${preset.label} ids")
            // Every edge is cut once, or is a hinge, which two panels share.
            val cut = pattern.cuts().sumOf { length(it) }
            val folded = pattern.folds().sumOf { length(it) }
            val all = pattern.panels.sumOf { perimeter(it) }
            assertTrue(cut > 0, preset.label)
            assertTrue(cut + 2 * folded <= all + 1e-3, "${preset.label}: cut $cut, folded $folded, edges $all")
        }
    }

    @Test
    fun aHingeLiesOnAnEdgeOfBothPanels() {
        fun onEdge(panel: FoldPanel, point: Point): Boolean = panel.corners.indices.any { index ->
            val a = panel.corners[index]
            val b = panel.corners[(index + 1) % panel.corners.size]
            val long = kotlin.math.hypot(b.x.mm - a.x.mm, b.y.mm - a.y.mm)
            val off = abs((point.x.mm - a.x.mm) * (b.y.mm - a.y.mm) - (point.y.mm - a.y.mm) * (b.x.mm - a.x.mm)) / long
            val along = ((point.x.mm - a.x.mm) * (b.x.mm - a.x.mm) + (point.y.mm - a.y.mm) * (b.y.mm - a.y.mm)) / (long * long)
            off < 1e-6 && along > -1e-6 && along < 1 + 1e-6
        }
        for (preset in KirigamiPreset.entries) {
            val pattern = Kirigami(preset).sized().pattern()
            for (panel in pattern.panels) {
                val hinge = panel.hinge ?: continue
                val parent = pattern.panel(panel.parent!!)!!
                for (end in listOf(hinge.first, hinge.second)) {
                    assertTrue(onEdge(panel, end), "${preset.label} ${panel.id}: hinge on its own edge")
                    assertTrue(onEdge(parent, end), "${preset.label} ${panel.id}: hinge on the edge of ${parent.id}")
                }
            }
        }
    }

    @Test
    fun foldingKeepsEveryPanelsShapeAndItsHingeOnItsParent() {
        for (preset in KirigamiPreset.entries) {
            val pattern = Kirigami(preset).sized().pattern()
            for (progress in listOf(0.0, 0.37, 1.0)) {
                val faces = pattern.folded(progress).associateBy { it.panel.id }
                for (face in faces.values) {
                    val flat = face.panel.corners
                    for (index in flat.indices) {
                        val a = flat[index]
                        val b = flat[(index + 1) % flat.size]
                        val before = kotlin.math.hypot(b.x.mm - a.x.mm, b.y.mm - a.y.mm)
                        val after = (face.corners[(index + 1) % flat.size] - face.corners[index]).length
                        assertTrue(near(before, after, 1e-6), "${preset.label} ${face.panel.id}")
                    }
                    val hinge = face.panel.hinge ?: continue
                    val parent = faces[face.panel.parent]!!
                    for (end in listOf(hinge.first, hinge.second)) assertTrue((face.at(end) - parent.at(end)).length < 1e-6, "${preset.label} ${face.panel.id} stays on its hinge")
                }
            }
            // Flat, nothing leaves the sheet.
            assertTrue(pattern.folded(0.0).all { face -> face.corners.all { near(it.z, 0.0) } }, preset.label)
        }
    }

    @Test
    fun aTuckBoxFoldsToItsSize() {
        val made = Kirigami(KirigamiPreset.TUCK_BOX).sized()
        assertEquals(65.0, made.width.mm, 1e-9)
        assertEquals(90.0, made.height.mm, 1e-9)
        assertEquals(20.0, made.depth.mm, 1e-9)
        val pattern = made.pattern()
        val faces = pattern.folded(1.0)
        // The walls and ends of the closed box lie within its outside size, behind the front.
        val walls = faces.filter { it.panel.id in setOf("front", "back", "left", "right", "lid", "base") }
        val xs = walls.flatMap { it.corners }.map { it.x }
        val ys = walls.flatMap { it.corners }.map { it.y }
        val zs = walls.flatMap { it.corners }.map { it.z }
        assertEquals(65.5, xs.max() - xs.min(), 1e-6)
        assertEquals(90.5, ys.max() - ys.min(), 1e-6)
        assertEquals(20.5, zs.max() - zs.min(), 1e-6)
        assertTrue(zs.max() < 1e-6, "an outside print folds away from whoever looks at it")
        // The back is opposite the front, facing the other way.
        val back = faces.first { it.panel.id == "back" }
        assertTrue(back.corners.all { near(it.z, -20.5) })
    }

    @Test
    fun foldsAreMadeInOrder() {
        val pattern = Kirigami(KirigamiPreset.TUCK_BOX).sized().pattern()
        val steps = pattern.steps
        assertEquals(listOf("Left side", "Right side", "Back", "Glue flap"), steps.take(4).map { it.name })
        // Half way through the first fold, only its panel and what hangs on it have left the sheet.
        val faces = pattern.folded(0.5 / steps.size)
        assertTrue(faces.first { it.panel.id == "right" }.corners.all { near(it.z, 0.0) })
        assertTrue(faces.first { it.panel.id == "left" }.corners.any { it.z < -1.0 })
    }

    @Test
    fun aTrayStandsOnItsBaseWithItsWallsUp() {
        val pattern = Kirigami(KirigamiPreset.TOKEN_TRAY).pattern()
        val faces = pattern.folded(1.0, lying = true)
        val base = faces.first { it.panel.id == "base" }
        assertTrue(base.corners.all { near(it.y, 0.0) })
        assertTrue(near(base.normal.y, -1.0), "the printed side of the base is underneath")
        val walls = faces.filter { it.panel.id in setOf("left", "right", "front", "back") }
        assertTrue(walls.all { wall -> wall.corners.all { it.y > -1e-6 } && wall.corners.any { near(it.y, 25.5) } })
    }

    @Test
    fun aTentCardClosesOverItsBase() {
        val made = Kirigami(KirigamiPreset.TENT_CARD)
        val faces = made.pattern().folded(1.0, lying = true).associateBy { it.panel.id }
        // The free edge of the back face comes down on the far edge of the base.
        val back = faces["back"]!!
        val base = faces["base"]!!
        val free = back.at(back.panel.corners[0])
        val far = base.at(base.panel.corners[3])
        assertTrue((free - far).length < 1e-6 || (free - base.at(base.panel.corners[2])).length < 1e-6, "back meets base: $free, $far")
    }

    @Test
    fun aKirigamiDocumentShowsItsPatternOnItsLayersAndKeepsItInTheFile() {
        val document = PrintDocument.kirigami(Kirigami(KirigamiPreset.TUCK_BOX, fills = mapOf("front" to Ink(0x4B2A86))))
        val page = document.pages.first()
        val shown = document.shown(page)
        assertTrue(shown.any { it.layer == "cut" })
        assertTrue(shown.any { it.layer == "crease" })
        assertEquals(1, shown.count { it is PathLine && it.fill != null })
        val bounds = document.pattern()!!.bounds
        assertTrue(bounds.x.mm > 0 && bounds.right < page.size.width && bounds.y.mm > 0 && bounds.bottom < page.size.height, "the pattern is on the sheet")
        assertEquals(document.pattern()!!.cuts().size + document.pattern()!!.folds().size, document.cutLines(page).size)
        assertEquals(document, PrintFormat.read(PrintFormat.write(document)))
        // A sheet with folds both ways has a layer for each.
        val zigzag = PrintDocument.kirigami(Kirigami(KirigamiPreset.Z_FOLD))
        assertEquals(setOf(LayerRole.VALLEY_FOLD, LayerRole.MOUNTAIN_FOLD), zigzag.cutLines(zigzag.pages.first()).map { it.role }.toSet() - LayerRole.CUT)
    }
}
