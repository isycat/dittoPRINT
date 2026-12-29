package com.isycat.dittoprint.model

import com.isycat.dittoprint.read.Drawing
import com.isycat.dittoprint.read.LineUse
import com.isycat.dittoprint.read.toDocument
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DrawingTest {
    private fun dxf(vararg pairs: Any) = pairs.joinToString("\n") { it.toString() } + "\n"

    @Test
    fun aDxfIsReadInMillimetresFromItsTopLeftCorner() {
        val text = dxf(
            0, "SECTION", 2, "HEADER", 9, "\$INSUNITS", 70, 1, 0, "ENDSEC",
            0, "SECTION", 2, "TABLES", 0, "TABLE", 2, "LAYER", 0, "LAYER", 2, "Folds", 62, 5, 0, "ENDTAB", 0, "ENDSEC",
            0, "SECTION", 2, "ENTITIES",
            0, "LINE", 8, "CutLines", 62, 1, 10, 1.0, 20, 1.0, 11, 3.0, 21, 1.0,
            0, "LWPOLYLINE", 8, "Folds", 90, 3, 70, 1, 10, 1.0, 20, 1.0, 10, 3.0, 20, 1.0, 10, 3.0, 20, 2.0,
            0, "CIRCLE", 8, "0", 10, 2.0, 20, 1.5, 40, 0.5,
            0, "ENDSEC", 0, "EOF",
        )
        val drawing = Drawing.read("box.dxf", text)
        assertEquals("in", drawing.units)
        assertEquals(50.8, drawing.size.width.mm, 1e-9)
        assertEquals(25.4, drawing.size.height.mm, 1e-9)
        val line = drawing.lines[0]
        assertEquals("CutLines", line.layer)
        assertEquals(0xFF0000, line.rgb)
        // The file counts up from the bottom: its lowest line is at the bottom here too.
        assertEquals(listOf(0.0 to 25.4, 50.8 to 25.4), line.points.map { it.x.mm to it.y.mm })
        val folds = drawing.lines[1]
        assertTrue(folds.closed)
        assertEquals(0x0000FF, folds.rgb, "a line takes its layer's colour")
        assertEquals(3, folds.points.size)
        val circle = drawing.lines[2]
        assertTrue(circle.closed)
        assertEquals(2 * PI * 12.7, circle.length, 0.1)
        assertEquals(LineUse.CUT, Drawing.guess(line.layer, line.rgb)!!.use)
        assertEquals("Layer name", Drawing.guess(line.layer, line.rgb)!!.by)
        assertEquals(LineUse.VALLEY, Drawing.guess("Folds", null)!!.use)
        assertEquals(LineUse.CUT, Drawing.guess("Layer 3", 0xFF0000)!!.use)
        assertEquals("Colour", Drawing.guess("Layer 3", 0xFF0000)!!.by)
        assertEquals(null, Drawing.guess("Layer 3", 0x123456))
    }

    @Test
    fun aDxfPolylineBulgeIsAnArc() {
        val text = dxf(0, "SECTION", 2, "ENTITIES", 0, "LWPOLYLINE", 8, "0", 90, 2, 70, 0, 10, 0.0, 20, 0.0, 42, 1.0, 10, 10.0, 20, 0.0, 0, "ENDSEC", 0, "EOF")
        val arc = Drawing.read("a.dxf", text).lines.single()
        // A bulge of 1 is half a circle on the chord.
        assertEquals(PI * 5, arc.length, 0.05)
        assertEquals(5.0, Drawing.read("a.dxf", text).size.height.mm, 0.01)
    }

    @Test
    fun anSvgIsReadThroughItsUnitsGroupsAndTransforms() {
        val text = """<?xml version="1.0"?>
            <!-- a comment with <path d="M0 0L9 9"/> in it -->
            <svg xmlns="http://www.w3.org/2000/svg" width="100mm" height="50mm" viewBox="0 0 200 100">
              <defs><path id="unused" d="M0 0L5 5"/></defs>
              <g id="Cut_lines" stroke="#e6007e">
                <rect x="20" y="10" width="40" height="20"/>
                <g transform="translate(100 0) scale(2)"><line x1="0" y1="5" x2="10" y2="5" style="stroke:rgb(0,0,255)"/></g>
              </g>
              <g inkscape:label="Folds" inkscape:groupmode="layer">
                <path d="M 10,10 h 20 v 10 H 10 z m 40 0 l 10 0"/>
                <path d="M0 0 C 0 10 10 10 10 0" stroke="orange"/>
                <circle cx="100" cy="50" r="10" display="none"/>
              </g>
            </svg>"""
        val drawing = Drawing.read("box.svg", text)
        assertEquals("mm", drawing.units)
        assertEquals(100.0, drawing.size.width.mm, 1e-9)
        assertEquals(5, drawing.lines.size, "what is hidden or only defined is left out")
        val rect = drawing.lines[0]
        assertEquals("Cut lines", rect.layer)
        assertEquals(0xE6007E, rect.rgb)
        assertTrue(rect.closed)
        assertEquals(listOf(10.0 to 5.0, 30.0 to 5.0, 30.0 to 15.0, 10.0 to 15.0), rect.points.map { it.x.mm to it.y.mm })
        val line = drawing.lines[1]
        assertEquals(0x0000FF, line.rgb)
        assertEquals(listOf(50.0 to 5.0, 60.0 to 5.0), line.points.map { it.x.mm to it.y.mm })
        val box = drawing.lines[2]
        assertEquals("Folds", box.layer)
        assertTrue(box.closed)
        assertEquals(4, box.points.size)
        // After z, a relative move starts from where the closed line began.
        assertEquals(listOf(25.0 to 5.0, 30.0 to 5.0), drawing.lines[3].points.map { it.x.mm to it.y.mm })
        val curve = drawing.lines[4]
        assertEquals(0xFFA500, curve.rgb)
        assertTrue(curve.points.size > 8 && abs(curve.points.last().x.mm - 5.0) < 1e-9)
        assertEquals(LineUse.MOUNTAIN, Drawing.guess("Layer 1", curve.rgb)!!.use)
    }

    @Test
    fun anSvgArcEndsWhereItSaysAndIsAsLongAsItsCircle() {
        val text = """<svg width="20mm" height="20mm" viewBox="0 0 20 20"><path d="M 0 10 A 10 10 0 0 1 20 10"/></svg>"""
        val arc = Drawing.read("a.svg", text).lines.single()
        assertEquals(PI * 10, arc.length, 0.05)
        assertEquals(20.0, arc.points.last().x.mm, 1e-9)
        assertTrue(arc.points.minOf { it.y.mm } < 0.01, "sweeping clockwise from the left goes over the top")
    }

    @Test
    fun aFileThatIsNotADrawingSaysWhy() {
        assertFailsWith<IllegalArgumentException> { Drawing.read("a.txt", "") }
        assertFailsWith<IllegalArgumentException> { Drawing.read("a.dxf", "hello\nworld\n") }
        assertFailsWith<IllegalArgumentException> { Drawing.read("a.svg", "<html></html>") }
    }

    @Test
    fun linesOnTopOfEachOtherAreFound() {
        val text = """<svg width="10mm" height="10mm" viewBox="0 0 10 10"><path d="M0 0L5 5"/><path d="M5 5L0 0"/><path d="M0 0L5 6"/></svg>"""
        assertEquals(listOf(1), Drawing.read("a.svg", text).doubles())
    }
}

class DrawingDocumentTest {
    @Test
    fun aDrawingBecomesADocumentWithALayerForEachUse() {
        val text = """<svg width="40mm" height="30mm" viewBox="0 0 40 30"><g id="cut"><rect x="0" y="0" width="40" height="30"/></g><g id="fold"><path d="M20 0V30"/></g><g id="notes"><path d="M0 0L1 1"/></g></svg>"""
        val drawing = Drawing.read("a.svg", text)
        val document = drawing.toDocument { Drawing.guess(it.layer, it.rgb)?.use ?: LineUse.IGNORE }
        val page = document.pages.first()
        assertEquals(60.0, page.size.width.mm, 1e-9)
        assertEquals(listOf(LayerRole.CUT, LayerRole.VALLEY_FOLD, LayerRole.COLOR, LayerRole.WHITE), document.layers.map { it.role })
        assertEquals(2, page.objects.size, "an ignored line is left out")
        val lines = document.cutLines(page)
        assertEquals(setOf(LayerRole.CUT, LayerRole.VALLEY_FOLD), lines.map { it.role }.toSet())
        // The fold stands in the middle of the sheet, top to bottom of the drawing.
        val fold = lines.first { it.role == LayerRole.VALLEY_FOLD }.outline.flattened()
        assertEquals(listOf(30.0 to 10.0, 30.0 to 40.0), fold.map { it.x.mm to it.y.mm })
        assertEquals(document, PrintFormat.read(PrintFormat.write(document)))
    }

    @Test
    fun twoEqualLinesCanHaveDifferentUses() {
        // The same two points twice: each line takes the use given for its own place in the file.
        val text = """<svg width="10mm" height="10mm" viewBox="0 0 10 10"><path d="M0 0L5 5"/><path d="M0 0L5 5"/><path d="M0 5H10"/></svg>"""
        val drawing = Drawing.read("a.svg", text)
        val page = drawing.toDocument(listOf(LineUse.CUT, LineUse.VALLEY, LineUse.IGNORE)).let { it to it.pages.first() }
        assertEquals(listOf("valley", "cut"), page.second.objects.map { it.layer })
        assertEquals(listOf(LayerRole.CUT, LayerRole.VALLEY_FOLD, LayerRole.COLOR, LayerRole.WHITE), page.first.layers.map { it.role })
    }
}
