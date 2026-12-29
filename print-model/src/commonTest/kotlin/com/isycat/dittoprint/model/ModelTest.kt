package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GridTest {
    private val a4 = Paper.A4.size

    @Test
    fun cardSheetFitsNineOnA4() {
        assertEquals(GridFit(3, 3), GridLayout.CARD_SHEET.fits(a4))
        assertEquals(Size(3.mm, 3.mm), GridLayout.CARD_SHEET.gap)
    }

    @Test
    fun presetsFitAsTheirBoardsSay() {
        assertEquals(GridFit(3, 7), GridLayout.LABELS.fits(a4))
        assertEquals(GridFit(3, 5), GridLayout.STICKERS.fits(a4))
        assertEquals(GridFit(2, 5), GridLayout.BUSINESS_CARDS.fits(a4))
        assertEquals(GridFit(2, 2), GridLayout.TAROT.fits(a4))
        assertEquals(GridFit(2, 3), GridLayout.PHOTO_SHEET.fits(a4))
        assertEquals(GridFit(2, 1), GridLayout.BOOKLET.fits(a4.turned()))
    }

    @Test
    fun aCellLargerThanTheSheetFitsNone() {
        assertEquals(0, GridLayout(cell = Size(300.mm, 88.mm)).fits(a4).perSheet)
        assertTrue(GridLayout(cell = Size(300.mm, 88.mm)).cells(a4).isEmpty())
    }

    @Test
    fun centredCellsLeaveEqualEdges() {
        val cells = GridLayout.CARD_SHEET.cells(a4)
        assertEquals(9, cells.size)
        assertEquals(7.5, cells.first().x.mm, 1e-9)
        assertEquals(13.5, cells.first().y.mm, 1e-9)
        assertEquals(a4.width.mm - 7.5, cells.last().right.mm, 1e-9)
        assertEquals(73.5, cells[1].x.mm, 1e-9)
    }

    @Test
    fun anchorMovesTheGrid() {
        val topLeft = GridLayout.CARD_SHEET.copy(position = Anchor.TOP_LEFT).cells(a4)
        assertEquals(0.0, topLeft.first().x.mm, 1e-9)
        val bottomRight = GridLayout.CARD_SHEET.copy(position = Anchor.BOTTOM_RIGHT).cells(a4)
        assertEquals(a4.height.mm, bottomRight.last().bottom.mm, 1e-9)
    }

    @Test
    fun backsMirrorColumnsOnTheLongEdge() {
        val grid = GridLayout.CARD_SHEET
        val fronts = grid.cells(a4)
        val backs = grid.backCells(a4)
        // The back of the first card of a row lies where the last card of that row is.
        assertEquals(fronts[2].x.mm, backs[0].x.mm, 1e-9)
        assertEquals(fronts[0].y.mm, backs[0].y.mm, 1e-9)
        val shortEdge = grid.backCells(a4, turnOnLongEdge = false)
        assertEquals(fronts[0].x.mm, shortEdge[0].x.mm, 1e-9)
        assertEquals(fronts[6].y.mm, shortEdge[0].y.mm, 1e-9)
        val moved = grid.backCells(a4, offset = Point(0.4.mm, (-0.5).mm))
        assertEquals(backs[0].x.mm + 0.4, moved[0].x.mm, 1e-9)
    }

    @Test
    fun sheetsCountCopies() {
        assertEquals(1, GridLayout.CARD_SHEET.sheets(9, a4))
        assertEquals(2, GridLayout.CARD_SHEET.sheets(10, a4))
        assertEquals(3, GridLayout.CARD_SHEET.copy(copies = 3).sheets(9, a4))
    }

    @Test
    fun settingTheGapMovesThePitch() {
        val grid = GridLayout.CARD_SHEET.copy(setByPitch = false).withCell(Size(60.mm, 90.mm))
        assertEquals(Size(63.mm, 93.mm), grid.pitch)
        assertEquals(Size(65.mm, 95.mm), grid.withGap(Size(5.mm, 5.mm)).pitch)
    }
}

class DocumentTest {
    @Test
    fun newObjectsGetIdsAndFreeNames() {
        val start = PrintDocument.blankPage()
        val (one, first) = start.adding("page-1") { Shape(it, start.freeName("page-1", "Rectangle"), "color", Rect(0.mm, 0.mm, 10.mm, 10.mm)) }!!
        val (two, second) = one.adding("page-1") { Shape(it, one.freeName("page-1", "Rectangle"), "color", Rect(0.mm, 0.mm, 10.mm, 10.mm)) }!!
        assertEquals("Rectangle", first.name)
        assertEquals("Rectangle 2", second.name)
        assertTrue(first.id != second.id)
        assertEquals(listOf(second.id, first.id), two.pages[0].objects.map { it.id })
        assertNull(two.removing("page-1", setOf(first.id)).pages[0].find(first.id))
    }

    @Test
    fun itemsFillSheetsWithTheirCopies() {
        val start = PrintDocument.sheet()
        val ten = (1..10).fold(start) { doc, number -> doc.addingItem { GridItem(it, "Card $number", listOf(LayerImage("color", "card$number.png"))) }.first }
        assertEquals(listOf(9, 1), ten.sheets().map { it.size })
        assertEquals(10, ten.imagesOn("color"))
        assertEquals(0, ten.imagesOn("white"))
        val twice = ten.copy(grid = ten.grid!!.copy(copies = 2))
        assertEquals(listOf(9, 9, 2), twice.sheets().map { it.size })
        assertEquals(listOf("Card 1", "Card 1", "Card 2"), twice.sheets()[0].take(3).map { it.name })
    }

    @Test
    fun columnGuidesShareTheWidth() {
        val edges = Guides(columns = 2, gutter = 8.mm).columnEdges(15.mm, 195.mm)
        assertEquals(15.0, edges[0].first.mm, 1e-9)
        assertEquals(101.0, edges[0].second.mm, 1e-9)
        assertEquals(109.0, edges[1].first.mm, 1e-9)
        assertEquals(195.0, edges[1].second.mm, 1e-9)
    }

    @Test
    fun paperIsNamedInEitherOrientation() {
        assertEquals("A4", Paper.named(Size(297.mm, 210.mm))?.name)
        assertNull(Paper.named(Size(100.mm, 100.mm)))
    }
}

class ProblemsTest {
    private val band = Shape("band", "Purple band", "color", Rect(0.mm, 0.mm, 210.mm, 80.mm))

    @Test
    fun aPictureBelow150DpiIsAProblem() {
        val soft = Picture("p", "Tide", "color", Rect(20.mm, 20.mm, 50.8.mm, 50.mm), pixelWidth = 284, pixelHeight = 280)
        val sharp = soft.copy(id = "q", pixelWidth = 600, pixelHeight = 592)
        val found = Problems.of(PrintDocument(pages = listOf(Page("page-1", objects = listOf(soft, sharp)))))
        assertEquals(listOf("Picture “Tide” prints at 142 DPI."), found.map { it.text })
    }

    @Test
    fun aFillEndingOnThePageEdgeMissesBleed() {
        val page = Page("page-1", objects = listOf(band))
        val found = Problems.of(PrintDocument(pages = listOf(page)))
        assertEquals("Bleed is missing on the left, right and top of purple band.", found.single().text)
        val fixed = Problems.extendedToBleed(page, band)
        assertEquals(Rect((-3).mm, (-3).mm, 216.mm, 83.mm), fixed.frame)
        assertTrue(Problems.of(PrintDocument(pages = listOf(page.copy(objects = listOf(fixed))))).isEmpty())
    }

    @Test
    fun cutsThatStopShortOfAFoldAreExtendedToIt() {
        val layers = listOf(Layer("cut", "Cut", LayerRole.CUT), Layer("fold", "Valley fold", LayerRole.VALLEY_FOLD))
        fun line(id: String, layer: String, vararg points: Pair<Double, Double>) = PathLine(id, id, layer, Rect(0.mm, 0.mm, 1.mm, 1.mm)).through(points.map { Point(it.first.mm, it.second.mm) })
        val page = Page("page-1", objects = listOf(
            line("fold", "fold", 20.0 to 50.0, 120.0 to 50.0),
            line("a", "cut", 30.0 to 10.0, 30.0 to 49.6), line("b", "cut", 110.0 to 49.8, 110.0 to 10.0),
            // One that meets the fold, and one far from it.
            line("c", "cut", 60.0 to 10.0, 60.0 to 50.0), line("d", "cut", 80.0 to 10.0, 80.0 to 45.0),
        ))
        val document = PrintDocument(pages = listOf(page), layers = layers)
        val problem = Problems.of(document).single()
        assertEquals("2 cut lines stop 0.4 mm short of the fold line.", problem.text)
        val fixed = Problems.extended(document, problem)
        assertTrue(Problems.of(fixed).isEmpty())
        assertEquals(50.0, (fixed.pages[0].find("a") as PathLine).pagePoints().last().y.mm, 1e-6)
        assertEquals(50.0, (fixed.pages[0].find("b") as PathLine).pagePoints().first().y.mm, 1e-6)
    }
}

class FormatTest {
    @Test
    fun aDocumentReadsBackAsItWasWritten() {
        val document = PrintDocument.blankPage().let { start ->
            val page = start.pages[0].copy(
                objects = listOf(
                    TextFrame("t", "Card night", "color", Rect(15.mm, 20.mm, 180.mm, 30.mm), text = "Card night\nFriday", style = TextStyle(sizePt = 48.0, align = TextAlign.CENTRE)),
                    Picture("p", "Tide", "color", Rect(130.mm, 90.mm, 40.mm, 56.mm), rotation = 8.0, source = "pictures/tide.png", pixelWidth = 800, pixelHeight = 1120),
                    Shape("s", "Purple band", "color", Rect(0.mm, 0.mm, 210.mm, 80.mm), fill = Ink(0x5B2A86)),
                    PathLine("l", "Ticket stub", "cut", Rect(170.mm, 200.mm, 0.mm, 50.mm), points = listOf(UnitPoint(0.0, 0.0), UnitPoint(0.0, 1.0))),
                ),
                guides = Guides(columns = 2, horizontal = listOf(100.mm)),
            )
            start.withPage(page)
        }
        val text = PrintFormat.write(document)
        assertTrue(text.startsWith("dittoprint: 1"), text.take(40))
        assertEquals(document, PrintFormat.read(text))
        assertEquals(PrintDocument.sheet(), PrintFormat.read(PrintFormat.write(PrintDocument.sheet())))
    }

    @Test
    fun otherFilesAreRefusedWithAReason() {
        assertEquals("it is not a dittoPRINT document", assertFailsWith<IllegalArgumentException> { PrintFormat.read("hello: world") }.message)
        val newer = assertFailsWith<IllegalArgumentException> { PrintFormat.read("dittoprint: 99\ndocument: {}") }
        assertTrue(newer.message!!.startsWith("it was saved by a newer dittoPRINT"))
    }
}
