package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle as ComposeTextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.isycat.compose.ditto.Button
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.Kind
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.ReadValue
import com.isycat.compose.ditto.SegmentedChoice
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Text
import com.isycat.dittoprint.export.DocumentPdf
import com.isycat.dittoprint.export.Larger
import com.isycat.dittoprint.export.PdfOptions
import com.isycat.dittoprint.export.PrintLayout
import com.isycat.dittoprint.export.PrintOptions
import com.isycat.dittoprint.export.Sides
import com.isycat.dittoprint.export.TestSheet
import com.isycat.dittoprint.export.TurnOn
import com.isycat.dittoprint.export.TurnSheets
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.turnsOverTop
import com.isycat.dittoprint.model.hasBacks
import com.isycat.dittoprint.model.backs
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintMarks
import com.isycat.dittoprint.model.Size
import toolkit.files.FilePath
import kotlin.math.roundToInt

private val Percent = Measure("%", Kind.Other)
private val overlapLimits = Limits(0.0, 30.0, soft = true, fills = false)
private val marginLimits = Limits(0.0, 20.0, soft = true, fills = false)
private val offsetLimits = Limits(-10.0, 10.0, soft = true, fills = false)
private val posterLimits = Limits(10.0, 10_000.0, soft = true, fills = false)
private val scaleLimits = Limits(1.0, 5_000.0, soft = true, fills = false)
private val copyLimits = Limits(1.0, 999.0, soft = false, fills = false)

/** The first page's size: every sheet of a sheet document has it, and a page document prints each page by its own. */
private val PrintDoc.printedPage: Size get() = output.pages.first().size

/** Whether a back can follow a front: a page document with a second page, or a sheet document that prints backs. */
private fun PrintDoc.hasBacks(): Boolean = if (output.kind == DocumentKind.SHEET) output.hasBacks else output.pages.size > 1

/** The paper a print is on unless another is chosen: the page's own where that is a paper, else A4. */
private fun PrintDoc.ownPaper(): Size {
    val page = printedPage
    val upright = if (page.landscape) page.turned() else page
    return if (output.kind == DocumentKind.SHEET || Paper.named(page) != null) upright else Paper.A4.size
}

/** What [settings] ask of a printer for this document. */
fun PrintDoc.printOptions(settings: ExportSettings): PrintOptions {
    val paper = settings.printPaper ?: ownPaper()
    val page = printedPage
    val fits = (page.width <= paper.width && page.height <= paper.height) || (page.width <= paper.height && page.height <= paper.width)
    val larger = settings.larger ?: if (fits) Larger.ONE_SHEET else Larger.TILES
    val tiles = larger == Larger.TILES
    return PrintOptions(
        paper = paper,
        sides = if (hasBacks() && !tiles) settings.sides else Sides.FRONT,
        turnOn = settings.turnOn,
        backOffset = Point(Length(settings.backX), Length(settings.backY)),
        width = settings.posterWidth?.takeIf { tiles }?.let { Length(it) },
        fitPage = settings.fitPage, larger = larger,
        overlap = Length(settings.overlap), printerMargin = Length(settings.printerMargin), turnSheets = settings.turnSheets,
        cutMarks = settings.tileCutMarks, sheetNames = settings.sheetNames, copies = settings.copies,
    )
}

/** The PDF a print is made with: every page, with the marks the Printer section sets. */
private fun PrintDoc.printPdfOptions(settings: ExportSettings): PdfOptions = pdfOptions(settings).copy(
    pages = null,
    cropMarks = settings.printCrop ?: (output.marks != PrintMarks.NONE),
    registerMarks = settings.printRegister,
    // A printer's own software sets its inks; it is sent screen colours.
    standard = com.isycat.dittoprint.export.PdfStandard.PLAIN, cmyk = false,
)

private fun PrintDoc.pageCount(): Int = if (output.kind == DocumentKind.SHEET) output.sheets().size.coerceAtLeast(1) else output.pages.size

/** How many sheets of paper one copy takes. */
private fun PrintDoc.printSheets(job: PrintOptions): Int = when {
    job.larger == Larger.TILES ->
        if (output.kind == DocumentKind.SHEET) pageCount() * job.layout(printedPage).tiles.size else output.pages.sumOf { job.layout(it.size).tiles.size }
    // A sheet document's backs are on the back of each sheet; a page document's pages take both sides in turn.
    job.sides == Sides.BOTH -> if (output.kind == DocumentKind.SHEET) pageCount() else (pageCount() + 1) / 2
    else -> pageCount()
}

private fun counted(count: Int, one: String, many: String) = if (count == 1) "1 $one" else "$count $many"

private fun paperWords(size: Size): String = listOfNotNull(Paper.named(size)?.name, "${mm(size.width)} × ${mm(size.height)} mm").joinToString(" ")

internal fun printButton(doc: PrintDoc): String {
    val job = doc.printOptions(doc.export)
    val file = doc.export.printer !in Printers.names
    val sheets = doc.printSheets(job) * job.copies
    return when {
        job.larger == Larger.TILES -> if (file) "Save ${counted(sheets, "sheet", "sheets")}" else "Print ${counted(sheets, "sheet", "sheets")}"
        file -> "Save PDF"
        else -> "Print"
    }
}

internal fun printSummary(doc: PrintDoc): String {
    val job = doc.printOptions(doc.export)
    val sheets = doc.printSheets(job) * job.copies
    return listOfNotNull(counted(sheets, "sheet", "sheets"), "both sides".takeIf { job.sides == Sides.BOTH }, paperWords(job.paper)).joinToString(", ")
}

@Composable
internal fun ColumnScope.PrinterSettings(doc: PrintDoc, settings: ExportSettings, measurer: TextMeasurer) {
    LaunchedEffect(Unit) { Printers.load() }
    val job = doc.printOptions(settings)
    val page = doc.printedPage
    val layout = job.layout(page)
    val tiles = job.larger == Larger.TILES
    val file = settings.printer !in Printers.names
    PropertyRow("Printer") {
        SelectField(
            listOf(Option("", "PDF file", detail = "The sheets, to print elsewhere")) + Printers.names.map { Option(it, it) },
            if (file) "" else settings.printer, { settings.printer = it }, "Printer", Modifier.weight(1f),
        )
    }
    if (file) Target(doc, "File", settings.printFile, ExportKind.PRINTER) { settings.printFile = it }
    PropertyRow("Paper") {
        val papers = Paper.standard.map { Option(it.size, it.name, detail = "${mm(it.size.width)} × ${mm(it.size.height)} mm") }
        val own = if (Paper.standard.none { it.size == job.paper }) listOf(Option(job.paper, "Custom", detail = "${mm(job.paper.width)} × ${mm(job.paper.height)} mm")) else emptyList()
        SelectField(own + papers, job.paper, { settings.printPaper = it }, "Paper", Modifier.weight(1f))
    }
    if (doc.hasBacks() && !tiles) {
        PropertyRow("Sides") {
            SegmentedChoice(Sides.entries.map { Choice(it, it.label) }, settings.sides, { settings.sides = it }, Modifier.weight(1f), fill = true)
        }
        if (settings.sides == Sides.BOTH) {
            PropertyRow("Turn on") {
                SegmentedChoice(TurnOn.entries.map { Choice(it, it.label) }, settings.turnOn, { settings.turnOn = it }, Modifier.weight(1f), fill = true)
            }
            PropertyRow("Back offset") {
                Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                    NumberField(settings.backX, { settings.backX = it }, "Back offset across", Modifier.weight(1f), Measure.Millimetres, limits = offsetLimits, step = 0.1, word = "X")
                    NumberField(settings.backY, { settings.backY = it }, "Back offset down", Modifier.weight(1f), Measure.Millimetres, limits = offsetLimits, step = 0.1, word = "Y")
                }
            }
            PropertyRow("") {
                Button(
                    if (file) "Save test sheet" else "Print test sheet", { doc.printTestSheet(measurer) }, icon = PrintIcons.Printer,
                    enabled = settings.progress == null, tip = "A sheet with a cross on the front and a scale on the back, for measuring the back offset",
                )
            }
        }
    }
    Heading("Size")
    if (tiles) {
        val width = page.width.mm * layout.scale
        PropertyRow("Poster") {
            Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                // The poster keeps the page's proportions, so each of the two sets the other.
                NumberField(width, { settings.posterWidth = it }, "Poster width", Modifier.weight(1f), Measure.Millimetres, limits = posterLimits, word = "W")
                NumberField(page.height.mm * layout.scale, { settings.posterWidth = it * page.width.mm / page.height.mm }, "Poster height", Modifier.weight(1f), Measure.Millimetres, limits = posterLimits, word = "H")
            }
        }
        PropertyRow("Scale") {
            NumberField(layout.scale * 100, { settings.posterWidth = page.width.mm * it / 100 }, "Scale", Modifier.weight(1f), Percent, limits = scaleLimits, decimals = 1)
        }
    } else {
        PropertyRow("Scale") {
            SegmentedChoice(listOf(Choice(false, "Actual size"), Choice(true, "Fit page")), settings.fitPage, { settings.fitPage = it }, Modifier.weight(1f), fill = true)
        }
    }
    PropertyRow("Larger pages") {
        SegmentedChoice(Larger.entries.map { Choice(it, it.label) }, job.larger, { settings.larger = it }, Modifier.weight(1f), fill = true)
    }
    if (tiles) {
        Heading("Tiles")
        PropertyRow("Overlap") {
            NumberField(settings.overlap, { settings.overlap = it }, "Overlap", Modifier.weight(1f), Measure.Millimetres, limits = overlapLimits)
        }
        PropertyRow("Printer margin") {
            NumberField(settings.printerMargin, { settings.printerMargin = it }, "Printer margin", Modifier.weight(1f), Measure.Millimetres, limits = marginLimits)
        }
        PropertyRow("Turn sheets") {
            SegmentedChoice(TurnSheets.entries.map { Choice(it, it.label) }, settings.turnSheets, { settings.turnSheets = it }, Modifier.weight(1f), fill = true)
        }
        PropertyRow("Sheets") { ReadValue("${layout.columns} × ${layout.rows}, ${counted(layout.tiles.size, "sheet", "sheets")}") }
        Heading("Marks")
        SwitchRow("Cut marks", settings.tileCutMarks, { settings.tileCutMarks = it })
        val last = layout.tiles.last().name
        SwitchRow(if (layout.tiles.size > 1) "Sheet names, A1 to $last" else "Sheet names", settings.sheetNames, { settings.sheetNames = it })
    } else {
        Heading("Marks")
        SwitchRow("Crop marks", doc.printPdfOptions(settings).cropMarks, { settings.printCrop = it })
        SwitchRow("Register marks", settings.printRegister, { settings.printRegister = it })
    }
    PropertyRow("Copies") {
        NumberField(settings.copies.toDouble(), { settings.copies = it.roundToInt().coerceAtLeast(1) }, "Copies", Modifier.weight(1f), limits = copyLimits, decimals = 0, steppers = true)
    }
}

/** A small picture of page or sheet [index] of the document, [wide] across. */
@Composable
private fun PagePicture(doc: PrintDoc, index: Int, wide: Dp, backs: PrintDocument? = null, over: DrawScope.(scale: Float) -> Unit = {}) {
    val document = backs ?: doc.output
    val sheet = document.kind == DocumentKind.SHEET
    val page = if (sheet) document.pages.first() else document.pages[index.coerceIn(0, document.pages.lastIndex)]
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    Canvas(Modifier.size(wide, wide * (page.size.height.mm / page.size.width.mm).toFloat())) {
        val scale = size.width / page.size.width.mm.toFloat()
        drawRect(Color.White)
        clipRect {
            if (sheet) {
                drawSheet(document, index, { doc.pictures.of(it)?.bitmap }, scale, null, { it.visible && !it.role.line }) { box ->
                    PxRect((box.x.mm * scale).toFloat(), (box.y.mm * scale).toFloat(), (box.right.mm * scale).toFloat(), (box.bottom.mm * scale).toFloat())
                }
            } else {
                drawPaper(page, Offset.Zero, scale)
                drawObjects(document, page, Offset.Zero, scale, art, shown = { it.visible && !it.role.line })
            }
            over(scale)
        }
    }
}

/** The overlaps of [layout]'s tiles over a page drawn [scale] pixels to its millimetre, and each tile's name. */
private fun DrawScope.drawTiles(layout: PrintLayout, overlap: Double, names: Boolean, measurer: TextMeasurer, scale: Float, band: Color, badge: Color, onBadge: Color) {
    // Tiles are in poster millimetres; the picture is of the page.
    val unit = scale / layout.scale.toFloat()
    val first = layout.tiles.first().window
    for (column in 1 until layout.columns) {
        val x = ((first.x.mm + column * (first.width.mm - overlap)) * unit).toFloat()
        drawRect(band, Offset(x, 0f), PxSize((overlap * unit).toFloat().coerceAtLeast(1f), size.height))
    }
    for (row in 1 until layout.rows) {
        val y = ((first.y.mm + row * (first.height.mm - overlap)) * unit).toFloat()
        drawRect(band, Offset(0f, y), PxSize(size.width, (overlap * unit).toFloat().coerceAtLeast(1f)))
    }
    if (!names) return
    val wide = first.width.mm * unit
    val style = ComposeTextStyle(color = onBadge, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    // Names are left out where the tiles are too small to hold them.
    if (wide < 26.dp.toPx()) return
    for (tile in layout.tiles) {
        val laid = measurer.measure(tile.name, style)
        val box = PxSize(laid.size.width + 12.dp.toPx(), laid.size.height + 4.dp.toPx())
        val centre = Offset(((tile.window.x.mm + tile.window.width.mm / 2) * unit).toFloat(), ((tile.window.y.mm + tile.window.height.mm / 2) * unit).toFloat())
        val at = Offset((centre.x - box.width / 2).coerceIn(0f, (size.width - box.width).coerceAtLeast(0f)), (centre.y - box.height / 2).coerceIn(0f, (size.height - box.height).coerceAtLeast(0f)))
        drawRoundRect(badge, at, box, CornerRadius(box.height / 2))
        drawText(laid, topLeft = at + Offset(6.dp.toPx(), 2.dp.toPx()))
    }
}

/** What the printer will be given: the page with its tiles marked, or the first sheet's front and back. */
@Composable
internal fun PrinterPreview(doc: PrintDoc, modifier: Modifier) {
    val settings = doc.export
    val job = doc.printOptions(settings)
    val layout = job.layout(doc.printedPage)
    val measurer = rememberTextMeasurer()
    Column(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        if (job.larger == Larger.TILES) {
            val band = Ditto.colors.primary.copy(alpha = 0.55f)
            val badge = Color(0xFF1D1C28)
            val page = doc.printedPage
            val wide = minOf(216.dp, 330.dp * (page.width.mm / page.height.mm).toFloat())
            PagePicture(doc, 0, wide) { scale -> drawTiles(layout, job.overlap.mm, job.sheetNames, measurer, scale, band, badge, Color.White) }
            Text(
                if (layout.tiles.size == 1) "1 sheet" else "${layout.tiles.size} sheets${if (doc.pageCount() > 1) " a page" else ""}, the overlap is marked",
                style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant, lines = 2, align = TextAlign.Center,
            )
        } else {
            val both = job.sides == Sides.BOTH
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val page = doc.printedPage
                val most = if (both) 103.dp else 216.dp
                val wide = minOf(most, 330.dp * (page.width.mm / page.height.mm).toFloat())
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PagePicture(doc, 0, wide)
                    Text(if (both) "Sheet 1, front" else "Sheet 1", style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
                }
                if (both) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val backs = doc.output.takeIf { it.kind == DocumentKind.SHEET }?.backs(turnsOverTop(doc.output.sheet, job.turnOn == TurnOn.LONG_EDGE))
                    if (backs != null) PagePicture(doc, 0, wide, backs) else PagePicture(doc, 1, wide)
                    Text("Sheet 1, back", style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
                }
            }
            val page = doc.printedPage
            if (page.width.mm * layout.scale > layout.sheet.width.mm + 0.01 || page.height.mm * layout.scale > layout.sheet.height.mm + 0.01) {
                Text(
                    "The page is larger than the paper, so its edges are cut off.",
                    style = Ditto.type.caption, color = Ditto.colors.warning, lines = 3, align = TextAlign.Center,
                )
            }
        }
    }
}

/** Makes the sheets of [document] for [job] and gives them to the chosen printer, or writes them as a PDF file. */
private suspend fun PrintDoc.printed(document: PrintDocument, job: PrintOptions, options: PdfOptions, name: String, typed: String, measurer: TextMeasurer): ExportNotice? {
    val printer = export.printer.takeIf { it in Printers.names }
    val file = if (printer == null) resolved(typed) ?: PrintHost.saveFile("Save the sheets", FilePath.of(typed), "*.pdf", "PDF files") ?: return null else null
    PrintFonts.ensure(document)
    PrintFonts.ensureDefault()
    val source = EditorExportSource(this, measurer)
    val sheet = job.layout(document.pages.first().size).sheet
    if (printer != null && picturePrinters() != null) {
        // A Windows printer takes no PDF: it is given each sheet as a picture, drawn by what draws the PDF.
        val pictures = try {
            startPictures(printer, name, sheet, job.copies, job.sides, job.turnOn)
        } catch (failure: IllegalStateException) {
            return ExportNotice("$printer did not take the print", failure.message.orEmpty(), failed = true)
        }
        return try {
            val sheets = RasterSheets(pictures.dpi) { pictures.band(it) }
            val result = DocumentPdf(Flow.document(document, PageArt(measurer, null, pictures = this.pictures)), options, source, sheets).print(job.copy(copies = 1)) { done, of ->
                export.progress = done.toFloat() / of.coerceAtLeast(1)
            }
            sheets.finish()
            pictures.end()
            ExportNotice("Sent ${counted(result.pages * job.copies, "sheet", "sheets")} to $printer", said(result.problems + source.stoodIn.map { "${PrintFonts.DEFAULT} stands in for the font $it, which could not be read" }))
        } catch (failure: Exception) {
            pictures.abort()
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            ExportNotice("$printer did not take the print", failure.message.orEmpty(), failed = true)
        }
    }
    // A printer makes the copies itself; a file holds every one.
    val result = DocumentPdf(Flow.document(document, PageArt(measurer, null, pictures)), options, source).print(if (printer == null) job else job.copy(copies = 1)) { done, of ->
        export.progress = done.toFloat() / of.coerceAtLeast(1)
    }
    val about = said(result.problems + source.stoodIn.map { "${PrintFonts.DEFAULT} stands in for the font $it, which could not be read" })
    if (file != null) {
        file.parent?.let { context.files.makeDirectories(it) }
        context.files.write(file, result.bytes)
        return ExportNotice("Saved ${file.name}", about, file)
    }
    val refused = sendToPrinter(printer!!, name, result.bytes, Printers.arguments(job, sheet, job.copies))
    return if (refused == null) ExportNotice("Sent ${counted(result.pages * job.copies, "sheet", "sheets")} to $printer", about)
    else ExportNotice("$printer did not take the print", refused, failed = true)
}

fun PrintDoc.exportPrint(measurer: TextMeasurer) = exporting {
    printed(output, printOptions(export), printPdfOptions(export), exportName, export.printFile.ifBlank { defaultTarget(ExportKind.PRINTER) }, measurer)
}

/** Prints the sheet for measuring the back offset, on the chosen paper and printer, with no offset. */
fun PrintDoc.printTestSheet(measurer: TextMeasurer) = exporting(closes = false) {
    val job = printOptions(export).copy(sides = Sides.BOTH, backOffset = Point.ORIGIN, larger = Larger.ONE_SHEET, fitPage = false, width = null, copies = 1)
    printed(TestSheet.document(job.paper), job, PdfOptions(cropMarks = false, title = "Back offset test"), "Back offset test", "back-offset-test.pdf", measurer)
}
