package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What is no longer offered still opens where a document has it. */
class EarlierPresetsTest {
    @Test
    fun documentsOfEarlierPresetsOpen() {
        for (document in listOf(PrintDocument.sheet(STICKERS), PrintDocument.sheet(NAME_BADGES), PrintDocument.kirigami(Kirigami(KirigamiPreset.TENT_CARD)))) {
            assertEquals(document, PrintFormat.read(PrintFormat.write(document)))
        }
    }

    @Test
    fun aSpreadsheetDocumentIsRefusedWithItsReason() {
        val saved = PrintFormat.write(PrintDocument.sheet(NAME_BADGES)) + "  merge:\n    source: \"guests.csv\"\n"
        assertEquals("it is a spreadsheet document, a type dittoPRINT no longer supports", assertFailsWith<IllegalArgumentException> { PrintFormat.read(saved) }.message)
    }

    @Test
    fun theyAreNotOffered() {
        assertEquals(listOf("Card sheet", "Business cards", "Booklet", "Tarot sheet"), GridLayout.presets.map { it.preset })
        assertFalse(KirigamiPreset.TENT_CARD in KirigamiPreset.offered)
        assertTrue(KirigamiPreset.ENVELOPE in KirigamiPreset.offered)
        assertEquals(19, KirigamiPreset.offered.size)
    }
}
