package com.isycat.dittoprint.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardDesignTest {
    private val table = DataTable.csv("Name,Cost,Photo\nEmber,3,ember.png\nTide,5,tide.png\nDusk,1,\n")
    private fun file(name: String) = PictureFile("art/$name", 400, 300)

    /** Three cards, the second with a design on it, and an object on the third. */
    private fun sheet(copies: Int = 1): PrintDocument {
        val (with, _) = PrintDocument.sheet().let { it.copy(grid = it.grid!!.copy(copies = copies)) }.insertingItems(listOf("A", "Design", "C").map { GridItem("", it) })
        val boxes = with.placed(0).associate { it.item.name to it.box }
        val on = boxes.getValue("Design")
        fun rect(x: Double, y: Double, width: Double, height: Double, box: Rect = on) = Rect(box.x + Length(x), box.y + Length(y), Length(width), Length(height))
        return with.withPage(
            with.pages.first().copy(
                objects = listOf(
                    TextFrame("name", "Name", "color", rect(4.0, 4.0, 40.0, 8.0), text = "{name} costs {Cost} {Set}"),
                    TextFrame("photo", "Photo", "color", rect(4.0, 20.0, 50.0, 40.0), text = " {Photo} "),
                    Shape("line", "Line", "color", rect(4.0, 70.0, 50.0, 2.0)),
                    Shape("beside", "On C", "color", rect(10.0, 10.0, 5.0, 5.0, boxes.getValue("C"))),
                ),
                groups = listOf(setOf("name", "line")),
            ),
        )
    }

    @Test
    fun theDesignIsTheCardWithNamesInBraces() {
        val design = assertNotNull(sheet().cardDesign())
        assertEquals("Design", design.item?.name)
        assertEquals(listOf("name", "Cost", "Set", "Photo"), design.fields)
        assertEquals(listOf("name", "photo", "line"), design.objects.map { it.id })
        assertNull(PrintDocument.sheet().cardDesign())
        assertNull(PrintDocument.blankPage().cardDesign())
    }

    @Test
    fun eachRowBecomesACardInPlaceOfTheDesign() {
        val before = sheet()
        val (after, made) = before.fillingCards(before.cardDesign()!!, table, picture = ::file)
        assertEquals(listOf("A", "Ember", "Tide", "Dusk", "C"), after.items.map { it.name })
        assertEquals(after.items.subList(1, 4).map { it.id }, made)
        val page = after.pages.single()
        assertEquals(listOf("Dusk costs 1 {Set}", "Ember costs 3 {Set}", "Tide costs 5 {Set}"), page.objects.filterIsInstance<TextFrame>().map { it.text }.sorted())
        val pictures = page.objects.filterIsInstance<Picture>().sortedBy { it.name }
        assertEquals(listOf("ember", "tide"), pictures.map { it.name })
        assertEquals("art/ember.png" to 400, pictures.first().let { it.source to it.pixelWidth })
        // Each card has its objects where the design had them, and the card after the design took its object along.
        val design = before.cardDesign()!!
        for (placed in after.placed(0)) {
            val on = page.objects.filter { placed.box.contains(it.frame.centre) }
            if (placed.item.id in made) {
                val line = on.first { it.name == "Line" }.frame
                assertEquals(design.objects.last().frame.x.mm - design.box.x.mm, line.x.mm - placed.box.x.mm, 1e-9)
                assertEquals(design.objects.last().frame.y.mm - design.box.y.mm, line.y.mm - placed.box.y.mm, 1e-9)
            }
            if (placed.item.name == "C") assertEquals(listOf("On C"), on.map { it.name })
        }
        assertEquals(3, page.groups.size)
        assertEquals(page.objects.size, page.objects.map { it.id }.distinct().size)
        assertEquals(after, PrintFormat.read(PrintFormat.write(after)))
    }

    @Test
    fun moreRowsThanASheetHoldsGoOnMoreSheets() {
        val many = DataTable(listOf("Name"), List(20) { listOf("Card $it") })
        val before = sheet(copies = 2)
        val (after, made) = before.fillingCards(before.cardDesign()!!, many, picture = ::file)
        assertEquals(20, made.size)
        assertEquals(5, after.pages.size)
        // Every copy of a card has the card's text.
        val texts = after.pages.flatMap { it.objects }.filterIsInstance<TextFrame>().map { it.text }.filter { it.startsWith("Card 7 ") }
        assertEquals(2, texts.size)
    }

    @Test
    fun aDesignWithoutACardIsFilledInEmptyCells() {
        val empty = PrintDocument.sheet()
        val cell = empty.grid!!.cells(empty.sheet)[4]
        val before = empty.withPage(empty.pages.first().copy(objects = listOf(TextFrame("t", "T", "color", Rect(cell.x + 5.mm, cell.y + 5.mm, 30.mm, 8.mm), text = "{Name}"))))
        val design = before.cardDesign()!!
        assertNull(design.item)
        val (after, _) = before.fillingCards(design, table, picture = ::file)
        assertEquals(listOf(4, 5, 6), after.placed(0).map { it.cell })
        assertEquals(3, after.pages.single().objects.size)
    }

    @Test
    fun aColumnOfPicturesFillsTheOnePictureOfTheDesign() {
        val image = LayerImage("color", "sample.png", 10, 10)
        val before = sheet().let { sheet -> sheet.copy(items = sheet.items.map { if (it.name == "Design") it.copy(images = listOf(image)) else it }, pages = sheet.pages.map { page -> page.copy(objects = page.objects.filter { it.id != "photo" }) }) }
        val design = before.cardDesign()!!
        assertEquals(mapOf("Photo" to CARD), design.pictureColumns(table))
        val (after, _) = before.fillingCards(design, table, design.pictureColumns(table), ::file)
        assertEquals(listOf("art/ember.png", "art/tide.png"), after.items.subList(1, 3).map { it.images.single().source })
        assertTrue(after.items[3].images.isEmpty())
        // A picture frame on the card is taken before the card's own picture.
        val framed = before.withPage(before.pages.first().let { page -> page.copy(objects = page.objects + Picture("frame", "Sample", "color", design.objects.first().frame, source = "sample.png")) })
        assertEquals(mapOf("Photo" to "frame"), framed.cardDesign()!!.pictureColumns(table))
        val (filled, _) = framed.fillingCards(framed.cardDesign()!!, table, mapOf("Photo" to "frame"), ::file)
        assertEquals(listOf("art/ember.png", "art/tide.png"), filled.pages.single().objects.filterIsInstance<Picture>().map { it.source }.sorted())
        assertEquals("sample.png", filled.items[1].images.single().source)
    }

    @Test
    fun aDesignIsStartedFromTheColumns() {
        val started = PrintDocument.sheet().startingDesign(table)
        val design = assertNotNull(started.cardDesign())
        assertEquals(setOf("Name", "Cost", "Photo"), design.fields.toSet())
        assertTrue(design.objects.all { it.frame.x >= design.box.x && it.frame.right <= design.box.right && it.frame.bottom <= design.box.bottom })
        assertEquals(3, started.fillingCards(design, table, picture = ::file).second.size)
    }
}
