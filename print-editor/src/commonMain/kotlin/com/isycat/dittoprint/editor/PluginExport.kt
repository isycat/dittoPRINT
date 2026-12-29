package com.isycat.dittoprint.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import com.isycat.compose.ditto.SwitchRow
import com.isycat.compose.ditto.Text
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Side
import com.isycat.dittoprint.model.depth
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Paper
import com.isycat.dittoprint.plugin.ExportJob
import com.isycat.dittoprint.plugin.ExportPlugin
import com.isycat.dittoprint.plugin.JobLayer
import com.isycat.dittoprint.plugin.JobSide
import com.isycat.dittoprint.plugin.Share
import com.isycat.dittoprint.plugin.NumberSetting
import com.isycat.dittoprint.plugin.PickSetting
import com.isycat.dittoprint.plugin.PluginSetting
import com.isycat.dittoprint.plugin.refusal
import com.isycat.dittoprint.plugin.start
import com.isycat.dittoprint.plugin.use
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import toolkit.files.FilePath
import kotlin.math.roundToInt

private val PluginDpi = Measure("DPI", Kind.Other)
private val pluginDpiLimits = Limits(30.0, 2400.0, logarithmic = true)

/** The document's layers as [plugin] is to use them, back first: as the dialog is set, else as the plugin starts them. */
internal fun PrintDoc.pluginLayers(plugin: ExportPlugin): List<JobLayer> {
    val filled = pngLayers().map { it.id }.toSet()
    return document.layers.asReversed().map { layer ->
        val empty = layer.id !in filled
        val use = export.pluginUses["${plugin.id}/${layer.id}"]?.takeIf { set -> plugin.uses.any { it.id == set } } ?: plugin.chosenUse(layer.role)?.takeIf { !empty } ?: plugin.use(layer.role, empty)
        JobLayer(layer.id, layer.name, layer.role, use, if (layer.role == LayerRole.DEPTH) document.depth else null)
    }
}

/** What [setting] of [plugin] is set to. */
internal fun PrintDoc.pluginValue(plugin: ExportPlugin, setting: PluginSetting): String =
    plugin.chosen(setting) ?: plugin.start(setting, pluginLayers(plugin))

/** What a plugin's setting is kept under in [PrintPrefs.pluginValues]. */
internal fun ExportPlugin.key(setting: PluginSetting) = "$id/${setting.id}"

/** What the use of the layers of [role] is kept under there. */
internal fun ExportPlugin.useKey(role: LayerRole) = "$id/use/${role.name}"

private val ExportPlugin.opensKey get() = "$id/open"

/** Whether its files are opened in the program they are for once they are made: unless the person switched that off. */
internal val ExportPlugin.opens: Boolean get() = PrintPrefs.pluginValues[opensKey] != "no"

internal fun ExportPlugin.setOpens(on: Boolean) = PrintPrefs.setPlugin(opensKey, if (on) null else "no")

/** What the person set [setting] to; null where they set nothing it can be. */
internal fun ExportPlugin.chosen(setting: PluginSetting): String? = PrintPrefs.pluginValues[key(setting)]?.takeIf { value ->
    when (setting) {
        is NumberSetting -> value.toDoubleOrNull()?.let { it in setting.least..setting.most } == true
        is PickSetting -> setting.options.any { it.first == value }
    }
}

/** The use the person set for the layers of [role]; null where they set none the plugin has. */
internal fun ExportPlugin.chosenUse(role: LayerRole): String? = PrintPrefs.pluginValues[useKey(role)]?.takeIf { set -> uses.any { it.id == set } }

private fun PrintDoc.pluginDpi(plugin: ExportPlugin): Double = export.pluginDpi[plugin.id] ?: nativeDpi()

private fun PrintDoc.pluginTarget(plugin: ExportPlugin): String = export.pluginFile[plugin.id]?.takeIf { it.isNotBlank() } ?: "$exportName.${plugin.extension}"

/** Why [plugin] cannot export the document as the dialog is set, or null where it can. */
private fun PrintDoc.pluginRefusal(plugin: ExportPlugin): String? {
    val printed = plugin.uses.filter { it.printed }.map { it.id }.toSet()
    if (pluginLayers(plugin).none { it.use in printed }) return "No layer is printed"
    return sides.firstNotNullOfOrNull { plugin.refusal(it.size) }
}

internal fun pluginButton(doc: PrintDoc, plugin: ExportPlugin): Pair<String, Boolean> = "Export .${plugin.extension}" to (doc.pluginRefusal(plugin) == null)

internal fun pluginSummary(doc: PrintDoc, plugin: ExportPlugin): String {
    doc.pluginRefusal(plugin)?.let { return it }
    val size = doc.sides[0].size
    val paper = listOfNotNull(Paper.named(size)?.name, "${mm(size.width)} × ${mm(size.height)} mm").joinToString(" ")
    val count = doc.sheetCount
    val sheet = doc.document.kind == DocumentKind.SHEET
    val printed = plugin.uses.filter { it.printed }.map { it.id }.toSet()
    val uses = doc.pluginLayers(plugin).map { it.use }.filter { it in printed }.distinct().size
    val counted = if (count == 1) (if (sheet) "1 sheet" else "1 page") else "$count ${if (sheet) "sheets" else "pages"}"
    val backs = doc.sides.count { it.back }.let { if (it == 0) "" else if (it == 1) " and 1 back" else " and $it backs" }
    return "$counted$backs, $paper, ${if (uses == 1) "1 ${plugin.useLabel.lowercase()}" else "$uses ${plugin.usesLabel.lowercase()}"}"
}

/** The page of the export dialog for [plugin]: the file, the resolution, each layer's use, and the plugin's own settings. */
@Composable
internal fun ColumnScope.PluginSettings(doc: PrintDoc, plugin: ExportPlugin) {
    val settings = doc.export
    val dpi = doc.pluginDpi(plugin)
    val size = doc.sides[0].size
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
    for (layer in doc.document.layers) {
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
        PropertyRow(setting.label) { PluginSettingField(plugin, setting, doc.pluginValue(plugin, setting), Modifier.weight(1f)) }
    }
    plugin.opensIn?.takeIf { PrintHost.opens != null }?.let { program ->
        Heading("Extras")
        SwitchRow("Open in $program afterwards", plugin.opens, { plugin.setOpens(it) })
    }
}

/** What each use prints: the first sheet, or the page in view, with the layers of that use alone, in the use's colour, and then its back. */
@Composable
internal fun PluginPreview(doc: PrintDoc, plugin: ExportPlugin, modifier: Modifier) {
    val art = PageArt(rememberTextMeasurer(), Ditto.type.body.fontFamily, doc.pictures)
    val layers = doc.pluginLayers(plugin)
    val sides = doc.previewSides()
    val shown = sides.flatMap { side ->
        plugin.uses.mapNotNull { use ->
            val ids = layers.filter { it.use == use.id }.map { it.id }.toSet()
            Triple(side, use, ids).takeIf { use.printed && side.document.layers.any { it.id in ids && side.exports(it) } }
        }
    }
    Column(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        for (row in shown.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((side, use, ids) in row) Column(Modifier.width(70.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                val wide = 70.dp
                Canvas(Modifier.size(wide, wide * (side.size.height.mm / side.size.width.mm).toFloat())) {
                    val scale = this.size.width / side.size.width.mm.toFloat()
                    drawRect(Color.White)
                    clipRect {
                        val canvas = drawContext.canvas
                        // The layers are drawn apart from the paper, so that a tint colours them alone.
                        canvas.saveLayer(PxRect(Offset.Zero, this.size), Paint())
                        drawSide(side, doc, Offset.Zero, scale, art) { it.id in ids }
                        use.tint?.let { drawRect(Color(0xFF000000 or it.toLong()), blendMode = BlendMode.SrcIn) }
                        canvas.restore()
                    }
                }
                Text(if (side.back) "${use.label}, back" else use.label, style = Ditto.type.caption, color = Ditto.colors.onSurfaceVariant, lines = 2, align = TextAlign.Center)
            }
        }
    }
}

/** The sides the export dialog shows a picture of: the first sheet, or the page in view, and its back. */
internal fun PrintDoc.previewSides(): List<Side> {
    val sheet = if (document.kind == DocumentKind.SHEET) 0 else sides.firstOrNull { !it.back && it.page.id == pageId }?.sheet ?: 0
    return sides.filter { it.sheet == sheet }
}

/** Draws what is on the layers [shown] of [side] lets through, without its paper. */
internal fun DrawScope.drawSide(side: Side, doc: PrintDoc, origin: Offset, scale: Float, art: PageArt, shown: (Layer) -> Boolean) {
    val document = side.document
    if (document.kind == DocumentKind.SHEET) drawSheet(document, side.index, doc.pictures::shown, scale, null, shown, paper = false, objects = sheetObjects(document, side.index, origin, scale, art)) { box ->
        PxRect(origin.x + (box.x.mm * scale).toFloat(), origin.y + (box.y.mm * scale).toFloat(), origin.x + (box.right.mm * scale).toFloat(), origin.y + (box.bottom.mm * scale).toFloat())
    } else drawObjects(document, side.page, origin, scale, art, shown = shown)
}

/** One export of the open document for a plugin. */
private class PluginJob(
    private val doc: PrintDoc, private val plugin: ExportPlugin, private val measurer: TextMeasurer,
    /** The file that was chosen, and what writes it and those beside it. */
    private val file: FilePath, private val files: ExportFiles,
) : ExportJob {
    private val exported = doc.sides
    private val source = EditorExportSource(doc, measurer)
    private val values = plugin.settings.associate { it.id to doc.pluginValue(plugin, it) }
    private val shown = doc.exportProgress()
    val problems = ArrayList<String>()
    val written = ArrayList<FilePath>()

    override val name = doc.exportName
    override val sides = exported.map { side -> JobSide(doc.sideName(side), doc.sideSuffix(side), side.size, side.document.layers.filter(side::exports).map { it.id }.toSet()) }
    override val dpi = doc.pluginDpi(plugin)
    override val layers = doc.pluginLayers(plugin)

    override fun value(setting: String): String = values.getValue(setting)

    override suspend fun png(side: Int, layers: Set<String>, shrink: Length, share: Share?): ByteArray =
        doc.sidePng(exported[side], layers, dpi, false, measurer, source, problems, shrink) { done -> if (share != null) shown(share.from + (share.until - share.from) * done) }

    override suspend fun pixels(side: Int, layers: Set<String>, dpi: Double): Pixels =
        doc.sidePng(exported[side], layers, dpi, false, measurer, source, problems).let { png -> withContext(Dispatchers.Default) { decodePixels(png) } }

    override suspend fun progress(share: Float) = shown(share)

    override suspend fun file(suffix: String, bytes: ByteArray) {
        val target = if (suffix.isEmpty()) file else file.sibling("${file.nameWithoutExtension}$suffix.${plugin.extension}")
        files.write(target, bytes)
        written += target
    }
}

/** Exports the document with [plugin] as the dialog is set: one file, or one for each side where the plugin makes them so. They are opened in the plugin's program after that. */
fun PrintDoc.exportWith(plugin: ExportPlugin, measurer: TextMeasurer) = exporting {
    pluginRefusal(plugin)?.let { return@exporting ExportNotice(it, failed = true) }
    val typed = pluginTarget(plugin).substringBeforeLast('.') + "." + plugin.extension
    val file = exportTarget(typed, "Export ${plugin.name}", plugin.extension, "${plugin.name} files") ?: return@exporting null
    PrintFonts.ensure(document)
    val files = ExportFiles(this)
    val job = PluginJob(this, plugin, measurer, file, files)
    plugin.export(job)
    val written = job.written
    val packed = files.end()
    val open = PrintHost.opens
    if (open != null && plugin.opensIn != null && plugin.opens) for (made in written) open(made) {
        context.scope.launch { notice = ExportNotice("${made.name} could not be opened in ${plugin.opensIn}", file = made, failed = true) }
    }
    when (written.size) {
        0 -> ExportNotice("The plugin made no file", failed = true)
        1 -> ExportNotice("Exported ${written[0].name}", said(job.problems), files.shown(written[0]))
        else -> ExportNotice("Exported ${written.size} ${plugin.name} files$packed", said(listOf(written.joinToString { it.name }) + job.problems), files.shown(written[0]))
    }
}
