package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as PxRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.isycat.compose.ditto.Ditto
import com.isycat.compose.ditto.DittoIcons
import com.isycat.compose.ditto.Field
import com.isycat.compose.ditto.Kind
import com.isycat.compose.ditto.Limits
import com.isycat.compose.ditto.Measure
import com.isycat.compose.ditto.NumberField
import com.isycat.compose.ditto.Option
import com.isycat.compose.ditto.PathField
import com.isycat.compose.ditto.PropertyRow
import com.isycat.compose.ditto.SelectField
import com.isycat.compose.ditto.Text
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.export.SheetPng
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.depth
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.plugin.ExportJob
import com.isycat.dittoprint.plugin.ExportPlugin
import com.isycat.dittoprint.plugin.JobLayer
import com.isycat.dittoprint.plugin.NumberSetting
import com.isycat.dittoprint.plugin.PickSetting
import com.isycat.dittoprint.plugin.PluginSetting
import com.isycat.dittoprint.plugin.refusal
import com.isycat.dittoprint.plugin.start
import com.isycat.dittoprint.plugin.use
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import toolkit.files.FilePath
import kotlin.math.roundToInt

private val PluginDpi = Measure("DPI", Kind.Other)
private val pluginDpiLimits = Limits(30.0, 2400.0, soft = false, fills = false)

/** The document's layers as [plugin] is to use them, back first: as the dialog is set, else as the plugin starts them. */
internal fun PrintDoc.pluginLayers(plugin: ExportPlugin): List<JobLayer> {
    val filled = pngLayers().map { it.id }.toSet()
    return output.layers.asReversed().map { layer ->
        val use = export.pluginUses["${plugin.id}/${layer.id}"]?.takeIf { set -> plugin.uses.any { it.id == set } } ?: plugin.use(layer.role, layer.id !in filled)
        JobLayer(layer.id, layer.name, layer.role, use, if (layer.role == LayerRole.DEPTH) output.depth else null)
    }
}

/** What [setting] of [plugin] is set to. */
internal fun PrintDoc.pluginValue(plugin: ExportPlugin, setting: PluginSetting): String =
    export.pluginValues["${plugin.id}/${setting.id}"] ?: plugin.start(setting, pluginLayers(plugin))

private fun PrintDoc.pluginDpi(plugin: ExportPlugin): Double = export.pluginDpi[plugin.id] ?: nativeDpi()

private fun PrintDoc.pluginTarget(plugin: ExportPlugin): String = export.pluginFile[plugin.id]?.takeIf { it.isNotBlank() } ?: "$exportName.${plugin.extension}"

private fun PrintDoc.sheetSize(sheet: Int): Size = if (output.kind == DocumentKind.SHEET) output.sheet else output.pages[sheet].size

/** Why [plugin] cannot export the document as the dialog is set, or null where it can. */
private fun PrintDoc.pluginRefusal(plugin: ExportPlugin): String? {
    val printed = plugin.uses.filter { it.printed }.map { it.id }.toSet()
    if (pluginLayers(plugin).none { it.use in printed }) return "No layer is printed"
    return (0 until sheets(this)).firstNotNullOfOrNull { plugin.refusal(sheetSize(it)) }
}

internal fun pluginButton(doc: PrintDoc, plugin: ExportPlugin): Pair<String, Boolean> = "Export .${plugin.extension}" to (doc.pluginRefusal(plugin) == null)

internal fun pluginSummary(doc: PrintDoc, plugin: ExportPlugin): String {
    doc.pluginRefusal(plugin)?.let { return it }
    val size = doc.sheetSize(0)
    val paper = listOfNotNull(Paper.named(size)?.name, "${mm(size.width)} × ${mm(size.height)} mm").joinToString(" ")
    val count = sheets(doc)
    val sheet = doc.output.kind == DocumentKind.SHEET
    val printed = plugin.uses.filter { it.printed }.map { it.id }.toSet()
    val uses = doc.pluginLayers(plugin).map { it.use }.filter { it in printed }.distinct().size
    val counted = if (count == 1) (if (sheet) "1 sheet" else "1 page") else "$count ${if (sheet) "sheets" else "pages"}"
    return "$counted, $paper, ${if (uses == 1) "1 ${plugin.useLabel.lowercase()}" else "$uses ${plugin.usesLabel.lowercase()}"}"
}

/** The page of the export dialog for [plugin]: the file, the resolution, each layer's use, and the plugin's own settings. */
@Composable
internal fun ColumnScope.PluginSettings(doc: PrintDoc, plugin: ExportPlugin) {
    val settings = doc.export
    val dpi = doc.pluginDpi(plugin)
    val size = doc.sheetSize(0)
    PropertyRow("File") {
        if (PrintHost.downloads != null) Field(doc.pluginTarget(plugin), { settings.pluginFile[plugin.id] = it }, "File", Modifier.weight(1f))
        else PathField(
            doc.pluginTarget(plugin), { settings.pluginFile[plugin.id] = it },
            onBrowse = {
                doc.context.scope.launch {
                    val from = FilePath.of(doc.pluginTarget(plugin))
                    val suggested = if (from.isAbsolute || doc.untitled) from else doc.file.sibling(from.text)
                    PrintHost.saveFile("Export ${plugin.name}", suggested, "*.${plugin.extension}", "${plugin.name} files")?.let { settings.pluginFile[plugin.id] = it.text }
                }
            },
            "File",
            Modifier.weight(1f).dropPlace(doc.carrying, "plugin-file", field = true, inDialog = true) { load, _ ->
                setsDirectory(load, "plugin-file", { "Export into $it" }) { chosen -> settings.pluginFile[plugin.id] = chosen.resolve(FilePath.of(doc.pluginTarget(plugin)).name).text }
            },
            DittoIcons.Description,
        )
    }
    PropertyRow("Resolution") {
        NumberField(dpi, { settings.pluginDpi[plugin.id] = it }, "Resolution", Modifier.weight(1f), PluginDpi, limits = pluginDpiLimits, decimals = 0)
        Text("${spaced((size.width.mm * dpi / 25.4).roundToInt())} × ${spaced((size.height.mm * dpi / 25.4).roundToInt())} px", Modifier.padding(start = 8.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant)
    }
    Heading(plugin.usesLabel)
    val layers = doc.pluginLayers(plugin).associateBy { it.id }
    // Front layer first, as the Layers panel lists them.
    for (layer in doc.output.layers) {
        val use = layers.getValue(layer.id).use
        PropertyRow(layer.name, label = Modifier.layerDot(layer)) {
            SelectField(
                plugin.uses.map { Option(it.id, it.label) }, use, { settings.pluginUses["${plugin.id}/${layer.id}"] = it }, "${layer.name}, ${plugin.useLabel.lowercase()}",
                Modifier.weight(1f),
            )
            Text(holds(doc, layer).let { if (it.startsWith("0 ")) "unused" else it }, Modifier.width(72.dp).padding(start = 8.dp), Ditto.type.caption, Ditto.colors.onSurfaceVariant, align = TextAlign.End)
        }
    }
    if (plugin.settings.isNotEmpty()) Heading(plugin.settingsLabel)
    for (setting in plugin.settings) {
        val value = doc.pluginValue(plugin, setting)
        val key = "${plugin.id}/${setting.id}"
        PropertyRow(setting.label) {
            when (setting) {
                is NumberSetting -> NumberField(
                    value.toDoubleOrNull() ?: setting.default, { settings.pluginValues[key] = it.toString() }, setting.label, Modifier.weight(1f),
                    if (setting.unit == "mm") Measure.Millimetres else Measure(setting.unit, Kind.Other),
                    limits = Limits(setting.least, setting.most), decimals = setting.decimals,
                )
                is PickSetting -> SelectField(setting.options.map { Option(it.first, it.second) }, value, { settings.pluginValues[key] = it }, setting.label, Modifier.weight(1f))
            }
        }
    }
}

/** What each use prints: the first sheet with the layers of that use alone, in the use's colour. */
@Composable
internal fun PluginPreview(doc: PrintDoc, plugin: ExportPlugin, modifier: Modifier) {
    val document = doc.output
    val sheet = document.kind == DocumentKind.SHEET
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    val page = if (sheet) document.pages.first() else document.pages[document.pages.indexOfFirst { it.id == doc.pageId }.coerceAtLeast(0)]
    val size = if (sheet) document.sheet else page.size
    val layers = doc.pluginLayers(plugin)
    val shown = plugin.uses.filter { use -> use.printed && layers.any { it.use == use.id } }
    Column(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        for (row in shown.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (use in row) Column(Modifier.width(70.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                val ids = layers.filter { it.use == use.id }.map { it.id }.toSet()
                val wide = 70.dp
                Canvas(Modifier.size(wide, wide * (size.height.mm / size.width.mm).toFloat())) {
                    val scale = this.size.width / size.width.mm.toFloat()
                    drawRect(Color.White)
                    clipRect {
                        val canvas = drawContext.canvas
                        // The layers are drawn apart from the paper, so that a tint colours them alone.
                        canvas.saveLayer(PxRect(Offset.Zero, this.size), Paint())
                        if (sheet) drawSheet(document, 0, doc.pictures::shown, scale, null, { it.id in ids }, paper = false, objects = sheetObjects(document, 0, Offset.Zero, scale, art)) { box ->
                            PxRect((box.x.mm * scale).toFloat(), (box.y.mm * scale).toFloat(), (box.right.mm * scale).toFloat(), (box.bottom.mm * scale).toFloat())
                        } else drawObjects(document, page, Offset.Zero, scale, art, shown = { it.id in ids })
                        use.tint?.let { drawRect(Color(0xFF000000 or it.toLong()), blendMode = BlendMode.SrcIn) }
                        canvas.restore()
                    }
                }
                Text(use.label, style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant, align = TextAlign.Center)
            }
        }
    }
}

/** One export of the open document for a plugin. */
private class PluginJob(
    private val doc: PrintDoc, private val plugin: ExportPlugin, private val measurer: TextMeasurer,
    /** The file that was chosen, and what writes it and those beside it. */
    private val file: FilePath, private val files: ExportFiles,
) : ExportJob {
    private val output = doc.output
    private val sheet = output.kind == DocumentKind.SHEET
    private val source = EditorExportSource(doc, measurer)
    private val values = plugin.settings.associate { it.id to doc.pluginValue(plugin, it) }
    val problems = ArrayList<String>()
    val written = ArrayList<FilePath>()

    override val name = doc.exportName
    override val sheets = sheets(doc)
    override val dpi = doc.pluginDpi(plugin)
    override val layers = doc.pluginLayers(plugin)

    override fun size(sheet: Int): Size = doc.sheetSize(sheet)

    override fun value(setting: String): String = values.getValue(setting)

    private suspend fun picture(index: Int, layers: Set<String>, dpi: Double, shrink: Length): ByteArray = if (sheet) {
        val png = SheetPng(output, index, layers, dpi, false, source, shrink, doc.sheetPngObjects(index, dpi, measurer))
        png.write { _, _ -> yield() }.also { problems += png.problems }
    } else doc.pagePng(index, dpi, false, measurer, { it.id in layers }, {}, shrink)

    override suspend fun png(sheet: Int, layers: Set<String>, shrink: Length): ByteArray = picture(sheet, layers, dpi, shrink)

    override suspend fun pixels(sheet: Int, layers: Set<String>, dpi: Double): Pixels = decodePixels(picture(sheet, layers, dpi, Length.ZERO))

    override suspend fun progress(share: Float) {
        doc.export.progress = share.coerceIn(0f, 1f)
        yield()
    }

    override suspend fun file(suffix: String, bytes: ByteArray) {
        val target = if (suffix.isEmpty()) file else file.sibling("${file.nameWithoutExtension}$suffix.${plugin.extension}")
        files.write(target, bytes)
        written += target
    }
}

/** Exports the document with [plugin] as the dialog is set: one file, or one a sheet where the plugin makes them so. */
fun PrintDoc.exportWith(plugin: ExportPlugin, measurer: TextMeasurer) = exporting {
    pluginRefusal(plugin)?.let { return@exporting ExportNotice(it, failed = true) }
    val typed = pluginTarget(plugin).substringBeforeLast('.') + "." + plugin.extension
    val file = exportTarget(typed, "Export ${plugin.name}", plugin.extension, "${plugin.name} files") ?: return@exporting null
    PrintFonts.ensure(output)
    val files = ExportFiles(this)
    val job = PluginJob(this, plugin, measurer, file, files)
    plugin.export(job)
    val written = job.written
    val packed = files.end()
    when (written.size) {
        0 -> ExportNotice("The plugin made no file", failed = true)
        1 -> ExportNotice("Exported ${written[0].name}", said(job.problems), files.shown(written[0]))
        else -> ExportNotice("Exported ${written.size} ${plugin.name} files$packed", said(job.problems), files.shown(written[0]))
    }
}
