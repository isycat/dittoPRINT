package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.CutLines
import com.isycat.dittoprint.model.GridLayout
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Insets
import com.isycat.dittoprint.model.Layer
import com.isycat.dittoprint.model.LayerRole
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.LineStyle
import com.isycat.dittoprint.model.Outline
import com.isycat.dittoprint.model.Page
import com.isycat.dittoprint.model.PathLine
import com.isycat.dittoprint.model.Picture
import com.isycat.dittoprint.model.PictureFit
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.PrintObject
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.TextStyle
import com.isycat.dittoprint.model.cellOutline
import com.isycat.dittoprint.model.mm
import com.isycat.dittoprint.model.outline

/** A stretch of a text frame's text on one line, where the layout put it: from the frame's top left corner, before the frame is turned. */
class SetLine(
    val text: String, val x: Length, val baseline: Length, val width: Length,
    /** How far each character moves the pen, in millimetres, where the layout says so; else the font's own widths. */
    val advances: DoubleArray? = null,
)

/** What an export needs that the document does not hold: the pixels of its pictures, its fonts, and where its text's lines fall. */
interface ExportSource {
    /** The picture of [source] at its full size, or null where its file cannot be read. */
    suspend fun pixels(source: String): Pixels?

    /** The font [style] is set in, or null where there is none. */
    fun font(style: TextStyle): FontFile?

    fun lines(frame: TextFrame): List<SetLine>
}

data class PdfOptions(
    /** Which pages or sheets, counted from 0; null for all. */
    val pages: List<Int>? = null,
    val bleed: Length = 3.mm,
    val cropMarks: Boolean = true,
    val registerMarks: Boolean = false,
    /** White, gloss and the like as inks of their own. Left out where false. */
    val specialInks: Boolean = true,
    /** Cut, fold and perforation lines as inks of their own. Left out where false. */
    val lineInks: Boolean = true,
    val keepLayers: Boolean = true,
    /** Pictures finer than this are reduced to it. */
    val pictureDpi: Int = 600,
    val title: String = "",
)

class PdfResult(val bytes: ByteArray, val pages: Int, val problems: List<String>)

/** A print document as a PDF: text and lines as vectors, each page with its bleed and marks. */
class DocumentPdf(private val document: PrintDocument, private val options: PdfOptions, private val source: ExportSource) {
    private val pdf = Pdf(options.title)
    private val layers = HashMap<String, PdfLayer>()
    private val fonts = HashMap<FontFile, PdfFont>()
    private val problems = LinkedHashSet<String>()

    /** How far the sheet reaches past the page on every side: the bleed, and room for the marks where there are any. */
    val margin: Length get() = if (options.cropMarks || options.registerMarks) maxOf(options.bleed + MARK_GAP + MARK_LENGTH, MARK_ROOM) else options.bleed

    /** The size of each sheet of the PDF for a page of [page]'s size. */
    fun sheetSize(page: Page) = com.isycat.dittoprint.model.Size(page.size.width + margin * 2.0, page.size.height + margin * 2.0)

    private fun spotOf(layer: Layer) = pdf.spot(layer.name, Ink(layer.role.rgb))

    /** Whether [layer] is in the PDF at all. */
    private fun included(layer: Layer): Boolean = when {
        !layer.visible -> false
        layer.role.line -> options.lineInks
        // A depth layer is a height map for a printer that builds relief, which a PDF does not carry.
        layer.role == LayerRole.DEPTH -> false
        layer.role != LayerRole.COLOR -> options.specialInks
        else -> true
    }

    private fun PdfPage.within(layer: Layer, draw: () -> Unit) {
        if (!options.keepLayers) return draw()
        begin(layers.getOrPut(layer.id) { pdf.layer(layer.name) })
        draw()
        end()
    }

    private fun PdfPage.trace(outline: Outline) {
        moveTo(outline.start.x.mm, outline.start.y.mm)
        for (step in outline.steps) {
            val h1 = step.handle1
            val h2 = step.handle2
            if (h1 != null && h2 != null) curveTo(h1.x.mm, h1.y.mm, h2.x.mm, h2.y.mm, step.to.x.mm, step.to.y.mm) else lineTo(step.to.x.mm, step.to.y.mm)
        }
        if (outline.closed) close()
    }

    private fun dashes(style: LineStyle) = when (style) {
        LineStyle.SOLID -> emptyList()
        LineStyle.DASHED -> listOf(2.0, 1.0)
        LineStyle.DOTTED -> listOf(0.01, 1.0)
        LineStyle.DASH_DOT -> listOf(3.0, 1.0, 0.01, 1.0)
    }

    suspend fun write(progress: (done: Int, of: Int) -> Unit = { _, _ -> }): PdfResult {
        val grid = document.grid
        val count = if (grid != null) document.sheets().size.coerceAtLeast(1) else document.pages.size
        val wanted = (options.pages ?: (0 until count).toList()).filter { it in 0 until count }
        wanted.forEachIndexed { done, index ->
            progress(done, wanted.size)
            val page = if (grid != null) document.pages.first() else document.pages[index]
            val size = sheetSize(page)
            val by = margin.mm
            val out = pdf.page(
                size.width, size.height, trim = Rect(margin, margin, page.size.width, page.size.height),
                bleed = Rect(margin - options.bleed, margin - options.bleed, page.size.width + options.bleed * 2.0, page.size.height + options.bleed * 2.0),
            )
            out.save()
            out.translate(by, by)
            out.save()
            // Nothing prints past the bleed.
            out.rect(-options.bleed.mm, -options.bleed.mm, page.size.width.mm + options.bleed.mm * 2, page.size.height.mm + options.bleed.mm * 2)
            out.clip()
            if (page.paper.rgb != 0xFFFFFF) {
                out.rect(-options.bleed.mm, -options.bleed.mm, page.size.width.mm + options.bleed.mm * 2, page.size.height.mm + options.bleed.mm * 2)
                out.fill(page.paper)
            }
            if (grid != null) drawSheet(out, grid, index) else drawPage(out, page)
            out.restore()
            drawMarks(out, page)
            out.restore()
        }
        progress(wanted.size, wanted.size)
        return PdfResult(pdf.toByteArray(), wanted.size, problems.toList())
    }

    private suspend fun drawPage(out: PdfPage, page: Page) {
        val parent = page.parent?.let { document.page(it) }
        for (layer in document.layers.asReversed()) {
            if (!included(layer)) continue
            val things = listOfNotNull(parent, page).flatMap { document.shown(it).asReversed() }.filter { it.layer == layer.id && it.visible }
            if (things.isEmpty()) continue
            // A picture is read before its layer is begun, since reading waits.
            val pictures = things.filterIsInstance<Picture>().associateWith { made(it.source, it.frame, layer, fit = it.fit)?.image }
            out.within(layer) { for (thing in things) drawObject(out, thing, layer, pictures[thing]) }
        }
    }

    private fun drawObject(out: PdfPage, thing: PrintObject, layer: Layer, picture: PdfImage?) {
        val spot = if (layer.role != LayerRole.COLOR) spotOf(layer) else null
        when (thing) {
            is Shape, is PathLine -> {
                val outline = thing.outline()
                if (layer.role.line) {
                    out.trace(outline)
                    out.stroke(spot!!, LINE_WIDTH, dashes(layer.role.style))
                    return
                }
                val fill = if (thing is Shape) thing.fill else (thing as PathLine).fill
                val stroke = if (thing is Shape) thing.stroke else (thing as PathLine).stroke.takeIf { fill == null }
                if (fill != null) {
                    out.trace(outline)
                    if (spot != null) out.fill(spot) else out.fill(fill)
                }
                if (stroke != null) {
                    out.trace(outline)
                    if (spot != null) out.stroke(spot, stroke.width.mm) else out.stroke(stroke.ink, stroke.width.mm)
                }
            }
            is Picture -> {
                if (picture == null) return
                out.save()
                out.rotate(thing.rotation, thing.frame.centre.x.mm, thing.frame.centre.y.mm)
                out.rect(thing.frame.x.mm, thing.frame.y.mm, thing.frame.width.mm, thing.frame.height.mm)
                out.clip()
                val box = fitted(thing.frame, picture.width, picture.height, thing.fit)
                out.image(picture, box.x.mm, box.y.mm, box.width.mm, box.height.mm, over = spot != null)
                out.restore()
            }
            is TextFrame -> drawText(out, thing)
        }
    }

    private fun drawText(out: PdfPage, frame: TextFrame) {
        if (frame.text.isEmpty()) return
        val file = source.font(frame.style)
        if (file == null) {
            problems += "The font ${frame.style.family} is not there, so “${frame.name}” was left out"
            return
        }
        val font = fonts.getOrPut(file) { pdf.font(file) }
        val size = frame.style.sizePt
        val tracking = frame.style.tracking * size * 25.4 / 72
        out.save()
        out.rotate(frame.rotation, frame.frame.centre.x.mm, frame.frame.centre.y.mm)
        out.rect(frame.frame.x.mm, frame.frame.y.mm, frame.frame.width.mm, frame.frame.height.mm)
        out.clip()
        for (line in source.lines(frame)) {
            val x = frame.frame.x.mm + line.x.mm
            val baseline = frame.frame.y.mm + line.baseline.mm
            out.text(font, size, frame.style.ink, x, baseline, line.text, tracking, advances = line.advances)
            if (frame.style.underline) {
                val thick = size * 25.4 / 72 * 0.05
                out.moveTo(x, baseline + thick * 2)
                out.lineTo(x + line.width.mm, baseline + thick * 2)
                out.stroke(frame.style.ink, thick, round = false)
            }
        }
        out.restore()
    }

    /** Where a picture of so many pixels lies in [frame] as [fit] says; the frame cuts off what is outside it. */
    private fun fitted(frame: Rect, width: Int, height: Int, fit: PictureFit): Rect {
        val across = frame.width.mm / width
        val down = frame.height.mm / height
        val scale = when (fit) {
            PictureFit.FILL -> maxOf(across, down)
            PictureFit.FIT -> minOf(across, down)
            PictureFit.WIDTH -> across
        }
        val w = width * scale
        val h = height * scale
        return Rect(Length(frame.x.mm + (frame.width.mm - w) / 2), if (fit == PictureFit.WIDTH) frame.y else Length(frame.y.mm + (frame.height.mm - h) / 2), Length(w), Length(h))
    }

    /** A picture made for a box: [image] holds [ownWidth] by [ownHeight] pixels of the box itself, after [left] and [top] spread ones. */
    private class Made(val image: PdfImage, val left: Int, val top: Int, val ownWidth: Int, val ownHeight: Int)

    private val made = HashMap<String, Made?>()

    /**
     * The picture of [source] for a box of [box]'s size, no finer than the options allow, in [layer]'s own ink where
     * that is not colour. With [spread] its outermost pixels are repeated that far past the box.
     */
    private suspend fun made(source: String, box: Rect, layer: Layer, spread: Insets = Insets.NONE, fit: PictureFit? = null): Made? {
        val key = "$source|${layer.id}|${box.width.mm}|${box.height.mm}|$spread|$fit"
        if (key in made) return made[key]
        val read = source.takeIf { it.isNotEmpty() }?.let { this.source.pixels(it) }
        if (read == null) {
            problems += "The picture ${source.substringAfterLast('/').substringAfterLast('\\')} could not be read and was left out"
            made[key] = null
            return null
        }
        val most = options.pictureDpi / 25.4
        // A picture that its frame crops is as fine as the limit where it shows, not over the whole of its frame.
        val shown = if (fit != null) fitted(box, read.width, read.height, fit) else box
        val own = read.atMost((shown.width.mm * most).toInt().coerceAtLeast(1), (shown.height.mm * most).toInt().coerceAtLeast(1))
        val across = own.width / shown.width.mm
        val down = own.height / shown.height.mm
        val left = (spread.left.mm * across).toInt()
        val top = (spread.top.mm * down).toInt()
        val pixels = own.spread(left, top, (spread.right.mm * across).toInt(), (spread.bottom.mm * down).toInt())
        val image = if (layer.role == LayerRole.COLOR) pdf.image(pixels) else pdf.image(pixels, spotOf(layer))
        return Made(image, left, top, own.width, own.height).also { made[key] = it }
    }

    private suspend fun drawSheet(out: PdfPage, grid: GridLayout, sheet: Int) {
        val places = grid.cells(document.sheet)
        val items = document.sheets().getOrNull(sheet).orEmpty()
        for (layer in document.layers.asReversed()) {
            if (!included(layer)) continue
            if (layer.role.line) {
                if (layer.role != LayerRole.CUT) continue
                val outlines = items.indices.mapNotNull { grid.cellOutline(places[it]) }
                if (outlines.isEmpty()) continue
                val spot = spotOf(layer)
                out.within(layer) {
                    for (outline in outlines) {
                        out.trace(outline)
                        out.stroke(spot, LINE_WIDTH)
                    }
                }
                continue
            }
            val drawn = items.mapIndexedNotNull { index, item ->
                val picture = item.images.firstOrNull { it.layer == layer.id } ?: return@mapIndexedNotNull null
                val by = if (grid.fillGaps) grid.spread(document.sheet, index) else Insets.NONE
                val made = made(picture.source, places[index], layer, by) ?: return@mapIndexedNotNull null
                places[index] to made
            }
            if (drawn.isEmpty()) continue
            out.within(layer) {
                for ((box, made) in drawn) {
                    val across = box.width.mm / made.ownWidth
                    val down = box.height.mm / made.ownHeight
                    out.image(made.image, box.x.mm - made.left * across, box.y.mm - made.top * down, made.image.width * across, made.image.height * down, over = layer.role != LayerRole.COLOR)
                }
            }
        }
        if (grid.cropMarks || grid.cutLines == CutLines.CROP_MARKS) drawCellMarks(out, places.take(items.size))
    }

    /** Short lines outside the grid in line with every cell's edges. */
    private fun drawCellMarks(out: PdfPage, cells: List<Rect>) {
        val around = Rect.around(cells) ?: return
        val xs = cells.flatMap { listOf(it.x.mm, it.right.mm) }.distinct()
        val ys = cells.flatMap { listOf(it.y.mm, it.bottom.mm) }.distinct()
        val gap = MARK_GAP.mm
        val length = MARK_LENGTH.mm
        for (x in xs) {
            out.moveTo(x, around.y.mm - gap - length)
            out.lineTo(x, around.y.mm - gap)
            out.moveTo(x, around.bottom.mm + gap)
            out.lineTo(x, around.bottom.mm + gap + length)
        }
        for (y in ys) {
            out.moveTo(around.x.mm - gap - length, y)
            out.lineTo(around.x.mm - gap, y)
            out.moveTo(around.right.mm + gap, y)
            out.lineTo(around.right.mm + gap + length, y)
        }
        out.stroke(MARK_INK, MARK_WIDTH, round = false)
    }

    private fun drawMarks(out: PdfPage, page: Page) {
        val w = page.size.width.mm
        val h = page.size.height.mm
        val gap = options.bleed.mm + MARK_GAP.mm
        val length = MARK_LENGTH.mm
        if (options.cropMarks) {
            for (x in listOf(0.0, w)) {
                out.moveTo(x, -gap - length)
                out.lineTo(x, -gap)
                out.moveTo(x, h + gap)
                out.lineTo(x, h + gap + length)
            }
            for (y in listOf(0.0, h)) {
                out.moveTo(-gap - length, y)
                out.lineTo(-gap, y)
                out.moveTo(w + gap, y)
                out.lineTo(w + gap + length, y)
            }
            out.stroke(MARK_INK, MARK_WIDTH, round = false)
        }
        if (options.registerMarks) {
            val away = gap + length / 2
            for ((x, y) in listOf(w / 2 to -away, w / 2 to h + away, -away to h / 2, w + away to h / 2)) {
                val r = length / 2
                out.ellipse(x - r * 0.6, y - r * 0.6, r * 1.2, r * 1.2)
                out.moveTo(x - r, y)
                out.lineTo(x + r, y)
                out.moveTo(x, y - r)
                out.lineTo(x, y + r)
                out.stroke(MARK_INK, MARK_WIDTH, round = false)
            }
        }
    }

    companion object {
        /** How wide a cutter's line is drawn: a hairline. */
        const val LINE_WIDTH = 0.1
        const val MARK_WIDTH = 0.09
        val MARK_INK = Ink(0x000000)
        val MARK_GAP = 1.mm
        val MARK_LENGTH = 5.mm

        /** The least room round a page with marks. */
        val MARK_ROOM = 10.mm
    }
}
