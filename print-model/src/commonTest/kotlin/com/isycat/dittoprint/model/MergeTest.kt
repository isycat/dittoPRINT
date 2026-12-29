package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MergeTest {
    private val table = DataTable.csv(
        "name,company,role,photo,count\r\nAda Moss,Fernworks,Speaker,ada.png,2\nBen Hale,Tidepool,Guest,ben.png,1\n\"Park, Cleo\",\"The \"\"Fern\"\"\",Guest,cleo.png,0\n\n",
    )

    @Test
    fun csvIsReadWithQuotesAndItsColumnKinds() {
        assertEquals(listOf("name", "company", "role", "photo", "count"), table.columns)
        assertEquals(3, table.rows.size)
        assertEquals("Park, Cleo", table.value(2, "name"))
        assertEquals("The \"Fern\"", table.value(2, "company"))
        assertEquals(FieldKind.TEXT, table.kind("name"))
        assertEquals(FieldKind.PICTURE, table.kind("photo"))
        assertEquals(FieldKind.NUMBER, table.kind("count"))
        assertEquals(listOf("a", "b"), DataTable.csv("a;b\n1;2").columns)
    }

    @Test
    fun rowsAreFilteredSortedAndCopied() {
        val merge = Merge(table = table)
        assertEquals(listOf(0, 1, 2), merge.records())
        assertEquals(listOf(0, 0, 1), merge.copy(copiesFrom = "count").records())
        assertEquals(listOf(1, 2), merge.copy(filterColumn = "role", filterValue = "Guest").rows())
        assertEquals(listOf(2, 1, 0), merge.copy(sortBy = "count").rows())
        assertEquals(listOf(0, 1, 2), merge.copy(sortBy = "name").rows())
    }

    @Test
    fun theTemplateIsFilledIntoTheCellsOfEachSheet() {
        var document = PrintDocument.merge()
        val template = document.pages.first()
        assertEquals(Size(90.mm, 54.mm), template.size)
        document = document.withPage(
            template.copy(
                objects = listOf(
                    TextFrame("t", "Name", "color", Rect(30.mm, 20.mm, 50.mm, 10.mm), text = "«name» of «company» «nothing»"),
                    Picture("p", "Photo", "color", Rect(4.mm, 20.mm, 24.mm, 24.mm), source = "«photo»"),
                ),
            ),
        ).copy(merge = document.merge!!.copy(table = table, copiesFrom = "count", pictures = "guests/photos"))
        assertEquals(listOf("nothing"), document.unknownFields())
        assertEquals(1, document.mergedSheets())
        val made = document.merged()
        assertEquals(null, made.merge)
        val sheet = made.pages.single()
        assertEquals(Paper.A4.size, sheet.size)
        val texts = sheet.objects.filterIsInstance<TextFrame>()
        assertEquals(listOf("Ada Moss of Fernworks «nothing»", "Ada Moss of Fernworks «nothing»", "Ben Hale of Tidepool «nothing»"), texts.map { it.text })
        // Two badges across: the second is one pitch to the right of the first.
        assertEquals(94.0, texts[1].frame.x.mm - texts[0].frame.x.mm, 1e-9)
        assertEquals(55.0, texts[2].frame.y.mm - texts[0].frame.y.mm, 1e-9)
        assertEquals("guests/photos/ada.png", sheet.objects.filterIsInstance<Picture>().first().source)
        // Each badge has its outline on the cut layer.
        val cuts = sheet.objects.filterIsInstance<PathLine>()
        assertEquals(3, cuts.size)
        assertTrue(cuts.all { it.layer == "cut" && it.closed })
        assertEquals(90.0, cuts.first().frame.width.mm, 1e-9)
        assertEquals(sheet.objects.size, sheet.objects.map { it.id }.distinct().size)
    }

    /** A back lies behind its front: on upright paper turned over its long edge, in the mirrored column of the same row. */
    @Test
    fun backsFollowTheirSheetsMirrored() {
        val table = DataTable(listOf("name", "back"), listOf(listOf("Ada", "a.png"), listOf("Ben", ""), listOf("Cleo", "c.png")))
        var document = PrintDocument.merge().let { it.copy(merge = it.merge!!.copy(table = table, pictures = "backs")) }
        assertEquals(null, document.mergedBacks())
        // One picture for every back.
        document = document.copy(grid = document.grid!!.copy(printBacks = true, back = "logo.png"))
        val fronts = document.grid!!.cells(Paper.A4.size)
        val same = document.mergedBacks()!!.pages.single().objects.filterIsInstance<Picture>()
        assertEquals(listOf("logo.png", "logo.png", "logo.png"), same.map { it.source })
        assertEquals(Paper.A4.size.width.mm - fronts[0].right.mm, same[0].frame.x.mm, 1e-9)
        assertEquals(fronts[0].y.mm, same[0].frame.y.mm, 1e-9)
        assertEquals(0.0, same[0].rotation)
        // A picture for each row, from a column: a row that names none has no back.
        document = document.copy(merge = document.merge!!.copy(backFrom = "back"))
        val own = document.mergedBacks()!!.pages.single().objects.filterIsInstance<Picture>()
        assertEquals(listOf("backs/a.png", "backs/c.png"), own.map { it.source })
        val both = document.mergedWithBacks()
        assertEquals(listOf("sheet-1", "sheet-1-back"), both.pages.map { it.id })
        // Wide paper is turned over its top: the rows mirror and the backs are turned half round.
        val wide = document.copy(merge = document.merge!!.copy(paper = Paper.A4.size.turned(), backFrom = null))
        val turned = wide.mergedBacks()!!.pages.single().objects.filterIsInstance<Picture>()
        val across = wide.grid!!.cells(wide.merge!!.paper)
        assertEquals(across[0].x.mm, turned[0].frame.x.mm, 1e-9)
        assertEquals(wide.merge!!.paper.height.mm - across[0].bottom.mm, turned[0].frame.y.mm, 1e-9)
        assertEquals(180.0, turned[0].rotation)
    }

    @Test
    fun moreRowsThanASheetHoldsMakeMoreSheets() {
        val rows = List(24) { listOf("Guest $it") }
        val document = PrintDocument.merge().let { it.copy(merge = it.merge!!.copy(table = DataTable(listOf("name"), rows))) }
        assertEquals(3, document.mergedSheets())
        assertEquals(3, document.merged().pages.size)
    }

    @Test
    fun picturesAreLookedForBesideTheTableWhereNoDirectoryIsSet() {
        assertEquals("/guests/ada.png", Merge(source = "/guests/guests.csv").picture("ada.png"))
        assertEquals("ada.png", Merge(source = "guests.csv").picture("ada.png"))
        assertEquals("photos/ada.png", Merge(source = "/guests/guests.csv", pictures = "photos/").picture("ada.png"))
        assertEquals("/other/ada.png", Merge(source = "/guests/guests.csv", pictures = "photos").picture("/other/ada.png"))
        assertEquals("", Merge(source = "/guests/guests.csv").picture(""))
    }
}
