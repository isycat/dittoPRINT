package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.SavedGrid
import com.isycat.dittoprint.model.SavedPresets
import kotlin.test.Test
import kotlin.test.assertEquals

class GridPresetsTest {
    @Test
    fun aPresetBringsItsPaperToASheet() {
        val preset = allGridPresets(SavedPresets()).first { it.name == "Booklet" }
        val sheet = withGridPreset(PrintDocument.sheet(), preset)
        assertEquals(GridLayout.BOOKLET, sheet.grid)
        assertEquals(Paper.A4.size.turned(), sheet.sheet)
        assertEquals(2, sheet.grid!!.fits(sheet.sheet).perSheet)
    }

    @Test
    fun thePersonsGridsFollowTheShippedOnes() {
        val mine = SavedPresets().withGrid("Mine", GridLayout.STICKERS, Paper.LETTER.size)
        val all = allGridPresets(mine)
        assertEquals(GridLayout.presets.size + 1, all.size)
        assertEquals(SavedGrid(GridLayout.STICKERS.copy(preset = "Mine"), Paper.LETTER.size), all.last())
        assertEquals("US Letter portrait", paperName(all.last().paper))
        assertEquals("100 × 150 mm", paperName(com.isycat.dittoprint.model.Size(com.isycat.dittoprint.model.Length(100.0), com.isycat.dittoprint.model.Length(150.0))))
    }
}
