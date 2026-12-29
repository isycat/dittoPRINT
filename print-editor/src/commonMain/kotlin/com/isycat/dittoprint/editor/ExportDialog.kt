package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.SelectField
import com.isycat.dittoprint.export.PdfStandard
import com.isycat.compose.ditto.AnswerRow
import com.isycat.compose.ditto.CheckRow
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Field
import com.isycat.compose.ditto.ItemList
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.ListItem
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.PathField
import com.isycat.compose.ditto.ProgressBar
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ScrollColumn
import com.isycat.compose.ditto.SegmentedChoice
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Text
import com.isycat.dittoprint.export.CutFiles
import com.isycat.dittoprint.export.DocumentPdf
import com.isycat.dittoprint.export.SheetPng
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Problems
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.cutLines
import com.isycat.dittoprint.plugin.ExportPlugins
import com.isycat.editormodule.frame.LocalFrameWindows
import kotlinx.coroutines.launch
import toolkit.files.FilePath
import kotlin.math.roundToInt

private val DotsPerInch = Measure("DPI", com.isycat.compose.ditto.Kind.Other)
private val dpiLimits = Limits(30.0, 2400.0, soft = false, fills = false)
private val bleedLimits = Limits(0.0, 50.0, soft = true, fills = false)

private fun icon(kind: ExportKind) = when (kind) {
    ExportKind.PDF -> DittoIcons.Description
    ExportKind.PRINTER -> PrintIcons.Printer
    ExportKind.PNG -> DittoIcons.Image
    ExportKind.SVG -> PrintIcons.Cut
    ExportKind.DXF -> PrintIcons.Path
}


/** The one export dialog: the kinds of export at the left, what the chosen one is set to in the middle, what it will make at the right. */
@Composable
fun ExportDialog(doc: PrintDoc) {
    val kind = doc.exporting ?: return
    val plugin = ExportPlugins.of(doc.exportPlugin)
    val settings = doc.export
    val measurer = rememberTextMeasurer()
    val running = settings.progress != null
    val close = { if (!running) doc.exporting = null }
    val ground = toolkit.ui.Theme.colors.panel
    LocalFrameWindows.current.Dialog("Export", DpSize(960.dp, 560.dp), ground, false, close, { false }) { modifier ->
        Column(modifier.background(ground)) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Kinds(doc, kind)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    ScrollColumn(Modifier.fillMaxSize()) {
                        PropertyRows(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp)) {
                            if (plugin != null) PluginSettings(doc, plugin)
                            else when (kind) {
                                ExportKind.PDF -> PdfSettings(doc, settings)
                                ExportKind.PRINTER -> PrinterSettings(doc, settings, measurer)
                                ExportKind.PNG -> PngSettings(doc, settings)
                                ExportKind.SVG, ExportKind.DXF -> CutSettings(doc, settings, kind)
                            }
                        }
                    }
                }
                if (plugin != null) PluginPreview(doc, plugin, Modifier.width(248.dp).fillMaxHeight().padding(end = 24.dp, top = 6.dp))
                else if (kind == ExportKind.PRINTER) PrinterPreview(doc, Modifier.width(248.dp).fillMaxHeight().padding(end = 24.dp, top = 6.dp))
                else Preview(doc, kind, Modifier.width(248.dp).fillMaxHeight().padding(end = 24.dp, top = 6.dp))
            }
            settings.progress?.let { ProgressBar(it, Modifier.fillMaxWidth().padding(horizontal = 24.dp)) }
            val main = if (plugin != null) pluginButton(doc, plugin) else mainButton(doc, kind)
            AnswerRow(
                main.first, { if (plugin != null) doc.exportWith(plugin, measurer) else run(doc, kind, measurer) }, Modifier.padding(start = 24.dp, end = 20.dp, top = 12.dp, bottom = 20.dp), onCancel = close,
                enabled = main.second, busy = running, gap = 8.dp,
                aside = {
                    // The document's problems come first: a press leaves the dialog for the panel that lists them.
                    val problems = Problems.of(doc.document).size
                    if (problems > 0 && !running) com.isycat.compose.ditto.Button(
                        if (problems == 1) "1 problem" else "$problems problems", close, kind = com.isycat.compose.ditto.ButtonKind.Text, icon = DittoIcons.Warning, tip = "Show them in the Problems panel",
                    )
                    Text(if (plugin != null) pluginSummary(doc, plugin) else summary(doc, kind), color = Ditto.colors.onSurfaceVariant)
                },
            )
        }
    }
}

private fun run(doc: PrintDoc, kind: ExportKind, measurer: androidx.compose.ui.text.TextMeasurer) = when (kind) {
    ExportKind.PDF -> doc.exportPdf(measurer)
    ExportKind.PRINTER -> doc.exportPrint(measurer)
    ExportKind.PNG -> doc.exportPng(measurer)
    ExportKind.SVG, ExportKind.DXF -> doc.exportCut(kind)
}

/** The main button's words, and whether there is anything for it to make. */
private fun mainButton(doc: PrintDoc, kind: ExportKind): Pair<String, Boolean> = when (kind) {
    ExportKind.PDF -> "Export PDF" to (doc.chosenPages(doc.export) != null)
    ExportKind.PRINTER -> printButton(doc) to true
    ExportKind.PNG -> pictures(doc).let { count -> (if (count == 1) "Export 1 picture" else "Export $count pictures") to (count > 0) }
    ExportKind.SVG, ExportKind.DXF -> cutFiles(doc).let { count -> (if (count == 1) "Export 1 file" else "Export $count files") to (count > 0) }
}

internal fun sheets(doc: PrintDoc) = if (doc.output.kind == DocumentKind.SHEET) doc.output.sheets().size.coerceAtLeast(1) else doc.output.pages.size

private fun pictures(doc: PrintDoc): Int = (doc.chosenPngLayers(doc.export).size.let { if (doc.export.combined && it > 0) it + 1 else it }) * sheets(doc)

private fun cutFiles(doc: PrintDoc): Int {
    val document = doc.output
    return (0 until sheets(doc)).sumOf { index ->
        val lines = document.cutLines(if (document.kind == DocumentKind.SHEET) document.pages.first() else document.pages[index], index)
        if (lines.isEmpty()) 0 else if (doc.export.onePerKind) lines.map { it.role }.distinct().size else 1
    }
}

private fun summary(doc: PrintDoc, kind: ExportKind): String {
    val document = doc.output
    val size = document.pages.first().size
    val paper = listOfNotNull(com.isycat.dittoprint.model.Paper.named(size)?.name, "${mm(size.width)} × ${mm(size.height)} mm").joinToString(" ")
    val sheet = document.kind == DocumentKind.SHEET
    fun counted(count: Int, one: String, many: String) = if (count == 1) "1 $one" else "$count $many"
    return when (kind) {
        ExportKind.PDF -> {
            val count = doc.chosenPages(doc.export)?.size ?: return "The range names no page"
            "${if (sheet) counted(count, "sheet", "sheets") else counted(count, "page", "pages")}, $paper"
        }
        ExportKind.PRINTER -> printSummary(doc)
        ExportKind.PNG -> {
            val dpi = doc.export.pngDpi ?: doc.nativeDpi()
            val width = (size.width.mm * dpi / 25.4).roundToInt()
            val height = (size.height.mm * dpi / 25.4).roundToInt()
            "${counted(pictures(doc), "picture", "pictures")}, ${spaced(width)} × ${spaced(height)} px"
        }
        ExportKind.SVG, ExportKind.DXF -> cutFiles(doc).let { if (it == 0) "There are no cut or fold lines" else "${counted(it, "${kind.label} file", "${kind.label} files")}, $paper" }
    }
}

@Composable
private fun Kinds(doc: PrintDoc, at: ExportKind) {
    Column(Modifier.width(228.dp).fillMaxHeight().padding(start = 16.dp, end = 12.dp)) {
        for ((group, kinds) in ExportKind.entries.groupBy { it.group }) {
            Text(group, Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp), Ditto.type.caption.copy(fontWeight = FontWeight.SemiBold), Ditto.colors.onSurfaceVariant)
            ItemList(
                kinds.map { kind ->
                    val about = if (kind == ExportKind.PNG && doc.output.kind == DocumentKind.SHEET) "${(doc.export.pngDpi ?: doc.nativeDpi()).roundToInt()} DPI" else kind.about
                    ListItem(kind, kind.label, icon = icon(kind), about = about)
                },
                at.takeIf { doc.exportPlugin == null },
                // A press on the one already shown leaves it shown.
                { picked ->
                    if (doc.export.progress == null && picked != null) {
                        doc.exportPlugin = null
                        doc.exporting = picked
                    }
                },
            )
        }
        val plugins = ExportPlugins.all
        if (plugins.isNotEmpty()) {
            Text("Plugins", Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp), Ditto.type.caption.copy(fontWeight = FontWeight.SemiBold), Ditto.colors.onSurfaceVariant)
            ItemList(
                plugins.map { ListItem(it.id, it.name, icon = PrintIcons.Plugin, about = it.about) },
                doc.exportPlugin, { picked -> if (doc.export.progress == null && picked != null) doc.exportPlugin = picked },
            )
        }
    }
}

@Composable
internal fun Heading(text: String) = Text(text, Modifier.padding(top = 10.dp, bottom = 2.dp), Ditto.type.body.copy(fontWeight = FontWeight.SemiBold))

/** A file or directory to export to, typed or browsed for. Left as it is, it reads the place beside the document. */
@Composable
internal fun Target(doc: PrintDoc, name: String, typed: String, kind: ExportKind, onSet: (String) -> Unit) {
    PropertyRow(name) {
        PathField(
            typed.ifBlank { doc.defaultTarget(kind) }, onSet,
            onBrowse = {
                doc.context.scope.launch {
                    val from = FilePath.of(typed.ifBlank { doc.defaultTarget(kind) })
                    val chosen = if (kind == ExportKind.PNG) PrintHost.chooseDirectory("Export pictures into", doc.file.parent.takeIf { !doc.untitled })
                    else PrintHost.saveFile("Export ${kind.label}", if (from.isAbsolute || doc.untitled) from else doc.file.sibling(from.text), "*.${kind.extension}", "${kind.label} files")
                    chosen?.let { onSet(it.text) }
                }
            },
            name, Modifier.weight(1f), icon = if (kind == ExportKind.PNG) DittoIcons.Folder else icon(kind),
        )
    }
}

@Composable
private fun ColumnScope.PdfSettings(doc: PrintDoc, settings: ExportSettings) {
    val sheet = doc.output.kind == DocumentKind.SHEET
    val options = doc.pdfOptions(settings)
    Target(doc, "File", settings.pdfFile, ExportKind.PDF) { settings.pdfFile = it }
    PropertyRow("Standard") {
        SelectField(PdfStandard.entries.map { Option(it, it.label) }, settings.standard, { settings.standard = it }, "Standard", Modifier.weight(1f))
    }
    val count = sheets(doc)
    PropertyRow(if (sheet) "Sheets" else "Pages") {
        SegmentedChoice(
            listOfNotNull(Choice(PageChoice.ALL, "All $count"), if (sheet) null else Choice(PageChoice.THIS, "This page"), Choice(PageChoice.RANGE, "Range")),
            settings.pages, { settings.pages = it }, Modifier.weight(1f), fill = true,
        )
    }
    if (settings.pages == PageChoice.RANGE) PropertyRow("Range") {
        Field(settings.range, { settings.range = it }, "Range", Modifier.weight(1f), placeholder = "1-3, 5", error = if (doc.chosenPages(settings) == null) "Name pages from 1 to $count, as in 1-3, 5" else null, live = true)
    }
    PropertyRow("Colour") {
        SegmentedChoice(listOf(Choice(false, "RGB"), Choice(true, "CMYK")), settings.cmyk, { settings.cmyk = it }, Modifier.weight(1f), fill = true)
    }
    PropertyRow("Picture limit") {
        NumberField(settings.pictureDpi, { settings.pictureDpi = it }, "Picture limit", Modifier.weight(1f), DotsPerInch, limits = dpiLimits, decimals = 0)
    }
    Heading("Marks")
    PropertyRow("Bleed") {
        NumberField(options.bleed.mm, { settings.bleed = it }, "Bleed", Modifier.weight(1f), Measure.Millimetres, limits = bleedLimits)
    }
    SwitchRow("Crop marks", options.cropMarks, { settings.cropMarks = it })
    SwitchRow("Register marks", options.registerMarks, { settings.registerMarks = it })
    Heading("Layers")
    SwitchRow("White and gloss as named inks", settings.specialInks, { settings.specialInks = it })
    SwitchRow("Cut and fold lines as named inks", settings.lineInks, { settings.lineInks = it })
    SwitchRow("Keep layers in the PDF", settings.keepLayers, { settings.keepLayers = it })
}

@Composable
private fun ColumnScope.PngSettings(doc: PrintDoc, settings: ExportSettings) {
    val document = doc.output
    val sheet = document.kind == DocumentKind.SHEET
    val dpi = settings.pngDpi ?: doc.nativeDpi()
    val size = document.pages.first().size
    Target(doc, "Into", settings.pngInto, ExportKind.PNG) { settings.pngInto = it }
    PropertyRow("Name") { Field(settings.pngName, { settings.pngName = it }, "Name", Modifier.weight(1f), code = true) }
    PropertyRow("Resolution") {
        NumberField(dpi, { settings.pngDpi = it }, "Resolution", Modifier.weight(1f), DotsPerInch, limits = dpiLimits, decimals = 0)
        Text("${spaced((size.width.mm * dpi / 25.4).roundToInt())} × ${spaced((size.height.mm * dpi / 25.4).roundToInt())} px", Modifier.padding(start = 8.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant)
    }
    PropertyRow("Background") {
        SegmentedChoice(listOf(Choice(false, "Clear"), Choice(true, "White")), settings.white, { settings.white = it }, Modifier.weight(1f), fill = true)
    }
    Heading("Layers")
    val chosen = doc.chosenPngLayers(settings).map { it.id }.toSet()
    // Front layer first, as the Layers panel lists them.
    for (layer in doc.pngLayers().asReversed()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CheckRow(layer.name, layer.id in chosen, { on -> settings.pngLayers = if (on) chosen + layer.id else chosen - layer.id }, Modifier.weight(1f))
            Text(holds(doc, layer), style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
        }
    }
    Heading("Extras")
    SwitchRow("One picture with every layer", settings.combined, { settings.combined = it })
    SwitchRow("Open the directory afterwards", settings.reveal, { settings.reveal = it })
    if (!sheet) Spacer(Modifier.height(0.dp))
}

/** What [layer] holds, in a few words. */
internal fun holds(doc: PrintDoc, layer: Layer): String {
    val document = doc.output
    fun counted(count: Int, one: String, many: String) = if (count == 1) "1 $one" else "$count $many"
    return if (document.kind == DocumentKind.SHEET) {
        if (layer.role == LayerRole.CUT) counted(document.items.size, "outline", "outlines") else counted(document.imagesOn(layer.id), "image", "images")
    } else counted(document.pages.sumOf { page -> page.objects.count { it.layer == layer.id } }, "object", "objects")
}

@Composable
private fun ColumnScope.CutSettings(doc: PrintDoc, settings: ExportSettings, kind: ExportKind) {
    val document = doc.output
    Target(doc, "File", settings.cutFile.ifBlank { "" }.let { if (it.isBlank()) "" else it.substringBeforeLast('.') + "." + kind.extension }, kind) { settings.cutFile = it }
    val lines = (0 until sheets(doc)).flatMap { index -> document.cutLines(if (document.kind == DocumentKind.SHEET) document.pages.first() else document.pages[index], index) }
    Heading("Lines")
    if (lines.isEmpty()) Text("Nothing is on a cut, fold or perforation layer yet.", color = Ditto.colors.onSurfaceVariant, lines = 2)
    for ((role, own) in lines.groupBy { it.role }) {
        PropertyRow(role.label) {
            Canvas(Modifier.size(24.dp, 12.dp)) { drawLine(Ink(role.rgb).color(), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx()) }
            Text("Layer ${CutFiles.layerName(role)}", Modifier.weight(1f).padding(start = 8.dp))
            Text(if (own.size == 1) "1 line" else "${own.size} lines", style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
        }
    }
    Heading("Files")
    SwitchRow("One file per line type", settings.onePerKind, { settings.onePerKind = it })
}

private typealias Ink = com.isycat.dittoprint.model.Ink

/** What the export will make: the first page or sheet of it, as small as fits. */
@Composable
private fun Preview(doc: PrintDoc, kind: ExportKind, modifier: Modifier) {
    val document = doc.output
    val settings = doc.export
    val sheet = document.kind == DocumentKind.SHEET
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    val index = if (kind == ExportKind.PDF) doc.chosenPages(settings)?.firstOrNull() ?: 0 else if (sheet) 0 else document.pages.indexOfFirst { it.id == doc.pageId }.coerceAtLeast(0)
    val page = if (sheet) document.pages.first() else document.pages[index]
    val options = doc.pdfOptions(settings)
    val margin = if (kind == ExportKind.PDF) DocumentPdf(document, options, NoSource).margin else Length.ZERO
    val pngLayers = doc.chosenPngLayers(settings).map { it.id }.toSet()
    val shown: (Layer) -> Boolean = when (kind) {
        ExportKind.PDF, ExportKind.PRINTER -> { layer -> layer.visible && (if (layer.role.line) options.lineInks else layer.role == LayerRole.COLOR || options.specialInks) }
        ExportKind.PNG -> { layer -> layer.id in pngLayers }
        ExportKind.SVG, ExportKind.DXF -> { layer -> layer.visible && layer.role.line }
    }
    val whole = com.isycat.dittoprint.model.Size(page.size.width + margin * 2.0, page.size.height + margin * 2.0)
    Column(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        val wide = 216.dp
        val high = (wide * (whole.height.mm / whole.width.mm).toFloat()).coerceAtMost(330.dp)
        Canvas(Modifier.size(high * (whole.width.mm / whole.height.mm).toFloat(), high)) {
            val scale = size.width / whole.width.mm.toFloat()
            val origin = Offset((margin.mm * scale).toFloat(), (margin.mm * scale).toFloat())
            drawRect(if (kind == ExportKind.PNG && !settings.white) Color(0xFFE9E8F0) else Color.White)
            clipRect {
                if (sheet) {
                    drawSheet(document, index, { doc.pictures.of(it)?.bitmap }, scale, null, shown) { box ->
                        PxRect(origin.x + (box.x.mm * scale).toFloat(), origin.y + (box.y.mm * scale).toFloat(), origin.x + (box.right.mm * scale).toFloat(), origin.y + (box.bottom.mm * scale).toFloat())
                    }
                } else {
                    if (kind == ExportKind.PDF || settings.white) drawPaper(page, origin, scale)
                    drawObjects(document, page, origin, scale, art, shown = shown)
                }
            }
            if (kind == ExportKind.PDF) drawMarks(options.cropMarks, options.registerMarks, page.size, origin, scale, (options.bleed.mm * scale).toFloat())
        }
        Text(
            when (kind) {
                ExportKind.PDF, ExportKind.PRINTER -> {
                    val count = doc.chosenPages(settings)?.size ?: 0
                    "${if (sheet) "Sheet" else "Page"} ${index + 1} of ${maxOf(count, 1)}, ${mm(whole.width)} × ${mm(whole.height)} mm" + if (options.cropMarks || options.registerMarks) " with marks" else ""
                }
                ExportKind.PNG -> "${mm(whole.width)} × ${mm(whole.height)} mm at ${(settings.pngDpi ?: doc.nativeDpi()).roundToInt()} DPI"
                ExportKind.SVG, ExportKind.DXF -> "The lines a cutter follows"
            },
            style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant, lines = 2, align = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** The crop and register marks round a page of [page]'s size in the preview. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMarks(crop: Boolean, register: Boolean, page: com.isycat.dittoprint.model.Size, origin: Offset, scale: Float, bleed: Float) {
    val w = (page.width.mm * scale).toFloat()
    val h = (page.height.mm * scale).toFloat()
    val gap = bleed + (DocumentPdf.MARK_GAP.mm * scale).toFloat()
    val length = (DocumentPdf.MARK_LENGTH.mm * scale).toFloat()
    val ink = Color.Black
    val width = 1f
    if (crop) {
        for (x in listOf(0f, w)) {
            drawLine(ink, origin + Offset(x, -gap - length), origin + Offset(x, -gap), width)
            drawLine(ink, origin + Offset(x, h + gap), origin + Offset(x, h + gap + length), width)
        }
        for (y in listOf(0f, h)) {
            drawLine(ink, origin + Offset(-gap - length, y), origin + Offset(-gap, y), width)
            drawLine(ink, origin + Offset(w + gap, y), origin + Offset(w + gap + length, y), width)
        }
    }
    if (register) {
        val away = gap + length / 2
        for (at in listOf(Offset(w / 2, -away), Offset(w / 2, h + away), Offset(-away, h / 2), Offset(w + away, h / 2))) {
            drawCircle(ink, length * 0.3f, origin + at, style = Stroke(width))
            drawLine(ink, origin + at - Offset(length / 2, 0f), origin + at + Offset(length / 2, 0f), width)
            drawLine(ink, origin + at - Offset(0f, length / 2), origin + at + Offset(0f, length / 2), width)
        }
    }
}

/** A source for measuring a PDF's sheet without making one. */
private object NoSource : com.isycat.dittoprint.export.ExportSource {
    override suspend fun pixels(source: String) = null
    override fun font(style: com.isycat.dittoprint.model.TextStyle) = null
    override fun lines(frame: com.isycat.dittoprint.model.TextFrame) = emptyList<com.isycat.dittoprint.export.SetLine>()
}
