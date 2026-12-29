package com.isycat.dittoprint.export

import com.isycat.dittoprint.model.Ink
import com.isycat.dittoprint.model.Length
import com.isycat.dittoprint.model.Rect

/** A picture a [SheetOutput] holds, drawn on any of its sheets. */
interface SheetImage {
    val width: Int
    val height: Int
}

/** An ink of its own at the printer, as white or a cut line is. Where there is no such ink, [shown] stands for it. */
interface SheetSpot {
    val shown: Ink
}

interface SheetFont {
    val file: FontFile
}

/** A layer the reader can show and hide. */
interface SheetLayer

/**
 * What a document is drawn on, one sheet after another: a PDF file, or the pictures a printer is given where it takes
 * no PDF. Pictures, fonts, inks and layers are made once and used on any sheet.
 */
interface SheetOutput {
    /** A sheet of [width] by [height]. [trim] is the finished page within it, where the page has bleed or marks round it. */
    fun page(width: Length, height: Length, trim: Rect? = null, bleed: Rect? = null): SheetPage

    fun spot(name: String, shown: Ink): SheetSpot

    /** A picture in the one ink [spot]: as much ink as each pixel of [pixels] is opaque. */
    fun image(pixels: Pixels, spot: SheetSpot): SheetImage

    fun image(pixels: Pixels): SheetImage

    fun font(file: FontFile): SheetFont

    fun layer(name: String): SheetLayer
}

/** One sheet, measured in millimetres from its top left corner. What is drawn first lies under what is drawn later. */
interface SheetPage {
    fun save()
    fun restore()

    /** Moves what follows by ([x], [y]). */
    fun translate(x: Double, y: Double)

    /** Makes what follows [by] times as large, from the origin. */
    fun scale(by: Double)

    /** Turns what follows by [degrees] clockwise about ([x], [y]). */
    fun rotate(degrees: Double, x: Double, y: Double)

    /** What follows until [end] is on [layer]. */
    fun begin(layer: SheetLayer)
    fun end()

    fun moveTo(x: Double, y: Double)
    fun lineTo(x: Double, y: Double)
    fun curveTo(x1: Double, y1: Double, x2: Double, y2: Double, x: Double, y: Double)
    fun close()
    fun rect(x: Double, y: Double, width: Double, height: Double)

    /** Fills the path made so far. */
    fun fill(ink: Ink)

    /** Fills the path made so far with the ink [spot], laid over what is under it. */
    fun fill(spot: SheetSpot)

    /** Draws the path made so far as a line [width] millimetres wide; [dashes] are its lengths on and off. */
    fun stroke(ink: Ink, width: Double, dashes: List<Double> = emptyList(), round: Boolean = true)

    /** Draws the path made so far as a line in the ink [spot]. */
    fun stroke(spot: SheetSpot, width: Double, dashes: List<Double> = emptyList())

    /** Cuts what follows off at the path made so far, until the matching [restore]. Call [save] first. */
    fun clip()

    /** Draws [image] to fill the box. One made in an ink of its own is laid over what is under it where [over]. */
    fun image(image: SheetImage, x: Double, y: Double, width: Double, height: Double, over: Boolean = false)

    /**
     * Sets [text] with its baseline starting at ([x], [baseline]), in [font] at [size] points. [tracking] is extra space
     * after each character and [wordGap] after each space, both in millimetres. With [advances], each character moves
     * the pen that many millimetres instead, as a layout that kerns placed it.
     */
    fun text(font: SheetFont, size: Double, ink: Ink, x: Double, baseline: Double, text: String, tracking: Double = 0.0, wordGap: Double = 0.0, advances: DoubleArray? = null)
}

/** How far the handles of a quarter circle's curve stand out, as a share of its radius. */
private const val KAPPA = 0.5522847498

fun SheetPage.ellipse(x: Double, y: Double, width: Double, height: Double) {
    val rx = width / 2
    val ry = height / 2
    val cx = x + rx
    val cy = y + ry
    val kx = rx * KAPPA
    val ky = ry * KAPPA
    moveTo(cx + rx, cy)
    curveTo(cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry)
    curveTo(cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy)
    curveTo(cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry)
    curveTo(cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy)
    close()
}

fun SheetPage.roundRect(x: Double, y: Double, width: Double, height: Double, radius: Double) {
    val r = radius.coerceIn(0.0, minOf(width, height) / 2)
    if (r == 0.0) return rect(x, y, width, height)
    val k = r * KAPPA
    moveTo(x + r, y)
    lineTo(x + width - r, y)
    curveTo(x + width - r + k, y, x + width, y + r - k, x + width, y + r)
    lineTo(x + width, y + height - r)
    curveTo(x + width, y + height - r + k, x + width - r + k, y + height, x + width - r, y + height)
    lineTo(x + r, y + height)
    curveTo(x + r - k, y + height, x, y + height - r + k, x, y + height - r)
    lineTo(x, y + r)
    curveTo(x, y + r - k, x + r - k, y, x + r, y)
    close()
}
