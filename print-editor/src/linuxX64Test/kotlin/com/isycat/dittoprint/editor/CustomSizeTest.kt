package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.Paper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CustomSizeTest {
    @Test
    fun aCustomPageHasTheTypedSize() {
        val custom = CustomSize(cards = false).apply { width = 148.0; height = 100.0 }
        val document = custom.document()
        assertNull(document.grid)
        assertEquals(148.0, document.pages.single().size.width.mm)
        assertEquals(100.0, document.pages.single().size.height.mm)
        assertEquals(10.0, document.pages.single().margins.top.mm)
    }

    @Test
    fun aCustomCardSheetRepeatsTheTypedCard() {
        val custom = CustomSize(cards = true).apply { width = 50.0; height = 70.0 }
        val grid = custom.document().grid!!
        assertEquals("Custom", grid.preset)
        assertEquals(50.0, grid.cell.width.mm)
        assertEquals(70.0, grid.cell.height.mm)
        val fit = grid.fits(Paper.A4.size)
        assertEquals(4, fit.columns)
        assertEquals(4, fit.rows)
    }
}
