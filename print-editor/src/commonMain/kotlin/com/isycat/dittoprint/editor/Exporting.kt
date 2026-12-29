package com.isycat.dittoprint.editor

import com.isycat.dittoprint.model.Ink
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.Composable
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.Size
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.CutLine
import com.isycat.dittoprint.export.Cutter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.dittoprint.export.CutFiles
import com.isycat.dittoprint.export.DocumentPdf
import com.isycat.dittoprint.export.ExportSource
import com.isycat.dittoprint.export.FontFile
import com.isycat.dittoprint.export.IccProfile
import com.isycat.dittoprint.export.PdfOptions
import com.isycat.dittoprint.export.PdfStandard
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.export.PngWriter
import com.isycat.dittoprint.export.SetLine
import com.isycat.dittoprint.export.SheetObjects
import com.isycat.dittoprint.export.SheetPng
import com.isycat.dittoprint.model.Side
import com.isycat.dittoprint.model.DocumentKind
import com.isycat.dittoprint.model.hasBacks
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.sheetPage
import com.isycat.dittoprint.model.Frames
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import com.isycat.dittoprint.model.cutLines
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import toolkit.files.FilePath
import kotlin.math.roundToInt

enum class PageChoice(val label: String) { ALL("All"), THIS("This page"), RANGE("Range") }

/** What the export dialog is set to. A path left empty is the one beside the document. */
class ExportSettings {
    var pdfFile by mutableStateOf("")
    var pages by mutableStateOf(PageChoice.ALL)
    var range by mutableStateOf("")
    var pictureDpi by mutableStateOf(600.0)
    var standard by mutableStateOf(PdfStandard.X4)
    var cmyk by mutableStateOf(false)

    /** The bleed of the PDF; null for the page's own. */
    var bleed: Double? by mutableStateOf(null)
    var cropMarks: Boolean? by mutableStateOf(null)
    var registerMarks: Boolean? by mutableStateOf(null)
    var specialInks by mutableStateOf(true)
    var lineInks by mutableStateOf(true)
    var keepLayers by mutableStateOf(true)

    var pngInto by mutableStateOf("")
    var pngName by mutableStateOf("‹sheet›-‹layer›")
    var pngDpi: Double? by mutableStateOf(null)
    var white by mutableStateOf(false)

    /** The layers a picture is made of, by id; null for every layer that has something on it. */
    var pngLayers: Set<String>? by mutableStateOf(null)
    var combined by mutableStateOf(false)
    var reveal by mutableStateOf(true)

    /** The system printer to print on, by name; empty for a PDF file of the sheets. */
    var printer by mutableStateOf("")
    var printFile by mutableStateOf("")

    /** The paper to print on; null for the document's own. */
    var printPaper: com.isycat.dittoprint.model.Size? by mutableStateOf(null)
    var sides by mutableStateOf(com.isycat.dittoprint.export.Sides.BOTH)
    var turnOn by mutableStateOf(com.isycat.dittoprint.export.TurnOn.LONG_EDGE)
    var backX by mutableStateOf(0.0)
    var backY by mutableStateOf(0.0)

    /** The width a page is printed at as tiles, in millimetres; null for its own. */
    var posterWidth: Double? by mutableStateOf(null)
    var fitPage by mutableStateOf(false)
    /** What is done with a page larger than the paper; null for tiles where the page is larger and one sheet where it is not. */
    var larger: com.isycat.dittoprint.export.Larger? by mutableStateOf(null)
    var overlap by mutableStateOf(6.0)
    var printerMargin by mutableStateOf(3.0)
    var turnSheets by mutableStateOf(com.isycat.dittoprint.export.TurnSheets.BEST)
    var tileCutMarks by mutableStateOf(true)
    var sheetNames by mutableStateOf(true)
    var printCrop: Boolean? by mutableStateOf(null)
    var printRegister by mutableStateOf(false)
    var copies by mutableStateOf(1)

    var cutFile by mutableStateOf("")
    var onePerKind by mutableStateOf(false)
    var cutter by mutableStateOf(Cutter.SILHOUETTE)

    /** How far inside the sheet's edges the cutter's marks stand, in millimetres. */
    var markInset by mutableStateOf(10.0)

    /** The kinds of line that are left out of a cut file. */
    var leftOut by mutableStateOf(emptySet<LayerRole>())
    var bridges by mutableStateOf(false)
    var cutArtwork by mutableStateOf(true)

    /** What a plugin's page is set to: its file and resolution by the plugin's id, a layer's use by "plugin/layer". Its settings are in [PrintPrefs.pluginValues]. */
    val pluginFile = mutableStateMapOf<String, String>()
    val pluginDpi = mutableStateMapOf<String, Double>()
    val pluginUses = mutableStateMapOf<String, String>()

    /** How far the export that is running has come, from 0 to 1; null while none runs. */
    var progress: Float? by mutableStateOf(null)

    /** The export that is running. */
    internal var running: Job? = null

    /** Ends the export that is running. The files it has finished stay. */
    fun stop() {
        running?.cancel()
    }
}

class ExportNotice(
    val text: String, val about: String = "", val file: FilePath? = null, val failed: Boolean = false,
    /** Asks for another picture where one could not be read. */
    val choose: (() -> Unit)? = null,
)

/** What an export reads from the open document [doc]: its pictures' files, the fonts, and its text as the page lays it out. */
class EditorExportSource(private val doc: PrintDoc, measurer: TextMeasurer) : ExportSource {
    private val art = PageArt(measurer, null, doc.pictures)

    override suspend fun pixels(source: String): Pixels? = runCatching { doc.pictures.pixels(doc.pictures.path(source)) }.getOrNull()

    /** What to say of each font another stood in for. */
    val stoodIn = LinkedHashSet<String>()

    override fun font(style: TextStyle): FontFile? {
        (whyMissing(style) ?: "The font ${style.family} could not be read. ${PrintFonts.DEFAULT} stands in for it.".takeIf { PrintFonts.own(style) == null })?.let { stoodIn += it.removeSuffix(".") }
        return PrintFonts.face(style)?.file
    }

    /**
     * Each word of the frame's text where the page's layout puts it, with how far each of its letters moves the pen, so
     * the PDF's lines break and space as the page shows them.
     */
    override fun lines(frame: TextFrame): List<SetLine> {
        val laid = layText(frame, LAYOUT_SCALE, art, Density(1f))
        fun mm(pixels: Float) = Length(pixels.toDouble() / LAYOUT_SCALE)
        val out = ArrayList<SetLine>()
        for (part in laid.parts) for (line in part.lines) {
            val layout = part.layout
            val text = layout.layoutInput.text.text
            val first = out.size
            val end = layout.getLineEnd(line, visibleEnd = true)
            var at = layout.getLineStart(line)
            val baseline = part.top + layout.getLineBaseline(line)
            while (at < end) {
                if (text[at].isWhitespace()) {
                    at++
                    continue
                }
                var until = at
                while (until < end && !text[until].isWhitespace()) until++
                val starts = ArrayList<Int>()
                var letter = at
                while (letter < until) {
                    starts += letter
                    letter += if (text[letter].isHighSurrogate() && letter + 1 < until) 2 else 1
                }
                val places = (starts + until).map { layout.getHorizontalPosition(it, usePrimaryDirection = true) }
                out += SetLine(
                    text.substring(at, until), mm(part.left + places.first()), mm(baseline), mm(places.last() - places.first()),
                    DoubleArray(starts.size) { (places[it + 1] - places[it]).toDouble() / LAYOUT_SCALE },
                )
                at = until
            }
            // A word's width reaches to the next word of its line, so that an underline runs on under the space between.
            for (index in first until out.size - 1) {
                val word = out[index]
                out[index] = SetLine(word.text, word.x, word.baseline, out[index + 1].x - word.x, word.advances)
            }
        }
        return out
    }

    private companion object {
        /** Pixels to a millimetre at which text is laid out for a PDF: fine enough that rounding to pixels does not show. */
        const val LAYOUT_SCALE = 40f
    }
}

/** The document's name without its extension, for the files an export makes. */
val PrintDoc.exportName: String get() = file.nameWithoutExtension

/** Where an export of [kind] goes unless another place is typed: beside the document, under its name. */
fun PrintDoc.defaultTarget(kind: ExportKind): String = when (kind) {
    ExportKind.PNG -> "exports/${exportName.lowercase()}"
    ExportKind.PRINTER -> "$exportName-print.pdf"
    else -> "$exportName.${kind.extension}"
}

/** [typed] as a whole path: itself where it is one, beside the document where that is saved, else null. */
internal fun PrintDoc.resolved(typed: String): FilePath? {
    val path = FilePath.of(typed)
    if (path.isAbsolute) return path
    return if (untitled) null else file.parent?.resolve(typed)
}

/** The pages [settings] choose, counted from 0; null where its range names none. */
fun PrintDoc.chosenPages(settings: ExportSettings): List<Int>? {
    val count = if (document.kind == DocumentKind.SHEET) document.sheets().size.coerceAtLeast(1) else document.pages.size
    return when (settings.pages) {
        PageChoice.ALL -> (0 until count).toList()
        PageChoice.THIS -> listOf(if (document.kind == DocumentKind.SHEET) 0 else document.pages.indexOfFirst { it.id == pageId }.coerceAtLeast(0))
        PageChoice.RANGE -> {
            val all = settings.range.split(',').flatMap { part ->
                val ends = part.trim().split('-').map { it.trim().toIntOrNull() }
                when {
                    ends.size == 1 && ends[0] != null -> listOf(ends[0]!!)
                    ends.size == 2 && ends[0] != null && ends[1] != null && ends[0]!! <= ends[1]!! -> (ends[0]!!..ends[1]!!).toList()
                    else -> return null
                }
            }
            all.map { it - 1 }.filter { it in 0 until count }.distinct().takeIf { it.isNotEmpty() }
        }
    }
}

fun PrintDoc.pdfOptions(settings: ExportSettings): PdfOptions = PdfOptions(
    pages = chosenPages(settings),
    bleed = Length(settings.bleed ?: document.pages.first().bleed.mm),
    cropMarks = settings.cropMarks ?: (document.outerMarks != com.isycat.dittoprint.model.PrintMarks.NONE),
    registerMarks = settings.registerMarks ?: (document.outerMarks == com.isycat.dittoprint.model.PrintMarks.CROP_AND_REGISTER),
    specialInks = settings.specialInks, lineInks = settings.lineInks, keepLayers = settings.keepLayers,
    pictureDpi = settings.pictureDpi.roundToInt().coerceAtLeast(1), title = exportName,
    backs = document.hasBacks, standard = settings.standard, cmyk = settings.cmyk,
)

/** The press CMYK and PDF/X-4 are written for: the profile the preferences name, else the one the program carries. */
object Press {
    /** The file the program carries: ISO Coated v2 (ECI), offset printing on coated paper. */
    const val CARRIED = "print-profiles/ISOcoated_v2_eci.icc"

    private var read: Pair<String, IccProfile>? = null

    /** The profile, or null where its file is not there or is not one of a CMYK press. */
    suspend fun profile(file: suspend (FilePath) -> ByteArray): IccProfile? {
        val from = PrintPrefs.pressProfile
        read?.takeIf { it.first == from }?.let { return it.second }
        val bytes = if (from.isEmpty()) beside(CARRIED) else runCatching { file(FilePath.of(from)) }.getOrNull()
        val profile = bytes?.let { runCatching { IccProfile(it) }.getOrNull() } ?: return null
        read = from to profile
        return profile
    }
}

/** What is wrong with [ink] in print, for its field: a document that is exported in CMYK can hold colours the press has no inks for. */
@Composable
internal fun pressWarning(doc: PrintDoc, ink: Ink?): String {
    if (ink == null || !doc.export.cmyk) return ""
    val press by produceState<IccProfile?>(null, PrintPrefs.pressProfile) { value = Press.profile { doc.context.files.read(it) } }
    return remember(press, ink) { if (press?.dulls(ink.rgb) == true) "Prints duller in CMYK than it is on screen" else "" }
}

/** The layers a PNG can be made of: those with something on them, back first as they print. */
fun PrintDoc.pngLayers(): List<Layer> = document.layers.asReversed().filter { layer ->
    if (document.kind == DocumentKind.SHEET) sides.any { it.holds(layer) } else document.pages.any { page -> page.objects.any { it.layer == layer.id } }
}

/** How many sheets, or pages, the document has: a sheet and its back count once. */
internal val PrintDoc.sheetCount: Int get() = sides.last().sheet + 1

/** The words that tell [side] from the document's others: the sheet's number where there are several, and that it is a back. */
private fun PrintDoc.sideWords(side: Side): List<String> = listOfNotNull(if (sheetCount == 1) null else "${side.sheet + 1}", if (side.back) "back" else null)

/** What a file of [side] has after the document's name: `-2-back`. */
internal fun PrintDoc.sideSuffix(side: Side): String = sideWords(side).joinToString("") { "-$it" }

/** The document's name with what tells [side] from the others: `Deck 2 back`. */
internal fun PrintDoc.sideName(side: Side): String = (listOf(exportName) + sideWords(side)).joinToString(" ")

/** Whether [side] has something on [layer] to export. A page is exported with every layer chosen for it. */
internal fun Side.exports(layer: Layer): Boolean = document.kind != DocumentKind.SHEET && !back || holds(layer)

/** The layers [settings] choose a PNG for. */
fun PrintDoc.chosenPngLayers(settings: ExportSettings): List<Layer> {
    val all = pngLayers()
    val chosen = settings.pngLayers ?: return all.filter { it.role != LayerRole.CUT || document.kind != DocumentKind.SHEET }
    return all.filter { it.id in chosen }
}

/** The resolution a sheet's pictures are made for: that of the finest picture in its cell, so none is scaled. 300 where there is none. */
fun PrintDoc.nativeDpi(): Double {
    val grid = document.grid ?: return 300.0
    val finest = document.items.flatMap { item -> item.images.map { it.pixelWidth to (it.size ?: item.size ?: grid.cell).width } }
        .filter { (pixels, width) -> pixels > 0 && width.mm > 0 }.maxOfOrNull { (pixels, width) -> pixels / width.inches }
    return finest?.roundToInt()?.toDouble() ?: 300.0
}

/** Runs [work] as the document's export, showing how far it is and what came of it. The export dialog stays open after it unless it [closes] it. */
internal fun PrintDoc.exporting(closes: Boolean = true, work: suspend () -> ExportNotice?) {
    if (export.progress != null) return
    export.progress = 0f
    export.running = context.scope.launch {
        val notice = try {
            work()
        } catch (failure: Exception) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            ExportNotice("The export failed", failure.message.orEmpty(), failed = true)
        } finally {
            export.progress = null
            export.running = null
        }
        if (notice != null) {
            this@exporting.notice = notice
            if (closes || notice.failed) exporting = null
        }
    }
}

/** [problems] in one line: the first two, and how many more there are. */
internal fun said(problems: List<String>): String = problems.distinct().let { all ->
    val more = if (all.size > SAID) "${all.size - SAID} more" else null
    (all.take(SAID) + listOfNotNull(more)).joinToString("") { "$it. " }.trim()
}

private const val SAID = 2

fun PrintDoc.exportPdf(measurer: TextMeasurer) = exporting {
    val typed = export.pdfFile.ifBlank { defaultTarget(ExportKind.PDF) }
    val file = exportTarget(typed, "Export PDF", "pdf", "PDF files") ?: return@exporting null
    var options = pdfOptions(export)
    if (options.cmyk || options.standard == PdfStandard.X4) {
        val press = Press.profile { context.files.read(it) }
            ?: return@exporting ExportNotice("The press profile could not be read", PrintPrefs.pressProfile.ifEmpty { Press.CARRIED }, failed = true)
        options = options.copy(press = press, made = kotlin.time.Clock.System.now().toString())
    }
    PrintFonts.ensure(document)
    val source = EditorExportSource(this, measurer)
    val result = DocumentPdf(Flow.document(document, PageArt(measurer, null, pictures)), options, source).write { done, of ->
        export.progress = done.toFloat() / of.coerceAtLeast(1)
    }
    val files = ExportFiles(this)
    files.write(file, result.bytes)
    files.end()
    ExportNotice("Exported ${file.name}", said(result.problems + source.stoodIn), files.shown(file))
}

/** The lines of sheet or page [index] that a cut file gets. */
internal fun PrintDoc.exportedLines(index: Int): List<CutLine> {
    return document.cutLines(if (document.kind == DocumentKind.SHEET) document.sheetPage(index) else document.pages[index], index).filter { it.role !in export.leftOut }
}

/** The number of PDF files of the artwork beside the cut files. */
internal fun PrintDoc.cutArtworks(): Int = if (export.cutter != Cutter.NONE && export.cutArtwork) 1 else 0

fun PrintDoc.exportCut(kind: ExportKind, measurer: TextMeasurer) = exporting {
    // Only fronts are cut.
    val typed = export.cutFile.ifBlank { defaultTarget(kind) }.substringBeforeLast('.') + "." + kind.extension
    val file = exportTarget(typed, "Export ${kind.label}", kind.extension, "${kind.label} files") ?: return@exporting null
    val sheets = if (document.kind == DocumentKind.SHEET) document.sheets().size.coerceAtLeast(1) else document.pages.size
    val written = ArrayList<FilePath>()
    val files = ExportFiles(this)
    for (index in 0 until sheets) {
        val page = if (document.kind == DocumentKind.SHEET) document.pages.first() else document.pages[index]
        val lines = exportedLines(index).let { if (export.bridges) CutFiles.bridged(it) else it }
        if (lines.isEmpty()) continue
        // Each page or sheet is a file of its own, as a cutter cuts one sheet at a time.
        val numbered = if (sheets == 1) file else file.sibling("${file.nameWithoutExtension}-${index + 1}.${kind.extension}")
        val groups = if (export.onePerKind) lines.groupBy { it.role }.map { (role, own) -> numbered.sibling("${numbered.nameWithoutExtension}-${role.label.lowercase().replace(' ', '-')}.${kind.extension}") to own } else listOf(numbered to lines)
        for ((target, own) in groups) {
            val text = if (kind == ExportKind.SVG) CutFiles.svg(page.size, own, exportName) else CutFiles.dxf(page.size, own)
            files.write(target, text.encodeToByteArray())
            written += target
        }
        export.progress = (index + 1f) / sheets
    }
    if (written.isEmpty()) return@exporting ExportNotice("There are no cut or fold lines to export", failed = true)
    var problems = emptyList<String>()
    if (cutArtworks() > 0) {
        PrintFonts.ensure(document)
        val source = EditorExportSource(this, measurer)
        val options = PdfOptions(
            bleed = Length.ZERO, cropMarks = false, specialInks = export.specialInks, lineInks = false, keepLayers = export.keepLayers,
            pictureDpi = export.pictureDpi.roundToInt().coerceAtLeast(1), title = exportName, cutterMarks = Length(export.markInset),
        )
        val result = DocumentPdf(Flow.document(document, PageArt(measurer, null, pictures)), options, source).write { _, _ -> }
        val target = file.sibling("${file.nameWithoutExtension}-artwork.pdf")
        files.write(target, result.bytes)
        written += target
        problems = result.problems + source.stoodIn
    }
    val into = files.end()
    when (written.size) {
        1 -> ExportNotice("Exported ${written[0].name}", file = files.shown(written[0]))
        else -> ExportNotice("Exported ${written.size} files$into", said(problems), file = files.shown(written[0]))
    }
}

/** A premultiplied picture of Compose's as plain pixels. */
internal fun ImageBitmap.plainPixels(): Pixels {
    val bitmap = asSkiaBitmap()
    val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
    return Pixels(width, height, checkNotNull(bitmap.readPixels(info, info.minRowBytes, 0, 0)) { "the page could not be drawn" })
}

/** The pixels as a picture to draw, converted by the drawing library: for a picture at print size. */
internal fun Pixels.whole(): ImageBitmap {
    val image = Image.makeRaster(ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL), rgba, width * 4)
    return image.toComposeImageBitmap().also { image.close() }.finished()
}

/** This picture, to be only drawn from now on. A picture that may still change is copied each time it is drawn. */
internal fun ImageBitmap.finished(): ImageBitmap = apply { asSkiaBitmap().setImmutable() }

/** The pixels as a picture to draw. */
internal fun Pixels.bitmap(): ImageBitmap {
    val own = rgba.copyOf()
    for (at in own.indices step 4) {
        val a = own[at + 3].toInt() and 0xFF
        if (a < 255) for (channel in 0 until 3) own[at + channel] = (((own[at + channel].toInt() and 0xFF) * a + 127) / 255).toByte()
    }
    val bitmap = org.jetbrains.skia.Bitmap()
    bitmap.installPixels(ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL), own, width * 4)
    bitmap.setImmutable()
    return bitmap.asComposeImageBitmap()
}

/** The bytes one pixel of this picture takes in a PNG, by a few of its rows. */
internal fun ImageBitmap.pngRate(): Double {
    val rows = minOf(com.isycat.dittoprint.export.PngSize.ROWS, height)
    val count = minOf(com.isycat.dittoprint.export.PngSize.SAMPLES, height / rows)
    val info = ImageInfo(width, rows, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
    val bitmap = asSkiaBitmap()
    return com.isycat.dittoprint.export.PngSize.rate(width, (0 until count).mapNotNull { index ->
        bitmap.readPixels(info, info.minRowBytes, 0, ((height - rows) * (index + 0.5) / count).toInt())
    })
}

/** About how many bytes the pictures of a PNG export will take together; null while a picture in them is still being read. */
fun PrintDoc.pngBytes(settings: ExportSettings): Long? {
    val layers = chosenPngLayers(settings)
    val dpi = settings.pngDpi ?: nativeDpi()
    val scale = dpi / 25.4
    var known = true
    fun piece(source: String, box: Rect, whole: Rect): com.isycat.dittoprint.export.PngSize.Piece? {
        val picture = pictures.of(source)
        if (picture == null) {
            if (source.isNotEmpty() && !pictures.failed(source)) known = false
            return null
        }
        return com.isycat.dittoprint.export.PngSize.Piece(box.width.mm * scale * box.height.mm * scale, picture.pngRate, whole.width.mm * scale / picture.pixelWidth)
    }
    fun total(layers: List<Layer>, size: Size, pieces: List<Pair<String, com.isycat.dittoprint.export.PngSize.Piece>>): Long {
        fun file(on: Set<String>) = com.isycat.dittoprint.export.PngSize.bytes((size.width.mm * scale).roundToInt(), (size.height.mm * scale).roundToInt(), pieces.filter { it.first in on }.map { it.second })
        val inks = layers.filter { !it.role.line }
        val together = if (settings.combined && layers.isNotEmpty()) file(layers.filter { SheetPng.drawn(it, inks) }.map { it.id }.toSet()) else 0
        return layers.sumOf { file(setOf(it.id)) } + together
    }
    val bytes = sides.sumOf { side ->
        val document = side.document
        val chosen = layers.filter(side::exports)
        if (document.kind == DocumentKind.SHEET) {
            total(chosen, side.size, document.placed(side.index).flatMap { item -> item.images.mapNotNull { placed -> piece(placed.image.source, placed.box, placed.box)?.let { placed.image.layer to it } } })
        } else total(chosen, side.size, document.shown(side.page).filterIsInstance<Picture>().filter { it.visible }.mapNotNull { thing ->
            piece(thing.source, thing.frame, pictures.of(thing.source)?.let { thing.whole(it.pixelWidth, it.pixelHeight) } ?: thing.frame)?.let { thing.layer to it }
        })
    }
    return bytes.takeIf { known }
}

/**
 * [side] as a PNG of [layers]. The pictures are read and the objects drawn on the caller's thread, the interface's, and
 * the rest is done on the others. [progress] hears how far it is, from 0 to 1, on any thread. What could not be read is added to [problems].
 */
internal suspend fun PrintDoc.sidePng(
    side: Side, layers: Set<String>, dpi: Double, white: Boolean, measurer: TextMeasurer, source: ExportSource, problems: MutableList<String>,
    shrink: Length = Length.ZERO, progress: (Float) -> Unit = {},
): ByteArray {
    if (side.document.kind != DocumentKind.SHEET) return pagePng(side, dpi, white, measurer, { it.id in layers }, progress, shrink)
    val own = currentCoroutineContext().minusKey(Job)
    val read = source::pixels
    val here = object : ExportSource by source {
        override suspend fun pixels(source: String): Pixels? = withContext(own) { read(source) }
    }
    val objects = sheetPngObjects(side, dpi, measurer)?.let { drawn -> SheetObjects { layer, width, top, rows -> withContext(own) { drawn.rows(layer, width, top, rows) } } }
    val png = SheetPng(side.document, side.index, layers, dpi, white, here, shrink, objects)
    return withContext(Dispatchers.Default) { png.write { done, of -> progress(done.toFloat() / of) } }.also { problems += png.problems }
}

/** Shows how far the running export is, told on any thread. */
internal fun PrintDoc.exportProgress(): (Float) -> Unit {
    var shown = 0f
    return { share ->
        // A step that cannot be seen on the bar is not worth a frame.
        if (share - shown >= LEAST_STEP || share >= 1f && shown < 1f) {
            shown = share
            context.scope.launch { if (export.progress != null) export.progress = share.coerceIn(0f, 1f) }
        }
    }
}

private const val LEAST_STEP = 0.005f

/** One page of a page document as a PNG of the layers [shown] lets through, drawn as the view draws it, a band of rows at a time. */
internal suspend fun PrintDoc.pagePng(
    side: Side, dpi: Double, white: Boolean, measurer: TextMeasurer, shown: (Layer) -> Boolean, progress: (Float) -> Unit,
    /** How far inside its own edge what is drawn ends. */
    shrink: Length = Length.ZERO,
): ByteArray {
    val page = side.page
    val scale = (dpi / 25.4).toFloat()
    val width = (page.size.width.mm * scale).roundToInt().coerceAtLeast(1)
    val height = (page.size.height.mm * scale).roundToInt().coerceAtLeast(1)
    val art = PageArt(measurer, null, pictures)
    val file = PngWriter(width, height, alpha = true, pixelsPerMetre = (dpi / 0.0254).roundToInt())
    val png: com.isycat.dittoprint.export.PictureRows = if (shrink.mm * scale >= 0.5) com.isycat.dittoprint.export.Shrunk(width, shrink.mm * scale.toDouble(), file) else file
    val band = (BAND_PIXELS / width).coerceIn(1, height)
    var top = 0
    while (top < height) {
        val rows = minOf(band, height - top)
        val bitmap = ImageBitmap(width, rows)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), PxSize(width.toFloat(), rows.toFloat())) {
            if (white) drawRect(page.paper.color())
            drawObjects(side.document, page, Offset(0f, -top.toFloat()), scale, art, shown = shown)
        }
        png.rows(bitmap.plainPixels().rgba, rows)
        if (file.full > 0) file.pack()
        top += rows
        progress(top.toFloat() / height)
        yield()
    }
    return png.end()
}

/** The objects on [side] of a sheet at [dpi], for its PNG; null where it has none. */
internal fun PrintDoc.sheetPngObjects(side: Side, dpi: Double, measurer: TextMeasurer): SheetObjects? {
    val page = side.page
    if (page.objects.isEmpty()) return null
    val scale = (dpi / 25.4).toFloat()
    val art = PageArt(measurer, null, pictures)
    // The sheet asks for few rows at a time. A band of them is drawn at once and kept for the next ones.
    val bands = HashMap<String, Pair<Int, com.isycat.dittoprint.export.Pixels>>()
    return SheetObjects { layer, width, top, rows ->
        val things = page.objects.filter { it.layer == layer.id && it.visible }
        val from = things.minOfOrNull { Frames.bounds(it.frame, it.rotation).y.mm } ?: return@SheetObjects null
        val until = things.maxOf { Frames.bounds(it.frame, it.rotation).bottom.mm }
        // A line reaches past its object's box by half its width.
        if ((top + rows) / scale < from - LINE_ROOM || top / scale > until + LINE_ROOM) return@SheetObjects null
        val held = bands[layer.id]?.takeIf { (start, band) -> top >= start && top + rows <= start + band.height } ?: run {
            val high = (BAND_PIXELS / width / rows).coerceAtLeast(1) * rows
            val bitmap = ImageBitmap(width, high)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), PxSize(width.toFloat(), high.toFloat())) {
                drawObjects(side.document, page, Offset(0f, -top.toFloat()), scale, art) { it.id == layer.id }
            }
            (top to bitmap.plainPixels()).also { bands[layer.id] = it }
        }
        val start = (top - held.first) * width * 4
        held.second.rgba.copyOfRange(start, start + rows * width * 4)
    }
}

/** The most a line reaches past the box of its object, in millimetres: half of the widest there is. */
private const val LINE_ROOM = 20.0

/** What the picture of [layer] of [side] is called. */
internal fun PrintDoc.pngFileName(settings: ExportSettings, side: Side, layer: String?): String =
    settings.pngName.ifBlank { "‹sheet›-‹layer›" }.let { if (side.back && "‹sheet›" !in it) "$it-back" else it }.replace("‹sheet›", sideName(side)).replace("‹layer›", layer.orEmpty().lowercase()) + ".png"

/** A picture that a PNG export makes: the layers of [side] in it, and the word for them in its name. */
internal class PngFile(val side: Side, val name: String, val layers: Set<String>)

/** The pictures [settings] ask for: each side's layers that have something on them, then the side with all of them. */
internal fun PrintDoc.pngFiles(settings: ExportSettings): List<PngFile> {
    val layers = chosenPngLayers(settings)
    return sides.flatMap { side ->
        val own = layers.filter(side::exports)
        own.map { PngFile(side, it.name.lowercase(), setOf(it.id)) } + if (settings.combined && own.isNotEmpty()) listOf(PngFile(side, "all", own.map { it.id }.toSet())) else emptyList()
    }
}

fun PrintDoc.exportPng(measurer: TextMeasurer) = exporting {
    val typed = export.pngInto.ifBlank { defaultTarget(ExportKind.PNG) }
    val into = if (PrintHost.downloads != null) FilePath.of("/") else resolved(typed) ?: PrintHost.chooseDirectory("Export pictures into", null) ?: return@exporting null
    val dpi = export.pngDpi ?: nativeDpi()
    val pictures = pngFiles(export)
    if (pictures.isEmpty()) return@exporting ExportNotice("No layer is chosen to export", failed = true)
    PrintFonts.ensure(document)
    val source = EditorExportSource(this, measurer)
    val problems = ArrayList<String>()
    val written = ArrayList<FilePath>()
    val files = ExportFiles(this)
    val progress = exportProgress()
    for ((step, picture) in pictures.withIndex()) {
        val bytes = sidePng(picture.side, picture.layers, dpi, export.white, measurer, source, problems) { progress((step + it) / pictures.size) }
        val file = into.resolve(pngFileName(export, picture.side, picture.name))
        files.write(file, bytes)
        written += file
    }
    val packed = files.end()
    val shown = files.shown(written.first())
    if (export.reveal && shown != null) PrintHost.reveal(shown)
    ExportNotice(if (written.size == 1) "Exported ${written[0].name}" else "Exported ${written.size} pictures" + if (shown == null) packed else " into ${into.name}", said(problems), shown)
}

/** How many pixels of a page are drawn at a time: 16 megabytes of them. */
private const val BAND_PIXELS = 4_000_000
