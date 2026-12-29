package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BacksTest {
    private fun sheet(count: Int, back: String = "back.png"): PrintDocument {
        val grid = GridLayout.CARD_SHEET.copy(printBacks = true, back = back, position = Anchor.TOP_LEFT)
        val blank = PrintDocument.sheet(grid)
        val layer = blank.layerFor(LayerRole.COLOR)!!.id
        return blank.copy(items = List(count) { GridItem("i$it", "Card $it", listOf(LayerImage(layer, "front$it.png"))) })
    }

    @Test
    fun aBackLiesBehindItsFrontOnceThePaperIsTurnedOverASideEdge() {
        val fronts = sheet(4)
        val backs = assertNotNull(fronts.backs())
        val fit = fronts.grid!!.fits(fronts.sheet)
        assertEquals(3, fit.columns)
        val cells = fronts.grid!!.cells(fronts.sheet)
        val behind = backs.grid!!.cells(backs.sheet)
        val width = fronts.sheet.width.mm
        // Front n and the cell that holds its back mirror each other across the sheet.
        val placed = backs.sheets().single().filterNotNull()
        for (index in 0 until 4) {
            val at = placed.indexOfFirst { it.id == "i$index-back" }
            assertTrue(at >= 0)
            assertEquals(cells[index].x.mm, width - behind[at].right.mm, 1e-9)
            assertEquals(cells[index].y.mm, behind[at].y.mm, 1e-9)
            assertEquals("back.png", placed[at].images.single().source)
        }
        // Cells with no front hold nothing, and the backs have no cut lines.
        assertEquals(fit.perSheet - 4, placed.count { it.images.isEmpty() })
        assertEquals(CutLines.NONE, backs.grid!!.cutLines)
        assertFalse(backs.grid!!.turned)
        assertNull(backs.backs())
    }

    @Test
    fun turnedOverTheTopEdgeTheRowsMirrorAndTheBacksAreTurned() {
        val fronts = sheet(4)
        val backs = assertNotNull(fronts.backs(overTop = true))
        val cells = fronts.grid!!.cells(fronts.sheet)
        val behind = backs.grid!!.cells(backs.sheet)
        val height = fronts.sheet.height.mm
        val placed = backs.sheets().single().filterNotNull()
        for (index in 0 until 4) {
            val at = placed.indexOfFirst { it.id == "i$index-back" }
            assertEquals(cells[index].x.mm, behind[at].x.mm, 1e-9)
            assertEquals(cells[index].y.mm, height - behind[at].bottom.mm, 1e-9)
        }
        assertTrue(backs.grid!!.turned)
        assertTrue(turnsOverTop(Size(Length(297.0), Length(210.0)), longEdge = true))
        assertFalse(turnsOverTop(Size(Length(210.0), Length(297.0)), longEdge = true))
        assertTrue(turnsOverTop(Size(Length(210.0), Length(297.0)), longEdge = false))
    }

    @Test
    fun anExportMakesEachSheetAndThenItsBack() {
        fun PrintDocument.said() = sides().map { "${it.sheet + 1}${if (it.back) " back" else ""} ${it.document.layers.filter(it::holds).map { layer -> layer.name }}" }
        assertEquals(listOf("1 [Cut, Color]", "1 back [Color]", "2 [Cut, Color]", "2 back [Color]"), sheet(11).said())
        assertEquals(listOf("1 [Cut, Color]"), sheet(2, back = "").said())
        // Only the tenth design has a back: the first sheet has none to print.
        val one = sheet(11, back = "").let { it.copy(items = it.items.mapIndexed { index, item -> if (index == 9) item.copy(back = "own.png") else item }) }
        assertEquals(listOf(0 to false, 1 to false, 1 to true), one.sides().map { it.sheet to it.back })
        assertEquals(listOf("1 []"), PrintDocument.sheet().said())
    }

    @Test
    fun aDesignsOwnBackWinsAndADocumentWithNoBackPictureHasNoBacks() {
        val none = sheet(2, back = "")
        assertFalse(none.hasBacks)
        assertNull(none.backs())
        val own = none.copy(items = none.items.mapIndexed { index, item -> if (index == 1) item.copy(back = "own.png") else item })
        val placed = assertNotNull(own.backs()).sheets().single().filterNotNull()
        assertEquals(listOf("own.png"), placed.flatMap { it.images }.map { it.source })
        assertFalse(own.copy(grid = own.grid!!.copy(printBacks = false)).hasBacks)
        // Every sheet of fronts has a sheet of backs.
        val many = sheet(11)
        assertEquals(many.sheets().size, assertNotNull(many.backs()).sheets().size)
    }
}
