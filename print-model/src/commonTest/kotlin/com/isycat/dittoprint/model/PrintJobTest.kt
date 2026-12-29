package com.isycat.dittoprint.model

import com.isycat.dittoprint.export.Larger
import com.isycat.dittoprint.export.PrintOptions
import com.isycat.dittoprint.export.TurnSheets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PrintJobTest {
    private val a4 = Paper.A4.size

    @Test
    fun anA1PosterTakesNineA4Sheets() {
        val layout = PrintOptions(width = 594.mm, larger = Larger.TILES).layout(a4)
        assertEquals(594.0 / 210, layout.scale, 1e-9)
        assertEquals(3, layout.columns)
        assertEquals(3, layout.rows)
        assertEquals(listOf("A1", "B1", "C1", "A2", "B2", "C2", "A3", "B3", "C3"), layout.tiles.map { it.name })
        // The sheets stand upright, since lying down takes more of them.
        assertEquals(210.0, layout.sheet.width.mm, 1e-9)
        assertEquals(15, PrintOptions(width = 594.mm, larger = Larger.TILES, turnSheets = TurnSheets.LANDSCAPE).layout(a4).tiles.size)
    }

    @Test
    fun tilesCoverThePosterAndOverlapTheirNeighbours() {
        val layout = PrintOptions(width = 594.mm, larger = Larger.TILES).layout(a4)
        val first = layout.tiles.first().window
        val last = layout.tiles.last().window
        assertTrue(first.x.mm <= 0 && first.y.mm <= 0)
        assertTrue(last.right.mm >= 594 && last.bottom.mm >= 594.0 * 297 / 210)
        // Each printed area is the paper less the printer's margin; neighbours share the overlap.
        assertEquals(204.0, first.width.mm, 1e-9)
        assertEquals(6.0, layout.tiles[0].window.right.mm - layout.tiles[1].window.x.mm, 1e-9)
        assertEquals(6.0, layout.tiles[0].window.bottom.mm - layout.tiles[3].window.y.mm, 1e-9)
        // What the tiles have over is the same on both sides.
        assertEquals(-first.x.mm, last.right.mm - 594, 1e-9)
    }

    @Test
    fun aPageThatFitsIsOneTile() {
        val layout = PrintOptions(larger = Larger.TILES, paper = Paper.A3.size).layout(a4)
        assertEquals(1, layout.tiles.size)
    }

    @Test
    fun oneSheetLiesAsThePageDoesAndCentresIt() {
        val layout = PrintOptions().layout(a4.turned())
        assertEquals(297.0, layout.sheet.width.mm, 1e-9)
        assertEquals(1.0, layout.scale, 1e-9)
        // The printed area is 3 mm in from the paper's edge, so the page starts 3 mm before it.
        assertEquals(3.0, layout.tiles.single().window.x.mm, 1e-9)
        val fitted = PrintOptions(fitPage = true).layout(Paper.A3.size)
        assertEquals(204.0 / 297, fitted.scale, 1e-9)
    }

    @Test
    fun columnsPastZTakeTwoLetters() {
        val layout = PrintOptions(width = 6000.mm, larger = Larger.TILES).layout(a4)
        assertEquals("AA1", layout.tiles[26].name)
    }
}
