package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.SheetMarks
import com.isycat.dittoprint.model.Code
import com.isycat.dittoprint.model.CutLines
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
import com.isycat.dittoprint.model.Point
import com.isycat.dittoprint.model.PrintDocument
import com.isycat.dittoprint.model.sheetPage
import com.isycat.dittoprint.model.PrintObject
import com.isycat.dittoprint.model.Rect
import com.isycat.dittoprint.model.Shape
import com.isycat.dittoprint.model.TextFrame
import com.isycat.dittoprint.model.Tone
import com.isycat.dittoprint.model.TextStyle
import com.isycat.dittoprint.model.backs
import com.isycat.dittoprint.model.turnsOverTop
import com.isycat.dittoprint.model.cellOutline
import com.isycat.dittoprint.model.mm
import com.isycat.dittoprint.model.outline
import kotlin.math.roundToInt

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
    /** Whether each sheet of a sheet document that prints backs is followed by its backs. */
    val backs: Boolean = false,
    val standard: PdfStandard = PdfStandard.PLAIN,
    /** Colours and pictures in the inks of [press]; else as on screen. */
    val cmyk: Boolean = false,
    /** The press the file is made for. Needed for [cmyk] and for [PdfStandard.X4]. */
    val press: IccProfile? = null,
    /** How far inside the page's edges the marks of a cutter stand; null for none. */
    val cutterMarks: Length? = null,
    /** When the file is made, as `2026-01-22T19:00:00Z`. */
    val made: String = "",
)

class PdfResult(val bytes: ByteArray, val pages: Int, val problems: List<String>)

/**
 * A print document as a PDF: text and lines as vectors, each page with its bleed and marks. Given [sheets], it is drawn
 * on those instead, for a printer that takes no PDF, and the result holds no file.
 */
class DocumentPdf(private val document: PrintDocument, private val options: PdfOptions, private val source: ExportSource, sheets: SheetOutput? = null) {
    private val file = if (sheets == null) Pdf(options.title, colour = PdfColour(options.cmyk, options.standard, options.press, options.made)) else null
    private val pdf: SheetOutput = sheets ?: file!!
    private val layers = HashMap<String, SheetLayer>()
    private val fonts = HashMap<FontFile, SheetFont>()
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

    private fun SheetPage.within(layer: Layer, draw: () -> Unit) {
        if (!options.keepLayers) return draw()
        begin(layers.getOrPut(layer.id) { pdf.layer(layer.name) })
        draw()
        end()
    }

    private fun SheetPage.trace(outline: Outline) {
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
        require(file == null || file.colour.complete) { "CMYK and PDF/X-4 need a press profile" }
        val grid = document.grid
        val count = if (grid != null) document.sheets().size.coerceAtLeast(1) else document.pages.size
        val wanted = (options.pages ?: (0 until count).toList()).filter { it in 0 until count }
        // The backs of a sheet follow it, as paper turned over a side edge needs them; a wide sheet is turned over its top.
        val backs = if (grid != null && options.backs) document.backs(turnsOverTop(document.sheet, longEdge = true)) else null
        val sides = wanted.flatMap { index -> listOfNotNull(index to false, (index to true).takeIf { backs != null }) }
        sides.forEachIndexed { done, (index, back) ->
            progress(done, sides.size)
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
            if (back && backs != null) drawSheet(out, backs, index) else if (grid != null) drawSheet(out, document, index) else drawPage(out, page)
            out.restore()
            drawMarks(out, page.size.width.mm, page.size.height.mm)
            out.restore()
        }
        progress(sides.size, sides.size)
        return PdfResult(file?.toByteArray() ?: ByteArray(0), sides.size, problems.toList())
    }

    /**
     * The document as the sheets a printer is given: each page at the size [job] sets, on one sheet or cut into tiles
     * that overlap. With both sides, every second page is a back and is moved by the job's back offset.
     */
    suspend fun print(job: PrintOptions, progress: (done: Int, of: Int) -> Unit = { _, _ -> }): PdfResult {
        val grid = document.grid
        val count = if (grid != null) document.sheets().size.coerceAtLeast(1) else document.pages.size
        val wanted = (options.pages ?: (0 until count).toList()).filter { it in 0 until count }
        val tiled = job.larger == Larger.TILES
        val nameFont = if (tiled && job.sheetNames) source.font(TextStyle())?.let { file -> fonts.getOrPut(file) { pdf.font(file) } } else null
        if (tiled && job.sheetNames && nameFont == null) problems += "The sheet names were left out, since there is no font for them"
        val edge = job.printerMargin.mm
        var sheets = 0
        // A sheet document's backs are a side of their own after each sheet; a page document's second page is its first's back.
        val backs = if (grid != null && job.sides == Sides.BOTH && !tiled) document.backs(turnsOverTop(document.sheet, job.turnOn == TurnOn.LONG_EDGE)) else null
        val sides = wanted.flatMap { index -> listOfNotNull(index to false, (index to true).takeIf { backs != null }) }
        repeat(job.copies.coerceAtLeast(1)) { copy ->
            sides.forEachIndexed { done, (index, behind) ->
                progress(copy * sides.size + done, sides.size * job.copies.coerceAtLeast(1))
                val page = if (grid != null) document.pages.first() else document.pages[index]
                val layout = job.layout(page.size)
                val back = behind || (grid == null && job.sides == Sides.BOTH && !tiled && done % 2 == 1)
                val bleed = if (options.cropMarks && !tiled) options.bleed.mm else 0.0
                for (tile in layout.tiles) {
                    sheets++
                    val out = pdf.page(layout.sheet.width, layout.sheet.height)
                    out.save()
                    // The printer leaves the edge of the paper blank.
                    out.rect(edge, edge, tile.window.width.mm, tile.window.height.mm)
                    out.clip()
                    out.save()
                    out.translate(edge - tile.window.x.mm + if (back) job.backOffset.x.mm else 0.0, edge - tile.window.y.mm + if (back) job.backOffset.y.mm else 0.0)
                    out.save()
                    out.scale(layout.scale)
                    out.rect(-bleed, -bleed, page.size.width.mm + bleed * 2, page.size.height.mm + bleed * 2)
                    out.clip()
                    if (page.paper.rgb != 0xFFFFFF) {
                        out.rect(-bleed, -bleed, page.size.width.mm + bleed * 2, page.size.height.mm + bleed * 2)
                        out.fill(page.paper)
                    }
                    if (behind && backs != null) drawSheet(out, backs, index) else if (grid != null) drawSheet(out, document, index) else drawPage(out, page)
                    out.restore()
                    if (!tiled) drawMarks(out, page.size.width.mm * layout.scale, page.size.height.mm * layout.scale)
                    out.restore()
                    if (tiled) drawTileMarks(out, job, layout, tile, nameFont)
                    out.restore()
                }
            }
        }
        progress(1, 1)
        return PdfResult(file?.toByteArray() ?: ByteArray(0), sheets, problems.toList())
    }

    /**
     * What is added to a tile for putting the poster together. A tile's left and top overlaps are cut off and it is
     * glued over the right and bottom overlaps of its neighbours, so a name on those is covered.
     */
    private fun drawTileMarks(out: SheetPage, job: PrintOptions, layout: PrintLayout, tile: Tile, font: SheetFont?) {
        val edge = job.printerMargin.mm
        val lap = job.overlap.mm
        val wide = tile.window.width.mm
        val high = tile.window.height.mm
        if (job.cutMarks && lap > 0) {
            val length = minOf(MARK_LENGTH.mm, lap)
            if (tile.column > 0) {
                for (y in listOf(edge, edge + high - length)) {
                    out.moveTo(edge + lap, y)
                    out.lineTo(edge + lap, y + length)
                }
                out.stroke(MARK_INK, MARK_WIDTH, round = false)
            }
            if (tile.row > 0) {
                for (x in listOf(edge, edge + wide - length)) {
                    out.moveTo(x, edge + lap)
                    out.lineTo(x + length, edge + lap)
                }
                out.stroke(MARK_INK, MARK_WIDTH, round = false)
            }
        }
        if (font == null || lap < NAME_ROOM) return
        val size = 6.0
        val tall = size * 25.4 / 72
        val text = font.file.width(tile.name, size) * 25.4 / 72
        val at = when {
            tile.column < layout.columns - 1 -> Point(Length(edge + wide - lap + (lap - text) / 2), Length(edge + high / 2))
            tile.row < layout.rows - 1 -> Point(Length(edge + wide / 2), Length(edge + high - (lap - tall) / 2))
            tile.column > 0 -> Point(Length(edge + (lap - text) / 2), Length(edge + high / 2))
            tile.row > 0 -> Point(Length(edge + wide / 2), Length(edge + (lap + tall) / 2))
            else -> return
        }
        out.text(font, size, MARK_INK, at.x.mm, at.y.mm, tile.name)
    }

    private suspend fun drawPage(out: SheetPage, page: Page) {
        val parent = page.parent?.let { document.page(it) }
        // A cutter finds the sheet by its own marks.
        if (options.cutterMarks == null) for (at in SheetMarks.of(document)) {
            val r = SheetMarks.RING.mm
            val reach = SheetMarks.REACH.mm
            out.ellipse(at.x.mm - r, at.y.mm - r, r * 2, r * 2)
            out.moveTo(at.x.mm - reach, at.y.mm)
            out.lineTo(at.x.mm + reach, at.y.mm)
            out.moveTo(at.x.mm, at.y.mm - reach)
            out.lineTo(at.x.mm, at.y.mm + reach)
            out.stroke(MARK_INK, MARK_WIDTH, round = false)
        }
        for (layer in document.layers.asReversed()) {
            if (!included(layer)) continue
            val things = listOfNotNull(parent, page).flatMap { document.shown(it).asReversed() }.filter { it.layer == layer.id && it.visible }
            if (things.isEmpty()) continue
            // A picture is read before its layer is begun, since reading waits.
            val pictures = things.filterIsInstance<Picture>().associateWith { made(it.source, it.frame, layer, of = it)?.image }
            out.within(layer) { for (thing in things) drawObject(out, thing, layer, pictures[thing]) }
        }
    }

    private fun drawObject(out: SheetPage, thing: PrintObject, layer: Layer, picture: SheetImage?) {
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
                val box = thing.whole(picture.width, picture.height)
                out.image(picture, box.x.mm, box.y.mm, box.width.mm, box.height.mm, over = spot != null)
                out.restore()
            }
            is TextFrame -> drawText(out, thing)
            is Code -> {
                val modules = thing.modules() ?: return
                out.save()
                out.rotate(thing.rotation, thing.frame.centre.x.mm, thing.frame.centre.y.mm)
                for (box in modules.boxes()) out.rect(box.x.mm, box.y.mm, box.width.mm, box.height.mm)
                if (spot != null) out.fill(spot) else out.fill(thing.ink)
                out.restore()
            }
        }
    }

    private fun drawText(out: SheetPage, frame: TextFrame) {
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
    /** A picture made for a box: [image] holds [ownWidth] by [ownHeight] pixels of the box itself, after [left] and [top] spread ones. */
    private class Made(val image: SheetImage, val left: Int, val top: Int, val ownWidth: Int, val ownHeight: Int)

    private val made = HashMap<String, Made?>()

    /**
     * The picture of [source] for a box of [box]'s size, no finer than the options allow, in [layer]'s own ink where
     * that is not colour. With [spread] its outermost pixels are repeated that far past the box.
     */
    private suspend fun made(source: String, box: Rect, layer: Layer, spread: Insets = Insets.NONE, of: Picture? = null, tone: Tone = Tone.NONE): Made? {
        val key = "$source|${layer.id}|${box.width.mm}|${box.height.mm}|$spread|${of?.fit}|${of?.crop}|$tone"
        if (key in made) return made[key]
        val read = source.takeIf { it.isNotEmpty() }?.let { this.source.pixels(it) }?.let { if (spread == Insets.NONE) it else it.edged() }
        if (read == null) {
            problems += "The picture ${source.substringAfterLast('/').substringAfterLast('\\')} could not be read and was left out"
            made[key] = null
            return null
        }
        val most = options.pictureDpi / 25.4
        // A picture that its frame crops is as fine as the limit where it shows, not over the whole of its frame.
        val shown = of?.whole(read.width, read.height) ?: box
        fun most(length: Length) = (length.mm * most).toInt().coerceAtLeast(1)
        // Of a picture made of dots each pixel is a dot.
        val own = tone.dot?.let { dot ->
            val dotsAcross = minOf((shown.width.mm / dot.mm).roundToInt(), most(shown.width)).coerceAtLeast(1)
            val dotsDown = minOf((shown.height.mm / dot.mm).roundToInt(), most(shown.height)).coerceAtLeast(1)
            read.atMost(dotsAcross * 2, dotsDown * 2).sized(dotsAcross, dotsDown)
        } ?: read.atMost(most(shown.width), most(shown.height))
        val across = own.width / shown.width.mm
        val down = own.height / shown.height.mm
        val left = (spread.left.mm * across).toInt()
        val top = (spread.top.mm * down).toInt()
        val pixels = own.spread(left, top, (spread.right.mm * across).toInt(), (spread.bottom.mm * down).toInt()).toned(tone, 0.0)
        val image = if (layer.role == LayerRole.COLOR) pdf.image(pixels) else pdf.image(pixels, spotOf(layer))
        return Made(image, left, top, own.width, own.height).also { made[key] = it }
    }

    /** Draws sheet [sheet] of [document]: this document, or its backs. */
    private suspend fun drawSheet(out: SheetPage, document: PrintDocument, sheet: Int) {
        val grid = document.grid ?: return
        val items = document.placed(sheet)
        val objects = document.sheetPage(sheet).objects.asReversed().filter { it.visible }
        for (layer in document.layers.asReversed()) {
            if (!included(layer)) continue
            val things = objects.filter { it.layer == layer.id }
            if (layer.role.line) {
                val outlines = if (layer.role == LayerRole.CUT) items.mapNotNull { grid.cellOutline(it.box) } else emptyList()
                if (outlines.isEmpty() && things.isEmpty()) continue
                val spot = spotOf(layer)
                out.within(layer) {
                    for (thing in things) drawObject(out, thing, layer, null)
                    for (outline in outlines) {
                        out.trace(outline)
                        out.stroke(spot, LINE_WIDTH)
                    }
                }
                continue
            }
            val drawn = items.flatMap { it.on(layer.id) }.mapNotNull { picture ->
                // A turned picture is drawn as it lies before its half turn, so its spread is the cell's, turned.
                val by = if (grid.turned) picture.spread.turned() else picture.spread
                val made = made(picture.image.source, picture.box, layer, by, tone = picture.tone) ?: return@mapNotNull null
                picture.box to made
            }
            if (drawn.isEmpty() && things.isEmpty()) continue
            val pictures = things.filterIsInstance<Picture>().associateWith { made(it.source, it.frame, layer, of = it)?.image }
            out.within(layer) {
                for ((box, made) in drawn) {
                    val across = box.width.mm / made.ownWidth
                    val down = box.height.mm / made.ownHeight
                    if (grid.turned) {
                        out.save()
                        out.rotate(180.0, box.centre.x.mm, box.centre.y.mm)
                    }
                    out.image(made.image, box.x.mm - made.left * across, box.y.mm - made.top * down, made.image.width * across, made.image.height * down, over = layer.role != LayerRole.COLOR)
                    if (grid.turned) out.restore()
                }
                for (thing in things) drawObject(out, thing, layer, pictures[thing])
            }
        }
        if (grid.cropMarks || grid.cutLines == CutLines.CROP_MARKS) drawCellMarks(out, items.map { it.box })
    }

    /** Short lines outside the grid in line with every cell's edges. */
    private fun drawCellMarks(out: SheetPage, cells: List<Rect>) {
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

    /** The crop and register marks round a page [w] by [h] millimetres as it is printed. */
    private fun drawMarks(out: SheetPage, w: Double, h: Double) {
        options.cutterMarks?.let { inset ->
            for (box in CutterMarks.boxes(com.isycat.dittoprint.model.Size(Length(w), Length(h)), inset)) out.rect(box.x.mm, box.y.mm, box.width.mm, box.height.mm)
            out.fill(MARK_INK)
        }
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

        /** The least overlap a sheet name fits in, in millimetres. */
        const val NAME_ROOM = 4.0
    }
}
