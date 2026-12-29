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
            // A hole is cut inside a panel, and is no edge of one.
            val all = pattern.panels.sumOf { perimeter(it) } + pattern.holes.sumOf { length(PatternLine(null, it, closed = true)) }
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

    @Test
    fun aHangingTabsHoleIsCutInsideItsBack() {
        val pattern = Kirigami(KirigamiPreset.HANGING_TAB).pattern()
        val hole = pattern.holes.single()
        val back = pattern.panel("back")!!.bounds
        assertTrue(hole.all { it.x > back.x && it.x < back.right && it.y > back.y && it.y < back.bottom })
        // The back stands over the front by the tab the box hangs by.
        assertTrue(near(pattern.panel("front")!!.bounds.y.mm - back.y.mm, 30.0))
        assertEquals(1, pattern.cuts().count { it.closed && it.points.size == hole.size })
    }

    @Test
    fun aCrashLockBasesCornersTakeGlueAndASnapLockBaseTakesNone() {
        val crash = Kirigami(KirigamiPreset.CRASH_LOCK).pattern()
        assertEquals(setOf("glue", "base-front-corner", "base-back-corner"), crash.panels.filter { it.glue }.map { it.id }.toSet())
        val snap = Kirigami(KirigamiPreset.SNAP_LOCK).pattern()
        assertEquals(setOf("glue"), snap.panels.filter { it.glue }.map { it.id }.toSet())
        assertEquals(8, snap.panel("base-front")!!.corners.size)
    }

    @Test
    fun dividersDoNotFoldAndAWalletFoldsShut() {
        val dividers = Kirigami(KirigamiPreset.CARD_DIVIDERS).pattern()
        assertEquals(3, dividers.panels.size)
        assertTrue(dividers.folds().isEmpty())
        assertEquals(3, dividers.cuts().count { it.closed })
        val wallet = Kirigami(KirigamiPreset.DOCUMENT_WALLET).pattern()
        val faces = wallet.folded(1.0).associateBy { it.panel.id }
        // Folded, the front and the pocket lie behind the back, within its outline.
        val back = faces.getValue("back").corners
        for (id in listOf("front", "pocket")) for (corner in faces.getValue(id).corners) {
            assertTrue(corner.z < 0.5, "$id $corner")
            assertTrue(corner.x > back.minOf { it.x } - 1 && corner.x < back.maxOf { it.x } + 1, "$id $corner")
        }
    }

    @Test
    fun aPanelsGlueCanBeSetAndItsArtworkTurnsAboutItsMiddle() {
        val plain = Kirigami(KirigamiPreset.TUCK_BOX)
        assertTrue(plain.pattern().panel("glue")!!.glue && !plain.pattern().panel("front")!!.glue)
        val set = plain.copy(glue = mapOf("front" to true, "glue" to false)).pattern()
        assertEquals(listOf("front"), set.panels.filter { it.glue }.map { it.id })
        val front = set.panel("front")!!
        val middle = front.bounds.centre
        assertTrue(front.holds(middle) && !front.holds(Point(front.bounds.x - 1.mm, middle.y)))
        // A text 10 mm above the middle stands 10 mm to its right after a quarter turn.
        val text = TextFrame("t", "T", "color", Rect(middle.x - 20.mm, middle.y - 15.mm, 40.mm, 10.mm))
        val turned = Frames.turned(text, middle, 90.0)
        assertTrue(near(turned.frame.centre.x.mm, middle.x.mm + 10) && near(turned.frame.centre.y.mm, middle.y.mm), "${turned.frame}")
        assertEquals(90.0, turned.rotation)
        assertEquals(Size(40.mm, 10.mm), turned.frame.size)
        // Only the artwork on the panel turns.
        val document = PrintDocument.kirigami(plain)
        val pageId = document.pages.first().id
        val away = text.copy(id = "u", frame = Rect(front.bounds.x - 60.mm, middle.y, 40.mm, 10.mm))
        val both = document.withPage(document.pages.first().copy(objects = listOf(text, away)))
        val after = both.withArtworkTurned(pageId, front).page(pageId)!!
        assertEquals(listOf(90.0, 0.0), after.objects.map { it.rotation })
    }

    @Test
    fun aTurnedFoldFoldsTheOtherWayAndMovesToItsOwnLayer() {
        val box = Kirigami(KirigamiPreset.TUCK_BOX).sized()
        val step = box.pattern().steps.first()
        val other = if (step.way == FoldWay.AWAY) FoldWay.TOWARDS else FoldWay.AWAY
        val turned = box.copy(ways = mapOf(step.name to other)).pattern()
        assertEquals(other, turned.steps.first { it.name == step.name }.way)
        assertEquals(box.pattern().steps.filter { it.name != step.name }.map { it.way }, turned.steps.filter { it.name != step.name }.map { it.way })
        assertEquals(setOf(FoldWay.AWAY, FoldWay.TOWARDS), turned.steps.map { it.way }.toSet())
    }

    @Test
    fun aTextStyleIsReplacedByNameAndANewOneIsAdded() {
        val document = PrintDocument.blankPage()
        val style = document.textStyles.first().style.copy(sizePt = 33.0)
        val changed = document.withTextStyle(document.textStyles.first().name, style)
        assertEquals(document.textStyles.size, changed.textStyles.size)
        assertEquals(style, changed.textStyles.first().style)
        assertEquals(document.textStyles.map { it.name } + "Quote", document.withTextStyle("Quote", style).textStyles.map { it.name })
    }

    @Test
    fun aSizeSetByHandReplacesTheCardsAndKeepsTheOtherSizes() {
        val fromCards = Kirigami(KirigamiPreset.TUCK_BOX).sized()
        val wider = fromCards.sizedByHand(width = 70.mm)
        assertEquals(null, wider.cards)
        assertEquals(listOf(70.mm, fromCards.height, fromCards.depth), listOf(wider.width, wider.height, wider.depth))
        assertEquals(wider, wider.sized())
    }

    /** A size is dragged through every number down to the least, so none may stop the pattern from being made. */
    @Test
    fun everyPresetIsMadeAtSmallSizes() {
        val small = listOf(1.0, 5.0, 20.0, 100.0)
        val wrong = mutableListOf<String>()
        for (preset in KirigamiPreset.entries) for (width in small) for (height in small) for (depth in small) for (board in listOf(0.0, 0.5, 5.0)) for (flap in listOf(0.0, 30.0)) {
            val kirigami = Kirigami(preset, Length(width), Length(height), Length(depth), null, preset.board.copy(thickness = Length(board)), Length(flap), Length(flap))
            val made = runCatching { kirigami.pattern().panels.flatMap { it.corners }.all { it.x.mm.isFinite() && it.y.mm.isFinite() } }
            if (made.getOrNull() != true) wrong += "${preset.label} $width × $height × $depth, board $board, flaps $flap: ${made.exceptionOrNull()?.message ?: "a corner has no place"}"
        }
        assertEquals(emptyList(), wrong.take(10), "${wrong.size} wrong")
    }
}
