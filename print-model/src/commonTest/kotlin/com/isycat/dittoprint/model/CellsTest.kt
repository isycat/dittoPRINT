package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CellsTest {
    private fun deck(names: String, copies: Int = 1) =
        PrintDocument.sheet().let { it.copy(grid = it.grid!!.copy(copies = copies), items = names.map { name -> GridItem("$name", "$name") }, nextId = 100) }

    /** What each cell of the sheets holds, a point for an empty one. */
    private val PrintDocument.shown get() = sheets().joinToString("|") { sheet -> sheet.joinToString("") { it?.name ?: "." } }
    private fun PrintDocument.move(ids: String, cell: Int) = movingItems(ids.map { "$it" }.toSet(), cell)

    @Test fun aCardStaysInTheEmptyCellItIsMovedTo() {
        val document = deck("a").move("a", 4)
        assertEquals("....a", document.shown)
        assertEquals(document.grid!!.cells(document.sheet)[4], document.placed(0).single().box)
        assertEquals("a", document.move("a", 0).shown)
        assertEquals("ab.d...c", deck("abcd").move("c", 7).shown)
    }

    @Test fun onAnotherCardTheOnesBetweenMoveOverToTheNearestEmptyCell() {
        assertEquals("bcad", deck("abcd").move("a", 2).shown)
        val gap = deck("abcd").move("b", 6)
        assertEquals("a.cd..b", gap.shown)
        assertEquals(".cad..b", gap.move("a", 2).shown)
        assertEquals("abcd", gap.move("b", 2).move("a", 0).closingGaps().shown)
        assertEquals("a.bcd", gap.move("b", 2).shown)
    }

    @Test fun severalCardsTakeTheNextEmptyCells() {
        assertEquals("..c.ab", deck("abc").move("ab", 4).shown)
        assertEquals("..c.d..ab", deck("abcd").move("d", 4).move("ab", 7).shown)
        assertEquals("..cadb", deck("abcd").move("d", 4).move("b", 5).move("ab", 3).shown)
    }

    @Test fun copiesOfACardStayTogether() {
        assertEquals("aabb", deck("ab", 2).shown)
        assertEquals("..bbaa", deck("ab", 2).move("a", 4).shown)
        assertEquals("bbaa", deck("ab", 2).move("a", 3).shown)
        assertEquals("aa.......|bb", deck("ab", 2).move("b", 9).shown)
    }

    @Test fun theOthersStayWhereACardIsRemoved() {
        val document = deck("abcd").removingItems(setOf("b"))
        assertEquals("a.cd", document.shown)
        assertEquals("aecd", document.addingItem { GridItem(it, "e") }.first.shown)
        assertEquals("aefg", document.removingItems(setOf("c", "d")).insertingItems(listOf(GridItem("", "e"), GridItem("", "f"), GridItem("", "g"))).first.shown)
        assertTrue(document.hasEmptyCells)
        assertEquals("acd", document.closingGaps().shown)
        assertFalse(document.closingGaps().hasEmptyCells)
    }

    @Test fun newCardsBetweenOthersUseTheNextEmptyCells() {
        val gap = deck("abcd").removingItems(setOf("c"))
        assertEquals("aebd", gap.insertingItems(listOf(GridItem("", "e")), CellPlace(1, between = true)).first.shown)
        assertEquals("aabd", gap.duplicatingItems(setOf("a")).first.shown)
        assertEquals("ab.d", gap.shown)
    }

    @Test fun severalPastedOnAnEmptySheetKeepTheirEmptyCells() {
        val gap = deck("abc").move("a", 5)
        assertEquals(".bc..a", gap.shown)
        assertEquals(".bc..a", deck("").pastingItems(gap.items, CellPlace.FREE).first.shown)
        assertEquals("a", deck("").pastingItems(gap.items.filter { it.name == "a" }, CellPlace.FREE).first.shown)
        assertEquals("xbca", deck("x").pastingItems(gap.items, CellPlace.FREE).first.shown)
    }

    @Test fun emptyCellsGoOnThroughSheetsAndOtherGrids() {
        val document = deck("abc").move("c", 8).move("b", 7)
        val far = deck("abcdefghij").move("j", 12).withSheetPages()
        assertEquals("abcdefghi|...j", far.shown)
        assertEquals(1, far.placed(1).size)
        assertEquals("a......bc", document.shown)
        val large = document.copy(grid = document.grid!!.withCell(Size(100.mm, 88.mm)).copy(pitch = Size(102.mm, 91.mm)))
        assertEquals("a......bc", large.shown.replace("|", ""))
        assertTrue(large.sheets().size > 1)
    }

    @Test fun emptyCellsAreSavedAndOldFilesHaveNone() {
        val document = deck("abc").move("a", 5)
        val text = PrintFormat.write(document)
        assertEquals(document, PrintFormat.read(text))
        assertFalse("emptyBefore" in PrintFormat.write(deck("abc")))
    }

    @Test fun theBackOfACardLiesBehindItWithEmptyCells() {
        val document = deck("ab").move("a", 5).let { it.copy(grid = it.grid!!.copy(back = "back.png")) }
        for (overTop in listOf(false, true)) {
            val backs = assertNotNull(document.backs(overTop))
            val fronts = document.placed(0).map { it.box.centre }
            val behind = backs.placed(0).filter { it.images.isNotEmpty() }.map { it.box.centre }
            val sheet = document.sheet
            fun turned(at: Point) = if (overTop) Point(at.x, sheet.height - at.y) else Point(sheet.width - at.x, at.y)
            assertEquals(fronts.map(::turned).map { "${it.x.mm.toInt()} ${it.y.mm.toInt()}" }.toSet(), behind.map { "${it.x.mm.toInt()} ${it.y.mm.toInt()}" }.toSet())
        }
    }
}
