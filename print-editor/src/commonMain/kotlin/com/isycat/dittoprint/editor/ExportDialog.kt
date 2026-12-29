package com.isycat.dittoprint.editor

import com.isycat.compose.ditto.ReadValue
import com.isycat.dittoprint.model.LineStyle
import com.isycat.dittoprint.export.CutterMarks
import com.isycat.dittoprint.export.Cutter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import com.isycat.compose.ditto.DialogFrame
import com.isycat.compose.ditto.Icon
import com.isycat.compose.ditto.LabelColumn
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.pressable
import com.isycat.compose.ditto.SelectField
import com.isycat.dittoprint.export.PdfStandard
import com.isycat.compose.ditto.AnswerRow
import com.isycat.compose.ditto.CheckRow
import com.isycat.compose.ditto.Choice
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Field
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.PathField
import com.isycat.compose.ditto.ProgressBar
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.PropertyRows
import com.isycat.compose.ditto.ScrollColumn
import com.isycat.compose.ditto.ButtonGroup
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Text
import com.isycat.dittoprint.export.CutFiles
import com.isycat.dittoprint.export.DocumentPdf
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Problems
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.cutLines
import com.isycat.dittoprint.plugin.ExportPlugins
import kotlinx.coroutines.launch
import toolkit.files.FilePath
import kotlin.math.roundToInt

private val DotsPerInch = Measure("DPI", com.isycat.compose.ditto.Kind.Other)
private val dpiLimits = Limits(30.0, 2400.0, soft = false, fills = false)
private val bleedLimits = Limits(0.0, 10.0, soft = true)

private fun icon(kind: ExportKind) = when (kind) {
    ExportKind.PDF -> PrintIcons.Pdf
    ExportKind.PRINTER -> PrintIcons.Printer
    ExportKind.PNG -> PrintIcons.Picture
    ExportKind.SVG -> PrintIcons.Cut
    ExportKind.DXF -> PrintIcons.Lines
}

/** The width of the picture at the dialog's right. */
internal val PREVIEW = 210.dp

/** The one export dialog: the kinds of export at the left, what the chosen one is set to in the middle, what it will make at the right. */
@Composable
fun ExportDialog(doc: PrintDoc) {
    val kind = doc.exporting ?: return
    val plugin = ExportPlugins.of(doc.exportPlugin)
    val settings = doc.export
    val measurer = rememberTextMeasurer()
    val running = settings.progress != null
    val close = { if (!running) doc.exporting = null }
    val main = if (plugin != null) pluginButton(doc, plugin) else mainButton(doc, kind)
    val export = { if (plugin != null) doc.exportWith(plugin, measurer) else run(doc, kind, measurer) }
    DialogFrame(
        "Export", close, Modifier.width(960.dp), closes = true, onEnter = { if (main.second && !running) export() },
        foot = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                settings.progress?.let { ProgressBar(it, Modifier.fillMaxWidth()) }
                AnswerRow(main.first, export, onCancel = close, enabled = main.second, busy = running, gap = 8.dp) {
                    // The document's problems come first: a press leaves the dialog for the panel that lists them.
                    val problems = Problems.of(doc.document).size
                    if (problems > 0) ProblemsLink(problems, enabled = !running, onClick = close)
                    Text(if (plugin != null) pluginSummary(doc, plugin) else summary(doc, kind), Modifier.padding(start = if (problems > 0) 6.dp else 0.dp), color = Ditto.colors.onSurfaceVariant)
                }
            }
        },
    ) {
        // As high as its longest page on the designs, and less where the window is lower.
        Row(Modifier.weight(1f, fill = false).height(490.dp).fillMaxWidth()) {
            Kinds(doc, kind)
            ScrollColumn(Modifier.weight(1f).fillMaxHeight()) {
                PropertyRows(Modifier.fillMaxWidth().padding(start = 20.dp, end = 19.dp, top = 20.dp, bottom = 8.dp), remember { LabelColumn(114.dp) }) {
                    if (plugin != null) PluginSettings(doc, plugin)
                    else when (kind) {
                        ExportKind.PDF -> PdfSettings(doc, settings)
                        ExportKind.PRINTER -> PrinterSettings(doc, settings, measurer)
                        ExportKind.PNG -> PngSettings(doc, settings)
                        ExportKind.SVG, ExportKind.DXF -> CutSettings(doc, settings, kind)
                    }
                }
            }
            val place = Modifier.padding(start = 19.dp, end = 46.dp, top = 20.dp).width(PREVIEW).fillMaxHeight()
            if (plugin != null) PluginPreview(doc, plugin, place) else if (kind == ExportKind.PRINTER) PrinterPreview(doc, place) else Preview(doc, kind, place)
        }
    }
}

/** How many problems the document has, as a link to the panel that lists them. */
@Composable
private fun ProblemsLink(count: Int, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.pressable(RoundedCornerShape(6.dp), enabled, onClick = onClick).padding(vertical = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(DittoIcons.Warning, null, size = 16.dp, tint = Ditto.colors.warning)
        Text(if (count == 1) "1 problem" else "$count problems", style = Ditto.type.body.copy(textDecoration = TextDecoration.Underline), color = Ditto.colors.onSurface)
    }
}

private fun run(doc: PrintDoc, kind: ExportKind, measurer: androidx.compose.ui.text.TextMeasurer) = when (kind) {
    ExportKind.PDF -> doc.exportPdf(measurer)
    ExportKind.PRINTER -> doc.exportPrint(measurer)
    ExportKind.PNG -> doc.exportPng(measurer)
    ExportKind.SVG, ExportKind.DXF -> doc.exportCut(kind, measurer)
}

/** The main button's words, and whether there is anything for it to make. */
private fun mainButton(doc: PrintDoc, kind: ExportKind): Pair<String, Boolean> = when (kind) {
    ExportKind.PDF -> "Export PDF" to (doc.chosenPages(doc.export) != null)
    ExportKind.PRINTER -> printButton(doc) to true
    ExportKind.PNG -> pictures(doc).let { count -> (if (count == 1) "Export 1 picture" else "Export $count pictures") to (count > 0) }
    ExportKind.SVG, ExportKind.DXF -> cutFiles(doc).let { if (it > 0) it + doc.cutArtworks() else 0 }.let { count -> (if (count == 1) "Export 1 file" else "Export $count files") to (count > 0) }
}

internal fun sheets(doc: PrintDoc) = if (doc.output.kind == DocumentKind.SHEET) doc.output.sheets().size.coerceAtLeast(1) else doc.output.pages.size

private fun pictures(doc: PrintDoc): Int = (doc.chosenPngLayers(doc.export).size.let { if (doc.export.combined && it > 0) it + 1 else it }) * sheets(doc)

private fun cutFiles(doc: PrintDoc): Int = (0 until sheets(doc)).sumOf { index ->
    val lines = doc.exportedLines(index)
    if (lines.isEmpty()) 0 else if (doc.export.onePerKind) lines.map { it.role }.distinct().size else 1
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
            val count = counted(pictures(doc), "picture", "pictures")
            doc.pngBytes(doc.export)?.takeIf { it > 0 }?.let { "$count, about ${com.isycat.dittoprint.export.PngSize.said(it)}" } ?: count
        }
        ExportKind.SVG, ExportKind.DXF -> cutFiles(doc).let { if (it == 0) "There are no cut or fold lines" else "${if (doc.cutArtworks() > 0) "$it ${kind.label} and 1 PDF" else counted(it, "${kind.label} file", "${kind.label} files")}, $paper" }
    }
}

@Composable
private fun Kinds(doc: PrintDoc, at: ExportKind) {
    val free = doc.export.progress == null
    Column(Modifier.width(228.dp).fillMaxHeight().padding(start = 16.dp, end = 12.dp)) {
        for ((group, kinds) in ExportKind.entries.groupBy { it.group }) {
            KindGroup(group)
            for (kind in kinds) {
                val about = if (kind == ExportKind.PNG && doc.output.kind == DocumentKind.SHEET) "${(doc.export.pngDpi ?: doc.nativeDpi()).roundToInt()} DPI" else kind.about
                KindRow(kind.label, about, icon(kind), doc.exportPlugin == null && at == kind, free) {
                    doc.exportPlugin = null
                    doc.exporting = kind
                }
            }
        }
        val plugins = ExportPlugins.all
        if (plugins.isNotEmpty()) KindGroup("Plugins")
        for (plugin in plugins) KindRow(plugin.name, plugin.about, PrintIcons.Plugin, doc.exportPlugin == plugin.id, free) { doc.exportPlugin = plugin.id }
    }
}

@Composable
private fun KindGroup(name: String) =
    Text(name, Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp), Ditto.type.caption.copy(fontWeight = FontWeight.SemiBold), Ditto.colors.onSurfaceVariant)

/** One kind of export with what it makes under its name. */
@Composable
private fun KindRow(name: String, about: String, icon: ImageVector, chosen: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val ink = if (chosen) Ditto.colors.onSecondaryContainer else Ditto.colors.onSurface
    Row(
        Modifier.padding(bottom = 1.dp).fillMaxWidth().semantics { selected = chosen }
            .pressable(RoundedCornerShape(12.dp), enabled, Role.Tab, ground = if (chosen) Ditto.colors.secondaryContainer else Color.Transparent, onClick = onClick).height(44.dp).padding(horizontal = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(icon, null, size = 18.dp, tint = ink)
        Column(Modifier.weight(1f)) {
            Text(name, style = Ditto.type.body.copy(fontWeight = FontWeight.SemiBold), color = ink)
            Text(about, style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun Heading(text: String) = Text(text, Modifier.padding(top = 10.dp, bottom = 4.dp), Ditto.type.heading, Ditto.colors.onSurface)

/** A file or directory to export to, typed or browsed for. Left as it is, it reads the place beside the document. */
@Composable
internal fun Target(doc: PrintDoc, name: String, typed: String, kind: ExportKind, onSet: (String) -> Unit) {
    if (PrintHost.downloads != null) {
        // The browser knows where downloads go; pictures are named by the row below.
        if (kind != ExportKind.PNG) PropertyRow(name) { Field(typed.ifBlank { doc.defaultTarget(kind) }, onSet, name, Modifier.weight(1f)) }
        return
    }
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
            name, Modifier.weight(1f),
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
        ButtonGroup(
            listOfNotNull(Choice(PageChoice.ALL, "All $count"), if (sheet) null else Choice(PageChoice.THIS, "This page"), Choice(PageChoice.RANGE, "Range")),
            settings.pages, { settings.pages = it }, Modifier.weight(1f), fill = true,
        )
    }
    if (settings.pages == PageChoice.RANGE) PropertyRow("Range") {
        Field(settings.range, { settings.range = it }, "Range", Modifier.weight(1f), placeholder = "1-3, 5", error = if (doc.chosenPages(settings) == null) "Name pages from 1 to $count, as in 1-3, 5" else null, live = true)
    }
    PropertyRow("Colour") {
        ButtonGroup(listOf(Choice(false, "RGB"), Choice(true, "CMYK")), settings.cmyk, { settings.cmyk = it }, Modifier.weight(1f), fill = true)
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
    val dpi = settings.pngDpi ?: doc.nativeDpi()
    val size = document.pages.first().size
    Target(doc, "Into", settings.pngInto, ExportKind.PNG) { settings.pngInto = it }
    PropertyRow("Name") { Field(settings.pngName, { settings.pngName = it }, "Name", Modifier.weight(1f), code = true) }
    PropertyRow("Resolution") {
        NumberField(dpi, { settings.pngDpi = it }, "Resolution", Modifier.weight(1f), DotsPerInch, limits = dpiLimits, decimals = 0)
        Text("${spaced((size.width.mm * dpi / 25.4).roundToInt())} × ${spaced((size.height.mm * dpi / 25.4).roundToInt())} px", Modifier.padding(start = 8.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant)
    }
    PropertyRow("Background") {
        ButtonGroup(listOf(Choice(false, "Clear"), Choice(true, "White")), settings.white, { settings.white = it }, Modifier.weight(1f), fill = true)
    }
    Heading("Layers")
    val chosen = doc.chosenPngLayers(settings).map { it.id }.toSet()
    // Front layer first, as the Layers panel lists them.
    val can = doc.pngLayers().map { it.id }.toSet()
    for (layer in document.layers.filter { !it.role.line || it.role == LayerRole.CUT }) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            val on = layer.id in chosen
            val able = layer.id in can
            CheckRow(
                layer.name, on, { add -> settings.pngLayers = if (add) chosen + layer.id else chosen - layer.id }, Modifier.weight(1f), able,
                dot = Ink(layer.role.rgb).color(),
            )
            Text(holds(doc, layer).let { if (it.startsWith("0 ")) "unused" else it }, style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant)
        }
    }
    Heading("Extras")
    SwitchRow("One picture with every layer", settings.combined, { settings.combined = it })
    if (PrintHost.downloads == null) SwitchRow("Open the directory afterwards", settings.reveal, { settings.reveal = it })
}

/** Room before a layer's name with a dot in its colour. */
internal fun Modifier.layerDot(layer: Layer) = drawBehind { drawCircle(Ink(layer.role.rgb).color(), 4.dp.toPx(), Offset(6.dp.toPx(), size.height / 2)) }.padding(start = 18.dp)

/** What [layer] holds, in a few words. */
internal fun holds(doc: PrintDoc, layer: Layer): String {
    val document = doc.output
    fun counted(count: Int, one: String, many: String) = if (count == 1) "1 $one" else "$count $many"
    return if (document.kind == DocumentKind.SHEET) {
        if (layer.role == LayerRole.CUT) counted(document.outlined.size, "outline", "outlines") else counted(document.imagesOn(layer.id), "image", "images")
    } else counted(document.pages.sumOf { page -> page.objects.count { it.layer == layer.id } }, "object", "objects")
}

@Composable
private fun ColumnScope.CutSettings(doc: PrintDoc, settings: ExportSettings, kind: ExportKind) {
    val document = doc.fronts
    Target(doc, "File", settings.cutFile.let { if (it.isBlank()) "" else it.substringBeforeLast('.') + "." + kind.extension }, kind) { settings.cutFile = it }
    PropertyRow("Cutter") {
        SelectField(Cutter.entries.filter { it != Cutter.NONE }.plus(Cutter.NONE).map { Option(it, it.label) }, settings.cutter, { settings.cutter = it }, "Cutter", Modifier.weight(1f))
    }
    if (settings.cutter != Cutter.NONE) {
        PropertyRow("Mark inset") {
            NumberField(settings.markInset, { settings.markInset = it }, "Mark inset", Modifier.weight(1f), Measure.Millimetres, limits = insetLimits)
        }
        PropertyRow("Cutting area") {
            val area = CutterMarks.area(document.pages.first().size, Length(settings.markInset))
            ReadValue("${mm(area.width)} × ${mm(area.height)}", Modifier.weight(1f), unit = "mm")
        }
    }
    val counts = (0 until sheets(doc)).flatMap { index -> document.cutLines(if (document.kind == DocumentKind.SHEET) document.pages.first() else document.pages[index], index) }.groupingBy { it.role }.eachCount()
    val has = document.layers.filter { it.visible }.map { it.role }.toSet()
    Heading("Lines")
    for (role in LayerRole.entries.filter { it.line && (it in has || it in counts || it == LayerRole.CUT || it == LayerRole.HALF_CUT) }) {
        val count = counts[role] ?: 0
        val name = document.layers.firstOrNull { it.role == role }?.name ?: role.label
        PropertyRow(
            name,
            label = Modifier.drawBehind {
                val dashes = if (role.style == LineStyle.SOLID) null else PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                drawLine(Ink(role.rgb).color(), Offset(0f, size.height / 2), Offset(18.dp.toPx(), size.height / 2), 2.dp.toPx(), pathEffect = dashes)
            }.padding(start = 28.dp),
        ) {
            SelectField(
                listOf(Option(true, "Layer $name, ${CutFiles.colourName(role)}"), Option(false, "Leave out")), count > 0 && role !in settings.leftOut,
                { kept -> settings.leftOut = if (kept) settings.leftOut - role else settings.leftOut + role }, role.label, Modifier.weight(1f), enabled = count > 0,
            )
            Text(if (count == 0) "none" else if (count == 1) "1 line" else "$count lines", Modifier.width(56.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant, align = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
    Heading("Files")
    SwitchRow("One file per line type", settings.onePerKind, { settings.onePerKind = it })
    SwitchRow("Corner bridges", settings.bridges, { settings.bridges = it })
    if (settings.cutter != Cutter.NONE) SwitchRow("PDF of the artwork with the same marks", settings.cutArtwork, { settings.cutArtwork = it })
}

private val insetLimits = Limits(0.0, 25.0)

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
        ExportKind.SVG, ExportKind.DXF -> { layer -> layer.visible && layer.role.line && layer.role !in settings.leftOut }
    }
    val cutting = kind == ExportKind.SVG || kind == ExportKind.DXF
    val whole = com.isycat.dittoprint.model.Size(page.size.width + margin * 2.0, page.size.height + margin * 2.0)
    Column(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        val wide = PREVIEW
        val high = (wide * (whole.height.mm / whole.width.mm).toFloat()).coerceAtMost(330.dp)
        Canvas(Modifier.size(high * (whole.width.mm / whole.height.mm).toFloat(), high)) {
            val scale = size.width / whole.width.mm.toFloat()
            val origin = Offset((margin.mm * scale).toFloat(), (margin.mm * scale).toFloat())
            drawRect(if (kind == ExportKind.PNG && !settings.white) Color(0xFFE9E8F0) else Color.White)
            clipRect {
                if (sheet) {
                    drawSheet(document, index, doc.pictures::shown, scale, null, shown) { box ->
                        PxRect(origin.x + (box.x.mm * scale).toFloat(), origin.y + (box.y.mm * scale).toFloat(), origin.x + (box.right.mm * scale).toFloat(), origin.y + (box.bottom.mm * scale).toFloat())
                    }
                } else {
                    if (kind == ExportKind.PDF || settings.white) drawPaper(page, origin, scale)
                    if (kind == ExportKind.PDF) drawSheetMarks(document, origin, scale)
                    drawObjects(document, page, origin, scale, art, shown = shown)
                }
            }
            if (cutting && settings.cutter != Cutter.NONE) drawCutter(page.size, Length(settings.markInset), scale)
            if (kind == ExportKind.PDF) drawMarks(options.cropMarks, options.registerMarks, page.size, origin, scale, (options.bleed.mm * scale).toFloat())
        }
        Text(
            when (kind) {
                ExportKind.PDF, ExportKind.PRINTER -> {
                    val count = doc.chosenPages(settings)?.size ?: 0
                    "${if (sheet) "Sheet" else "Page"} ${index + 1} of ${maxOf(count, 1)}, ${mm(whole.width)} × ${mm(whole.height)} mm" + if (options.cropMarks || options.registerMarks) " with marks" else ""
                }
                ExportKind.PNG -> doc.pngFileName(settings, 0, doc.chosenPngLayers(settings).let { all -> (all.firstOrNull { it.role == LayerRole.COLOR } ?: all.firstOrNull())?.name })
                ExportKind.SVG, ExportKind.DXF -> if (settings.cutter == Cutter.NONE) "The lines a cutter follows" else "Hatched: outside the cutting area"
            },
            style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant, lines = 2, align = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** A cutter's marks on a sheet of size [page], and what lies outside the area it cuts, hatched. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCutter(page: com.isycat.dittoprint.model.Size, inset: Length, scale: Float) {
    fun box(at: Rect) = PxRect((at.x.mm * scale).toFloat(), (at.y.mm * scale).toFloat(), (at.right.mm * scale).toFloat(), (at.bottom.mm * scale).toFloat())
    val area = box(CutterMarks.area(page, inset))
    clipRect {
        clipRect(area.left, area.top, area.right, area.bottom, androidx.compose.ui.graphics.ClipOp.Difference) {
            val step = 8.dp.toPx()
            var x = 0f
            while (x < size.width + size.height) {
                drawLine(Color(0xFFB5B3C4), Offset(x, 0f), Offset(x - size.height, size.height), 1.dp.toPx())
                x += step
            }
        }
    }
    for (mark in CutterMarks.boxes(page, inset).map(::box)) drawRect(Color.Black, mark.topLeft, mark.size)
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
