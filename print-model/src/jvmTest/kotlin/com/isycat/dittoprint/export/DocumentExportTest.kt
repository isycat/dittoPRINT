package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.CutLines
import com.isycat.dittoprint.model.GridItem
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.LayerImage
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.ShapeKind
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import com.isycat.dittoprint.model.cutLines
import com.isycat.dittoprint.model.mm
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DocumentExportTest {
    private val bitter = FontFile(File("../print-fonts/Bitter-400.ttf").readBytes())

    /** A picture of one colour. */
    private fun flat(width: Int, height: Int, rgb: Int, alpha: Int = 255) = Pixels(width, height, ByteArray(width * height * 4) {
        when (it % 4) {
            0 -> (rgb shr 16).toByte()
            1 -> (rgb shr 8).toByte()
            2 -> rgb.toByte()
            else -> alpha.toByte()
        }
    })

    private val source = object : ExportSource {
        override suspend fun pixels(source: String): Pixels? = when (source) {
            "red.png" -> flat(40, 40, 0xFF0000)
            // Red on the left half, blue on the right.
            "halves.png" -> Pixels(40, 20, ByteArray(40 * 20 * 4) { val blue = it / 4 % 40 >= 20; when (it % 4) { 0 -> if (blue) 0 else -1; 2 -> if (blue) -1 else 0; 1 -> 0; else -> -1 } })
            "blue.png" -> flat(63, 88, 0x0000FF)
            "green.png" -> flat(630, 880, 0x00FF00)
            "mask.png" -> flat(63, 88, 0xFFFFFF)
            else -> null
        }

        override fun font(style: TextStyle): FontFile? = bitter.takeIf { style.family == "Bitter" }

        override fun lines(frame: TextFrame): List<SetLine> = listOf(SetLine(frame.text, Length.ZERO, 10.mm, Length(bitter.width(frame.text, frame.style.sizePt) * 25.4 / 72)))
    }

    private fun rgb(argb: Int) = argb and 0xFFFFFF

    private fun page(): PrintDocument {
        var document = PrintDocument.blankPage()
        val id = document.pages.first().id
        val things = listOf(
            Shape("a", "Band", "color", Rect((-5).mm, (-5).mm, 220.mm, 45.mm), fill = Ink(0x5B2A86)),
            Shape("b", "Ticket outline", "cut", Rect(20.mm, 100.mm, 60.mm, 40.mm), kind = ShapeKind.ROUNDED_RECTANGLE, cornerRadius = 4.mm),
            Picture("c", "Red", "color", Rect(100.mm, 100.mm, 40.mm, 20.mm), source = "red.png"),
            Picture("d", "Gone", "color", Rect(100.mm, 200.mm, 40.mm, 20.mm), source = "gone.png"),
            TextFrame("e", "Heading", "color", Rect(20.mm, 50.mm, 150.mm, 20.mm), text = "Card night", style = TextStyle(sizePt = 24.0)),
            TextFrame("f", "Other", "color", Rect(20.mm, 70.mm, 150.mm, 20.mm), text = "Nothing", style = TextStyle(family = "Missing")),
        )
        document = document.withPage(document.pages.first().copy(objects = things))
        assertEquals(id, document.pages.first().id)
        return document
    }

    /** A cropped picture shows only its chosen part, over the whole of its frame, and nothing of it outside the frame. */
    @Test
    fun aCroppedPictureShowsItsPartOnly() = runBlocking {
        var document = PrintDocument.blankPage()
        val whole = Picture("p", "Halves", "color", Rect(50.mm, 50.mm, 40.mm, 20.mm), source = "halves.png", pixelWidth = 40, pixelHeight = 20)
        // The frame's left edge is pulled to the middle: the picture stays, the frame shows its blue half.
        val cropped = whole.reframed(Rect(70.mm, 50.mm, 20.mm, 20.mm), 40, 20)
        assertEquals(com.isycat.dittoprint.model.Crop(0.5, 0.0, 0.5, 1.0), cropped.crop)
        assertEquals(whole.whole(40, 20), cropped.whole(40, 20))
        // Slid as far right as it goes, the frame shows the red half.
        val slid = cropped.slid(100.mm, 0.mm, 40, 20)
        assertEquals(0.0, slid.crop!!.left, 1e-9)
        document = document.withPage(document.pages.first().copy(objects = listOf(cropped, slid.copy(id = "q", frame = Rect(70.mm, 100.mm, 20.mm, 20.mm)))))
        val result = DocumentPdf(document, PdfOptions(), source).write()
        Loader.loadPDF(result.bytes).use { read ->
            val image = PDFRenderer(read).renderImageWithDPI(0, 25.4f)
            // One pixel to the millimetre; the page starts ten in.
            assertEquals(0x0000FF, rgb(image.getRGB(82, 70)))
            assertEquals(0x0000FF, rgb(image.getRGB(98, 70)))
            assertEquals(0xFFFFFF, rgb(image.getRGB(70, 70)))
            assertEquals(0xFF0000, rgb(image.getRGB(82, 120)))
            assertEquals(0xFF0000, rgb(image.getRGB(98, 120)))
        }
    }

    @Test
    fun aPageBecomesAPdfWithBleedMarksLayersAndText() = runBlocking {
        val result = DocumentPdf(page(), PdfOptions(title = "Card night"), source).write()
        assertEquals(1, result.pages)
        assertEquals(2, result.problems.size, result.problems.toString())
        Loader.loadPDF(result.bytes).use { read ->
            val box = read.getPage(0).mediaBox
            // A4 with ten millimetres for bleed and marks on every side.
            assertEquals(230 * 72 / 25.4f, box.width, 0.01f)
            assertEquals(317 * 72 / 25.4f, box.height, 0.01f)
            assertEquals(210 * 72 / 25.4f, read.getPage(0).trimBox.width, 0.01f)
            assertEquals(216 * 72 / 25.4f, read.getPage(0).bleedBox.width, 0.01f)
            assertEquals(setOf("Cut", "Color"), read.documentCatalog.ocProperties.groupNames.toSet())
            val text = PDFTextStripper().getText(read)
            assertTrue("Card night" in text, text)
            assertTrue("Nothing" !in text, text)
            // One pixel to the millimetre; the page starts ten in.
            val image = PDFRenderer(read).renderImageWithDPI(0, 25.4f)
            assertEquals(0x5B2A86, rgb(image.getRGB(15, 15)))
            // The band reaches into the bleed and stops there.
            assertEquals(0x5B2A86, rgb(image.getRGB(8, 20)))
            assertEquals(0xFFFFFF, rgb(image.getRGB(5, 20)))
            assertEquals(0xFF0000, rgb(image.getRGB(130, 120)))
            // A crop mark above the page's left edge.
            val fine = PDFRenderer(read).renderImageWithDPI(0, 254f)
            assertTrue((95..105).any { rgb(fine.getRGB(it, 30)) != 0xFFFFFF })
            // The cut outline is in its own ink, shown in the cut colour.
            assertTrue((295..305).any { x -> rgb(fine.getRGB(x, 1300)).let { (it shr 16) > 0xD0 && (it and 0xFF) > 0x60 && ((it shr 8) and 0xFF) < 0x80 } })
            val spaces = read.getPage(0).resources.colorSpaceNames.map { read.getPage(0).resources.getColorSpace(it).name }
            assertEquals(listOf("Separation"), spaces)
        }
    }

    @Test
    fun aPosterBecomesNamedTilesThatOverlap() = runBlocking {
        val job = PrintOptions(width = 594.mm, larger = Larger.TILES)
        val result = DocumentPdf(page(), PdfOptions(cropMarks = false), source).print(job)
        assertEquals(9, result.pages)
        Loader.loadPDF(result.bytes).use { read ->
            assertEquals(9, read.numberOfPages)
            assertEquals(210 * 72 / 25.4f, read.getPage(0).mediaBox.width, 0.01f)
            val names = (1..9).map { index -> PDFTextStripper().apply { startPage = index; endPage = index }.getText(read).trim().lines().last() }
            // The last sheet has no neighbour to cover a name on its right or bottom, so it is on what is cut off.
            assertEquals(listOf("A1", "B1", "C1", "A2", "B2", "C2", "A3", "B3", "C3"), names)
            // One pixel to the millimetre. The band is 45 mm of the page, 127 mm of the poster, less what the tiles have over.
            val first = PDFRenderer(read).renderImageWithDPI(0, 25.4f)
            assertEquals(0xFFFFFF, rgb(first.getRGB(1, 50)))
            assertEquals(0x5B2A86, rgb(first.getRGB(100, 50)))
            assertEquals(0xFFFFFF, rgb(first.getRGB(100, 295)))
            // The second sheet repeats the last 6 mm of the first.
            val layout = job.layout(Size(210.mm, 297.mm))
            assertEquals(6.0, layout.tiles[0].window.right.mm - layout.tiles[1].window.x.mm, 1e-9)
            // A cut mark 6 mm into the second sheet's printed area, at its top.
            val fine = PDFRenderer(read).renderImageWithDPI(1, 254f)
            assertTrue((85..95).any { rgb(fine.getRGB(it, 45)) != rgb(fine.getRGB(120, 45)) })
        }
    }

    @Test
    fun backsAreMovedByTheBackOffset() = runBlocking {
        var document = page()
        document = document.copy(pages = document.pages + document.pages.first().copy(id = "back"))
        val job = PrintOptions(sides = Sides.BOTH, backOffset = com.isycat.dittoprint.model.Point(10.mm, 0.mm), copies = 2)
        val result = DocumentPdf(document, PdfOptions(cropMarks = false, bleed = 0.mm), source).print(job)
        assertEquals(4, result.pages)
        Loader.loadPDF(result.bytes).use { read ->
            val front = PDFRenderer(read).renderImageWithDPI(0, 25.4f)
            val back = PDFRenderer(read).renderImageWithDPI(1, 25.4f)
            // The red picture starts 100 mm across the page.
            assertEquals(0xFF0000, rgb(front.getRGB(102, 110)))
            assertEquals(0xFFFFFF, rgb(back.getRGB(102, 110)))
            assertEquals(0xFF0000, rgb(back.getRGB(112, 110)))
        }
    }

    @Test
    fun theTestSheetHasACrossInFrontAndAScaleBehind() = runBlocking {
        val paper = Size(210.mm, 297.mm)
        val result = DocumentPdf(TestSheet.document(paper), PdfOptions(cropMarks = false), source).print(PrintOptions(sides = Sides.BOTH))
        assertEquals(2, result.pages)
        assertEquals(emptyList(), result.problems)
        Loader.loadPDF(result.bytes).use { read ->
            // Ten pixels to the millimetre; the paper's middle is at 1050, 1485.
            val front = PDFRenderer(read).renderImageWithDPI(0, 254f)
            val back = PDFRenderer(read).renderImageWithDPI(1, 254f)
            fun dark(image: java.awt.image.BufferedImage, x: Int, y: Int) = (-2..2).any { rgb(image.getRGB(x + it, y)) and 0xFF < 0x80 }
            assertTrue(dark(front, 1050, 1400))
            assertTrue(!dark(front, 1100, 1470))
            // The scale's line 5 mm to the right of the middle, above the long line across.
            assertTrue(dark(back, 1100, 1470))
            assertTrue(!dark(back, 1105, 1470))
        }
    }

    @Test
    fun linesAndSpecialInksCanBeLeftOut() = runBlocking {
        val result = DocumentPdf(page(), PdfOptions(lineInks = false, cropMarks = false, bleed = Length.ZERO, keepLayers = false), source).write()
        Loader.loadPDF(result.bytes).use { read ->
            assertEquals(210 * 72 / 25.4f, read.getPage(0).mediaBox.width, 0.01f)
            assertEquals(null, read.documentCatalog.ocProperties)
            assertEquals(0, read.getPage(0).resources.colorSpaceNames.count())
        }
    }

    private fun deck(): PrintDocument {
        val grid = GridLayout.CARD_SHEET.copy(cell = Size(63.mm, 88.mm), pitch = Size(66.mm, 91.mm), cutLines = CutLines.ROUND)
        var document = PrintDocument.sheet(grid)
        for ((name, file) in listOf("Tide" to "blue.png", "Grove" to "green.png")) {
            document = document.addingItem { GridItem(it, name, listOf(LayerImage("color", file), LayerImage("white", "mask.png"))) }.first
        }
        return document
    }

    @Test
    fun aSheetBecomesAPdfOfItsCells() = runBlocking {
        val document = deck()
        val result = DocumentPdf(document, PdfOptions(bleed = Length.ZERO, cropMarks = false), source).write()
        assertEquals(emptyList(), result.problems)
        val first = document.grid!!.cells(document.sheet).first()
        Loader.loadPDF(result.bytes).use { read ->
            assertEquals(1, read.numberOfPages)
            assertEquals(setOf("Cut", "Color", "White"), read.documentCatalog.ocProperties.groupNames.toSet())
            // White and cut are inks of their own; hidden, the colour shows as it is.
            read.documentCatalog.ocProperties.setGroupEnabled("White", false)
            read.documentCatalog.ocProperties.setGroupEnabled("Cut", false)
            val image = PDFRenderer(read).renderImageWithDPI(0, 25.4f)
            val x = first.x.mm.toInt()
            val y = first.y.mm.toInt()
            assertEquals(0x0000FF, rgb(image.getRGB(x + 30, y + 40)))
            assertEquals(0x00FF00, rgb(image.getRGB(x + 66 + 30, y + 40)))
            // The gap between the two is filled from each side, and the outside by the fill margin.
            assertEquals(0x0000FF, rgb(image.getRGB(x + 63, y + 40)))
            assertEquals(0x00FF00, rgb(image.getRGB(x + 65, y + 40)))
            assertEquals(0x0000FF, rgb(image.getRGB(x - 2, y + 40)))
            assertEquals(0xFFFFFF, rgb(image.getRGB(x - 5, y + 40)))
        }
    }

    @Test
    fun aSheetLayerBecomesAPngAtItsResolution() = runBlocking {
        val document = deck()
        val first = document.grid!!.cells(document.sheet).first()
        // Ten pixels to the millimetre: the green picture is exactly its cell's size, the blue one a tenth of it.
        val png = SheetPng(document, 0, setOf("color"), 254.0, white = false, source)
        assertEquals(2100, png.width)
        assertEquals(2970, png.height)
        val image = ImageIO.read(ByteArrayInputStream(png.write()))
        assertEquals(2100, image.width)
        val x = (first.x.mm * 10).toInt()
        val y = (first.y.mm * 10).toInt()
        assertEquals(0xFF0000FF.toInt(), image.getRGB(x + 5, y + 5))
        assertEquals(0xFF0000FF.toInt(), image.getRGB(x + 629, y + 879))
        assertEquals(0xFF00FF00.toInt(), image.getRGB(x + 660, y + 5))
        // Spread into the gap and the margin, clear past it.
        assertEquals(0xFF0000FF.toInt(), image.getRGB(x + 640, y + 400))
        assertEquals(0xFF00FF00.toInt(), image.getRGB(x + 650, y + 400))
        assertEquals(0xFF0000FF.toInt(), image.getRGB(x - 25, y - 25))
        assertEquals(0, image.getRGB(x - 35, y + 400) ushr 24)
        // The cut layer alone: the outline's line, nothing inside it.
        val cut = ImageIO.read(ByteArrayInputStream(SheetPng(document, 0, setOf("cut"), 254.0, white = true, source).write()))
        assertEquals(LayerRole.CUT.rgb, rgb(cut.getRGB(x, y + 400)))
        assertEquals(0xFFFFFF, rgb(cut.getRGB(x + 300, y + 400)))
        // Its corner is round: the box's own corner is paper.
        assertEquals(0xFFFFFF, rgb(cut.getRGB(x + 1, y + 1)))
    }

    @Test
    fun cutLinesBecomeSvgAndDxf() {
        val document = deck()
        val lines = document.cutLines(document.pages.first())
        assertEquals(2, lines.size)
        val svg = CutFiles.svg(document.sheet, lines, "Deck")
        assertTrue("width=\"210mm\"" in svg && "viewBox=\"0 0 210 297\"" in svg, svg.take(300))
        assertEquals(2, Regex("<path ").findAll(svg).count())
        assertTrue("id=\"Cut\"" in svg && "stroke=\"#E6007E\"" in svg)
        assertEquals(4, Regex(" C").findAll(svg.substringAfter("<path").substringBefore("/>")).count())
        val dxf = CutFiles.dxf(document.sheet, lines)
        assertEquals(2, Regex("\nPOLYLINE\n").findAll(dxf).count())
        assertTrue(dxf.trimEnd().endsWith("EOF"))
        // Four straight sides and four corners of twelve pieces each.
        assertEquals(2 * (4 + 4 * 12), Regex("\nVERTEX\n").findAll(dxf).count())

        val page = page()
        val own = page.cutLines(page.pages.first())
        assertEquals(1, own.size)
        assertEquals(LayerRole.CUT, own.first().role)
    }
}
