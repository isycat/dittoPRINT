package com.isycat.dittoprint.editor

import com.isycat.dittoprint.export.FontFile
import com.isycat.dittoprint.export.Pixels
import com.isycat.dittoprint.export.SheetFont
import com.isycat.dittoprint.export.SheetImage
import com.isycat.dittoprint.export.SheetLayer
import com.isycat.dittoprint.export.SheetOutput
import com.isycat.dittoprint.export.SheetPage
import com.isycat.dittoprint.export.SheetSpot
import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Rect
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontHinting
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.PathEffect
import org.jetbrains.skia.Point
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.TextBlobBuilder
import kotlin.math.roundToInt

/** Rows [top] onwards of sheet number [sheet] (from 0), which is [width] by [height] pixels: opaque, on white. */
class SheetBand(val sheet: Int, val width: Int, val height: Int, val top: Int, val pixels: Pixels)

/**
 * Sheets as pictures at [dpi], for a printer that takes pictures and no PDF. A sheet is drawn a band of [rows] rows at
 * a time, so one of any size needs little memory; each band goes to [take] as soon as it is drawn. Call [finish] after
 * the last sheet. An ink of its own is drawn in the colour that stands for it.
 */
class RasterSheets(private val dpi: Double, private val rows: Int = 512, private val take: (SheetBand) -> Unit) : SheetOutput {
    private class Held(val image: Image) : SheetImage {
        override val width get() = image.width
        override val height get() = image.height
    }

    private class Spot(override val shown: Ink) : SheetSpot
    private class Face(override val file: FontFile) : SheetFont {
        val typeface = FontMgr.default.makeFromData(Data.makeFromBytes(file.bytes))
    }

    private object Layer : SheetLayer

    private var open: Sheet? = null
    private var count = 0

    override fun page(width: Length, height: Length, trim: Rect?, bleed: Rect?): SheetPage {
        finish()
        return Sheet((width.mm * dpi / 25.4).roundToInt().coerceAtLeast(1), (height.mm * dpi / 25.4).roundToInt().coerceAtLeast(1)).also { open = it }
    }

    /** Draws the sheet that is open and hands it on. */
    fun finish() {
        val sheet = open ?: return
        open = null
        val number = count++
        var top = 0
        while (top < sheet.height) {
            val high = minOf(rows, sheet.height - top)
            val bitmap = Bitmap()
            bitmap.allocPixels(ImageInfo.makeN32Premul(sheet.width, high))
            bitmap.erase(0xFFFFFFFF.toInt())
            val canvas = Canvas(bitmap)
            canvas.translate(0f, -top.toFloat())
            canvas.scale((dpi / 25.4).toFloat(), (dpi / 25.4).toFloat())
            for (step in sheet.steps) step(canvas)
            val info = ImageInfo(sheet.width, high, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
            val pixels = checkNotNull(bitmap.readPixels(info, info.minRowBytes, 0, 0)) { "the sheet could not be drawn" }
            canvas.close()
            bitmap.close()
            take(SheetBand(number, sheet.width, sheet.height, top, Pixels(sheet.width, high, pixels)))
            top += high
        }
    }

    override fun spot(name: String, shown: Ink): SheetSpot = Spot(shown)

    private fun held(width: Int, height: Int, rgba: ByteArray): SheetImage =
        Held(Image.makeRaster(ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL), rgba, width * 4))

    override fun image(pixels: Pixels): SheetImage = held(pixels.width, pixels.height, pixels.rgba)

    override fun image(pixels: Pixels, spot: SheetSpot): SheetImage {
        val rgb = spot.shown.rgb
        val out = ByteArray(pixels.rgba.size)
        for (at in out.indices step 4) {
            out[at] = (rgb shr 16).toByte()
            out[at + 1] = (rgb shr 8).toByte()
            out[at + 2] = rgb.toByte()
            out[at + 3] = pixels.rgba[at + 3]
        }
        return held(pixels.width, pixels.height, out)
    }

    override fun font(file: FontFile): SheetFont = Face(file)

    override fun layer(name: String): SheetLayer = Layer

    /** A sheet of [width] by [height] pixels: what is drawn on it is kept as steps and done once for each band. */
    private class Sheet(val width: Int, val height: Int) : SheetPage {
        val steps = ArrayList<(Canvas) -> Unit>()
        private var path = PathBuilder()

        /** The path made so far; the next one starts empty. */
        private fun made(): Path = path.detach()

        private fun paint(ink: Ink) = Paint().apply {
            isAntiAlias = true
            color = ((ink.opacity.coerceIn(0.0, 1.0) * 255).roundToInt() shl 24) or (ink.rgb and 0xFFFFFF)
        }

        override fun save() { steps += { it.save() } }
        override fun restore() { steps += { it.restore() } }
        override fun translate(x: Double, y: Double) { steps += { it.translate(x.toFloat(), y.toFloat()) } }
        override fun scale(by: Double) { steps += { it.scale(by.toFloat(), by.toFloat()) } }
        override fun rotate(degrees: Double, x: Double, y: Double) {
            if (degrees != 0.0) steps += { it.rotate(degrees.toFloat(), x.toFloat(), y.toFloat()) }
        }

        // A picture has no layers.
        override fun begin(layer: SheetLayer) {}
        override fun end() {}

        override fun moveTo(x: Double, y: Double) { path.moveTo(x.toFloat(), y.toFloat()) }
        override fun lineTo(x: Double, y: Double) { path.lineTo(x.toFloat(), y.toFloat()) }
        override fun curveTo(x1: Double, y1: Double, x2: Double, y2: Double, x: Double, y: Double) {
            path.cubicTo(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), x.toFloat(), y.toFloat())
        }
        override fun close() { path.closePath() }
        override fun rect(x: Double, y: Double, width: Double, height: Double) {
            path.addRect(org.jetbrains.skia.Rect.makeXYWH(x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat()))
        }

        override fun fill(ink: Ink) {
            val shape = made()
            val paint = paint(ink)
            steps += { it.drawPath(shape, paint) }
        }

        override fun fill(spot: SheetSpot) = fill(Ink(spot.shown.rgb))

        override fun stroke(ink: Ink, width: Double, dashes: List<Double>, round: Boolean) {
            val shape = made()
            val paint = paint(ink).apply {
                mode = PaintMode.STROKE
                strokeWidth = width.toFloat()
                strokeCap = if (round) PaintStrokeCap.ROUND else PaintStrokeCap.BUTT
                strokeJoin = if (round) PaintStrokeJoin.ROUND else PaintStrokeJoin.MITER
                if (dashes.size >= 2) pathEffect = PathEffect.makeDash(FloatArray(dashes.size) { dashes[it].toFloat() }, 0f)
            }
            steps += { it.drawPath(shape, paint) }
        }

        override fun stroke(spot: SheetSpot, width: Double, dashes: List<Double>) = stroke(Ink(spot.shown.rgb), width, dashes, round = true)

        override fun clip() {
            val shape = made()
            steps += { it.clipPath(shape, true) }
        }

        override fun image(image: SheetImage, x: Double, y: Double, width: Double, height: Double, over: Boolean) {
            val held = (image as Held).image
            val from = org.jetbrains.skia.Rect.makeWH(held.width.toFloat(), held.height.toFloat())
            val to = org.jetbrains.skia.Rect.makeXYWH(x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat())
            steps += { it.drawImageRect(held, from, to, SamplingMode.LINEAR, null, true) }
        }

        override fun text(font: SheetFont, size: Double, ink: Ink, x: Double, baseline: Double, text: String, tracking: Double, wordGap: Double, advances: DoubleArray?) {
            if (text.isEmpty()) return
            val face = font as Face
            val file = face.file
            val mm = size * 25.4 / 72
            val codes = FontFile.codes(text)
            val glyphs = ShortArray(codes.size)
            val places = arrayOfNulls<Point>(codes.size)
            var pen = x
            for ((index, code) in codes.withIndex()) {
                val glyph = file.glyph(code)
                glyphs[index] = glyph.toShort()
                places[index] = Point(pen.toFloat(), baseline.toFloat())
                val own = file.advance(glyph).toDouble() / file.unitsPerEm * mm
                pen += advances?.getOrNull(index) ?: (own + tracking)
                if (code == 32) pen += wordGap
            }
            val set = Font(face.typeface, mm.toFloat()).apply {
                isSubpixel = true
                hinting = FontHinting.NONE
                isLinearMetrics = true
            }
            val blob = TextBlobBuilder().appendRunPos(set, glyphs, places.requireNoNulls()).build() ?: return
            val paint = paint(ink)
            steps += { it.drawTextBlob(blob, 0f, 0f, paint) }
        }
    }
}
