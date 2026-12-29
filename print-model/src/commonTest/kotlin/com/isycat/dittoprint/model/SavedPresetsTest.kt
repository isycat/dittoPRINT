package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SavedPresetsTest {
    @Test
    fun savedPresetsReadBackAsWritten() {
        val grid = GridLayout.STICKERS.copy(cell = Size(40.mm, 40.mm), pitch = Size(44.mm, 44.mm))
        val saved = SavedPresets()
            .withGrid("Round 40", grid, Paper.LETTER.size)
            .withKirigami("Small box", Kirigami(KirigamiPreset.TUCK_BOX, width = 30.mm))
        val read = SavedPresets.read(saved.write())
        assertEquals(saved, read)
        assertEquals("Round 40", read.grids.single().grid.preset)
        assertEquals(30.0, read.kirigami.single().kirigami.width.mm)
    }

    @Test
    fun aNameIsHeldOnce() {
        val saved = SavedPresets().withGrid("Mine", GridLayout.LABELS, Paper.A4.size).withGrid("Mine", GridLayout.STICKERS, Paper.A4.size)
        assertEquals(GridLayout.STICKERS.cell, saved.grids.single().grid.cell)
        assertEquals(emptyList(), saved.withoutGrid("Mine").grids)
    }

    @Test
    fun whatDoesNotReadGivesNone() {
        assertEquals(SavedPresets(), SavedPresets.read(null))
        assertEquals(SavedPresets(), SavedPresets.read("grids: 7"))
    }

    @Test
    fun aSavedGridMayNotTakeAShippedName() {
        assertNotNull(SavedPresets.gridNameRefused(" card sheet "))
        assertNotNull(SavedPresets.gridNameRefused(""))
        assertNull(SavedPresets.gridNameRefused("My cards"))
    }

    @Test
    fun aKirigamiIsNamedByItsSizes() {
        assertEquals("Card tuck box, 65 × 90 × 20 mm", Kirigami(KirigamiPreset.TUCK_BOX).savedName())
    }
}
