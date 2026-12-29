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

    private val press = IccProfile(File("../print-profiles/ISOcoated_v2_eci.icc").readBytes())

    /** Every name used anywhere in the file's objects, the streams' own dictionaries included. */
    private fun names(read: org.apache.pdfbox.pdmodel.PDDocument): Set<String> {
        val found = HashSet<String>()
        val seen = HashSet<org.apache.pdfbox.cos.COSBase>()
        fun walk(base: org.apache.pdfbox.cos.COSBase?) {
            val one = if (base is org.apache.pdfbox.cos.COSObject) base.`object` else base
            if (one == null || !seen.add(one)) return
            when (one) {
                is org.apache.pdfbox.cos.COSName -> found += one.name
                is org.apache.pdfbox.cos.COSDictionary -> one.entrySet().forEach { walk(it.value) }
                is org.apache.pdfbox.cos.COSArray -> one.forEach { walk(it) }
                else -> Unit
            }
        }
        walk(read.document.trailer)
        return found
    }

    /** A PDF/X-4 file names its press, says what it is, and has no colour whose meaning is left to the reader. */
    @Test
    fun aPdfX4NamesItsPressAndEveryColoursMeaning() = runBlocking {
        val options = PdfOptions(title = "Card night", standard = PdfStandard.X4, press = press, made = "2026-01-22T19:00:00Z")
        val result = DocumentPdf(page(), options, source).write()
        val text = String(result.bytes, Charsets.ISO_8859_1)
        assertTrue("<pdfxid:GTS_PDFXVersion>PDF/X-4</pdfxid:GTS_PDFXVersion>" in text)
        assertTrue("<xmp:CreateDate>2026-01-22T19:00:00Z</xmp:CreateDate>" in text)
        Loader.loadPDF(result.bytes).use { read ->
            val intent = read.documentCatalog.outputIntents.single()
            assertEquals("GTS_PDFX", intent.cosObject.getNameAsString("S"))
            assertEquals("FOGRA39", intent.outputConditionIdentifier)
            assertEquals("ISO Coated v2 (ECI)", intent.info)
            assertEquals(press.bytes.size, intent.destOutputIntent.createInputStream().readAllBytes().size)
            assertEquals("False", read.documentInformation.trapped)
            assertEquals(2026, read.documentInformation.creationDate.get(java.util.Calendar.YEAR))
            assertEquals(2, read.document.documentID.size())
            assertTrue(read.getPage(0).trimBox.width < read.getPage(0).mediaBox.width)
            val names = names(read)
            assertTrue("DeviceRGB" !in names, "a colour is left to the reader")
            assertTrue("ICCBased" in names)
            val image = PDFRenderer(read).renderImageWithDPI(0, 25.4f)
            // The band and the red picture keep their screen colours.
            assertEquals(0x5B2A86, rgb(image.getRGB(60, 30)))
            assertEquals(0xFF0000, rgb(image.getRGB(130, 120)))
        }
    }

    /** The export dialog measures the sheet before the press is read; only writing needs it. */
    @Test
    fun aPdfX4IsMeasuredWithoutItsPressButNotWritten() {
        val made = DocumentPdf(page(), PdfOptions(standard = PdfStandard.X4), source)
        assertEquals(230.0, made.sheetSize(page().pages.first()).width.mm, 1e-9)
        kotlin.test.assertFailsWith<IllegalArgumentException> { runBlocking { made.write() } }
    }

    /** In CMYK, colours and pictures are in the press's inks, and black is the black ink alone. */
    @Test
    fun aCmykPdfHoldsInksOnly() = runBlocking {
        var document = page()
        val first = document.pages.first()
        document = document.withPage(first.copy(objects = first.objects + Shape("k", "Black", "color", Rect(150.mm, 150.mm, 20.mm, 20.mm), fill = Ink(0x000000))))
        val options = PdfOptions(title = "Card night", standard = PdfStandard.X4, cmyk = true, press = press, made = "2026-01-22T19:00:00Z")
        val result = DocumentPdf(document, options, source).write()
        Loader.loadPDF(result.bytes).use { read ->
            val names = names(read)
            assertTrue("DeviceRGB" !in names && "ICCBased" !in names, names.toString())
            assertTrue("DeviceCMYK" in names)
            val content = String(read.getPage(0).contents.readAllBytes(), Charsets.ISO_8859_1)
            assertTrue(Regex("(?m)^0 0 0 1 k$").containsMatchIn(content), "black is not the black ink alone")
            assertTrue(Regex("(?m) rg$| RG$").find(content) == null, "a screen colour is left")
            // The band 0x5B2A86 in the inks the profile gives: 195, 234, 13, 46 out of 255.
            val band = Regex("(?m)^([0-9.]+) ([0-9.]+) ([0-9.]+) ([0-9.]+) k$").findAll(content).map { it.groupValues.drop(1).map { part -> part.toDouble() * 255 } }
                .first { it[3] in 40.0..52.0 }
            listOf(195.0, 234.0, 13.0, 46.0).forEachIndexed { ink, wanted -> assertEquals(wanted, band[ink], 2.5) }
            val image = PDFRenderer(read).renderImageWithDPI(0, 25.4f)
            fun near(wanted: Int, got: Int) = (0..2).all { kotlin.math.abs(((wanted shr (it * 8)) and 0xFF) - ((got shr (it * 8)) and 0xFF)) < 48 }
            assertTrue(near(0x5B2A86, rgb(image.getRGB(60, 30))), rgb(image.getRGB(60, 30)).toString(16))
            assertTrue(near(0xFF0000, rgb(image.getRGB(130, 120))), rgb(image.getRGB(130, 120)).toString(16))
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
    fun aSheetsBacksFollowItMirroredAndTurnedOnAWideSheet() = runBlocking {
        val fronts = deck().let { it.copy(grid = it.grid!!.copy(printBacks = true, back = "halves.png", fillGaps = false)) }
        val options = PdfOptions(bleed = Length.ZERO, cropMarks = false, backs = true)
        val first = fronts.grid!!.cells(fronts.sheet).first()
        Loader.loadPDF(DocumentPdf(fronts, options, source).write().bytes).use { read ->
            assertEquals(2, read.numberOfPages)
            val back = PDFRenderer(read).renderImageWithDPI(1, 25.4f)
            // The first card's back lies behind it: as far from the right edge as the card is from the left. Its picture is red on the left.
            val x = (fronts.sheet.width.mm - first.right.mm).toInt()
            val y = first.y.mm.toInt()
            assertEquals(0xFF0000, rgb(back.getRGB(x + 10, y + 40)))
            assertEquals(0x0000FF, rgb(back.getRGB(x + 50, y + 40)))
            assertEquals(0xFFFFFF, rgb(back.getRGB(first.x.mm.toInt() + 30, y + 40)))
        }
        // A wide sheet is turned over its top edge: the back lies as far from the bottom as the card is from the top, turned half round.
        val wide = fronts.withPage(fronts.pages.first().let { it.copy(size = it.size.turned()) })
        val corner = wide.grid!!.cells(wide.sheet).first()
        Loader.loadPDF(DocumentPdf(wide, options, source).write().bytes).use { read ->
            assertEquals(2, read.numberOfPages)
            val back = PDFRenderer(read).renderImageWithDPI(1, 25.4f)
            val x = corner.x.mm.toInt()
            val y = (wide.sheet.height.mm - corner.bottom.mm).toInt()
            assertEquals(0x0000FF, rgb(back.getRGB(x + 10, y + 40)))
            assertEquals(0xFF0000, rgb(back.getRGB(x + 50, y + 40)))
        }
        // Without the option, and for a printer asked for fronts only, there are no backs.
        Loader.loadPDF(DocumentPdf(fronts, options.copy(backs = false), source).write().bytes).use { assertEquals(1, it.numberOfPages) }
        Loader.loadPDF(DocumentPdf(fronts, options, source).print(PrintOptions(sides = Sides.BOTH)).bytes).use { assertEquals(2, it.numberOfPages) }
        Loader.loadPDF(DocumentPdf(fronts, options, source).print(PrintOptions(sides = Sides.FRONT)).bytes).use { assertEquals(1, it.numberOfPages) }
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

    /** A shape drawn on a card sheet is in the PDF and in the PNG, over the pictures of its own layer and under the layers before it. */
    @Test
    fun aShapeOnASheetIsExported() = runBlocking {
        val plain = deck()
        val first = plain.grid!!.cells(plain.sheet).first()
        val box = Rect(first.x + 10.mm, first.y + 10.mm, 20.mm, 20.mm)
        val document = plain.withPage(plain.pages.first().copy(objects = listOf(Shape("s", "Square", "color", box, fill = Ink(0xFF0000)))))
        Loader.loadPDF(DocumentPdf(document, PdfOptions(cropMarks = false), source).write().bytes).use { read ->
            val image = PDFRenderer(read).renderImageWithDPI(0, 254f)
            val off = (image.width - 2100) / 2
            assertEquals(0xFF0000, rgb(image.getRGB(off + (box.centre.x.mm * 10).toInt(), (image.height - 2970) / 2 + (box.centre.y.mm * 10).toInt())))
        }
        val asked = ArrayList<String>()
        val png = SheetPng(document, 0, setOf("color"), 254.0, white = false, source, objects = { layer, width, top, rows ->
            asked += layer.id
            // Half clear red over the first hundred columns of the first strip.
            ByteArray(width * rows * 4).also { if (top == 0) for (x in 0 until 100) { it[x * 4] = -1; it[x * 4 + 3] = -128 } }
        })
        val image = ImageIO.read(ByteArrayInputStream(png.write()))
        assertEquals(0x80FF0000.toInt(), image.getRGB(50, 0))
        assertEquals(0, image.getRGB(150, 0) ushr 24)
        assertEquals(setOf("color"), asked.toSet())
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

    @Test
    fun aCuttersMarksArePrintedInsideThePage() = runBlocking {
        val result = DocumentPdf(page(), PdfOptions(bleed = Length.ZERO, cropMarks = false, lineInks = false, cutterMarks = 10.mm), source).write()
        Loader.loadPDF(result.bytes).use { read ->
            assertEquals(210 * 72 / 25.4f, read.getPage(0).mediaBox.width, 0.01f)
            // Ten pixels to the millimetre.
            val image = PDFRenderer(read).renderImageWithDPI(0, 254f)
            for ((x, y) in listOf(12 to 12, 190 to 10, 199 to 20, 15 to 286, 10 to 275)) assertEquals(0x000000, rgb(image.getRGB(x * 10 + 5, y * 10 + 5)), "$x, $y")
            assertTrue(rgb(image.getRGB(195 * 10, 282 * 10)) != 0x000000, "no mark at the bottom right")
        }
    }
}
